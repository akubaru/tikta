// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.content.edit
import androidx.core.view.isVisible
import helium314.keyboard.keyboard.FloatingBounds
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.defaultFloatingWidth
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLooper
import java.time.Duration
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
class FloatingKeyboardTest {
    private val limits = FloatingBounds.Limits(1000f, 2000f, 200f, 400f, 900f, 200f, 1000f)
    private val bounds = FloatingBounds(100f, 1000f, 700f, 500f)

    private lateinit var ime: LatinIME
    private lateinit var view: ViewGroup
    private val parent get() = view.parent as ViewGroup
    private val lp get() = view.layoutParams as ViewGroup.MarginLayoutParams
    private val bar get() = view.findViewById<View>(R.id.float_handle_container)

    @BeforeTest fun setUp() {
        ime = Robolectric.setupService(LatinIME::class.java)
        ime.prefs().edit(true) { clear() }
        ime.mHandler.onStartInput(EditorInfo().apply { inputType = 1; packageName = "test" }, false)
        view = ime.onCreateInputView() as ViewGroup
        ime.setInputView(view)
        (view.parent as? ViewGroup)?.removeView(view)
        val activity = Robolectric.buildActivity(android.app.Activity::class.java)
        activity.get().setTheme(android.R.style.Theme_Material_NoActionBar)
        activity.setup().get().setContentView(view)
        KeyboardSwitcher.getInstance().reloadKeyboard()
        idle()
    }

    @AfterTest fun tearDown() = ime.prefs().edit(true) { clear() }

    private fun idle() = repeat(3) { ShadowLooper.idleMainLooper() }

    private fun toggleFloating() {
        ime.mKeyboardActionListener.onCodeInput(KeyCode.TOGGLE_FLOATING_WINDOW, -1, -1, false)
        idle()
    }

    private fun touch(target: View, action: Int, x: Float, y: Float) {
        target.dispatchTouchEvent(MotionEvent.obtain(0, 0, action, x, y, 0))
        idle()
    }

    /** the view moves with the finger, so the coordinates are only useful as raw coordinates */
    private fun dragBar(vararg dy: Float) {
        val x = bar.width / 2f
        touch(bar, MotionEvent.ACTION_DOWN, x, 20f)
        dy.forEach { touch(bar, MotionEvent.ACTION_MOVE, x, 20f + it) }
    }

    @Test fun resizeKeepsOppositeCorner() {
        val a = bounds.resize(left = false, top = false, 50f, 60f, limits)
        assertEquals(FloatingBounds(100f, 1000f, 750f, 560f), a)
        val b = bounds.resize(left = true, top = true, 50f, 60f, limits)
        assertEquals(FloatingBounds(150f, 1060f, 650f, 440f), b)
        for (left in listOf(true, false)) for (top in listOf(true, false)) for (d in listOf(-5000f, 5000f)) {
            val c = bounds.resize(left, top, d, d, limits)
            assertTrue(c.width in 400f..900f && c.height in 200f..1000f)
            assertTrue(c.x >= 0 && c.x + c.width <= 1000 && c.y >= 0 && c.y + c.height + 200 <= 2000)
            if (left) assertEquals(800f, c.x + c.width) else assertEquals(100f, c.x)
            if (top) assertEquals(1500f, c.y + c.height) else assertEquals(1000f, c.y)
        }
    }

    @Test fun moveStaysOnScreen() {
        assertEquals(FloatingBounds(0f, 0f, 700f, 500f), bounds.move(-5000f, -5000f, 40f, limits))
        assertEquals(FloatingBounds(300f, 1260f, 700f, 500f), bounds.move(5000f, 5000f, 40f, limits))
    }

    @Test fun floatingAndBack() {
        assertFalse(bar.isVisible)
        toggleFloating()
        assertTrue(bar.isVisible)
        assertEquals(defaultFloatingWidth(ime), view.width)
        assertEquals(0, view.findViewById<View>(R.id.keyboard_view).paddingBottom)
        toggleFloating()
        assertFalse(bar.isVisible)
        assertEquals(parent.width, view.width)
        assertTrue(view.findViewById<View>(R.id.keyboard_view).fitsSystemWindows)
        // animation is finished
        val frame = view.findViewById<View>(R.id.main_keyboard_frame)
        assertEquals(listOf(1f, 1f, 0f, 0f), listOf(frame.scaleX, frame.scaleY, frame.translationX, frame.translationY))
    }

    @Test fun tapShowsCornersAndDragChangesSize() {
        toggleFloating()
        bar.performClick()
        idle()
        val corners = assertNotNull(parent.findViewById<View>(R.id.floating_corner_view))
        assertTrue(view.findViewById<View>(R.id.floating_reset).isVisible)
        val width = view.width
        val left = view.left
        val bottom = view.bottom
        // touches that are not at a corner go to the keyboard
        assertFalse(corners.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, view.left + 200f, view.top + 200f, 0)))
        val x = view.right.toFloat()
        val y = view.top.toFloat()
        val height = Settings.getValues().mFloatingHeight
        touch(corners, MotionEvent.ACTION_DOWN, x, y)
        touch(corners, MotionEvent.ACTION_MOVE, x - 50, y - 40)
        touch(corners, MotionEvent.ACTION_MOVE, x - 100, y - 60)
        touch(corners, MotionEvent.ACTION_UP, x - 100, y - 60)
        assertEquals(width - 100, view.width)
        assertEquals(height + 60, Settings.getValues().mFloatingHeight)
        assertEquals(left, view.left)
        assertEquals(bottom.toFloat(), view.bottom.toFloat(), 3f)

        view.findViewById<View>(R.id.floating_reset).performClick()
        idle()
        assertEquals(width, view.width)
        bar.performClick()
        idle()
        assertNull(parent.findViewById(R.id.floating_corner_view))
        assertFalse(view.findViewById<View>(R.id.floating_reset).isVisible)
    }

    @Test fun draggingMovesKeyboard() {
        toggleFloating()
        val top = lp.topMargin
        dragBar(-50f, -200f)
        assertNotNull(parent.findViewById(R.id.floating_dock_view))
        touch(bar, MotionEvent.ACTION_UP, bar.width / 2f, -180f)
        assertNull(parent.findViewById(R.id.floating_dock_view))
        assertTrue(Settings.getValues().mIsFloatingKeyboard)
        assertTrue(lp.topMargin < top - 100)
    }

    @Test fun draggingToBottomSwitchesToNormalKeyboard() {
        toggleFloating()
        val top = lp.topMargin
        dragBar(50f, 1000f)
        touch(bar, MotionEvent.ACTION_UP, bar.width / 2f, 1020f)
        assertFalse(Settings.getValues().mIsFloatingKeyboard)
        assertFalse(bar.isVisible)
        assertNull(parent.findViewById(R.id.floating_dock_view))
        // previous position is used the next time
        toggleFloating()
        assertEquals(top, lp.topMargin)
    }

    @Test fun dockingStartsAtOldPosition() {
        toggleFloating()
        val old = view.left to view.width
        val frame = view.findViewById<View>(R.id.main_keyboard_frame)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(15))
        try {
            ime.mKeyboardActionListener.onCodeInput(KeyCode.TOGGLE_FLOATING_WINDOW, -1, -1, false)
            val widths = mutableListOf<Float>()
            repeat(30) {
                ShadowLooper.idleMainLooper(15, TimeUnit.MILLISECONDS)
                if (view.width == parent.width) widths.add(frame.width * frame.scaleX)
            }
            assertEquals(old.second.toFloat(), widths.first(), parent.width * 0.05f)
            assertTrue(widths.any { it > old.second * 1.05f && it < parent.width * 0.98f })
            assertEquals(parent.width.toFloat(), widths.last())
            assertEquals(widths.sorted(), widths)
        } finally {
            ShadowChoreographer.setPaused(false)
        }
    }

    @Test fun oneHandedModeIsAnimatedToFinalPosition() {
        val keyboard = view.findViewById<View>(R.id.keyboard_view)
        ime.mKeyboardActionListener.onCodeInput(KeyCode.TOGGLE_ONE_HANDED_MODE, -1, -1, false)
        idle()
        assertTrue(Settings.getValues().mOneHandedModeEnabled)
        assertTrue(keyboard.width < view.width)
        assertEquals(1f, keyboard.scaleX)
        assertEquals(1f, view.findViewById<View>(R.id.btn_stop_one_handed_mode).alpha)
        ime.mKeyboardActionListener.onCodeInput(KeyCode.SWITCH_ONE_HANDED_MODE, -1, -1, false)
        idle()
        assertEquals(0f, keyboard.translationX)
        assertEquals(view.width, keyboard.right)
    }
}
