package org.anubisblack.assistral.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Garganta del sistema: TTS es-MX. El STT lo dispara la UI con
 * RecognizerIntent (usando RECORD_AUDIO solo cuando el operador pisa el micrófono).
 */
class VoiceController(context: Context) {

    private var tts: TextToSpeech? = null
    private var ready = false
    var enabled = true

    init {
        tts = TextToSpeech(context) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts?.language = Locale.forLanguageTag("es-MX")
                tts?.setSpeechRate(1.0f)
                tts?.setPitch(1.0f)
            }
        }
    }

    fun speak(text: String) {
        if (!enabled || !ready) return
        val clean = text.take(400)
        tts?.speak(clean, TextToSpeech.QUEUE_ADD, null, "omega_${System.currentTimeMillis()}")
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
