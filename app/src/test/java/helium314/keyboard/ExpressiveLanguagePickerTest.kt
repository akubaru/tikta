// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.app.AlertDialog
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.content.edit
import androidx.core.view.children
import helium314.keyboard.keyboard.ExpressiveLanguagePicker
import helium314.keyboard.keyboard.KeyPressAnimation
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.createInputMethodPickerDialog
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import java.time.Duration
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // for measuring text
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xhdpi", shadows = [ShadowInputMethodManager2::class, ShadowProximityInfo::class])
class ExpressiveLanguagePickerTest {
    private lateinit var ime: LatinIME
    private lateinit var keyboard: View
    private val dialog get() = ShadowDialog.getLatestDialog()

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
        keyboard = view.findViewById(R.id.main_keyboard_frame)
        idle(400)
    }

    @AfterTest fun tearDown() {
        ShadowChoreographer.setPaused(false)
        ime.prefs().edit(true) { clear() }
    }

    private fun idle(ms: Int) = repeat(ms / 15) { ShadowLooper.idleMainLooper(15, TimeUnit.MILLISECONDS) }

    private fun item(text: String): View? {
        fun find(view: View): View? = when {
            view.contentDescription == text && view.isClickable -> view
            view is ViewGroup -> view.children.firstNotNullOfOrNull { find(it) }
            else -> null
        }
        return find(dialog.window!!.decorView)
    }

    private fun show(languages: List<String>, selected: Int = 0, onSelected: (Int) -> Unit = { }) {
        val items = languages.mapIndexed { i, name -> ExpressiveLanguagePicker.Item(name, i == selected) }
        val other = listOf(ExpressiveLanguagePicker.Item("Other language", false))
        ExpressiveLanguagePicker(KeyboardSwitcher.getInstance().mainKeyboardView.context,
            listOf(ExpressiveLanguagePicker.Section("Tikta", items), ExpressiveLanguagePicker.Section("Other keyboard", other)), onSelected)
            .createDialog().show()
        idle(600)
    }

    @Test fun `tapping a language closes the dialog and selects it`() {
        setUp()
        val selected = mutableListOf<Int>()
        show(listOf("English", "Indonesia")) { selected.add(it) }
        assertTrue(item("English")!!.isSelected)
        assertFalse(item("Indonesia")!!.isSelected)
        item("Indonesia")!!.performClick()
        assertFalse(dialog.isShowing)
        show(listOf("English", "Indonesia")) { selected.add(it) }
        item("Other language")!!.performClick()
        assertEquals(listOf(1, 2), selected)
    }

    @Test fun `panel is completely visible and can be closed by tapping next to it`() {
        setUp()
        show(listOf("English", "Indonesia"))
        val panel = dialog.findViewById<View>(R.id.language_picker)
        assertEquals(1f, panel.alpha)
        assertEquals(1f, panel.scaleX)
        assertTrue(panel.width < keyboard.width)
        assertTrue(item("English")!!.height >= 48 * ime.resources.displayMetrics.density)
        panel.performClick()
        assertTrue(dialog.isShowing)
        (panel.parent as View).performClick()
        assertFalse(dialog.isShowing)
    }

    @Test fun `long list can be scrolled and starts at the selected language`() {
        setUp()
        show((1..40).map { "Language $it" }, 30)
        val panel = dialog.findViewById<View>(R.id.language_picker)
        assertTrue(panel.height < ime.resources.displayMetrics.heightPixels)
        assertTrue(item("Language 31")!!.getGlobalVisibleRect(Rect()))
        assertFalse(item("Language 1")!!.getGlobalVisibleRect(Rect()))
    }

    @Test fun `current language is selected in all styles`() {
        listOf(KeyboardTheme.STYLE_EXPRESSIVE, KeyboardTheme.STYLE_MATERIAL).forEach { style ->
            setUp(style)
            val picker = createInputMethodPickerDialog(ime, RichInputMethodManager.getInstance(), keyboard.windowToken)
            picker.show()
            idle(600)
            assertEquals(style == KeyboardTheme.STYLE_EXPRESSIVE, picker !is AlertDialog)
            assertEquals(style == KeyboardTheme.STYLE_EXPRESSIVE, picker.findViewById<View>(R.id.language_picker) != null)
            assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG, picker.window!!.attributes.type)
            picker.dismiss()
        }
    }
}
