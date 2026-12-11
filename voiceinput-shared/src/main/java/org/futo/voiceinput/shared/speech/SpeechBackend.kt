package org.futo.voiceinput.shared.speech

import org.futo.voiceinput.shared.types.Language

/**
 * Contract between the recording loop and whatever turns audio into text.
 *
 * The recognizer no longer owns the audio buffer: buffering is a backend
 * decision. Whisper needs the whole utterance; Soniox streams it out.
 */
interface SpeechBackend {
    /**
     * Idempotent. Whatever preparation is needed (model verification, preload,
     * socket connect) is launched on the backend's own scope; this must not block.
     */
    fun start(config: BackendConfig, callbacks: BackendCallbacks)

    /** Joins any preparation launched by [start]. Called at the top of [finish]. */
    suspend fun awaitReady()

    /** Called from the recording loop with ~100 ms of audio. Must not block. */
    fun push(samples: FloatArray): PushResult

    /**
     * Ends the utterance and returns the transcript.
     * Never throws except for [kotlinx.coroutines.CancellationException].
     */
    suspend fun finish(): FinishResult

    /** Idempotent: cancels preparation and closes any transport. */
    fun cancel()
}

sealed interface PushResult {
    /** Audio accepted. */
    data object Ok : PushResult

    /** Backend cannot store more audio; the recording should end. */
    data object CapacityExhausted : PushResult

    /**
     * Transport is behind (Soniox). The sample was dropped; the caller keeps
     * recording because the archive still has the audio for a fallback.
     */
    data object QueueFull : PushResult
}

sealed interface FinishResult {
    data class Text(val text: String) : FinishResult
    data class Failed(val error: BackendError) : FinishResult
}

enum class BackendError {
    /** No API key configured. */
    NoKey,

    /** Transport failed: DNS, TLS, timeout, reset. */
    Network,

    /** Server rejected the key or the request. */
    Auth,

    /** Quota, concurrency or stream-duration limit. */
    Limit,

    /** The account has no balance / credits for cloud transcription. */
    Billing,

    /** The stream did not finish in the allotted time. */
    Timeout,

    /** The local model is missing or cannot be loaded. */
    ModelMissing,

    Unknown,
}

interface BackendCallbacks {
    /** Progressive text. Always the complete text so far, never a delta. */
    fun onPartial(text: String)

    /** Pre-finish failure (cannot connect, no key). [finish] still owns terminal errors. */
    fun onFailed(error: BackendError)
}

data class BackendConfig(
    /** Locales active in the keyboard; mapped to backend language hints by the backend. */
    val languages: Set<Language>,

    /** Personal dictionary terms, fed to the model as context. */
    val glossary: List<String>,

    /** Mirrors the CAN_EXPAND_SPACE setting. */
    val canExpandSpace: Boolean,

    /** Upper bound for the audio the backend may retain; null means unbounded growth. */
    val hardCapMs: Long?,
)
