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
                tv.connect()
                JSONObject().put("ok", true).put("data", runCommand(cmd, arg))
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
        "apps" -> tv.request("com.webos.applicationManager/listLaunchPoints").optJSONArray("launchPoints")
        "current_app" -> tv.request("com.webos.applicationManager/getForegroundAppInfo").optString("appId")
        "movies" -> { launch(APPS.getValue("browser"), JSONObject().put("target", MOVIES_URL)); null }
        // --- movie night ---
        "trailer" -> {
            val q = URLEncoder.encode("$arg official trailer", "UTF-8")
            launch(APPS.getValue("youtube"), JSONObject().put("contentTarget", "https://www.youtube.com/tv#/search?q=$q"))
            toast("🎬 Trailer: $arg"); null
        }
        "netflix_film" -> {
            val title = arg.substringBefore("|")
            val year = arg.substringAfter("|", "")
            val found = try { Where.lookup(title, year) } catch (e: Exception) { null }
            val netflixId = found?.first
            if (netflixId != null) {
                // Netflix's own number for the film: the TV jumps straight to it
                tv.request("system.launcher/launch", JSONObject().put("id", "netflix")
                    .put("contentId", "m=https://www.netflix.com/title/$netflixId&source_type=4"))
                "Opening $title on Netflix. Choose your profile if Netflix asks."
            } else {
                launch(APPS.getValue("netflix"))
                if (found == null) "Opened Netflix. Couldn't check where $title is, so search with 'Type title on TV'."
                else {
                    toast("$title is not on Netflix now")
                    "$title is not on Netflix in the US right now. It's on: " +
                        (found.second.take(4).joinToString(", ").ifEmpty { "nowhere we know of" }) + "."
                }
            }
        }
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
