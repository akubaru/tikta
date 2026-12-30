// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ImageView
import androidx.core.content.edit
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [ShadowInputMethodManager2::class, ShadowProximityInfo::class])
class IconStyleTest {
    // the toolbar used to show the previously selected icons
    @Test fun toolbarIconsChangeImmediately() {
        val ime = Robolectric.setupService(LatinIME::class.java)
        ime.prefs().edit(true) { clear() }
        try {
            val editorInfo = EditorInfo().apply { inputType = 1; packageName = "test" }
            ime.mHandler.onStartInput(editorInfo, false)
            var view = ime.onCreateInputView()
            fun checkIcon(expected: Int) {
                val button = view.findViewById<View>(R.id.suggestion_strip_view).findViewWithTag<ImageView>(ToolbarKey.CLIPBOARD)
                assertEquals(expected, shadowOf(button.drawable).createdFromResId)
            }
            checkIcon(R.drawable.sym_keyboard_clipboard_rounded)
            mapOf(
                KeyboardTheme.STYLE_HOLO to R.drawable.sym_keyboard_clipboard_holo,
                KeyboardTheme.STYLE_MATERIAL to R.drawable.sym_keyboard_clipboard_lxx,
                KeyboardTheme.STYLE_ROUNDED to R.drawable.sym_keyboard_clipboard_rounded
            ).forEach { (style, icon) ->
                ime.prefs().edit(true) { putString(Settings.PREF_ICON_STYLE, style) }
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
                view = ime.onCreateInputView()
                ShadowLooper.idleMainLooper()
                checkIcon(icon)
            }
        } finally {
            ime.prefs().edit(true) { clear() }
        }
    }
}
