// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.content.edit
import helium314.keyboard.keyboard.KeyPressAnimation
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.internal.ExpressiveGestureTrail
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.keyboard.internal.GestureTrailsDrawingPreview
import org.robolectric.util.ReflectionHelpers
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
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
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // for measuring text
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xhdpi", shadows = [ShadowInputMethodManager2::class, ShadowProximityInfo::class])
class ExpressiveGestureTrailTest {
    private lateinit var ime: LatinIME
    private lateinit var view: ViewGroup

    @BeforeTest fun setUp() {
        ime = Robolectric.setupService(LatinIME::class.java)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(15))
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

    @AfterTest fun tearDown() {
        touch(MotionEvent.ACTION_CANCEL, 0f, 0f)
        ShadowChoreographer.setPaused(false)
        ime.prefs().edit(true) { clear() }
    }

    private val switcher get() = KeyboardSwitcher.getInstance()

    private fun layout() {
        waitFor(400)
        view.measure(MeasureSpec.makeMeasureSpec(786, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(1600, MeasureSpec.EXACTLY))
        view.layout(0, 0, 786, 1600)
    }

    // in frames, because time does not pass while the trail waits for the finger otherwise
    private fun waitFor(ms: Long) = repeat((ms / 15).toInt().coerceAtLeast(1)) { ShadowLooper.idleMainLooper(15, TimeUnit.MILLISECONDS) }

    private fun touch(action: Int, x: Float, y: Float) {
        val time = SystemClock.uptimeMillis()
        switcher.mainKeyboardView.dispatchTouchEvent(MotionEvent.obtain(time, time, action, x, y, 0))
    }

    private val trail get() = ReflectionHelpers.getField<GestureTrailsDrawingPreview>(switcher.mainKeyboardView, "mGestureTrailsDrawingPreview")
    private val strokes get() = ReflectionHelpers.getField<List<*>>(trail, "strokes").size
    private val running get() = ReflectionHelpers.getField<Boolean>(trail, "running")
    private val normalTrails get() = ReflectionHelpers.getField<android.util.SparseArray<*>>(trail, "mGestureTrails").size()

    private fun setStyle(style: String, animation: String) {
        ime.prefs().edit(true) {
            putString(Settings.PREF_THEME_STYLE, style)
            putString(Settings.PREF_TYPING_ANIMATION, animation)
        }
        Settings.getInstance().loadSettings(ime)
        createView()
    }

    private fun glide() {
        switcher.mainKeyboardView.setGestureHandlingEnabledByUser(true, true, false)
        switcher.mainKeyboardView.setMainDictionaryAvailability(true)
        touch(MotionEvent.ACTION_DOWN, 100f, 150f)
        repeat(25) {
            waitFor(15)
            touch(MotionEvent.ACTION_MOVE, 100f + it * 20, 150f + it * 4)
        }
    }

    private fun draw(): Bitmap {
        val bitmap = Bitmap.createBitmap(786, 600, Bitmap.Config.ARGB_8888)
        trail.drawPreview(Canvas(bitmap))
        return bitmap
    }

    private fun Bitmap.height(x: Int) = (0 until height).count { Color.alpha(getPixel(x, it)) > 120 }

    @Test fun `trail is wider near the finger and has a head`() {
        glide()
        assertTrue(trail is ExpressiveGestureTrail)
        assertEquals(1, strokes)
        waitFor(300)
        val bitmap = draw()
        val head = bitmap.height(580)
        val middle = bitmap.height(480)
        val end = bitmap.height(200)
        assertTrue(head > middle && middle > end && end > 0, "$head $middle $end")
    }

    @Test fun `trail has no gaps`() {
        glide()
        val bitmap = draw()
        for (x in 200..580) assertTrue(bitmap.height(x) > 0, "nothing at $x")
    }

    @Test fun `head stays while the finger is held, and everything is gone after lifting it`() {
        glide()
        waitFor(3000)
        assertEquals(1, strokes)
        draw().let {
            assertTrue(it.height(580) > 0)
            assertEquals(0, it.height(300))
        }
        touch(MotionEvent.ACTION_UP, 580f, 246f)
        waitFor(3000)
        assertEquals(0, strokes)
        assertFalse(running)
        assertEquals(0, draw().let { bitmap -> (0 until 786).sumOf { bitmap.height(it) } })
    }

    @Test fun `tapping a key shows no trail`() {
        switcher.mainKeyboardView.setGestureHandlingEnabledByUser(true, true, false)
        switcher.mainKeyboardView.setMainDictionaryAvailability(true)
        touch(MotionEvent.ACTION_DOWN, 100f, 150f)
        waitFor(50)
        touch(MotionEvent.ACTION_UP, 100f, 150f)
        assertEquals(0, strokes)
    }

    @Test fun `next word can start while the old trail is visible`() {
        glide()
        touch(MotionEvent.ACTION_UP, 580f, 246f)
        glide()
        assertEquals(2, strokes)
        touch(MotionEvent.ACTION_UP, 580f, 246f)
        waitFor(3000)
        assertEquals(0, strokes)
    }

    @Test fun `no trail if disabled`() {
        switcher.mainKeyboardView.setGestureHandlingEnabledByUser(true, false, false)
        switcher.mainKeyboardView.setMainDictionaryAvailability(true)
        touch(MotionEvent.ACTION_DOWN, 100f, 150f)
        repeat(25) { waitFor(15); touch(MotionEvent.ACTION_MOVE, 100f + it * 20, 150f) }
        assertEquals(0, strokes)
    }

    @Test fun `simple animation uses the normal trail`() {
        setStyle(KeyboardTheme.STYLE_EXPRESSIVE, KeyPressAnimation.SIMPLE)
        glide()
        assertEquals(0, strokes)
        assertEquals(1, normalTrails)
    }

    @Test fun `other styles use the normal trail`() {
        setStyle(KeyboardTheme.STYLE_MATERIAL, KeyPressAnimation.EXPRESSIVE)
        glide()
        assertFalse(trail is ExpressiveGestureTrail)
        assertEquals(1, normalTrails)
    }
}
