// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.content.edit
import androidx.core.view.isVisible
import helium314.keyboard.keyboard.KeyboardSize
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.SplitGap
import helium314.keyboard.keyboard.getToolsPanelKeys
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.suggestions.SuggestionStripView
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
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
class KeyboardResizeTest {
    private val limits = KeyboardSize.Limits(defaultHeight = 1000f, paddingFraction = 0.05f, fullWidth = 1000f, availableHeight = 2000f)
    private val size = KeyboardSize(1000f, 50f, 860f)

    private lateinit var ime: LatinIME
    private lateinit var view: ViewGroup

    @BeforeTest fun setUp() {
        ime = Robolectric.setupService(LatinIME::class.java)
        ime.prefs().edit(true) { clear() }
        ime.mHandler.onStartInput(EditorInfo().apply { inputType = 1; packageName = "test" }, false)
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

    private companion object { const val NAVIGATION_BAR = 60 }

    @AfterTest fun tearDown() = ime.prefs().edit(true) { clear() }

    private fun layout() {
        ShadowLooper.idleMainLooper()
        // like on a device with navigation bar
        view.findViewById<View>(R.id.keyboard_view).setPadding(0, 0, 0, NAVIGATION_BAR)
        view.measure(MeasureSpec.makeMeasureSpec(786, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(1600, MeasureSpec.EXACTLY))
        view.layout(0, 0, 786, 1600)
    }

    private fun drag(view: View, vararg points: Pair<Float, Float>) {
        points.forEachIndexed { i, (x, y) ->
            view.dispatchTouchEvent(MotionEvent.obtain(0, i * 20L, if (i == 0) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_MOVE, x, y, 0))
        }
        view.dispatchTouchEvent(MotionEvent.obtain(0, 500, MotionEvent.ACTION_UP, points.last().first, points.last().second, 0))
    }

    @Test fun dragTopChangesHeight() {
        assertEquals(1.2f, size.dragTop(-200f, limits).heightScale(limits))
        assertEquals(0.5f, size.dragTop(5000f, limits).heightScale(limits))
        assertEquals(1.5f, size.dragTop(-5000f, limits).heightScale(limits))
        assertEquals(1.2f, size.dragTop(-5000f, limits.copy(availableHeight = 1200f)).heightScale(limits))
    }

    @Test fun dragBottomKeepsHeight() {
        val new = size.dragBottom(-50f, limits)
        assertEquals(1000f, new.height)
        assertEquals(2f, new.paddingScale(limits), 0.001f)
        assertEquals(0f, size.dragBottom(500f, limits).paddingScale(limits))
        assertEquals(5f, size.dragBottom(-5000f, limits).paddingScale(limits), 0.001f)
    }

    @Test fun moveKeepsKeySize() {
        listOf(-5000f, -30f, 20f, 5000f).forEach {
            val new = size.move(it, limits)
            assertEquals(950f, new.height - new.bottomPadding, 0.01f)
            assertTrue(new.paddingScale(limits) in 0f..5f)
        }
    }

    @Test fun oneHandedWidth() {
        assertEquals(1f, size.oneHandedScale(limits, 0.86f), 0.001f)
        assertEquals(650f, size.dragSide(-900f, limits).width)
        assertEquals(880f, size.dragSide(900f, limits).width)
    }

    @Test fun resizeFrameStoresAndResetsSize() {
        val switcher = KeyboardSwitcher.getInstance()
        val oldHeight = switcher.mainKeyboardView.height
        switcher.startResizing()
        layout()
        val frame = assertNotNull(view.findViewById<View>(R.id.keyboard_resize_view))
        val top = (view.height - oldHeight - switcher.stripContainer.height + 10).toFloat()
        drag(frame, 390f to top, 390f to top - 40, 390f to top - 82)
        layout()
        assertTrue(Settings.getValues().mKeyboardHeightScale > 1.15f)
        assertEquals(82f, (switcher.mainKeyboardView.height - oldHeight).toFloat(), 3f)

        (frame as ViewGroup).getChildAt(0).performClick()
        layout()
        assertEquals(1f, Settings.getValues().mKeyboardHeightScale)
        assertEquals(oldHeight, switcher.mainKeyboardView.height)
        switcher.closeOverlays()
        assertNull(view.findViewById(R.id.keyboard_resize_view))
    }

    @Test fun resizeOneHandedKeyboard() {
        val switcher = KeyboardSwitcher.getInstance()
        switcher.setOneHandedModeEnabled(true, false)
        layout()
        val oldWidth = switcher.mainKeyboardView.width
        assertEquals(786 - oldWidth, switcher.stripContainer.paddingRight)
        switcher.startResizing()
        layout()
        val frame = view.findViewById<View>(R.id.keyboard_resize_view)
        val y = (view.height - switcher.mainKeyboardView.height / 2).toFloat()
        drag(frame, oldWidth - 10f to y, oldWidth - 80f to y)
        layout()
        assertEquals(oldWidth - 70f, switcher.mainKeyboardView.width.toFloat(), 3f)
        assertEquals(Gravity.LEFT, Settings.getValues().mOneHandedModeGravity)
        // dragging the center to the other side
        val move = (frame as ViewGroup).getChildAt(1)
        drag(frame, move.x + 20 to move.y + 20, 500f to move.y + 20, 700f to move.y + 20)
        layout()
        assertEquals(Gravity.RIGHT, Settings.getValues().mOneHandedModeGravity)
        assertEquals(786 - switcher.mainKeyboardView.width, switcher.stripContainer.paddingLeft)
        assertEquals(786, switcher.mainKeyboardView.right)
    }

    @Test fun dragSplitGap() {
        val gap = SplitGap(0.4f, 0.7f, 0.25f)
        val new = gap.drag(true, 0.05f, 0.25f)
        assertEquals(0.35f, new.left, 0.001f)
        assertTrue(new.right > gap.right)
        val back = new.drag(true, -0.05f, 0.25f)
        assertEquals(gap.left, back.left, 0.001f)
        assertEquals(gap.right, back.right, 0.001f)
        assertEquals(0.75f, gap.drag(false, 0.05f, 0.25f).right, 0.001f)
        assertEquals(0.5f, gap.drag(false, 5f, 0.25f).spacer, 0.001f)
        assertEquals(0.125f, gap.drag(false, -5f, 0.25f).spacer, 0.001f)
    }

    @Test fun resizeSplitKeyboard() {
        val switcher = KeyboardSwitcher.getInstance()
        switcher.toggleSplitKeyboardMode()
        layout()
        fun gap() = assertNotNull(SplitGap.find(switcher.keyboard!!, Settings.getValues().mSplitKeyboardSpacerRelativeWidth))
        val old = gap()
        val oldHeight = switcher.mainKeyboardView.height
        switcher.startResizing()
        layout()
        val frame = view.findViewById<View>(R.id.keyboard_resize_view) as ViewGroup
        val y = view.height - switcher.mainKeyboardView.height / 2f
        val x = old.left * 786 - 20
        drag(frame, x to y, x - 10 to y, x - 25 to y)
        layout()
        assertEquals(old.left * 786 - 25, gap().left * 786, 4f)
        assertTrue(gap().right > old.right)
        assertEquals(oldHeight, switcher.mainKeyboardView.height)
        // the setting is used, so it is part of the backup and can be changed in settings
        assertTrue(ime.prefs().all.keys.any { it.startsWith(Settings.PREF_SPLIT_SPACER_SCALE_PREFIX) })

        frame.getChildAt(0).performClick()
        layout()
        assertEquals(old.left, gap().left, 0.01f)
        // no handles for the gap if there is none
        switcher.closeOverlays()
        switcher.toggleSplitKeyboardMode()
        layout()
        assertNull(SplitGap.find(switcher.keyboard!!, Settings.getValues().mSplitKeyboardSpacerRelativeWidth))
    }

    @Test fun toolsPanelContainsToolsMissingInToolbar() {
        val prefs = ime.prefs()
        val toolbar = getEnabledToolbarKeys(prefs)
        val panel = getToolsPanelKeys(prefs)
        assertTrue(toolbar.none { it in panel })
        assertTrue(ToolbarKey.entries.toSet().containsAll(panel))
        assertTrue(listOf(ToolbarKey.SETTINGS, ToolbarKey.ONE_HANDED, ToolbarKey.RESIZE).all { it in panel })
    }

    @Test fun toolsPanelOpensAndCloses() {
        val strip = view.findViewById<SuggestionStripView>(R.id.suggestion_strip_view)
        val button = view.findViewById<View>(R.id.suggestions_strip_toolbar_key)
        strip.setToolbarVisibility(true)
        button.performClick()
        assertNotNull(view.findViewById(R.id.tools_panel))
        layout()
        // tool closes the panel and is executed
        assertNotNull(view.findViewById<View>(R.id.tools_panel).findViewWithTag<View>(ToolbarKey.RESIZE)).performClick()
        assertNull(view.findViewById(R.id.tools_panel))
        assertNotNull(view.findViewById(R.id.keyboard_resize_view))
        KeyboardSwitcher.getInstance().closeOverlays()

        button.performClick()
        button.performClick()
        assertNull(view.findViewById(R.id.tools_panel))
        assertTrue(view.findViewById<View>(R.id.toolbar_container).isVisible)
        // typing shows suggestions instead
        button.performClick()
        strip.setToolbarVisibility(false)
        assertNull(view.findViewById(R.id.tools_panel))
        assertFalse(view.findViewById<View>(R.id.toolbar_container).isVisible)
        // one tap is enough, even if the toolbar is not visible
        button.performClick()
        assertTrue(view.findViewById<View>(R.id.toolbar_container).isVisible)
        assertNotNull(view.findViewById(R.id.tools_panel))
    }
}
