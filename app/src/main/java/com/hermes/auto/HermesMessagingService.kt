package com.hermes.auto

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import kotlinx.coroutines.*

/**
 * Foreground service that handles Android Auto messaging integration.
 *
 * Flow:
 * 1. Android Auto user says "Send a message to Hermes"
 * 2. Google Assistant transcribes speech → text
 * 3. Text arrives here via the messaging intent
 * 4. We forward to Hermes API
 * 5. Response is spoken via TTS and posted as notification
 * 6. Android Auto reads the notification aloud
 */
class HermesMessagingService : Service(), TextToSpeech.OnInitListener {

    companion object {
        private const val TAG = "HermesMsgService"
        private const val CHANNEL_ID = "hermes_auto_channel"
        private const val NOTIFICATION_ID = 1001
        private const val KEY_TEXT_REPLY = "key_text_reply"

        const val ACTION_START = "com.hermes.auto.START"
        const val ACTION_STOP = "com.hermes.auto.STOP"
        const val ACTION_SEND_MESSAGE = "com.hermes.auto.SEND_MESSAGE"
        const val EXTRA_MESSAGE = "message"
    }

    private lateinit var apiClient: HermesApiClient
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Service created")
        apiClient = HermesApiClient(this)
        createNotificationChannel()
        tts = TextToSpeech(this, this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification("Ready", "Hermes Auto is connected"))
        Log.d(TAG, "onStartCommand: ${intent?.action}")

        when (intent?.action) {
            ACTION_START -> {
                // Service already running
            }
            ACTION_STOP -> {
                stopSelf()
            }
            ACTION_SEND_MESSAGE -> {
                val message = intent.getStringExtra(EXTRA_MESSAGE)
                if (!message.isNullOrBlank()) {
                    processMessage(message, startId)
                }
            }
            else -> {
                // Handle messaging intents from Android Auto
                handleMessagingIntent(intent, startId)
            }
        }

        return START_STICKY
    }

    /**
     * Handle incoming messaging intent from Android Auto notification reply.
     */
    private fun handleMessagingIntent(intent: Intent?, startId: Int) {
        val remoteInput = RemoteInput.getResultsFromIntent(intent)
        val message = remoteInput?.getCharSequence(KEY_TEXT_REPLY)?.toString()
            ?: intent?.getStringExtra(EXTRA_MESSAGE)

        if (!message.isNullOrBlank()) {
            processMessage(message, startId)
        }
    }

    /**
     * Process a voice/text message from the user.
     */
    private fun processMessage(message: String, startId: Int) {
        Log.d(TAG, "Processing: $message")
        updateNotification("Thinking...", message)

        serviceScope.launch {
            try {
                val response = apiClient.sendMessage(message)
                Log.d(TAG, "Response: ${response.take(100)}...")

                // Post response as notification → Android Auto reads it aloud
                updateNotification("Hermes", response)

                // Also speak via TTS for audio output
                speakAloud(response)

            } catch (e: Exception) {
                Log.e(TAG, "Error processing message", e)
                val errorMsg = "Sorry, I couldn't reach Hermes. ${e.message}"
                updateNotification("Hermes (Error)", errorMsg)
                speakAloud(errorMsg)
            } finally {
                // Allow service to stop if no pending work
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopSelf(startId)
                }
            }
        }
    }

    // ── Notification Management ────────────────────────────────────────────

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Hermes Auto",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Hermes AI Assistant for Android Auto"
            setShowBadge(true)
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(title: String, text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        // Voice reply action for Android Auto
        val replyIntent = Intent(this, HermesMessagingService::class.java).apply {
            action = ACTION_SEND_MESSAGE
        }
        val replyPendingIntent = PendingIntent.getService(
            this, 1, replyIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val remoteInput = RemoteInput.Builder(KEY_TEXT_REPLY)
            .setLabel("Reply to Hermes...")
            .build()

        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send,
            "Reply",
            replyPendingIntent
        )
            .addRemoteInput(remoteInput)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .build()

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.MessagingStyle(android.app.Person.Builder()
                .setName("You")
                .build())
                .addMessage(text, System.currentTimeMillis(),
                    android.app.Person.Builder().setName("Hermes").build())
            )
            .setContentIntent(openIntent)
            .addAction(replyAction)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .build()
    }

    private fun updateNotification(title: String, text: String) {
        val notification = buildNotification(title, text)
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)
    }

    // ── TTS ────────────────────────────────────────────────────────────────

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = java.util.Locale.US
            ttsReady = true
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {}
                override fun onError(utteranceId: String?) {
                    Log.e(TAG, "TTS error: $utteranceId")
                }
            })
        } else {
            Log.e(TAG, "TTS init failed: $status")
        }
    }

    private fun speakAloud(text: String) {
        if (!ttsReady || tts == null) {
            Log.w(TAG, "TTS not ready, skipping speech")
            return
        }
        val utteranceId = System.currentTimeMillis().toString()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    // ── Lifecycle ──────────────────────────────────────────────────────────

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        tts?.stop()
        tts?.shutdown()
        tts = null
        Log.d(TAG, "Service destroyed")
        super.onDestroy()
    }
}