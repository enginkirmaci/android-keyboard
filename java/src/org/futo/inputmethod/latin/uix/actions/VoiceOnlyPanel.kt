package org.futo.inputmethod.latin.uix.actions

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.uix.Action
import org.futo.inputmethod.latin.uix.ActionWindow
import org.futo.inputmethod.latin.uix.KeyboardManagerForAction
import org.futo.inputmethod.latin.uix.LocalKeyboardScheme

private val CornerInset = 16.dp
private val CornerKeySize = 56.dp
private val CornerIconSize = 26.dp

/**
 * The voice-only panel ("Solo" design): one large mic in the middle and four round keys in the
 * corners, shown instead of the letter keys. Opened by UixManager.inputStarted when the
 * voice-only keyboard setting is on.
 *
 * Only the Keyboard key works for now; the mic, Emoji, Undo and Send keys are drawn only.
 */
class VoiceOnlyPanelWindow(
    private val manager: KeyboardManagerForAction
) : ActionWindow() {
    override val onlyShowAboveKeyboard: Boolean
        get() = false

    override val showWindowBar: Boolean
        get() = false

    override val showCloseButton: Boolean
        get() = false

    @Composable
    override fun windowName(): String = stringResource(R.string.action_voice_only_panel_title)

    @Composable
    override fun WindowContents(keyboardShown: Boolean) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Sized from the panel height so the mic still fits between the corner keys on a
            // short keyboard
            val micSize = (maxHeight * 0.42f).coerceAtLeast(CornerKeySize)

            CornerKey(
                icon = R.drawable.keyboard,
                description = stringResource(R.string.voice_only_panel_switch_to_keyboard),
                onClick = { manager.closeActionWindow() },
                modifier = Modifier.align(Alignment.TopStart)
            )

            CornerKey(
                icon = R.drawable.smile,
                description = stringResource(R.string.voice_only_panel_emoji),
                onClick = { },
                modifier = Modifier.align(Alignment.TopEnd)
            )

            MicKey(size = micSize, modifier = Modifier.align(Alignment.Center))

            CornerKey(
                icon = R.drawable.undo,
                description = stringResource(R.string.voice_only_panel_undo),
                onClick = { },
                modifier = Modifier.align(Alignment.BottomStart)
            )

            CornerKey(
                icon = R.drawable.send,
                description = stringResource(R.string.voice_only_panel_send),
                onClick = { },
                modifier = Modifier.align(Alignment.BottomEnd)
            )
        }
    }
}

@Composable
private fun MicKey(size: Dp, modifier: Modifier = Modifier) {
    RoundKey(
        icon = R.drawable.mic_fill,
        description = stringResource(R.string.voice_only_panel_start_dictation),
        onClick = { },
        size = size,
        iconSize = size * 0.36f,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = modifier
    )
}

@Composable
private fun CornerKey(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    RoundKey(
        icon = icon,
        description = description,
        onClick = onClick,
        size = CornerKeySize,
        iconSize = CornerIconSize,
        color = LocalKeyboardScheme.current.keyboardContainer,
        contentColor = LocalKeyboardScheme.current.onKeyboardContainer,
        modifier = modifier.padding(CornerInset)
    )
}

@Composable
private fun RoundKey(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    size: Dp,
    iconSize: Dp,
    color: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = color,
        contentColor = contentColor,
        modifier = modifier.size(size)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(icon),
                contentDescription = description,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

val VoiceOnlyPanelAction = Action(
    icon = R.drawable.mic_fill,
    name = R.string.action_voice_only_panel_title,
    simplePressImpl = null,
    windowImpl = { manager, _ ->
        VoiceOnlyPanelWindow(manager)
    },
    shownInEditor = false
)
