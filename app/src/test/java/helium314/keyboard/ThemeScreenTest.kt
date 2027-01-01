// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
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
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsWithoutKey
import helium314.keyboard.settings.preferences.PreviewIcons
import helium314.keyboard.settings.screens.ThemeScreen
import helium314.keyboard.settings.screens.themeSettings
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h4000dp-notnight")
class ThemeScreenTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = context.prefs()
    private lateinit var activity: SettingsActivity

    @BeforeTest fun setUp() = prefs.edit(true) { clear() }

    private var controller: ActivityController<SettingsActivity>? = null

    @AfterTest fun tearDown() {
        controller?.close()
        idle()
    }

    private fun open() {
        controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        activity = controller!!.get()
        activity.setContent { Theme { ThemeScreen { } } }
        idle()
    }

    private fun idle() = repeat(20) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        // positions are updated when drawing
        val view = controller?.get()?.window?.peekDecorView()?.takeIf { it.width > 0 } ?: return@repeat
        view.draw(Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)))
    }

    private fun roots(view: View): List<RootForTest> = when {
        view is RootForTest -> listOf(view)
        view is ViewGroup -> (0 until view.childCount).flatMap { roots(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun nodes(): List<SemanticsNode> {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap { all(it) }
        return roots(activity.window.decorView).flatMap { all(it.semanticsOwner.rootSemanticsNode) }
    }

    private fun find(text: String, last: Boolean = false) = nodes().run { if (last) reversed() else this }.firstOrNull { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null
                && node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
                // the typing animation has the same name, but is not a picture
                && (!last || node.config.getOrNull(SemanticsProperties.Selected) != null)
    }

    /** some names exist for key style and icon style, [last] is for the latter */
    private fun tap(text: String, last: Boolean = false) {
        val node = assertNotNull(find(text, last), "$text not found")
        assertTrue(node.size.height >= 48 * context.resources.displayMetrics.density, "$text is too small")
        node.config[SemanticsActions.OnClick].action!!()
        idle()
    }

    private fun isSelected(text: String, last: Boolean = false) = find(text, last)!!.config.getOrNull(SemanticsProperties.Selected)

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
        assertEquals(true, isSelected("Round"))
        tap("Square")
        assertEquals(KeyboardTheme.KEY_SHAPE_SQUARE, prefs.getString(Settings.PREF_KEY_SHAPE, null))
        assertEquals(KeyboardTheme.STYLE_EXPRESSIVE, prefs.getString(Settings.PREF_THEME_STYLE, null))
        assertEquals(true, isSelected("Square"))
        assertEquals(false, isSelected("Round"))
    }

    @Test fun tapSelectsIconStyle() {
        open()
        assertEquals(true, isSelected("Expressive", true))
        tap("Holo", true)
        assertEquals(KeyboardTheme.STYLE_HOLO, prefs.getString(Settings.PREF_ICON_STYLE, null))
        assertEquals(KeyboardTheme.STYLE_EXPRESSIVE, prefs.getString(Settings.PREF_THEME_STYLE, KeyboardTheme.STYLE_EXPRESSIVE))
        assertEquals(true, isSelected("Holo", true))
        assertEquals(false, isSelected("Holo"))
    }

    @Test fun tapSelectsKeyboardStyle() {
        prefs.edit(true) { putString(Settings.PREF_KEY_SHAPE, KeyboardTheme.KEY_SHAPE_MIXED) }
        open()
        tap("Holo")
        assertEquals(KeyboardTheme.STYLE_HOLO, prefs.getString(Settings.PREF_THEME_STYLE, null))
        assertFalse(prefs.contains(Settings.PREF_ICON_STYLE))
        // only one of both groups is selected, but the shape is not forgotten
        assertEquals(true, isSelected("Holo"))
        assertEquals(false, isSelected("Mixed"))
        assertEquals(KeyboardTheme.KEY_SHAPE_MIXED, prefs.getString(Settings.PREF_KEY_SHAPE, null))
        tap("Holo White")
        assertEquals(KeyboardTheme.THEME_HOLO_WHITE, prefs.getString(Settings.PREF_THEME_COLORS, null))
        tap("Mixed")
        assertEquals(KeyboardTheme.STYLE_EXPRESSIVE, prefs.getString(Settings.PREF_THEME_STYLE, null))
        assertFalse(prefs.contains(Settings.PREF_THEME_COLORS)) // holo white isn't available any more
        assertEquals(true, isSelected("Mixed"))
        assertEquals(false, isSelected("Holo"))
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

    /** the preview must not scroll away, and must leave most of the space for the settings */
    private fun checkPreviewStaysVisible(maxTop: Float, minWidth: Float) {
        open()
        val scroll = nodes().filter { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }.maxBy { it.size.height }
        fun isScrolling(node: SemanticsNode?): Boolean = node != null && (node.id == scroll.id || isScrolling(node.parent))
        assertTrue(isScrolling(find("Key borders")))
        assertTrue(isScrolling(find("Ocean")))
        val preview = nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "preview" }
        assertFalse(isScrolling(preview))
        assertFalse(isScrolling(find("Dark mode")))
        val view = activity.window.decorView
        assertTrue(preview.boundsInRoot.height > 0 && preview.boundsInRoot.bottom <= view.height)
        assertFalse(preview.boundsInRoot.overlaps(scroll.boundsInRoot))
        assertTrue(scroll.boundsInRoot.top <= maxTop * view.height, "${scroll.boundsInRoot}")
        assertTrue(scroll.boundsInRoot.width >= minWidth * view.width, "${scroll.boundsInRoot}")
        tap("Dark mode")
        assertEquals(true, isSelected("Dark mode"))
    }

    @Test @Config(qualifiers = "w393dp-h851dp-notnight")
    fun previewStaysVisible() = checkPreviewStaysVisible(0.4f, 1f)

    @Test @Config(qualifiers = "w851dp-h393dp-land-notnight")
    fun previewStaysVisibleInLandscape() = checkPreviewStaysVisible(0.25f, 0.6f)

    @Test fun previewUsesSelectedIcons() {
        fun icon() = shadowOf(PreviewIcons(context).delete).createdFromResId
        prefs.edit(true) { putString(Settings.PREF_ICON_STYLE, KeyboardTheme.STYLE_HOLO) }
        assertEquals(R.drawable.sym_keyboard_delete_holo, icon())
        prefs.edit(true) { putString(Settings.PREF_ICON_STYLE, KeyboardTheme.STYLE_ROUNDED) }
        assertEquals(R.drawable.sym_keyboard_delete_rounded, icon())
        assertFalse(PreviewIcons(context).isShifted)
        prefs.edit(true) { putBoolean(Settings.PREF_ACCENT_SHIFTED_ICON, true) }
        assertTrue(PreviewIcons(context).isShifted)
    }

    /** these were in the appearance screen before */
    @Test fun noSettingIsLost() {
        open()
        val shown = themeSettings(KeyboardTheme.STYLE_EXPRESSIVE)
        listOf(
            Settings.PREF_CONTRAST_FUNCTIONAL_KEYS, Settings.PREF_TYPING_ANIMATION,
            Settings.PREF_ACCENT_SHIFTED_ICON, Settings.PREF_CUSTOM_ICON_NAMES, Settings.PREF_THEME_KEY_BORDERS,
            Settings.PREF_THEME_DAY_NIGHT, Settings.PREF_NAVBAR_COLOR,
            SettingsWithoutKey.BACKGROUND_IMAGE, SettingsWithoutKey.BACKGROUND_IMAGE_LANDSCAPE
        ).forEach {
            assertTrue(it in shown, it)
            assertNotNull(SettingsActivity.settingsContainer[it], it)
        }
        // replaced by pictures, but can still be found by searching
        listOf(Settings.PREF_THEME_COLORS, Settings.PREF_THEME_COLORS_NIGHT, Settings.PREF_KEY_SHAPE, Settings.PREF_ICON_STYLE,
            Settings.PREF_THEME_STYLE).forEach {
            val setting = assertNotNull(SettingsActivity.settingsContainer[it], it)
            assertTrue(setting in SettingsActivity.settingsContainer.filter(setting.title), it)
        }
    }
}
