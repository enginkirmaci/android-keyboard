package org.futo.inputmethod.latin.uix

import android.content.Context
import android.content.SharedPreferences
import android.os.UserManager
import android.preference.PreferenceManager
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okio.buffer
import okio.sink
import okio.source
import org.futo.inputmethod.latin.ActiveSubtype
import org.futo.inputmethod.latin.Subtypes
import org.futo.inputmethod.latin.SubtypesSetting
import org.futo.inputmethod.latin.uix.theme.presets.ClassicMaterialDark
import org.futo.inputmethod.v2keyboard.LayoutManager
import org.futo.voiceinput.shared.types.getLanguageFromWhisperString
import org.futo.voiceinput.shared.types.toWhisperString
import java.io.File
import java.util.Locale

// Used before first unlock (direct boot)
private object DefaultDataStore : DataStore<Preferences> {
    private var activePreferences = preferencesOf(
        ActiveSubtype.key to "en_US:",
        SubtypesSetting.key to setOf("en_US:"),
        THEME_KEY.key to ClassicMaterialDark.key,
        KeyHintsSetting.key to true
    )

    var subtypesInitialized = false

    suspend fun updateSubtypes(subtypes: Set<String>) {
        val newPreferences = activePreferences.toMutablePreferences()
        newPreferences[SubtypesSetting.key] = subtypes

        activePreferences = newPreferences
        sharedData.emit(activePreferences)
    }

    val sharedData = MutableSharedFlow<Preferences>(1)

    override val data: Flow<Preferences>
        get() {
            return unlockedDataStore?.data ?: sharedData
        }

    init {
        sharedData.tryEmit(activePreferences)
    }

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        return unlockedDataStore?.updateData(transform) ?: run {
            val newActiveSubtype = transform(activePreferences)[ActiveSubtype.key]
            if(newActiveSubtype != null && newActiveSubtype != activePreferences[ActiveSubtype.key]) {
                val newPreferences = activePreferences.toMutablePreferences()
                newPreferences[ActiveSubtype.key] = newActiveSubtype
                activePreferences = newPreferences
                sharedData.emit(newPreferences)
            }

            return activePreferences
        }
    }
}

// Set and used after first unlock (direct boot)
private var unlockedDataStore: DataStore<Preferences>? = null

// To prevent two threads trying to create a datastore at once
private val dataStoreCreationMutex = Mutex()

fun Context.getPreferencesDataStoreFile(): File =
    applicationContext.preferencesDataStoreFile("settings")

fun Context.getBackupPreferencesDataStoreFile(): File =
    applicationContext.preferencesDataStoreFile("settings_backup")

fun Context.getBackupPreferencesDataStoreFileSwap(): File =
    applicationContext.preferencesDataStoreFile("settings_backup_swap")

fun writeDatastoreBackup(context: Context, unlockedStore: DataStore<Preferences>) {
    val outFile = context.getBackupPreferencesDataStoreFileSwap()

    @OptIn(DelicateCoroutinesApi::class)
    GlobalScope.launch {
        val prefs = unlockedStore.data.take(1).first()
        outFile.parentFile?.mkdirs()
        outFile.sink().buffer().use { out ->
            PreferencesSerializer.writeTo(prefs, out)
        }

        val result = try {
            retrieveDatastoreBackup(context, outFile)
        } catch(_: Exception) {
            null
        }

        if(result == null || result.asMap().keys.size != prefs.asMap().keys.size) {
            Log.e("SettingsBackup", "Could not back up settings!")
            return@launch
        }

        val primaryFile = context.getBackupPreferencesDataStoreFile()
        if(primaryFile.exists()) primaryFile.delete()
        outFile.renameTo(primaryFile)
    }
}

suspend fun retrieveDatastoreBackup(context: Context, file: File = context.getBackupPreferencesDataStoreFile()): Preferences? {
    if(!file.exists()) return null

    val prefs = file.source().buffer().use { f ->
        PreferencesSerializer.readFrom(f)
    }

    if(!file.name.contains("_swap")) Log.e("SettingsBackup", "Preferences restored: ${prefs.asMap().keys.size} items")

    return prefs
}

private fun<T> Mutex.withTryLock(block: () -> T): T? {
    return if (tryLock()) {
        try {
            block()
        } finally {
            unlock()
        }
    } else {
        null
    }
}

fun forceUnlockDatastore(context: Context): DataStore<Preferences>? {
    val userManager = context.getSystemService(Context.USER_SERVICE) as UserManager
    if(!userManager.isUserUnlocked) return null // still in direct boot

    return unlockedDataStore ?: dataStoreCreationMutex.withTryLock {
        unlockedDataStore ?: run {
            val newDataStore = PreferenceDataStoreFactory.create(
                corruptionHandler = ReplaceFileCorruptionHandler {
                    Log.e(
                        "SettingsBackup",
                        "The settings file is corrupted! Attempting to restore..."
                    )
                    runBlocking {
                        retrieveDatastoreBackup(context)
                    } ?: run {
                        Log.e(
                            "SettingsBackup",
                            "File is corrupted, and could not restore backup. Resetting to default"
                        )
                        preferencesOf()
                    }
                },
                migrations = listOf(),
                scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
            ) {
                context.getPreferencesDataStoreFile()
            }

            writeDatastoreBackup(context, newDataStore)
            unlockedDataStore = newDataStore

            // Send new values to the DefaultDataStore for any listeners
            @OptIn(DelicateCoroutinesApi::class)
            GlobalScope.launch {
                newDataStore.data.collect { value ->
                    DefaultDataStore.sharedData.emit(value)
                }
            }

            newDataStore
        }
    }
}

private fun lockedDatastoreWithSubtypes(context: Context): DataStore<Preferences> {
    if (!DefaultDataStore.subtypesInitialized) {
        DefaultDataStore.subtypesInitialized = true

        LayoutManager.init(context)

        @OptIn(DelicateCoroutinesApi::class)
        GlobalScope.launch {
            DefaultDataStore.updateSubtypes(Subtypes.getDirectBootInitialLayouts(context))
        }
    }

    return DefaultDataStore
}

// Initializes unlockedDataStore, or uses DefaultDataStore if device is still locked (direct boot)
val Context.dataStore: DataStore<Preferences>
    get() {
        return unlockedDataStore ?: forceUnlockDatastore(this) ?: lockedDatastoreWithSubtypes(this)
    }


object PreferenceUtils {
    fun getDefaultSharedPreferences(context: Context): SharedPreferences {
        val userManager = context.getSystemService(Context.USER_SERVICE) as UserManager
        return if (userManager.isUserUnlocked) {
            PreferenceManager.getDefaultSharedPreferences(context)
        } else {
            PreferenceManager.getDefaultSharedPreferences(context.createDeviceProtectedStorageContext())
        }
    }
}

val Context.isDirectBootUnlocked: Boolean
    get() {
        val userManager = getSystemService(Context.USER_SERVICE) as UserManager
        return userManager.isUserUnlocked
    }

class DataStoreHelper {
    @OptIn(DelicateCoroutinesApi::class)
    companion object {
        private var initialized: Boolean = false
        private var currentPreferences: Preferences = preferencesOf()

        @JvmStatic
        fun init(context: Context) {
            if(initialized) return
            initialized = true

            runBlocking {
                context.dataStore.data.first().let {
                    currentPreferences = it
                }
            }

            GlobalScope.launch {
                context.dataStore.data.collect {
                    currentPreferences = it
                }
            }
        }

        @JvmStatic
        fun<T> getSettingOrNull(key: Preferences.Key<T>): T? = currentPreferences[key]

        @JvmStatic
        fun<T> getSetting(key: Preferences.Key<T>, default: T): T = getSettingOrNull(key) ?: default

        @JvmStatic
        fun<T> getSettingOrNull(setting: SettingsKey<T>): T? = getSettingOrNull(setting.key)

        @JvmStatic
        fun<T> getSetting(setting: SettingsKey<T>): T = getSettingOrNull(setting.key) ?: setting.default
    }
}


fun <T> Context.getSetting(key: Preferences.Key<T>, default: T): T {
    /*val valueFlow: Flow<T> =
        this.dataStore.data.map { preferences -> preferences[key] ?: default }.take(1)

    return valueFlow.first()*/

    return DataStoreHelper.getSetting(key, default)
}

fun <T> Context.getSettingFlow(key: Preferences.Key<T>, default: T): Flow<T> {
    return dataStore.data.map { preferences -> preferences[key] ?: default }.distinctUntilChanged()
}

suspend fun <T> Context.setSetting(key: Preferences.Key<T>, value: T) {
    this.dataStore.edit { preferences ->
        preferences[key] = value
    }
}


fun <T> Context.getSettingBlocking(key: Preferences.Key<T>, default: T): T {
    /*
    val context = this

    return runBlocking {
        context.getSetting(key, default)
    }*/

    return DataStoreHelper.getSetting(key, default)
}

fun <T> Context.getSettingBlocking(key: SettingsKey<T>): T {
    return getSettingBlocking(key.key, key.default)
}

fun <T> Context.setSettingBlocking(key: Preferences.Key<T>, value: T) {
    val context = this
    runBlocking {
        context.setSetting(key, value)
    }
}

suspend fun <T> Context.getUnlockedSetting(key: SettingsKey<T>): T? {
    return unlockedDataStore?.let {
        val valueFlow: Flow<T> =
            it.data.map { preferences -> preferences[key.key] ?: key.default }.take(1)


        valueFlow.first()
    }
}

suspend fun Context.getUnlockedPreferences(): Preferences? {
    return unlockedDataStore?.data?.take(1)?.first()
}

fun <T> LifecycleOwner.deferSetSetting(context: Context, key: Preferences.Key<T>, value: T): Job {
    return lifecycleScope.launch {
        withContext(Dispatchers.Default) {
            context.setSetting(key, value)
        }
    }
}

data class SettingsKey<T>(
    val key: Preferences.Key<T>,
    val default: T
)

fun <T> Context.getSetting(key: SettingsKey<T>): T {
    return getSetting(key.key, key.default)
}

fun <T> Context.getSettingFlow(key: SettingsKey<T>): Flow<T> {
    return getSettingFlow(key.key, key.default)
}

suspend fun <T> Context.setSetting(key: SettingsKey<T>, value: T) {
    return setSetting(key.key, value)
}

fun <T> LifecycleOwner.deferSetSetting(context: Context, key: SettingsKey<T>, value: T): Job {
    return deferSetSetting(context, key.key, value)
}


val THEME_KEY = SettingsKey(
    key = stringPreferencesKey("activeThemeOption"),
    default = ""
)

val USE_SYSTEM_VOICE_INPUT = SettingsKey(
    key = booleanPreferencesKey("useSystemVoiceInput"),
    default = false
)

val SYSTEM_VOICE_INPUT_PACKAGE = SettingsKey(
    key = stringPreferencesKey("systemVoiceInputPackage"),
    default = ""
)

/** Which engine the microphone key uses: the bundled whisper model or a cloud API. */
const val VOICE_BACKEND_WHISPER = "whisper"
const val VOICE_BACKEND_ELEVENLABS = "elevenlabs"
/** Kept so an old stored value does not silently point at a removed engine. */
const val VOICE_BACKEND_SONIOX = "soniox"

val VOICE_BACKEND = SettingsKey(
    key = stringPreferencesKey("voiceBackend"),
    default = VOICE_BACKEND_WHISPER
)

/**
 * Soniox API key. Stored in app-private DataStore, never logged.
 * TODO(security): wrap with Android Keystore before this build is shared with anyone.
 */
val SONIOX_API_KEY = SettingsKey(
    key = stringPreferencesKey("sonioxApiKey"),
    default = ""
)

/**
 * ElevenLabs API key. Stored in app-private DataStore, never logged.
 * TODO(security): wrap with Android Keystore before this build is shared with anyone.
 */
val ELEVENLABS_API_KEY = SettingsKey(
    key = stringPreferencesKey("elevenLabsApiKey"),
    default = ""
)

/**
 * Recognizer options for the ElevenLabs realtime engine. The defaults mirror the
 * desktop Scribe panel: Scribe v3 Live, turn prediction, a 2.5 s silence fallback
 * and mixed-language speech on.
 */
const val ELEVENLABS_COMMIT_TURN_PREDICTION = "turn_prediction"
const val ELEVENLABS_COMMIT_VAD = "vad"
const val ELEVENLABS_COMMIT_MANUAL = "manual"

val ELEVENLABS_MODEL = SettingsKey(
    key = stringPreferencesKey("elevenLabsModel"),
    default = "scribe_v3_live"
)

val ELEVENLABS_COMMIT = SettingsKey(
    key = stringPreferencesKey("elevenLabsCommit"),
    default = ELEVENLABS_COMMIT_TURN_PREDICTION
)

/** Silence in seconds; stored as text so it reads back exactly what the panel shows. */
val ELEVENLABS_SILENCE_SECS = SettingsKey(
    key = stringPreferencesKey("elevenLabsSilenceSecs"),
    default = "2.5"
)

/** Ask the server's voice-activity detector to ignore nearby conversations. */
val ELEVENLABS_FILTER_BACKGROUND = SettingsKey(
    key = booleanPreferencesKey("elevenLabsFilterBackground"),
    default = false
)

/** Follow a speaker who switches language mid-sentence. Scribe v3 Live only. */
val ELEVENLABS_MULTILANG = SettingsKey(
    key = booleanPreferencesKey("elevenLabsMultilang"),
    default = true
)

/** 0 turns keepalive off; anything else is milliseconds between keepalive partials. */
val ELEVENLABS_KEEPALIVE_MS = SettingsKey(
    key = stringPreferencesKey("elevenLabsKeepaliveMs"),
    default = "0"
)

/** Live streams audio while speaking; batch records the take and transcribes it once at stop. */
const val ELEVENLABS_MODE_LIVE = "live"
const val ELEVENLABS_MODE_BATCH = "batch"

val ELEVENLABS_MODE = SettingsKey(
    key = stringPreferencesKey("elevenLabsMode"),
    default = ELEVENLABS_MODE_LIVE
)

/**
 * ElevenLabs dictation language (a 2-3 letter code). Blank until the user
 * picks one; until then the keyboard's current main language is the default.
 */
val ELEVENLABS_LANGUAGE = SettingsKey(
    key = stringPreferencesKey("elevenLabsLanguage"),
    default = ""
)

/**
 * ElevenLabs live: comma-separated secondary language codes that narrow
 * detection around [ELEVENLABS_LANGUAGE]. Blank until chosen; until then the
 * keyboard's other active languages are the default. Batch uses only the main language.
 */
val ELEVENLABS_SECONDARY_LANGUAGES = SettingsKey(
    key = stringPreferencesKey("elevenLabsSecondaryLanguages"),
    default = ""
)

/**
 * The keyboard's current main language and its remaining active languages,
 * used as the initial ElevenLabs language selections until the user picks.
 */
fun defaultElevenLabsLanguageCodes(locales: List<Locale>): Pair<String, String> {
    val codes = locales
        .mapNotNull { runCatching { getLanguageFromWhisperString(it.language) }.getOrNull() }
        .map { it.toWhisperString() }
        .distinct()
    val main = codes.firstOrNull() ?: "tr"
    return main to codes.drop(1).joinToString(",")
}

/** Batch: omit filler words, repetitions and false starts (`no_verbatim`). On by default. */
val ELEVENLABS_BATCH_NO_VERBATIM = SettingsKey(
    key = booleanPreferencesKey("elevenLabsBatchNoVerbatim"),
    default = true
)

/**
 * Batch: also drop standalone elongated hesitations such as "eee" or "ııı"
 * from the returned transcript. On by default.
 */
val ELEVENLABS_BATCH_REMOVE_HESITATIONS = SettingsKey(
    key = booleanPreferencesKey("elevenLabsBatchRemoveHesitations"),
    default = true
)

/** Batch: numbers as digits (default) or words. Scribe v3 only honours it. */
val ELEVENLABS_BATCH_NUMBERS_FORMAT = SettingsKey(
    key = stringPreferencesKey("elevenLabsBatchNumbersFormat"),
    default = "digits"
)

/** Batch: tag non-speech audio events; off by default so transcripts stay clean. */
val ELEVENLABS_BATCH_TAG_AUDIO_EVENTS = SettingsKey(
    key = booleanPreferencesKey("elevenLabsBatchTagAudioEvents"),
    default = false
)

val USE_TRANSFORMER_FINETUNING = SettingsKey(
    key = booleanPreferencesKey("useTransformerFinetuning2"),
    default = false
)

val SUGGESTION_BLACKLIST = SettingsKey(
    key = stringSetPreferencesKey("suggestionBlacklist"),
    default = setOf()
)

val SHOW_EMOJI_SUGGESTIONS = SettingsKey(
    key = booleanPreferencesKey("suggestEmojis"),
    default = true
)
