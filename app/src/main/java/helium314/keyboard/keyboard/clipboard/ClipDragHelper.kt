// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.keyboard.clipboard

import android.content.ClipData
import android.content.ClipDescription
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Point
import android.net.Uri
import android.os.Build
import android.view.DragEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.annotation.RequiresApi
import androidx.core.graphics.withClip
import androidx.core.view.isVisible
import helium314.keyboard.latin.ClipboardHistoryEntry
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.dpToPx
import kotlin.math.hypot

/**
 *  Allows dragging a clipboard entry out of the keyboard, and dropping it into an app.
 *  This starts when the finger moves after a long press. Touches are handled for the whole [list],
 *  because the view of an entry can be replaced while touching it.
 */
class ClipDragHelper(private val list: View) {
    interface Listener {
        fun getEntry(id: Long): ClipboardHistoryEntry?
        fun onDragStarted(id: Long)
        /** [accepted] is false if the app can't use the entry, not called if it was dropped on the keyboard */
        fun onDroppedOutside(accepted: Boolean)
    }

    var listener: Listener? = null
    private val minDistance = ViewConfiguration.get(list.context).scaledTouchSlop * 1.5f
    private var heldId: Long? = null
    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f

    /** replaced in tests, because there is no system that could do it */
    internal var startDrag: (ClipData, View.DragShadowBuilder) -> Boolean = { data, shadow ->
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && list.startDragAndDrop(data, shadow, this, FLAGS)
    }

    fun onLongPress(id: Long) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return // dragging to other apps is not possible
        heldId = id
        startX = lastX
        startY = lastY
        // no scrolling or swiping until the finger is released
        list.parent?.requestDisallowInterceptTouchEvent(true)
    }

    /** returns whether the event should not be used for anything else */
    fun onTouch(event: MotionEvent): Boolean {
        lastX = event.x
        lastY = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> heldId = null
            MotionEvent.ACTION_MOVE -> {
                val id = heldId ?: return false
                if (hypot(lastX - startX, lastY - startY) >= minDistance) {
                    heldId = null
                    return start(id)
                }
                return true
            }
        }
        return false
    }

    private fun start(id: Long): Boolean {
        val listener = listener ?: return false
        val entry = listener.getEntry(id) ?: return false
        val card = list.findViewWithTag<View>(id) ?: return false
        val started = try {
            startDrag(createClipData(entry, entry.getContentUri(list.context)) ?: return false, CardShadow(card))
        } catch (e: Exception) {
            Log.w("ClipDragHelper", "can't drag clip $id", e) // e.g. very long text
            false
        }
        if (!started) return false
        listenForDrop()
        listener.onDragStarted(id)
        return true
    }

    private var outside = false

    /** the listener is on the root, so everything that belongs to the keyboard is inside */
    private fun listenForDrop() {
        outside = false
        val root = list.rootView
        root.setOnDragListener { _, event ->
            if (event.action == DragEvent.ACTION_DRAG_ENDED) root.setOnDragListener(null)
            onDrag(event)
        }
    }

    internal fun onDrag(event: DragEvent): Boolean {
        when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> return event.localState === this // needs to be true for getting more events
            DragEvent.ACTION_DRAG_ENTERED -> outside = false
            DragEvent.ACTION_DRAG_EXITED -> outside = true
            DragEvent.ACTION_DRAG_ENDED -> if (outside) listener?.onDroppedOutside(event.result)
            DragEvent.ACTION_DROP -> return false // released on the keyboard, this means cancel
        }
        return true
    }

    /** looks like the card, without the actions */
    private class CardShadow(private val card: View) : View.DragShadowBuilder(card) {
        private val path = Path().apply {
            val radius = 16.dpToPx(card.resources).toFloat()
            addRoundRect(0f, 0f, card.width.toFloat(), card.height.toFloat(), radius, radius, Path.Direction.CW)
        }

        override fun onProvideShadowMetrics(size: Point, touch: Point) {
            size.set(card.width, card.height)
            // the text below the finger should be visible
            touch.set(card.width / 2, card.height)
        }

        override fun onDrawShadow(canvas: Canvas) {
            val actions = card.findViewById<View>(R.id.clipboard_entry_actions)
            val hadActions = actions.isVisible
            actions.isVisible = false
            canvas.withClip(path) { card.draw(this) }
            actions.isVisible = hadActions
        }
    }

    companion object {
        @RequiresApi(Build.VERSION_CODES.N)
        private const val FLAGS = View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ

        /** [uri] is null if the entry is text */
        fun createClipData(entry: ClipboardHistoryEntry, uri: Uri?): ClipData? {
            if (uri != null)
                return ClipData(ClipDescription(entry.text, entry.mimeTypes?.toTypedArray() ?: return null), ClipData.Item(uri))
            return entry.text?.let { ClipData.newPlainText(null, it) }
        }
    }
}
