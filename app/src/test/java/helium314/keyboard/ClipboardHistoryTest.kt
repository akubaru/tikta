// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.content.ClipData
import android.content.ClipDescription
import android.graphics.Canvas
import android.graphics.Point
import android.net.Uri
import android.os.SystemClock
import android.view.DragEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.ToolTileStyle
import helium314.keyboard.keyboard.clipboard.ClipDragHelper
import helium314.keyboard.keyboard.clipboard.ClipboardAdapter
import helium314.keyboard.keyboard.clipboard.ClipboardHistoryRecyclerView
import helium314.keyboard.latin.ClipboardHistoryEntry
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-xhdpi", shadows = [ShadowInputMethodManager2::class, ShadowProximityInfo::class])
class ClipboardHistoryTest {
    private lateinit var ime: LatinIME
    private lateinit var view: ViewGroup
    private lateinit var dao: ClipboardDao
    private val list get() = view.findViewById<RecyclerView>(R.id.clipboard_list)
    private val now = System.currentTimeMillis()

    @BeforeTest fun setUp() {
        ime = Robolectric.setupService(LatinIME::class.java)
        ime.prefs().edit(true) { clear(); putBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, true) }
        ime.mHandler.onStartInput(EditorInfo().apply { inputType = 1; packageName = "test" }, false)
        org.robolectric.util.ReflectionHelpers.setField(android.inputmethodservice.InputMethodService::class.java, ime, "mInputEditorInfo", EditorInfo().apply { inputType = 1; packageName = "test" })
        dao = ClipboardDao.getInstance(ime)!!
        dao.clear()
        view = ime.onCreateInputView() as ViewGroup
        ime.setInputView(view)
        (view.parent as? ViewGroup)?.removeView(view)
        val activity = Robolectric.buildActivity(android.app.Activity::class.java)
        activity.get().setTheme(android.R.style.Theme_Material_NoActionBar)
        activity.setup().get().setContentView(view)
        KeyboardSwitcher.getInstance().reloadKeyboard()
        idle()
    }

    @AfterTest fun tearDown() {
        dao.clear()
        ime.prefs().edit(true) { clear() }
    }

    private fun idle() = repeat(3) { ShadowLooper.idleMainLooper() }

    private fun open() {
        KeyboardSwitcher.getInstance().setClipboardKeyboard()
        idle()
    }

    private fun card(text: String): View {
        val id = dao.getAll().first { it.text == text }.id
        return assertNotNull(list.findViewWithTag(id))
    }

    /** texts of titles and cards in the order of the adapter */
    private fun texts() = (0..<list.adapter!!.itemCount).map {
        val item = list.findViewHolderForAdapterPosition(it)!!.itemView
        (item as? TextView ?: item.findViewById(R.id.clipboard_entry_text_content)).text.toString()
    }

    private fun clickAction(text: String, action: Int) {
        card(text).performLongClick()
        idle()
        assertTrue(card(text).findViewById<View>(R.id.clipboard_entry_actions).isVisible)
        card(text).findViewById<View>(action).performClick()
        idle()
    }

    @Test fun sensitiveClipsAreNotStored() {
        val manager = ime.getSystemService(android.content.ClipboardManager::class.java)
        fun copy(text: String, sensitive: Boolean?) {
            val clip = ClipData.newPlainText("", text)
            if (sensitive != null)
                clip.description.extras = android.os.PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, sensitive) }
            manager.setPrimaryClip(clip)
            idle()
        }
        copy("normal", null)
        copy("password", true)
        copy("not sensitive", false)
        assertEquals(setOf("normal", "not sensitive"), dao.getAll().map { it.text }.toSet())
    }

    @Test fun emptyHistoryShowsExplanation() {
        open()
        assertTrue(view.findViewById<View>(R.id.clipboard_empty_view).isVisible)
        dao.addClip(now, false, "new")
        idle()
        assertFalse(view.findViewById<View>(R.id.clipboard_empty_view).isVisible)
        assertEquals("new", texts().first())
    }

    @Test fun pinnedEntriesHaveTitle() {
        dao.addClip(now - 3000, false, "a")
        dao.addClip(now - 2000, false, "b")
        dao.addClip(now - 1000, false, "c")
        open()
        val hint = ime.getString(R.string.clipboard_hint)
        assertEquals(listOf("c", "b", "a", hint), texts())
        clickAction("a", R.id.clipboard_entry_toggle_pin)
        assertEquals(listOf("Pinned", "a", "Recent", "c", "b"), texts())
        assertTrue(card("a").findViewById<View>(R.id.clipboard_entry_pinned_icon).isVisible)
        assertFalse(card("a").findViewById<View>(R.id.clipboard_entry_actions).isVisible)
        clickAction("a", R.id.clipboard_entry_toggle_pin)
        assertEquals(setOf("a", "b", "c", hint), texts().toSet())
    }

    @Test fun deleteRemovesOnlyThisEntry() {
        dao.addClip(now - 2000, true, "pinned")
        dao.addClip(now - 1000, false, "a")
        dao.addClip(now, false, "b")
        open()
        clickAction("a", R.id.clipboard_entry_delete)
        assertEquals(listOf("Pinned", "pinned", "Recent", "b"), texts())
        clickAction("pinned", R.id.clipboard_entry_delete)
        assertEquals(listOf("b"), dao.getAll().map { it.text })
    }

    @Test fun tapOnCardClosesActions() {
        dao.addClip(now, false, "a")
        open()
        card("a").performLongClick()
        idle()
        card("a").performClick()
        idle()
        assertFalse(card("a").findViewById<View>(R.id.clipboard_entry_actions).isVisible)
        assertTrue(KeyboardSwitcher.getInstance().isShowingClipboardHistory)
    }

    @Test fun onlyRecentEntriesCanBeSwiped() {
        dao.addClip(now - 1000, true, "pinned")
        dao.addClip(now, false, "a")
        open()
        val adapter = list.adapter as ClipboardAdapter
        assertEquals(listOf(false, false, false, true), (0..3).map { adapter.canSwipe(it) })
        adapter.removeClip(adapter.getClipId(3)!!)
        idle()
        assertEquals(listOf("Pinned", "pinned"), texts())
    }

    @Test fun backButtonShowsKeyboard() {
        open()
        assertTrue(view.findViewById<View>(R.id.clipboard_title).isShown)
        view.findViewById<View>(R.id.clipboard_back).performClick()
        idle()
        assertFalse(KeyboardSwitcher.getInstance().isShowingClipboardHistory)
        assertFalse(view.findViewById<View>(R.id.clipboard_title).isShown)
    }

    @Test fun sizesAndContrastFollowMaterialDesign() {
        dao.addClip(now - 1000, false, "a")
        open()
        val style = ToolTileStyle(ime)
        val time = card("a").findViewById<TextView>(R.id.clipboard_entry_time)
        assertTrue(ColorUtils.calculateContrast(ColorUtils.compositeColors(time.currentTextColor, style.raisedColor), style.raisedColor) >= 4.5)
        assertTrue(ColorUtils.calculateContrast(style.accentTextColor, style.accentColor or 0xFF000000.toInt()) >= 4.5)
        card("a").performLongClick()
        idle()
        val minSize = 48 * ime.resources.displayMetrics.density
        for (id in intArrayOf(R.id.clipboard_entry_paste, R.id.clipboard_entry_toggle_pin, R.id.clipboard_entry_delete)) {
            val button = card("a").findViewById<View>(id)
            assertTrue(button.width >= minSize && button.height >= minSize)
            assertNotNull(button.contentDescription)
        }
        assertEquals(1f, card("a").findViewById<View>(R.id.clipboard_entry_actions).alpha)
    }

    private var dragged: ClipData? = null
    private var shadow: View.DragShadowBuilder? = null

    /** long press on the card, and then move the finger by [distance] up */
    private fun drag(text: String, distance: Float, systemAccepts: Boolean = true) {
        (list as ClipboardHistoryRecyclerView).dragHelper.startDrag = { data, builder ->
            dragged = data
            shadow = builder
            systemAccepts
        }
        val card = card(text)
        val x = card.x + card.width / 2
        val y = card.y + card.height / 2
        fun touch(action: Int, y: Float) {
            val time = SystemClock.uptimeMillis()
            list.dispatchTouchEvent(MotionEvent.obtain(time, time, action, x, y, 0))
        }
        touch(MotionEvent.ACTION_DOWN, y)
        ShadowLooper.idleMainLooper(1000, TimeUnit.MILLISECONDS)
        for (i in 1..10) touch(MotionEvent.ACTION_MOVE, y - distance * i / 10)
        idle()
        touch(MotionEvent.ACTION_UP, y - distance)
        idle()
    }

    private fun actionsVisible(text: String) = card(text).findViewById<View>(R.id.clipboard_entry_actions).isVisible

    @Test fun cardCanBeDraggedOut() {
        dao.addClip(now - 1000, true, "pinned")
        dao.addClip(now, false, "a")
        open()
        for (text in listOf("a", "pinned")) {
            drag(text, 400f)
            assertEquals(text, dragged!!.getItemAt(0).text)
            assertTrue(dragged!!.description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN))
            assertFalse(actionsVisible(text))
            val size = Point()
            val touch = Point()
            shadow!!.onProvideShadowMetrics(size, touch)
            assertTrue(size.x > 0 && size.y > 0 && touch.x in 0..size.x && touch.y in 0..size.y)
            shadow!!.onDrawShadow(Canvas(createBitmap(size.x, size.y)))
        }
        // nothing is removed or typed
        assertEquals(setOf("pinned", "a"), dao.getAll().map { it.text }.toSet())
        assertTrue(KeyboardSwitcher.getInstance().isShowingClipboardHistory)
    }

    @Test fun holdingWithoutMovingShowsActions() {
        dao.addClip(now, false, "a")
        open()
        drag("a", 5f)
        assertNull(dragged)
        assertTrue(actionsVisible("a"))
    }

    @Test fun actionsStayIfDraggingIsNotPossible() {
        dao.addClip(now, false, "a")
        open()
        drag("a", 400f, false)
        assertTrue(actionsVisible("a"))
        assertEquals(listOf("a"), dao.getAll().map { it.text })
    }

    @Test fun dropResultIsOnlyUsedOutsideOfKeyboard() {
        val results = mutableListOf<Boolean>()
        val helper = ClipDragHelper(view)
        helper.listener = object : ClipDragHelper.Listener {
            override fun getEntry(id: Long) = null
            override fun onDragStarted(id: Long) {}
            override fun onDroppedOutside(accepted: Boolean) { results.add(accepted) }
        }
        fun send(action: Int, accepted: Boolean = false, state: Any? = helper): Boolean {
            val event = mock(DragEvent::class.java)
            `when`(event.action).thenReturn(action)
            `when`(event.result).thenReturn(accepted)
            `when`(event.localState).thenReturn(state)
            return helper.onDrag(event)
        }
        assertFalse(send(DragEvent.ACTION_DRAG_STARTED, state = null)) // from another app
        assertTrue(send(DragEvent.ACTION_DRAG_STARTED))
        send(DragEvent.ACTION_DRAG_ENTERED)
        assertFalse(send(DragEvent.ACTION_DROP))
        send(DragEvent.ACTION_DRAG_ENDED)
        assertEquals(listOf(), results)
        for (accepted in listOf(true, false)) {
            send(DragEvent.ACTION_DRAG_EXITED)
            send(DragEvent.ACTION_DRAG_ENDED, accepted)
        }
        assertEquals(listOf(true, false), results)
    }

    @Test fun filesAreDraggedWithTheirType() {
        val entry = ClipboardHistoryEntry(1, now, false, null, "picture.png", listOf("image/png"))
        val data = ClipDragHelper.createClipData(entry, Uri.parse("content://test/picture.png"))!!
        assertTrue(data.description.hasMimeType("image/*"))
        assertEquals("content", data.getItemAt(0).uri.scheme)
    }

    @Test fun age() {
        fun age(minutes: Long) = ClipboardAdapter.getAge(ime, now - minutes * 60_000, now)
        assertEquals("Just now", age(0))
        assertEquals("5 min ago", age(5))
        assertEquals("2 hr ago", age(130))
        assertEquals("3 d ago", age(3 * 24 * 60))
        assertEquals("Just now", ClipboardAdapter.getAge(ime, now + 5000, now))
    }
}
