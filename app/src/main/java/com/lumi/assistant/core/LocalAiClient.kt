package com.lumi.assistant.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class LocalAiClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun send(baseUrl: String, messages: List<ChatMessage>): String = withContext(Dispatchers.IO) {
        val normalized = baseUrl.trim().trimEnd('/')
        require(normalized.startsWith("http://") || normalized.startsWith("https://")) {
            "Адрес сервера должен начинаться с http:// или https://"
        }

        val messageArray = JSONArray()
        messageArray.put(
            JSONObject()
                .put("role", "system")
                .put("content", "Ты LUMI — локальный ИИ-помощник. Отвечай на русском языке, ясно и доброжелательно.")
        )
        messages.forEach { message ->
            messageArray.put(JSONObject().put("role", message.role).put("content", message.content))
        }

        val payload = JSONObject()
            .put("model", "local-model")
            .put("messages", messageArray)
            .put("temperature", 0.7)

        val request = Request.Builder()
            .url("$normalized/chat/completions")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Content-Type", "application/json")
            .build()

        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Сервер ответил HTTP " + response.code + ": " + body.take(300))
            }
            val json = JSONObject(body)
            json.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Сервер ответил, но формат ответа не распознан.")
        }
    }
}
