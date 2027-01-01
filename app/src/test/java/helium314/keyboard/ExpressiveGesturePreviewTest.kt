// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.content.edit
import helium314.keyboard.keyboard.KeyPressAnimation
import helium314.keyboard.keyboard.PointerTracker
import helium314.keyboard.keyboard.internal.ExpressiveGesturePreview
import helium314.keyboard.keyboard.internal.GestureFloatingTextDrawingPreview
import helium314.keyboard.latin.SuggestedWords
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
class ExpressiveGesturePreviewTest {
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

    private val preview get() = ReflectionHelpers.getField<GestureFloatingTextDrawingPreview>(switcher.mainKeyboardView, "mGestureFloatingTextDrawingPreview")
    private val bounds get() = (preview as ExpressiveGesturePreview).getBounds()

    private fun words(word: String) = if (word.isEmpty()) SuggestedWords.getEmptyInstance() else SuggestedWords(
        arrayListOf(SuggestedWords.SuggestedWordInfo(word, "", 1, SuggestedWords.SuggestedWordInfo.KIND_CORRECTION, null, 0, 0)),
        null, null, false, false, false, SuggestedWords.INPUT_STYLE_UPDATE_BATCH, 0)

    private fun show(word: String) = switcher.mainKeyboardView.showGestureFloatingPreviewText(words(word), false)

    private fun moveTo(x: Float, y: Float) {
        touch(MotionEvent.ACTION_MOVE, x, y)
        switcher.mainKeyboardView.showGestureTrail(PointerTracker.getPointerTracker(0), true)
    }

    private fun start() {
        switcher.mainKeyboardView.setGestureHandlingEnabledByUser(true, true, true)
        touch(MotionEvent.ACTION_DOWN, 400f, 200f)
        show("halo")
    }

    @AfterTest fun up() = touch(MotionEvent.ACTION_CANCEL, 0f, 0f)

    @Test fun `word follows the finger and stays inside the keyboard`() {
        start()
        for (word in listOf("a", "halo", "keberlangsungan", "mempertanggungjawabkannyalah sekali lagi dong"))
            for (x in listOf(2f, 200f, 400f, 784f)) {
                show(word)
                moveTo(x, 250f)
                waitFor(1000)
                assertTrue(bounds.left >= 0 && bounds.right <= 786, "$word $bounds")
                assertTrue(bounds.bottom < 250f) // not below the finger
                assertEquals(96f, bounds.height())
                assertTrue(bounds.width() >= bounds.height())
            }
        show("halo")
        moveTo(400f, 250f)
        waitFor(1000)
        assertEquals(400f, bounds.centerX(), 1f)
    }

    @Test fun `width changes smoothly with the word`() {
        start()
        waitFor(1000)
        val before = bounds.width()
        show("keberlangsungan")
        assertEquals(before, bounds.width())
        waitFor(1000)
        assertTrue(bounds.width() > before * 1.5f)
    }

    @Test fun `short word after a long one gets to its final size at the edge`() {
        start()
        waitFor(1000)
        show("ya")
        waitFor(1000)
        val expected = bounds.width()
        show("keberlangsungan")
        waitFor(1000)
        moveTo(740f, 260f)
        show("ya")
        repeat(20) {
            assertTrue(bounds.left >= 0 && bounds.right <= 786, bounds.toString())
            waitFor(15)
        }
        waitFor(1000)
        assertEquals(expected, bounds.width(), 1f)
        assertEquals(786f - 16f, bounds.right, 1f)
    }

    @Test fun `word is removed and animation stops`() {
        start()
        waitFor(500)
        assertFalse(bounds.isEmpty)
        show("")
        assertFalse(bounds.isEmpty)
        waitFor(500)
        assertTrue(bounds.isEmpty)
        assertFalse(ReflectionHelpers.getField(preview, "running"))
    }

    @Test fun `simple typing animation shows and removes the word immediately`() {
        ime.prefs().edit(true) { putString(Settings.PREF_TYPING_ANIMATION, KeyPressAnimation.SIMPLE) }
        Settings.getInstance().loadSettings(ime)
        start()
        val before = bounds.width()
        show("keberlangsungan")
        assertTrue(bounds.width() > before * 1.5f)
        assertFalse(ReflectionHelpers.getField(preview, "running"))
        show("")
        assertTrue(bounds.isEmpty)
    }

    @Test fun `other styles keep their preview`() {
        ime.prefs().edit(true) { putString(Settings.PREF_THEME_STYLE, KeyboardTheme.STYLE_MATERIAL) }
        Settings.getInstance().loadSettings(ime)
        createView()
        assertFalse(preview is ExpressiveGesturePreview)
    }
}
