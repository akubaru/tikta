// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.app.Activity
import android.content.Context
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import androidx.core.content.edit
import androidx.core.view.isVisible
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.ToolbarEditor
import helium314.keyboard.keyboard.getEditableToolbarKeys
import helium314.keyboard.keyboard.getToolsPanelKeys
import helium314.keyboard.keyboard.toolbarPrefWithKeys
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.suggestions.SuggestionStripView
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.defaultToolbarPref
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers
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
@Config(qualifiers = "w393dp-h851dp-xhdpi")
class ToolbarEditorTest {
    private lateinit var ime: LatinIME
    private lateinit var view: ViewGroup
    private val strip get() = view.findViewById<SuggestionStripView>(R.id.suggestion_strip_view)
    private val editor get() = view.findViewById<ToolbarEditor>(R.id.toolbar_editor)
    // there is no voice input when running tests, so the key is not shown in the editor
    private val toolbarKeys get() = getEnabledToolbarKeys(ime.prefs()) - ToolbarKey.VOICE

    @BeforeTest fun setUp() {
        ime = Robolectric.setupService(LatinIME::class.java)
        ime.prefs().edit(true) { clear() }
        val editorInfo = EditorInfo().apply { inputType = 1; packageName = "test" }
        ReflectionHelpers.setField(InputMethodService::class.java, ime, "mInputEditorInfo", editorInfo) // usually done by the system
        ime.mHandler.onStartInput(editorInfo, false)
        view = ime.onCreateInputView() as ViewGroup
        ime.setInputView(view)
        (view.parent as? ViewGroup)?.removeView(view)
        val activity = Robolectric.buildActivity(Activity::class.java)
        activity.get().setTheme(android.R.style.Theme_Material_NoActionBar)
        activity.setup().get().setContentView(view)
        KeyboardSwitcher.getInstance().reloadKeyboard()
        strip.setToolbarVisibility(true)
        layout()
    }

    @AfterTest fun cleanUp() = ime.prefs().edit(true) { clear() }

    private fun layout() = repeat(3) {
        ShadowLooper.idleMainLooper()
        view.measure(MeasureSpec.makeMeasureSpec(786, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(900, MeasureSpec.EXACTLY))
        view.layout(0, 0, 786, 900)
    }

    private fun openEditor() {
        view.findViewById<View>(R.id.suggestions_strip_toolbar_key).performClick()
        layout()
        val edit = ArrayList<View>()
        view.findViewById<View>(R.id.tools_panel)
            .findViewsWithText(edit, ime.getString(R.string.edit_toolbar), View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
        edit.single().performClick()
        layout()
    }

    private fun shownKey(key: ToolbarKey): View {
        val found = ArrayList<View>()
        fun search(v: View) {
            if (!v.isVisible) return
            if (v.tag == key) found.add(v)
            if (v is ViewGroup) for (i in 0..<v.childCount) search(v.getChildAt(i))
        }
        search(editor)
        return found.single()
    }

    private fun center(v: View): Pair<Float, Float> {
        val a = IntArray(2); val b = IntArray(2)
        v.getLocationInWindow(a); editor.getLocationInWindow(b)
        return a[0] - b[0] + v.width / 2f to a[1] - b[1] + v.height / 2f
    }

    private fun touch(action: Int, pos: Pair<Float, Float>) {
        val time = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(time, time, action, pos.first, pos.second, 0)
        editor.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun drag(key: ToolbarKey, to: Pair<Float, Float>) {
        val from = center(shownKey(key))
        touch(MotionEvent.ACTION_DOWN, from)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS) // long press
        touch(MotionEvent.ACTION_MOVE, from.first + 3 to from.second + 3)
        touch(MotionEvent.ACTION_MOVE, to)
        touch(MotionEvent.ACTION_UP, to)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS) // ghost moves to its place
        layout()
    }

    @Test fun dragBetweenToolbarAndTools() {
        openEditor()
        assertNull(view.findViewById(R.id.tools_panel))
        val default = toolbarKeys
        val second = center(shownKey(default[1]))
        val grid = center(shownKey(ToolbarKey.SETTINGS))

        drag(ToolbarKey.ONE_HANDED, second) // into the toolbar
        val added = default.toMutableList().apply { add(1, ToolbarKey.ONE_HANDED) }
        assertEquals(added, toolbarKeys)

        drag(ToolbarKey.CLIPBOARD, grid) // out of the toolbar
        added.remove(ToolbarKey.CLIPBOARD)
        assertEquals(added, toolbarKeys)

        drag(added.first(), center(shownKey(added.last()))) // sort
        added.add(added.removeAt(0))
        assertEquals(added, toolbarKeys)

        // done: toolbar is updated, and tools are shown again
        view.findViewById<View>(R.id.toolbar_editor_done).performClick()
        layout()
        assertNull(editor)
        assertNotNull(view.findViewById<View>(R.id.tools_panel))
        val toolbar = view.findViewById<ViewGroup>(R.id.toolbar)
        assertEquals(added, (0..<toolbar.childCount).map { toolbar.getChildAt(it).tag } - ToolbarKey.VOICE)
    }

    @Test fun dragInToolsPanel() {
        openEditor()
        val toolbar = toolbarKeys
        val panel = getToolsPanelKeys(ime.prefs())
        drag(panel[0], center(shownKey(panel[3]))) // sort
        val expected = panel.toMutableList().apply { add(3, removeAt(0)) }
        assertEquals(expected, getToolsPanelKeys(ime.prefs()))

        // place in tools panel is chosen when removing from toolbar
        drag(ToolbarKey.EMOJI, center(shownKey(expected[2])))
        expected.add(2, ToolbarKey.EMOJI)
        assertEquals(expected, getToolsPanelKeys(ime.prefs()))
        assertEquals(toolbar - ToolbarKey.EMOJI, toolbarKeys)

        // hide a tool, and show another one
        val scroll = view.findViewById<ScrollView>(R.id.toolbar_editor_tools)
        val lastTool = center(shownKey(expected.last()))
        scroll.scrollTo(0, (lastTool.second - editor.height / 2f).toInt())
        layout()
        drag(expected.last(), center(shownKey(ToolbarKey.SELECT_WORD)))
        val hidden = expected.removeAt(expected.lastIndex)
        assertEquals(expected, getToolsPanelKeys(ime.prefs()))
        drag(ToolbarKey.LEFT, center(shownKey(expected.last())))
        expected.add(expected.lastIndex, ToolbarKey.LEFT)
        assertEquals(expected, getToolsPanelKeys(ime.prefs()))
        assertFalse(hidden in toolbarKeys)

        // the panel uses the new order
        view.findViewById<View>(R.id.toolbar_editor_done).performClick()
        layout()
        assertNotNull(view.findViewById<View>(R.id.tools_panel).findViewWithTag<View>(expected.first()))
        assertEquals(expected, getToolsPanelKeys(ime.prefs()))
    }

    @Test fun tapDoesNothing() {
        openEditor()
        val toolbar = toolbarKeys
        shownKey(ToolbarKey.SETTINGS).performClick()
        shownKey(ToolbarKey.UNDO).performClick()
        assertEquals(toolbar, toolbarKeys)
    }

    @Test fun tapWithScreenReaderAndReset() {
        val accessibilityManager = ime.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        shadowOf(accessibilityManager).setTouchExplorationEnabled(true)
        openEditor()
        val panel = getToolsPanelKeys(ime.prefs())
        val default = toolbarKeys
        shownKey(ToolbarKey.LEFT).performClick()
        assertEquals(default + ToolbarKey.LEFT, toolbarKeys)
        shownKey(ToolbarKey.UNDO).performClick()
        assertEquals(default + ToolbarKey.LEFT - ToolbarKey.UNDO, toolbarKeys)
        for (key in toolbarKeys) shownKey(key).performClick()
        assertEquals(emptyList(), toolbarKeys)
        assertEquals(listOf(ToolbarKey.VOICE), getEnabledToolbarKeys(ime.prefs())) // not lost
        view.findViewById<View>(R.id.toolbar_editor_reset).performClick()
        assertEquals(default, toolbarKeys)
        assertFalse(ime.prefs().contains(Settings.PREF_TOOLBAR_KEYS))
        assertEquals(panel, getToolsPanelKeys(ime.prefs()))
    }

    @Test fun framesDoNotScroll() {
        openEditor()
        fun check(v: View) {
            if (v is ScrollView || v is HorizontalScrollView) {
                assertNull(v.background)
                assertNull((v as FrameLayout).foreground)
            }
            if (v is ViewGroup) for (i in 0..<v.childCount) check(v.getChildAt(i))
        }
        check(editor)
    }

    @Test fun toolsWhileTyping() {
        val button = view.findViewById<View>(R.id.suggestions_strip_toolbar_key)
        val toolbar = view.findViewById<View>(R.id.toolbar_container)
        val words = arrayListOf("satu", "dua").mapTo(ArrayList()) {
            SuggestedWordInfo(it, "", 10, SuggestedWordInfo.KIND_CORRECTION, Dictionary.DICTIONARY_USER_TYPED, 0, 0)
        }
        strip.setSuggestions(SuggestedWords(words, null, words[0], true, false, false, SuggestedWords.INPUT_STYLE_TYPING, 0), false)
        strip.setToolbarVisibility(false)
        layout()

        // one tap shows the tools, and closing them returns to the suggestions
        openEditor()
        view.findViewById<View>(R.id.toolbar_editor_done).performClick()
        layout()
        assertNotNull(view.findViewById<View>(R.id.tools_panel))
        assertTrue(toolbar.isVisible)
        button.performClick()
        layout()
        assertNull(view.findViewById(R.id.tools_panel))
        assertFalse(toolbar.isVisible)
        assertTrue(view.findViewById<View>(R.id.suggestions_strip).isVisible)

        // when opened from the toolbar, closing returns to the toolbar
        strip.setToolbarVisibility(true)
        repeat(2) { button.performClick() }
        assertTrue(toolbar.isVisible)
    }

    @Test fun clipboardIsNotCoveredByTools() {
        view.findViewById<View>(R.id.suggestions_strip_toolbar_key).performClick()
        layout()
        assertNotNull(view.findViewById<View>(R.id.tools_panel))
        view.findViewById<View>(R.id.toolbar).findViewWithTag<View>(ToolbarKey.CLIPBOARD).performClick()
        layout()
        assertNull(view.findViewById(R.id.tools_panel))
        assertTrue(view.findViewById<View>(R.id.clipboard_history_view).isVisible)
    }

    @Test fun openedFromSettings() {
        val switcher = KeyboardSwitcher.getInstance()
        switcher.showToolbarEditorIfRequested(ime.packageName)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        assertNull(editor)
        switcher.requestToolbarEditor()
        switcher.showToolbarEditorIfRequested("other.app")
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        assertNull(editor)
        switcher.showToolbarEditorIfRequested(ime.packageName)
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        assertNotNull(editor)
        view.findViewById<View>(R.id.toolbar_editor_done).performClick()
        assertNull(editor)
        assertNull(view.findViewById(R.id.tools_panel))
    }

    @Test fun settingKeepsAllKeys() {
        val editable = getEditableToolbarKeys(false)
        val current = "$defaultToolbarPref|BACKGROUND_GATHERING:true".replace("BACKGROUND_GATHERING:false|", "")
        val new = toolbarPrefWithKeys(current, listOf(ToolbarKey.LEFT, ToolbarKey.UNDO), editable)
        assertTrue(new.startsWith("LEFT:true|UNDO:true|"))
        assertTrue("BACKGROUND_GATHERING:true" in new.split("|")) // not editable, so not changed
        assertEquals(current.split("|").map { it.substringBefore(":") }.toSet(), new.split("|").map { it.substringBefore(":") }.toSet())
        assertEquals(new.split("|").size, new.split("|").distinctBy { it.substringBefore(":") }.size)
        // everything that could be selected in the old dialog
        assertEquals(ToolbarKey.entries.toSet() - ToolbarKey.CLOSE_HISTORY, getEditableToolbarKeys(true).toSet())
    }
}
