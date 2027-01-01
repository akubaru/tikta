// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.widget.ImageView
import java.time.Duration
import org.robolectric.shadows.ShadowChoreographer
import android.widget.LinearLayout
import android.view.View
import android.view.ViewGroup
import helium314.keyboard.keyboard.emoji.EmojiCategory
import helium314.keyboard.keyboard.emoji.EmojiPageKeyboardView
import helium314.keyboard.keyboard.emoji.EmojiSearchActivity
import helium314.keyboard.keyboard.emoji.ExpressiveEmojiSearchBar
import helium314.keyboard.keyboard.emoji.ExpressiveEmojiTabs
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.keyboard.MainKeyboardView
import helium314.keyboard.latin.RichInputMethodManager
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertNull
import kotlin.test.assertNotNull
import kotlin.test.assertNotEquals
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View.MeasureSpec
import android.view.inputmethod.EditorInfo
import androidx.core.content.edit
import helium314.keyboard.keyboard.KeyPressAnimation
import org.robolectric.util.ReflectionHelpers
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
import org.robolectric.shadows.ShadowLooper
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
class ExpressiveEmojiTest {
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

    @AfterTest fun tearDown() {
        FakeEmojiDictionary.remove(ime)
        ime.prefs().edit(true) { clear() }
    }

    private val switcher get() = KeyboardSwitcher.getInstance()

    private fun layout() {
        waitFor(400)
        view.measure(MeasureSpec.makeMeasureSpec(786, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(1600, MeasureSpec.EXACTLY))
        view.layout(0, 0, 786, 1600)
    }

    private fun waitFor(ms: Long) = repeat((ms / FRAME_MS).toInt().coerceAtLeast(1)) { // one frame after the other
        ShadowLooper.idleMainLooper(FRAME_MS, TimeUnit.MILLISECONDS)
    }

    private fun touch(action: Int, x: Float, y: Float) {
        val time = SystemClock.uptimeMillis()
        switcher.mainKeyboardView.dispatchTouchEvent(MotionEvent.obtain(time, time, action, x, y, 0))
    }

    private val palettes get() = ReflectionHelpers.getField<View>(switcher, "mEmojiPalettesView")
    private val tabs get() = ReflectionHelpers.getField<ExpressiveEmojiTabs?>(palettes, "mExpressiveTabs")
    private val strip get() = switcher.emojiTabStrip as LinearLayout

    private fun tab(category: EmojiCategory.Category) = strip.findViewWithTag<ImageView>(category)

    private val searchBar get() = ReflectionHelpers.getField<ExpressiveEmojiSearchBar?>(palettes, "mSearchBar")
    private fun tabs() = searchBar!!.tabs
    private val scrollView get() = tabs().parent as View

    private fun closeEmojis() {
        ime.mKeyboardActionListener.onCodeInput(KeyCode.ALPHA, -1, -1, false)
        waitFor(500)
    }

    private fun search(text: String): EmojiSearchActivity {
        val activity = Robolectric.buildActivity(EmojiSearchActivity::class.java).setup().get()
        waitFor(300)
        ReflectionHelpers.callInstanceMethod<Unit>(activity, "search", ReflectionHelpers.ClassParameter.from(String::class.java, text))
        waitFor(900)
        return activity
    }

    private fun results(activity: EmojiSearchActivity) =
        ReflectionHelpers.getField<EmojiPageKeyboardView>(activity, "emojiPageKeyboardView")

    private fun openEmojis() {
        // otherwise the animation runs without time passing
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS))
        switcher.setEmojiKeyboard()
        waitFor(1000)
    }

    private fun assertHighlighted(category: EmojiCategory.Category) {
        val (start, end) = tabs!!.getRange()
        val tab = tab(category)
        assertEquals((tab.left + tab.right) / 2f, (start + end) / 2, 1f)
        assertTrue(start >= tab.left && end <= tab.right)
    }

    private fun findEmojiPage(view: View): EmojiPageKeyboardView? = when {
        view is EmojiPageKeyboardView -> view.takeIf { it.getGlobalVisibleRect(android.graphics.Rect()) }
        view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findEmojiPage(view.getChildAt(it)) }
        else -> null
    }

    @Test fun `highlight moves to the selected category`() {
        openEmojis()
        tab(EmojiCategory.Category.SMILEYS).performClick()
        waitFor(1000)
        assertHighlighted(EmojiCategory.Category.SMILEYS)
        tab(EmojiCategory.Category.FLAGS).performClick()
        val width = tabs!!.getRange().let { it.second - it.first }
        var stretched = false
        repeat(20) {
            waitFor(FRAME_MS)
            val (start, end) = tabs!!.getRange()
            assertTrue(start >= 0 && end <= tabs().width && start < end, "$start $end")
            if (end - start > width * 1.2f) stretched = true
        }
        assertTrue(stretched)
        waitFor(1500)
        assertHighlighted(EmojiCategory.Category.FLAGS)
        assertFalse(ReflectionHelpers.getField(tabs!!, "running"))
        assertNotEquals(tab(EmojiCategory.Category.SMILEYS).colorFilter, tab(EmojiCategory.Category.FLAGS).colorFilter)
        assertEquals(tab(EmojiCategory.Category.SMILEYS).colorFilter, tab(EmojiCategory.Category.FOOD).colorFilter)
    }

    @Test fun `highlight is correct after opening emojis again`() {
        openEmojis()
        tab(EmojiCategory.Category.OBJECTS).performClick()
        ime.mKeyboardActionListener.onCodeInput(KeyCode.ALPHA, -1, -1, false)
        waitFor(500)
        openEmojis()
        assertHighlighted(EmojiCategory.Category.OBJECTS)
    }

    @Test fun `pressed emoji shrinks and returns to normal`() {
        openEmojis()
        tab(EmojiCategory.Category.SMILEYS).performClick()
        waitFor(1500)
        val page = assertNotNull(findEmojiPage(palettes))
        val animation = ReflectionHelpers.getField<KeyPressAnimation?>(page, "mKeyPressAnimation")!!
        val key = page.keyboard!!.sortedKeys[2]
        fun send(action: Int) {
            val time = SystemClock.uptimeMillis()
            page.dispatchTouchEvent(MotionEvent.obtain(time, time, action, key.x + key.width / 2f, key.y + key.height / 2f, 0))
        }
        send(MotionEvent.ACTION_DOWN)
        waitFor(280)
        assertTrue(animation.getScale(key) < 0.95f)
        send(MotionEvent.ACTION_CANCEL)
        waitFor(1000)
        assertEquals(1f, animation.getScale(key))
    }

    @Test fun `classic styles keep the look of the theme`() {
        ime.prefs().edit(true) { putString(Settings.PREF_THEME_STYLE, KeyboardTheme.STYLE_MATERIAL) }
        Settings.getInstance().loadSettings(ime)
        createView()
        openEmojis()
        assertNull(tabs)
        assertNull(searchBar)
        for (category in EmojiCategory.Category.entries) assertEquals(0, ExpressiveEmojiTabs.getIcon(ime, category))
    }

    @Test fun `search field grows when tapped and shrinks after searching`() {
        openEmojis()
        val bar = searchBar!!
        val width = bar.getFieldWidth()
        assertTrue(width <= bar.width)
        assertEquals(1f, strip.getChildAt(1).alpha)
        bar.performClick()
        assertEquals(EmojiSearchActivity::class.java.name, shadowOf(ime).nextStartedActivity.component!!.className)
        waitFor(60)
        assertTrue(bar.getFieldWidth() > width * 1.2f)
        waitFor(700)
        assertEquals(strip.width - 2 * (bar.width - width) / 2, bar.getFieldWidth(), 2f)
        assertEquals(0f, strip.getChildAt(1).alpha)
        closeEmojis()
        switcher.setEmojiKeyboard()
        assertTrue(bar.getFieldWidth() > width * 2)
        waitFor(1000)
        assertEquals(width, bar.getFieldWidth())
        assertEquals(1f, strip.getChildAt(1).alpha)
        assertEquals(0f, strip.getChildAt(1).translationX)
    }

    @Test fun `search field returns to normal if search does not open`() {
        openEmojis()
        val width = searchBar!!.getFieldWidth()
        searchBar!!.performClick()
        waitFor(3500)
        assertEquals(width, searchBar!!.getFieldWidth())
        assertEquals(1f, strip.getChildAt(1).alpha)
    }

    @Test fun `selected category is scrolled into view`() {
        openEmojis()
        assertTrue(tabs().width > scrollView.width)
        for (category in listOf(EmojiCategory.Category.FLAGS, EmojiCategory.Category.RECENTS, EmojiCategory.Category.EMOTICONS)) {
            tab(category).performClick()
            repeat(100) {
                waitFor(FRAME_MS)
                scrollView.computeScroll() // called when drawing
            }
            val tab = tab(category)
            assertTrue(tab.left >= scrollView.scrollX && tab.right <= scrollView.scrollX + scrollView.width, "$category")
        }
    }

    @Test fun `there is only one button for searching`() {
        FakeEmojiDictionary.createFile(ime, RichInputMethodManager.getInstance().currentSubtype.locale)
        fun hasSearchKey() = palettes.findViewById<MainKeyboardView>(R.id.bottom_row_keyboard).keyboard!!
            .sortedKeys.any { it.code == KeyCode.EMOJI_SEARCH }
        ime.prefs().edit(true) { putBoolean(Settings.PREF_SHOW_EMOJI_DESCRIPTIONS, false) } // would read the file
        Settings.getInstance().loadSettings(ime)
        openEmojis()
        assertFalse(hasSearchKey())
        ime.prefs().edit(true) { putString(Settings.PREF_THEME_STYLE, KeyboardTheme.STYLE_MATERIAL) }
        Settings.getInstance().loadSettings(ime)
        createView()
        openEmojis()
        assertTrue(hasSearchKey())
    }

    @Test fun `search results are in one row that can be scrolled`() {
        val cats = listOf("🐱", "🐈", "😺", "😸", "😹", "😻", "😼", "😽", "🙀", "😿", "😾", "🐯", "🦁")
        FakeEmojiDictionary.install(ime, RichInputMethodManager.getInstance().currentSubtype.locale, mapOf("cat" to cats, "dog" to listOf("🐶")))
        val activity = search("cat")
        val results = results(activity)
        assertEquals(cats.size, results.keyboard!!.sortedKeys.size)
        assertEquals(1, results.keyboard!!.sortedKeys.map { it.y }.distinct().size)
        assertTrue(results.width > (results.parent as View).width)
        assertTrue(results.keyboard!!.sortedKeys.last().let { it.x + it.width } <= results.width)
        ReflectionHelpers.callInstanceMethod<Unit>(activity, "search", ReflectionHelpers.ClassParameter.from(String::class.java, "dog"))
        waitFor(900)
        assertEquals(1, results.keyboard!!.sortedKeys.size)
        assertEquals((results.parent as View).width, results.width)
        assertFalse(activity.isFinishing)
    }

    @Test fun `recent emojis are shown before typing but not used by enter`() {
        FakeEmojiDictionary.install(ime, RichInputMethodManager.getInstance().currentSubtype.locale, emptyMap())
        helium314.keyboard.keyboard.emoji.RecentEmojis.set(listOf("🎉", "😀"))
        val activity = search("")
        assertEquals(2, results(activity).keyboard!!.sortedKeys.size)
        assertNull(ReflectionHelpers.getField(activity, "firstKey"))
    }

    @Test fun `missing dictionary is explained`() {
        val activity = search("cat")
        assertFalse(activity.isFinishing)
        assertTrue(ReflectionHelpers.callInstanceMethod(activity, "getDictionaryMissing"))
        ReflectionHelpers.callInstanceMethod<Unit>(activity, "openDictionarySettings")
        assertEquals("dictionaries", shadowOf(activity).nextStartedActivity.getStringExtra("screen"))
        assertTrue(activity.isFinishing)
    }

    companion object {
        private const val FRAME_MS = 15L
    }
}
