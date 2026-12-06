package org.anubisblack.assistral

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.MediaRecorder
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService

/**
 * Foreground Service de captura (micrófono/cámara).
 * Obligatorio desde Android 9 para operar en segundo plano.
 */
class MediaService : LifecycleService() {

    companion object {
        const val CHAN = "assistral_omega"
        const val ACTION_START_AUDIO = "org.anubisblack.assistral.START_AUDIO"
        const val ACTION_STOP = "org.anubisblack.assistral.STOP"

        fun startAudio(ctx: Context) {
            val i = Intent(ctx, MediaService::class.java).setAction(ACTION_START_AUDIO)
            androidx.core.content.ContextCompat.startForegroundService(ctx, i)
        }
        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, MediaService::class.java).setAction(ACTION_STOP))
        }
    }

    private var recorder: MediaRecorder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_START_AUDIO -> {
                startInForeground()
                startRecording()
            }
            ACTION_STOP -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHAN, "ASSISTRAL", NotificationManager.IMPORTANCE_LOW)
        )
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notif: Notification = NotificationCompat.Builder(this, CHAN)
            .setContentTitle("ASSISTRAL viga en pie")
            .setContentText("Captura de voz activa · Anubis Black Omega")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pi)
            .build()
        startForeground(1101, notif)
    }

    private fun startRecording() {
        val out = getExternalFilesDir(null)?.resolve("voz_${System.currentTimeMillis()}.m4a")
            ?: return
        recorder = MediaRecorder().apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setOutputFile(out.absolutePath)
            try { prepare(); start() } catch (_: Exception) { stopSelf() }
        }
    }

    override fun onDestroy() {
        recorder?.apply {
            try { stop() } catch (_: Exception) { }
            release()
        }
        recorder = null
        super.onDestroy()
    }
}
