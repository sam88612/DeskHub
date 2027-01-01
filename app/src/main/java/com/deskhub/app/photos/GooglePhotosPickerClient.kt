package com.deskhub.app.photos

import android.content.Context
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

@Serializable
data class GoogleTokenResponse(
    @SerialName("access_token") val accessToken: String = "",
    @SerialName("expires_in") val expiresIn: Long = 3600L,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("token_type") val tokenType: String = "Bearer",
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null
)

@Serializable
data class PickerSessionResponse(
    val id: String = "",
    val pickerUri: String = "",
    val mediaItemsSet: Boolean = false
)

@Serializable
data class PickerMediaItemsResponse(
    val mediaItems: List<PickedMediaItem> = emptyList(),
    val nextPageToken: String? = null
)

@Serializable
data class PickedMediaItem(
    val id: String = "",
    val type: String = "",
    val mediaFile: PickedMediaFile? = null
)

@Serializable
data class PickedMediaFile(
    val baseUrl: String = "",
    val mimeType: String = "",
    val filename: String = ""
)

data class PkceAuthRequest(
    val authUrl: String,
    val codeVerifier: String,
    val redirectUri: String
)

/**
 * Implements Google OAuth 2.0 PKCE + Google Photos Picker API (photospicker.googleapis.com).
 * Downloaded photos are stored in app-private storage so the desk photo frame keeps working
 * cleanly even after Google's 60-minute Picker baseUrl expires.
 */
class GooglePhotosPickerClient(
    private val context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        const val REDIRECT_URI = "com.deskhub.app:/oauth2redirect"
        const val PICKER_SCOPE = "https://www.googleapis.com/auth/photospicker.mediaitems.readonly"
        private const val AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
        private const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
        private const val PICKER_API_BASE = "https://photospicker.googleapis.com/v1"
    }

    val cacheDir: File
        get() = File(context.filesDir, "google_photos_cache").apply { mkdirs() }

    fun buildPkceAuthRequest(clientId: String): PkceAuthRequest {
        val verifierBytes = ByteArray(48)
        SecureRandom().nextBytes(verifierBytes)
        val verifier = Base64.encodeToString(
            verifierBytes,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        val challenge = Base64.encodeToString(
            digest,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )

        val uri = Uri.parse(AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", clientId.trim())
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", PICKER_SCOPE)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent")
            .build()

        return PkceAuthRequest(
            authUrl = uri.toString(),
            codeVerifier = verifier,
            redirectUri = REDIRECT_URI
        )
    }

    suspend fun exchangeAuthCode(
        clientId: String,
        authCode: String,
        codeVerifier: String
    ): Result<GoogleTokenResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val form = FormBody.Builder()
                .add("client_id", clientId.trim())
                .add("code", authCode)
                .add("code_verifier", codeVerifier)
                .add("grant_type", "authorization_code")
                .add("redirect_uri", REDIRECT_URI)
                .build()

            val request = Request.Builder()
                .url(TOKEN_ENDPOINT)
                .post(form)
                .build()

            httpClient.newCall(request).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                val parsed = json.decodeFromString<GoogleTokenResponse>(bodyStr)
                if (!resp.isSuccessful || parsed.accessToken.isBlank()) {
                    error(parsed.errorDescription ?: parsed.error ?: "OAuth 换取 Token 失败 (${resp.code})")
                }
                parsed
            }
        }
    }

    suspend fun refreshAccessToken(
        clientId: String,
        refreshToken: String
    ): Result<GoogleTokenResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val form = FormBody.Builder()
                .add("client_id", clientId.trim())
                .add("refresh_token", refreshToken)
                .add("grant_type", "refresh_token")
                .build()

            val request = Request.Builder()
                .url(TOKEN_ENDPOINT)
                .post(form)
                .build()

            httpClient.newCall(request).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                val parsed = json.decodeFromString<GoogleTokenResponse>(bodyStr)
                if (!resp.isSuccessful || parsed.accessToken.isBlank()) {
                    error(parsed.errorDescription ?: parsed.error ?: "刷新 Token 失败 (${resp.code})")
                }
                parsed
            }
        }
    }

    suspend fun createPickerSession(accessToken: String): Result<PickerSessionResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url("$PICKER_API_BASE/sessions")
                    .addHeader("Authorization", "Bearer $accessToken")
                    .post("{}".toRequestBody("application/json".toMediaType()))
                    .build()

                httpClient.newCall(request).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error("创建 Google Photos 选图会话失败 (${resp.code}): $bodyStr")
                    }
                    json.decodeFromString<PickerSessionResponse>(bodyStr)
                }
            }
        }

    suspend fun pollSessionUntilReady(
        accessToken: String,
        sessionId: String,
        maxAttempts: Int = 60,
        intervalMs: Long = 3000L
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            repeat(maxAttempts) {
                val request = Request.Builder()
                    .url("$PICKER_API_BASE/sessions/$sessionId")
                    .addHeader("Authorization", "Bearer $accessToken")
                    .get()
                    .build()

                val ready = httpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("查询选图状态失败 (${resp.code})")
                    }
                    val parsed = json.decodeFromString<PickerSessionResponse>(resp.body?.string().orEmpty())
                    parsed.mediaItemsSet
                }
                if (ready) return@runCatching true
                delay(intervalMs)
            }
            false
        }
    }

    suspend fun fetchAndCachePickedPhotos(
        accessToken: String,
        sessionId: String,
        replaceExisting: Boolean = true
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val allItems = mutableListOf<PickedMediaItem>()
            var pageToken: String? = null

            do {
                val urlBuilder = Uri.parse("$PICKER_API_BASE/mediaItems").buildUpon()
                    .appendQueryParameter("sessionId", sessionId)
                    .appendQueryParameter("pageSize", "100")
                if (!pageToken.isNullOrBlank()) {
                    urlBuilder.appendQueryParameter("pageToken", pageToken)
                }

                val request = Request.Builder()
                    .url(urlBuilder.build().toString())
                    .addHeader("Authorization", "Bearer $accessToken")
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("拉取已选照片失败 (${resp.code})")
                    }
                    val parsed = json.decodeFromString<PickerMediaItemsResponse>(resp.body?.string().orEmpty())
                    allItems += parsed.mediaItems
                    pageToken = parsed.nextPageToken
                }
            } while (!pageToken.isNullOrBlank())

            val photoItems = allItems.filter { item ->
                val mime = item.mediaFile?.mimeType.orEmpty()
                item.mediaFile?.baseUrl?.isNotBlank() == true &&
                    (mime.startsWith("image/") || item.type.equals("PHOTO", ignoreCase = true))
            }

            if (replaceExisting && photoItems.isNotEmpty()) {
                cacheDir.listFiles()?.forEach { it.delete() }
            }

            var downloaded = 0
            photoItems.forEachIndexed { index, item ->
                val baseUrl = item.mediaFile?.baseUrl ?: return@forEachIndexed
                val downloadUrl = "$baseUrl=w1920-h1080"
                val imgReq = Request.Builder()
                    .url(downloadUrl)
                    .addHeader("Authorization", "Bearer $accessToken")
                    .get()
                    .build()

                runCatching {
                    httpClient.newCall(imgReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val bytes = resp.body?.bytes()
                            if (bytes != null && bytes.isNotEmpty()) {
                                val safeName = "gp_${index}_${item.id.take(16).replace(Regex("[^a-zA-Z0-9_-]"), "")}.jpg"
                                File(cacheDir, safeName).writeBytes(bytes)
                                downloaded++
                            }
                        }
                    }
                }
            }
            downloaded
        }
    }

    fun listCachedPhotos(): List<File> {
        return cacheDir.listFiles()
            ?.filter { it.isFile && it.length() > 0 }
            ?.sortedBy { it.name }
            .orEmpty()
    }

    fun clearCachedPhotos() {
        cacheDir.listFiles()?.forEach { it.delete() }
    }
}
