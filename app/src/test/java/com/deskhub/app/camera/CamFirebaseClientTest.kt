package com.deskhub.app.camera

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CamFirebaseClientTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parseAuthDeepLink_extractsFragmentTokensAndProfile() {
        val url = "deskhubcam://auth#idToken=tok123&refreshToken=ref456&uid=user_abc&email=test%40gmail.com&displayName=Sam+Lee"
        val session = CamSessionStore.parseAuthDeepLink(url)
        assertNotNull(session)
        assertEquals("user_abc", session!!.uid)
        assertEquals("tok123", session.idToken)
        assertEquals("ref456", session.refreshToken)
        assertEquals("test@gmail.com", session.email)
        assertEquals("Sam Lee", session.displayName)
        assertTrue(session.isSignedIn)
    }

    @Test
    fun parseAuthDeepLink_rejectsMissingUidOrTokens() {
        assertNull(CamSessionStore.parseAuthDeepLink("deskhubcam://auth#email=a@b.com"))
        assertNull(CamSessionStore.parseAuthDeepLink("deskhubcam://auth"))
    }

    @Test
    fun parseRunQueryDocuments_extractsDocumentsAndSkipsEmptyReadTimeRows() {
        val raw = """
            [
              {"readTime": "2027-01-02T14:00:00Z"},
              {
                "document": {
                  "name": "projects/p/databases/d/documents/users/u1/devices/cam_01",
                  "fields": {
                    "deviceId": {"stringValue": "cam_01"},
                    "name": {"stringValue": "客廳舊手機"}
                  }
                },
                "readTime": "2027-01-02T14:00:00Z"
              }
            ]
        """.trimIndent()
        val docs = CamFirebaseClient.parseRunQueryDocuments(raw)
        assertEquals(1, docs.size)
        val dev = CamFirebaseClient.parseCameraDevice(docs.first())
        assertNotNull(dev)
        assertEquals("cam_01", dev!!.deviceId)
        assertEquals("客廳舊手機", dev.name)
    }

    @Test
    fun parseCameraDevice_parsesFirestoreDocumentFields() {
        val raw = """
            {
              "name": "projects/p/databases/d/documents/users/u1/devices/cam_01",
              "fields": {
                "deviceId": {"stringValue": "cam_01"},
                "name": {"stringValue": "客廳舊手機"},
                "model": {"stringValue": "Pixel 5"},
                "online": {"booleanValue": true},
                "isStreaming": {"booleanValue": true},
                "isRecording": {"booleanValue": false},
                "lensFacing": {"stringValue": "back"},
                "torchOn": {"booleanValue": true},
                "batteryPercent": {"integerValue": "84"},
                "batteryTempC": {"doubleValue": 33.5},
                "recordingDurationSec": {"integerValue": "0"},
                "lastSeenAt": {"timestampValue": "2027-01-02T14:00:00Z"},
                "viewerActiveUntil": {"timestampValue": "2027-01-02T14:00:25Z"}
              }
            }
        """.trimIndent()
        val dev = CamFirebaseClient.parseCameraDevice(json.parseToJsonElement(raw).jsonObject)
        assertNotNull(dev)
        assertEquals("cam_01", dev!!.deviceId)
        assertEquals("客廳舊手機", dev.name)
        assertTrue(dev.online)
        assertTrue(dev.torchOn)
        assertEquals(84, dev.batteryPercent)
        assertEquals(33.5, dev.batteryTempC, 0.01)
        assertTrue(dev.isViewerActive(nowMs = dev.viewerActiveUntilMs - 5_000L))
        assertFalse(dev.isViewerActive(nowMs = dev.viewerActiveUntilMs + 5_000L))
    }

    @Test
    fun parseRemoteCommand_extractsIdAndAction() {
        val raw = """
            {
              "name": "projects/p/databases/d/documents/users/u1/devices/cam_01/commands/cmd_99",
              "fields": {
                "action": {"stringValue": "TAKE_PHOTO"},
                "status": {"stringValue": "pending"},
                "createdAt": {"timestampValue": "2027-01-02T14:00:00Z"}
              }
            }
        """.trimIndent()
        val cmd = CamFirebaseClient.parseRemoteCommand(json.parseToJsonElement(raw).jsonObject)
        assertNotNull(cmd)
        assertEquals("cmd_99", cmd!!.commandId)
        assertEquals("TAKE_PHOTO", cmd.action)
        assertEquals("pending", cmd.status)
    }
}
