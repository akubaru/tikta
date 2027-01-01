// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.content.edit
import helium314.keyboard.keyboard.KeyPressAnimation
import helium314.keyboard.keyboard.internal.KeyPreviewView
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import org.robolectric.util.ReflectionHelpers
import helium314.keyboard.keyboard.Key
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
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xhdpi", shadows = [ShadowInputMethodManager2::class, ShadowProximityInfo::class])
class KeyPressAnimationTest {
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

    private val keyboardView get() = switcher.mainKeyboardView
    private val animation get() = ReflectionHelpers.getField<KeyPressAnimation?>(keyboardView, "mKeyPressAnimation")
    private fun key(code: Int) = switcher.keyboard!!.sortedKeys.first { it.code == code }
    private fun touch(action: Int, key: Key) = touch(action, key.x + key.width / 2f, key.y + key.height / 2f)
    private fun letter() = switcher.keyboard!!.sortedKeys.first { it.code.toChar().lowercaseChar() == 'g' }

    private fun findPreviews(root: View = view.rootView): List<KeyPreviewView> = when (root) {
        is KeyPreviewView -> listOf(root).filter { it.visibility == View.VISIBLE }
        is ViewGroup -> (0..<root.childCount).flatMap { findPreviews(root.getChildAt(it)) }
        else -> emptyList()
    }

    @Test fun `pressed key changes smoothly and gets back to normal`() {
        val key = letter()
        assertEquals(1f, animation!!.getScale(key))
        touch(MotionEvent.ACTION_DOWN, key)
        val first = animation!!.getScale(key)
        assertTrue(first < 1f) // visible without waiting
        waitFor(250)
        val pressed = animation!!.getScale(key)
        assertTrue(pressed < first)
        touch(MotionEvent.ACTION_UP, key)
        waitFor(1000)
        assertEquals(1f, animation!!.getScale(letter()))
        assertTrue(ReflectionHelpers.getField<Map<*, *>>(animation, "presses").isEmpty())
        assertFalse(ReflectionHelpers.getField(animation, "running"))
    }

    @Test fun `drawing does not change the shared background`() {
        val key = letter()
        touch(MotionEvent.ACTION_DOWN, key)
        val background = ReflectionHelpers.getField<Drawable>(keyboardView, "mKeyBackground")
        fun radius(pressed: Boolean): Float {
            key.setBackgroundState(background, pressed)
            return (background.current as GradientDrawable).cornerRadius
        }
        val before = radius(false) to radius(true)
        var count = 0
        val drawnRadius = mutableSetOf<Float>()
        assertTrue(animation!!.drawBackground(key, background) {
            count++
            drawnRadius.add((background.current as GradientDrawable).cornerRadius)
        })
        assertEquals(2, count)
        assertEquals(1, drawnRadius.size)
        assertFalse(drawnRadius.single() in before.toList())
        assertEquals(before, radius(false) to radius(true))
        assertEquals(255, background.alpha)
        touch(MotionEvent.ACTION_UP, key)
    }

    @Test fun `fast typing leaves nothing behind`() {
        repeat(3) {
            for (char in "hello") {
                val key = switcher.keyboard!!.sortedKeys.first { it.code.toChar().lowercaseChar() == char }
                touch(MotionEvent.ACTION_DOWN, key)
                waitFor(30)
                touch(MotionEvent.ACTION_UP, key)
                waitFor(20)
            }
        }
        waitFor(1000)
        assertTrue(ReflectionHelpers.getField<Map<*, *>>(animation, "presses").isEmpty())
        assertEquals(emptyList(), findPreviews())
    }

    @Test fun `letter preview grows to its full size and is removed`() {
        ime.prefs().edit(true) { putBoolean(Settings.PREF_POPUP_ON, true) }
        Settings.getInstance().loadSettings(ime)
        createView()
        val key = letter()
        touch(MotionEvent.ACTION_DOWN, key)
        waitFor(250)
        val previews = findPreviews()
        if (keyboardView.isHardwareAccelerated) assertEquals(1, previews.size)
        for (preview in previews) {
            assertEquals(1f, preview.scaleX, 0.01f)
            assertEquals(1f, preview.alpha)
        }
        touch(MotionEvent.ACTION_UP, key)
        waitFor(500)
        if (keyboardView.isHardwareAccelerated) assertEquals(emptyList(), findPreviews())
    }

    @Test fun `no animation in other styles or if disabled`() {
        ReflectionHelpers.callStaticMethod<Unit>(android.animation.ValueAnimator::class.java, "setDurationScale", ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType, 0f))
        touch(MotionEvent.ACTION_DOWN, letter())
        assertEquals(1f, animation!!.getScale(letter()))
        touch(MotionEvent.ACTION_UP, letter())
        ReflectionHelpers.callStaticMethod<Unit>(android.animation.ValueAnimator::class.java, "setDurationScale", ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType, 1f))
        ime.prefs().edit(true) { putString(Settings.PREF_THEME_STYLE, KeyboardTheme.STYLE_MATERIAL) }
        Settings.getInstance().loadSettings(ime)
        createView()
        assertNull(animation)
    }

    @Test fun `simple animation changes immediately and can be switched without new keyboard`() {
        ime.prefs().edit(true) { putString(Settings.PREF_TYPING_ANIMATION, KeyPressAnimation.SIMPLE); putBoolean(Settings.PREF_POPUP_ON, true) }
        Settings.getInstance().loadSettings(ime)
        createView()
        touch(MotionEvent.ACTION_DOWN, letter())
        assertEquals(1f, animation!!.getScale(letter()))
        for (preview in findPreviews()) assertEquals(1f, preview.scaleX)
        touch(MotionEvent.ACTION_UP, letter())
        waitFor(500)
        ime.prefs().edit(true) { putString(Settings.PREF_TYPING_ANIMATION, KeyPressAnimation.EXPRESSIVE) }
        Settings.getInstance().loadSettings(ime)
        touch(MotionEvent.ACTION_DOWN, letter())
        assertTrue(animation!!.getScale(letter()) < 1f)
        touch(MotionEvent.ACTION_UP, letter())
    }
}
