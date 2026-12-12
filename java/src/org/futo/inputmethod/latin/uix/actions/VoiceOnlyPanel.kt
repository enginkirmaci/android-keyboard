package org.futo.inputmethod.latin.uix.actions

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.settings.Settings
import org.futo.inputmethod.latin.uix.Action
import org.futo.inputmethod.latin.uix.ActionWindow
import org.futo.inputmethod.latin.uix.AUTO_ENTER_AFTER_DICTATION
import org.futo.inputmethod.latin.uix.CloseResult
import org.futo.inputmethod.latin.uix.ENABLE_SOUND
import org.futo.inputmethod.latin.uix.KeyboardManagerForAction
import org.futo.inputmethod.latin.uix.LocalKeyboardScheme
import org.futo.inputmethod.latin.uix.PersistentActionState
import org.futo.inputmethod.latin.uix.getSetting
import org.futo.voiceinput.shared.speech.BackendError
import org.futo.voiceinput.shared.speech.CornerLabelPlacement
import org.futo.voiceinput.shared.speech.PanelHitTarget
import org.futo.voiceinput.shared.speech.UndoSpan
import org.futo.voiceinput.shared.speech.VoicePanelCue
import org.futo.voiceinput.shared.speech.VoicePanelEffect
import org.futo.voiceinput.shared.speech.VoicePanelEvent
import org.futo.voiceinput.shared.speech.VoicePanelFeedback
import org.futo.voiceinput.shared.speech.VoicePanelPhase
import org.futo.voiceinput.shared.speech.VoicePanelRings
import org.futo.voiceinput.shared.speech.VoicePanelSizes
import org.futo.voiceinput.shared.speech.VoicePanelSound
import org.futo.voiceinput.shared.speech.VoicePanelState
import org.futo.voiceinput.shared.speech.VoicePanelVibration
import org.futo.voiceinput.shared.speech.bottomKeyBox
import org.futo.voiceinput.shared.speech.panelHitTarget
import org.futo.voiceinput.shared.speech.voicePanelLayout
import org.futo.voiceinput.shared.speech.undoEnabled
import org.futo.voiceinput.shared.speech.undoSpan
import org.futo.voiceinput.shared.speech.voicePanelFeedback

private val CornerIconSize = 26.dp
private val ListeningRingWidth = 4.dp

// The rings around the listening mic and the arc that turns around it while processing
private val RingStrokeWidth = VoicePanelRings.RingStroke.dp
private val ProcessingStrokeWidth = VoicePanelRings.ProcessingStroke.dp

// The voice level follows speech quickly and settles slowly, so the rings swell with each word
// instead of flickering with each 100 ms reading
private const val LevelRiseMs = 90
private const val LevelFallMs = 350

// The start sound plays as recording begins and can read as speech on some devices (as in
// AudioRecognizer); the rings only breathe until it is over
private const val StartSoundMs = 600L

// A disabled corner key is an outline in the text colour instead of a filled key
private val DisabledKeyBorder = 2.dp

// The text is already large; past this system font scale it would crowd out the mic and keys
private const val MaxFontScale = 1.3f

private val LabelStyle = TextStyle(
    fontSize = 15.sp,
    lineHeight = 20.sp,
    fontWeight = FontWeight.SemiBold
)

// Timer and word count; tabular digits so the timer does not shift as it ticks
private val StatusStyle = TextStyle(
    fontSize = 20.sp,
    lineHeight = 26.sp,
    fontWeight = FontWeight.SemiBold,
    fontFeatureSettings = "tnum"
)

// The hint, the error message, and the status line when it is too wide for StatusStyle
private val HintStyle = TextStyle(
    fontSize = 17.sp,
    lineHeight = 22.sp,
    fontWeight = FontWeight.Medium
)

private val HintTexts = listOf(
    R.string.voice_only_panel_hint_tap_to_speak,
    R.string.voice_only_panel_hint_starting,
    R.string.voice_only_panel_hint_tap_to_finish,
    R.string.voice_only_panel_hint_processing,
    R.string.voice_only_panel_hint_done
)

// The app handles the editor action (and clears its field) after Send returns; read the field
// again once it has
private const val SendSettleMs = 250L

// With the press Enter setting on, a landed dictation is sent this long after its text is typed,
// as the mic window waits before its own Enter (DictationSession.finished)
private const val AutoSendDelayMs = 100L

/**
 * The voice-only panel ("Solo" design): one large mic in the middle and four round keys in the
 * corners, shown instead of the letter keys. Opened by UixManager.inputStarted when the
 * voice-only keyboard setting is on, and by the letter keys' mic key, which also starts a
 * dictation as if the mic were tapped ([VoiceOnlyPanelPersistentState.startDictationOnNextOpen]).
 *
 * The mic dictates: each tap from Ready, Review or Error starts a new [DictationSession], the
 * next tap (or silence) finishes it, and the panel stays open for the next one. The Keyboard key
 * returns to the letter keys. Send runs the app's editor action (or Enter) and is enabled while
 * the field has text and no dictation runs; with the press Enter setting on, a dictation that
 * lands words is sent the same way on its own. Emoji opens the emoji window; leaving it by the
 * user's own action reopens this panel (UixManager.closeActionWindow), as a new window in Ready.
 * Undo removes everything entered since the anchor in [VoiceOnlyPanelPersistentState] in one
 * step (see [undoSpan]).
 */
class VoiceOnlyPanelWindow(
    private val manager: KeyboardManagerForAction,
    private val persistent: VoiceOnlyPanelPersistentState
) : ActionWindow() {
    private val voiceState: VoiceInputPersistentState
        get() = persistent.voice

    override val onlyShowAboveKeyboard: Boolean
        get() = false

    override val showWindowBar: Boolean
        get() = false

    override val showCloseButton: Boolean
        get() = false

    private val context = manager.getContext()

    private val panelState = mutableStateOf(VoicePanelState())

    // Read from the field when the panel opens and after each panel action, so text typed on the
    // letter keys, emoji or a dictation all enable Send
    private val fieldHasText = mutableStateOf(false)
    private var fieldCheckJob: Job? = null

    // What Undo can do, read with the field (Send's moments); combined with the phase when drawn
    private val undoField = mutableStateOf(UndoField())

    // Opened by the letter keys' mic key: dictate as soon as the panel is shown, once
    private var startDictationOnShow = false

    init {
        // Built synchronously by UixManager, so the keep request from the emoji return and the
        // mic key's start request are current
        persistent.onPanelOpening { manager.cursorPosition()?.start }
        startDictationOnShow = persistent.takeStartDictation()
    }

    // The running dictation, if any. Events from a session that is no longer current are dropped.
    // Snapshot state so the rings can follow its input level.
    private val sessionState = mutableStateOf<DictationSession?>(null)
    private var session: DictationSession?
        get() = sessionState.value
        set(value) {
            sessionState.value = value
        }
    private var sessionId = 0
    private var statusJob: Job? = null

    /** Main thread only. [quiet]: an Undo that found nothing to take back gives no feedback. */
    private fun dispatch(event: VoicePanelEvent, quiet: Boolean = false) {
        val before = panelState.value.phase
        val step = panelState.value.on(event)
        panelState.value = step.state

        // Before the effect: starting a dictation can dispatch a failure of its own
        if (!quiet) voicePanelFeedback(before, event, step.state.phase)?.let { feedback(it) }

        when (step.effect) {
            VoicePanelEffect.None -> {}
            VoicePanelEffect.StartDictation -> startDictation()
            VoicePanelEffect.FinishDictation -> session?.finish()
        }

        // Once a dictation is over (text typed, cancelled or failed), release the recorder,
        // audio focus and any cloud socket
        if (!panelState.value.isDictating) endSession()

        // The transcript is committed before Finished arrives, so the field is up to date
        when (event) {
            is VoicePanelEvent.Finished, VoicePanelEvent.Cancelled, is VoicePanelEvent.Failed ->
                checkField()
            else -> {}
        }
    }

    /** Main thread only. */
    private fun checkField() {
        fieldCheckJob?.cancel()
        fieldCheckJob = null
        fieldHasText.value = manager.fieldHasText()

        val cursor = manager.cursorPosition()?.start
        // After a Send: the field has settled now (or the wait was cut short by another check)
        if (persistent.anchorPending) persistent.setAnchor(cursor)
        undoField.value = UndoField(
            anchor = persistent.undoAnchor,
            cursor = cursor,
            lastDictationKnown = LastDictation.peek() != null
        )
    }

    /** The Send key: the app's editor action, or Enter when the app declares none. */
    private fun send() {
        if (!panelState.value.sendEnabled(fieldHasText.value)) return
        sendMessage()
    }

    /**
     * Sends the message: the Send key, and a landed dictation with the press Enter setting on
     * (which does not wait for the field read, so an app that hides its text still gets it).
     */
    private fun sendMessage() {
        if (panelState.value.isDictating) return

        // No dictation runs here, so no input transaction is open to swallow the Enter key
        if (!manager.sendEditorAction()) {
            manager.sendKeyEvent(KeyEvent.KEYCODE_ENTER, 0)
        }
        // The message went out (or a line was added); nothing is left for the undo key
        LastDictation.forget()
        dispatch(VoicePanelEvent.Sent)

        // An immediate read can still see the sent text; disable until the app has caught up,
        // which also stops a double tap from sending twice. The old Undo anchor never survives a
        // Send: the new one is the cursor once the field has settled.
        fieldHasText.value = false
        persistent.anchorAfterSend()
        undoField.value = UndoField()
        fieldCheckJob?.cancel()
        fieldCheckJob = manager.getLifecycleScope().launch(Dispatchers.Main) {
            delay(SendSettleMs)
            fieldCheckJob = null
            checkField()
        }
    }

    /** The Undo key: everything entered since the anchor goes in one step. */
    private fun undo() {
        if (panelState.value.isDictating) return

        // Read again: the user may have moved the cursor in the app since the last check
        val cursor = manager.cursorPosition()
        val span = undoSpan(
            anchor = persistent.undoAnchor,
            cursor = cursor?.start,
            hasSelection = cursor?.hasSelection == true
        )
        when (span) {
            is UndoSpan.Delete -> manager.deleteBeforeCursor(span.count)
            UndoSpan.CtrlZ -> manager.sendKeyEvent(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON)
            UndoSpan.LastDictationOnly -> undoLastDictationOrCtrlZ(manager)
            UndoSpan.Empty -> {}
        }

        LastDictation.forget()
        dispatch(VoicePanelEvent.Undone, quiet = span == UndoSpan.Empty)
        checkField()

        // Ctrl+Z reaches the app as a key event, after this read; look again once it has run
        if (span == UndoSpan.CtrlZ || span == UndoSpan.LastDictationOnly) {
            fieldCheckJob = manager.getLifecycleScope().launch(Dispatchers.Main) {
                delay(SendSettleMs)
                fieldCheckJob = null
                checkField()
            }
        }
    }

    private fun startDictation() {
        endSession()

        when (val engine = chooseDictationEngine(manager)) {
            is DictationEngine.NoModel -> {
                dispatch(VoicePanelEvent.Failed(failureMessage(DictationFailure.NoModel(engine.locale))))
                // No session ran to play its cancel sound
                playSound(VoicePanelSound.Cancel)
            }

            is DictationEngine.Ready -> {
                val id = ++sessionId

                val newSession = DictationSession(
                    manager = manager,
                    state = voiceState,
                    engine = engine,
                    // The press Enter setting sends through the panel's own Send (onLanded), so
                    // the session must not send Enter as well
                    autoEnter = false,
                    callbacks = object : DictationSession.Callbacks {
                        override fun onFinished(committedText: String) {
                            onLanded(id, VoicePanelEvent.Finished(committedText))
                        }

                        override fun onRecordingStarted() {
                            val now = SystemClock.elapsedRealtime()
                            postSessionEvent(id, VoicePanelEvent.RecordingStarted(now))
                        }

                        override fun onCancelled() {
                            postSessionEvent(id, VoicePanelEvent.Cancelled)
                        }
                    }
                )
                session = newSession

                // Processing and the errors have no listener callback; follow the recognizer state
                statusJob = manager.getLifecycleScope().launch(Dispatchers.Main) {
                    snapshotFlow { newSession.status }.collect { status ->
                        when (status) {
                            DictationStatus.Processing ->
                                onSessionEvent(id, VoicePanelEvent.Processing)
                            is DictationStatus.Failed ->
                                onSessionEvent(id, VoicePanelEvent.Failed(failureMessage(status.failure)))
                            DictationStatus.Loading, DictationStatus.Listening -> {}
                        }
                    }
                }
            }
        }
    }

    /**
     * The dictation's text is typed (main thread). With the press Enter setting on (read now, so
     * a change applies to the next dictation) and words typed, the message is sent like the Send
     * key after the mic window's wait; the panel stays in Processing until then, so neither Send
     * nor the mic can act in between. The text-landed cue gives way to Send's: one "sent".
     */
    private fun onLanded(id: Int, event: VoicePanelEvent.Finished) {
        val autoSend = context.getSetting(AUTO_ENTER_AFTER_DICTATION)
        if (session == null || id != sessionId || !panelState.value.autoSends(event, autoSend)) {
            onSessionEvent(id, event)
            return
        }

        // The text is in: a late backend error (a socket closing) must not stop the send, as it
        // could not before, when Finished closed the session at once
        statusJob?.cancel()
        statusJob = null

        manager.getLifecycleScope().launch(Dispatchers.Main) {
            delay(AutoSendDelayMs)
            // The window closed meanwhile: no send
            if (session == null || id != sessionId || !panelState.value.autoSends(event, true)) {
                onSessionEvent(id, event)
                return@launch
            }
            dispatch(event, quiet = true)
            sendMessage()
        }
    }

    /** Session callbacks may come from a background thread; the state machine runs on main. */
    private fun postSessionEvent(id: Int, event: VoicePanelEvent) {
        manager.getLifecycleScope().launch(Dispatchers.Main) {
            onSessionEvent(id, event)
        }
    }

    private fun onSessionEvent(id: Int, event: VoicePanelEvent) {
        val current = session ?: return
        if (id != sessionId) return

        // A model that fails to load reports "cancelled" just before the error; show the error
        val status = current.status
        if (event == VoicePanelEvent.Cancelled && status is DictationStatus.Failed) {
            dispatch(VoicePanelEvent.Failed(failureMessage(status.failure)))
        } else {
            dispatch(event)
        }
    }

    /**
     * A vibration for each cue, a sound where the panel plays one, and an announcement for Send
     * and Undo. The session plays the start and cancel sounds itself (see [voicePanelFeedback]).
     */
    private fun feedback(feedback: VoicePanelFeedback) {
        vibrate(VoicePanelVibration.pattern(feedback.cue))
        feedback.sound?.let { playSound(it) }
        when (feedback.cue) {
            VoicePanelCue.Sent -> manager.announce(context.getString(R.string.voice_only_panel_announce_sent))
            VoicePanelCue.Undone -> manager.announce(context.getString(R.string.voice_only_panel_announce_undone))
            VoicePanelCue.ListeningStarted, VoicePanelCue.RecordingStopped, VoicePanelCue.Stopped,
            VoicePanelCue.NothingTyped -> {}
        }
    }

    /** With the voice input sound setting on, as for the session's start and cancel sounds. */
    private fun playSound(sound: VoicePanelSound) {
        if (!context.getSetting(ENABLE_SOUND)) return
        val player = voiceState.soundPlayer ?: return
        when (sound) {
            VoicePanelSound.RecordingStopped -> player.playRecordingStoppedSound()
            VoicePanelSound.Stopped -> player.playStoppedSound()
            VoicePanelSound.Cancel -> player.playCancelSound()
            VoicePanelSound.Sent -> player.playSentSound()
            VoicePanelSound.Undone -> player.playUndoneSound()
        }
    }

    /** With the keyboard's vibrate-on-keypress setting on (false without a vibrator). */
    private fun vibrate(pattern: LongArray) {
        if (Settings.getInstance().current?.mVibrateOn != true) return
        @Suppress("DEPRECATION")
        val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator? ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(pattern, -1)
        }
    }

    private fun endSession() {
        val ending = session ?: return
        session = null
        statusJob?.cancel()
        statusJob = null
        ending.close()
    }

    private fun failureMessage(failure: DictationFailure): String = when (failure) {
        DictationFailure.NoPermission -> context.getString(R.string.voice_only_panel_error_permission)
        is DictationFailure.NoModel -> context.getString(
            R.string.voice_only_panel_error_no_model,
            failure.locale.getDisplayName(failure.locale)
        )
        DictationFailure.ModelLoad -> context.getString(R.string.voice_only_panel_error_model_load)
        is DictationFailure.Backend -> context.getString(
            when (failure.error) {
                BackendError.NoKey -> R.string.voice_only_panel_error_no_key
                BackendError.Auth -> R.string.voice_only_panel_error_auth
                BackendError.Billing -> R.string.voice_only_panel_error_billing
                BackendError.Network -> R.string.voice_only_panel_error_network
                BackendError.Limit -> R.string.voice_only_panel_error_limit
                BackendError.Timeout -> R.string.voice_only_panel_error_timeout
                BackendError.ModelMissing -> R.string.voice_only_panel_error_model_load
                BackendError.Unknown, null -> R.string.voice_only_panel_error_generic
            }
        )
    }

    @Composable
    override fun windowName(): String = stringResource(R.string.action_voice_only_panel_title)

    @Composable
    override fun WindowContents(keyboardShown: Boolean) {
        val phase = panelState.value.phase

        // The screen turning off hides the keyboard and cancels the dictation, so keep it on
        // while one runs (the mic window does this for as long as it is open)
        val view = LocalView.current
        val dictating = panelState.value.isDictating
        DisposableEffect(view, dictating) {
            view.keepScreenOn = dictating
            onDispose { view.keepScreenOn = false }
        }

        LaunchedEffect(Unit) { checkField() }
        // After the field check, so the mic's start sees the field as a tap would
        LaunchedEffect(Unit) {
            if (startDictationOnShow) {
                startDictationOnShow = false
                dispatch(VoicePanelEvent.MicTapped)
            }
        }
        val sendEnabled = panelState.value.sendEnabled(fieldHasText.value)
        val undoState = undoField.value
        val undoKeyEnabled = undoEnabled(
            anchor = undoState.anchor,
            cursor = undoState.cursor,
            isDictating = dictating,
            lastDictationKnown = undoState.lastDictationKnown
        )

        // Off while a dictation runs: opening emoji closes this window, which would cancel it
        val emojiEnabled = !dictating

        // Rings while listening, an arc while processing; still with the system's animations off.
        // Both are read only while drawing, so they redraw the panel without recomposing it.
        val animate = remember { animationsEnabled(context) }
        val motion = micMotion(phase)
        val cycle = rememberMotionCycle(motion, animate)
        val level = rememberVoiceLevel(
            active = motion == MicMotion.Listening && animate,
            inputLevel = { sessionState.value?.inputLevel ?: 0f }
        )

        // Each key's pressed look, driven by the panel's touch handler below
        val keyboardPress = remember { MutableInteractionSource() }
        val emojiPress = remember { MutableInteractionSource() }
        val undoPress = remember { MutableInteractionSource() }
        val sendPress = remember { MutableInteractionSource() }
        val micPress = remember { MutableInteractionSource() }

        // The touch handler outlives compositions; it reads the current values through these
        val keyEnabled by rememberUpdatedState { target: PanelHitTarget ->
            when (target) {
                PanelHitTarget.Mic, PanelHitTarget.TopLeft -> true
                PanelHitTarget.TopRight -> emojiEnabled
                PanelHitTarget.BottomLeft -> undoKeyEnabled
                PanelHitTarget.BottomRight -> sendEnabled
                PanelHitTarget.None -> false
            }
        }

        val keyboardLabel = stringResource(R.string.voice_only_panel_keyboard)
        val emojiLabel = stringResource(R.string.voice_only_panel_emoji)
        val undoLabel = stringResource(R.string.voice_only_panel_undo)
        val sendLabel = stringResource(R.string.voice_only_panel_send)
        val hintTexts = HintTexts.map { stringResource(it) }

        val systemDensity = LocalDensity.current
        val density = remember(systemDensity) {
            Density(systemDensity.density, systemDensity.fontScale.coerceAtMost(MaxFontScale))
        }

        CompositionLocalProvider(LocalDensity provides density) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // The text as it will be drawn (font scale included), for the layout below. Widths
                // get 1 dp to spare so rounding never ellipsizes the widest label.
                val measurer = rememberTextMeasurer()
                val labels = listOf(keyboardLabel, emojiLabel, undoLabel, sendLabel)
                val text = remember(density, labels, hintTexts) {
                    with(density) {
                        val label = labels.map { measurer.measure(it, LabelStyle, maxLines = 1).size }
                        val hint = hintTexts.map { measurer.measure(it, HintStyle, maxLines = 1).size }
                        MeasuredText(
                            labelWidth = label.maxOf { it.width }.toDp().value + 1f,
                            labelHeight = label.maxOf { it.height }.toDp().value,
                            statusHeight = measurer.measure("00:00", StatusStyle, maxLines = 1)
                                .size.height.toDp().value,
                            hintHeight = hint.maxOf { it.height }.toDp().value,
                            hintWidth = hint.maxOf { it.width }.toDp().value + 1f
                        )
                    }
                }

                // Sized from the measured panel so the mic, the text and the corner keys never
                // overlap on a short keyboard; see voicePanelLayout for what gives way first
                val layout = voicePanelLayout(
                    width = maxWidth.value,
                    height = maxHeight.value,
                    labelWidth = text.labelWidth,
                    labelHeight = text.labelHeight,
                    statusHeight = text.statusHeight,
                    hintHeight = text.hintHeight,
                    hintWidth = text.hintWidth
                )
                val micSize = layout.micDiameter.dp
                val keySize = layout.cornerKeySize.dp
                val textWidth = layout.centerWidth.dp
                val textRoom = layout.textRoom.dp
                val currentMicSize by rememberUpdatedState(micSize)
                val currentKeySize by rememberUpdatedState(keySize)
                // Where Undo and Send answer to touches, in dp
                val currentBottomKeys by rememberUpdatedState(
                    bottomKeyBox(layout, labelHeight = text.labelHeight, hintWidth = text.hintWidth)
                )

                val corner = CornerLayout(
                    keySize = keySize,
                    inset = layout.cornerInset.dp,
                    labelPlacement = layout.labelPlacement,
                    labelWidth = layout.labelWidth.dp
                )

                // One touch handler for the whole panel: the top keys answer to their quarter, the
                // bottom keys to a box around them with a dead gap that does nothing, the mic to its
                // circle and the rest of the bottom half, hint included (see panelHitTarget; the mic
                // is placed in the exact centre below). The key under the finger shows pressed; it
                // acts on release if the finger is still in the same target and the key is enabled.
                // Keys reached by accessibility services act through their own semantics instead.
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            fun hit(position: Offset) = panelHitTarget(
                                x = position.x,
                                y = position.y,
                                width = size.width.toFloat(),
                                height = size.height.toFloat(),
                                micRadius = currentMicSize.toPx() / 2,
                                bottomKeys = currentBottomKeys.scaled(1.dp.toPx())
                            )

                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val target = hit(down.position)
                                if (!keyEnabled(target)) return@awaitEachGesture
                                down.consume()

                                val (source, keySize) = when (target) {
                                    PanelHitTarget.Mic -> micPress to currentMicSize
                                    PanelHitTarget.TopLeft -> keyboardPress to currentKeySize
                                    PanelHitTarget.TopRight -> emojiPress to currentKeySize
                                    PanelHitTarget.BottomLeft -> undoPress to currentKeySize
                                    PanelHitTarget.BottomRight -> sendPress to currentKeySize
                                    // Never enabled, so never reached
                                    PanelHitTarget.None -> return@awaitEachGesture
                                }
                                // The ripple starts from the key's centre, wherever the finger is
                                val press = PressInteraction.Press(
                                    Offset(keySize.toPx() / 2, keySize.toPx() / 2)
                                )
                                source.tryEmit(press)

                                val up = try {
                                    waitForUpOrCancellation()
                                } catch (e: CancellationException) {
                                    source.tryEmit(PressInteraction.Cancel(press))
                                    throw e
                                }

                                if (up != null && hit(up.position) == target && keyEnabled(target)) {
                                    up.consume()
                                    source.tryEmit(PressInteraction.Release(press))
                                    when (target) {
                                        PanelHitTarget.Mic -> dispatch(VoicePanelEvent.MicTapped)
                                        PanelHitTarget.TopLeft -> manager.closeActionWindow()
                                        PanelHitTarget.TopRight -> manager.activateAction(EmojiAction)
                                        PanelHitTarget.BottomLeft -> undo()
                                        PanelHitTarget.BottomRight -> send()
                                        PanelHitTarget.None -> Unit
                                    }
                                } else {
                                    source.tryEmit(PressInteraction.Cancel(press))
                                }
                            }
                        }
                ) {
                    // First, so the keys and the text draw over it; may reach past the panel
                    MicRings(
                        motion = motion,
                        micSize = micSize,
                        cycle = cycle,
                        level = level,
                        modifier = Modifier
                            .matchParentSize()
                            .clipToBounds()
                    )

                    CornerKey(
                        icon = R.drawable.keyboard,
                        label = keyboardLabel,
                        onAction = { manager.closeActionWindow() },
                        interactionSource = keyboardPress,
                        layout = corner,
                        alignment = Alignment.TopStart
                    )

                    CornerKey(
                        icon = R.drawable.smile,
                        label = emojiLabel,
                        onAction = { manager.activateAction(EmojiAction) },
                        interactionSource = emojiPress,
                        enabled = emojiEnabled,
                        layout = corner,
                        alignment = Alignment.TopEnd
                    )

                    // Status and hint each fill the room between the panel edge and the mic, so they
                    // never reach the mic or the panel edge, and stay between the corner keys
                    if (layout.showStatus) {
                        Box(
                            contentAlignment = Alignment.BottomCenter,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = VoicePanelSizes.EdgeMargin.dp)
                                .size(textWidth, textRoom)
                        ) {
                            StatusLine(phase, maxWidth = textWidth, room = textRoom, cycle = cycle)
                        }
                    }

                    // In the exact centre: panelHitTarget assumes it
                    MicKey(
                        phase = phase,
                        size = micSize,
                        onAction = { dispatch(VoicePanelEvent.MicTapped) },
                        interactionSource = micPress,
                        modifier = Modifier.align(Alignment.Center)
                    )

                    if (layout.showHint) {
                        Box(
                            contentAlignment = Alignment.TopCenter,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = VoicePanelSizes.EdgeMargin.dp)
                                .size(textWidth, textRoom)
                        ) {
                            HintLine(phase, maxLines = layout.hintLines)
                        }
                    }

                    CornerKey(
                        icon = R.drawable.undo,
                        label = undoLabel,
                        onAction = { undo() },
                        interactionSource = undoPress,
                        enabled = undoKeyEnabled,
                        layout = corner,
                        alignment = Alignment.BottomStart
                    )

                    CornerKey(
                        icon = R.drawable.send,
                        label = sendLabel,
                        onAction = { send() },
                        interactionSource = sendPress,
                        enabled = sendEnabled,
                        accent = true,
                        layout = corner,
                        alignment = Alignment.BottomEnd
                    )
                }
            }
        }
    }

    override fun close(): CloseResult {
        // Field change, keyboard hidden or the Keyboard key: stop any dictation in progress
        endSession()
        fieldCheckJob?.cancel()
        fieldCheckJob = null
        return CloseResult.Default
    }
}

/** The field as Undo sees it: the anchor and the cursor (selection start), UTF-16 indices. */
private data class UndoField(
    val anchor: Int? = null,
    val cursor: Int? = null,
    val lastDictationKnown: Boolean = false
)

/** Text sizes measured for [voicePanelLayout], in dp. */
private data class MeasuredText(
    val labelWidth: Float,
    val labelHeight: Float,
    val statusHeight: Float,
    val hintHeight: Float,
    val hintWidth: Float
)

/** How the corner keys are drawn at the current panel size, from [voicePanelLayout]. */
private data class CornerLayout(
    val keySize: Dp,
    val inset: Dp,
    val labelPlacement: CornerLabelPlacement,
    val labelWidth: Dp
)

/**
 * Above the mic: the timer while listening, the word count in Review, the error message. A status
 * wider than [maxWidth] drops to the hint's size; the error takes as many lines as fit [room].
 * The timer is in the accent colour and fades softly with the rings' [cycle] (the design's
 * fadeSoft).
 */
@Composable
private fun StatusLine(phase: VoicePanelPhase, maxWidth: Dp, room: Dp, cycle: State<Float>) {
    val status = when (phase) {
        is VoicePanelPhase.Listening -> elapsedSince(phase.startedAtMs)
        is VoicePanelPhase.Review -> LocalContext.current.resources.getQuantityString(
            R.plurals.voice_only_panel_word_count, phase.wordCount, phase.wordCount
        )
        is VoicePanelPhase.Error -> {
            val lineHeight = with(LocalDensity.current) { HintStyle.lineHeight.toDp() }
            Text(
                text = phase.message,
                style = HintStyle,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                maxLines = (room / lineHeight).toInt().coerceIn(1, 3),
                overflow = TextOverflow.Ellipsis
            )
            return
        }
        VoicePanelPhase.Ready, VoicePanelPhase.Loading, VoicePanelPhase.Processing -> return
    }

    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val fits = remember(status, density, maxWidth) {
        with(density) {
            measurer.measure(status, StatusStyle, maxLines = 1).size.width.toDp() <= maxWidth
        }
    }

    val listening = phase is VoicePanelPhase.Listening
    Text(
        text = status,
        style = if (fits) StatusStyle else HintStyle,
        color = if (listening) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = if (listening) {
            Modifier.graphicsLayer {
                alpha = VoicePanelRings.statusAlpha(VoicePanelRings.breath(cycle.value))
            }
        } else Modifier
    )
}

/** Below the mic: what a tap does now, or what the panel is waiting for. */
@Composable
private fun HintLine(phase: VoicePanelPhase, maxLines: Int) {
    val hint = when (phase) {
        VoicePanelPhase.Ready, is VoicePanelPhase.Error -> R.string.voice_only_panel_hint_tap_to_speak
        VoicePanelPhase.Loading -> R.string.voice_only_panel_hint_starting
        is VoicePanelPhase.Listening -> R.string.voice_only_panel_hint_tap_to_finish
        VoicePanelPhase.Processing -> R.string.voice_only_panel_hint_processing
        is VoicePanelPhase.Review -> R.string.voice_only_panel_hint_done
    }

    Text(
        text = stringResource(hint),
        style = HintStyle,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

/** "mm:ss" since [startedAtMs] on the elapsedRealtime clock, ticking while shown. */
@Composable
private fun elapsedSince(startedAtMs: Long): String {
    val now by produceState(SystemClock.elapsedRealtime(), startedAtMs) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            delay(250)
        }
    }
    return VoicePanelState.formatElapsed(now - startedAtMs)
}

/** What moves around the mic: rings while listening, a turning arc while processing. */
private enum class MicMotion(val periodMs: Int) {
    Listening(VoicePanelRings.BreathPeriodMs),
    Processing(VoicePanelRings.SpinPeriodMs)
}

/** Loading keeps its spinner inside the mic; the other phases are still. */
private fun micMotion(phase: VoicePanelPhase): MicMotion? = when (phase) {
    is VoicePanelPhase.Listening -> MicMotion.Listening
    VoicePanelPhase.Processing -> MicMotion.Processing
    VoicePanelPhase.Ready, VoicePanelPhase.Loading, is VoicePanelPhase.Review,
    is VoicePanelPhase.Error -> null
}

/** False when the system's animator duration scale is 0 ("Remove animations"). */
private fun animationsEnabled(context: Context): Boolean = android.provider.Settings.Global.getFloat(
    context.contentResolver,
    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
    1f
) > 0f

/**
 * 0 to 1 over [motion]'s period, repeating: one infinite transition, only while there is motion.
 * Without motion, or with [animate] off, it stays 0 (rings at rest, arc at the top).
 */
@Composable
private fun rememberMotionCycle(motion: MicMotion?, animate: Boolean): State<Float> {
    val still = remember { mutableFloatStateOf(0f) }
    return if (motion != null && animate) {
        key(motion) {
            rememberInfiniteTransition(label = "micMotion").animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(motion.periodMs, easing = LinearEasing)),
                label = "micCycle"
            )
        }
    } else still
}

/**
 * The microphone level for the rings, 0 to 1 (see [VoicePanelRings.voiceLevel]), smoothed: it
 * rises quickly and falls slowly. 0 while not [active].
 */
@Composable
private fun rememberVoiceLevel(active: Boolean, inputLevel: () -> Float): State<Float> {
    val level = remember { Animatable(0f) }
    val currentInput by rememberUpdatedState(inputLevel)
    LaunchedEffect(active) {
        level.snapTo(0f)
        if (!active) return@LaunchedEffect
        delay(StartSoundMs)
        snapshotFlow { VoicePanelRings.voiceLevel(currentInput()) }.collectLatest { target ->
            val ms = if (target > level.value) LevelRiseMs else LevelFallMs
            level.animateTo(target, tween(ms, easing = LinearOutSlowInEasing))
        }
    }
    return level.asState()
}

/**
 * Around the mic (centred in [modifier]'s bounds, as the mic is in the panel). Listening: the
 * design's rings, the middle one breathing, all of them swelling with the voice [level], and a
 * glow just outside the mic. Processing: a faint track with an arc turning on it. Reads [cycle]
 * and [level] only while drawing.
 */
@Composable
private fun MicRings(
    motion: MicMotion?,
    micSize: Dp,
    cycle: State<Float>,
    level: State<Float>,
    modifier: Modifier
) {
    if (motion == null) return

    val accent = MaterialTheme.colorScheme.primary
    val density = LocalDensity.current
    val ringStroke = remember(density) { Stroke(with(density) { RingStrokeWidth.toPx() }) }
    val trackStroke = remember(density) { Stroke(with(density) { ProcessingStrokeWidth.toPx() }) }
    val arcStroke = remember(density) {
        Stroke(with(density) { ProcessingStrokeWidth.toPx() }, cap = StrokeCap.Round)
    }

    Spacer(modifier.drawBehind {
        val micRadius = micSize.toPx() / 2
        val r = VoicePanelRings
        when (motion) {
            MicMotion.Listening -> {
                val breath = r.breath(cycle.value)
                val voice = level.value
                // Under the mic, which hides all but the part outside it
                drawCircle(
                    color = accent.copy(alpha = r.glowAlpha(voice)),
                    radius = micRadius * r.glowRatio(breath, voice)
                )
                drawCircle(
                    color = accent.copy(alpha = r.middleAlpha(breath, voice)),
                    radius = micRadius * r.MiddleRatio * r.middleScale(breath, voice),
                    style = ringStroke
                )
                drawCircle(
                    color = accent.copy(alpha = r.OuterAlpha),
                    radius = micRadius * r.OuterRatio * r.outerScale(voice),
                    style = ringStroke
                )
            }

            MicMotion.Processing -> {
                val radius = r.processingArcRadius(micSize.value / 2).dp.toPx()
                drawCircle(
                    color = accent.copy(alpha = r.ProcessingTrackAlpha),
                    radius = radius,
                    style = trackStroke
                )
                drawArc(
                    color = accent,
                    startAngle = -90f + 360f * cycle.value,
                    sweepAngle = r.ProcessingSweepDegrees,
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2, radius * 2),
                    style = arcStroke
                )
            }
        }
    })
}

@Composable
private fun MicKey(
    phase: VoicePanelPhase,
    size: Dp,
    onAction: () -> Unit,
    interactionSource: MutableInteractionSource,
    modifier: Modifier = Modifier
) {
    val listening = phase is VoicePanelPhase.Listening
    val loading = phase == VoicePanelPhase.Loading
    val busy = loading || phase == VoicePanelPhase.Processing

    val description = stringResource(
        if (listening) R.string.voice_only_panel_finish_dictation
        else R.string.voice_only_panel_start_dictation
    )

    Box(contentAlignment = Alignment.Center, modifier = modifier.size(size)) {
        // Not clickable itself: the panel's touch handler presses and taps it (see WindowContents)
        Surface(
            shape = CircleShape,
            // Listening (the design's): the key colour with an accent ring and stop square, like
            // a recorder; the rings around it are drawn by MicRings
            color = if (listening) LocalKeyboardScheme.current.keyboardContainer
                    else MaterialTheme.colorScheme.primary,
            contentColor = if (listening) MaterialTheme.colorScheme.primary
                           else MaterialTheme.colorScheme.onPrimary,
            border = if (listening) BorderStroke(ListeningRingWidth, MaterialTheme.colorScheme.primary)
                     else null,
            modifier = Modifier
                .size(size)
                .semantics(mergeDescendants = true) {
                    contentDescription = description
                    role = Role.Button
                    onClick {
                        onAction()
                        true
                    }
                }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .indication(interactionSource, ripple())
            ) {
                if (listening) {
                    Box(
                        Modifier
                            .size(size * 0.28f)
                            .background(
                                MaterialTheme.colorScheme.primary,
                                RoundedCornerShape(size * 0.05f)
                            )
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.mic_fill),
                        contentDescription = null,
                        modifier = Modifier
                            .size(size * 0.36f)
                            .alpha(if (busy) 0.5f else 1.0f)
                    )
                }
            }
        }

        // Processing has its own arc around the mic (MicRings)
        if (loading) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = ListeningRingWidth,
                modifier = Modifier.size(size * 0.7f)
            )
        }
    }
}

/**
 * A corner key with its label, under it or beside it (towards the middle of the panel), placed
 * in the [alignment] corner. Not clickable itself: the panel's touch handler presses it (through
 * [interactionSource]) and runs its action, so it answers to more than the key (see
 * panelHitTarget).
 * Accessibility services see one button named by [label] that runs [onAction], or a disabled one.
 *
 * Enabled keys are filled ([accent]: the primary colour, otherwise the key colour). A disabled key
 * is an outline in the text colour with no fill, its icon and label as readable as ever.
 */
@Composable
private fun BoxScope.CornerKey(
    @DrawableRes icon: Int,
    label: String,
    onAction: () -> Unit,
    interactionSource: MutableInteractionSource,
    layout: CornerLayout,
    alignment: Alignment,
    enabled: Boolean = true,
    accent: Boolean = false
) {
    val textColor = MaterialTheme.colorScheme.onSurface
    val keyColor: Color
    val iconColor: Color
    val border: BorderStroke?
    when {
        !enabled -> {
            keyColor = Color.Transparent
            iconColor = textColor
            border = BorderStroke(DisabledKeyBorder, textColor)
        }
        accent -> {
            keyColor = MaterialTheme.colorScheme.primary
            iconColor = MaterialTheme.colorScheme.onPrimary
            border = null
        }
        else -> {
            keyColor = LocalKeyboardScheme.current.keyboardContainer
            iconColor = LocalKeyboardScheme.current.onKeyboardContainer
            border = null
        }
    }

    val start = alignment == Alignment.TopStart || alignment == Alignment.BottomStart

    val key = @Composable {
        Surface(
            shape = CircleShape,
            color = keyColor,
            contentColor = iconColor,
            border = border,
            modifier = Modifier.size(layout.keySize)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .indication(interactionSource, ripple())
            ) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    modifier = Modifier.size(CornerIconSize)
                )
            }
        }
    }

    val labelText = @Composable {
        Text(
            text = label,
            style = LabelStyle,
            color = textColor,
            textAlign = when (layout.labelPlacement) {
                CornerLabelPlacement.Under -> TextAlign.Center
                CornerLabelPlacement.Beside -> if (start) TextAlign.Start else TextAlign.End
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // The key's own description says the same
            modifier = Modifier
                .width(layout.labelWidth)
                .clearAndSetSemantics {}
        )
    }

    val modifier = Modifier
        .align(alignment)
        .padding(layout.inset)
        .semantics(mergeDescendants = true) {
            contentDescription = label
            role = Role.Button
            onClick {
                if (enabled) onAction()
                enabled
            }
            if (!enabled) disabled()
        }

    when (layout.labelPlacement) {
        CornerLabelPlacement.Under -> Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(VoicePanelSizes.LabelGap.dp),
            modifier = modifier
        ) {
            key()
            labelText()
        }

        CornerLabelPlacement.Beside -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(VoicePanelSizes.LabelGap.dp),
            modifier = modifier
        ) {
            if (start) {
                key()
                labelText()
            } else {
                labelText()
                key()
            }
        }
    }
}

/**
 * The panel's state that outlives its windows: the voice input resources, and the Undo anchor.
 * The panel window is rebuilt each time it opens (also when it comes back from the emoji window),
 * so the anchor is kept here.
 *
 * The anchor is the cursor (selection start, UTF-16 index) where Undo stops. Each new panel window
 * sets it ([onPanelOpening]), except when UixManager reopens the panel from the emoji window
 * ([keepAnchorOnNextOpen]). Send replaces it once the field has settled ([anchorAfterSend]).
 * UixManager forgets it when input finishes ([forgetAnchor]). Null when the field gives no cursor.
 *
 * Also a one-shot start request: a panel opened by the letter keys' mic key starts dictating
 * ([startDictationOnNextOpen], taken by the next window); [forgetAnchor] drops it too.
 */
class VoiceOnlyPanelPersistentState(manager: KeyboardManagerForAction) : PersistentActionState {
    val voice = VoiceInputPersistentState(manager)

    var undoAnchor: Int? = null
        private set

    /** A Send dropped the anchor; the next field check sets the new one. */
    var anchorPending: Boolean = false
        private set

    private var keepAnchor = false

    private var startDictation = false

    /** The next panel window comes back from the emoji window and keeps the anchor. */
    fun keepAnchorOnNextOpen() {
        keepAnchor = true
    }

    /** The next panel window was opened by the letter keys' mic key and starts a dictation. */
    fun startDictationOnNextOpen() {
        startDictation = true
    }

    /** Called by each new panel window as it is built: whether it starts a dictation (once). */
    fun takeStartDictation(): Boolean {
        val start = startDictation
        startDictation = false
        return start
    }

    /** Called by each new panel window as it is built. */
    fun onPanelOpening(readCursor: () -> Int?) {
        val keep = keepAnchor
        keepAnchor = false
        // A Send whose settle read was cut short by the emoji window left nothing to keep
        if (!keep || anchorPending) setAnchor(readCursor())
    }

    fun setAnchor(cursor: Int?) {
        undoAnchor = cursor
        anchorPending = false
    }

    fun anchorAfterSend() {
        undoAnchor = null
        anchorPending = true
    }

    fun forgetAnchor() {
        undoAnchor = null
        anchorPending = false
        keepAnchor = false
        startDictation = false
    }

    override suspend fun cleanUp() = voice.cleanUp()

    override fun close() = voice.close()

    override suspend fun onDeviceUnlocked() = voice.onDeviceUnlocked()
}

val VoiceOnlyPanelAction = Action(
    icon = R.drawable.mic_fill,
    name = R.string.action_voice_only_panel_title,
    simplePressImpl = null,
    persistentState = { VoiceOnlyPanelPersistentState(it) },
    windowImpl = { manager, persistentState ->
        VoiceOnlyPanelWindow(manager, persistentState as VoiceOnlyPanelPersistentState)
    },
    shownInEditor = false
)
