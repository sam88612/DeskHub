package com.deskhub.app.sensor

import android.view.WindowManager

object OledProtectionPolicy {

    /**
     * 16-point wide Lissajous/spiral orbit spanning -16..+16 dp horizontally
     * and -14..+14 dp vertically so thick clock strokes move off the same OLED subpixels.
     */
    val orbitOffsetsDp: List<Pair<Int, Int>> = listOf(
        0 to 0,
        7 to 4,
        14 to 8,
        16 to 0,
        13 to -9,
        6 to -14,
        -4 to -13,
        -12 to -8,
        -16 to 0,
        -14 to 9,
        -7 to 14,
        3 to 13,
        11 to 7,
        5 to -6,
        -6 to -5,
        -10 to 5
    )

    fun orbitOffsetDp(step: Int): Pair<Int, Int> {
        val idx = ((step % orbitOffsetsDp.size) + orbitOffsetsDp.size) % orbitOffsetsDp.size
        return orbitOffsetsDp[idx]
    }

    /**
     * Computes the hardware window brightness (0.01f..1.0f or BRIGHTNESS_OVERRIDE_NONE).
     * Keeps normal system brightness when the app first opens or while controls/settings are visible;
     * only dims once the user enters full-screen standby (either by tapping or after 10s inactivity).
     */
    fun computeWindowBrightness(
        standbyBrightness: Float,
        autoDimByAmbientLight: Boolean,
        light: LightReading,
        isSettingsOpen: Boolean,
        isPixelRefresherOpen: Boolean,
        isBlackoutOrSleep: Boolean,
        isThermalDim: Boolean,
        isStandbyDimActive: Boolean = true
    ): Float {
        if (isSettingsOpen) return WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        if (isPixelRefresherOpen) return 0.45f
        if (isBlackoutOrSleep) return 0.01f
        if (!isStandbyDimActive) return WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE

        val base = standbyBrightness.coerceIn(0.03f, 1.0f)
        val ambientAdjusted = if (autoDimByAmbientLight && light.hasSensor && light.lux >= 0f) {
            when {
                light.lux <= 15f -> (base * 0.35f).coerceAtLeast(0.02f)
                light.lux <= 60f -> (base * 0.60f).coerceAtLeast(0.04f)
                light.lux <= 200f -> (base * 0.85f).coerceAtLeast(0.06f)
                else -> base
            }
        } else {
            base
        }

        return if (isThermalDim) {
            minOf(ambientAdjusted, 0.15f)
        } else {
            ambientAdjusted
        }
    }

    /**
     * Computes software pure-black dim overlay alpha (0f..0.75f) to reduce OLED subpixel drive
     * even below the phone's minimum hardware backlight level. Disabled unless in full-screen standby.
     */
    fun computeSoftDimAlpha(
        extraOledDimPercent: Int,
        isClockEditMode: Boolean,
        isBlackout: Boolean,
        isStandbyDimActive: Boolean = true
    ): Float {
        if (!isStandbyDimActive || isClockEditMode || isBlackout) return 0f
        return (extraOledDimPercent.coerceIn(0, 75) / 100f)
    }
}
