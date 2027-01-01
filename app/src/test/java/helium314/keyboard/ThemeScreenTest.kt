// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.screens.ThemeScreen
import helium314.keyboard.settings.screens.themeSettings
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h4000dp-notnight")
class ThemeScreenTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = context.prefs()
    private lateinit var activity: SettingsActivity

    @BeforeTest fun setUp() = prefs.edit(true) { clear() }

    private fun open() {
        activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        activity.setContent { Theme { ThemeScreen { } } }
        idle()
    }

    private fun idle() = repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }

    private fun roots(view: View): List<RootForTest> = when {
        view is RootForTest -> listOf(view)
        view is ViewGroup -> (0 until view.childCount).flatMap { roots(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun nodes(): List<SemanticsNode> {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap { all(it) }
        return roots(activity.window.decorView).flatMap { all(it.semanticsOwner.rootSemanticsNode) }
    }

    private fun find(text: String) = nodes().firstOrNull { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null
                && node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }

    private fun tap(text: String) {
        val node = assertNotNull(find(text), "$text not found")
        assertTrue(node.size.height >= 48 * context.resources.displayMetrics.density, "$text is too small")
        node.config[SemanticsActions.OnClick].action!!()
        idle()
    }

    private fun isSelected(text: String) = find(text)!!.config.getOrNull(SemanticsProperties.Selected)

    @Test fun tapSelectsColors() {
        open()
        tap("Ocean")
        assertEquals("ocean", prefs.getString(Settings.PREF_THEME_COLORS, null))
        assertFalse(prefs.contains(Settings.PREF_THEME_COLORS_NIGHT))
        assertEquals(true, isSelected("Ocean"))
        assertEquals(false, isSelected("Pink"))
    }

    @Test fun darkModeHasOwnColors() {
        open()
        tap("Dark mode")
        tap("Violette")
        assertEquals("violette", prefs.getString(Settings.PREF_THEME_COLORS_NIGHT, null))
        assertFalse(prefs.contains(Settings.PREF_THEME_COLORS))
        assertEquals(null, find("Pink")) // only offered for light mode
        tap("Light mode")
        assertEquals(false, isSelected("Violette"))
    }

    @Test fun noModeSelectionWithoutDayNight() {
        prefs.edit(true) { putBoolean(Settings.PREF_THEME_DAY_NIGHT, false) }
        open()
        assertEquals(null, find("Dark mode"))
        tap("Black")
        assertEquals("black", prefs.getString(Settings.PREF_THEME_COLORS, null))
    }

    @Test fun tapSelectsKeyShape() {
        open()
        tap("Square")
        assertEquals(KeyboardTheme.KEY_SHAPE_SQUARE, prefs.getString(Settings.PREF_KEY_SHAPE, null))
        assertEquals(true, isSelected("Square"))
    }

    @Test fun keyShapeOnlyForExpressive() {
        prefs.edit(true) { putString(Settings.PREF_THEME_STYLE, KeyboardTheme.STYLE_MATERIAL) }
        open()
        assertEquals(null, find("Square"))
    }

    @Test fun showsUserThemes() {
        prefs.edit(true) {
            putInt(Settings.PREF_USER_MORE_COLORS_PREFIX + "mine", 0)
            putString(Settings.PREF_THEME_COLORS, "mine")
        }
        open()
        assertEquals(true, isSelected("mine"))
        assertNotNull(find("Edit “mine”"))
        tap("Sand")
        assertEquals(null, find("Edit “mine”"))
        assertNotNull(find("mine"))
    }

    @Test fun showsAllThemes() {
        open()
        KeyboardTheme.getAvailableDefaultColors(prefs, false).forEach {
            val id = context.resources.getIdentifier("theme_name_$it", "string", context.packageName)
            assertNotNull(find(context.getString(id)), it)
        }
    }

    @Test fun previewColorsDifferFromCurrentTheme() {
        prefs.edit(true) { putString(Settings.PREF_THEME_COLORS, "pink") }
        val colors = KeyboardTheme.getPreviewColors("ocean", context, false)
        assertNotEquals(KeyboardTheme.getColorsForCurrentTheme(context).get(ColorType.MAIN_BACKGROUND), colors.get(ColorType.MAIN_BACKGROUND))
    }

    /** these were in the appearance screen before */
    @Test fun noSettingIsLost() {
        open()
        val shown = themeSettings(KeyboardTheme.STYLE_EXPRESSIVE)
        listOf(
            Settings.PREF_THEME_STYLE, Settings.PREF_CONTRAST_FUNCTIONAL_KEYS, Settings.PREF_ICON_STYLE,
            Settings.PREF_ACCENT_SHIFTED_ICON, Settings.PREF_CUSTOM_ICON_NAMES, Settings.PREF_THEME_KEY_BORDERS,
            Settings.PREF_THEME_DAY_NIGHT, Settings.PREF_NAVBAR_COLOR,
            SettingsWithoutKey.BACKGROUND_IMAGE, SettingsWithoutKey.BACKGROUND_IMAGE_LANDSCAPE
        ).forEach {
            assertTrue(it in shown, it)
            assertNotNull(SettingsActivity.settingsContainer[it], it)
        }
        // replaced by pictures, but can still be found by searching
        listOf(Settings.PREF_THEME_COLORS, Settings.PREF_THEME_COLORS_NIGHT, Settings.PREF_KEY_SHAPE).forEach {
            val setting = assertNotNull(SettingsActivity.settingsContainer[it], it)
            assertTrue(setting in SettingsActivity.settingsContainer.filter(setting.title), it)
        }
    }
}
