package org.futo.voiceinput.shared

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleCoroutineScope
import org.futo.voiceinput.shared.types.AudioRecognizerListener
import org.futo.voiceinput.shared.types.InferenceState
import org.futo.voiceinput.shared.types.Language
import org.futo.voiceinput.shared.types.MagnitudeState
import org.futo.voiceinput.shared.speech.SpeechBackend
import org.futo.voiceinput.shared.speech.BackendError
import org.futo.voiceinput.shared.ui.InnerRecognize
import org.futo.voiceinput.shared.ui.MicrophoneDeviceState
import org.futo.voiceinput.shared.ui.PartialDecodingResult
import org.futo.voiceinput.shared.ui.RecognizeLoadingCircle
import org.futo.voiceinput.shared.ui.RecognizeMicError
import org.futo.voiceinput.shared.whisper.DecodingConfiguration
import org.futo.voiceinput.shared.whisper.ModelManager
import org.futo.voiceinput.shared.whisper.MultiModelRunConfiguration

data class RecognizerViewSettings(
    val shouldShowVerboseFeedback: Boolean,
    val shouldShowInlinePartialResult: Boolean,
    val shouldAnimateBubble: Boolean,

    val modelRunConfiguration: MultiModelRunConfiguration,
    val decodingConfiguration: DecodingConfiguration,
    val recordingConfiguration: RecordingSettings
)

private val VerboseAnnotations = hashMapOf(
    InferenceState.ExtractingMel to R.string.extracting_features,
    InferenceState.LoadingModel to R.string.loading_model,
    InferenceState.Encoding to R.string.processing,
    InferenceState.DecodingLanguage to R.string.decoding,
    InferenceState.SwitchingModel to R.string.switching_model,
    InferenceState.DecodingStarted to R.string.decoding
)

private val DefaultAnnotations = hashMapOf(
    InferenceState.ExtractingMel to R.string.processing,
    InferenceState.LoadingModel to R.string.processing,
    InferenceState.Encoding to R.string.processing,
    InferenceState.DecodingLanguage to R.string.processing,
    InferenceState.SwitchingModel to R.string.switching_model,
    InferenceState.DecodingStarted to R.string.processing
)

interface RecognizerViewListener {
    fun cancelled()

    fun failed(error: BackendError) {}

    fun recordingStarted(device: MicrophoneDeviceState)

    fun finished(result: String)

    fun partialResult(result: String)

    // Return true if a permission modal was shown, otherwise return false
    fun requestPermission(onGranted: () -> Unit, onRejected: () -> Unit): Boolean

    fun openSettings()

    /** Where "fix this" should lead for backend errors; defaults to [openSettings]. */
    fun openVoiceSettings() { openSettings() }
}

class RecognizerView(
    private val context: Context,
    private val listener: RecognizerViewListener,
    private val settings: RecognizerViewSettings,
    lifecycleScope: LifecycleCoroutineScope,
    modelManager: ModelManager,
    backend: SpeechBackend? = null
) {
    private val magnitudeState = mutableFloatStateOf(0.0f)
    private val statusState = mutableStateOf(MagnitudeState.NOT_TALKED_YET)

    enum class CurrentView {
        LoadingCircle, PartialDecodingResult, InnerRecognize, PermissionError, ModelError, BackendError
    }

    private val loadingCircleText = mutableStateOf("")
    private val partialDecodingText = mutableStateOf("")
    private val backendErrorText = mutableStateOf("")
    private val currentViewState = mutableStateOf(CurrentView.LoadingCircle)

    /** Where a dictation is, for callers that draw their own UI instead of [Content]. */
    enum class Phase {
        Loading, Listening, Processing, PermissionError, ModelError, BackendError
    }

    // LoadingCircle is shown both while starting and after recording; this tells them apart
    private val isProcessing = mutableStateOf(false)
    private val backendErrorState = mutableStateOf<BackendError?>(null)

    val phase: State<Phase> = derivedStateOf {
        when (currentViewState.value) {
            CurrentView.LoadingCircle -> if (isProcessing.value) Phase.Processing else Phase.Loading
            CurrentView.PartialDecodingResult, CurrentView.InnerRecognize -> Phase.Listening
            CurrentView.PermissionError -> Phase.PermissionError
            CurrentView.ModelError -> Phase.ModelError
            CurrentView.BackendError -> Phase.BackendError
        }
    }

    /**
     * The input level while listening, 0 to 1, updated about every 100 ms; stays 0 when the
     * animate-bubble setting is off. For callers that draw their own UI instead of [Content].
     */
    val magnitude: FloatState = magnitudeState

    /** The backend failure behind [Phase.BackendError]; null before any failure. */
    val backendError: State<BackendError?> = backendErrorState

    /** The message [Content] shows for the current error phase; empty otherwise. */
    val errorText: State<String> = derivedStateOf {
        when (phase.value) {
            Phase.PermissionError -> context.getString(R.string.grant_microphone_permission_to_use_voice_input)
            Phase.ModelError -> context.getString(R.string.model_load_error)
            Phase.BackendError -> backendErrorText.value
            else -> ""
        }
    }

    private val currentDeviceState = mutableStateOf(MicrophoneDeviceState(
        bluetoothAvailable = false,
        bluetoothActive = false,
        setBluetooth = { },
        deviceName = "",
        bluetoothPreferredByUser = false
    ))

    @Composable
    fun Content() {
        when (currentViewState.value) {
            CurrentView.LoadingCircle -> {
                Column {
                    RecognizeLoadingCircle(text = loadingCircleText.value)
                }
            }

            CurrentView.PartialDecodingResult -> {
                Column {
                    PartialDecodingResult(text = partialDecodingText.value)
                }
            }

            CurrentView.InnerRecognize -> {
                InnerRecognize(
                    magnitude = magnitudeState,
                    state = statusState,
                    device = currentDeviceState
                )
            }

            CurrentView.PermissionError -> {
                Column {
                    RecognizeMicError(openSettings = { recognizer.openPermissionSettings() })
                }
            }

            CurrentView.ModelError -> {
                Box(modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        enabled = true,
                        onClickLabel = null,
                        onClick = {
                            listener.openSettings()
                        },
                        role = null,
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() })) {
                    Text(
                        stringResource(R.string.model_load_error),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(8.dp), textAlign = TextAlign.Center)
                }
            }

            CurrentView.BackendError -> {
                Box(modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        enabled = true,
                        onClickLabel = null,
                        onClick = { listener.openVoiceSettings() },
                        role = null,
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() })) {
                    Text(
                        backendErrorText.value,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(16.dp),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }

    fun finish() {
        recognizer.finish()
    }

    fun cancel() {
        recognizer.cancel()
    }

    private val audioRecognizerListener = object : AudioRecognizerListener {
        override fun cancelled() {
            listener.cancelled()
        }

        override fun failed(error: BackendError) {
            backendErrorText.value = context.getString(
                when (error) {
                    BackendError.NoKey -> R.string.voice_input_error_no_key
                    BackendError.Auth -> R.string.voice_input_error_auth
                    BackendError.Billing -> R.string.voice_input_error_billing
                    BackendError.Network -> R.string.voice_input_error_network
                    BackendError.Limit -> R.string.voice_input_error_limit
                    BackendError.Timeout -> R.string.voice_input_error_timeout
                    BackendError.ModelMissing -> R.string.model_load_error
                    BackendError.Unknown -> R.string.voice_input_error_generic
                }
            )
            backendErrorState.value = error
            currentViewState.value = CurrentView.BackendError
        }

        override fun finished(result: String) {
            listener.finished(result)
        }

        override fun languageDetected(language: Language) {
            // TODO
        }

        override fun modelLoadingFailed() {
            listener.cancelled()
            currentViewState.value = CurrentView.ModelError
        }

        override fun partialResult(result: String) {
            listener.partialResult(result)
            if (settings.shouldShowInlinePartialResult && result.isNotBlank()) {
                partialDecodingText.value = result
                currentViewState.value = CurrentView.PartialDecodingResult
            }
        }


        override fun decodingStatus(status: InferenceState) {
            val text = context.getString(
                when (settings.shouldShowVerboseFeedback) {
                    true -> VerboseAnnotations[status]!!
                    false -> DefaultAnnotations[status]!!
                }
            )

            loadingCircleText.value = text
            currentViewState.value = CurrentView.LoadingCircle
        }

        override fun loading() {
            isProcessing.value = false
            loadingCircleText.value = context.getString(R.string.initializing)
            currentViewState.value = CurrentView.LoadingCircle
        }

        override fun needPermission(onResult: (Boolean) -> Unit) {
            val shown = listener.requestPermission(
                onGranted = {
                    onResult(true)
                },
                onRejected = {
                    onResult(false)
                    currentViewState.value = CurrentView.PermissionError
                }
            )

            if(!shown) {
                currentViewState.value = CurrentView.PermissionError
            }
        }

        override fun recordingStarted(device: MicrophoneDeviceState) {
            updateMagnitude(0.0f, MagnitudeState.NOT_TALKED_YET)
            currentDeviceState.value = device
            listener.recordingStarted(device)
        }

        override fun updateMagnitude(magnitude: Float, state: MagnitudeState) {
            if(settings.shouldAnimateBubble) magnitudeState.floatValue = magnitude
            statusState.value = state
            currentViewState.value = CurrentView.InnerRecognize
        }

        override fun processing() {
            isProcessing.value = true
            loadingCircleText.value = context.getString(R.string.processing)
            currentViewState.value = CurrentView.LoadingCircle
        }
    }

    private val recognizer: AudioRecognizer = AudioRecognizer(
        context = context,
        lifecycleScope = lifecycleScope,
        modelManager = modelManager,
        listener = audioRecognizerListener,
        settings = AudioRecognizerSettings(
            modelRunConfiguration = settings.modelRunConfiguration,
            decodingConfiguration = settings.decodingConfiguration,
            recordingConfiguration = settings.recordingConfiguration
        ),
        backend = backend
    )

    fun reset() {
        recognizer.reset()
    }

    fun start() {
        recognizer.start()
    }
}
