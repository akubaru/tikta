// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.content.edit
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [ShadowInputMethodManager2::class, ShadowProximityInfo::class])
class SplitKeyboardTest {
    private fun checkSplit() {
        val ime = Robolectric.setupService(LatinIME::class.java)
        ime.prefs().edit(true) { clear() }
        ime.mHandler.onStartInput(EditorInfo().apply { inputType = 1; packageName = "test" }, false)
        ime.setInputView(ime.onCreateInputView() as ViewGroup)
        val switcher = KeyboardSwitcher.getInstance()
        fun gap(): Int {
            val keys = switcher.keyboard!!.sortedKeys
            val left = keys.first { it.code == 't'.code }
            return keys.first { it.code == 'y'.code }.x - left.x - left.width
        }
        fun spaces() = switcher.keyboard!!.sortedKeys.count { it.code == Constants.CODE_SPACE }
        fun toggle() {
            ime.mKeyboardActionListener.onCodeInput(KeyCode.SPLIT_LAYOUT, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
            ShadowLooper.idleMainLooper()
        }
        switcher.reloadKeyboard()
        val normalGap = gap()
        assertEquals(1, spaces())
        toggle()
        assertTrue(gap() > normalGap + switcher.keyboard!!.mOccupiedWidth / 10, "gap was $normalGap, now ${gap()}")
        assertEquals(2, spaces())
        toggle()
        assertEquals(normalGap, gap())
        ime.prefs().edit(true) { clear() }
    }

    @Test @Config(qualifiers = "w851dp-h393dp-land-xhdpi") fun landscape() = checkSplit()

    @Test @Config(qualifiers = "w393dp-h851dp-port-xhdpi") fun portrait() = checkSplit()
}
