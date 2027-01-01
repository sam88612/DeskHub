package com.deskhub.app

import com.deskhub.app.update.AppUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {

    @Test
    fun comparesSemanticVersionsCorrectly() {
        assertTrue(AppUpdateManager.compareVersions("v1.0.1", "1.0.0") > 0)
        assertTrue(AppUpdateManager.compareVersions("v1.2.0", "1.1.9") > 0)
        assertTrue(AppUpdateManager.compareVersions("2.0.0", "1.9.9") > 0)
        assertEquals(0, AppUpdateManager.compareVersions("v1.0.0", "1.0.0"))
        assertTrue(AppUpdateManager.compareVersions("1.0.0", "1.0.2") < 0)
    }

    @Test
    fun handlesBuildSuffixVersions() {
        assertTrue(AppUpdateManager.compareVersions("v1.0.12", "1.0.2") > 0)
        assertEquals("1.0.5", AppUpdateManager.normalizeVersion("v1.0.5"))
    }
}
