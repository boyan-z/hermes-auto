package com.hermes.auto

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log

/**
 * Lightweight foreground service for TTS audio playback.
 * Ensures Android doesn't kill audio output during responses.
 */
class TtsPlaybackService : Service() {

    companion object {
        private const val TAG = "TtsPlayback"
        private const val CHANNEL_ID = "hermes_tts_channel"
        private const val NOTIFICATION_ID = 2001
    }

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Hermes Voice",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Hermes voice output"
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Hermes Auto")
            .setContentText("Voice assistant active")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .build()

        startForeground(NOTIFICATION_ID, notification)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null
}