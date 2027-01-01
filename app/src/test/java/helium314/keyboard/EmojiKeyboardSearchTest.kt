// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.inputmethodservice.InputMethodService
import android.view.KeyEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.core.content.edit
import androidx.core.view.isVisible
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.emoji.EmojiPageKeyboardView
import helium314.keyboard.keyboard.emoji.EmojiSearchKeyboard
import helium314.keyboard.keyboard.emoji.RecentEmojis
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // for measuring text
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xhdpi", shadows = [ShadowInputMethodManager2::class, ShadowProximityInfo::class])
class EmojiKeyboardSearchTest {
    private lateinit var ime: LatinIME
    private lateinit var view: ViewGroup
    private lateinit var app: EditText
    private val switcher get() = KeyboardSwitcher.getInstance()
    private val search get() = switcher.emojiSearch!!
    private val results get() = ReflectionHelpers.getField<EmojiSearchKeyboard>(search, "keyboard")
    private val row get() = ReflectionHelpers.getField<View>(search, "row")
    private val cats = listOf("🐱", "🐈", "😺", "😸", "😹", "😻", "😼", "😽", "🙀", "😿", "😾", "🐯", "🦁")

    @BeforeTest fun setUp() {
        ime = Robolectric.setupService(LatinIME::class.java)
        ime.prefs().edit(true) {
            clear()
            putBoolean(Settings.PREF_SHOW_EMOJI_DESCRIPTIONS, false) // would read the dictionary file
        }
        Settings.getInstance().loadSettings(ime)
        ime.mHandler.onStartInput(editorInfo, false)
        ReflectionHelpers.setField(InputMethodService::class.java, ime, "mInputEditorInfo", editorInfo)
        app = EditText(ime).apply { setText("hi") ; setSelection(2) }
        ReflectionHelpers.setField(InputMethodService::class.java, ime, "mStartedInputConnection", app.onCreateInputConnection(EditorInfo()))
        createView()
        FakeEmojiDictionary.install(ime, RichInputMethodManager.getInstance().currentSubtype.locale, mapOf("cat" to cats, "dog" to listOf("🐶")))
        RecentEmojis.set(listOf("🎉", "😀"))
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS))
    }

    private val editorInfo = EditorInfo().apply { inputType = 1; packageName = "test"; imeOptions = EditorInfo.IME_ACTION_SEND }

    private fun createView() {
        view = ime.onCreateInputView() as ViewGroup
        ime.setInputView(view)
        (view.parent as? ViewGroup)?.removeView(view) // isShown requires being attached to a window
        val activity = Robolectric.buildActivity(android.app.Activity::class.java)
        activity.get().setTheme(android.R.style.Theme_Material_NoActionBar)
        activity.setup().get().setContentView(view)
        switcher.reloadKeyboard()
        layout()
        ReflectionHelpers.getField<helium314.keyboard.latin.inputlogic.InputLogic>(ime, "mInputLogic").mConnection.resetCachesUponCursorMoveAndReturnSuccess(2, 2, false)
    }

    @AfterTest fun tearDown() {
        FakeEmojiDictionary.remove(ime)
        ime.prefs().edit(true) { clear() }
    }

    private fun layout() {
        waitFor(400)
        view.measure(MeasureSpec.makeMeasureSpec(786, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(1600, MeasureSpec.EXACTLY))
        view.layout(0, 0, 786, 1600)
    }

    private fun waitFor(ms: Long) = repeat((ms / FRAME_MS).toInt().coerceAtLeast(1)) {
        ShadowLooper.idleMainLooper(FRAME_MS, TimeUnit.MILLISECONDS)
    }

    private fun code(code: Int) {
        ime.mKeyboardActionListener.onPressKey(code, 0, 1, helium314.keyboard.event.HapticEvent.NO_HAPTICS)
        ime.mKeyboardActionListener.onCodeInput(code, -1, -1, false)
        ime.mKeyboardActionListener.onReleaseKey(code, false)
    }

    private fun type(text: String) = text.forEach { code(it.code) }

    private fun shown() = results.view.keyboard!!.sortedKeys.map { EmojiSearchKeyboard.getEmoji(it) }

    private fun open() {
        switcher.setEmojiKeyboard()
        waitFor(900)
        code(KeyCode.EMOJI_SEARCH)
        waitFor(900)
    }

    private fun insets() = InputMethodService.Insets().also { ime.onComputeInsets(it) }

    private val actionId get() = switcher.keyboard!!.mId.imeAction

    @Test fun `typed text is for the search and not for the app`() {
        open()
        assertTrue(switcher.isSearchingEmojis)
        assertTrue(switcher.mainKeyboardView.isShown)
        assertTrue(row.isShown)
        assertFalse(view.findViewById<View>(R.id.suggestion_strip_view).isVisible)
        assertEquals(listOf<String?>("🎉", "😀"), shown())
        type("cat")
        assertEquals("cat", search.query)
        assertEquals(cats, shown())
        code(KeyCode.DELETE)
        type(" ")
        type(" ")
        assertEquals("ca ", search.query)
        ime.mKeyboardActionListener.onTextInput("x")
        ime.mKeyboardActionListener.onMoveDeletePointer(-2)
        ime.mKeyboardActionListener.onUpWithDeletePointerActive()
        ime.mKeyboardActionListener.onHorizontalSpaceSwipe(-1)
        code(KeyCode.CLIPBOARD_PASTE)
        code(KeyCode.ARROW_LEFT)
        assertEquals("ca", search.query)
        repeat(5) { code(KeyCode.DELETE) }
        assertEquals("", search.query)
        assertEquals("hi", app.text.toString())
        assertEquals(2, app.selectionStart)
        assertNull(shadowOf(ime).nextStartedActivity)
    }

    @Test fun `combined characters are deleted together`() {
        open()
        ime.mKeyboardActionListener.onTextInput("a👨‍👩‍👧")
        code(KeyCode.DELETE)
        assertEquals("a", search.query)
    }

    @Test fun `tapped emojis are inserted while searching continues`() {
        open()
        type("cat")
        waitFor(900)
        val callback = ReflectionHelpers.getField<helium314.keyboard.keyboard.emoji.EmojiViewCallback>(results.view, "mEmojiViewCallback")
        callback.onReleaseKey(results.view.keyboard!!.sortedKeys[1])
        callback.onReleaseKey(results.view.keyboard!!.sortedKeys[2])
        assertEquals("hi🐈😺", app.text.toString())
        assertEquals("cat", search.query)
        assertTrue(switcher.isSearchingEmojis)
        assertEquals(listOf("😺", "🐈", "🎉", "😀"), RecentEmojis.get())
    }

    @Test fun `enter uses the first result and returns to the emojis`() {
        open()
        code('\n'.code)
        assertTrue(switcher.isSearchingEmojis) // recent emojis are not used
        type("dog")
        code('\n'.code)
        assertEquals("hi🐶", app.text.toString())
        assertFalse(switcher.isSearchingEmojis)
        assertTrue(switcher.isShowingEmojiPalettes)
        waitFor(900)
        assertFalse(row.isVisible)
    }

    @Test fun `back returns to the emojis`() {
        open()
        assertTrue(ime.onKeyDown(KeyEvent.KEYCODE_BACK, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        assertTrue(ime.onKeyUp(KeyEvent.KEYCODE_BACK, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)))
        assertTrue(switcher.isShowingEmojiPalettes)
        assertEquals(EditorInfo.IME_ACTION_SEND, actionId)
        code(KeyCode.ALPHA)
        waitFor(900)
        assertTrue(switcher.mainKeyboardView.isShown)
        assertEquals(1f, switcher.mainKeyboardView.alpha)
        assertTrue(view.findViewById<View>(R.id.suggestion_strip_view).isVisible)
        type("o")
        assertEquals("hio", app.text.toString())
    }

    @Test fun `search ends when the text field changes or the keyboard is closed`() {
        open()
        type("cat")
        ime.mHandler.onFinishInputView(true)
        ime.mHandler.onFinishInput()
        waitFor(900)
        assertFalse(switcher.isSearchingEmojis)
        assertFalse(row.isVisible)
        open()
        assertEquals("", search.query)
    }

    @Test fun `symbols and shift work while searching`() {
        open()
        assertEquals(EditorInfo.IME_ACTION_DONE, actionId)
        code(KeyCode.SHIFT)
        type("C")
        assertEquals("C", search.query)
        code(KeyCode.SYMBOL_ALPHA)
        waitFor(300)
        assertTrue(switcher.isSearchingEmojis)
        assertEquals(helium314.keyboard.keyboard.KeyboardElement.SYMBOLS, switcher.keyboard!!.mId.element)
        assertTrue(switcher.emojiTabStrip.isVisible)
        assertFalse(view.findViewById<View>(R.id.suggestion_strip_view).isVisible)
    }

    @Test fun `clipboard ends the search`() {
        open()
        code(KeyCode.CLIPBOARD)
        waitFor(900)
        assertFalse(switcher.isSearchingEmojis)
        assertTrue(switcher.isShowingClipboardHistory)
        assertFalse(row.isVisible)
        assertEquals(EditorInfo.IME_ACTION_SEND, actionId)
    }

    @Test fun `glide typing is for the search`() {
        open()
        fun glide(word: String) = ime.mHandler.showTailBatchInputResult(SuggestedWords(arrayListOf(
            SuggestedWordInfo(word, "", 1000, SuggestedWordInfo.KIND_CORRECTION, Dictionary.DICTIONARY_USER_TYPED, -1, -1)),
            null, null, false, false, false, SuggestedWords.INPUT_STYLE_TAIL_BATCH, 0))
        glide("big")
        waitFor(60)
        glide("dog")
        waitFor(60)
        assertEquals("big dog", search.query)
        assertEquals("hi", app.text.toString())
    }

    @Test fun `app is informed about the height once and the keyboard stays in place`() {
        switcher.setEmojiKeyboard()
        waitFor(900)
        val before = insets().contentTopInsets
        val keyboardTop = IntArray(2).also { switcher.wrapperView.getLocationInWindow(it) }[1]
        code(KeyCode.EMOJI_SEARCH)
        assertTrue(search.height > 60)
        repeat(30) {
            waitFor(FRAME_MS)
            assertEquals(before - search.height, insets().contentTopInsets)
            assertEquals(keyboardTop.toFloat(), IntArray(2).also { switcher.wrapperView.getLocationInWindow(it) }[1].toFloat(), 1.5f)
        }
        switcher.closeEmojiSearch()
        waitFor(FRAME_MS)
        assertEquals(before, insets().contentTopInsets)
    }

    @Test fun `missing dictionary is explained`() {
        FakeEmojiDictionary.remove(ime)
        open()
        type("cat")
        waitFor(900)
        val message = ReflectionHelpers.getField<ViewGroup>(search, "dictionaryMissing")
        assertTrue(message.isShown)
        message.getChildAt(1).performClick()
        assertEquals("dictionaries", shadowOf(ime).nextStartedActivity.getStringExtra("screen"))
        assertFalse(switcher.isSearchingEmojis)
    }

    @Test fun `nothing found is explained`() {
        open()
        type("zzz")
        waitFor(900)
        val message = ReflectionHelpers.getField<View>(search, "nothingFound")
        assertTrue(message.isShown)
        repeat(3) { code(KeyCode.DELETE) }
        waitFor(900)
        assertFalse(message.isVisible)
        assertEquals(2, shown().size)
    }

    @Test fun `floating keyboard moves up for the results`() {
        ime.prefs().edit(true) { putInt(Settings.PREF_FLOATING_POS_Y_PREFIX + 786, 700) }
        ime.mKeyboardActionListener.onCodeInput(KeyCode.TOGGLE_FLOATING_WINDOW, -1, -1, false)
        waitFor(900)
        assertTrue(Settings.getValues().mIsFloatingKeyboard)
        open()
        assertEquals(search.height, search.floatingShift)
        assertEquals(-search.height.toFloat(), view.findViewById<View>(R.id.main_keyboard_frame).translationY)
        switcher.closeEmojiSearch()
        waitFor(900)
        assertEquals(0f, view.findViewById<View>(R.id.main_keyboard_frame).translationY)
    }

    companion object {
        private const val FRAME_MS = 15L
    }
}
