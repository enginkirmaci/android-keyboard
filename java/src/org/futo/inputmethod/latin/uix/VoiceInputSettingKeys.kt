package org.futo.inputmethod.latin.uix

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey

val ENABLE_SOUND = SettingsKey(
    key = booleanPreferencesKey("enable_sounds"),
    default = true
)

val VERBOSE_PROGRESS = SettingsKey(
    key = booleanPreferencesKey("verbose_progress"),
    default = false
)

val ENABLE_ENGLISH = SettingsKey(
    key = booleanPreferencesKey("enable_english"),
    default = true
)

val ENABLE_MULTILINGUAL = SettingsKey(
    key = booleanPreferencesKey("enable_multilingual"),
    default = false
)

val DISALLOW_SYMBOLS = SettingsKey(
    key = booleanPreferencesKey("disallow_symbols"),
    default = true
)

val PREFER_BLUETOOTH = SettingsKey(
    key = booleanPreferencesKey("prefer_bluetooth_recording"),
    default = false
)

val CAN_EXPAND_SPACE = SettingsKey(
    key = booleanPreferencesKey("can_expand_space"),
    default = true
)

val AUDIO_FOCUS = SettingsKey(
    key = booleanPreferencesKey("request_audio_focus"),
    default = true
)

val USE_VAD_AUTOSTOP = SettingsKey(
    key = booleanPreferencesKey("use_vad_autostop"),
    default = true
)

/**
 * Silence, in seconds as text, after which a take stops by itself once speech has
 * been heard. Only used while [USE_VAD_AUTOSTOP] is on.
 */
val SILENCE_AUTOSTOP_SECS = SettingsKey(
    key = stringPreferencesKey("silence_autostop_secs"),
    default = "2.5"
)

/** Send Enter after a finished dictation, so a chat message goes out on its own. */
val AUTO_ENTER_AFTER_DICTATION = SettingsKey(
    key = booleanPreferencesKey("auto_enter_after_dictation"),
    default = false
)

/**
 * Type a dictation without its sentence-ending periods. Done on the keyboard side for
 * every engine: no recognizer here offers a punctuation switch of its own.
 */
val STRIP_SENTENCE_PERIODS = SettingsKey(
    key = booleanPreferencesKey("strip_sentence_periods"),
    default = false
)

/**
 * Show the voice-only panel (one large mic and four corner keys) instead of the letter keys
 * when an ordinary text field gets focus. An accessibility option; off by default.
 */
val VOICE_ONLY_KEYBOARD = SettingsKey(
    key = booleanPreferencesKey("voice_only_keyboard"),
    default = false
)

val ENGLISH_MODEL_INDEX = SettingsKey(
    key = intPreferencesKey("english_model_index"),
    default = 0
)

val MULTILINGUAL_MODEL_INDEX = SettingsKey(
    key = intPreferencesKey("multilingual_model_index"),
    default = 1
)

val LANGUAGE_TOGGLES = SettingsKey(
    key = stringSetPreferencesKey("enabled_languages"),
    default = setOf()
)

val USE_PERSONAL_DICT = SettingsKey(
    key = booleanPreferencesKey("use_personal_dict_voice_input"),
    default = true
)

val ANIMATE_BUBBLE = SettingsKey(
    key = booleanPreferencesKey("animate_bubble"),
    default = true
)
