// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.app.Application
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.compat.locale
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.AppLanguage
import helium314.keyboard.latin.utils.SubtypeLocaleUtils
import helium314.keyboard.latin.utils.SubtypeLocaleUtils.displayName
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsActivity
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "de")
class AppLanguageTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    // preferences and language names are stored statically, so they survive between tests
    @BeforeTest @AfterTest fun reset() {
        context.prefs().edit(true) { clear() }
        SubtypeLocaleUtils.updateLanguage(AppLanguage.wrap(context))
    }

    private fun title(language: String?): String {
        context.prefs().edit(true) { if (language == null) remove(Settings.PREF_APP_LANGUAGE) else putString(Settings.PREF_APP_LANGUAGE, language) }
        return Robolectric.buildActivity(SettingsActivity::class.java).setup().get().getString(R.string.settings_screen_appearance)
    }

    @Test fun usesSelectedLanguage() {
        assertEquals("Appearance", title(null))
        assertEquals("Appearance", title(AppLanguage.ENGLISH))
        assertEquals("Penampilan", title(AppLanguage.INDONESIAN))
        assertEquals(context.getString(R.string.settings_screen_appearance), title(AppLanguage.SYSTEM))
    }

    @Test fun doesNotAffectKeyboardOrFontSize() {
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        assertEquals("en", activity.resources.configuration.locale().language)
        assertEquals("de", context.resources.configuration.locale().language)
        assertEquals("de", SubtypeSettings.getSystemLocales().first().language)
        assertEquals(context.resources.configuration.fontScale, activity.resources.configuration.fontScale)
    }

    @Test fun changesWhileOpen() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val subtype = SubtypeSettings.getResourceSubtypesForLocale("ja".constructLocale()).firstOrNull()
            ?: SubtypeSettings.getResourceSubtypesForLocale("fr".constructLocale()).first()
        val before = subtype.displayName()
        context.prefs().edit(true) { putString(Settings.PREF_APP_LANGUAGE, AppLanguage.INDONESIAN) }
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals("Penampilan", controller.get().getString(R.string.settings_screen_appearance))
        assert(before != subtype.displayName()) { "name is still $before" }
    }
}
