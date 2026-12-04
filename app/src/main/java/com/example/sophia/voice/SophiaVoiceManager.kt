package com.example.sophia.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.sophia.model.AppLanguage
import com.example.sophia.model.VoiceState
import com.example.sophia.model.VoiceUiStatus
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Natural Female Voice Personality & Speech Engine for Sophia AI.
 * Selects the warmest available female Hindi/English Android TTS voice,
 * inserts subtle conversational pauses across sentence boundaries,
 * and cleans markdown symbols so spoken delivery never sounds robotic.
 */
class SophiaVoiceManager(
    private val context: Context,
    private val onFinalSpeechResult: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var currentLanguage: AppLanguage = AppLanguage.HINDI
    private var speechRate: Float = 1.0f
    private var speechPitch: Float = 1.03f
    private var lastBatchEndId: String? = null

    private val _voiceStatus = MutableStateFlow(
        VoiceUiStatus(
            speechRecognitionAvailable = SpeechRecognizer.isRecognitionAvailable(context)
        )
    )
    val voiceStatus: StateFlow<VoiceUiStatus> = _voiceStatus.asStateFlow()

    init {
        initTts()
    }

    private fun initTts() {
        tts = TextToSpeech(context.applicationContext) { status ->
            val ready = status == TextToSpeech.SUCCESS
            if (ready) {
                applyTtsConfig(currentLanguage, speechRate, speechPitch)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _voiceStatus.update {
                            it.copy(
                                state = VoiceState.SPEAKING,
                                statusMessage = speakingStatusLabel(currentLanguage)
                            )
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId != null && lastBatchEndId != null && utteranceId != lastBatchEndId) {
                            return
                        }
                        _voiceStatus.update {
                            if (it.state == VoiceState.SPEAKING) {
                                it.copy(state = VoiceState.IDLE, statusMessage = "")
                            } else {
                                it
                            }
                        }
                    }

                    @Deprecated("Deprecated in Android API")
                    override fun onError(utteranceId: String?) {
                        _voiceStatus.update {
                            it.copy(state = VoiceState.IDLE, statusMessage = "")
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _voiceStatus.update {
                            it.copy(state = VoiceState.IDLE, statusMessage = "")
                        }
                    }
                })
            }
            _voiceStatus.update { it.copy(ttsReady = ready) }
        }
    }

    fun updateVoicePreferences(language: AppLanguage, rate: Float, pitch: Float) {
        currentLanguage = language
        speechRate = rate
        speechPitch = pitch
        applyTtsConfig(language, rate, pitch)
    }

    private fun applyTtsConfig(language: AppLanguage, rate: Float, pitch: Float) {
        val engine = tts ?: return
        val result = engine.setLanguage(language.ttsLocale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.ENGLISH)
        }
        selectBestNaturalFemaleVoice(engine, language)
        engine.setSpeechRate(rate.coerceIn(0.6f, 1.8f))
        engine.setPitch(pitch.coerceIn(0.7f, 1.5f))
    }

    private fun selectBestNaturalFemaleVoice(engine: TextToSpeech, language: AppLanguage) {
        val availableVoices = runCatching { engine.voices }.getOrNull() ?: return
        val targetLang = when (language) {
            AppLanguage.HINDI, AppLanguage.HINGLISH -> "hi"
            AppLanguage.ENGLISH -> "en"
        }
        val preferred = availableVoices
            .filter { voice ->
                voice.locale.language.equals(targetLang, ignoreCase = true) &&
                    !voice.isNetworkConnectionRequired
            }
            .ifEmpty {
                availableVoices.filter { it.locale.language.equals(targetLang, ignoreCase = true) }
            }

        // Score higher for female-named / local natural voices and India locale
        val chosen: Voice? = preferred.maxByOrNull { voice ->
            var score = 0
            val n = voice.name.lowercase()
            if (voice.locale.country.equals("IN", ignoreCase = true)) score += 30
            if (voice.quality >= Voice.QUALITY_HIGH) score += 25
            if ("female" in n || "hid" in n || "hie" in n || "iob" in n || "sfg" in n || "neural" in n || "natural" in n) {
                score += 20
            }
            if ("male" in n) score -= 40
            score
        }
        if (chosen != null) {
            runCatching { engine.voice = chosen }
        }
    }

    fun startListening(language: AppLanguage) {
        currentLanguage = language
        mainHandler.post {
            stopSpeakingInternal()
            val available = SpeechRecognizer.isRecognitionAvailable(context)
            if (!available) {
                _voiceStatus.update {
                    it.copy(
                        state = VoiceState.ERROR,
                        speechRecognitionAvailable = false,
                        statusMessage = when (language) {
                            AppLanguage.HINDI -> "इस फोन पर Android SpeechRecognizer सेवा उपलब्ध नहीं है। कृपया टेक्स्ट कमांड का उपयोग करें।"
                            AppLanguage.HINGLISH -> "Is phone par Android SpeechRecognizer service available nahi hai. Kripya text command use karein."
                            AppLanguage.ENGLISH -> "Android SpeechRecognizer service is not available on this device. Please use text commands."
                        }
                    )
                }
                return@post
            }

            try {
                speechRecognizer?.destroy()
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(createListener(language))
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.speechLocaleTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.speechLocaleTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }

                _voiceStatus.update {
                    it.copy(
                        state = VoiceState.LISTENING,
                        partialTranscript = "",
                        rmsLevel = 0.1f,
                        speechRecognitionAvailable = true,
                        statusMessage = listeningStatusLabel(language)
                    )
                }
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                _voiceStatus.update {
                    it.copy(
                        state = VoiceState.ERROR,
                        rmsLevel = 0f,
                        statusMessage = e.localizedMessage ?: "Voice input failed to start."
                    )
                }
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
                // Safe ignore
            }
            _voiceStatus.update {
                if (it.state == VoiceState.LISTENING) {
                    it.copy(state = VoiceState.PROCESSING, rmsLevel = 0f)
                } else {
                    it
                }
            }
        }
    }

    fun cancelAllVoice() {
        mainHandler.post {
            try {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
                speechRecognizer = null
            } catch (_: Exception) {
                // Safe cleanup
            }
            stopSpeakingInternal()
            _voiceStatus.update {
                it.copy(
                    state = VoiceState.IDLE,
                    partialTranscript = "",
                    rmsLevel = 0f,
                    statusMessage = ""
                )
            }
        }
    }

    fun speak(text: String, language: AppLanguage, rate: Float, pitch: Float) {
        val cleaned = sanitizeForSpeech(text)
        if (cleaned.isBlank()) return
        currentLanguage = language
        speechRate = rate
        speechPitch = pitch
        mainHandler.post {
            val engine = tts ?: return@post
            if (!_voiceStatus.value.ttsReady) return@post
            applyTtsConfig(language, rate, pitch)

            val chunks = splitIntoNaturalSpeechChunks(cleaned)
            val batchId = UUID.randomUUID().toString()
            val finalUtteranceId = "sophia_${batchId}_end"
            lastBatchEndId = finalUtteranceId

            chunks.forEachIndexed { index, chunk ->
                val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                val isLast = index == chunks.lastIndex
                val uid = if (isLast) finalUtteranceId else "sophia_${batchId}_$index"
                engine.speak(chunk, queueMode, null, uid)
                if (!isLast) {
                    val pauseMs = if (chunk.endsWith("?") || chunk.endsWith("!")) 220L else 170L
                    engine.playSilentUtterance(pauseMs, TextToSpeech.QUEUE_ADD, "sophia_${batchId}_p_$index")
                }
            }
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            stopSpeakingInternal()
            _voiceStatus.update {
                if (it.state == VoiceState.SPEAKING) {
                    it.copy(state = VoiceState.IDLE, statusMessage = "")
                } else {
                    it
                }
            }
        }
    }

    private fun stopSpeakingInternal() {
        lastBatchEndId = null
        try {
            tts?.stop()
        } catch (_: Exception) {
            // Safe ignore
        }
    }

    fun release() {
        mainHandler.post {
            try {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
                speechRecognizer = null
            } catch (_: Exception) {
                // Ignore
            }
            try {
                tts?.stop()
                tts?.shutdown()
                tts = null
            } catch (_: Exception) {
                // Ignore
            }
        }
    }

    private fun createListener(language: AppLanguage): RecognitionListener {
        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _voiceStatus.update {
                    it.copy(
                        state = VoiceState.LISTENING,
                        statusMessage = listeningStatusLabel(language)
                    )
                }
            }

            override fun onBeginningOfSpeech() {
                _voiceStatus.update { it.copy(state = VoiceState.LISTENING) }
            }

            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
                _voiceStatus.update { it.copy(rmsLevel = normalized) }
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                _voiceStatus.update {
                    it.copy(state = VoiceState.PROCESSING, rmsLevel = 0f)
                }
            }

            override fun onError(error: Int) {
                val message = mapSpeechError(error, language)
                _voiceStatus.update {
                    it.copy(
                        state = if (error == SpeechRecognizer.ERROR_CLIENT) VoiceState.IDLE else VoiceState.ERROR,
                        rmsLevel = 0f,
                        statusMessage = if (error == SpeechRecognizer.ERROR_CLIENT) "" else message
                    )
                }
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val transcript = matches?.firstOrNull()?.trim().orEmpty()
                _voiceStatus.update {
                    it.copy(
                        state = VoiceState.IDLE,
                        partialTranscript = "",
                        rmsLevel = 0f,
                        statusMessage = ""
                    )
                }
                if (transcript.isNotEmpty()) {
                    onFinalSpeechResult(transcript)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    _voiceStatus.update { it.copy(partialTranscript = partial) }
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        }
    }

    private fun listeningStatusLabel(language: AppLanguage): String = when (language) {
        AppLanguage.HINDI -> "सुन रही हूँ... कृपया बोलें"
        AppLanguage.HINGLISH -> "Sun rahi hoon... kripya bolein"
        AppLanguage.ENGLISH -> "Listening... speak now"
    }

    private fun speakingStatusLabel(language: AppLanguage): String = when (language) {
        AppLanguage.HINDI -> "सोफ़िया बोल रही है..."
        AppLanguage.HINGLISH -> "Sophia bol rahi hai..."
        AppLanguage.ENGLISH -> "Sophia is speaking..."
    }

    private fun mapSpeechError(errorCode: Int, language: AppLanguage): String {
        return when (errorCode) {
            SpeechRecognizer.ERROR_NO_MATCH -> when (language) {
                AppLanguage.HINDI -> "आवाज़ साफ़ समझ नहीं आई। कृपया फिर से बोलें या टाइप करें।"
                AppLanguage.HINGLISH -> "Awaaz saaf samajh nahi aayi. Phir se bolein ya type karein."
                AppLanguage.ENGLISH -> "Could not recognize speech clearly. Please try again or type."
            }
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> when (language) {
                AppLanguage.HINDI -> "कोई आवाज़ सुनाई नहीं दी। माइक दबाकर फिर बोलें।"
                AppLanguage.HINGLISH -> "Koi awaaz sunai nahi di. Mic dabakar phir bolein."
                AppLanguage.ENGLISH -> "No speech detected. Tap the mic and try again."
            }
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> when (language) {
                AppLanguage.HINDI -> "माइक्रोफ़ोन की अनुमति आवश्यक है।"
                AppLanguage.HINGLISH -> "Microphone permission zaroori hai."
                AppLanguage.ENGLISH -> "Microphone permission is required."
            }
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> when (language) {
                AppLanguage.HINDI -> "स्पीच सेवा के लिए नेटवर्क नहीं मिल रहा। आप टेक्स्ट कमांड भेज सकते हैं।"
                AppLanguage.HINGLISH -> "Speech service ke liye network nahi mil raha. Aap text command bhej sakte hain."
                AppLanguage.ENGLISH -> "Speech service requires network connectivity. You can use text commands."
            }
            else -> when (language) {
                AppLanguage.HINDI -> "वॉइस इनपुट में समस्या आई (कोड $errorCode)। कृपया फिर कोशिश करें।"
                AppLanguage.HINGLISH -> "Voice input mein issue aaya (code $errorCode). Phir se try karein."
                AppLanguage.ENGLISH -> "Voice input encountered an error (code $errorCode). Please retry."
            }
        }
    }

    companion object {
        fun sanitizeForSpeech(text: String): String {
            return text
                .replace(Regex("https?://\\S+"), "")
                .replace(Regex("[*_`~#>]+"), " ")
                .replace("•", ",")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        fun splitIntoNaturalSpeechChunks(text: String): List<String> {
            val rawParts = text.split(Regex("(?<=[।.!?])\\s+"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (rawParts.isEmpty()) return listOf(text)
            val merged = ArrayList<String>()
            val current = StringBuilder()
            for (part in rawParts) {
                if (current.length + part.length < 130) {
                    if (current.isNotEmpty()) current.append(' ')
                    current.append(part)
                } else {
                    if (current.isNotEmpty()) {
                        merged.add(current.toString())
                        current.clear()
                    }
                    merged.add(part)
                }
            }
            if (current.isNotEmpty()) merged.add(current.toString())
            return merged
        }
    }
}
