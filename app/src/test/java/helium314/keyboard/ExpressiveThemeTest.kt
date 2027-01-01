// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.ContextThemeWrapper
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.ExpressiveColors
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExpressiveThemeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    // preferences are cached statically, so they survive between tests
    @BeforeTest @AfterTest fun clearPrefs() = context.prefs().edit { clear() }

    @Test fun isDefault() {
        assertEquals(R.style.KeyboardTheme_Expressive_Border, KeyboardTheme.getKeyboardTheme(context).mStyleId)
        assertIs<ExpressiveColors>(KeyboardTheme.getColorsForCurrentTheme(context))
        assertEquals(KeyboardTheme.STYLE_EXPRESSIVE, Defaults.PREF_ICON_STYLE(context.prefs()))
    }

    @Test fun keyShapeChangesCorners() {
        fun radii(shape: String?): List<Float> {
            context.prefs().edit { if (shape == null) remove(Settings.PREF_KEY_SHAPE) else putString(Settings.PREF_KEY_SHAPE, shape) }
            val themed = ContextThemeWrapper(context, KeyboardTheme.getKeyboardTheme(context).mStyleId)
            KeyboardTheme.applyKeyShape(themed)
            return listOf(R.drawable.key_expressive_normal, R.drawable.key_expressive_functional, R.drawable.key_expressive_accented)
                .map { (ContextCompat.getDrawable(themed, it) as GradientDrawable).cornerRadius / context.resources.displayMetrics.density }
        }
        assertEquals(listOf(14f, 500f, 500f), radii(null))
        assertEquals(listOf(14f, 500f, 500f), radii(KeyboardTheme.KEY_SHAPE_ROUND))
        assertEquals(listOf(8f, 8f, 8f), radii(KeyboardTheme.KEY_SHAPE_SOFT))
        assertEquals(listOf(2f, 2f, 2f), radii(KeyboardTheme.KEY_SHAPE_SQUARE))
        assertEquals(listOf(6f, 6f, 500f), radii(KeyboardTheme.KEY_SHAPE_MIXED))
    }

    @Test fun keyBordersCanBeDisabled() {
        context.prefs().edit { putBoolean(Settings.PREF_THEME_KEY_BORDERS, false) }
        assertEquals(R.style.KeyboardTheme_Expressive, KeyboardTheme.getKeyboardTheme(context).mStyleId)
    }

    @Test fun otherStylesAreStillAvailable() {
        context.prefs().edit { putString(Settings.PREF_THEME_STYLE, KeyboardTheme.STYLE_ROUNDED) }
        assertEquals(R.style.KeyboardTheme_Rounded_Base_Border, KeyboardTheme.getKeyboardTheme(context).mStyleId)
        assertFalse(KeyboardTheme.getColorsForCurrentTheme(context) is ExpressiveColors)
    }

    @Test @Config(sdk = [30]) fun worksWithoutSystemPalette() {
        assertEquals(KeyboardTheme.THEME_LIGHT, Defaults.PREF_THEME_COLORS)
        assertEquals(KeyboardTheme.THEME_DARK, Defaults.PREF_THEME_COLORS_NIGHT)
        assertEquals(KeyboardTheme.STYLE_EXPRESSIVE, KeyboardTheme.getColorsForCurrentTheme(context).themeStyle)
    }

    @Test fun colorsAreReadable() {
        listOf("+notnight", "+night").forEach { mode ->
            RuntimeEnvironment.setQualifiers(mode)
            for (contrast in listOf(false, true)) {
                val colors = ExpressiveColors(context, true, null, contrast)
                fun checkContrast(foreground: ColorType, background: ColorType, minimum: Double) {
                    val contrast = ColorUtils.calculateContrast(colors.get(foreground), colors.get(background))
                    assertTrue(contrast >= minimum, "$mode: $foreground on $background is $contrast")
                }
                checkContrast(ColorType.KEY_TEXT, ColorType.KEY_BACKGROUND, 7.0)
                checkContrast(ColorType.FUNCTIONAL_KEY_TEXT, ColorType.FUNCTIONAL_KEY_BACKGROUND, if (contrast) 4.5 else 7.0)
                checkContrast(ColorType.KEY_HINT_TEXT, ColorType.KEY_BACKGROUND, 4.5)
                checkContrast(ColorType.ACTION_KEY_ICON, ColorType.ACTION_KEY_BACKGROUND, 4.5)
            }
        }
    }

    @Test fun contrastNeedsKeyBorders() {
        assertNotNull(ExpressiveColors(context, true, null, true).functionalKeyForeground)
        assertNull(ExpressiveColors(context, false, null, true).functionalKeyForeground)
        assertNull(ExpressiveColors(context, true).functionalKeyForeground)
    }

    @Test fun noticesNightMode() {
        RuntimeEnvironment.setQualifiers("+notnight")
        val colors = ExpressiveColors(context, true)
        assertFalse(colors.haveColorsChanged(context))
        RuntimeEnvironment.setQualifiers("+night")
        assertTrue(colors.haveColorsChanged(context))
    }
}
