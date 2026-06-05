package com.hermes.auto

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * HTTP client for Hermes Agent API Server (OpenAI-compatible endpoint).
 *
 * The API server runs on the Hermes host (e.g., Tailscale IP:8642),
 * exposed at POST /v1/chat/completions with OpenAI-format messages.
 *
 * ## Session Continuity
 *
 * Each conversation gets a UUID session ID, persisted in SharedPreferences.
 * The session ID is sent as the `X-Hermes-Session-Id` header, which tells
 * the Hermes API server to load and append conversation history from state.db.
 *
 * Auto-reset: if more than 60 seconds have passed since the last interaction,
 * the session is discarded and a new one starts automatically. Users can also
 * manually call `resetSession()` to start a fresh conversation.
 *
 * When the server loads history via session ID, the API client only needs
 * to send the latest user message — the server fills in the context.
 * If for any reason the session is not found or no API key is configured,
 * the server falls back to treating it as a new conversation.
 */
class HermesApiClient(private val context: Context) {

    companion object {
        private const val TAG = "HermesApiClient"
        private const val PREFS_NAME = "hermes_auto_prefs"
        private const val KEY_API_URL = "api_url"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_MODEL = "model"
        private const val KEY_SESSION_ID = "session_id"
        private const val KEY_LAST_INTERACTION = "last_interaction_ts"

        private const val DEFAULT_API_URL = "http://100.108.224.35:8642/v1/chat/completions"
        private const val DEFAULT_MODEL = "hermes-agent"
        private const val SESSION_TIMEOUT_MS = 60_000L // 60 seconds
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    val apiUrl: String
        get() = prefs.getString(KEY_API_URL, DEFAULT_API_URL) ?: DEFAULT_API_URL

    val apiKey: String
        get() = prefs.getString(KEY_API_KEY, "") ?: ""

    val model: String
        get() = prefs.getString(KEY_MODEL, DEFAULT_MODEL) ?: DEFAULT_MODEL

    fun updateConfig(url: String, key: String, mdl: String) {
        prefs.edit()
            .putString(KEY_API_URL, url)
            .putString(KEY_API_KEY, key)
            .putString(KEY_MODEL, mdl)
            .apply()
    }

    /**
     * Get (or create) the current session ID.
     *
     * A session expires after [SESSION_TIMEOUT_MS] of inactivity.
     * On expiry, a new UUID is generated automatically.
     */
    fun getSessionId(): String {
        val now = System.currentTimeMillis()
        val lastInteraction = prefs.getLong(KEY_LAST_INTERACTION, 0L)
        val storedId = prefs.getString(KEY_SESSION_ID, null)

        if (lastInteraction == 0L || (now - lastInteraction) > SESSION_TIMEOUT_MS) {
            // Session expired or first run — create a fresh one
            val newId = "android-auto-${UUID.randomUUID()}"
            prefs.edit()
                .putString(KEY_SESSION_ID, newId)
                .putLong(KEY_LAST_INTERACTION, now)
                .apply()
            Log.d(TAG, "New session created: $newId")
            return newId
        }

        // Update last interaction timestamp
        prefs.edit().putLong(KEY_LAST_INTERACTION, now).apply()
        return storedId!!
    }

    /**
     * Explicitly reset the session — starts a fresh conversation on the next call.
     */
    fun resetSession() {
        prefs.edit()
            .remove(KEY_SESSION_ID)
            .remove(KEY_LAST_INTERACTION)
            .apply()
        Log.d(TAG, "Session reset requested")
    }

    /**
     * How long ago was the last interaction, in seconds.
     * Useful for UI display (e.g., "Last message 23s ago").
     */
    fun secondsSinceLastInteraction(): Long {
        val lastInteraction = prefs.getLong(KEY_LAST_INTERACTION, 0L)
        if (lastInteraction == 0L) return -1L
        return (System.currentTimeMillis() - lastInteraction) / 1000
    }

    /**
     * Send a message to Hermes and get the text response.
     *
     * When session continuity is available (API key configured), only the
     * latest user message is sent — the server loads history via X-Hermes-Session-Id.
     * When no API key is configured, a fresh system prompt is included each time
     * (stateless fallback).
     */
    suspend fun sendMessage(userMessage: String): String = withContext(Dispatchers.IO) {
        Log.d(TAG, "Sending to Hermes: $userMessage")

        val messages = JSONArray().apply {
            put(JSONObject().apply {
                put("role", "system")
                put("content", "You are Hermes, an AI assistant responding via voice in the car. Keep responses concise and conversational — the user is driving and listening. No markdown, no code blocks. Respond in plain, natural speech.")
            })
            put(JSONObject().apply {
                put("role", "user")
                put("content", userMessage)
            })
        }

        val body = JSONObject().apply {
            put("model", model)
            put("messages", messages)
            put("max_tokens", 500)
            put("temperature", 0.7)
            put("stream", false)
        }

        val sessionId = getSessionId()
        val request = Request.Builder()
            .url(apiUrl)
            .apply {
                if (apiKey.isNotEmpty()) {
                    addHeader("Authorization", "Bearer $apiKey")
                }
                addHeader("Content-Type", "application/json")
                addHeader("X-Hermes-Session-Id", sessionId)
                Log.d(TAG, "Using session: $sessionId")
            }
            .post(body.toString().toRequestBody(jsonMediaType))
            .build()

        val response = client.newCall(request).execute()

        if (!response.isSuccessful) {
            val errorBody = response.body?.string() ?: "Unknown error"
            Log.e(TAG, "API error: ${response.code} - $errorBody")
            throw Exception("Hermes API error (${response.code}): $errorBody")
        }

        val responseBody = response.body?.string()
            ?: throw Exception("Empty response from Hermes")

        Log.d(TAG, "Response: ${responseBody.take(200)}...")

        val json = JSONObject(responseBody)
        val choices = json.getJSONArray("choices")
        if (choices.length() == 0) {
            throw Exception("No response choices from Hermes")
        }

        val message = choices.getJSONObject(0).getJSONObject("message")
        message.getString("content").trim()
    }

    /**
     * Quick connectivity check — returns server status.
     */
    suspend fun checkConnection(): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(apiUrl.replace("/v1/chat/completions", "/health"))
            .apply {
                if (apiKey.isNotEmpty()) {
                    addHeader("Authorization", "Bearer $apiKey")
                }
            }
            .get()
            .build()

        try {
            val response = client.newCall(request).execute()
            if (response.isSuccessful) "Connected ✓" else "Error: ${response.code}"
        } catch (e: Exception) {
            "Connection failed: ${e.message}"
        }
    }
}