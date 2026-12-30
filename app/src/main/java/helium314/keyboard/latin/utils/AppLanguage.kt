// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.Context
import android.content.res.Configuration
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import java.util.Locale

/**
 *  Language of the settings, independent of the system language and of the languages used for typing.
 *  Does not affect the keyboard itself, because the configuration locale is used for selecting subtypes and dictionaries.
 */
object AppLanguage {
    const val SYSTEM = "system"
    const val ENGLISH = "en"
    const val INDONESIAN = "id"

    fun get(context: Context): String =
        context.prefs().getString(Settings.PREF_APP_LANGUAGE, Defaults.PREF_APP_LANGUAGE)!!

    /** configuration that only contains the locale, or null if the system language should be used */
    fun getOverrideConfiguration(context: Context): Configuration? {
        val locale = when (get(context)) {
            ENGLISH -> Locale.US
            INDONESIAN -> Locale.forLanguageTag(INDONESIAN)
            else -> return null
        }
        return Configuration().apply {
            fontScale = 0f // undefined, otherwise the font size set by the user would be replaced
            setLocale(locale)
        }
    }

    fun wrap(context: Context): Context =
        getOverrideConfiguration(context)?.let { context.createConfigurationContext(it) } ?: context
}
