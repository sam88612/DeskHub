package com.deskhub.app.camera

import android.content.Context
import android.os.Build
import java.util.UUID

enum class CamDeviceRole(val wireValue: String) {
    CAMERA("CAMERA"),
    VIEWER("VIEWER");

    companion object {
        fun fromWire(value: String?): CamDeviceRole {
            return entries.firstOrNull { it.wireValue == value } ?: CAMERA
        }
    }
}

data class CamAuthSession(
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val idToken: String = "",
    val refreshToken: String = "",
    val tokenExpiresAtMs: Long = 0L
) {
    val isSignedIn: Boolean get() = uid.isNotBlank() && (idToken.isNotBlank() || refreshToken.isNotBlank())
}

class CamSessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("deskhub_cam_session", Context.MODE_PRIVATE)

    fun loadSession(): CamAuthSession {
        return CamAuthSession(
            uid = prefs.getString(KEY_UID, "").orEmpty(),
            email = prefs.getString(KEY_EMAIL, "").orEmpty(),
            displayName = prefs.getString(KEY_DISPLAY_NAME, "").orEmpty(),
            idToken = prefs.getString(KEY_ID_TOKEN, "").orEmpty(),
            refreshToken = prefs.getString(KEY_REFRESH_TOKEN, "").orEmpty(),
            tokenExpiresAtMs = prefs.getLong(KEY_EXPIRES_AT, 0L)
        )
    }

    fun saveSession(session: CamAuthSession) {
        prefs.edit()
            .putString(KEY_UID, session.uid)
            .putString(KEY_EMAIL, session.email)
            .putString(KEY_DISPLAY_NAME, session.displayName)
            .putString(KEY_ID_TOKEN, session.idToken)
            .putString(KEY_REFRESH_TOKEN, session.refreshToken)
            .putLong(KEY_EXPIRES_AT, session.tokenExpiresAtMs)
            .apply()
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_UID)
            .remove(KEY_EMAIL)
            .remove(KEY_DISPLAY_NAME)
            .remove(KEY_ID_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_EXPIRES_AT)
            .apply()
    }

    fun getOrCreateDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, "").orEmpty()
        if (existing.matches(Regex("^[a-zA-Z0-9_-]{4,80}$"))) {
            return existing
        }
        val generated = "cam_" + UUID.randomUUID().toString().replace("-", "").take(12)
        prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
        return generated
    }

    fun getDeviceName(): String {
        val saved = prefs.getString(KEY_DEVICE_NAME, "").orEmpty().trim()
        if (saved.isNotBlank()) return saved.take(80)
        val defaultName = listOfNotNull(
            Build.MANUFACTURER?.takeIf { it.isNotBlank() },
            Build.MODEL?.takeIf { it.isNotBlank() }
        ).joinToString(" ").ifBlank { "舊手機監視器" }
        return defaultName.take(80)
    }

    fun setDeviceName(name: String) {
        val clean = name.trim().take(80)
        if (clean.isNotBlank()) {
            prefs.edit().putString(KEY_DEVICE_NAME, clean).apply()
        }
    }

    fun getPreferredRole(): CamDeviceRole {
        return CamDeviceRole.fromWire(prefs.getString(KEY_ROLE, CamDeviceRole.CAMERA.wireValue))
    }

    fun setPreferredRole(role: CamDeviceRole) {
        prefs.edit().putString(KEY_ROLE, role.wireValue).apply()
    }

    fun isLanDirectEnabled(): Boolean {
        return prefs.getBoolean(KEY_LAN_DIRECT_ENABLED, true)
    }

    fun setLanDirectEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LAN_DIRECT_ENABLED, enabled).apply()
    }

    fun getPreferredLensFacing(): String {
        return if (prefs.getString(KEY_LENS_FACING, "back") == "front") "front" else "back"
    }

    fun setPreferredLensFacing(facing: String) {
        prefs.edit().putString(KEY_LENS_FACING, if (facing == "front") "front" else "back").apply()
    }

    fun isMonitorNotificationEnabled(): Boolean {
        return prefs.getBoolean(KEY_MONITOR_NOTIFICATION_ENABLED, false)
    }

    fun setMonitorNotificationEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MONITOR_NOTIFICATION_ENABLED, enabled).apply()
    }

    companion object {
        private const val KEY_UID = "uid"
        private const val KEY_EMAIL = "email"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_ID_TOKEN = "id_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_EXPIRES_AT = "token_expires_at"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_ROLE = "preferred_role"
        private const val KEY_LAN_DIRECT_ENABLED = "lan_direct_enabled"
        private const val KEY_LENS_FACING = "preferred_lens_facing"
        private const val KEY_MONITOR_NOTIFICATION_ENABLED = "monitor_notification_enabled"

        /**
         * Parses `deskhubcam://auth#idToken=...&refreshToken=...&uid=...&email=...&displayName=...`
         */
        fun parseAuthDeepLink(uriString: String): CamAuthSession? {
            val fragment = uriString.substringAfter('#', missingDelimiterValue = "")
                .ifBlank { uriString.substringAfter('?', missingDelimiterValue = "") }
            if (fragment.isBlank()) return null

            val params = mutableMapOf<String, String>()
            fragment.split('&').forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx > 0) {
                    val key = java.net.URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                    val value = java.net.URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                    params[key] = value
                }
            }
            val uid = params["uid"].orEmpty().trim()
            val idToken = params["idToken"].orEmpty().trim()
            val refreshToken = params["refreshToken"].orEmpty().trim()
            if (uid.isBlank() || (idToken.isBlank() && refreshToken.isBlank())) return null

            return CamAuthSession(
                uid = uid,
                email = params["email"].orEmpty().trim(),
                displayName = params["displayName"].orEmpty().trim(),
                idToken = idToken,
                refreshToken = refreshToken,
                tokenExpiresAtMs = System.currentTimeMillis() + 50L * 60_000L
            )
        }
    }
}
