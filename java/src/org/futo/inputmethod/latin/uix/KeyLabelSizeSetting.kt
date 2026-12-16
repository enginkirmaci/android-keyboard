package org.futo.inputmethod.latin.uix

import androidx.datastore.preferences.core.floatPreferencesKey

const val KEY_LABEL_SIZE_MIN = 0.7f
const val KEY_LABEL_SIZE_MAX = 1.3f
const val KEY_LABEL_SIZE_DEFAULT = 1.0f

/** User preference for the size of the main labels on keyboard keys. */
val KeyLabelSizeSetting = SettingsKey(
    floatPreferencesKey("keyLabelSize"),
    KEY_LABEL_SIZE_DEFAULT
)

/** Keeps a stored or typed scale inside the range offered by the settings slider. */
fun clampKeyLabelSize(value: Float): Float {
    if (!value.isFinite()) return KEY_LABEL_SIZE_DEFAULT
    return value.coerceIn(KEY_LABEL_SIZE_MIN, KEY_LABEL_SIZE_MAX)
}

/**
 * Size of a key's main label (the big letter or other main key text).
 *
 * The theme can already scale main labels; the user preference multiplies that size.
 * More-keys popups pass [isPopup] = true and keep the theme's size because the preference
 * only applies to the main keyboard, not popups.
 */
fun keyLabelTextSize(
    baseSize: Float,
    themeScale: Float,
    userScale: Float,
    isPopup: Boolean = false
): Float {
    val userFactor = if (isPopup) 1.0f else clampKeyLabelSize(userScale)
    return baseSize * themeScale * userFactor
}
