package org.anubisblack.core.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

internal fun defaultHttpClient(connectSeconds: Long): OkHttpClient =
    OkHttpClient.Builder()
        .connectTimeout(connectSeconds, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .build()

/**
 * Ejecuta la llamada sin bloquear un hilo y la CANCELA si la corrutina se cancela
 * (antes la conexión quedaba abierta hasta 300 s tras cancelar).
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation {
        try { cancel() } catch (_: Throwable) { }
    }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            // si la corrutina ya se canceló, la respuesta no se entrega: se cierra para no fugar el socket
            cont.resume(response) { response.close() }
        }
    })
}

/**
 * Streaming línea a línea con ciclo de vida correcto:
 *  - SIEMPRE termina: Token* + Done, o un único Error (antes un error HTTP dejaba el Flow abierto para siempre).
 *  - Si el colector cancela, `awaitClose` cancela la llamada HTTP EN ESE MOMENTO, lo que desbloquea la
 *    lectura del socket. (`invokeOnCompletion` no sirve: una corrutina bloqueada en E/S nunca "completa".)
 *  - La lectura bloqueante vive en un hijo en Dispatchers.IO; el productor solo espera el cierre.
 */
internal fun Call.Factory.streamChunks(
    request: Request,
    label: String,
    parseLine: (String) -> StreamEvent
): Flow<LlmChunk> = callbackFlow {
    val call = newCall(request)
    launch(Dispatchers.IO) {
        try {
            channel.pump(call, label, parseLine)
        } finally {
            channel.close()   // el canal se cierra en TODAS las rutas: éxito, error, excepción o cancelación
        }
    }
    awaitClose { call.cancel() }
}

private suspend fun SendChannel<LlmChunk>.pump(call: Call, label: String, parseLine: (String) -> StreamEvent) {
    val response = try {
        call.awaitResponse()
    } catch (e: IOException) {
        currentCoroutineContext().ensureActive()
        send(LlmChunk.Error("$label: ${e.message ?: "sin conexión"}"))
        return
    }
    response.use { resp ->
        if (!resp.isSuccessful) {
            val detail = try { resp.body?.string()?.take(200) } catch (_: IOException) { null }
            send(LlmChunk.Error("$label HTTP ${resp.code}" + if (detail.isNullOrBlank()) "" else ": $detail"))
            return
        }
        val source = resp.body?.source()
        if (source == null) {
            send(LlmChunk.Error("$label: respuesta vacía"))
            return
        }
        val acc = StringBuilder()
        while (true) {
            var failure: IOException? = null
            val line = try { source.readUtf8Line() } catch (e: IOException) { failure = e; null }
            if (failure != null) {
                currentCoroutineContext().ensureActive()   // si fue una cancelación, termina aquí sin emitir
                send(LlmChunk.Error("$label: ${failure.message ?: "conexión interrumpida"}"))
                return
            }
            if (line == null) break
            when (val ev = parseLine(line)) {
                is StreamEvent.Skip -> Unit
                is StreamEvent.Failure -> {
                    send(LlmChunk.Error("$label: ${ev.message}"))
                    return
                }
                is StreamEvent.Data -> {
                    if (ev.text.isNotEmpty()) {
                        acc.append(ev.text)
                        send(LlmChunk.Token(ev.text))
                    }
                    if (ev.done) break
                }
            }
        }
        send(LlmChunk.Done(acc.toString()))
    }
}
