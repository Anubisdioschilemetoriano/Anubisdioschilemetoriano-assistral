package org.anubisblack.assistral.voice

import android.content.Intent
import android.speech.RecognizerIntent

/**
 * STT es-MX vía RecognizerIntent del sistema (sin permiso RECORD_AUDIO propio).
 * Ya no hay `isAvailable`: `SpeechRecognizer.isRecognitionAvailable` devuelve false en Android 11+
 * sin `<queries>` aunque haya reconocedor. Se lanza el intent y se captura ActivityNotFoundException.
 */
object STT {

    fun intent(languageTag: String = "es-MX"): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Habla al operador Anubis…")
        }

    /** Primera hipótesis del resultado, o null. */
    fun extract(data: Intent?): String? =
        data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }
}
