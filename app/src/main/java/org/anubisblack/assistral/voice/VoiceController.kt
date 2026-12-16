package org.anubisblack.assistral.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Garganta del sistema: TTS es-MX con degradación a es genérico. Si el motor o el idioma no están
 * disponibles, [speak] no hace nada (la UI sigue funcionando); [available] lo refleja.
 */
class VoiceController(context: Context) {

    @Volatile private var tts: TextToSpeech? = null
    @Volatile var available: Boolean = false
        private set

    @Volatile var enabled: Boolean = true

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            val engine = tts
            available = if (status == TextToSpeech.SUCCESS && engine != null) {
                listOf(Locale.forLanguageTag("es-MX"), Locale.forLanguageTag("es")).any { l ->
                    val r = engine.setLanguage(l)
                    r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
                }
            } else {
                false
            }
        }
    }

    fun speak(text: String) {
        if (!enabled || !available) return
        val clean = text.trim().take(MAX_CHARS)
        if (clean.isEmpty()) return
        // FLUSH: una respuesta nueva corta a la anterior en vez de acumular una cola interminable.
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "omega_${System.nanoTime()}")
    }

    fun stop() { tts?.stop() }

    fun shutdown() {
        available = false
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    private companion object { const val MAX_CHARS = 400 }
}
