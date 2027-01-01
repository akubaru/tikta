// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import helium314.keyboard.keyboard.KeyPressAnimation
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLooper
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // for measuring text
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xhdpi", shadows = [ShadowInputMethodManager2::class, ShadowProximityInfo::class])
class ExpressiveToastTest {
    private lateinit var ime: LatinIME
    private lateinit var toast: TextView
    private lateinit var keyboard: View
    private val switcher get() = KeyboardSwitcher.getInstance()

    private fun setUp(style: String = KeyboardTheme.STYLE_EXPRESSIVE, animation: String = KeyPressAnimation.EXPRESSIVE) {
        ime = Robolectric.setupService(LatinIME::class.java)
        ime.prefs().edit(true) {
            clear()
            putString(Settings.PREF_THEME_STYLE, style)
            putString(Settings.PREF_TYPING_ANIMATION, animation)
        }
        Settings.getInstance().loadSettings(ime)
        val view = ime.onCreateInputView() as ViewGroup
        ime.setInputView(view)
        (view.parent as? ViewGroup)?.removeView(view)
        val activity = Robolectric.buildActivity(android.app.Activity::class.java)
        activity.get().setTheme(android.R.style.Theme_Material_NoActionBar)
        activity.setup().get().setContentView(view)
        KeyboardSwitcher.getInstance().reloadKeyboard()
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(15))
        toast = view.findViewById(R.id.fakeToast)
        keyboard = view.findViewById(R.id.main_keyboard_frame)
        idle(400)
    }

    @AfterTest fun tearDown() {
        ShadowChoreographer.setPaused(false)
        ime.prefs().edit(true) { clear() }
    }

    private fun idle(ms: Int) = repeat(ms / 15) { ShadowLooper.idleMainLooper(15, TimeUnit.MILLISECONDS) }

    private fun centerX(view: View) = view.x + view.width / 2f
    private fun centerY(view: View) = view.y + view.height / 2f

    @Test fun `message is on the keyboard and disappears`() {
        setUp()
        switcher.showToast("copied", true)
        idle(600)
        assertTrue(toast.isShown)
        assertEquals("copied", toast.text.toString())
        assertEquals(1f, toast.alpha)
        assertEquals(1f, toast.scaleX)
        assertEquals(centerX(keyboard), centerX(toast), 1f)
        assertEquals(centerY(keyboard), centerY(toast), 1f)
        idle(1800)
        assertFalse(toast.isShown)
    }

    @Test fun `new message replaces the old one and gets the full time`() {
        setUp()
        switcher.showToast("first", true)
        idle(1900)
        switcher.showToast("second", true)
        assertEquals("second", toast.text.toString())
        idle(1800)
        assertTrue(toast.isShown)
        assertEquals(1f, toast.alpha)
        idle(600)
        assertFalse(toast.isShown)
    }

    @Test fun `message while the old one is disappearing stays visible`() {
        setUp()
        switcher.showToast("first", true)
        idle(2070)
        switcher.showToast("second", true)
        idle(900)
        assertTrue(toast.isShown)
        assertEquals(1f, toast.alpha)
    }

    @Test fun `long message fits and text is readable`() {
        setUp()
        switcher.showToast("a long message ".repeat(12), false)
        idle(600)
        assertTrue(toast.x >= keyboard.x && toast.x + toast.width <= keyboard.x + keyboard.width)
        assertTrue(toast.lineCount > 1)
        val background = (toast.background as GradientDrawable).color!!.defaultColor
        assertTrue(ColorUtils.calculateContrast(toast.currentTextColor, background) >= 4.5)
    }

    @Test fun `message does not block keys`() {
        setUp()
        switcher.showToast("copied", true)
        idle(600)
        assertFalse(toast.isClickable || toast.isLongClickable || toast.isFocusable)
    }

    @Test fun `other styles keep their message`() {
        setUp(style = KeyboardTheme.STYLE_MATERIAL)
        switcher.showToast("first", true)
        switcher.showToast("second", true)
        assertEquals("first", toast.text.toString())
        assertFalse(toast.background is GradientDrawable && toast.compoundDrawables[0] == null)
        idle(2600)
        assertFalse(toast.isShown)
    }
}
