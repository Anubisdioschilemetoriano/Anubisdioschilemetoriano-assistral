package org.anubisblack.assistral

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Descarga del modelo GGUF (aparte del APK, ~1.1 GB).
 * WorkManager + restricción de red configurable (solo Wi-Fi por defecto).
 */
class ModelDownloadWorker(ctx: Context, params: WorkerParameters) :
    CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val url = AssistralConfig.modelUrl
        if (url.isBlank()) return Result.failure()
        val out = File(applicationContext.filesDir, "model.gguf")
        try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 30000
            conn.readTimeout = 60000
            conn.instanceFollowRedirects = true
            conn.connect()
            if (conn.responseCode !in 200..299) {
                return Result.retry()
            }
            conn.inputStream.use { ins ->
                out.outputStream().use { os ->
                    val buf = ByteArray(1 shl 20)
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        os.write(buf, 0, n)
                    }
                }
            }
            if (out.length() < 100_000_000L) return Result.retry() // incompleto
            return Result.success(workDataOf("path" to out.absolutePath))
        } catch (e: Exception) {
            return if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}

object ModelInstaller {
    fun enqueue(ctx: Context) {
        val constraint = Constraints.Builder()
            .setRequiredNetworkType(
                if (AssistralConfig.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            )
            .build()
        val req = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setConstraints(constraint)
            .build()
        WorkManager.getInstance(ctx)
            .enqueueUniqueWork("assistral_model_dl", ExistingWorkPolicy.KEEP, req)
    }
}
