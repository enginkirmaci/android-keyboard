package org.futo.inputmethod.latin.uix.settings.pages

import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.RichInputMethodManager
import org.futo.inputmethod.latin.uix.ANIMATE_BUBBLE
import org.futo.inputmethod.latin.uix.AUDIO_FOCUS
import org.futo.inputmethod.latin.uix.AUTO_ENTER_AFTER_DICTATION
import org.futo.inputmethod.latin.uix.CAN_EXPAND_SPACE
import org.futo.inputmethod.latin.uix.DISALLOW_SYMBOLS
import org.futo.inputmethod.latin.uix.ENABLE_SOUND
import org.futo.inputmethod.latin.uix.ELEVENLABS_API_KEY
import org.futo.inputmethod.latin.uix.ELEVENLABS_BATCH_NO_VERBATIM
import org.futo.inputmethod.latin.uix.ELEVENLABS_BATCH_NUMBERS_FORMAT
import org.futo.inputmethod.latin.uix.ELEVENLABS_BATCH_REMOVE_HESITATIONS
import org.futo.inputmethod.latin.uix.ELEVENLABS_BATCH_TAG_AUDIO_EVENTS
import org.futo.inputmethod.latin.uix.ELEVENLABS_COMMIT
import org.futo.inputmethod.latin.uix.ELEVENLABS_COMMIT_MANUAL
import org.futo.inputmethod.latin.uix.ELEVENLABS_COMMIT_TURN_PREDICTION
import org.futo.inputmethod.latin.uix.ELEVENLABS_COMMIT_VAD
import org.futo.inputmethod.latin.uix.ELEVENLABS_FILTER_BACKGROUND
import org.futo.inputmethod.latin.uix.ELEVENLABS_KEEPALIVE_MS
import org.futo.inputmethod.latin.uix.ELEVENLABS_LANGUAGE
import org.futo.inputmethod.latin.uix.ELEVENLABS_MODE
import org.futo.inputmethod.latin.uix.ELEVENLABS_MODE_BATCH
import org.futo.inputmethod.latin.uix.ELEVENLABS_MODE_LIVE
import org.futo.inputmethod.latin.uix.ELEVENLABS_MODEL
import org.futo.inputmethod.latin.uix.ELEVENLABS_MULTILANG
import org.futo.inputmethod.latin.uix.ELEVENLABS_SECONDARY_LANGUAGES
import org.futo.inputmethod.latin.uix.ELEVENLABS_SILENCE_SECS
import org.futo.inputmethod.latin.uix.PREFER_BLUETOOTH
import org.futo.inputmethod.latin.uix.SYSTEM_VOICE_INPUT_PACKAGE
import org.futo.inputmethod.latin.uix.SILENCE_AUTOSTOP_SECS
import org.futo.inputmethod.latin.uix.STRIP_SENTENCE_PERIODS
import org.futo.inputmethod.latin.uix.USE_PERSONAL_DICT
import org.futo.inputmethod.latin.uix.USE_SYSTEM_VOICE_INPUT
import org.futo.inputmethod.latin.uix.USE_VAD_AUTOSTOP
import org.futo.inputmethod.latin.uix.VOICE_BACKEND
import org.futo.inputmethod.latin.uix.VOICE_BACKEND_ELEVENLABS
import org.futo.inputmethod.latin.uix.VOICE_BACKEND_WHISPER
import org.futo.inputmethod.latin.uix.VOICE_ONLY_KEYBOARD
import org.futo.inputmethod.latin.uix.defaultElevenLabsLanguageCodes
import org.futo.inputmethod.latin.uix.settings.DropDownPickerSettingItem
import org.futo.inputmethod.latin.uix.settings.SettingItem
import org.futo.inputmethod.latin.uix.settings.SettingTextField
import org.futo.inputmethod.latin.uix.settings.SettingToggleDataStore
import org.futo.inputmethod.latin.uix.settings.NavigationItemStyle
import org.futo.inputmethod.latin.uix.settings.Tip
import org.futo.inputmethod.latin.uix.settings.UserSetting
import org.futo.inputmethod.latin.uix.settings.UserSettingsMenu
import org.futo.inputmethod.latin.uix.settings.useDataStore
import org.futo.inputmethod.latin.uix.settings.useDataStoreValue
import org.futo.inputmethod.latin.uix.settings.userSettingNavigationItem
import org.futo.inputmethod.latin.uix.settings.userSettingToggleDataStore
import org.futo.inputmethod.latin.uix.theme.Typography
import org.futo.voiceinput.shared.elevenlabs.ElevenLabsProtocol
import org.futo.voiceinput.shared.elevenlabs.ElevenLabsBatchProtocol
import org.futo.voiceinput.shared.types.Language
import org.futo.voiceinput.shared.types.toWhisperString
import java.util.Locale
import kotlin.math.roundToInt

private val visibilityCheckNotSystemVoiceInput = @Composable {
    useDataStoreValue(USE_SYSTEM_VOICE_INPUT) == false
}

private data class VoiceIMEInfo(
    val builtin: Boolean,
    val name: String,
    val packageName: String,
)

@Composable
fun usePackageReadableName(pkg: String): String? {
    val context = LocalContext.current
    return remember(pkg) {
        try {
            context.packageManager.getPackageInfo(pkg, 0)
        } catch(e: Exception) {
            null
        }?.applicationInfo?.let {
            context.packageManager.getApplicationLabel(it).toString()
        }
    }
}

val VoiceInputMenu = UserSettingsMenu(
    title = R.string.voice_input_settings_title,
    navPath = "voiceInput", registerNavPath = true,
    settings = listOf(
        UserSetting(
            name = R.string.voice_input_settings_backend_system,
            searchTagList = listOf(
                R.string.voice_input_settings_disable_builtin_voice_input,
                R.string.voice_input_settings_disable_builtin_voice_input_subtitle
            )
        ) {
            val useExternal = useDataStore(USE_SYSTEM_VOICE_INPUT)
            val externalPkg = useDataStore(SYSTEM_VOICE_INPUT_PACKAGE)

            val context = LocalContext.current
            val res = LocalResources.current
            val options = remember(externalPkg.value) {
                val imm = context.getSystemService<InputMethodManager>()!!
                buildList {
                    add(VoiceIMEInfo(true, "", ""))
                    addAll(imm.enabledInputMethodList.filter { im ->
                        im.packageName == externalPkg.value ||
                            (0 until im.subtypeCount).map { im.getSubtypeAt(it) }
                                .any { it.mode.lowercase() == "voice" }
                    }.map {
                        VoiceIMEInfo(false, it.loadLabel(context.packageManager)?.toString() ?: it.packageName, it.packageName)
                    })
                }
            }

            val currOption = remember(externalPkg.value) {
                if(externalPkg.value == "") options[0] else
                options.find { it.packageName == externalPkg.value }
            }


            DropDownPickerSettingItem(
                stringResource(R.string.voice_input_settings_backend_system),
                options,
                currOption,
                {
                    useExternal.setValue(!it.builtin)
                    externalPkg.setValue(it.packageName ?: "")
                },
                {
                    if(it.builtin) res.getString(R.string.voice_input_settings_backend_system_internal)
                    else it.name
                }
            )

            if(useExternal.value && externalPkg.value.isNotEmpty()) {
                val privacyWhitelist = listOf(
                    "org.futo.voiceinput",
                    "org.futo.voiceinput.dev",
                    "dev.notune.transcribe",
                    "dev.soupslurpr.transcribro"
                )

                if(!privacyWhitelist.contains(externalPkg.value))
                    Tip(stringResource(R.string.voice_input_settings_backend_system_external_warning,
                        currOption?.name ?: externalPkg.value))
            }
        },

        UserSetting(
            name = R.string.voice_input_settings_engine,
            searchTagList = listOf(
                R.string.voice_input_settings_engine_offline,
                R.string.voice_input_settings_engine_elevenlabs
            )
        ) {
            val engine = useDataStore(VOICE_BACKEND)
            val res = LocalResources.current
            val engineOptions = listOf(VOICE_BACKEND_WHISPER, VOICE_BACKEND_ELEVENLABS)

            DropDownPickerSettingItem(
                label = stringResource(R.string.voice_input_settings_engine),
                options = engineOptions,
                selection = engine.value,
                onSet = { engine.setValue(it) },
                getDisplayName = {
                    res.getString(
                        if (it == VOICE_BACKEND_ELEVENLABS) R.string.voice_input_settings_engine_elevenlabs
                        else R.string.voice_input_settings_engine_offline
                    )
                }
            )

            if (engine.value == VOICE_BACKEND_ELEVENLABS) {
                Tip(stringResource(R.string.voice_input_settings_engine_cloud_warning))
                SettingTextField(
                    title = stringResource(R.string.voice_input_settings_elevenlabs_key),
                    placeholder = stringResource(R.string.voice_input_settings_elevenlabs_key_placeholder),
                    field = ELEVENLABS_API_KEY
                )
                ElevenLabsRecognizerSettings()
            } else {
                Tip(stringResource(R.string.voice_input_settings_engine_offline_batch_tip))
            }
        },

        //if(!systemVoiceInput.value) {
        userSettingToggleDataStore(
            title = R.string.voice_input_settings_indication_sounds,
            subtitle = R.string.voice_input_settings_indication_sounds_subtitle,
            setting = ENABLE_SOUND
        ).copy(visibilityCheck = visibilityCheckNotSystemVoiceInput),

        /*
        userSettingToggleDataStore(
            title = R.string.voice_input_settings_verbose_progress,
            subtitle = R.string.voice_input_settings_verbose_progress_subtitle,
            setting = VERBOSE_PROGRESS
        ).copy(visibilityCheck = visibilityCheckNotSystemVoiceInput),
         */

        userSettingToggleDataStore(
            title = R.string.voice_input_settings_use_personal_dict,
            subtitle = R.string.voice_input_settings_use_personal_dict_subtitle,
            setting = USE_PERSONAL_DICT
        ).copy(visibilityCheck = visibilityCheckNotSystemVoiceInput),

        userSettingToggleDataStore(
            title = R.string.voice_input_settings_use_bluetooth_mic,
            subtitle = R.string.voice_input_settings_use_bluetooth_mic_subtitle,
            setting = PREFER_BLUETOOTH
        ).copy(visibilityCheck = visibilityCheckNotSystemVoiceInput),

        userSettingToggleDataStore(
            title = R.string.voice_input_settings_audio_focus,
            subtitle = R.string.voice_input_settings_audio_focus_subtitle,
            setting = AUDIO_FOCUS
        ).copy(visibilityCheck = visibilityCheckNotSystemVoiceInput),

        userSettingToggleDataStore(
            title = R.string.voice_input_settings_suppress_symbols,
            setting = DISALLOW_SYMBOLS
        ).copy(visibilityCheck = visibilityCheckNotSystemVoiceInput),

        userSettingToggleDataStore(
            title = R.string.voice_input_settings_long_form,
            subtitle = R.string.voice_input_settings_long_form_subtitle,
            setting = CAN_EXPAND_SPACE
        ).copy(visibilityCheck = visibilityCheckNotSystemVoiceInput),

        userSettingToggleDataStore(
            title = R.string.voice_input_settings_autostop_vad,
            subtitle = R.string.voice_input_settings_autostop_vad_subtitle,
            setting = USE_VAD_AUTOSTOP
        ).copy(visibilityCheck = visibilityCheckNotSystemVoiceInput),

        UserSetting(
            name = R.string.voice_input_settings_autostop_duration,
            visibilityCheck = {
                visibilityCheckNotSystemVoiceInput() && useDataStoreValue(USE_VAD_AUTOSTOP)
            }
        ) {
            val silence = useDataStore(SILENCE_AUTOSTOP_SECS)

            SettingItem(
                title = stringResource(R.string.voice_input_settings_autostop_duration),
                subtitle = stringResource(R.string.voice_input_settings_autostop_duration_subtitle),
                content = {
                    SecondsStepper(
                        value = silence.value,
                        onChange = { silence.setValue(it) },
                        fallback = 2.5,
                        min = 0.5,
                        max = 10.0,
                        step = 0.5
                    )
                }
            )
        },

        userSettingToggleDataStore(
            title = R.string.voice_input_settings_auto_enter,
            subtitle = R.string.voice_input_settings_auto_enter_subtitle,
            setting = AUTO_ENTER_AFTER_DICTATION
        ).copy(visibilityCheck = visibilityCheckNotSystemVoiceInput),

        userSettingToggleDataStore(
            title = R.string.voice_input_settings_strip_periods,
            subtitle = R.string.voice_input_settings_strip_periods_subtitle,
            setting = STRIP_SENTENCE_PERIODS
        ).copy(visibilityCheck = visibilityCheckNotSystemVoiceInput),

        userSettingToggleDataStore(
            title = R.string.voice_input_settings_voice_only_keyboard,
            subtitle = R.string.voice_input_settings_voice_only_keyboard_subtitle,
            setting = VOICE_ONLY_KEYBOARD
        ).copy(visibilityCheck = visibilityCheckNotSystemVoiceInput),

        userSettingToggleDataStore(
            title = R.string.voice_input_settings_animate_bubble,
            subtitle = R.string.voice_input_settings_animate_bubble_subtitle,
            setting = ANIMATE_BUBBLE
        ).copy(visibilityCheck = visibilityCheckNotSystemVoiceInput),

        userSettingNavigationItem(
            title = R.string.voice_input_settings_change_models,
            subtitle = R.string.voice_input_settings_change_models_subtitle,
            style = NavigationItemStyle.Misc,
            navigateTo = "languages"
        ).copy(visibilityCheck = visibilityCheckNotSystemVoiceInput),
        //}
    )
)

/**
 * The recognizer options the desktop Scribe panel exposes: what the model hears,
 * not how the text is typed. The dictation languages are chosen here rather
 * than derived from the keyboard's active languages.
 */
@Composable
private fun ElevenLabsRecognizerSettings() {
    val res = LocalResources.current

    val mode = useDataStore(ELEVENLABS_MODE)
    DropDownPickerSettingItem(
        label = stringResource(R.string.voice_input_settings_elevenlabs_mode),
        options = listOf(ELEVENLABS_MODE_LIVE, ELEVENLABS_MODE_BATCH),
        selection = mode.value,
        onSet = { mode.setValue(it) },
        getDisplayName = {
            res.getString(
                if (it == ELEVENLABS_MODE_BATCH) R.string.voice_input_settings_elevenlabs_mode_batch
                else R.string.voice_input_settings_elevenlabs_mode_live
            )
        }
    )

    val context = LocalContext.current
    val defaultLanguages = remember {
        runCatching {
            RichInputMethodManager.init(context)
            defaultElevenLabsLanguageCodes(
                RichInputMethodManager.getInstance().currentSubtypeLocales
            )
        }.getOrElse { "tr" to "" }
    }
    val language = useDataStore(ELEVENLABS_LANGUAGE)
    val secondaryLanguages = useDataStore(ELEVENLABS_SECONDARY_LANGUAGES)
    val languageCode = language.value.ifBlank { defaultLanguages.first }
    val secondaryValue = if (language.value.isBlank() && secondaryLanguages.value.isBlank()) {
        defaultLanguages.second
    } else {
        secondaryLanguages.value
    }

    // Keep the keyboard's current languages as the initial selections, then
    // let the user's explicit choices win from here on.
    LaunchedEffect(Unit) {
        if (language.value.isBlank()) {
            language.setValue(defaultLanguages.first)
            if (secondaryLanguages.value.isBlank() && defaultLanguages.second.isNotEmpty()) {
                secondaryLanguages.setValue(defaultLanguages.second)
            }
        }
    }

    val languageOptions = remember(languageCode) {
        (Language.values().map { it.toWhisperString() } + languageCode)
            .filter { it.isNotBlank() }
            .distinct()
    }
    DropDownPickerSettingItem(
        label = stringResource(R.string.voice_input_settings_elevenlabs_language),
        options = languageOptions,
        selection = languageCode,
        onSet = { language.setValue(it) },
        getDisplayName = { languageDisplayName(it) }
    )

    SettingItem(
        title = stringResource(R.string.voice_input_settings_elevenlabs_secondary_languages),
        content = {},
        subcontent = {
            Column {
                Text(
                    stringResource(R.string.voice_input_settings_elevenlabs_secondary_languages_subtitle),
                    style = Typography.SmallMl,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextField(
                    value = secondaryValue,
                    onValueChange = { secondaryLanguages.setValue(it) },
                    placeholder = {
                        Text(
                            stringResource(
                                R.string.voice_input_settings_elevenlabs_secondary_languages_placeholder
                            )
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                )
            }
        }
    )

    if (mode.value == ELEVENLABS_MODE_BATCH) {
        Tip(stringResource(R.string.voice_input_settings_elevenlabs_batch_tip))

        SettingToggleDataStore(
            title = stringResource(R.string.voice_input_settings_elevenlabs_batch_no_verbatim),
            subtitle = stringResource(R.string.voice_input_settings_elevenlabs_batch_no_verbatim_subtitle),
            setting = ELEVENLABS_BATCH_NO_VERBATIM
        )

        SettingToggleDataStore(
            title = stringResource(R.string.voice_input_settings_elevenlabs_batch_remove_hesitations),
            subtitle = stringResource(R.string.voice_input_settings_elevenlabs_batch_remove_hesitations_subtitle),
            setting = ELEVENLABS_BATCH_REMOVE_HESITATIONS
        )

        val numbersFormat = useDataStore(ELEVENLABS_BATCH_NUMBERS_FORMAT)
        DropDownPickerSettingItem(
            label = stringResource(R.string.voice_input_settings_elevenlabs_batch_numbers_format),
            options = listOf(
                ElevenLabsBatchProtocol.NUMBERS_FORMAT_DIGITS,
                ElevenLabsBatchProtocol.NUMBERS_FORMAT_WORDS
            ),
            selection = numbersFormat.value,
            onSet = { numbersFormat.setValue(it) },
            getDisplayName = { it }
        )

        SettingToggleDataStore(
            title = stringResource(R.string.voice_input_settings_elevenlabs_batch_tag_audio_events),
            subtitle = stringResource(R.string.voice_input_settings_elevenlabs_batch_tag_audio_events_subtitle),
            setting = ELEVENLABS_BATCH_TAG_AUDIO_EVENTS
        )
    } else {
        val model = useDataStore(ELEVENLABS_MODEL)
        DropDownPickerSettingItem(
            label = stringResource(R.string.voice_input_settings_elevenlabs_model),
            options = listOf(
                ElevenLabsProtocol.MODEL_SCRIBE_V3_LIVE,
                ElevenLabsProtocol.MODEL_SCRIBE_V2_REALTIME
            ),
            selection = model.value,
            onSet = { model.setValue(it) },
            getDisplayName = { it.removePrefix("scribe_") }
        )

        val commit = useDataStore(ELEVENLABS_COMMIT)
        DropDownPickerSettingItem(
            label = stringResource(R.string.voice_input_settings_elevenlabs_commit),
            options = listOf(
                ELEVENLABS_COMMIT_TURN_PREDICTION,
                ELEVENLABS_COMMIT_VAD,
                ELEVENLABS_COMMIT_MANUAL
            ),
            selection = commit.value,
            onSet = { commit.setValue(it) },
            getDisplayName = { it }
        )

        val silence = useDataStore(ELEVENLABS_SILENCE_SECS)
        SettingItem(
            title = stringResource(R.string.voice_input_settings_elevenlabs_silence),
            content = {
                SecondsStepper(
                    value = silence.value,
                    onChange = { silence.setValue(it) },
                    fallback = 2.5,
                    min = 0.1,
                    max = 3.0,
                    step = 0.1
                )
            }
        )

        val keepalive = useDataStore(ELEVENLABS_KEEPALIVE_MS)
        DropDownPickerSettingItem(
            label = stringResource(R.string.voice_input_settings_elevenlabs_keepalive),
            options = listOf("0", "1000", "5000", "10000"),
            selection = keepalive.value,
            onSet = { keepalive.setValue(it) },
            getDisplayName = {
                if (it == "0") {
                    res.getString(R.string.voice_input_settings_elevenlabs_keepalive_off)
                } else {
                    "${it.toLong() / 1000} s"
                }
            }
        )

        SettingToggleDataStore(
            title = stringResource(R.string.voice_input_settings_elevenlabs_filter_background),
            subtitle = stringResource(R.string.voice_input_settings_elevenlabs_filter_background_subtitle),
            setting = ELEVENLABS_FILTER_BACKGROUND
        )

        SettingToggleDataStore(
            title = stringResource(R.string.voice_input_settings_elevenlabs_multilang),
            subtitle = stringResource(R.string.voice_input_settings_elevenlabs_multilang_subtitle),
            setting = ELEVENLABS_MULTILANG
        )
    }
}

private fun languageDisplayName(code: String): String {
    val name = Locale.forLanguageTag(code).getDisplayLanguage(Locale.getDefault())
    return if (name.isNullOrBlank() || name.equals(code, ignoreCase = true)) {
        code
    } else {
        "$name ($code)"
    }
}

/** A label with a −/+ pair; both silence settings are stored as text seconds. */
@Composable
private fun SecondsStepper(
    value: String,
    onChange: (String) -> Unit,
    fallback: Double,
    min: Double,
    max: Double,
    step: Double,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(stepSeconds(value, -step, fallback, min, max)) }) {
            Text("\u2212", style = Typography.Heading.Medium)
        }

        Text(
            text = formatSeconds(value, fallback),
            modifier = Modifier.widthIn(min = 56.dp),
            textAlign = TextAlign.Center,
            style = Typography.Body.Regular
        )

        IconButton(onClick = { onChange(stepSeconds(value, step, fallback, min, max)) }) {
            Text("+", style = Typography.Heading.Medium)
        }
    }
}

private fun formatSeconds(value: String, fallback: Double): String =
    String.format(Locale.ROOT, "%.1f s", value.toDoubleOrNull() ?: fallback)

/** Stored as text so the row shows "2.5" rather than a float's long tail. */
private fun stepSeconds(value: String, delta: Double, fallback: Double, min: Double, max: Double): String {
    val current = value.toDoubleOrNull() ?: fallback
    val next = ((current + delta) * 10).roundToInt() / 10.0
    return next.coerceIn(min, max).toString()
}
