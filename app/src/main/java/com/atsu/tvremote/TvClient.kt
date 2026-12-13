package com.atsu.tvremote

import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * Talks to an LG webOS TV over home Wi-Fi.
 * The first time, the TV shows a pop-up: press Accept with the TV remote.
 * The TV then gives a "client key" that we keep, so it does not ask again.
 */
class TvClient(private val context: Context) {

    private val prefs = context.getSharedPreferences("tv", Context.MODE_PRIVATE)

    // LG TVs use a home-made (self-signed) certificate, so normal checks would refuse it.
    // We only ever connect to the TV address you typed, on your home network.
    private val trustTv = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
    }
    private val http: OkHttpClient = OkHttpClient.Builder()
        .sslSocketFactory(SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustTv), SecureRandom()) }.socketFactory, trustTv)
        .hostnameVerifier { _, _ -> true }
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private var main: WebSocket? = null
    private var input: WebSocket? = null
    private val pending = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private var registration = CompletableDeferred<JSONObject>()
    private val counter = AtomicInteger(1)
    private val lock = Mutex()

    var ip: String
        get() = prefs.getString("ip", "") ?: ""
        set(value) {
            if (value != ip) prefs.edit().putString("ip", value).remove("client_key").apply()
            disconnect()
        }

    val paired: Boolean get() = prefs.getString("client_key", null) != null

    fun disconnect() {
        main?.cancel(); input?.cancel()
        main = null; input = null
        pending.values.forEach { it.completeExceptionally(IllegalStateException("Disconnected")) }
        pending.clear()
    }

    private suspend fun open(url: String, onText: (String) -> Unit): WebSocket {
        val opened = CompletableDeferred<WebSocket>()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { opened.complete(webSocket) }
            override fun onMessage(webSocket: WebSocket, text: String) = onText(text)
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                opened.completeExceptionally(t)
                if (webSocket == main || webSocket == input) disconnect()
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (webSocket == main || webSocket == input) disconnect()
            }
        }
        http.newWebSocket(Request.Builder().url(url).build(), listener)
        return withTimeout(6000) { opened.await() }
    }

    private fun onMainMessage(text: String) {
        val msg = try { JSONObject(text) } catch (e: Exception) { return }
        val id = msg.optString("id")
        if (id.startsWith("register")) {
            val type = msg.optString("type")
            val waitingForAccept = type == "response" && msg.optJSONObject("payload")?.optString("pairingType") == "PROMPT"
            if (!waitingForAccept) registration.complete(msg)
            return
        }
        pending.remove(id)?.complete(msg)
    }

    private fun registrationMessage(signed: Boolean): String {
        val msg = JSONObject(context.assets.open("register.json").bufferedReader().readText())
        val payload = msg.getJSONObject("payload")
        if (!signed) {
            // Newer TV software refuses the signed form; send the plain list of permissions instead.
            val manifest = payload.getJSONObject("manifest")
            manifest.remove("signatures")
            val signedPart = manifest.remove("signed") as JSONObject
            val all = sortedSetOf<String>()
            val p1 = manifest.getJSONArray("permissions"); for (i in 0 until p1.length()) all.add(p1.getString(i))
            val p2 = signedPart.getJSONArray("permissions"); for (i in 0 until p2.length()) all.add(p2.getString(i))
            manifest.put("permissions", org.json.JSONArray(all.toList()))
        }
        prefs.getString("client_key", null)?.let { payload.put("client-key", it) }
        return msg.toString()
    }

    private suspend fun register(ws: WebSocket, signed: Boolean): JSONObject {
        registration = CompletableDeferred()
        ws.send(registrationMessage(signed))
        // 60 seconds to press Accept on the TV
        return withTimeout(60_000) { registration.await() }
    }

    suspend fun connect() = lock.withLock {
        if (main != null && input != null) return@withLock
        val tvIp = ip
        if (tvIp.isBlank()) throw IllegalStateException("No TV address yet. Type it at the top and press Save.")
        disconnect()
        val ws = try {
            open("wss://$tvIp:3001") { onMainMessage(it) }
        } catch (e: Exception) {
            try { open("ws://$tvIp:3000") { onMainMessage(it) } }
            catch (e2: Exception) { throw IllegalStateException("Can't reach the TV at $tvIp. Is it on, and on the same Wi-Fi?") }
        }
        main = ws
        var reply = register(ws, signed = true)
        if (reply.optString("type") == "error") reply = register(ws, signed = false)
        if (reply.optString("type") != "registered") {
            disconnect()
            throw IllegalStateException("The TV said no: ${reply.optString("error", "pairing failed")}. Try again and press Accept on the TV.")
        }
        reply.optJSONObject("payload")?.optString("client-key")?.takeIf { it.isNotBlank() }?.let {
            prefs.edit().putString("client_key", it).apply()
        }
        rememberMacAddresses()
        // A second connection is used for remote buttons (arrows, OK, Back...)
        val sock = request("com.webos.service.networkinput/getPointerInputSocket")
        input = open(sock.getString("socketPath")) { }
    }

    /**
     * The TV's network ID (MAC address) is needed to wake it up later.
     * We ask for it each time we connect and keep it.
     */
    private suspend fun rememberMacAddresses() {
        try {
            val info = request("com.webos.service.connectionmanager/getinfo")
            val macs = listOf("wifiInfo", "wiredInfo").mapNotNull { info.optJSONObject(it)?.optString("macAddress") }
                .filter { Regex("^([0-9a-fA-F]{2}[:-]){5}[0-9a-fA-F]{2}$").matches(it) }
            if (macs.isNotEmpty()) prefs.edit().putString("macs", macs.joinToString(",")).apply()
        } catch (_: Exception) { }
    }

    val knownMacs: List<String> get() = prefs.getString("macs", "")!!.split(",").filter { it.isNotBlank() }

    /**
     * Turn the TV on with Wake-on-LAN: a special "wake up" message to the TV's network ID.
     * Needs "Turn on via Wi-Fi" switched on in the TV settings.
     */
    fun wakeUp() {
        val macs = knownMacs
        if (macs.isEmpty()) throw IllegalStateException(
            "The app doesn't know your TV's ID yet. Turn the TV on with its own remote once, tap any button here, then try again.")
        val targets = mutableListOf("255.255.255.255")
        ip.substringBeforeLast(".", "").takeIf { it.isNotBlank() }?.let { targets.add("$it.255") }
        if (ip.isNotBlank()) targets.add(ip)
        java.net.DatagramSocket().use { sock ->
            sock.broadcast = true
            repeat(3) {
                for (mac in macs) {
                    val bytes = mac.split(':', '-').map { it.toInt(16).toByte() }
                    val packet = ByteArray(6) { 0xFF.toByte() } + List(16) { bytes }.flatten()
                    for (t in targets) {
                        try {
                            sock.send(java.net.DatagramPacket(packet, packet.size, java.net.InetAddress.getByName(t), 9))
                        } catch (_: Exception) { }
                    }
                }
                Thread.sleep(100)
            }
        }
    }

    /** Ask the TV something and wait for its answer. */
    suspend fun request(uri: String, payload: JSONObject = JSONObject()): JSONObject {
        val ws = main ?: throw IllegalStateException("Not connected")
        val id = "r" + counter.getAndIncrement()
        val answer = CompletableDeferred<JSONObject>()
        pending[id] = answer
        ws.send(JSONObject().put("id", id).put("type", "request").put("uri", "ssap://$uri").put("payload", payload).toString())
        val msg = try { withTimeout(10_000) { answer.await() } } finally { pending.remove(id) }
        if (msg.optString("type") == "error") throw IllegalStateException(msg.optString("error", "TV error"))
        return msg.optJSONObject("payload") ?: JSONObject()
    }

    /** Pointer (mouse) on the TV: move, click, scroll. Sent straight away, no waiting. */
    fun pointer(message: String): Boolean {
        val ws = input ?: return false
        return ws.send(message)
    }

    fun button(name: String) {
        val ws = input ?: throw IllegalStateException("Not connected")
        ws.send("type:button\nname:$name\n\n")
    }
}
