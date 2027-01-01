package com.deskhub.app.gemini

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

data class GeminiFunctionCall(
    val name: String,
    val args: Map<String, String>
)

data class GeminiTurnResult(
    val text: String,
    val executedTools: List<String> = emptyList()
)

class GeminiApiClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun chatWithTools(
        apiKey: String,
        model: String,
        userMessage: String,
        onExecuteTool: suspend (GeminiFunctionCall) -> Pair<String, JsonObject>
    ): Result<GeminiTurnResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (apiKey.isBlank()) {
                error("尚未填写 Gemini API Key，请先在「设置 → Gemini 助手」中填入，或直接使用系统 Gemini。")
            }

            val cleanModel = model.trim().ifBlank { "gemini-2.5-flash" }
            val nowText = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm (EEEE)"))
            val systemText = """
                你是 DeskHub 智能桌面助手，运行在一台放在桌上的旧安卓手机上。
                当前本地时间：$nowText。
                请用简洁、自然、适合语音播报的中文（或跟随用户的语言）回答，通常控制在 1-3 句话。
                如果用户要求设闹钟、设倒计时/计时器、切换桌面显示模式（时钟/相册/双栏）、关闭/唤醒屏幕，或询问电量/温度/光线状态，请直接调用对应工具函数。
            """.trimIndent()

            val contents = mutableListOf<JsonObject>(
                buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", userMessage) })
                    })
                }
            )

            val executedBadges = mutableListOf<String>()

            // Allow up to 2 tool-call rounds
            repeat(3) {
                val payload = buildJsonObject {
                    put("systemInstruction", buildJsonObject {
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", systemText) })
                        })
                    })
                    put("contents", JsonArray(contents))
                    put("tools", buildToolDeclarations())
                }

                val responseJson = postGenerateContent(apiKey.trim(), cleanModel, payload)
                val (textReply, functionCalls, modelContent) = parseResponse(responseJson)

                if (functionCalls.isEmpty()) {
                    return@runCatching GeminiTurnResult(
                        text = textReply.ifBlank { "已完成。" },
                        executedTools = executedBadges
                    )
                }

                if (modelContent != null) {
                    contents += modelContent
                }

                val responseParts = buildJsonArray {
                    for (call in functionCalls) {
                        val (badge, toolResultJson) = onExecuteTool(call)
                        if (badge.isNotBlank()) executedBadges += badge
                        add(buildJsonObject {
                            put("functionResponse", buildJsonObject {
                                put("name", call.name)
                                put("response", toolResultJson)
                            })
                        })
                    }
                }

                contents += buildJsonObject {
                    put("role", "user")
                    put("parts", responseParts)
                }
            }

            GeminiTurnResult(
                text = if (executedBadges.isNotEmpty()) executedBadges.joinToString("；") else "已完成。",
                executedTools = executedBadges
            )
        }
    }

    private fun postGenerateContent(apiKey: String, model: String, payload: JsonObject): JsonObject {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        httpClient.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val errMsg = runCatching {
                    json.parseToJsonElement(raw).jsonObject["error"]
                        ?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                }.getOrNull()
                error(errMsg ?: "Gemini 请求失败 (HTTP ${resp.code})")
            }
            return json.parseToJsonElement(raw).jsonObject
        }
    }

    internal fun parseResponse(root: JsonObject): Triple<String, List<GeminiFunctionCall>, JsonObject?> {
        val candidate = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject ?: return Triple("", emptyList(), null)
        val content = candidate["content"]?.jsonObject ?: return Triple("", emptyList(), null)
        val parts = content["parts"]?.jsonArray ?: return Triple("", emptyList(), content)

        val texts = mutableListOf<String>()
        val calls = mutableListOf<GeminiFunctionCall>()

        for (partEl in parts) {
            val part = partEl.jsonObject
            part["text"]?.jsonPrimitive?.contentOrNull?.let { if (it.isNotBlank()) texts += it }
            val fc = part["functionCall"]?.jsonObject
            if (fc != null) {
                val name = fc["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val argsObj = fc["args"]?.jsonObject
                val argsMap = buildMap {
                    argsObj?.forEach { (k, v) ->
                        put(k, jsonElementToString(v))
                    }
                }
                if (name.isNotBlank()) {
                    calls += GeminiFunctionCall(name = name, args = argsMap)
                }
            }
        }
        return Triple(texts.joinToString("\n").trim(), calls, content)
    }

    private fun jsonElementToString(el: JsonElement): String {
        return when (el) {
            is JsonPrimitive -> el.content
            else -> el.toString()
        }
    }

    private fun buildToolDeclarations(): JsonArray = buildJsonArray {
        add(buildJsonObject {
            put("functionDeclarations", buildJsonArray {
                add(buildJsonObject {
                    put("name", "set_alarm")
                    put("description", "在手机系统时钟中设定一个闹钟")
                    put("parameters", buildJsonObject {
                        put("type", "OBJECT")
                        put("properties", buildJsonObject {
                            put("hour", buildJsonObject {
                                put("type", "INTEGER")
                                put("description", "24小时制的小时，0 到 23")
                            })
                            put("minute", buildJsonObject {
                                put("type", "INTEGER")
                                put("description", "分钟，0 到 59")
                            })
                            put("message", buildJsonObject {
                                put("type", "STRING")
                                put("description", "闹钟标签备注，例如起床、开会")
                            })
                        })
                        put("required", buildJsonArray {
                            add(JsonPrimitive("hour"))
                            add(JsonPrimitive("minute"))
                        })
                    })
                })

                add(buildJsonObject {
                    put("name", "set_timer")
                    put("description", "在手机系统时钟中设定一个倒计时/计时器")
                    put("parameters", buildJsonObject {
                        put("type", "OBJECT")
                        put("properties", buildJsonObject {
                            put("seconds", buildJsonObject {
                                put("type", "INTEGER")
                                put("description", "倒计时总秒数，例如 5 分钟为 300")
                            })
                            put("message", buildJsonObject {
                                put("type", "STRING")
                                put("description", "计时器备注，例如泡面、番茄钟")
                            })
                        })
                        put("required", buildJsonArray {
                            add(JsonPrimitive("seconds"))
                        })
                    })
                })

                add(buildJsonObject {
                    put("name", "switch_display_mode")
                    put("description", "切换 DeskHub 桌面显示模式")
                    put("parameters", buildJsonObject {
                        put("type", "OBJECT")
                        put("properties", buildJsonObject {
                            put("mode", buildJsonObject {
                                put("type", "STRING")
                                put("description", "可选值：clock（纯时钟）、photo_frame（电子相簿）、split（时钟+相册双栏）")
                            })
                        })
                        put("required", buildJsonArray {
                            add(JsonPrimitive("mode"))
                        })
                    })
                })

                add(buildJsonObject {
                    put("name", "set_screen_sleep")
                    put("description", "关闭屏幕进入黑屏待机，或唤醒屏幕")
                    put("parameters", buildJsonObject {
                        put("type", "OBJECT")
                        put("properties", buildJsonObject {
                            put("sleep", buildJsonObject {
                                put("type", "BOOLEAN")
                                put("description", "true 表示熄屏休眠，false 表示唤醒屏幕")
                            })
                        })
                        put("required", buildJsonArray {
                            add(JsonPrimitive("sleep"))
                        })
                    })
                })

                add(buildJsonObject {
                    put("name", "get_device_status")
                    put("description", "查询手机当前电量、充电状态、电池温度和房间环境光亮度")
                    put("parameters", buildJsonObject {
                        put("type", "OBJECT")
                        put("properties", buildJsonObject {})
                    })
                })
            })
        })
    }
}
