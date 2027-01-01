package com.deskhub.app

import com.deskhub.app.gemini.GeminiApiClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiApiClientTest {

    @Test
    fun parsesFunctionCallFromGeminiGenerateContentResponse() {
        val sampleJson = """
            {
              "candidates": [
                {
                  "content": {
                    "role": "model",
                    "parts": [
                      {
                        "functionCall": {
                          "name": "set_alarm",
                          "args": {
                            "hour": 7,
                            "minute": 30,
                            "message": "起床"
                          }
                        }
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val client = GeminiApiClient()
        val root = Json.parseToJsonElement(sampleJson).jsonObject
        val (text, calls, content) = client.parseResponse(root)

        assertEquals("", text)
        assertTrue(content != null)
        assertEquals(1, calls.size)
        assertEquals("set_alarm", calls[0].name)
        assertEquals("7", calls[0].args["hour"])
        assertEquals("30", calls[0].args["minute"])
        assertEquals("起床", calls[0].args["message"])
    }

    @Test
    fun parsesPlainTextReplyFromGeminiResponse() {
        val sampleJson = """
            {
              "candidates": [
                {
                  "content": {
                    "role": "model",
                    "parts": [
                      { "text": "好的，已经帮你设好明天早上 7 点半的闹钟啦！" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val client = GeminiApiClient()
        val root = Json.parseToJsonElement(sampleJson).jsonObject
        val (text, calls, _) = client.parseResponse(root)

        assertEquals("好的，已经帮你设好明天早上 7 点半的闹钟啦！", text)
        assertTrue(calls.isEmpty())
    }
}
