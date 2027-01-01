// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.content.edit
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.PopupKeysKeyboardView
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.PopupTools
import helium314.keyboard.latin.utils.PopupTools.toPref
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
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xhdpi", shadows = [ShadowInputMethodManager2::class, ShadowProximityInfo::class])
class PopupToolsTest {
    private lateinit var ime: LatinIME
    private lateinit var view: ViewGroup
    private val editorInfo = EditorInfo().apply { inputType = 1; packageName = "test" }

    @BeforeTest fun setUp() {
        ime = Robolectric.setupService(LatinIME::class.java)
        ime.prefs().edit(true) { clear() }
        ime.mHandler.onStartInput(editorInfo, false)
        org.robolectric.util.ReflectionHelpers.setField(android.inputmethodservice.InputMethodService::class.java, ime, "mInputEditorInfo", editorInfo)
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
    private val enter = { key: Key -> key.hasActionKeyBackground() }

    private fun set(key: String, vararg tools: String) {
        ime.prefs().edit(true) { putString(key, tools.toList().toPref()) }
        reload()
    }

    private fun reload() {
        Settings.getInstance().loadSettings(ime)
        switcher.setThemeNeedsReload() // like the settings
        createView()
    }

    private fun codes(isKey: (Key) -> Boolean) =
        switcher.keyboard!!.sortedKeys.first(isKey).popupKeys?.map { it.mCode } ?: emptyList()

    /** from left to right, and always in a single row */
    private fun shownCodes(isKey: (Key) -> Boolean): List<Int> {
        val popup = hold(isKey)
        val keys = popup.keyboard!!.sortedKeys
        assertEquals(1, keys.map { it.y }.distinct().size)
        assertTrue(popup.containerView.x >= 0 && popup.containerView.x + popup.width <= 786)
        touch(MotionEvent.ACTION_MOVE, 300f, -400f)
        touch(MotionEvent.ACTION_UP, 300f, -400f)
        waitFor(500)
        return keys.sortedBy { it.x }.map { it.code }
    }

    @Test fun `default tools are the same as before they could be selected`() {
        assertEquals(listOf(KeyCode.CLIPBOARD, KeyCode.EMOJI, KeyCode.TOGGLE_ONE_HANDED_MODE, KeyCode.TOGGLE_FLOATING_WINDOW, KeyCode.SETTINGS),
            codes(comma) - KeyCode.LANGUAGE_SWITCH)
        assertEquals(listOf(KeyCode.EMOJI, KeyCode.CLIPBOARD), shownCodes(enter))
    }

    @Test fun `selected tools are shown in the selected order`() {
        set(Settings.PREF_COMMA_POPUP_TOOLS, "UNDO", "SPLIT", "SELECT_ALL", "CLIPBOARD", "RESIZE", "SETTINGS")
        set(Settings.PREF_ENTER_POPUP_TOOLS, "COPY", "PASTE", "EMOJI", "UNDO", "REDO", "NUMPAD")
        assertEquals(listOf(KeyCode.UNDO, KeyCode.SPLIT_LAYOUT, KeyCode.CLIPBOARD_SELECT_ALL, KeyCode.CLIPBOARD,
            KeyCode.RESIZE_KEYBOARD, KeyCode.SETTINGS), shownCodes(comma))
        assertEquals(listOf(KeyCode.CLIPBOARD_COPY, KeyCode.CLIPBOARD_PASTE, KeyCode.EMOJI, KeyCode.UNDO, KeyCode.REDO,
            KeyCode.NUMPAD), shownCodes(enter))
    }

    @Test fun `every tool has icon and code`() {
        for (tools in (PopupTools.available - PopupTools.LANGUAGE_SWITCH).chunked(PopupTools.MAX_TOOLS)) {
            set(Settings.PREF_COMMA_POPUP_TOOLS, *tools.toTypedArray())
            set(Settings.PREF_ENTER_POPUP_TOOLS, *tools.toTypedArray())
            for (isKey in listOf(comma, enter)) {
                val popupKeys = switcher.keyboard!!.sortedKeys.first(isKey).popupKeys!!
                assertEquals(tools.size, popupKeys.size, tools.toString())
                for (popupKey in popupKeys) {
                    assertNotNull(popupKey.mIconName, popupKey.toString())
                    assertNotNull(switcher.keyboard!!.mIconsSet.getIconDrawable(popupKey.mIconName), popupKey.toString())
                    assertTrue(popupKey.mCode < 0, popupKey.toString())
                }
            }
        }
    }

    @Test fun `no tools means no popup`() {
        set(Settings.PREF_COMMA_POPUP_TOOLS)
        set(Settings.PREF_ENTER_POPUP_TOOLS)
        assertEquals(emptyList(), codes(comma))
        assertEquals(emptyList(), codes(enter))
    }

    @Test fun `emoji is not in the popup of comma if it has a key`() {
        ime.prefs().edit(true) { putBoolean(Settings.PREF_SHOW_EMOJI_KEY, true) }
        reload()
        assertFalse(KeyCode.EMOJI in codes(comma))
        assertTrue(KeyCode.EMOJI in codes(enter))
    }

    @Test fun `enter keeps keys for previous and next field`() {
        val text = android.text.InputType.TYPE_CLASS_TEXT
        val password = text or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        val email = text or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        val previous = EditorInfo.IME_FLAG_NAVIGATE_PREVIOUS
        val next = EditorInfo.IME_FLAG_NAVIGATE_NEXT
        fun check(inputType: Int, options: Int, vararg expected: Int) {
            editorInfo.inputType = inputType
            editorInfo.imeOptions = options
            reload()
            assertEquals(expected.toList(), codes(enter), "$inputType $options")
        }
        check(text, previous or next, KeyCode.ACTION_PREVIOUS, KeyCode.EMOJI, KeyCode.CLIPBOARD, KeyCode.ACTION_NEXT)
        check(text, previous or next or EditorInfo.IME_ACTION_NEXT, KeyCode.ACTION_PREVIOUS, KeyCode.EMOJI, KeyCode.CLIPBOARD)
        check(text, next or EditorInfo.IME_ACTION_NEXT, KeyCode.EMOJI, KeyCode.CLIPBOARD)
        for (type in listOf(password, email)) {
            check(type, 0)
            check(type, previous or next, KeyCode.ACTION_PREVIOUS, KeyCode.CLIPBOARD, KeyCode.ACTION_NEXT)
            check(type, next or EditorInfo.IME_ACTION_NEXT)
            check(type, previous or EditorInfo.IME_ACTION_NEXT, KeyCode.ACTION_PREVIOUS, KeyCode.CLIPBOARD)
        }
        // tools selected by the user are always available, except emojis
        ime.prefs().edit(true) { putString(Settings.PREF_ENTER_POPUP_TOOLS, listOf("UNDO", "EMOJI").toPref()) }
        check(password, 0, KeyCode.UNDO)
        check(text, next, KeyCode.UNDO, KeyCode.EMOJI, KeyCode.ACTION_NEXT)
    }

    @Test fun `broken settings are ignored`() {
        assertEquals(listOf("UNDO", "COPY"), PopupTools.parse(listOf("UNDO", "NOT_A_TOOL", "COPY", "UNDO", "", "CLOSE_HISTORY").toPref()))
        assertEquals(emptyList(), PopupTools.parse(""))
        assertEquals(PopupTools.MAX_TOOLS, PopupTools.parse(PopupTools.available.toPref()).size)
        for (default in listOf(PopupTools.defaultComma, PopupTools.defaultEnter))
            assertEquals(default, PopupTools.parse(default).toPref())
    }
}
