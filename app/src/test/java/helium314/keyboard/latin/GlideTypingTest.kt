// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.app.Application
import android.view.inputmethod.EditorInfo
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.ShadowInputMethodManager2
import helium314.keyboard.ShadowProximityInfo
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.KeyboardElement
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.gesture.GlideTyping
import helium314.keyboard.latin.makedict.ProbabilityInfo
import helium314.keyboard.latin.makedict.WordProperty
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.settings.screens.GlideTestResult
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

// the native engine is not available here, so this tests everything around it
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [ShadowInputMethodManager2::class, ShadowProximityInfo::class])
class GlideTypingTest {
    private fun keyboard(element: KeyboardElement, language: String = "id"): Keyboard {
        val ime = Robolectric.setupService(LatinIME::class.java)
        val subtype = SubtypeSettings.getResourceSubtypesForLocale(language.constructLocale()).first()
        return KeyboardLayoutSet.Builder(ime, EditorInfo(), Settings.getValues()).setKeyboardGeometry(1080, 700)
            .setSubtype(RichInputMethodSubtype.get(subtype)).build().getKeyboard(element)
    }

    private fun word(word: String, frequency: Int, notAWord: Boolean = false, offensive: Boolean = false) =
        WordProperty(word, ProbabilityInfo(frequency), null, null, notAWord, offensive)

    @Test fun letterAreaContainsOnlyLetters() {
        val area = GlideTyping.LetterArea(keyboard(KeyboardElement.ALPHABET))
        assertTrue(area.isUsable)
        assertEquals(('a'..'z').toSet(), area.labels.map { it.toChar() }.toSet())
        assertEquals(area.labels.size * 4, area.boxes.size)
        assertTrue(area.boxes.all { it in 0f..1f })
    }

    @Test fun shiftedKeyboardUsesSameEngine() {
        assertEquals(GlideTyping.LetterArea(keyboard(KeyboardElement.ALPHABET)).id,
            GlideTyping.LetterArea(keyboard(KeyboardElement.ALPHABET_MANUAL_SHIFTED)).id)
        assertNotEquals(GlideTyping.LetterArea(keyboard(KeyboardElement.ALPHABET)).id,
            GlideTyping.LetterArea(keyboard(KeyboardElement.ALPHABET, "fr")).id)
    }

    @Test fun symbolsHaveNoUsableArea() {
        assertFalse(GlideTyping.LetterArea(keyboard(KeyboardElement.SYMBOLS)).isUsable)
    }

    @Test fun pointsAreRelativeToLetterArea() {
        val keyboard = keyboard(KeyboardElement.ALPHABET)
        val area = GlideTyping.LetterArea(keyboard)
        val pointers = InputPointers(2)
        "ya".forEachIndexed { i, char ->
            val key = keyboard.getKey(char.code)!!
            pointers.addPointer(key.x + key.width / 2, key.y + key.height / 2, 0, 500 + i * 100)
        }
        val points = area.toEnginePoints(pointers)
        assertEquals(6, points.size)
        "ya".forEachIndexed { i, char ->
            val box = area.labels.indexOf(char.code) * 4
            assertTrue(abs(area.boxes[box] - points[i * 3]) < 0.01)
            assertTrue(abs(area.boxes[box + 1] - points[i * 3 + 1]) < 0.01)
            assertEquals(i * 100f, points[i * 3 + 2])
        }
    }

    @Test fun onlySuitableWordsAreUsed() {
        val words = listOf(word("saya", 200), word("tidak", 0), word("xyz", 100, notAWord = true), word("kasar", 90, offensive = true))
        assertEquals("saya\t200\n", String(GlideTyping.toLines(words, true)))
        assertEquals("saya\t200\nkasar\t90\n", String(GlideTyping.toLines(words, false)))
    }

    @Test fun resultIsParsed() {
        assertEquals(listOf("saya" to 0f, "anak-anak" to -1.5f), GlideTyping.parseResult("saya\t0.000000\nanak-anak\t-1.500000\n"))
        assertTrue(GlideTyping.parseResult("").isEmpty())
    }

    @Test fun contextOnlyDecidesBetweenSimilarShapes() {
        assertEquals(0f, GlideTyping.contextBonus(-1f, false))
        assertTrue(GlideTyping.contextBonus(0f, false) > 0f)
        assertTrue(GlideTyping.contextBonus(0.5f, false) > GlideTyping.contextBonus(0.1f, false))
        assertTrue(GlideTyping.contextBonus(1f, true) < 0.1f)
    }

    @Test fun testWordsAreCommonLowercaseWords() {
        val lines = listOf("di\t250", "Jakarta\t240", "anak-anak\t230") + (0 until 26).map { "kata${'a' + it}\t${200 - it}" }
        val words = GlideTyping.selectTestWords(lines, 2)
        assertEquals(2, words.distinct().size)
        assertTrue(words.all { it.startsWith("kata") && it.last() < 'q' }) // from the 16 most common ones
    }

    @Test fun testResultsAreCounted() {
        val first = GlideTestResult("hari", listOf("Hari", "hati"))
        val third = GlideTestResult("hati", listOf("hari", "hai", "hati"))
        val fourth = GlideTestResult("kota", listOf("kita", "kira", "kata", "kota"))
        assertEquals(listOf(true, false, false), listOf(first, third, fourth).map { it.isFirst })
        assertEquals(listOf(true, true, false), listOf(first, third, fourth).map { it.isTop3 })
        assertFalse(GlideTestResult("kota", emptyList()).isTop3)
    }

    @Test fun nothingHappensWithoutLibrary() {
        assertFalse(GlideTyping.isUsed)
        val context = ApplicationProvider.getApplicationContext<Application>()
        GlideTyping.prepare(context, null, DictionaryFacilitatorProvider.getDictionaryFacilitator(false))
        GlideTyping.releaseLater()
        GlideTyping.release()
        assertTrue(GlideTyping.getWords(InputPointers(1), keyboard(KeyboardElement.ALPHABET), 5).isEmpty())
    }
}
