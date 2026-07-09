package com.petika.app.ui

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

/**
 * Per-app language via the platform (B-2d). Uses AppCompat's
 * setApplicationLocales, which persists the choice, recreates activities, and
 * resolves the right resources everywhere (including cold-process receivers on
 * Android 13+). "system" clears the override and follows the device language.
 */
object LocaleManager {

    /** Language tags offered in the picker; "system" is the follow-device option. */
    val SUPPORTED = listOf("system", "en", "te", "kn", "sa", "hi")

    /** The currently applied tag, or "system" if none is set. */
    fun current(): String {
        val locales = AppCompatDelegate.getApplicationLocales()
        return if (locales.isEmpty) "system" else locales.toLanguageTags().substringBefore(',')
    }

    fun apply(tag: String) {
        AppCompatDelegate.setApplicationLocales(
            if (tag == "system") LocaleListCompat.getEmptyLocaleList()
            else LocaleListCompat.forLanguageTags(tag)
        )
    }
}
