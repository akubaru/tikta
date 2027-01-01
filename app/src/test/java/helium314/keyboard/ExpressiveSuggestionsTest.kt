// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import helium314.keyboard.keyboard.KeyPressAnimation
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.Spring
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.suggestions.ExpressiveSuggestions
import helium314.keyboard.latin.suggestions.MoreSuggestionsView
import helium314.keyboard.latin.suggestions.SuggestionStripView
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // for measuring text
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xhdpi", shadows = [ShadowInputMethodManager2::class, ShadowProximityInfo::class])
class ExpressiveSuggestionsTest {
    private lateinit var ime: LatinIME
    private lateinit var strip: SuggestionStripView
    private val picked = mutableListOf<String?>()
    private val expressive get() = ReflectionHelpers.getField<ExpressiveSuggestions?>(strip, "expressive")
    private val wordRow get() = strip.findViewById<ViewGroup>(R.id.suggestions_strip)
    private val words get() = (0 until wordRow.childCount).map { wordRow.getChildAt(it) }.filterIsInstance<TextView>()
    private val more get() = ReflectionHelpers.getField<MoreSuggestionsView>(strip, "moreSuggestionsView")
    private val capsule get() = ReflectionHelpers.getField<Any>(expressive!!, "capsule")
    private val capsuleTarget get() = idle(45).let { ReflectionHelpers.getField<Spring>(capsule, "visibility").target }
    private val capsuleWord get() = ReflectionHelpers.getField<TextView?>(capsule, "word")

    private fun setUp(style: String = KeyboardTheme.STYLE_EXPRESSIVE, animation: String = KeyPressAnimation.EXPRESSIVE) {
        ime = Robolectric.setupService(LatinIME::class.java)
        ime.prefs().edit(true) {
            clear()
            putString(Settings.PREF_THEME_STYLE, style)
            putString(Settings.PREF_TYPING_ANIMATION, animation)
        }
        Settings.getInstance().loadSettings(ime)
        val view = ime.onCreateInputView() as ViewGroup
        ime.setInputView(view)
        (view.parent as? ViewGroup)?.removeView(view)
        val activity = Robolectric.buildActivity(android.app.Activity::class.java)
        activity.get().setTheme(android.R.style.Theme_Material_NoActionBar)
        activity.setup().get().setContentView(view)
        KeyboardSwitcher.getInstance().reloadKeyboard()
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(15))
        strip = view.findViewById(R.id.suggestion_strip_view)
        strip.setListener(object : SuggestionStripView.Listener {
            override fun pickSuggestionManually(word: SuggestedWordInfo?) { picked.add(word?.word) }
            override fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean) {}
            override fun removeSuggestion(word: String?) {}
            override fun removeExternalSuggestions() {}
            override fun onSwipeDownOnToolbar() {}
        }, view)
        strip.setToolbarVisibility(false)
        idle(400)
    }

    @AfterTest fun tearDown() {
        ShadowChoreographer.setPaused(false)
        ime.prefs().edit(true) { clear() }
    }

    private fun idle(ms: Int) = repeat(ms / 15) { ShadowLooper.idleMainLooper(15, TimeUnit.MILLISECONDS) }

    private fun show(autoCorrect: Boolean, vararg words: String) {
        val infos = ArrayList(words.mapIndexed { i, word ->
            SuggestedWordInfo(word, "", 100 - i, if (i == 0) SuggestedWordInfo.KIND_TYPED else SuggestedWordInfo.KIND_CORRECTION,
                Dictionary.DICTIONARY_USER_TYPED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE)
        })
        strip.setSuggestions(SuggestedWords(infos, null, infos[0], false, autoCorrect, false, SuggestedWords.INPUT_STYLE_TYPING, 1), false)
    }

    @Test fun `only the word used by auto-correction has a capsule`() {
        setUp()
        show(false, "teh", "the", "tea", "ten")
        assertEquals(0f, capsuleTarget)
        show(true, "teh", "the", "tea", "ten")
        assertEquals(1f, capsuleTarget)
        assertEquals("the", capsuleWord?.text.toString())
        val background = ReflectionHelpers.getField<Int>(capsule, "color")
        assertTrue(ColorUtils.calculateContrast(capsuleWord!!.currentTextColor, background) >= 4.5)
        assertTrue(words.filter { it !== capsuleWord }.all { it.currentTextColor != capsuleWord!!.currentTextColor || it.currentTextColor != background })
        show(false, "the", "then", "they", "them")
        assertEquals(0f, capsuleTarget)
        assertNull(capsuleWord)
    }

    @Test fun `capsule gets the size of the word`() {
        setUp()
        for (word in listOf("pertanggungjawaban", "oke")) {
            show(true, "x", word)
            idle(900)
            val width = ReflectionHelpers.getField<Spring>(capsule, "width").value
            assertEquals(capsuleWord!!.layout.getLineWidth(0) + 2 * 24, width) // 12 dp at each side
            assertEquals(1f, ReflectionHelpers.getField<Spring>(capsule, "visibility").value)
        }
        show(false, "x", "oke")
        idle(900)
        assertEquals(0f, ReflectionHelpers.getField<Spring>(capsule, "visibility").value)
    }

    @Test fun `capsule appears at the word`() {
        setUp()
        show(false, "teh", "the", "tea", "ten")
        idle(300)
        show(true, "teh", "the", "tea", "ten")
        var frames = 0
        repeat(20) {
            idle(15)
            if (ReflectionHelpers.getField<Spring>(capsule, "visibility").value <= 0.02f) return@repeat
            frames++
            assertEquals(capsuleWord!!.left + capsuleWord!!.width / 2f, ReflectionHelpers.getField<Spring>(capsule, "center").value, 1f)
        }
        assertTrue(frames > 10)
    }

    @Test fun `no capsule for other content of the strip`() {
        setUp()
        show(true, "teh", "the", "tea")
        strip.setExternalSuggestionView(View(ime), false)
        assertEquals(0f, capsuleTarget)
        assertNull(capsuleWord)
    }

    @Test fun `new words fade in and can be tapped immediately`() {
        setUp()
        show(false, "se", "saya", "sudah", "sama")
        assertTrue(words.all { it.alpha < 1f })
        words.first { it.text.toString() == "sudah" }.performClick()
        assertEquals(listOf<String?>("sudah"), picked)
        idle(400)
        assertTrue(words.all { it.alpha == 1f && it.translationY == 0f })
    }

    @Test fun `only changed words are animated`() {
        setUp()
        show(false, "se", "saya", "sudah", "sama")
        idle(500)
        show(false, "se", "saya", "selalu", "sama")
        assertEquals(listOf("selalu"), words.filter { it.alpha < 1f }.map { it.text.toString() })
    }

    @Test fun `words are fully visible when typing fast`() {
        setUp()
        show(false, "s", "saya", "sudah", "sama")
        idle(90)
        show(false, "se", "selamat", "sekarang", "semua")
        assertTrue(words.all { it.alpha == 1f && it.translationY == 0f })
    }

    @Test fun `simple typing animation does not animate words`() {
        setUp(animation = KeyPressAnimation.SIMPLE)
        show(true, "se", "saya", "sudah", "sama")
        assertTrue(words.all { it.alpha == 1f && it.translationY == 0f })
        assertEquals(1f, capsuleTarget)
    }

    @Test fun `panel with more suggestions fits and picks the word`() {
        setUp()
        show(true, "se", "saya", "sudah", "sama", "semua", "selalu", "sekarang", "selamat")
        idle(500)
        assertTrue(words.first { it.tag == 1 }.performLongClick())
        idle(600)
        assertTrue(strip.isShowingMoreSuggestionPanel)
        assertNotNull(ReflectionHelpers.getField<Any?>(more, "mExpressive"))
        assertEquals(1f, more.scaleX)
        val position = IntArray(2).also { more.getLocationInWindow(it) }
        assertTrue(position[0] >= 0 && position[0] + more.width <= strip.rootView.width, "${position[0]} ${more.width}")
        val stripTop = IntArray(2).also { strip.getLocationInWindow(it) }[1]
        assertTrue(position[1] + more.height <= stripTop)
        ReflectionHelpers.callInstanceMethod<Unit>(more, "setModalMode") // the finger was lifted
        val key = more.keyboard!!.sortedKeys.first { it.label == "semua" }
        val x = key.x + key.width / 2 + more.paddingLeft
        val y = key.y + key.height / 2 + more.paddingTop
        more.onDownEvent(x, y, 0, 0)
        more.onUpEvent(x, y, 0, 0)
        assertEquals("semua", picked.single())
        assertTrue(!strip.isShowingMoreSuggestionPanel)
    }

    @Test fun `other styles are not changed`() {
        setUp(style = KeyboardTheme.STYLE_MATERIAL)
        show(true, "teh", "the", "tea", "ten", "then", "they")
        assertNull(expressive)
        assertNull(wordRow.background)
        assertTrue(words.all { it.alpha == 1f })
        assertNull(ReflectionHelpers.getField<Any?>(more, "mExpressive"))
    }
}
