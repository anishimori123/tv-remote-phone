package com.atsu.tvremote

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.KeyEvent
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

/**
 * The app screen is a web page (assets/remote.html).
 * Buttons on the page call the functions in Bridge below, which talk to the TV.
 *
 * To add a new function: add one more `"name" -> ...` line in runCommand(),
 * then add a button for it in assets/remote.html.
 */
class MainActivity : ComponentActivity() {

    private lateinit var web: WebView
    private lateinit var tv: TvClient
    private val plainHttp = OkHttpClient()

    companion object {
        const val MOVIES_URL = "https://anishimori123.github.io/News/agents/movies-list.html"
        val APPS = mapOf("netflix" to "netflix", "youtube" to "youtube.leanback.v4", "browser" to "com.webos.app.browser")
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tv = TvClient(applicationContext)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.addJavascriptInterface(Bridge(), "Android")
        web.loadUrl("file:///android_asset/remote.html")
        setContentView(web)
    }

    /** The phone's own volume buttons change the TV volume while this app is open. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val cmd = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> "volume_up"
            KeyEvent.KEYCODE_VOLUME_DOWN -> "volume_down"
            else -> return super.onKeyDown(keyCode, event)
        }
        sendToTv("key", cmd, "")
        return true
    }

    private fun reply(callId: String, result: JSONObject) {
        val js = "window.__done(${JSONObject.quote(callId)}, ${JSONObject.quote(result.toString())})"
        runOnUiThread { web.evaluateJavascript(js, null) }
    }

    private fun sendToTv(callId: String, cmd: String, arg: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = try {
                if (cmd == "power_on") {
                    // The TV is off, so we can't connect first: just send the wake-up message
                    tv.disconnect()
                    tv.wakeUp()
                    JSONObject().put("ok", true).put("data", "Wake-up sent. The TV should turn on in a few seconds.")
                } else {
                tv.connect()
                JSONObject().put("ok", true).put("data", runCommand(cmd, arg))
                }
            } catch (e: Exception) {
                tv.disconnect()
                JSONObject().put("ok", false).put("error", e.message ?: e.javaClass.simpleName)
            }
            reply(callId, result)
        }
    }

    private suspend fun toast(text: String) {
        try { tv.request("system.notifications/createToast", JSONObject().put("message", text.take(60))) } catch (_: Exception) {}
    }

    private suspend fun launch(app: String, params: JSONObject? = null) {
        val payload = JSONObject().put("id", app)
        if (params != null) payload.put("params", params)
        tv.request("system.launcher/launch", payload)
    }

    /** Finds a TV app by part of its name, for example "Disney" finds Disney+. */
    private suspend fun findTvApp(name: String): String? {
        val apps = tv.request("com.webos.applicationManager/listLaunchPoints").optJSONArray("launchPoints") ?: return null
        val wanted = name.lowercase().replace("+", "").replace(" plus", "").trim()
        for (i in 0 until apps.length()) {
            val a = apps.getJSONObject(i)
            val title = a.optString("title").lowercase().replace("+", "").replace(" plus", "").trim()
            if (title.length < 3) continue
            if (title.contains(wanted) || wanted.contains(title)) return a.optString("id")
        }
        return null
    }

    /**
     * "Watch on TV": asks JustWatch where the film is, then opens it in the first
     * service (Netflix, Disney+, ...) that has it included and is on your TV.
     */
    private suspend fun watchFilm(title: String, year: String): String {
        val offers = try { Where.lookup(title, year) } catch (e: Exception) { null }
            ?: return "Couldn't check where $title is (internet?). Open the app and use 'Type title on TV'."
        if (offers.isEmpty()) return "$title isn't streaming anywhere we know of in the US right now."
        for (offer in offers.filter { it.included }) {
            val netflixId = Where.netflixId(offer.url)
            if (netflixId != null) {
                tv.request("system.launcher/launch", JSONObject().put("id", "netflix")
                    .put("contentId", "m=https://www.netflix.com/title/$netflixId&source_type=4"))
                return "Opening $title on Netflix. Choose your profile if Netflix asks."
            }
            val appId = findTvApp(offer.service) ?: continue
            // Most TV apps accept the film's web address and open that film
            launch(appId, JSONObject().put("contentTarget", offer.url))
            toast("🎬 $title on ${offer.service}")
            return "Opening $title on ${offer.service}. If it only shows the app's home, tap 'Type title on TV' in its search."
        }
        return "$title isn't included in a service on your TV right now. It's on: " +
            offers.take(4).joinToString(", ") { it.label } + "."
    }

    /** Every button ends up here. */
    private suspend fun runCommand(cmd: String, arg: String): Any? = when (cmd) {
        // --- basic remote ---
        "button" -> { tv.button(arg); null }
        "volume_up" -> tv.request("audio/volumeUp")
        "volume_down" -> tv.request("audio/volumeDown")
        "mute" -> {
            val muted = tv.request("audio/getStatus").optBoolean("mute", false)
            tv.request("audio/setMute", JSONObject().put("mute", !muted))
        }
        "power_off" -> tv.request("system/turnOff")
        // --- TV apps ---
        "app" -> { launch(APPS[arg] ?: arg); null }
        "app_by_name" -> { launch(findTvApp(arg) ?: throw IllegalStateException("$arg isn't installed on your TV. Install it from the LG Content Store.")); null }
        "apps" -> tv.request("com.webos.applicationManager/listLaunchPoints").optJSONArray("launchPoints")
        "current_app" -> tv.request("com.webos.applicationManager/getForegroundAppInfo").optString("appId")
        "movies" -> { launch(APPS.getValue("browser"), JSONObject().put("target", MOVIES_URL)); null }
        // --- movie night ---
        "trailer" -> {
            val q = URLEncoder.encode("$arg official trailer", "UTF-8")
            launch(APPS.getValue("youtube"), JSONObject().put("contentTarget", "https://www.youtube.com/tv#/search?q=$q"))
            toast("🎬 Trailer: $arg"); null
        }
        "watch" -> watchFilm(arg.substringBefore("|"), arg.substringAfter("|", ""))
        "type" -> tv.request("com.webos.service.ime/insertText", JSONObject().put("text", arg).put("replace", 0))
        "toast" -> { toast(arg); null }
        // --- add new functions above this line ---
        else -> throw IllegalStateException("Unknown command: $cmd")
    }

    /** Functions the web page can call. */
    inner class Bridge {
        @JavascriptInterface
        fun send(callId: String, cmd: String, arg: String) = sendToTv(callId, cmd, arg)

        /** Touchpad: kind is move, click or scroll. Very fast, so no answer is sent back. */
        @JavascriptInterface
        fun pointer(kind: String, dx: Int, dy: Int) {
            val msg = when (kind) {
                "move" -> "type:move\ndx:$dx\ndy:$dy\ndown:0\n\n"
                "scroll" -> "type:scroll\ndx:$dx\ndy:$dy\n\n"
                "click" -> "type:click\n\n"
                else -> return
            }
            if (!tv.pointer(msg)) {
                // Not connected yet: connect in the background, the next touch will work
                lifecycleScope.launch(Dispatchers.IO) { try { tv.connect() } catch (_: Exception) {} }
            }
        }

        @JavascriptInterface
        fun getIp(): String = tv.ip

        @JavascriptInterface
        fun isPaired(): Boolean = tv.paired

        @JavascriptInterface
        fun setIp(ip: String) { tv.ip = ip.trim() }

        @JavascriptInterface
        fun version(): String = packageManager.getPackageInfo(packageName, 0).versionName ?: ""

        /** Looks for LG TVs on the Wi-Fi and answers with their addresses. */
        @JavascriptInterface
        fun findTvs(callId: String) {
            lifecycleScope.launch(Dispatchers.IO) {
                val result = try {
                    JSONObject().put("ok", true).put("data", org.json.JSONArray(Discover.findTvs(this@MainActivity)))
                } catch (e: Exception) {
                    JSONObject().put("ok", false).put("error", e.message ?: "Search failed")
                }
                reply(callId, result)
            }
        }

        /** Downloads your movies page. The page itself reads the films out of it. */
        @JavascriptInterface
        fun loadMovies(callId: String) {
            lifecycleScope.launch(Dispatchers.IO) {
                val prefs = getSharedPreferences("movies", MODE_PRIVATE)
                val result = try {
                    val html = plainHttp.newCall(Request.Builder().url(MOVIES_URL).build()).execute().use { it.body?.string() ?: "" }
                    if (html.contains("data-ck")) prefs.edit().putString("html", html).apply()
                    JSONObject().put("ok", true).put("data", html).put("source", "fresh")
                } catch (e: Exception) {
                    val saved = prefs.getString("html", null)
                    if (saved != null) JSONObject().put("ok", true).put("data", saved).put("source", "saved copy")
                    else JSONObject().put("ok", false).put("error", "Could not load your movies list. Check the internet.")
                }
                withContext(Dispatchers.Main) { reply(callId, result) }
            }
        }
    }
}
