package org.anubisblack.assistral

import android.content.Context
import org.json.JSONObject

/**
 * ASSISTRAL — configuración soberana del creador (AnubisBlackOrg).
 * Todo lo personalizable vive en assets/app-config.json.
 */
object AssistralConfig {
    lateinit var json: JSONObject
        private set

    fun load(ctx: Context) {
        val stream = ctx.assets.open("app-config.json")
        json = JSONObject(stream.bufferedReader().use { it.readText() })
        stream.close()
    }

    val appName: String get() = json.optString("app_name", "ASSISTRAL")
    val versionLabel: String get() = json.optString("app_label_version", "vΩ.1-ULTRA-MYTHOS")
    val contextTokens: Int get() = json.optJSONObject("model")?.optInt("context_tokens", 2048) ?: 2048
    val nThreads: Int get() = json.optJSONObject("model")?.optInt("n_threads", 4) ?: 4
    val modelUrl: String get() = json.optJSONObject("model")?.optString("url") ?: ""
    val undoWindowMs: Long get() = json.optJSONObject("hitl")?.optLong("undo_window_ms", 5000L) ?: 5000L
    val wifiOnly: Boolean get() = json.optBoolean("download_model_over_wifi_only", true)
    val forgeEnabled: Boolean get() = json.optJSONObject("forge")?.optBoolean("enabled", true) ?: true
}
