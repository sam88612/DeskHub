package com.deskhub.app.camera

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

data class CloudCameraDevice(
    val deviceId: String,
    val name: String,
    val model: String,
    val online: Boolean,
    val isStreaming: Boolean,
    val isRecording: Boolean,
    val lensFacing: String,
    val torchOn: Boolean,
    val batteryPercent: Int,
    val batteryTempC: Double,
    val recordingDurationSec: Int,
    val lastError: String = "",
    val lanStreamUrl: String = "",
    val cameraPaused: Boolean = false,
    val lastSeenAtMs: Long = 0L,
    val viewerActiveUntilMs: Long = 0L
) {
    fun isEffectivelyOnline(nowMs: Long = System.currentTimeMillis()): Boolean {
        return online && (nowMs - lastSeenAtMs) < 60_000L
    }

    fun isViewerActive(nowMs: Long = System.currentTimeMillis()): Boolean {
        return viewerActiveUntilMs > nowMs
    }
}

data class CloudLiveFrame(
    val frameBase64: String,
    val seq: Long,
    val width: Int,
    val height: Int,
    val lensFacing: String,
    val isRecording: Boolean,
    val torchOn: Boolean,
    val capturedAtMs: Long
)

data class CloudRemoteCommand(
    val commandId: String,
    val action: String,
    val status: String,
    val resultMessage: String = "",
    val createdAtMs: Long = 0L
)

data class CloudMediaCapture(
    val captureId: String,
    val type: String,
    val thumbnailBase64: String? = null,
    val localPath: String? = null,
    val durationSec: Int = 0,
    val createdAtMs: Long = 0L
)

data class RtcSignalSession(
    val sessionId: String,
    val state: String,
    val offerSdp: String = "",
    val answerSdp: String = "",
    val viewerCandidatesJson: String = "[]",
    val hostCandidatesJson: String = "[]",
    val updatedAtMs: Long = 0L
)

class CamFirebaseClient(
    private val sessionStore: CamSessionStore,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val tokenMutex = Mutex()

    private val docsBaseUrl: String
        get() = "https://firestore.googleapis.com/v1/projects/${CamCloudConfig.PROJECT_ID}/databases/${CamCloudConfig.DATABASE_ID}/documents"

    suspend fun getValidSession(forceRefresh: Boolean = false): Result<CamAuthSession> =
        tokenMutex.withLock {
            withContext(Dispatchers.IO) {
                runCatching {
                    val current = sessionStore.loadSession()
                    require(current.isSignedIn) { "尚未登入 Google 帳號" }

                    val needsRefresh = forceRefresh ||
                        current.idToken.isBlank() ||
                        System.currentTimeMillis() >= current.tokenExpiresAtMs - 180_000L

                    if (!needsRefresh) {
                        return@runCatching current
                    }

                    require(current.refreshToken.isNotBlank()) { "登入憑證已過期，請重新登入 Google 帳號" }

                    val form = FormBody.Builder()
                        .add("grant_type", "refresh_token")
                        .add("refresh_token", current.refreshToken)
                        .build()

                    val req = Request.Builder()
                        .url("https://securetoken.googleapis.com/v1/token?key=${CamCloudConfig.API_KEY}")
                        .post(form)
                        .build()

                    httpClient.newCall(req).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            error("Google 憑證更新失敗 (HTTP ${resp.code})")
                        }
                        val obj = json.parseToJsonElement(raw).jsonObject
                        val newIdToken = obj["id_token"]?.jsonPrimitive?.content.orEmpty()
                        val newRefresh = obj["refresh_token"]?.jsonPrimitive?.content
                            ?.ifBlank { current.refreshToken }
                            ?: current.refreshToken
                        val expiresInSec = obj["expires_in"]?.jsonPrimitive?.content?.toLongOrNull() ?: 3600L
                        require(newIdToken.isNotBlank()) { "無法取得有效 Firebase Token" }

                        val updated = current.copy(
                            idToken = newIdToken,
                            refreshToken = newRefresh,
                            tokenExpiresAtMs = System.currentTimeMillis() + expiresInSec * 1000L
                        )
                        sessionStore.saveSession(updated)
                        updated
                    }
                }
            }
        }

    suspend fun upsertUserProfile(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val session = getValidSession().getOrThrow()
            val nowIso = isoNow()
            val fields = buildJsonObject {
                put("uid", fsString(session.uid))
                put("displayName", fsString(session.displayName.take(100)))
                put("updatedAt", fsTimestamp(nowIso))
            }
            val body = buildJsonObject { put("fields", fields) }
            executeAuthorized(
                session = session,
                method = "PATCH",
                url = "$docsBaseUrl/users/${session.uid}",
                bodyJson = body.toString()
            )
            Unit
        }
    }

    /**
     * Sends camera heartbeat and returns the latest server-side [CloudCameraDevice]
     * (including `viewerActiveUntilMs` so the camera knows if any viewer is watching).
     */
    suspend fun syncCameraDeviceState(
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
            val session = getValidSession().getOrThrow()
            val nowIso = isoNow()
            val cleanLens = if (lensFacing == "front") "front" else "back"
            val cleanName = name.trim().ifBlank { "舊手機監視器" }.take(80)
            val cleanModel = model.trim().ifBlank { "Android" }.take(80)
            val cleanBattery = batteryPercent.coerceIn(-1, 100)
            val cleanTemp = batteryTempC.coerceIn(-20.0, 100.0)
            val cleanRecSec = recordingDurationSec.coerceIn(0, 86400)
            val cleanErr = lastError.take(300)
            val cleanLanUrl = lanStreamUrl.take(160)

            val mutableFields = buildJsonObject {
                put("name", fsString(cleanName))
                put("model", fsString(cleanModel))
                put("online", fsBool(online))
                put("isStreaming", fsBool(isStreaming))
                put("isRecording", fsBool(isRecording))
                put("lensFacing", fsString(cleanLens))
                put("torchOn", fsBool(torchOn))
                put("batteryPercent", fsInt(cleanBattery.toLong()))
                put("batteryTempC", fsDouble(cleanTemp))
                put("recordingDurationSec", fsInt(cleanRecSec.toLong()))
                put("lastError", fsString(cleanErr))
                put("lanStreamUrl", fsString(cleanLanUrl))
                put("cameraPaused", fsBool(cameraPaused))
                put("lastSeenAt", fsTimestamp(nowIso))
                put("updatedAt", fsTimestamp(nowIso))
            }

            val maskParams = listOf(
                "name", "model", "online", "isStreaming", "isRecording",
                "lensFacing", "torchOn", "batteryPercent", "batteryTempC",
                "recordingDurationSec", "lastError", "lanStreamUrl", "cameraPaused", "lastSeenAt", "updatedAt"
            ).joinToString("&") { "updateMask.fieldPaths=$it" }

            val docUrl = "$docsBaseUrl/users/${session.uid}/devices/$deviceId"
            val existingResp = executeAuthorizedRaw(
                session = session,
                method = "GET",
                url = docUrl
            )

            val responseJson = if (existingResp.code == 404) {
                // Device does not exist yet — create with immutable fields (ownerId, deviceId, createdAt)
                val fullFields = buildJsonObject {
                    put("ownerId", fsString(session.uid))
                    put("deviceId", fsString(deviceId))
                    put("name", fsString(cleanName))
                    put("model", fsString(cleanModel))
                    put("online", fsBool(online))
                    put("isStreaming", fsBool(isStreaming))
                    put("isRecording", fsBool(isRecording))
                    put("lensFacing", fsString(cleanLens))
                    put("torchOn", fsBool(torchOn))
                    put("batteryPercent", fsInt(cleanBattery.toLong()))
                    put("batteryTempC", fsDouble(cleanTemp))
                    put("recordingDurationSec", fsInt(cleanRecSec.toLong()))
                    put("lastError", fsString(cleanErr))
                    put("lanStreamUrl", fsString(cleanLanUrl))
                    put("cameraPaused", fsBool(cameraPaused))
                    put("lastSeenAt", fsTimestamp(nowIso))
                    put("createdAt", fsTimestamp(nowIso))
                    put("updatedAt", fsTimestamp(nowIso))
                }
                executeAuthorized(
                    session = session,
                    method = "POST",
                    url = "$docsBaseUrl/users/${session.uid}/devices?documentId=$deviceId",
                    bodyJson = buildJsonObject { put("fields", fullFields) }.toString()
                )
            } else if (existingResp.isSuccessful) {
                executeAuthorized(
                    session = session,
                    method = "PATCH",
                    url = "$docUrl?$maskParams",
                    bodyJson = buildJsonObject { put("fields", mutableFields) }.toString()
                )
            } else {
                error("同步裝置狀態失敗 (HTTP ${existingResp.code}): ${existingResp.body.take(180)}")
            }

            parseCameraDevice(json.parseToJsonElement(responseJson).jsonObject)
                ?: error("無法解析裝置回傳資料")
        }
    }

    suspend fun uploadLiveFrame(
        deviceId: String,
        frameBase64: String,
        seq: Long,
        width: Int,
        height: Int,
        lensFacing: String,
        isRecording: Boolean,
        torchOn: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val session = getValidSession().getOrThrow()
            require(frameBase64.length <= 450_000) { "影格檔案超過大小限制" }
            val fields = buildJsonObject {
                put("ownerId", fsString(session.uid))
                put("deviceId", fsString(deviceId))
                put("frameBase64", fsString(frameBase64))
                put("seq", fsInt(seq.coerceAtLeast(0L)))
                put("width", fsInt(width.coerceIn(1, 4096).toLong()))
                put("height", fsInt(height.coerceIn(1, 4096).toLong()))
                put("lensFacing", fsString(if (lensFacing == "front") "front" else "back"))
                put("isRecording", fsBool(isRecording))
                put("torchOn", fsBool(torchOn))
                put("capturedAt", fsTimestamp(isoNow()))
            }
            executeAuthorized(
                session = session,
                method = "PATCH",
                url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId/live/current",
                bodyJson = buildJsonObject { put("fields", fields) }.toString()
            )
            Unit
        }
    }

    suspend fun deleteLiveFrame(deviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val session = getValidSession().getOrThrow()
            val resp = executeAuthorizedRaw(
                session = session,
                method = "DELETE",
                url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId/live/current"
            )
            if (!resp.isSuccessful && resp.code != 404) {
                error("清除即時影格失敗 (HTTP ${resp.code})")
            }
            Unit
        }
    }

    suspend fun fetchPendingCommands(deviceId: String): Result<List<CloudRemoteCommand>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val session = getValidSession().getOrThrow()
                val queryBody = buildJsonObject {
                    put(
                        "structuredQuery",
                        buildJsonObject {
                            put(
                                "from",
                                buildJsonArray {
                                    add(buildJsonObject { put("collectionId", JsonPrimitive("commands")) })
                                }
                            )
                            put(
                                "where",
                                buildJsonObject {
                                    put(
                                        "fieldFilter",
                                        buildJsonObject {
                                            put(
                                                "field",
                                                buildJsonObject { put("fieldPath", JsonPrimitive("status")) }
                                            )
                                            put("op", JsonPrimitive("EQUAL"))
                                            put("value", fsString("pending"))
                                        }
                                    )
                                }
                            )
                            put("limit", JsonPrimitive(25))
                        }
                    )
                }
                val raw = executeAuthorized(
                    session = session,
                    method = "POST",
                    url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId:runQuery",
                    bodyJson = queryBody.toString()
                )
                parseRunQueryDocuments(raw)
                    .mapNotNull { parseRemoteCommand(it) }
                    .filter { it.status == "pending" }
                    .sortedBy { it.createdAtMs }
            }
        }

    suspend fun markCommandExecuted(
        deviceId: String,
        commandId: String,
        success: Boolean,
        resultMessage: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val session = getValidSession().getOrThrow()
            val fields = buildJsonObject {
                put("status", fsString(if (success) "done" else "failed"))
                put("resultMessage", fsString(resultMessage.take(300)))
                put("executedAt", fsTimestamp(isoNow()))
            }
            val mask = "updateMask.fieldPaths=status&updateMask.fieldPaths=resultMessage&updateMask.fieldPaths=executedAt"
            executeAuthorized(
                session = session,
                method = "PATCH",
                url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId/commands/$commandId?$mask",
                bodyJson = buildJsonObject { put("fields", fields) }.toString()
            )
            // Clean up finished command doc so /commands never bloats over time
            runCatching {
                executeAuthorizedRaw(
                    session = session,
                    method = "DELETE",
                    url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId/commands/$commandId"
                )
            }
            Unit
        }
    }

    suspend fun uploadCaptureRecord(
        deviceId: String,
        type: String,
        thumbnailBase64: String? = null,
        localPath: String? = null,
        durationSec: Int? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val session = getValidSession().getOrThrow()
            val cleanType = if (type == "video") "video" else "photo"
            val fields = buildJsonObject {
                put("ownerId", fsString(session.uid))
                put("deviceId", fsString(deviceId))
                put("type", fsString(cleanType))
                if (!thumbnailBase64.isNullOrBlank() && thumbnailBase64.length <= 600_000) {
                    put("thumbnailBase64", fsString(thumbnailBase64))
                }
                if (!localPath.isNullOrBlank()) {
                    put("localPath", fsString(localPath.take(300)))
                }
                if (durationSec != null) {
                    put("durationSec", fsInt(durationSec.coerceIn(0, 86400).toLong()))
                }
                put("createdAt", fsTimestamp(isoNow()))
            }
            executeAuthorized(
                session = session,
                method = "POST",
                url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId/captures",
                bodyJson = buildJsonObject { put("fields", fields) }.toString()
            )
            Unit
        }
    }

    // ---- Viewer (New Phone) APIs ----

    suspend fun listDevices(): Result<List<CloudCameraDevice>> = withContext(Dispatchers.IO) {
        runCatching {
            val session = getValidSession().getOrThrow()
            val docs = runCollectionQuery(
                session = session,
                parentDocPath = "users/${session.uid}",
                collectionId = "devices",
                limit = 20
            )
            val now = System.currentTimeMillis()
            docs.mapNotNull { parseCameraDevice(it) }
                .sortedWith(
                    compareByDescending<CloudCameraDevice> { it.isEffectivelyOnline(now) }
                        .thenByDescending { it.lastSeenAtMs }
                )
        }
    }

    suspend fun pingViewerActive(deviceId: String, activeWindowMs: Long = 25_000L): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val session = getValidSession().getOrThrow()
                val untilIso = DateTimeFormatter.ISO_INSTANT.format(
                    Instant.ofEpochMilli(System.currentTimeMillis() + activeWindowMs)
                )
                val fields = buildJsonObject {
                    put("viewerActiveUntil", fsTimestamp(untilIso))
                    put("updatedAt", fsTimestamp(isoNow()))
                }
                val mask = "updateMask.fieldPaths=viewerActiveUntil&updateMask.fieldPaths=updatedAt"
                executeAuthorized(
                    session = session,
                    method = "PATCH",
                    url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId?$mask",
                    bodyJson = buildJsonObject { put("fields", fields) }.toString()
                )
                Unit
            }
        }

    suspend fun fetchLiveFrame(deviceId: String): Result<CloudLiveFrame?> = withContext(Dispatchers.IO) {
        runCatching {
            val session = getValidSession().getOrThrow()
            val resp = executeAuthorizedRaw(
                session = session,
                method = "GET",
                url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId/live/current"
            )
            if (resp.code == 404) return@runCatching null
            if (!resp.isSuccessful) {
                error("讀取即時畫面失敗 (HTTP ${resp.code})")
            }
            parseLiveFrame(json.parseToJsonElement(resp.body).jsonObject)
        }
    }

    suspend fun sendRemoteCommand(deviceId: String, action: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val session = getValidSession().getOrThrow()
                val fields = buildJsonObject {
                    put("ownerId", fsString(session.uid))
                    put("deviceId", fsString(deviceId))
                    put("action", fsString(action))
                    put("status", fsString("pending"))
                    put("createdAt", fsTimestamp(isoNow()))
                }
                executeAuthorized(
                    session = session,
                    method = "POST",
                    url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId/commands",
                    bodyJson = buildJsonObject { put("fields", fields) }.toString()
                )
                Unit
            }
        }

    suspend fun listCaptures(deviceId: String): Result<List<CloudMediaCapture>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val session = getValidSession().getOrThrow()
                val docs = runCollectionQuery(
                    session = session,
                    parentDocPath = "users/${session.uid}/devices/$deviceId",
                    collectionId = "captures",
                    limit = 20
                )
                docs.mapNotNull { parseMediaCapture(it) }
                    .sortedByDescending { it.createdAtMs }
            }
        }

    private suspend fun runCollectionQuery(
        session: CamAuthSession,
        parentDocPath: String,
        collectionId: String,
        limit: Int
    ): List<JsonObject> {
        val queryBody = buildJsonObject {
            put(
                "structuredQuery",
                buildJsonObject {
                    put(
                        "from",
                        buildJsonArray {
                            add(buildJsonObject { put("collectionId", JsonPrimitive(collectionId)) })
                        }
                    )
                    put("limit", JsonPrimitive(limit))
                }
            )
        }
        val raw = executeAuthorized(
            session = session,
            method = "POST",
            url = "$docsBaseUrl/$parentDocPath:runQuery",
            bodyJson = queryBody.toString()
        )
        return parseRunQueryDocuments(raw)
    }

    suspend fun deleteCapture(deviceId: String, captureId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val session = getValidSession().getOrThrow()
                executeAuthorized(
                    session = session,
                    method = "DELETE",
                    url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId/captures/$captureId"
                )
                Unit
            }
        }

    suspend fun deleteDevice(deviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val session = getValidSession().getOrThrow()
            executeAuthorized(
                session = session,
                method = "DELETE",
                url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId"
            )
            Unit
        }
    }

    // ---- WebRTC Signaling (/users/{uid}/devices/{deviceId}/rtc/active) ----

    suspend fun fetchRtcSignal(deviceId: String): Result<RtcSignalSession?> = withContext(Dispatchers.IO) {
        runCatching {
            val session = getValidSession().getOrThrow()
            val resp = executeAuthorizedRaw(
                session = session,
                method = "GET",
                url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId/rtc/active"
            )
            if (resp.code == 404) return@runCatching null
            if (!resp.isSuccessful) {
                error("讀取 WebRTC 信令失敗 (HTTP ${resp.code})")
            }
            parseRtcSignal(json.parseToJsonElement(resp.body).jsonObject)
        }
    }

    suspend fun writeRtcOffer(
        deviceId: String,
        sessionId: String,
        offerSdp: String,
        viewerCandidatesJson: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val session = getValidSession().getOrThrow()
            val fields = buildJsonObject {
                put("ownerId", fsString(session.uid))
                put("deviceId", fsString(deviceId))
                put("sessionId", fsString(sessionId.take(64)))
                put("state", fsString("offering"))
                put("offerSdp", fsString(offerSdp.take(32_000)))
                put("answerSdp", fsString(""))
                put("viewerCandidates", fsString(viewerCandidatesJson.take(32_000)))
                put("hostCandidates", fsString("[]"))
                put("updatedAt", fsTimestamp(isoNow()))
            }
            executeAuthorized(
                session = session,
                method = "PATCH",
                url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId/rtc/active",
                bodyJson = buildJsonObject { put("fields", fields) }.toString()
            )
            Unit
        }
    }

    suspend fun updateRtcViewerCandidates(
        deviceId: String,
        viewerCandidatesJson: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val session = getValidSession().getOrThrow()
            val fields = buildJsonObject {
                put("viewerCandidates", fsString(viewerCandidatesJson.take(32_000)))
                put("updatedAt", fsTimestamp(isoNow()))
            }
            val mask = "updateMask.fieldPaths=viewerCandidates&updateMask.fieldPaths=updatedAt"
            executeAuthorized(
                session = session,
                method = "PATCH",
                url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId/rtc/active?$mask",
                bodyJson = buildJsonObject { put("fields", fields) }.toString()
            )
            Unit
        }
    }

    suspend fun writeRtcAnswer(
        deviceId: String,
        answerSdp: String,
        hostCandidatesJson: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val session = getValidSession().getOrThrow()
            val fields = buildJsonObject {
                put("state", fsString("answered"))
                put("answerSdp", fsString(answerSdp.take(32_000)))
                put("hostCandidates", fsString(hostCandidatesJson.take(32_000)))
                put("updatedAt", fsTimestamp(isoNow()))
            }
            val mask = "updateMask.fieldPaths=state&updateMask.fieldPaths=answerSdp&updateMask.fieldPaths=hostCandidates&updateMask.fieldPaths=updatedAt"
            executeAuthorized(
                session = session,
                method = "PATCH",
                url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId/rtc/active?$mask",
                bodyJson = buildJsonObject { put("fields", fields) }.toString()
            )
            Unit
        }
    }

    suspend fun updateRtcHostCandidates(
        deviceId: String,
        hostCandidatesJson: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val session = getValidSession().getOrThrow()
            val fields = buildJsonObject {
                put("hostCandidates", fsString(hostCandidatesJson.take(32_000)))
                put("updatedAt", fsTimestamp(isoNow()))
            }
            val mask = "updateMask.fieldPaths=hostCandidates&updateMask.fieldPaths=updatedAt"
            executeAuthorized(
                session = session,
                method = "PATCH",
                url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId/rtc/active?$mask",
                bodyJson = buildJsonObject { put("fields", fields) }.toString()
            )
            Unit
        }
    }

    suspend fun closeRtcSignal(deviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val session = getValidSession().getOrThrow()
            val resp = executeAuthorizedRaw(
                session = session,
                method = "DELETE",
                url = "$docsBaseUrl/users/${session.uid}/devices/$deviceId/rtc/active"
            )
            if (!resp.isSuccessful && resp.code != 404) {
                error("關閉 WebRTC 信令失敗 (HTTP ${resp.code})")
            }
            Unit
        }
    }

    private data class RawResponse(val code: Int, val isSuccessful: Boolean, val body: String)

    private suspend fun executeAuthorized(
        session: CamAuthSession,
        method: String,
        url: String,
        bodyJson: String? = null
    ): String {
        val resp = executeAuthorizedRaw(session, method, url, bodyJson)
        if (!resp.isSuccessful) {
            error("雲端請求失敗 (HTTP ${resp.code}): ${resp.body.take(200)}")
        }
        return resp.body
    }

    private suspend fun executeAuthorizedRaw(
        session: CamAuthSession,
        method: String,
        url: String,
        bodyJson: String? = null
    ): RawResponse {
        val first = runRequest(session.idToken, method, url, bodyJson)
        if ((first.code == 401 || first.code == 403) && session.refreshToken.isNotBlank()) {
            val refreshed = getValidSession(forceRefresh = true).getOrNull()
            if (refreshed != null && refreshed.idToken != session.idToken) {
                return runRequest(refreshed.idToken, method, url, bodyJson)
            }
        }
        return first
    }

    private fun runRequest(
        idToken: String,
        method: String,
        url: String,
        bodyJson: String?
    ): RawResponse {
        val builder = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $idToken")
            .addHeader("Accept", "application/json")

        val body = bodyJson?.toRequestBody(jsonMediaType)
        when (method) {
            "GET" -> builder.get()
            "POST" -> builder.post(body ?: "".toRequestBody(jsonMediaType))
            "PATCH" -> builder.patch(body ?: "".toRequestBody(jsonMediaType))
            "DELETE" -> builder.delete()
            else -> builder.method(method, body)
        }

        return httpClient.newCall(builder.build()).execute().use { resp ->
            RawResponse(
                code = resp.code,
                isSuccessful = resp.isSuccessful,
                body = resp.body?.string().orEmpty()
            )
        }
    }

    companion object {
        internal fun isoNow(): String = DateTimeFormatter.ISO_INSTANT.format(Instant.now())

        internal fun fsString(v: String): JsonObject = buildJsonObject { put("stringValue", JsonPrimitive(v)) }
        internal fun fsBool(v: Boolean): JsonObject = buildJsonObject { put("booleanValue", JsonPrimitive(v)) }
        internal fun fsInt(v: Long): JsonObject = buildJsonObject { put("integerValue", JsonPrimitive(v.toString())) }
        internal fun fsDouble(v: Double): JsonObject = buildJsonObject { put("doubleValue", JsonPrimitive(v)) }
        internal fun fsTimestamp(iso: String): JsonObject = buildJsonObject { put("timestampValue", JsonPrimitive(iso)) }

        private fun JsonObject.str(key: String): String =
            this[key]?.jsonObject?.get("stringValue")?.jsonPrimitive?.content.orEmpty()

        private fun JsonObject.bool(key: String): Boolean =
            this[key]?.jsonObject?.get("booleanValue")?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: false

        private fun JsonObject.intVal(key: String, default: Int = 0): Int =
            this[key]?.jsonObject?.get("integerValue")?.jsonPrimitive?.content?.toIntOrNull()
                ?: this[key]?.jsonObject?.get("doubleValue")?.jsonPrimitive?.content?.toDoubleOrNull()?.toInt()
                ?: default

        private fun JsonObject.longVal(key: String, default: Long = 0L): Long =
            this[key]?.jsonObject?.get("integerValue")?.jsonPrimitive?.content?.toLongOrNull()
                ?: this[key]?.jsonObject?.get("doubleValue")?.jsonPrimitive?.content?.toDoubleOrNull()?.toLong()
                ?: default

        private fun JsonObject.doubleVal(key: String, default: Double = 0.0): Double =
            this[key]?.jsonObject?.get("doubleValue")?.jsonPrimitive?.content?.toDoubleOrNull()
                ?: this[key]?.jsonObject?.get("integerValue")?.jsonPrimitive?.content?.toDoubleOrNull()
                ?: default

        private fun JsonObject.tsMillis(key: String): Long {
            val raw = this[key]?.jsonObject?.get("timestampValue")?.jsonPrimitive?.content ?: return 0L
            return runCatching { Instant.parse(raw).toEpochMilli() }.getOrDefault(0L)
        }

        private val parserJson = Json { ignoreUnknownKeys = true }

        internal fun parseRunQueryDocuments(raw: String): List<JsonObject> {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return emptyList()
            val elem = parserJson.parseToJsonElement(trimmed)
            return elem.jsonArray.mapNotNull { row ->
                row.jsonObject["document"]?.jsonObject
            }
        }

        internal fun docIdFromName(doc: JsonObject): String {
            val name = doc["name"]?.jsonPrimitive?.content.orEmpty()
            return name.substringAfterLast('/', "")
        }

        internal fun parseCameraDevice(doc: JsonObject): CloudCameraDevice? {
            val fields = doc["fields"]?.jsonObject ?: return null
            val deviceId = fields.str("deviceId").ifBlank { docIdFromName(doc) }
            if (deviceId.isBlank()) return null
            return CloudCameraDevice(
                deviceId = deviceId,
                name = fields.str("name").ifBlank { deviceId },
                model = fields.str("model"),
                online = fields.bool("online"),
                isStreaming = fields.bool("isStreaming"),
                isRecording = fields.bool("isRecording"),
                lensFacing = fields.str("lensFacing").ifBlank { "back" },
                torchOn = fields.bool("torchOn"),
                batteryPercent = fields.intVal("batteryPercent", -1),
                batteryTempC = fields.doubleVal("batteryTempC", 0.0),
                recordingDurationSec = fields.intVal("recordingDurationSec", 0),
                lastError = fields.str("lastError"),
                lanStreamUrl = fields.str("lanStreamUrl"),
                cameraPaused = fields.bool("cameraPaused"),
                lastSeenAtMs = fields.tsMillis("lastSeenAt"),
                viewerActiveUntilMs = fields.tsMillis("viewerActiveUntil")
            )
        }

        internal fun parseLiveFrame(doc: JsonObject): CloudLiveFrame? {
            val fields = doc["fields"]?.jsonObject ?: return null
            val b64 = fields.str("frameBase64")
            if (b64.isBlank()) return null
            return CloudLiveFrame(
                frameBase64 = b64,
                seq = fields.longVal("seq", 0L),
                width = fields.intVal("width", 640),
                height = fields.intVal("height", 480),
                lensFacing = fields.str("lensFacing").ifBlank { "back" },
                isRecording = fields.bool("isRecording"),
                torchOn = fields.bool("torchOn"),
                capturedAtMs = fields.tsMillis("capturedAt")
            )
        }

        internal fun parseRemoteCommand(doc: JsonObject): CloudRemoteCommand? {
            val fields = doc["fields"]?.jsonObject ?: return null
            val id = docIdFromName(doc)
            val action = fields.str("action")
            if (id.isBlank() || action.isBlank()) return null
            return CloudRemoteCommand(
                commandId = id,
                action = action,
                status = fields.str("status").ifBlank { "pending" },
                resultMessage = fields.str("resultMessage"),
                createdAtMs = fields.tsMillis("createdAt")
            )
        }

        internal fun parseMediaCapture(doc: JsonObject): CloudMediaCapture? {
            val fields = doc["fields"]?.jsonObject ?: return null
            val id = docIdFromName(doc)
            if (id.isBlank()) return null
            return CloudMediaCapture(
                captureId = id,
                type = fields.str("type").ifBlank { "photo" },
                thumbnailBase64 = fields.str("thumbnailBase64").ifBlank { null },
                localPath = fields.str("localPath").ifBlank { null },
                durationSec = fields.intVal("durationSec", 0),
                createdAtMs = fields.tsMillis("createdAt")
            )
        }

        internal fun parseRtcSignal(doc: JsonObject): RtcSignalSession? {
            val fields = doc["fields"]?.jsonObject ?: return null
            val sessionId = fields.str("sessionId")
            if (sessionId.isBlank()) return null
            return RtcSignalSession(
                sessionId = sessionId,
                state = fields.str("state").ifBlank { "closed" },
                offerSdp = fields.str("offerSdp"),
                answerSdp = fields.str("answerSdp"),
                viewerCandidatesJson = fields.str("viewerCandidates").ifBlank { "[]" },
                hostCandidatesJson = fields.str("hostCandidates").ifBlank { "[]" },
                updatedAtMs = fields.tsMillis("updatedAt")
            )
        }
    }
}
