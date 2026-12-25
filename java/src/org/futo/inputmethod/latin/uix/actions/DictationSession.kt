package org.futo.inputmethod.latin.uix.actions

import android.view.KeyEvent
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.futo.inputmethod.latin.uix.ANIMATE_BUBBLE
import org.futo.inputmethod.latin.uix.AUDIO_FOCUS
import org.futo.inputmethod.latin.uix.CAN_EXPAND_SPACE
import org.futo.inputmethod.latin.uix.DISALLOW_SYMBOLS
import org.futo.inputmethod.latin.uix.ELEVENLABS_API_KEY
import org.futo.inputmethod.latin.uix.ELEVENLABS_BATCH_NO_VERBATIM
import org.futo.inputmethod.latin.uix.ELEVENLABS_BATCH_NUMBERS_FORMAT
import org.futo.inputmethod.latin.uix.ELEVENLABS_BATCH_REMOVE_HESITATIONS
import org.futo.inputmethod.latin.uix.ELEVENLABS_BATCH_TAG_AUDIO_EVENTS
import org.futo.inputmethod.latin.uix.ELEVENLABS_COMMIT
import org.futo.inputmethod.latin.uix.ELEVENLABS_FILTER_BACKGROUND
import org.futo.inputmethod.latin.uix.ELEVENLABS_KEEPALIVE_MS
import org.futo.inputmethod.latin.uix.ELEVENLABS_LANGUAGE
import org.futo.inputmethod.latin.uix.ELEVENLABS_MODE
import org.futo.inputmethod.latin.uix.ELEVENLABS_MODE_BATCH
import org.futo.inputmethod.latin.uix.ELEVENLABS_MODEL
import org.futo.inputmethod.latin.uix.ELEVENLABS_MULTILANG
import org.futo.inputmethod.latin.uix.ELEVENLABS_SECONDARY_LANGUAGES
import org.futo.inputmethod.latin.uix.ELEVENLABS_SILENCE_SECS
import org.futo.inputmethod.latin.uix.ENABLE_SOUND
import org.futo.inputmethod.latin.uix.KeyboardManagerForAction
import org.futo.inputmethod.latin.uix.PREFER_BLUETOOTH
import org.futo.inputmethod.latin.uix.ResourceHelper
import org.futo.inputmethod.latin.uix.SILENCE_AUTOSTOP_SECS
import org.futo.inputmethod.latin.uix.STRIP_SENTENCE_PERIODS
import org.futo.inputmethod.latin.uix.USE_PERSONAL_DICT
import org.futo.inputmethod.latin.uix.USE_VAD_AUTOSTOP
import org.futo.inputmethod.latin.uix.VOICE_BACKEND
import org.futo.inputmethod.latin.uix.VOICE_BACKEND_ELEVENLABS
import org.futo.inputmethod.latin.uix.defaultElevenLabsLanguageCodes
import org.futo.inputmethod.latin.uix.getSetting
import org.futo.inputmethod.latin.uix.setSetting
import org.futo.inputmethod.latin.uix.settings.SettingsActivity
import org.futo.inputmethod.latin.uix.utils.ModelOutputSanitizer
import org.futo.voiceinput.shared.ModelDoesNotExistException
import org.futo.voiceinput.shared.RecognizerView
import org.futo.voiceinput.shared.RecognizerViewListener
import org.futo.voiceinput.shared.RecognizerViewSettings
import org.futo.voiceinput.shared.RecordingSettings
import org.futo.voiceinput.shared.elevenlabs.ElevenLabsProtocol
import org.futo.voiceinput.shared.speech.BackendError
import org.futo.voiceinput.shared.speech.ElevenLabsBackend
import org.futo.voiceinput.shared.speech.ElevenLabsBatchBackend
import org.futo.voiceinput.shared.speech.SentencePeriods
import org.futo.voiceinput.shared.speech.SpeechBackend
import org.futo.voiceinput.shared.types.Language
import org.futo.voiceinput.shared.types.ModelLoader
import org.futo.voiceinput.shared.types.getLanguageFromWhisperString
import org.futo.voiceinput.shared.ui.MicrophoneDeviceState
import org.futo.voiceinput.shared.whisper.DecodingConfiguration
import org.futo.voiceinput.shared.whisper.MultiModelRunConfiguration
import java.util.Locale

/** What a dictation runs on, chosen from the voice settings and the keyboard's active locales. */
sealed interface DictationEngine {
    /** On-device dictation was chosen but no model fits [locale]. */
    data class NoModel(val locale: Locale) : DictationEngine

    /** [backend] is null for on-device whisper, which runs [model]. */
    class Ready(
        val model: ModelLoader,
        val locales: List<Locale>,
        val backend: SpeechBackend?
    ) : DictationEngine
}

fun chooseDictationEngine(manager: KeyboardManagerForAction): DictationEngine {
    val locales = manager.getActiveLocales()
    val context = manager.getContext()

    val useCloudEngine = context.getSetting(VOICE_BACKEND) == VOICE_BACKEND_ELEVENLABS

    // With a cloud engine selected no local model may be required. The whisper wiring still
    // needs a non-null ModelLoader, so a built-in placeholder is passed; it is never
    // loaded because AudioRecognizer only builds WhisperBackend when backend == null.
    val model = if (useCloudEngine) {
        ResourceHelper.BuiltInVoiceInputFallbacks["en"]!!
    } else {
        ResourceHelper.tryFindingVoiceInputModelForLocale(context, locales.firstOrNull() ?: Locale.ROOT)
    }

    if(model == null) {
        return DictationEngine.NoModel(locales.firstOrNull() ?: Locale.ROOT)
    } else {
        val backend = if (useCloudEngine) {
            val defaultLanguages = defaultElevenLabsLanguageCodes(locales)
            val storedLanguage = context.getSetting(ELEVENLABS_LANGUAGE)
            val storedSecondary = context.getSetting(ELEVENLABS_SECONDARY_LANGUAGES)
            val languageCode = storedLanguage.ifBlank { defaultLanguages.first }
            val secondaryValue = if (storedLanguage.isBlank() && storedSecondary.isBlank()) {
                defaultLanguages.second
            } else {
                storedSecondary
            }
            val secondaryLanguages = ElevenLabsProtocol.parseSecondaryLanguages(
                secondaryValue,
                languageCode
            )
            if (context.getSetting(ELEVENLABS_MODE) == ELEVENLABS_MODE_BATCH) {
                ElevenLabsBatchBackend(
                    apiKey = context.getSetting(ELEVENLABS_API_KEY),
                    noVerbatim = context.getSetting(ELEVENLABS_BATCH_NO_VERBATIM),
                    removeHesitations = context.getSetting(ELEVENLABS_BATCH_REMOVE_HESITATIONS),
                    numbersFormat = context.getSetting(ELEVENLABS_BATCH_NUMBERS_FORMAT),
                    tagAudioEvents = context.getSetting(ELEVENLABS_BATCH_TAG_AUDIO_EVENTS),
                    languageCode = languageCode,
                )
            } else {
                ElevenLabsBackend(
                    apiKey = context.getSetting(ELEVENLABS_API_KEY),
                    scope = manager.getLifecycleScope(),
                    model = context.getSetting(ELEVENLABS_MODEL),
                    commitStrategy = context.getSetting(ELEVENLABS_COMMIT),
                    silenceThresholdSecs = context.getSetting(ELEVENLABS_SILENCE_SECS)
                        .toDoubleOrNull() ?: ElevenLabsProtocol.DEFAULT_SILENCE_THRESHOLD_SECS,
                    filterBackgroundAudio = context.getSetting(ELEVENLABS_FILTER_BACKGROUND),
                    multilangMode = context.getSetting(ELEVENLABS_MULTILANG),
                    keepaliveIntervalMs = context.getSetting(ELEVENLABS_KEEPALIVE_MS)
                        .toLongOrNull() ?: 0L,
                    languageCode = languageCode,
                    secondaryLanguages = secondaryLanguages
                )
            }
        } else {
            null
        }

        return DictationEngine.Ready(model = model, locales = locales, backend = backend)
    }
}

/** Why a dictation stopped without text, for callers that show their own message. */
sealed interface DictationFailure {
    data object NoPermission : DictationFailure
    data class NoModel(val locale: Locale) : DictationFailure
    data object ModelLoad : DictationFailure
    data class Backend(val error: BackendError?) : DictationFailure
}

/** Where a session is, read from snapshot state (observe it with snapshotFlow or in Compose). */
sealed interface DictationStatus {
    data object Loading : DictationStatus
    data object Listening : DictationStatus
    data object Processing : DictationStatus
    data class Failed(val failure: DictationFailure) : DictationStatus
}

/**
 * One dictation: loads the voice settings, creates and starts a [RecognizerView] as soon as it is
 * constructed, and types the transcript through its own input transaction. Used by the mic
 * window (one session per window) and the voice-only panel (one session per mic tap).
 *
 * The owner learns the outcome from [Callbacks] and must call [close] when done with it, also
 * after it finished: that releases the recorder, audio focus and any cloud socket.
 */
class DictationSession(
    private val manager: KeyboardManagerForAction,
    private val state: VoiceInputPersistentState,
    engine: DictationEngine.Ready,
    /** Send the editor action (or Enter) after a non-blank transcript. */
    private val autoEnter: Boolean,
    private val callbacks: Callbacks
) : RecognizerViewListener {
    interface Callbacks {
        /** Called on the main thread after the text was typed (and Enter sent with autoEnter). */
        fun onFinished(committedText: String)

        /** Recording began (again, after a bluetooth switch). May be called off the main thread. */
        fun onRecordingStarted() {}

        /** The dictation stopped without a result. May be called off the main thread. */
        fun onCancelled() {}
    }

    val context = manager.getContext()

    private val model: ModelLoader = engine.model
    private val locales: List<Locale> = engine.locales
    private val backend: SpeechBackend? = engine.backend

    private var shouldPlaySounds: Boolean = false
    private var stripSentencePeriods: Boolean = false
    private fun loadSettings(): RecognizerViewSettings {
        val enableSound = context.getSetting(ENABLE_SOUND)
        val verboseFeedback = false//context.getSetting(VERBOSE_PROGRESS)
        val disallowSymbols = context.getSetting(DISALLOW_SYMBOLS)
        val useBluetoothAudio = context.getSetting(PREFER_BLUETOOTH)
        val requestAudioFocus = context.getSetting(AUDIO_FOCUS)
        val canExpandSpace = context.getSetting(CAN_EXPAND_SPACE)
        val useVAD = context.getSetting(USE_VAD_AUTOSTOP)
        val silenceAutoStopMs = ((context.getSetting(SILENCE_AUTOSTOP_SECS).toDoubleOrNull()
            ?: SILENCE_AUTOSTOP_SECS.default.toDouble()) * 1000).toLong()
        val usePersonalDict = context.getSetting(USE_PERSONAL_DICT)
        val animateBubble = context.getSetting(ANIMATE_BUBBLE)

        val primaryModel = model
        val languageSpecificModels = mutableMapOf<Language, ModelLoader>()
        val allowedLanguages = locales.mapNotNull { getLanguageFromWhisperString(it.language) }.toSet()
        val glossary = if(usePersonalDict) {
            state.userDictionaryObserver.getWords(locales).filter { it.shortcut.isNullOrEmpty() }.map { it.word }
        } else {
            emptyList()
        }

        shouldPlaySounds = enableSound
        stripSentencePeriods = context.getSetting(STRIP_SENTENCE_PERIODS)

        return RecognizerViewSettings(
            shouldShowInlinePartialResult = false,
            shouldShowVerboseFeedback = verboseFeedback,
            shouldAnimateBubble = animateBubble,
            modelRunConfiguration = MultiModelRunConfiguration(
                primaryModel = primaryModel,
                languageSpecificModels = languageSpecificModels
            ),
            decodingConfiguration = DecodingConfiguration(
                glossary = glossary,
                languages = allowedLanguages,
                suppressSymbols = disallowSymbols
            ),
            recordingConfiguration = RecordingSettings(
                preferBluetoothMic = useBluetoothAudio,
                requestAudioFocus = requestAudioFocus,
                canExpandSpace = canExpandSpace,
                silenceAutoStopMs = silenceAutoStopMs,
                useVADAutoStop = useVAD
            )
        )
    }

    private var recognizerView: MutableState<RecognizerView?> = mutableStateOf(null)
    private var modelException: MutableState<ModelDoesNotExistException?> = mutableStateOf(null)

    private val initJob = manager.getLifecycleScope().launch(Dispatchers.Default) {
        yield()
        val settings = loadSettings()

        yield()
        val recognizerView = try {
            RecognizerView(
                context = manager.getContext(),
                listener = this@DictationSession,
                settings = settings,
                lifecycleScope = manager.getLifecycleScope(),
                modelManager = state.modelManager,
                backend = backend
            )
        } catch(e: ModelDoesNotExistException) {
            modelException.value = e
            return@launch
        }

        this@DictationSession.recognizerView.value = recognizerView

        //yield()
        recognizerView.reset()

        //yield()
        recognizerView.start()
    }

    private var inputTransaction = manager.createInputTransaction()

    /** The running recognizer, once created; render its Content() for the stock UI. */
    val recognizerViewState: State<RecognizerView?>
        get() = recognizerView

    /** Set when the chosen whisper model file does not exist. */
    val modelExceptionState: State<ModelDoesNotExistException?>
        get() = modelException

    val status: DictationStatus
        get() {
            if (modelException.value != null) {
                return DictationStatus.Failed(DictationFailure.NoModel(locales.firstOrNull() ?: Locale.ROOT))
            }
            val view = recognizerView.value ?: return DictationStatus.Loading

            // A backend can fail while the recorder keeps running (no key, dropped socket); the
            // next magnitude update then switches the view back to listening. The failure stays.
            view.backendError.value?.let {
                return DictationStatus.Failed(DictationFailure.Backend(it))
            }

            return when (view.phase.value) {
                RecognizerView.Phase.Loading -> DictationStatus.Loading
                RecognizerView.Phase.Listening -> DictationStatus.Listening
                RecognizerView.Phase.Processing -> DictationStatus.Processing
                RecognizerView.Phase.PermissionError -> DictationStatus.Failed(DictationFailure.NoPermission)
                RecognizerView.Phase.ModelError -> DictationStatus.Failed(DictationFailure.ModelLoad)
                RecognizerView.Phase.BackendError -> DictationStatus.Failed(DictationFailure.Backend(view.backendError.value))
            }
        }

    /**
     * The microphone input level, 0 to 1, while recording (0 before the recognizer exists and
     * with the animate-bubble setting off). Snapshot state: read it where it should be observed.
     */
    val inputLevel: Float
        get() = recognizerView.value?.magnitude?.floatValue ?: 0f

    /** Stop recording and transcribe; does nothing before recording started. */
    fun finish() {
        recognizerView.value?.finish()
    }

    private var closed = false
    fun close() {
        if (closed) return
        closed = true

        inputTransaction.cancel()
        runBlocking { initJob.cancelAndJoin() }
        recognizerView.value?.cancel()
        state.modelManager.cancelAll()
    }

    private var wasFinished = false
    private var cancelPlayed = false
    override fun cancelled() {
        if (!wasFinished) {
            if (shouldPlaySounds && !cancelPlayed) {
                state.soundPlayer?.playCancelSound()
                cancelPlayed = true
            }
            inputTransaction.cancel()
            callbacks.onCancelled()
        }
    }

    override fun recordingStarted(device: MicrophoneDeviceState) {
        if (shouldPlaySounds) {
            state.soundPlayer?.playStartSound()
        }

        // Only set the setting if bluetooth is available, else it would reset the setting
        // every time it's used without a bluetooth device connected.
        if(device.bluetoothAvailable) {
            manager.getLifecycleScope().launch {
                context.setSetting(PREFER_BLUETOOTH, device.bluetoothActive)
            }
        }

        callbacks.onRecordingStarted()
    }

    /**
     * The text that is actually typed: the transcript, without sentence periods when
     * the user asked for that, fitted to what surrounds the cursor. The partial and
     * the final text go through the same steps so the preview matches the commit.
     */
    private fun textToType(result: String): String {
        val transcript = if (stripSentencePeriods) SentencePeriods.strip(result) else result
        return ModelOutputSanitizer.sanitize(transcript, inputTransaction.textContext)
    }

    override fun finished(result: String) {
        wasFinished = true

        manager.getLifecycleScope().launch(Dispatchers.Main) {
            val sanitized = textToType(result)
            inputTransaction.commit(sanitized)
            LastDictation.remember(sanitized)

            // A chat message usually wants the send key right after the transcript. Apps
            // that declare a send/go/search action want performEditorAction; a raw Enter
            // key event only added a blank line in those editors. Editors without an
            // action still get the key event, which some apps map to send themselves.
            if (sanitized.isNotBlank() && autoEnter) {
                delay(100)
                if (!inputTransaction.sendEditorAction()) {
                    manager.sendKeyEvent(KeyEvent.KEYCODE_ENTER, 0)
                }
                // The message went out (or a line was added); there is no insertion left
                // at the cursor for the undo key to take back.
                LastDictation.forget()
            }

            manager.announce(result)
            callbacks.onFinished(sanitized)
        }
    }

    override fun partialResult(result: String) {
        manager.getLifecycleScope().launch(Dispatchers.Main) {
            inputTransaction.updatePartial(textToType(result))
        }
    }

    override fun requestPermission(onGranted: () -> Unit, onRejected: () -> Unit): Boolean {
        return false
    }

    override fun openSettings() {
        SettingsActivity.openToNavDest(context, "languages")
    }

    override fun openVoiceSettings() {
        SettingsActivity.openToNavDest(context, "voiceInput")
    }
}
