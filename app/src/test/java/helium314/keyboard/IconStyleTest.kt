// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.app.Application
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.prefs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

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
            checkIcon(R.drawable.ic_expressive_assignment)
            mapOf(
                KeyboardTheme.STYLE_HOLO to R.drawable.sym_keyboard_clipboard_holo,
                KeyboardTheme.STYLE_MATERIAL to R.drawable.sym_keyboard_clipboard_lxx,
                KeyboardTheme.STYLE_ROUNDED to R.drawable.sym_keyboard_clipboard_rounded,
                KeyboardTheme.STYLE_EXPRESSIVE to R.drawable.ic_expressive_assignment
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

    @Test fun expressiveStyleHasAllIcons() {
        val icons = KeyboardIconsSet.getIconIds(KeyboardTheme.STYLE_EXPRESSIVE)
        assertEquals(KeyboardIconsSet.getIconIds(KeyboardTheme.STYLE_ROUNDED).keys, icons.keys)
        val context = ApplicationProvider.getApplicationContext<Application>()
        icons.forEach { (name, id) -> assertNotNull(ContextCompat.getDrawable(context, id), name) }
        // icons need to be distinguishable in the toolbar
        val toolbarIcons = ToolbarKey.entries.map { icons[it.name.lowercase()] }
        assertEquals(toolbarIcons.size, toolbarIcons.toSet().size)
    }

    @Test fun oldIconsCanStillBeSelected() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val all = KeyboardIconsSet.getAllIcons(context)
        KeyboardTheme.ICON_STYLES.forEach { style ->
            KeyboardIconsSet.getIconIds(style).forEach { (name, id) -> assertTrue(id in all[name]!!, "$style $name") }
        }
        assertEquals(R.drawable.ic_expressive_backspace, all[KeyboardIconsSet.NAME_DELETE_KEY]!!.first())
    }
}
