package com.hermes.auto

import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Phone-side UI for Hermes Auto.
 * Supports text input AND voice input (SpeechRecognizer).
 *
 * Session continuity: conversations persist for 60s of inactivity,
 * then auto-reset. Use the "New conversation" button to reset manually.
 */
class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    companion object {
        private const val TAG = "HermesAuto"
        private const val REQUEST_SPEECH = 100
    }

    private lateinit var tts: TextToSpeech
    private lateinit var apiClient: HermesApiClient
    private lateinit var tvStatus: TextView
    private lateinit var tvResponse: TextView
    private lateinit var tvSession: TextView
    private lateinit var etInput: EditText
    private lateinit var btnSend: Button
    private lateinit var btnVoice: ImageButton
    private lateinit var btnNewChat: Button
    private var ttsReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tts = TextToSpeech(this, this)
        apiClient = HermesApiClient(this)

        tvStatus = findViewById(R.id.tvStatus)
        tvResponse = findViewById(R.id.tvResponse)
        tvSession = findViewById(R.id.tvSession)
        etInput = findViewById(R.id.etInput)
        btnSend = findViewById(R.id.btnSend)
        btnVoice = findViewById(R.id.btnVoice)
        btnNewChat = findViewById(R.id.btnNewChat)

        btnSend.setOnClickListener { sendText() }
        btnVoice.setOnClickListener { startVoiceInput() }
        btnNewChat.setOnClickListener { resetConversation() }

        updateSessionStatus()
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: android.content.Intent) {
        if (intent.action == "com.hermes.auto.VOICE_QUERY") {
            val query = intent.getStringExtra("query") ?: return
            etInput.setText(query)
            sendQuery(query)
        }
    }

    private fun resetConversation() {
        apiClient.resetSession()
        tvResponse.text = ""
        tvStatus.text = "New conversation started"
        Toast.makeText(this, "Conversation reset", Toast.LENGTH_SHORT).show()
        updateSessionStatus()
    }

    private fun updateSessionStatus() {
        val seconds = apiClient.secondsSinceLastInteraction()
        tvSession.text = if (seconds < 0L) "No history" else "Last: ${seconds}s ago"
    }

    private fun startVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your request to Hermes...")
        }
        try {
            startActivityForResult(intent, REQUEST_SPEECH)
        } catch (e: Exception) {
            Toast.makeText(this, "Speech recognition not available", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_SPEECH && resultCode == RESULT_OK) {
            val results = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spokenText = results?.get(0) ?: return
            etInput.setText(spokenText)
            sendQuery(spokenText)
        }
    }

    private fun sendText() {
        val text = etInput.text.toString().trim()
        if (text.isEmpty()) return
        sendQuery(text)
    }

    private fun sendQuery(query: String) {
        tvStatus.text = "Thinking..."
        tvResponse.text = ""
        btnSend.isEnabled = false
        btnVoice.isEnabled = false

        lifecycleScope.launch {
            try {
                val response = apiClient.sendMessage(query)
                runOnUiThread {
                    tvStatus.text = "Response received"
                    tvResponse.text = response
                    btnSend.isEnabled = true
                    btnVoice.isEnabled = true
                    etInput.setText("")
                    updateSessionStatus()
                    speak(response)
                }
            } catch (e: Exception) {
                Log.e(TAG, "API error", e)
                runOnUiThread {
                    tvStatus.text = "Error: ${e.message}"
                    btnSend.isEnabled = true
                    btnVoice.isEnabled = true
                    updateSessionStatus()
                }
            }
        }
    }

    // ── TTS ────────────────────────────────────────────────────────────────

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts.setLanguage(Locale.US)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.e(TAG, "TTS language not supported")
            } else {
                ttsReady = true
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {}
                    override fun onError(utteranceId: String?) {}
                })
            }
        }
    }

    fun speak(text: String) {
        if (!ttsReady) return
        val utteranceId = System.currentTimeMillis().toString()
        if (text.length > 4000) {
            val chunks = text.chunked(2000)
            for ((i, chunk) in chunks.withIndex()) {
                tts.speak(chunk, TextToSpeech.QUEUE_ADD, null, "${utteranceId}_$i")
            }
        } else {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }
    }

    override fun onDestroy() {
        tts.stop()
        tts.shutdown()
        super.onDestroy()
    }
}