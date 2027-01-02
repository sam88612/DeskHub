package com.deskhub.app.camera

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class HostPollResult(
    val commands: List<CloudRemoteCommand>,
    val rtc: RtcSignalSession?,
    val rtcVersion: Long,
    val viewerActiveUntilMs: Long
)

data class RtcPollResult(
    val rtc: RtcSignalSession?,
    val rtcVersion: Long
)

data class RelayLiveFrame(
    val jpegBytes: ByteArray,
    val seq: Long
)

/**
 * Authenticated realtime relay client talking to our Cloud Run server (`/api/...`)
 * using the user's Firebase ID Token (strict per-uid isolation on the server).
 * Eliminates Firestore read/write quota exhaustion (HTTP 429) for live frames,
 * WebRTC signaling, instant long-poll remote commands, and live device telemetry.
 */
class CamRelayClient(
    private val firebaseClient: CamFirebaseClient,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(28, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val jpegMedia = "image/jpeg".toMediaType()
    private val baseUrl: String get() = "${CamCloudConfig.WEB_VIEWER_URL}/api"

    suspend fun syncDeviceState(
        deviceId: String,
        name: String,
        model: String,
        online: Boolean,
        isStreaming: Boolean,
        isRecording: Boolean,
        lensFacing: String,
        torchOn: Boolean,
        batteryPercent: Int,
        batteryTempC: Double,
        recordingDurationSec: Int,
        lastError: String = "",
        lanStreamUrl: String = "",
        cameraPaused: Boolean = false
    ): Result<CloudCameraDevice> = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject {
                put("name", JsonPrimitive(name.trim().ifBlank { "舊手機監視器" }.take(80)))
                put("model", JsonPrimitive(model.trim().ifBlank { "Android" }.take(80)))
                put("online", JsonPrimitive(online))
                put("isStreaming", JsonPrimitive(isStreaming))
                put("isRecording", JsonPrimitive(isRecording))
                put("lensFacing", JsonPrimitive(if (lensFacing == "front") "front" else "back"))
                put("torchOn", JsonPrimitive(torchOn))
                put("batteryPercent", JsonPrimitive(batteryPercent.coerceIn(-1, 100)))
                put("batteryTempC", JsonPrimitive(batteryTempC.coerceIn(-20.0, 100.0)))
                put("recordingDurationSec", JsonPrimitive(recordingDurationSec.coerceIn(0, 86400)))
                put("lastError", JsonPrimitive(lastError.take(300)))
                put("lanStreamUrl", JsonPrimitive(lanStreamUrl.take(160)))
                put("cameraPaused", JsonPrimitive(cameraPaused))
            }
            val raw = executeJson("POST", "$baseUrl/devices/$deviceId/state", body.toString())
            parseRelayDevice(json.parseToJsonElement(raw).jsonObject)
                ?: error("無法解析裝置狀態")
        }
    }

    suspend fun listDevices(): Result<List<CloudCameraDevice>> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = executeJson("GET", "$baseUrl/devices")
            val obj = json.parseToJsonElement(raw).jsonObject
            val arr = obj["devices"]?.jsonArray ?: return@runCatching emptyList()
            val now = System.currentTimeMillis()
            arr.mapNotNull { parseRelayDevice(it.jsonObject) }
                .sortedWith(
                    compareByDescending<CloudCameraDevice> { it.isEffectivelyOnline(now) }
                        .thenByDescending { it.lastSeenAtMs }
                )
        }
    }

    suspend fun pingViewer(deviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            executeJson("POST", "$baseUrl/devices/$deviceId/ping", "{}")
            Unit
        }
    }

    suspend fun sendCommand(deviceId: String, action: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject { put("action", JsonPrimitive(action)) }
            executeJson("POST", "$baseUrl/devices/$deviceId/cmd", body.toString())
            Unit
        }
    }

    suspend fun hostLongPoll(
        deviceId: String,
        afterRtcVersion: Long,
        waitMs: Long = 15_000L
    ): Result<HostPollResult> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = executeJson(
                "GET",
                "$baseUrl/devices/$deviceId/host-poll?waitMs=$waitMs&afterRtcVersion=$afterRtcVersion"
            )
            val obj = json.parseToJsonElement(raw).jsonObject
            val cmds = obj["commands"]?.jsonArray?.mapNotNull { el ->
                val c = el.jsonObject
                val id = c["commandId"]?.jsonPrimitive?.content.orEmpty()
                val action = c["action"]?.jsonPrimitive?.content.orEmpty()
                if (id.isBlank() || action.isBlank()) null
                else CloudRemoteCommand(
                    commandId = id,
                    action = action,
                    status = c["status"]?.jsonPrimitive?.content ?: "pending",
                    createdAtMs = c["createdAtMs"]?.jsonPrimitive?.longOrNull ?: 0L
                )
            } ?: emptyList()
            val rtcObj = obj["rtc"] as? JsonObject
            val rtc = rtcObj?.let { parseRelayRtc(it) }
            val rtcVer = obj["rtcVersion"]?.jsonPrimitive?.longOrNull ?: afterRtcVersion
            val viewerUntil = obj["viewerActiveUntilMs"]?.jsonPrimitive?.longOrNull ?: 0L
            HostPollResult(cmds, rtc, rtcVer, viewerUntil)
        }
    }

    suspend fun fetchRtcSignal(
        deviceId: String,
        afterRtcVersion: Long = 0L,
        waitMs: Long = 0L
    ): Result<RtcPollResult> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = executeJson(
                "GET",
                "$baseUrl/devices/$deviceId/rtc?waitMs=$waitMs&afterRtcVersion=$afterRtcVersion"
            )
            val obj = json.parseToJsonElement(raw).jsonObject
            val rtcObj = obj["rtc"] as? JsonObject
            RtcPollResult(
                rtc = rtcObj?.let { parseRelayRtc(it) },
                rtcVersion = obj["rtcVersion"]?.jsonPrimitive?.longOrNull ?: afterRtcVersion
            )
        }
    }

    suspend fun writeRtcOffer(
        deviceId: String,
        sessionId: String,
        offerSdp: String,
        viewerCandidatesJson: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject {
                put("mode", JsonPrimitive("offer"))
                put("sessionId", JsonPrimitive(sessionId.take(64)))
                put("offerSdp", JsonPrimitive(offerSdp.take(32_000)))
                put("viewerCandidatesJson", JsonPrimitive(viewerCandidatesJson.take(32_000)))
            }
            executeJson("POST", "$baseUrl/devices/$deviceId/rtc", body.toString())
            Unit
        }
    }

    suspend fun updateRtcViewerCandidates(
        deviceId: String,
        viewerCandidatesJson: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject {
                put("mode", JsonPrimitive("viewer_candidates"))
                put("viewerCandidatesJson", JsonPrimitive(viewerCandidatesJson.take(32_000)))
            }
            executeJson("POST", "$baseUrl/devices/$deviceId/rtc", body.toString())
            Unit
        }
    }

    suspend fun writeRtcAnswer(
        deviceId: String,
        answerSdp: String,
        hostCandidatesJson: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject {
                put("mode", JsonPrimitive("answer"))
                put("answerSdp", JsonPrimitive(answerSdp.take(32_000)))
                put("hostCandidatesJson", JsonPrimitive(hostCandidatesJson.take(32_000)))
            }
            executeJson("POST", "$baseUrl/devices/$deviceId/rtc", body.toString())
            Unit
        }
    }

    suspend fun updateRtcHostCandidates(
        deviceId: String,
        hostCandidatesJson: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject {
                put("mode", JsonPrimitive("host_candidates"))
                put("hostCandidatesJson", JsonPrimitive(hostCandidatesJson.take(32_000)))
            }
            executeJson("POST", "$baseUrl/devices/$deviceId/rtc", body.toString())
            Unit
        }
    }

    suspend fun closeRtcSignal(deviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            executeJson("DELETE", "$baseUrl/devices/$deviceId/rtc")
            Unit
        }
    }

    suspend fun uploadLiveFrameBytes(deviceId: String, jpegBytes: ByteArray): Result<Long> =
        withContext(Dispatchers.IO) {
            runCatching {
                val session = firebaseClient.getValidSession().getOrThrow()
                val req = Request.Builder()
                    .url("$baseUrl/devices/$deviceId/live")
                    .addHeader("Authorization", "Bearer ${session.idToken}")
                    .put(jpegBytes.toRequestBody(jpegMedia))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("即時影格上傳失敗 (HTTP ${resp.code})")
                    val obj = json.parseToJsonElement(raw).jsonObject
                    obj["seq"]?.jsonPrimitive?.longOrNull ?: 0L
                }
            }
        }

    suspend fun fetchLiveFrameBytes(
        deviceId: String,
        afterSeq: Long,
        waitMs: Long = 3_500L
    ): Result<RelayLiveFrame?> = withContext(Dispatchers.IO) {
        runCatching {
            val session = firebaseClient.getValidSession().getOrThrow()
            val req = Request.Builder()
                .url("$baseUrl/devices/$deviceId/live?afterSeq=$afterSeq&waitMs=$waitMs")
                .addHeader("Authorization", "Bearer ${session.idToken}")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 204 || resp.code == 404) return@runCatching null
                if (!resp.isSuccessful) error("讀取即時影格失敗 (HTTP ${resp.code})")
                val bytes = resp.body?.bytes() ?: return@runCatching null
                if (bytes.isEmpty()) return@runCatching null
                val seq = resp.header("X-Frame-Seq")?.toLongOrNull() ?: (afterSeq + 1L)
                RelayLiveFrame(bytes, seq)
            }
        }
    }

    suspend fun deleteLiveFrame(deviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            executeJson("DELETE", "$baseUrl/devices/$deviceId/live")
            Unit
        }
    }

    suspend fun deleteDevice(deviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            executeJson("DELETE", "$baseUrl/devices/$deviceId")
            Unit
        }
    }

    private suspend fun executeJson(method: String, url: String, bodyJson: String? = null): String {
        val session = firebaseClient.getValidSession().getOrThrow()
        val first = runRequest(session.idToken, method, url, bodyJson)
        if (first.first == 401 && session.refreshToken.isNotBlank()) {
            val refreshed = firebaseClient.getValidSession(forceRefresh = true).getOrNull()
            if (refreshed != null && refreshed.idToken != session.idToken) {
                val second = runRequest(refreshed.idToken, method, url, bodyJson)
                if (second.first !in 200..299) error("中繼連線失敗 (HTTP ${second.first})")
                return second.second
            }
        }
        if (first.first !in 200..299) error("中繼連線失敗 (HTTP ${first.first})")
        return first.second
    }

    private fun runRequest(
        idToken: String,
        method: String,
        url: String,
        bodyJson: String?
    ): Pair<Int, String> {
        val builder = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $idToken")
            .addHeader("Accept", "application/json")
        val body = bodyJson?.toRequestBody(jsonMedia)
        when (method) {
            "GET" -> builder.get()
            "POST" -> builder.post(body ?: "{}".toRequestBody(jsonMedia))
            "PUT" -> builder.put(body ?: "{}".toRequestBody(jsonMedia))
            "DELETE" -> builder.delete()
            else -> builder.method(method, body)
        }
        return httpClient.newCall(builder.build()).execute().use { resp ->
            resp.code to resp.body?.string().orEmpty()
        }
    }

    private fun parseRelayDevice(obj: JsonObject): CloudCameraDevice? {
        val deviceId = obj["deviceId"]?.jsonPrimitive?.content.orEmpty()
        if (deviceId.isBlank()) return null
        return CloudCameraDevice(
            deviceId = deviceId,
            name = obj["name"]?.jsonPrimitive?.content?.ifBlank { deviceId } ?: deviceId,
            model = obj["model"]?.jsonPrimitive?.content.orEmpty(),
            online = obj["online"]?.jsonPrimitive?.booleanOrNull ?: false,
            isStreaming = obj["isStreaming"]?.jsonPrimitive?.booleanOrNull ?: false,
            isRecording = obj["isRecording"]?.jsonPrimitive?.booleanOrNull ?: false,
            lensFacing = obj["lensFacing"]?.jsonPrimitive?.content?.ifBlank { "back" } ?: "back",
            torchOn = obj["torchOn"]?.jsonPrimitive?.booleanOrNull ?: false,
            batteryPercent = obj["batteryPercent"]?.jsonPrimitive?.intOrNull ?: -1,
            batteryTempC = obj["batteryTempC"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
            recordingDurationSec = obj["recordingDurationSec"]?.jsonPrimitive?.intOrNull ?: 0,
            lastError = obj["lastError"]?.jsonPrimitive?.content.orEmpty(),
            lanStreamUrl = obj["lanStreamUrl"]?.jsonPrimitive?.content.orEmpty(),
            cameraPaused = obj["cameraPaused"]?.jsonPrimitive?.booleanOrNull ?: false,
            lastSeenAtMs = obj["lastSeenAtMs"]?.jsonPrimitive?.longOrNull ?: 0L,
            viewerActiveUntilMs = obj["viewerActiveUntilMs"]?.jsonPrimitive?.longOrNull ?: 0L
        )
    }

    private fun parseRelayRtc(obj: JsonObject): RtcSignalSession? {
        val sessionId = obj["sessionId"]?.jsonPrimitive?.content.orEmpty()
        if (sessionId.isBlank()) return null
        return RtcSignalSession(
            sessionId = sessionId,
            state = obj["state"]?.jsonPrimitive?.content ?: "closed",
            offerSdp = obj["offerSdp"]?.jsonPrimitive?.content.orEmpty(),
            answerSdp = obj["answerSdp"]?.jsonPrimitive?.content.orEmpty(),
            viewerCandidatesJson = obj["viewerCandidatesJson"]?.jsonPrimitive?.content ?: "[]",
            hostCandidatesJson = obj["hostCandidatesJson"]?.jsonPrimitive?.content ?: "[]",
            updatedAtMs = obj["updatedAtMs"]?.jsonPrimitive?.longOrNull ?: 0L
        )
    }
}
