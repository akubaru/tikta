// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.DictionaryFacilitatorImpl
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.Constants.Subtype.ExtraValue
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.settings.SettingsSubtype
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParser
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class SpellCheckerLanguagesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @BeforeTest fun setUp() = SubtypeSettings.init(context)

    @AfterTest fun tearDown() = context.prefs().edit(true) { clear() }

    @Test fun `Indonesian is supported`() {
        val locales = mutableListOf<Locale>()
        val parser = context.resources.getXml(R.xml.spellchecker)
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "subtype")
                locales.add(parser.getAttributeValue("http://schemas.android.com/apk/res/android", "subtypeLocale").constructLocale())
        }
        assertTrue(Locale.forLanguageTag("id") in locales)
        assertEquals(locales.distinct(), locales)
    }

    @Test fun `main language comes first`() {
        val tags = listOf("id", "en", "en-US", "de")
        for (main in tags) {
            for (secondary in tags - main) {
                val locale = Locale.forLanguageTag(main)
                val subtype = SettingsSubtype(locale, "${ExtraValue.SECONDARY_LOCALES}=$secondary").toAdditionalSubtype()
                SubtypeSettings.setSelectedSubtype(context.prefs(), subtype)
                SubtypeSettings.addEnabledSubtype(context.prefs(), subtype)
                val used = DictionaryFacilitatorImpl.getUsedLocales(locale, context).toList()
                assertEquals(locale, used.first())
                assertTrue(Locale.forLanguageTag(secondary) in used, "$main $secondary $used")
            }
        }
    }
}
