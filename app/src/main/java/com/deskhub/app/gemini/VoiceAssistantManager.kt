package com.deskhub.app.gemini

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class VoiceState {
    IDLE,
    WAKE_STANDBY,
    LISTENING_COMMAND,
    THINKING,
    SPEAKING
}

/**
 * Manages on-device Android SpeechRecognizer (single-shot command + optional wake-word loop),
 * TextToSpeech replies, and launching the phone's system Google Gemini / Voice Assistant.
 */
class VoiceAssistantManager(
    private val context: Context,
    private val onCommandRecognized: (String) -> Unit,
    private val onWakeWordDetected: (remainingCommand: String?) -> Unit,
    private val onErrorMessage: (String) -> Unit
) : TextToSpeech.OnInitListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var wakeModeActive = false
    private var wakeWords: List<String> = listOf("gemini", "杰米尼", "吉米尼", "小助手")
    private var languageTag: String = "zh-TW"

    private val _voiceState = MutableStateFlow(VoiceState.IDLE)
    val voiceState: StateFlow<VoiceState> = _voiceState.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    init {
        tts = TextToSpeech(context.applicationContext, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            applyTtsLanguage(languageTag)
        }
    }

    fun configure(languageTag: String, wakeWordsCsv: String) {
        this.languageTag = languageTag.ifBlank { "zh-TW" }
        this.wakeWords = wakeWordsCsv
            .split(",", "，", ";", " ")
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
            .ifEmpty { listOf("gemini") }
        if (ttsReady) {
            applyTtsLanguage(this.languageTag)
        }
    }

    private fun applyTtsLanguage(tag: String) {
        val locale = Locale.forLanguageTag(tag)
        val res = tts?.setLanguage(locale)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts?.setLanguage(Locale.getDefault())
        }
    }

    fun startCommandListening() {
        mainHandler.post {
            stopRecognizerInternal()
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onErrorMessage("当前设备未安装语音识别服务（建议安装 Google 语音服务或直接唤起系统 Gemini）")
                return@post
            }
            tts?.stop()
            _partialTranscript.value = ""
            _voiceState.value = VoiceState.LISTENING_COMMAND
            startRecognizer(isWakeLoop = false)
        }
    }

    fun setWakeWordListening(enabled: Boolean) {
        mainHandler.post {
            wakeModeActive = enabled
            if (!enabled) {
                if (_voiceState.value == VoiceState.WAKE_STANDBY) {
                    stopRecognizerInternal()
                    _voiceState.value = VoiceState.IDLE
                }
                return@post
            }
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                wakeModeActive = false
                return@post
            }
            if (_voiceState.value == VoiceState.IDLE) {
                _voiceState.value = VoiceState.WAKE_STANDBY
                startRecognizer(isWakeLoop = true)
            }
        }
    }

    fun setThinking() {
        _voiceState.value = VoiceState.THINKING
    }

    fun speak(text: String, ttsEnabled: Boolean) {
        if (!ttsEnabled || !ttsReady || text.isBlank()) {
            returnToIdleOrWake()
            return
        }
        mainHandler.post {
            _voiceState.value = VoiceState.SPEAKING
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "deskhub_reply")
            // Resume wake-word standby after estimated speaking window
            val delayMs = (text.length * 160L).coerceIn(1800L, 12_000L)
            mainHandler.postDelayed({ returnToIdleOrWake() }, delayMs)
        }
    }

    fun stopAll() {
        mainHandler.post {
            wakeModeActive = false
            stopRecognizerInternal()
            tts?.stop()
            _partialTranscript.value = ""
            _voiceState.value = VoiceState.IDLE
        }
    }

    fun returnToIdleOrWake() {
        mainHandler.post {
            _partialTranscript.value = ""
            if (wakeModeActive) {
                _voiceState.value = VoiceState.WAKE_STANDBY
                scheduleWakeRestart(600L)
            } else {
                _voiceState.value = VoiceState.IDLE
            }
        }
    }

    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        stopRecognizerInternal()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    private fun startRecognizer(isWakeLoop: Boolean) {
        stopRecognizerInternal()
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        speechRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (!isWakeLoop && text.isNotBlank()) {
                    _partialTranscript.value = text
                }
            }

            override fun onResults(results: Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                    .trim()

                if (isWakeLoop) {
                    val matched = matchWakeWord(text)
                    if (matched != null) {
                        val remainder = matched.trim().ifBlank { null }
                        onWakeWordDetected(remainder)
                        if (remainder != null) {
                            onCommandRecognized(remainder)
                        } else {
                            startCommandListening()
                        }
                    } else if (wakeModeActive) {
                        scheduleWakeRestart(400L)
                    } else {
                        _voiceState.value = VoiceState.IDLE
                    }
                } else {
                    if (text.isNotBlank()) {
                        _partialTranscript.value = text
                        onCommandRecognized(text)
                    } else {
                        returnToIdleOrWake()
                    }
                }
            }

            override fun onError(error: Int) {
                if (isWakeLoop) {
                    if (wakeModeActive) {
                        val backoff = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                            error == SpeechRecognizer.ERROR_NETWORK
                        ) 2500L else 900L
                        scheduleWakeRestart(backoff)
                    } else {
                        _voiceState.value = VoiceState.IDLE
                    }
                } else {
                    if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        onErrorMessage("语音识别失败 (错误码 $error)")
                    }
                    returnToIdleOrWake()
                }
            }
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, !isWakeLoop)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching {
            recognizer.startListening(intent)
        }.onFailure {
            if (!isWakeLoop) {
                onErrorMessage("无法启动麦克风语音识别: ${it.message}")
            }
            returnToIdleOrWake()
        }
    }

    private fun scheduleWakeRestart(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages("wake_restart")
        mainHandler.postDelayed({
            if (wakeModeActive && _voiceState.value == VoiceState.WAKE_STANDBY) {
                startRecognizer(isWakeLoop = true)
            }
        }, delayMs)
    }

    private fun stopRecognizerInternal() {
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    /**
     * Checks if [transcript] contains any configured wake word.
     * Returns the remaining command text after the wake word (may be empty), or null if no match.
     */
    internal fun matchWakeWord(transcript: String): String? {
        val lower = transcript.lowercase(Locale.ROOT)
        for (word in wakeWords) {
            val idx = lower.indexOf(word)
            if (idx >= 0) {
                return transcript.substring(idx + word.length).trim(' ', '，', ',', '。', '？', '?')
            }
        }
        return null
    }

    companion object {
        /**
         * Launches the installed Google Gemini app or Android's default Voice Assistant
         * (works seamlessly with system-level "Hey Google").
         */
        fun launchSystemGemini(context: Context): Boolean {
            val candidates = listOfNotNull(
                context.packageManager.getLaunchIntentForPackage("com.google.android.apps.bard"),
                Intent(Intent.ACTION_VOICE_COMMAND),
                Intent(Intent.ACTION_ASSIST)
            )
            for (intent in candidates) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (intent.resolveActivity(context.packageManager) != null) {
                    val launched = runCatching {
                        context.startActivity(intent)
                        true
                    }.getOrDefault(false)
                    if (launched) return true
                }
            }
            return false
        }
    }
}
