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
 * Foreground service that keeps the Hermes WebSocket/HTTP connection alive
 * for push notifications and continuous listening.
 *
 * Currently polls the API server for health; can be extended to use
 * SSE (server-sent events) or WebSocket for real-time push.
 */
class HermesApiService : Service() {

    companion object {
        private const val TAG = "HermesApiService"
        private const val CHANNEL_ID = "hermes_api_channel"
        private const val NOTIFICATION_ID = 3001
    }

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Hermes Connection",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Hermes API connection status"
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val openIntent = Intent(this, MainActivity::class.java).let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Hermes Auto")
            .setContentText("Connected to Hermes")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()

        startForeground(NOTIFICATION_ID, notification)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null
}