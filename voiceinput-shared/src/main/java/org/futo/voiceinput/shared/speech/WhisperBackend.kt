package org.futo.voiceinput.shared.speech

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.futo.voiceinput.shared.ModelDoesNotExistException
import org.futo.voiceinput.shared.ggml.InferenceCancelledException
import org.futo.voiceinput.shared.ggml.InvalidModelException
import org.futo.voiceinput.shared.types.InferenceState
import org.futo.voiceinput.shared.types.Language
import org.futo.voiceinput.shared.types.ModelInferenceCallback
import org.futo.voiceinput.shared.types.ModelLoader
import org.futo.voiceinput.shared.whisper.DecodingConfiguration
import org.futo.voiceinput.shared.whisper.ModelManager
import org.futo.voiceinput.shared.whisper.MultiModelRunConfiguration
import org.futo.voiceinput.shared.whisper.MultiModelRunner
import org.futo.voiceinput.shared.whisper.isBlankResult
import java.nio.FloatBuffer

/**
 * Batch backend: keeps the whole utterance in memory and runs whisper when the
 * recording ends. This is the behaviour the keyboard had before Soniox, moved
 * behind [SpeechBackend] without changing what the user sees.
 */
class WhisperBackend(
    private val context: Context,
    modelManager: ModelManager,
    private val modelConfiguration: MultiModelRunConfiguration,
    private val decodingConfiguration: DecodingConfiguration,
    private val scope: CoroutineScope,
    private val sampleRate: Int = 16000,
    private val initialCapacitySamples: Int = 16000 * 30,
) : SpeechBackend {
    companion object {
        private const val GROWTH_SECONDS = 30
        private const val TAG = "WhisperBackend"
    }

    private val runner = MultiModelRunner(modelManager)

    private var buffer: FloatBuffer = FloatBuffer.allocate(initialCapacitySamples)
    private var writtenSamples = 0

    private var config: BackendConfig? = null
    private var callbacks: BackendCallbacks? = null
    private var readyJob: Job? = null

    @Volatile
    private var cancelled = false

    override fun start(config: BackendConfig, callbacks: BackendCallbacks) {
        if (this.config != null) return
        this.config = config
        this.callbacks = callbacks

        // The window calls reset() before start() when it opens (reset cancels the
        // backend, then start begins the utterance). A cancelled flag left over from
        // that would make push() drop every sample, so start() is a fresh beginning.
        cancelled = false

        readyJob = scope.launch(Dispatchers.Default) {
            try {
                verifyModelsExist()
                runner.preload(modelConfiguration)
                Log.i(TAG, "ready: model preloaded")
            } catch (e: ModelDoesNotExistException) {
                Log.w(TAG, "ready: model missing (${e.models.size} loaders)")
                callbacks.onFailed(BackendError.ModelMissing)
            } catch (e: InvalidModelException) {
                Log.w(TAG, "ready: invalid model", e)
                callbacks.onFailed(BackendError.ModelMissing)
            } catch (e: java.io.IOException) {
                Log.w(TAG, "ready: model io error", e)
                callbacks.onFailed(BackendError.ModelMissing)
            }
        }
    }

    override suspend fun awaitReady() {
        readyJob?.join()
    }

    override fun push(samples: FloatArray): PushResult {
        if (cancelled || samples.isEmpty()) return PushResult.Ok

        if (buffer.remaining() < samples.size) {
            val cfg = config
            if (cfg?.canExpandSpace == true && expand(samples.size, cfg.hardCapMs)) {
                // grown, fall through
            } else {
                return PushResult.CapacityExhausted
            }
        }

        buffer.put(samples)
        writtenSamples += samples.size
        return PushResult.Ok
    }

    override suspend fun finish(): FinishResult {
        awaitReady()

        // Nothing was recorded (cancelled, or the mic never delivered a sample).
        if (writtenSamples == 0) {
            Log.w(TAG, "finish: no samples recorded (cancelled=$cancelled)")
            return FinishResult.Text("")
        }

        val filled = buffer.array().copyOf(writtenSamples)
        Log.i(TAG, "finish: samples=${filled.size} (${filled.size / 16000.0}s)")
        val cb = callbacks

        val callbackAdapter = object : ModelInferenceCallback {
            override fun updateStatus(state: InferenceState) {
                // Whisper's load/extract/decode states drive the loading UI.
            }

            override fun languageDetected(language: Language) {
                // The keyboard does not use detected language yet.
            }

            override fun partialResult(string: String) {
                if (!isBlankResult(string)) cb?.onPartial(string)
            }
        }

        return try {
            val output = runner.run(filled, modelConfiguration, decodingConfiguration, callbackAdapter)
            val trimmed = output.trim()
            val text = if (isBlankResult(trimmed)) "" else trimmed
            Log.i(TAG, "finish: result len=${text.length}")
            FinishResult.Text(text)
        } catch (e: InferenceCancelledException) {
            Log.w(TAG, "finish: inference cancelled")
            FinishResult.Failed(BackendError.Unknown)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "finish: inference failed", e)
            FinishResult.Failed(BackendError.Unknown)
        }
    }

    override fun cancel() {
        cancelled = true
        readyJob?.cancel()
        runner.cancelAll()
    }

    private fun expand(needed: Int, hardCapMs: Long?): Boolean {
        val growth = sampleRate * GROWTH_SECONDS
        var newCapacity = buffer.capacity() + growth
        while (newCapacity - writtenSamples < needed) newCapacity += growth

        if (hardCapMs != null) {
            val capSamples = (hardCapMs * sampleRate / 1000).toInt()
            if (newCapacity > capSamples) {
                if (capSamples - writtenSamples < needed) return false
                newCapacity = capSamples
            }
        }

        val grown = FloatBuffer.allocate(newCapacity)
        buffer.rewind()
        grown.put(buffer.array(), 0, writtenSamples)
        buffer = grown
        return true
    }

    private fun verifyModelsExist() {
        val missing = mutableListOf<ModelLoader>()
        if (!modelConfiguration.primaryModel.exists(context)) {
            missing.add(modelConfiguration.primaryModel)
        }
        modelConfiguration.languageSpecificModels.values.forEach { model ->
            if (!model.exists(context)) missing.add(model)
        }
        if (missing.isNotEmpty()) throw ModelDoesNotExistException(missing)
    }
}
