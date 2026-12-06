package org.anubisblack.assistral

import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * ASSISTRAL — Cabina soberana nativa (vΩ.1-ULTRA-MYTHOS).
 * Cuerpo: tu HTML intacto en assets. Alma: Kotlin + llama.cpp.
 * Puente: addWebMessageListener (origen controlado, sin addJavascriptInterface).
 * MYTHOS FORGE: agente de código local 100% gratuito integrado.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView

    private val capabilityReply = JSONObject().apply {
        put("native", true)
        put("llm", false)
        put("camera", true)
        put("mic", true)
        put("saf", true)
        put("hitl", true)
        put("audit", true)
        put("forge", true)
        put("version", AssistralConfig.versionLabel)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AssistralConfig.load(this)
        CodeAgent.workspace(this)

        webView = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.allowFileAccess = true
            try {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(this, true)
            } catch (_: Exception) { }
            WebView.setWebContentsDebuggingEnabled(false)
        }
        setContentView(webView)
        installBridge()
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, req: WebResourceRequest): Boolean {
                return req.url.scheme !in setOf("file", "data", "about")
            }
            override fun onPageFinished(view: WebView, url: String) {
                try {
                    val js = assets.open("anubis_bridge.js").bufferedReader().use { it.readText() }
                    view.evaluateJavascript(js, null)
                } catch (_: Exception) { }
                super.onPageFinished(view, url)
            }
        }
        webView.loadUrl("file:///android_asset/assistral_os.html")
        ensureModel()
    }

    override fun onDestroy() {
        if (LlmEngine.isLoaded()) LlmEngine.freeModel()
        super.onDestroy()
    }

    private fun ensureModel() {
        val model = File(filesDir, "model.gguf")
        Executors.newSingleThreadExecutor().execute {
            if (model.exists() && model.length() > 100_000_000L) {
                val ok = try {
                    LlmEngine.loadModel(model.absolutePath, AssistralConfig.contextTokens, AssistralConfig.nThreads)
                } catch (_: UnsatisfiedLinkError) { false }
                capabilityReply.put("llm", ok)
            } else {
                ModelInstaller.enqueue(this)
            }
        }
    }

    private fun installBridge() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        val listener = WebViewCompat.WebMessageListener { _, message, _, _, reply ->
            try {
                val req = JSONObject(message.data)
                val cmd = req.optString("cmd")
                val scope = req.optString("scope", "destructive")
                val payload = req.optString("payload")
                val res = JSONObject().apply { put("id", req.optString("id")) }

                when (cmd) {
                    "capabilities" -> {
                        res.put("ok", true).put("caps", capabilityReply.toString())
                    }
                    "audit_read" -> {
                        val lines = AuditLog.readAll(this@MainActivity).takeLast(200)
                        res.put("ok", true).put("lines", lines.joinToString("\n"))
                    }
                    "saf_open" -> {
                        startActivityForResult(SafManager.openDocumentIntent(), 4242)
                        res.put("ok", true)
                    }
                    "hitl_request" -> {
                        HitlGuard.request(this@MainActivity, scope) { approval ->
                            val r = JSONObject().apply {
                                put("id", req.optString("id"))
                                put("ok", approval.granted)
                                put("granted_by", approval.reason)
                            }
                            reply.postMessage(WebMessageCompat(r.toString()))
                        }
                        return@WebMessageListener
                    }
                    "mic_start" -> {
                        if (hasMicPermission()) {
                            MediaService.startAudio(this); res.put("ok", true)
                        } else {
                            requestMic(); res.put("ok", false).put("err", "permiso RECORD_AUDIO")
                        }
                    }
                    "mic_stop" -> { MediaService.stop(this); res.put("ok", true) }

                    "forge_list" -> {
                        res.put("ok", true)
                            .put("files", CodeAgent.list(this@MainActivity).joinToString("\n"))
                    }
                    "forge_read" -> {
                        val t = CodeAgent.read(this@MainActivity, payload)
                        if (t != null) res.put("ok", true).put("content", t)
                        else res.put("ok", false).put("err", "fuera del forge o inexistente")
                    }
                    "forge_write" -> {
                        val w = JSONObject(payload)
                        val path = w.optString("path")
                        val content = w.optString("content")
                        val prev = CodeAgent.read(this@MainActivity, path) ?: ""
                        HitlGuard.request(this@MainActivity, "write:forge:$path") { approval ->
                            if (!approval.granted) {
                                val r = JSONObject().apply {
                                    put("id", req.optString("id"))
                                    put("ok", false).put("err", "HITL denegado")
                                }
                                reply.postMessage(WebMessageCompat(r.toString()))
                            } else {
                                CodeAgent.snapshotForUndo(this@MainActivity, path)
                                val ok = CodeAgent.write(this@MainActivity, path, content)
                                val r = JSONObject().apply {
                                    put("id", req.optString("id"))
                                    put("ok", ok)
                                    put("diff", CodeAgent.diff(prev, content))
                                    put("undo", true)
                                }
                                reply.postMessage(WebMessageCompat(r.toString()))
                            }
                        }
                        return@WebMessageListener
                    }
                    "forge_undo" -> {
                        res.put("ok", CodeAgent.undoLast(this@MainActivity))
                    }
                    "forge_system_prompt" -> {
                        res.put("ok", true).put("prompt", CodeAgent.systemPrompt(this@MainActivity))
                    }
                    "forge_run" -> {
                        if (!AssistralConfig.forgeEnabled) {
                            res.put("ok", false).put("err", "forge deshabilitado en config")
                        } else {
                            val actions = CodeAgent.parseAgentOutput(payload)
                            val report = CodeAgent.executeActions(this@MainActivity, actions) { }
                            res.put("ok", true).put("report", report.toString())
                        }
                    }

                    "llm_generate" -> {
                        if (!LlmEngine.isLoaded()) {
                            res.put("ok", false).put("err", "modelo no cargado")
                        } else {
                            res.put("ok", true).put("stream", "tokens")
                            Executors.newSingleThreadExecutor().execute {
                                LlmEngine.startCompletion(payload)
                                while (true) {
                                    val tok = LlmEngine.nextToken() ?: break
                                    val st = JSONObject().apply {
                                        put("id", req.optString("id"))
                                        put("token", tok)
                                    }
                                    reply.postMessage(WebMessageCompat(st.toString()))
                                }
                                reply.postMessage(WebMessageCompat(JSONObject().apply {
                                    put("id", req.optString("id")); put("done", true)
                                }.toString()))
                            }
                        }
                    }
                    else -> res.put("ok", false).put("err", "cmd desconocido: $cmd")
                }
                AuditLog.append(this, "BRIDGE", cmd)
                reply.postMessage(WebMessageCompat(res.toString()))
            } catch (e: Exception) {
                // nada escapa del puente
            }
        }
        try {
            WebViewCompat.addWebMessageListener(
                webView, "AnubisNative",
                setOf("file://"), listener
            )
        } catch (_: Exception) { }
    }

    private fun sendToJs(o: JSONObject) {
        webView.evaluateJavascript(
            "window.dispatchEvent(new MessageEvent('AnubisEvent',{data:" + o + "}));", null
        )
    }

    private fun hasMicPermission() =
        androidx.core.content.ContextCompat.checkSelfPermission(
            this, android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun requestMic() {
        androidx.core.app.ActivityCompat.requestPermissions(
            this, arrayOf(android.Manifest.permission.RECORD_AUDIO), 77
        )
    }

    override fun onRequestPermissionsResult(
        code: Int, perms: Array<String>, results: IntArray
    ) {
        super.onRequestPermissionsResult(code, perms, results)
        if (code == 77 && results.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            MediaService.startAudio(this)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, res: Int, data: android.content.Intent?) {
        super.onActivityResult(code, res, data)
        if (code == 4242 && res == RESULT_OK && data?.data != null) {
            val uri = data.data!!
            SafManager.persistPermission(this, uri)
            val name = SafManager.fileName(this, uri) ?: "archivo"
            val text = SafManager.readText(this, uri)
            sendToJs(JSONObject().apply {
                put("saf_file", true)
                put("name", name)
                put("text", text ?: "")
            })
        }
    }
}
