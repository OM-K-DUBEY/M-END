package com.example.voice

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.core.model.InstalledAppInfo
import com.example.core.model.VoiceCommandRecord
import com.example.data.db.VoiceHistoryDao
import com.example.data.db.VoiceHistoryEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID

sealed interface ParsedVoiceIntent {
    data class OpenApp(val appName: String) : ParsedVoiceIntent
    data class YouTubeSearch(val query: String) : ParsedVoiceIntent
    data class CreateFolder(val folderName: String) : ParsedVoiceIntent
    data object OpenLastProject : ParsedVoiceIntent
    data class SwitchSkill(val skillQuery: String) : ParsedVoiceIntent
    data class ReadFile(val fileName: String) : ParsedVoiceIntent
    data class AskAi(val prompt: String) : ParsedVoiceIntent
}

class VoiceController(
    private val context: Context,
    private val voiceHistoryDao: VoiceHistoryDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _rmsDb = MutableStateFlow(0f)
    val rmsDb: StateFlow<Float> = _rmsDb.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _ttsReady = MutableStateFlow(false)
    val ttsReady: StateFlow<Boolean> = _ttsReady.asStateFlow()

    private val _voiceError = MutableStateFlow<String?>(null)
    val voiceError: StateFlow<String?> = _voiceError.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsLanguageTag: String = "en-US"
    private var ttsRate: Float = 1.0f
    private var ttsPitch: Float = 1.0f

    val history: Flow<List<VoiceCommandRecord>> = voiceHistoryDao.observeHistory().map { list ->
        list.map {
            VoiceCommandRecord(
                id = it.id,
                transcript = it.transcript,
                actionTaken = it.actionTaken,
                succeeded = it.succeeded,
                timestamp = it.timestamp
            )
        }
    }

    fun initTts() {
        if (tts != null) return
        runCatching {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    _ttsReady.value = true
                    applyTtsConfig(ttsLanguageTag, ttsRate, ttsPitch)
                }
            }.apply {
                setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                    }
                })
            }
        }
    }

    fun applyTtsConfig(languageTag: String, rate: Float, pitch: Float) {
        ttsLanguageTag = languageTag
        ttsRate = rate
        ttsPitch = pitch
        tts?.let { engine ->
            val locale = Locale.forLanguageTag(languageTag)
            engine.language = locale
            engine.setSpeechRate(rate.coerceIn(0.5f, 2.0f))
            engine.setPitch(pitch.coerceIn(0.5f, 2.0f))
        }
    }

    fun speak(text: String) {
        if (text.isBlank()) return
        if (tts == null) initTts()
        val clean = text.replace(Regex("```[\\s\\S]*?```"), " code block ")
            .replace(Regex("[#*_`>]"), "")
            .take(3200)
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "mend_${System.currentTimeMillis()}")
    }

    fun stopSpeaking() {
        tts?.stop()
        _isSpeaking.value = false
    }

    fun startListening(
        languageTag: String,
        onFinalTranscript: (String) -> Unit
    ) {
        _voiceError.value = null
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _voiceError.value = "Speech recognition service is unavailable on this device."
            return
        }
        stopListening()
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        speechRecognizer = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _isListening.value = true
                _partialTranscript.value = ""
            }

            override fun onBeginningOfSpeech() {}

            override fun onRmsChanged(rmsdB: Float) {
                _rmsDb.value = rmsdB.coerceIn(0f, 12f)
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                _isListening.value = false
                _rmsDb.value = 0f
            }

            override fun onError(error: Int) {
                _isListening.value = false
                _rmsDb.value = 0f
                _voiceError.value = mapSpeechError(error)
            }

            override fun onResults(results: Bundle?) {
                _isListening.value = false
                _rmsDb.value = 0f
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val transcript = matches?.firstOrNull().orEmpty().trim()
                if (transcript.isNotBlank()) {
                    _partialTranscript.value = transcript
                    onFinalTranscript(transcript)
                } else {
                    _voiceError.value = "No speech recognized. Try again."
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!partial.isNullOrBlank()) {
                    _partialTranscript.value = partial
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        recognizer.startListening(intent)
    }

    fun stopListening() {
        runCatching {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
        _isListening.value = false
        _rmsDb.value = 0f
    }

    fun listLaunchableApps(): List<InstalledAppInfo> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
        return resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                if (label.isBlank()) null else InstalledAppInfo(appName = label, packageName = pkg)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.appName.lowercase() }
    }

    fun launchInstalledApp(appNameQuery: String): Result<String> {
        val q = appNameQuery.trim().lowercase()
        if (q.isBlank()) return Result.failure(IllegalArgumentException("App name cannot be empty."))
        val apps = listLaunchableApps()
        val match = apps.firstOrNull { it.appName.lowercase() == q }
            ?: apps.firstOrNull { it.appName.lowercase().contains(q) }
            ?: apps.firstOrNull { it.packageName.lowercase().contains(q) }
            ?: return Result.failure(IllegalStateException("App '$appNameQuery' is not installed or not launchable."))

        val launchIntent = context.packageManager.getLaunchIntentForPackage(match.packageName)
            ?: return Result.failure(IllegalStateException("No launch intent available for ${match.appName}."))
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(launchIntent)
            "Launched ${match.appName} (${match.packageName})."
        }
    }

    fun openYouTubeSearch(query: String): Result<String> {
        val clean = query.trim()
        if (clean.isBlank()) return Result.failure(IllegalArgumentException("YouTube search query is empty."))
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val url = Uri.parse("https://www.youtube.com/results?search_query=$encoded")
        val ytIntent = Intent(Intent.ACTION_VIEW, url).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            setPackage("com.google.android.youtube")
        }
        return runCatching {
            if (ytIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(ytIntent)
            } else {
                val browserIntent = Intent(Intent.ACTION_VIEW, url).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(browserIntent)
            }
            "Opened YouTube search for \"$clean\"."
        }
    }

    fun parseVoiceCommand(transcript: String): ParsedVoiceIntent {
        val raw = transcript.trim()
        val lower = raw.lowercase()

        // YouTube search / play
        val ytRegex = Regex("^(?:search|play|find|open)\\s+(.+?)\\s+(?:on|in)\\s+youtube$", RegexOption.IGNORE_CASE)
        ytRegex.find(raw)?.let { m ->
            return ParsedVoiceIntent.YouTubeSearch(m.groupValues[1].trim())
        }
        if (lower.startsWith("youtube search ")) {
            return ParsedVoiceIntent.YouTubeSearch(raw.substring(15).trim())
        }

        // Open last project
        if (lower.contains("open my last project") || lower.contains("open last project")) {
            return ParsedVoiceIntent.OpenLastProject
        }

        // Create folder
        val folderRegex = Regex("^create\\s+(?:a\\s+)?folder\\s+(?:named\\s+|called\\s+)?(.+)$", RegexOption.IGNORE_CASE)
        folderRegex.find(raw)?.let { m ->
            return ParsedVoiceIntent.CreateFolder(m.groupValues[1].trim())
        }

        // Switch skill
        val skillRegex = Regex("^switch\\s+(?:to\\s+)?(?:the\\s+)?(.+?)\\s+skill$", RegexOption.IGNORE_CASE)
        skillRegex.find(raw)?.let { m ->
            return ParsedVoiceIntent.SwitchSkill(m.groupValues[1].trim())
        }

        // Read file
        val readRegex = Regex("^read\\s+(?:file\\s+)?(.+)$", RegexOption.IGNORE_CASE)
        readRegex.find(raw)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotBlank() && !target.equals("this file", true)) {
                return ParsedVoiceIntent.ReadFile(target)
            }
        }

        // Open app
        val openRegex = Regex("^(?:open|launch|start)\\s+(.+)$", RegexOption.IGNORE_CASE)
        openRegex.find(raw)?.let { m ->
            return ParsedVoiceIntent.OpenApp(m.groupValues[1].trim())
        }

        // Ask AI
        val prompt = raw.removePrefix("ask ai to ").removePrefix("Ask AI to ").trim()
        return ParsedVoiceIntent.AskAi(prompt.ifBlank { raw })
    }

    fun recordHistory(transcript: String, actionTaken: String, succeeded: Boolean) {
        scope.launch(Dispatchers.IO) {
            voiceHistoryDao.insertRecord(
                VoiceHistoryEntity(
                    id = "vh_${UUID.randomUUID().toString().take(10)}",
                    transcript = transcript,
                    actionTaken = actionTaken,
                    succeeded = succeeded,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    fun clearHistory() {
        scope.launch(Dispatchers.IO) {
            voiceHistoryDao.clearHistory()
        }
    }

    fun release() {
        stopListening()
        tts?.shutdown()
        tts = null
    }

    private fun mapSpeechError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio capture error."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition network error."
        SpeechRecognizer.ERROR_NO_MATCH -> "No matching speech detected."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy; please wait."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard before timeout."
        else -> "Speech recognizer error (code $code)."
    }
}
