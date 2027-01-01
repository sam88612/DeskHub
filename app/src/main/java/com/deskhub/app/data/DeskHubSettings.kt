package com.deskhub.app.data

import kotlinx.serialization.Serializable

enum class DisplayMode {
    CLOCK,
    PHOTO_FRAME,
    SPLIT
}

enum class ClockStyle {
    STANDBY_FLOAT,
    STANDBY_ANALOG,
    FLIP,
    MINIMAL
}

enum class ClockTheme(val label: String) {
    CLASSIC_WHITE("经典白"),
    WARM_AMBER("暖阳橘金"),
    OCEAN_BLUE("冰川蓝"),
    NEON_ROSE("霓虹紫粉"),
    NIGHT_RED("护眼暗红")
}

enum class DarkSleepMode {
    /** Keeps sensor active with pure black #000000 overlay & min brightness; wakes automatically when light returns. */
    OLED_BLACKOUT,
    /** Clears FLAG_KEEP_SCREEN_ON so Android system screen timeout physically turns off the backlight. */
    SYSTEM_SCREEN_OFF
}

enum class PhotoSource {
    ALL,
    LOCAL_ONLY,
    GOOGLE_PHOTOS_ONLY
}

enum class SmartPlugPreset {
    HOME_ASSISTANT,
    IFTTT,
    SHELLY,
    CUSTOM
}

@Serializable
data class DeskHubSettings(
    // Display & Keep Screen On
    val displayMode: DisplayMode = DisplayMode.CLOCK,
    val clockStyle: ClockStyle = ClockStyle.STANDBY_FLOAT,
    val clockTheme: ClockTheme = ClockTheme.WARM_AMBER,
    val nightRedModeInDimLight: Boolean = true,
    val use24HourFormat: Boolean = true,
    val showSeconds: Boolean = false,
    val keepScreenOnInLandscape: Boolean = true,
    val keepScreenOnAlways: Boolean = false,
    val forceLandscape: Boolean = false,
    val oledBurnInProtection: Boolean = true,
    val slideshowIntervalSec: Int = 15,
    val photoOverlayClock: Boolean = true,

    // Ambient Light Dark-Room Auto Sleep
    val darkRoomSleepEnabled: Boolean = true,
    val darkLuxThreshold: Float = 3.0f,
    val wakeLuxThreshold: Float = 12.0f,
    val darkDelaySeconds: Int = 10,
    val sleepMode: DarkSleepMode = DarkSleepMode.OLED_BLACKOUT,
    val wakeOnLightReturn: Boolean = true,

    // Photos (Local + Google Photos Picker API)
    val photoSource: PhotoSource = PhotoSource.ALL,
    val localPhotoUris: List<String> = emptyList(),
    val localFolderUri: String = "",
    val googleOAuthClientId: String = "",
    val googleAccessToken: String = "",
    val googleRefreshToken: String = "",
    val googleTokenExpiryEpochMs: Long = 0L,

    // Gemini Assistant (In-App API + System Assistant)
    val geminiApiKey: String = "",
    val geminiModel: String = "gemini-2.5-flash",
    val ttsEnabled: Boolean = true,
    val speechLanguageTag: String = "zh-TW",
    val wakeWordEnabled: Boolean = false,
    val wakeWords: String = "gemini,杰米尼,吉米尼,小助手",
    val preferSystemGeminiOnButton: Boolean = false,

    // Battery & Smart Plug Webhook Guard
    val batteryGuardEnabled: Boolean = true,
    val chargeStopPercent: Int = 80,
    val chargeResumePercent: Int = 40,
    val maxSafeTempCelsius: Float = 40.0f,
    val thermalDimProtection: Boolean = true,
    val thermalAutoSleep: Boolean = true,
    val smartPlugPreset: SmartPlugPreset = SmartPlugPreset.HOME_ASSISTANT,
    val webhookOffUrl: String = "",
    val webhookOffMethod: String = "POST",
    val webhookOffHeaders: String = "",
    val webhookOffBody: String = "",
    val webhookOnUrl: String = "",
    val webhookOnMethod: String = "POST",
    val webhookOnHeaders: String = "",
    val webhookOnBody: String = "",
    val backgroundGuardServiceEnabled: Boolean = false,

    // In-App GitHub Release Self-Update
    val updateRepo: String = "sam88612/DeskHub",
    val autoCheckUpdateOnLaunch: Boolean = true
)
