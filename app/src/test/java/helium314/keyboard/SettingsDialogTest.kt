// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsNavHost
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.dialogs.InfoDialog
import helium314.keyboard.settings.dialogs.ListPickerDialog
import helium314.keyboard.settings.dialogs.MultiListPickerDialog
import helium314.keyboard.settings.dialogs.SliderDialog
import helium314.keyboard.settings.preferences.PopupToolsPreference
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowDialog
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h900dp-notnight")
class SettingsDialogTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var controller: ActivityController<SettingsActivity>

    @AfterTest fun tearDown() {
        controller.close()
        idle()
    }

    private fun open(content: @Composable () -> Unit) {
        context.prefs().edit(true) { clear() }
        controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        controller.get().setContent { Theme { content() } }
        idle()
    }

    private val dialogView get() = ShadowDialog.getLatestDialog()?.window?.decorView

    private fun idle() = repeat(20) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        // some things only happen when drawing
        val view = (dialogView ?: controller.get()?.window?.peekDecorView())?.takeIf { it.width > 0 } ?: return@repeat
        view.draw(Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)))
    }

    private fun roots(view: View): List<RootForTest> = when (view) {
        is RootForTest -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { roots(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun nodes(view: View = dialogView!!): List<SemanticsNode> {
        fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap { all(it) }
        return roots(view).flatMap { all(it.semanticsOwner.rootSemanticsNode) }
    }

    private fun hasText(view: View, text: String) = nodes(view).any { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true }

    private fun find(text: String) = assertNotNull(nodes().firstOrNull { node ->
        node.config.getOrNull(SemanticsActions.OnClick) != null && node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }, "$text not found")

    private fun tap(text: String) {
        find(text).config[SemanticsActions.OnClick].action!!()
        idle()
    }

    private val ok get() = context.getString(android.R.string.ok)
    private val cancel get() = context.getString(android.R.string.cancel)

    @Test fun `tapping an item selects it and closes the dialog`() {
        val calls = mutableListOf<String>()
        open { ListPickerDialog({ calls.add("dismiss") }, listOf("a", "b", "c"), { calls.add(it) }, selectedItem = "b") }
        assertEquals(listOf(false, true, false), listOf("a", "b", "c").map { find(it).config[SemanticsProperties.Selected] })
        val minSize = 48 * context.resources.displayMetrics.density
        assertTrue(listOf("a", "b", "c").all { find(it).size.height >= minSize })
        tap("c")
        assertEquals(listOf("dismiss", "c"), calls)
    }

    @Test fun `selection is only used after confirming if requested`() {
        val calls = mutableListOf<String>()
        open { ListPickerDialog({ calls.add("dismiss") }, listOf("a", "b"), { calls.add(it) }, selectedItem = "a", confirmImmediately = false) }
        tap("b")
        assertTrue(calls.isEmpty())
        assertTrue(find("b").config[SemanticsProperties.Selected])
        tap(ok)
        assertEquals(listOf("b", "dismiss"), calls)
    }

    @Test fun `several items can be switched`() {
        var result: Collection<String>? = null
        open { MultiListPickerDialog({ }, listOf("a", "b", "c"), { result = it }, initialSelection = listOf("a")) }
        assertEquals(ToggleableState.On, find("a").config[SemanticsProperties.ToggleableState])
        tap("a")
        tap("c")
        tap(ok)
        assertEquals(listOf("c"), result?.toList())
    }

    @Test fun `buttons do what they say`() {
        val calls = mutableListOf<String>()
        open { ConfirmationDialog({ calls.add("dismiss") }, { calls.add("confirm") }, neutralButtonText = "neutral",
            onNeutral = { calls.add("neutral") }, confirmButtonText = "delete", isDestructive = true) }
        tap("neutral")
        assertEquals(listOf("neutral"), calls)
        tap(cancel)
        assertEquals(listOf("neutral", "dismiss"), calls)
        tap("delete")
        assertEquals(listOf("neutral", "dismiss", "confirm", "dismiss"), calls)
    }

    @Test fun `slider shows the value and returns it`() {
        var result = 0f
        open { SliderDialog({ }, { result = it }, 20f, 0f..100f, positionString = { "value ${it.toInt()}" }) }
        assertTrue(hasText(dialogView!!, "value 20"))
        nodes().first { it.config.getOrNull(SemanticsActions.SetProgress) != null }.config[SemanticsActions.SetProgress].action!!(60f)
        idle()
        assertTrue(hasText(dialogView!!, "value 60"))
        tap(ok)
        assertEquals(60f, result)
    }

    @Test fun `long texts and buttons stay inside the dialog`() {
        open { ConfirmationDialog({ }, { }, title = { Text("title") }, content = { Text("text ".repeat(60)) },
            neutralButtonText = "A long neutral button", confirmButtonText = "A long confirm button") }
        val width = dialogView!!.width
        listOf("A long neutral button", "A long confirm button", cancel).forEach {
            val bounds = find(it).boundsInRoot
            assertTrue(bounds.left >= 0 && bounds.right <= width && bounds.width > 0, "$it: $bounds")
        }
    }

    @Test fun `tools of comma are shown in a dialog`() {
        open { PopupToolsPreference(Setting(LocalContext.current, Settings.PREF_COMMA_POPUP_TOOLS, R.string.comma_popup_tools) { }, Defaults.PREF_COMMA_POPUP_TOOLS) }
        val view = controller.get().window.decorView
        nodes(view).first { it.config.getOrNull(SemanticsActions.OnClick) != null }.config[SemanticsActions.OnClick].action!!()
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        repeat(60) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
        assertTrue(hasText(dialogView!!, context.getString(R.string.popup_tools_add)))
        repeat(5) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            assertFalse(dialogView!!.isLayoutRequested, "layout never ends")
        }
        ShadowChoreographer.setPaused(false)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(1))
        tap(cancel)
        assertFalse(ShadowDialog.getLatestDialog().isShowing)
    }

    @Test fun `disappearing is animated`() {
        open { InfoDialog("message") { } }
        assertEquals(R.style.DialogExitAnimation, ShadowDialog.getLatestDialog().window!!.attributes.windowAnimations)
        assertTrue(hasText(dialogView!!, "message"))
    }

    @Test fun `pages open and close`() {
        var closed = false
        open { SettingsNavHost({ closed = true }) }
        val view = controller.get().window.decorView
        val mainPageText = context.getString(R.string.settings_screen_preferences)
        assertTrue(hasText(view, mainPageText))
        nodes(view).first { node -> node.config.getOrNull(SemanticsActions.OnClick) != null
                && node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == context.getString(R.string.settings_screen_advanced) } == true
        }.config[SemanticsActions.OnClick].action!!()
        idle()
        assertTrue(hasText(view, context.getString(R.string.settings_screen_advanced)))
        assertFalse(hasText(view, mainPageText), "old page is still there")
        controller.get().onBackPressedDispatcher.onBackPressed()
        idle()
        assertTrue(hasText(view, mainPageText))
        assertFalse(closed)
    }
}
