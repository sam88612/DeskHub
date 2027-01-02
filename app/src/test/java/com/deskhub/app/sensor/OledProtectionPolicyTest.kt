package com.deskhub.app.sensor

import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OledProtectionPolicyTest {

    @Test
    fun computeWindowBrightness_restoresNormalBrightnessInSettings() {
        val result = OledProtectionPolicy.computeWindowBrightness(
            standbyBrightness = 0.25f,
            autoDimByAmbientLight = true,
            light = LightReading(lux = 5f, hasSensor = true),
            isSettingsOpen = true,
            isPixelRefresherOpen = false,
            isBlackoutOrSleep = false,
            isThermalDim = false
        )
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, result, 0.001f)
    }

    @Test
    fun computeWindowBrightness_dimsFurtherInLowAmbientLight() {
        val dimRoom = OledProtectionPolicy.computeWindowBrightness(
            standbyBrightness = 0.30f,
            autoDimByAmbientLight = true,
            light = LightReading(lux = 10f, hasSensor = true),
            isSettingsOpen = false,
            isPixelRefresherOpen = false,
            isBlackoutOrSleep = false,
            isThermalDim = false
        )
        val brightRoom = OledProtectionPolicy.computeWindowBrightness(
            standbyBrightness = 0.30f,
            autoDimByAmbientLight = true,
            light = LightReading(lux = 300f, hasSensor = true),
            isSettingsOpen = false,
            isPixelRefresherOpen = false,
            isBlackoutOrSleep = false,
            isThermalDim = false
        )
        assertTrue(dimRoom < brightRoom)
        assertEquals(0.30f, brightRoom, 0.001f)
        assertEquals(0.105f, dimRoom, 0.001f)
    }

    @Test
    fun computeSoftDimAlpha_zeroDuringEditAndClampedNormally() {
        assertEquals(0f, OledProtectionPolicy.computeSoftDimAlpha(40, isClockEditMode = true, isBlackout = false), 0.001f)
        assertEquals(0f, OledProtectionPolicy.computeSoftDimAlpha(40, isClockEditMode = false, isBlackout = false, isStandbyDimActive = false), 0.001f)
        assertEquals(0.30f, OledProtectionPolicy.computeSoftDimAlpha(30, isClockEditMode = false, isBlackout = false, isStandbyDimActive = true), 0.001f)
        assertEquals(0.75f, OledProtectionPolicy.computeSoftDimAlpha(95, isClockEditMode = false, isBlackout = false, isStandbyDimActive = true), 0.001f)
    }

    @Test
    fun computeWindowBrightness_staysBrightUntilFullScreenStandby() {
        val interactive = OledProtectionPolicy.computeWindowBrightness(
            standbyBrightness = 0.25f,
            autoDimByAmbientLight = true,
            light = LightReading(lux = 10f, hasSensor = true),
            isSettingsOpen = false,
            isPixelRefresherOpen = false,
            isBlackoutOrSleep = false,
            isThermalDim = false,
            isStandbyDimActive = false
        )
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, interactive, 0.001f)
    }

    @Test
    fun orbitOffsetDp_spansWideRangeToProtectBoldDigits() {
        val maxX = OledProtectionPolicy.orbitOffsetsDp.maxOf { kotlin.math.abs(it.first) }
        val maxY = OledProtectionPolicy.orbitOffsetsDp.maxOf { kotlin.math.abs(it.second) }
        assertTrue(maxX >= 14)
        assertTrue(maxY >= 12)
    }
}
