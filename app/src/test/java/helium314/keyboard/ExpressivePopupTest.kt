// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import helium314.keyboard.keyboard.ExpressivePopup
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.PopupKeysKeyboardView
import helium314.keyboard.keyboard.Spring
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xhdpi", shadows = [ShadowInputMethodManager2::class, ShadowProximityInfo::class])
class ExpressivePopupTest {
    private lateinit var ime: LatinIME
    private lateinit var view: ViewGroup

    @BeforeTest fun setUp() {
        ime = Robolectric.setupService(LatinIME::class.java)
        ime.prefs().edit(true) { clear() }
        ime.mHandler.onStartInput(EditorInfo().apply { inputType = 1; packageName = "test" }, false)
        org.robolectric.util.ReflectionHelpers.setField(android.inputmethodservice.InputMethodService::class.java, ime, "mInputEditorInfo", EditorInfo().apply { inputType = 1; packageName = "test" })
        createView()
    }

    private fun createView() {
        view = ime.onCreateInputView() as ViewGroup
        ime.setInputView(view)
        // isShown requires being attached to a window
        (view.parent as? ViewGroup)?.removeView(view)
        val activity = Robolectric.buildActivity(android.app.Activity::class.java)
        activity.get().setTheme(android.R.style.Theme_Material_NoActionBar)
        activity.setup().get().setContentView(view)
        KeyboardSwitcher.getInstance().reloadKeyboard()
        layout()
    }

    @AfterTest fun tearDown() = ime.prefs().edit(true) { clear() }

    private val switcher get() = KeyboardSwitcher.getInstance()

    private fun layout() {
        waitFor(400)
        view.measure(MeasureSpec.makeMeasureSpec(786, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(1600, MeasureSpec.EXACTLY))
        view.layout(0, 0, 786, 1600)
    }

    private fun waitFor(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)

    private fun touch(action: Int, x: Float, y: Float) {
        val time = SystemClock.uptimeMillis()
        switcher.mainKeyboardView.dispatchTouchEvent(MotionEvent.obtain(time, time, action, x, y, 0))
    }

    private fun findPopup(root: View = view.rootView): PopupKeysKeyboardView? = when (root) {
        is PopupKeysKeyboardView -> root
        is ViewGroup -> (0..<root.childCount).firstNotNullOfOrNull { findPopup(root.getChildAt(it)) }
        else -> null
    }

    private fun hold(isKey: (Key) -> Boolean): PopupKeysKeyboardView {
        val key = switcher.keyboard!!.sortedKeys.first(isKey)
        touch(MotionEvent.ACTION_DOWN, key.x + key.width / 2f, key.y + key.height / 2f)
        waitFor(1000)
        layout()
        return assertNotNull(findPopup())
    }

    private fun releaseOutside() {
        touch(MotionEvent.ACTION_MOVE, 300f, -400f)
        touch(MotionEvent.ACTION_UP, 300f, -400f)
    }

    private val comma = { key: Key -> key.code == ','.code }
    private val period = { key: Key -> key.code == '.'.code }
    private val enter = { key: Key -> key.hasActionKeyBackground() }

    /** position of the [key] in the main keyboard view */
    private fun PopupKeysKeyboardView.centerOf(key: Key): Pair<Float, Float> {
        // the inverse of what is used for touches
        val x = key.x + key.width / 2 - translateX(0)
        val y = key.y + key.height / 2 - translateY(0)
        return x + paddingLeft.toFloat() to y + paddingTop.toFloat()
    }

    @Test fun `popup of comma, period and enter is completely shown inside the keyboard`() {
        for (isKey in listOf(comma, period, enter)) {
            val popup = hold(isKey)
            assertEquals(1f, popup.scaleX)
            assertEquals(1f, popup.scaleY)
            assertEquals(1f, popup.alpha)
            assertTrue(popup.containerView.x >= 0)
            assertTrue(popup.containerView.x + popup.width <= 786)
            releaseOutside()
            waitFor(500)
            assertNull(findPopup())
        }
    }

    @Test fun `icons have enough space for a finger`() {
        for (isKey in listOf(comma, enter)) {
            val popup = hold(isKey)
            for (key in popup.keyboard!!.sortedKeys) {
                assertFalse(key.isSpacer)
                assertTrue(key.width >= 96, "width ${key.width}") // 48 dp
                assertTrue(key.height >= 96, "height ${key.height}")
            }
            releaseOutside()
            waitFor(500)
        }
    }

    @Test fun `sliding to a tool and releasing opens it`() {
        val popup = hold(comma)
        val key = popup.keyboard!!.sortedKeys.first { it.code == KeyCode.EMOJI }
        val (x, y) = popup.centerOf(key)
        touch(MotionEvent.ACTION_MOVE, x, y)
        touch(MotionEvent.ACTION_UP, x, y)
        waitFor(500)
        assertTrue(switcher.isShowingEmojiPalettes)
        assertNull(findPopup())
    }

    @Test fun `highlight follows the finger and gets round again`() {
        val popup = hold(comma)
        val expressive = org.robolectric.util.ReflectionHelpers.getField<ExpressivePopup>(popup, "mExpressive")
        val keys = popup.keyboard!!.sortedKeys
        for (key in keys + keys.reversed()) {
            val (x, y) = popup.centerOf(key)
            touch(MotionEvent.ACTION_MOVE, x, y)
            waitFor(800)
            val highlight = expressive.currentHighlight()
            assertEquals(key.x + key.width / 2f + popup.paddingLeft, highlight.centerX(), 2f)
            assertEquals(key.y + key.height / 2f + popup.paddingTop, highlight.centerY(), 2f)
            assertEquals(highlight.width(), highlight.height(), 12f)
        }
        releaseOutside()
        assertFalse(switcher.isShowingEmojiPalettes)
    }

    @Test fun `tools can be selected while the popup still grows`() {
        val comma = switcher.keyboard!!.sortedKeys.first(comma)
        touch(MotionEvent.ACTION_DOWN, comma.x + comma.width / 2f, comma.y + comma.height / 2f)
        var popup: PopupKeysKeyboardView? = null
        for (i in 0..100) {
            popup = findPopup()
            if (popup != null) break
            waitFor(10)
        }
        val key = popup!!.keyboard!!.sortedKeys.first { it.code == KeyCode.EMOJI }
        val (x, y) = popup.centerOf(key)
        touch(MotionEvent.ACTION_MOVE, x, y)
        touch(MotionEvent.ACTION_UP, x, y)
        waitFor(500)
        assertTrue(switcher.isShowingEmojiPalettes)
    }

    @Test fun `other styles keep their popup`() {
        ime.prefs().edit(true) { putString(Settings.PREF_THEME_STYLE, KeyboardTheme.STYLE_MATERIAL) }
        Settings.getInstance().loadSettings(ime)
        createView()
        assertFalse(ExpressivePopup.isExpressive())
        for (isKey in listOf(comma, period, enter)) {
            val popup = hold(isKey)
            assertEquals(0f, popup.elevation)
            assertEquals(1f, popup.scaleX)
            releaseOutside()
            waitFor(500)
            assertNull(findPopup())
        }
    }

    @Test fun `text on the highlight is readable`() {
        val colors = Settings.getValues().mColors
        val background = colors.get(ColorType.ACTION_KEY_BACKGROUND) or 0xFF000000.toInt()
        assertTrue(ColorUtils.calculateContrast(ExpressivePopup.contrastingColor(background), background) >= 4.5)
        for (color in listOf(0xFF485D92, 0xFFB1C5FF, 0xFF777777, 0xFFFFFFFF, 0xFF000000, 0xFFFF0000).map { it.toInt() })
            assertTrue(ColorUtils.calculateContrast(ExpressivePopup.contrastingColor(color), color) >= 4.5, Integer.toHexString(color))
    }

    @Test fun `spring overshoots and stops at the target`() {
        val spring = Spring(0f, 800f, 0.65f)
        spring.target = 100f
        var max = 0f
        var steps = 0
        while (spring.step(0.016f, 0.5f)) {
            max = maxOf(max, spring.value)
            assertTrue(++steps < 60)
        }
        assertEquals(100f, spring.value)
        assertTrue(max > 101f && max < 115f, "max $max")
    }
}
