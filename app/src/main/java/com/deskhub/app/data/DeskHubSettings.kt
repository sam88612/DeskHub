package com.deskhub.app.data

import kotlinx.serialization.Serializable

enum class DisplayMode {
    CLOCK,
    PHOTO_FRAME,
    SPLIT
}

/**
 * Full-screen StandBy faces: the 5 iconic Apple StandBy clocks + Retro Pixel + Photo Frame.
 */
enum class FullClockStyle(val label: String) {
    ANALOG_WIDE("指針"),
    DIGITAL_TALL("數位"),
    WORLD_MAP("世界"),
    SOLAR("太陽"),
    FLOAT_BUBBLE("浮動"),
    PIXEL_RETRO("像素"),
    PHOTO_FRAME("相簿")
}

/**
 * Clock-only options for the Clock side of Split Mode (never overlaps with SplitInfoWidget).
 */
enum class SplitClockStyle(val label: String) {
    FLOAT_BUBBLE("浮動泡泡"),
    SQUARE_ANALOG("方形指針"),
    ROUND_ANALOG("圓形指針"),
    DIGITAL_TALL("數位大字"),
    PIXEL_RETRO("像素復古"),
    FLIP("質感翻頁")
}

/**
 * Info/utility widget options for the Info side of Split Mode (never overlaps with SplitClockStyle).
 */
enum class SplitInfoWidget(val label: String) {
    WEATHER("即時天氣"),
    BIG_DATE("大字日期"),
    DATE_LUNAR_CALENDAR("日期農曆"),
    CALENDAR("本月月曆"),
    SMART_HOME("智慧家電"),
    PHOTOS("電子相簿")
}

enum class ClockTheme(val label: String) {
    OCEAN_BLUE("冰川藍"),
    MINT_GREEN("薄荷綠"),
    WARM_AMBER("暖陽橘"),
    CORAL_PINK("珊瑚粉"),
    SUN_YELLOW("暖陽黃"),
    SKY_CYAN("天空青"),
    NEON_ROSE("粉紫霓虹"),
    DUO_BLUE_GREEN("藍綠雙色"),
    DUO_BLUE_ORANGE("藍橘雙色"),
    DUO_PURPLE_PINK("紫粉雙色"),
    DUO_CORAL_YELLOW("橘黃雙色"),
    DUO_PINK_CYAN("粉青雙色"),
    CLASSIC_WHITE("經典白"),
    NIGHT_RED("護眼紅")
}

enum class SmartHomeIcon(val label: String) {
    LIGHT("電燈"),
    PLUG("插座"),
    FAN("電風扇"),
    AC("冷氣")
}

@Serializable
data class SmartHomeTile(
    val id: String,
    val room: String,
    val name: String,
    val icon: SmartHomeIcon = SmartHomeIcon.LIGHT,
    val isOn: Boolean = false,
    val onUrl: String = "",
    val offUrl: String = "",
    val method: String = "POST",
    val headers: String = "",
    val onBody: String = "",
    val offBody: String = ""
)

fun defaultSmartHomeTiles(): List<SmartHomeTile> = listOf(
    SmartHomeTile(id = "tile_1", room = "客廳", name = "客廳電燈", icon = SmartHomeIcon.LIGHT, isOn = false),
    SmartHomeTile(id = "tile_2", room = "小房間", name = "小房間插座", icon = SmartHomeIcon.PLUG, isOn = true),
    SmartHomeTile(id = "tile_3", room = "玄關", name = "小電風扇", icon = SmartHomeIcon.FAN, isOn = false),
    SmartHomeTile(id = "tile_4", room = "臥室", name = "臥室的燈", icon = SmartHomeIcon.LIGHT, isOn = false)
)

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
    // Display & StandBy Architecture (2 pages: SPLIT clock+info, CLOCK full-screen incl. optional Photo Frame)
    val displayMode: DisplayMode = DisplayMode.SPLIT,
    val splitClockStyle: SplitClockStyle = SplitClockStyle.FLOAT_BUBBLE,
    val splitInfoWidget: SplitInfoWidget = SplitInfoWidget.WEATHER,
    val swapSplitSides: Boolean = false,
    val fullClockStyle: FullClockStyle = FullClockStyle.FLOAT_BUBBLE,
    val clockTheme: ClockTheme = ClockTheme.OCEAN_BLUE,
    val alwaysShowBatteryRing: Boolean = false,
    val showNextAlarmBadge: Boolean = true,
    val nightRedModeInDimLight: Boolean = true,
    val use24HourFormat: Boolean = true,
    val showSeconds: Boolean = false,

    // Weather (Open-Meteo + Auto Location, free & no API key required)
    val weatherAutoLocation: Boolean = true,
    val weatherCity: String = "定位中...",
    val weatherLatitude: Double = 25.0330,
    val weatherLongitude: Double = 121.5654,

    // Smart Home 2x2 Quick Control Tiles (disabled by default until enabled in Settings)
    val smartHomeEnabled: Boolean = false,
    val smartHomeTiles: List<SmartHomeTile> = defaultSmartHomeTiles(),
    val keepScreenOnInLandscape: Boolean = true,
    val keepScreenOnAlways: Boolean = false,
    val forceLandscape: Boolean = false,

    // OLED Brightness & 5-Layer Anti-Burn-In Protection (protective defaults ON)
    val standbyBrightness: Float = 0.25f,
    val extraOledDimPercent: Int = 25,
    val autoDimByAmbientLight: Boolean = true,
    val oledBurnInProtection: Boolean = true,
    val oledAutoSwapSplitEnabled: Boolean = true,
    val oledAutoCycleClockStyle: Boolean = false,
    val oledRotateIntervalMinutes: Int = 15,
    val oledPeriodicRestEnabled: Boolean = true,

    val photoFrameEnabled: Boolean = false,
    val slideshowIntervalSec: Int = 15,
    val photoOverlayClock: Boolean = true,

    // Ambient Light Dark-Room Auto Sleep
    val darkRoomSleepEnabled: Boolean = true,
    val darkLuxThreshold: Float = 3.0f,
    val wakeLuxThreshold: Float = 12.0f,
    val darkDelaySeconds: Int = 10,
    val sleepMode: DarkSleepMode = DarkSleepMode.OLED_BLACKOUT,
    val wakeOnLightReturn: Boolean = true,

    // Scheduled Auto-Off & Auto-On Timer (e.g., sleep at 23:00, wake automatically at 07:00)
    val scheduleSleepEnabled: Boolean = false,
    val scheduleSleepHour: Int = 23,
    val scheduleSleepMinute: Int = 0,
    val scheduleWakeHour: Int = 7,
    val scheduleWakeMinute: Int = 0,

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
) {
    fun enabledSplitInfoWidgets(): List<SplitInfoWidget> = SplitInfoWidget.entries.filter { w ->
        when (w) {
            SplitInfoWidget.SMART_HOME -> smartHomeEnabled
            SplitInfoWidget.PHOTOS -> photoFrameEnabled
            else -> true
        }
    }

    fun enabledFullClockStyles(): List<FullClockStyle> = FullClockStyle.entries.filter { st ->
        when (st) {
            FullClockStyle.PHOTO_FRAME -> photoFrameEnabled
            else -> true
        }
    }
}
