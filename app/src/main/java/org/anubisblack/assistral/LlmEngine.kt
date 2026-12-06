package org.anubisblack.assistral

/**
 * Bridge JNI hacia llama.cpp. La librería nativa (libassistral_llm.so)
 * se construye con NDK + CMake; llama.cpp se descarga y enlaza en build
 * vía CMake FetchContent.
 */
object LlmEngine {
    init { System.loadLibrary("assistral_llm") }

    /** Carga el modelo GGUF con memory mapping. true si exitoso. */
    external fun loadModel(path: String, contextTokens: Int, nThreads: Int): Boolean

    /** Inferencia streaming: emite tokens por callback nativo → Kotlin. */
    external fun startCompletion(prompt: String)
    /** Devuelve el siguiente token generado o null si terminó. */
    external fun nextToken(): String?
    /** Libera memoria nativa. Obligatorio al destruir la app. */
    external fun freeModel()

    external fun isLoaded(): Boolean
}
