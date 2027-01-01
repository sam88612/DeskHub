package com.deskhub.app.battery

import com.deskhub.app.data.DeskHubSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class WebhookLogEntry(
    val timestamp: String,
    val action: String,
    val success: Boolean,
    val detail: String
)

class SmartPlugController(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()
) {
    private val _logs = MutableStateFlow<List<WebhookLogEntry>>(emptyList())
    val logs: StateFlow<List<WebhookLogEntry>> = _logs.asStateFlow()

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    suspend fun triggerTurnOff(settings: DeskHubSettings, reason: String): Boolean {
        return executeWebhook(
            actionLabel = "断电 ($reason)",
            url = settings.webhookOffUrl.trim(),
            method = settings.webhookOffMethod.trim().uppercase(Locale.US).ifBlank { "POST" },
            rawHeaders = settings.webhookOffHeaders,
            body = settings.webhookOffBody
        )
    }

    suspend fun triggerTurnOn(settings: DeskHubSettings, reason: String): Boolean {
        return executeWebhook(
            actionLabel = "通电 ($reason)",
            url = settings.webhookOnUrl.trim(),
            method = settings.webhookOnMethod.trim().uppercase(Locale.US).ifBlank { "POST" },
            rawHeaders = settings.webhookOnHeaders,
            body = settings.webhookOnBody
        )
    }

    suspend fun triggerCustomWebhook(
        actionLabel: String,
        url: String,
        method: String,
        headers: String,
        body: String
    ): Boolean {
        return executeWebhook(
            actionLabel = actionLabel,
            url = url.trim(),
            method = method.trim().uppercase(Locale.US).ifBlank { "POST" },
            rawHeaders = headers,
            body = body
        )
    }

    private suspend fun executeWebhook(
        actionLabel: String,
        url: String,
        method: String,
        rawHeaders: String,
        body: String
    ): Boolean = withContext(Dispatchers.IO) {
        if (url.isBlank()) {
            appendLog(actionLabel, false, "未配置 Webhook URL")
            return@withContext false
        }

        val requestBuilder = try {
            Request.Builder().url(url)
        } catch (e: IllegalArgumentException) {
            appendLog(actionLabel, false, "URL 格式无效: ${e.message}")
            return@withContext false
        }

        rawHeaders.lines()
            .map { it.trim() }
            .filter { it.contains(":") }
            .forEach { line ->
                val idx = line.indexOf(":")
                val key = line.substring(0, idx).trim()
                val value = line.substring(idx + 1).trim()
                if (key.isNotEmpty()) {
                    requestBuilder.addHeader(key, value)
                }
            }

        val jsonMediaType = "application/json; charset=utf-8".toMediaType()
        when (method) {
            "GET" -> requestBuilder.get()
            "PUT" -> requestBuilder.put(body.toRequestBody(jsonMediaType))
            "DELETE" -> {
                if (body.isBlank()) requestBuilder.delete()
                else requestBuilder.delete(body.toRequestBody(jsonMediaType))
            }
            else -> requestBuilder.post(body.toRequestBody(jsonMediaType))
        }

        runCatching {
            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                val ok = response.isSuccessful
                val detail = "HTTP ${response.code} ${response.message}"
                appendLog(actionLabel, ok, detail)
                ok
            }
        }.getOrElse { ex ->
            appendLog(actionLabel, false, "网络异常: ${ex.message ?: ex.javaClass.simpleName}")
            false
        }
    }

    private fun appendLog(action: String, success: Boolean, detail: String) {
        val entry = WebhookLogEntry(
            timestamp = timeFormat.format(Date()),
            action = action,
            success = success,
            detail = detail
        )
        _logs.value = (listOf(entry) + _logs.value).take(20)
    }
}
