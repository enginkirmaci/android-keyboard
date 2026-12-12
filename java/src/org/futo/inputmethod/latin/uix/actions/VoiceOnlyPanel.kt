package org.futo.inputmethod.latin.uix.actions

import android.os.SystemClock
import android.view.KeyEvent
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.uix.Action
import org.futo.inputmethod.latin.uix.ActionWindow
import org.futo.inputmethod.latin.uix.CloseResult
import org.futo.inputmethod.latin.uix.KeyboardManagerForAction
import org.futo.inputmethod.latin.uix.LocalKeyboardScheme
import org.futo.inputmethod.latin.uix.PersistentActionState
import org.futo.voiceinput.shared.speech.BackendError
import org.futo.voiceinput.shared.speech.PanelHitTarget
import org.futo.voiceinput.shared.speech.UndoSpan
import org.futo.voiceinput.shared.speech.VoicePanelEffect
import org.futo.voiceinput.shared.speech.VoicePanelEvent
import org.futo.voiceinput.shared.speech.VoicePanelPhase
import org.futo.voiceinput.shared.speech.VoicePanelState
import org.futo.voiceinput.shared.speech.panelHitTarget
import org.futo.voiceinput.shared.speech.undoEnabled
import org.futo.voiceinput.shared.speech.undoSpan

private val CornerInset = 16.dp
private val CornerKeySize = 56.dp
private val CornerIconSize = 26.dp

// Height of the status line above the mic and the hint below it; equal so the mic stays centred
private val TextSlotMaxHeight = 40.dp
private val TextGap = 8.dp
private val ListeningRingWidth = 4.dp

// Disabled corner keys (Send on an empty field) are drawn at this opacity
private const val DisabledKeyAlpha = 0.38f

// The app handles the editor action (and clears its field) after Send returns; read the field
// again once it has
private const val SendSettleMs = 250L

/**
 * The voice-only panel ("Solo" design): one large mic in the middle and four round keys in the
 * corners, shown instead of the letter keys. Opened by UixManager.inputStarted when the
 * voice-only keyboard setting is on.
 *
 * The mic dictates: each tap from Ready, Review or Error starts a new [DictationSession], the
 * next tap (or silence) finishes it, and the panel stays open for the next one. The Keyboard key
 * returns to the letter keys. Send runs the app's editor action (or Enter) and is enabled while
 * the field has text and no dictation runs. Emoji opens the emoji window; leaving it by the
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

    init {
        // Built synchronously by UixManager, so the keep request from the emoji return is current
        persistent.onPanelOpening { manager.cursorPosition()?.start }
    }

    // The running dictation, if any. Events from a session that is no longer current are dropped.
    private var session: DictationSession? = null
    private var sessionId = 0
    private var statusJob: Job? = null

    /** Main thread only. */
    private fun dispatch(event: VoicePanelEvent) {
        val step = panelState.value.on(event)
        panelState.value = step.state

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
        dispatch(VoicePanelEvent.Undone)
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
            is DictationEngine.NoModel -> dispatch(
                VoicePanelEvent.Failed(failureMessage(DictationFailure.NoModel(engine.locale)))
            )

            is DictationEngine.Ready -> {
                val id = ++sessionId

                val newSession = DictationSession(
                    manager = manager,
                    state = voiceState,
                    engine = engine,
                    // The panel's Send key is the review step; auto-Enter would skip it
                    autoEnter = false,
                    callbacks = object : DictationSession.Callbacks {
                        override fun onFinished(committedText: String) {
                            onSessionEvent(id, VoicePanelEvent.Finished(committedText))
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
            }
        }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Sized from the panel height so the mic still fits between the corner keys on a
            // short keyboard
            val micSize = (maxHeight * 0.42f).coerceAtLeast(CornerKeySize)
            val textSlotHeight = ((maxHeight - micSize) / 2 - TextGap)
                .coerceIn(0.dp, TextSlotMaxHeight)
            // The text runs between the corner keys
            val textWidth = (maxWidth - (CornerKeySize + CornerInset * 2) * 2)
                .coerceAtLeast(micSize)
            val currentMicSize by rememberUpdatedState(micSize)

            // One touch handler for the whole panel: each corner key answers to its quarter, the
            // mic to its circle (see panelHitTarget; the column below keeps the mic centred). The
            // key under the finger shows pressed; it acts on release if the finger is still in
            // the same target and the key is enabled. Keys reached by accessibility services act
            // through their own semantics instead.
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        fun hit(position: Offset) = panelHitTarget(
                            x = position.x,
                            y = position.y,
                            width = size.width.toFloat(),
                            height = size.height.toFloat(),
                            micRadius = currentMicSize.toPx() / 2
                        )

                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val target = hit(down.position)
                            if (!keyEnabled(target)) return@awaitEachGesture
                            down.consume()

                            val (source, keySize) = when (target) {
                                PanelHitTarget.Mic -> micPress to currentMicSize
                                PanelHitTarget.TopLeft -> keyboardPress to CornerKeySize
                                PanelHitTarget.TopRight -> emojiPress to CornerKeySize
                                PanelHitTarget.BottomLeft -> undoPress to CornerKeySize
                                PanelHitTarget.BottomRight -> sendPress to CornerKeySize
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
                                }
                            } else {
                                source.tryEmit(PressInteraction.Cancel(press))
                            }
                        }
                    }
            ) {
                CornerKey(
                    icon = R.drawable.keyboard,
                    description = stringResource(R.string.voice_only_panel_switch_to_keyboard),
                    onAction = { manager.closeActionWindow() },
                    interactionSource = keyboardPress,
                    modifier = Modifier.align(Alignment.TopStart)
                )

                CornerKey(
                    icon = R.drawable.smile,
                    description = stringResource(R.string.voice_only_panel_emoji),
                    onAction = { manager.activateAction(EmojiAction) },
                    interactionSource = emojiPress,
                    enabled = emojiEnabled,
                    modifier = Modifier.align(Alignment.TopEnd)
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Box(
                        contentAlignment = Alignment.BottomCenter,
                        modifier = Modifier.width(textWidth).height(textSlotHeight)
                    ) {
                        StatusLine(phase)
                    }

                    Spacer(Modifier.height(TextGap))

                    MicKey(
                        phase = phase,
                        size = micSize,
                        onAction = { dispatch(VoicePanelEvent.MicTapped) },
                        interactionSource = micPress
                    )

                    Spacer(Modifier.height(TextGap))

                    Box(
                        contentAlignment = Alignment.TopCenter,
                        modifier = Modifier.width(textWidth).height(textSlotHeight)
                    ) {
                        HintLine(phase)
                    }
                }

                CornerKey(
                    icon = R.drawable.undo,
                    description = stringResource(R.string.voice_only_panel_undo),
                    onAction = { undo() },
                    interactionSource = undoPress,
                    enabled = undoKeyEnabled,
                    modifier = Modifier.align(Alignment.BottomStart)
                )

                CornerKey(
                    icon = R.drawable.send,
                    description = stringResource(R.string.voice_only_panel_send),
                    onAction = { send() },
                    interactionSource = sendPress,
                    enabled = sendEnabled,
                    modifier = Modifier.align(Alignment.BottomEnd)
                )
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

/** Above the mic: the timer while listening, the word count in Review, the error message. */
@Composable
private fun StatusLine(phase: VoicePanelPhase) {
    when (phase) {
        is VoicePanelPhase.Listening -> Text(
            text = elapsedSince(phase.startedAtMs),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        is VoicePanelPhase.Review -> Text(
            text = LocalContext.current.resources.getQuantityString(
                R.plurals.voice_only_panel_word_count, phase.wordCount, phase.wordCount
            ),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        is VoicePanelPhase.Error -> Text(
            text = phase.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        VoicePanelPhase.Ready, VoicePanelPhase.Loading, VoicePanelPhase.Processing -> {}
    }
}

/** Below the mic: what a tap does now, or what the panel is waiting for. */
@Composable
private fun HintLine(phase: VoicePanelPhase) {
    val hint = when (phase) {
        VoicePanelPhase.Ready, is VoicePanelPhase.Error -> R.string.voice_only_panel_hint_tap_to_speak
        VoicePanelPhase.Loading -> R.string.voice_only_panel_hint_starting
        is VoicePanelPhase.Listening -> R.string.voice_only_panel_hint_tap_to_finish
        VoicePanelPhase.Processing -> R.string.voice_only_panel_hint_processing
        is VoicePanelPhase.Review -> R.string.voice_only_panel_hint_done
    }

    Text(
        text = stringResource(hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        maxLines = 1,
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

@Composable
private fun MicKey(
    phase: VoicePanelPhase,
    size: Dp,
    onAction: () -> Unit,
    interactionSource: MutableInteractionSource
) {
    val listening = phase is VoicePanelPhase.Listening
    val busy = phase == VoicePanelPhase.Loading || phase == VoicePanelPhase.Processing

    val description = stringResource(
        if (listening) R.string.voice_only_panel_finish_dictation
        else R.string.voice_only_panel_start_dictation
    )

    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size)) {
        // Not clickable itself: the panel's touch handler presses and taps it (see WindowContents)
        Surface(
            shape = CircleShape,
            // Listening: a ring around a lighter key with a stop square, like a recorder
            color = if (listening) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.primary,
            contentColor = if (listening) MaterialTheme.colorScheme.onPrimaryContainer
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
                                MaterialTheme.colorScheme.onPrimaryContainer,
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

        if (busy) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = ListeningRingWidth,
                modifier = Modifier.size(size * 0.7f)
            )
        }
    }
}

@Composable
private fun CornerKey(
    @DrawableRes icon: Int,
    description: String,
    onAction: () -> Unit,
    interactionSource: MutableInteractionSource,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    RoundKey(
        icon = icon,
        description = description,
        onAction = onAction,
        interactionSource = interactionSource,
        enabled = enabled,
        size = CornerKeySize,
        iconSize = CornerIconSize,
        color = LocalKeyboardScheme.current.keyboardContainer,
        contentColor = LocalKeyboardScheme.current.onKeyboardContainer,
        modifier = modifier.padding(CornerInset)
    )
}

/**
 * A round key that is not clickable itself: the panel's touch handler presses it (through
 * [interactionSource]) and runs its action, so it answers to its whole quarter of the panel.
 * Accessibility services see a button that runs [onAction], or a disabled one.
 */
@Composable
private fun RoundKey(
    @DrawableRes icon: Int,
    description: String,
    onAction: () -> Unit,
    interactionSource: MutableInteractionSource,
    size: Dp,
    iconSize: Dp,
    color: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    // A disabled key ignores taps and is announced as disabled; it is drawn at reduced contrast
    val alpha = if (enabled) 1.0f else DisabledKeyAlpha
    Surface(
        shape = CircleShape,
        color = color.copy(alpha = color.alpha * alpha),
        contentColor = contentColor.copy(alpha = contentColor.alpha * alpha),
        modifier = modifier
            .size(size)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick {
                    if (enabled) onAction()
                    enabled
                }
                if (!enabled) disabled()
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .indication(interactionSource, ripple())
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = description,
                modifier = Modifier.size(iconSize)
            )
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
 */
class VoiceOnlyPanelPersistentState(manager: KeyboardManagerForAction) : PersistentActionState {
    val voice = VoiceInputPersistentState(manager)

    var undoAnchor: Int? = null
        private set

    /** A Send dropped the anchor; the next field check sets the new one. */
    var anchorPending: Boolean = false
        private set

    private var keepAnchor = false

    /** The next panel window comes back from the emoji window and keeps the anchor. */
    fun keepAnchorOnNextOpen() {
        keepAnchor = true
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
