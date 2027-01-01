// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.annotation.StringRes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.WelcomeWizard
import helium314.keyboard.settings.WelcomeWizardContent
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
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
class WelcomeWizardTest {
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

    private fun idle() = repeat(20) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        // some things only happen when drawing
        val view = (controller.get()?.window?.peekDecorView())?.takeIf { it.width > 0 } ?: return@repeat
        view.draw(Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)))
    }

    private fun roots(view: View): List<RootForTest> = when (view) {
        is RootForTest -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { roots(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun nodes(view: View = controller.get().window.decorView): List<SemanticsNode> {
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

    private fun exists(@StringRes id: Int) = nodes().any { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == string(id) } == true }

    private fun string(@StringRes id: Int) = context.getString(id, context.getString(context.applicationInfo.labelRes))

    @Test fun `every step has its own actions`() {
        val calls = mutableListOf<String>()
        var step by mutableIntStateOf(0)
        open { WelcomeWizardContent(step, { step = 1 }, { calls.add("enable") }, { calls.add("switch") }, { calls.add("configure") }, { calls.add("finish") }) }
        assertTrue(exists(R.string.setup_welcome_title))
        tap(string(R.string.setup_start_action))
        assertFalse(exists(R.string.setup_welcome_title))
        assertTrue(exists(R.string.setup_step1_instruction))
        assertFalse(exists(R.string.setup_step2_instruction))
        tap(string(R.string.setup_step1_action))
        step = 2
        idle()
        assertFalse(exists(R.string.setup_step1_action))
        tap(string(R.string.setup_step2_action))
        tap(string(R.string.setup_step3_action))
        step = 3
        idle()
        tap(string(R.string.setup_step3_action))
        tap(string(R.string.setup_finish_action))
        assertEquals(listOf("enable", "switch", "configure", "configure", "finish"), calls)
    }

    @Test fun `wizard starts with the welcome page if the keyboard is not enabled`() {
        open { WelcomeWizard({ }, { }) }
        assertTrue(exists(R.string.setup_start_action))
        tap(string(R.string.setup_start_action))
        assertTrue(exists(R.string.setup_step1_action))
    }

    @Config(qualifiers = "w800dp-h360dp-land")
    @Test fun `everything can be used in landscape`() {
        open { WelcomeWizardContent(2, { }, { }, { }, { }, { }) }
        val button = find(string(R.string.setup_step2_action)).boundsInRoot
        assertTrue(button.left > controller.get().window.decorView.width * 0.3f && button.width > 0)
    }
}
