// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import androidx.core.content.edit
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsActivity
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TryKeyboardTest {
    private val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()

    @AfterTest fun reset() = activity.prefs().edit(true) { clear() }

    @Test fun usingEmojiViewDoesNotRestartInput() {
        val before = activity.keyboardSettingChanged.value
        activity.prefs().edit(true) {
            putInt(Settings.PREF_LAST_SHOWN_EMOJI_CATEGORY_ID, 3)
            putInt(Settings.PREF_LAST_SHOWN_EMOJI_CATEGORY_PAGE_ID, 2)
            putString(Settings.PREF_RECENT_EMOJIS, "[]")
        }
        ShadowLooper.idleMainLooper()
        assertEquals(before, activity.keyboardSettingChanged.value)
    }

    @Test fun changingAppearanceRestartsInput() {
        val before = activity.keyboardSettingChanged.value
        activity.prefs().edit(true) { putString(Settings.PREF_KEY_SHAPE, KeyboardTheme.KEY_SHAPE_MIXED) }
        ShadowLooper.idleMainLooper()
        assertEquals(before + 1, activity.keyboardSettingChanged.value)
    }
}
