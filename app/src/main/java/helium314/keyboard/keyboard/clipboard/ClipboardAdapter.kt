// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.keyboard.clipboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.ToolTileStyle
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.ClipboardHistoryEntry
import helium314.keyboard.latin.ClipboardHistoryManager
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.dpToPx

/** Shows the clipboard entries as cards, with titles if there are pinned entries. A long press shows actions on the card. */
class ClipboardAdapter(
    private val context: Context,
    private val pinnedIconResId: Int,
    private val keyEventListener: OnKeyEventListener
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private sealed interface Item { val id: Long }
    private data class Title(val text: Int, override val id: Long) : Item
    private data object Hint : Item { override val id = -3L }
    // pinned and time are stored because the entry can change
    private data class Clip(val entry: ClipboardHistoryEntry, val pinned: Boolean, val time: String?, val showActions: Boolean) : Item {
        override val id get() = entry.id
    }

    var clipboardHistoryManager: ClipboardHistoryManager? = null
        set(value) {
            field = value
            clipWithActions = null
        }
    var itemTypeFace: Typeface? = null
    /** called with the id of the entry */
    var onLongPress: (Long) -> Unit = {}

    private val style = ToolTileStyle(context)
    /** for less important text, still has enough contrast on cards and background */
    private val secondaryTextColor = ColorUtils.setAlphaComponent(style.textColor, 190)
    private val mediumTypeface get() = getMediumTypeface(itemTypeFace)
    private val resources = context.resources
    private val cornerRadius = 16.dpToPx(resources).toFloat()
    private var items = listOf<Item>()
    private var clipWithActions: Long? = null

    private val cardOutline = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, cornerRadius)
    }

    /** needs to be called after any change of the clipboard history */
    fun refresh() {
        val old = items
        items = createItems()
        val new = items
        DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = old.size
            override fun getNewListSize() = new.size
            override fun areItemsTheSame(o: Int, n: Int) = old[o].id == new[n].id
            override fun areContentsTheSame(o: Int, n: Int) = old[o] == new[n]
        }).dispatchUpdatesTo(this)
    }

    private fun createItems(): List<Item> {
        val manager = clipboardHistoryManager ?: return emptyList()
        val clips = (0..<manager.getHistorySize()).mapNotNull { manager.getHistoryEntry(it) }.map {
            // the time of pinned entries is when they were pinned
            Clip(it, it.isPinned, if (it.isPinned) null else getAge(context, it.timeStamp), it.id == clipWithActions)
        }
        if (clips.isEmpty()) return emptyList()
        val hint = if (clips.any { it.pinned }) emptyList() else listOf(Hint)
        if (Settings.getValues()?.mClipboardHistoryPinnedFirst == false || clips.none { it.pinned }) return clips + hint
        val (pinned, recent) = clips.partition { it.pinned }
        return listOf(Title(R.string.clipboard_pinned, -1)) + pinned +
            if (recent.isEmpty()) emptyList() else listOf(Title(R.string.clipboard_recent, -2)) + recent
    }

    /** returns null if there is no clipboard entry at this position */
    fun getClipId(position: Int) = (items.getOrNull(position) as? Clip)?.entry?.id

    fun canSwipe(position: Int) = (items.getOrNull(position) as? Clip)?.let { !it.pinned && !it.showActions } == true

    fun removeClip(id: Long) {
        clipboardHistoryManager?.removeEntry(id)
        refresh()
    }

    fun showActions(id: Long?) {
        clipWithActions = id
        refresh()
    }

    override fun getItemCount() = items.size

    override fun getItemViewType(position: Int) = when (items[position]) {
        is Clip -> 0
        is Title -> 1
        Hint -> 2
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        if (viewType == 0)
            return ClipViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.clipboard_entry_key, parent, false))
        val text = TextView(parent.context).apply {
            typeface = if (viewType == 1) mediumTypeface else itemTypeFace
            textSize = if (viewType == 1) 14f else 12f
            setTextColor(secondaryTextColor)
            val side = 8.dpToPx(resources)
            setPadding(side, 6.dpToPx(resources), side, 4.dpToPx(resources))
            gravity = if (viewType == 1) Gravity.START else Gravity.CENTER
            layoutParams = StaggeredGridLayoutManager.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { isFullSpan = true }
        }
        return object : RecyclerView.ViewHolder(text) {}
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = when (val item = items[position]) {
        is Clip -> (holder as ClipViewHolder).setContent(item)
        is Title -> (holder.itemView as TextView).setText(item.text)
        Hint -> (holder.itemView as TextView).setText(R.string.clipboard_hint)
    }

    private inner class ClipViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val text = view.findViewById<TextView>(R.id.clipboard_entry_text_content)
        private val image = view.findViewById<ImageView>(R.id.clipboard_entry_image_content)
        private val time = view.findViewById<TextView>(R.id.clipboard_entry_time)
        private val pin = view.findViewById<ImageView>(R.id.clipboard_entry_pinned_icon)
        private val actions = view.findViewById<View>(R.id.clipboard_entry_actions)
        private val paste = view.findViewById<ImageView>(R.id.clipboard_entry_paste)
        private val togglePin = view.findViewById<ImageView>(R.id.clipboard_entry_toggle_pin)
        private val delete = view.findViewById<ImageView>(R.id.clipboard_entry_delete)
        private val id get() = getClipId(bindingAdapterPosition)

        init {
            fun shape(color: Int) = GradientDrawable().apply { cornerRadius = this@ClipboardAdapter.cornerRadius; setColor(color) }
            view.background = RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(style.textColor, 26)),
                shape(style.panelTileColor), shape(0xFFFFFFFF.toInt()))
            view.outlineProvider = cardOutline
            view.clipToOutline = true
            view.isHapticFeedbackEnabled = false // done by keyEventListener
            text.typeface = itemTypeFace
            text.setTextColor(style.textColor)
            time.typeface = mediumTypeface
            time.setTextColor(secondaryTextColor)
            pin.setImageDrawable(style.icon(pinnedIconResId, style.textColor))
            pin.alpha = 0.7f
            actions.background = shape(style.accentColor or 0xFF000000.toInt())
            paste.setImageDrawable(style.icon(R.drawable.sym_keyboard_paste, style.accentTextColor))
            togglePin.setImageDrawable(style.icon(pinnedIconResId, style.accentTextColor))
            delete.setImageDrawable(style.icon(R.drawable.ic_clipboard_delete, style.accentTextColor))

            setTouchFeedback(view)
            view.setOnClickListener {
                // tapping outside of the actions closes them
                if (clipWithActions != null) showActions(null)
                else id?.let { keyEventListener.onKeyUp(it) }
            }
            view.setOnLongClickListener {
                AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(it.parent as View, HapticEvent.KEY_LONG_PRESS)
                showActions(id)
                id?.let { onLongPress(it) }
                true
            }
            for (action in listOf(paste, togglePin, delete)) setTouchFeedback(action)
            paste.setOnClickListener { id?.let { showActions(null); keyEventListener.onKeyUp(it) } }
            togglePin.setOnClickListener { id?.let { clipWithActions = null; clipboardHistoryManager?.toggleClipPinned(it) } }
            delete.setOnClickListener { id?.let { clipWithActions = null; removeClip(it) } }
        }

        @SuppressLint("ClickableViewAccessibility")
        private fun setTouchFeedback(view: View) = view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    id?.let { keyEventListener.onKeyDown(it) }
                    view.animate().scaleX(0.95f).scaleY(0.95f).setInterpolator(null).setDuration(80)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> springBack(view)
            }
            false
        }

        /** animates to normal size, moves a little too far like other expressive components */
        private fun springBack(view: View) {
            view.animate().scaleX(1f).scaleY(1f).alpha(1f).setInterpolator(OvershootInterpolator(2f)).setDuration(300)
        }

        fun setContent(item: Clip) {
            val entry = item.entry
            itemView.tag = entry.id
            image.setImageDrawable(null)
            image.clearColorFilter()
            text.text = null
            if (entry.filename != null) entry.setImageAndDescription(image, text)
            else text.text = entry.text?.trim()?.take(1000) // truncate displayed text for performance reasons
            val hasText = !text.text.isNullOrEmpty()
            image.isVisible = entry.filename != null
            text.isVisible = hasText
            // pictures fill the card, other files have an icon
            image.scaleType = if (hasText) ImageView.ScaleType.FIT_START else ImageView.ScaleType.CENTER_CROP
            val margin = if (hasText) 12.dpToPx(resources) else 0
            (image.layoutParams as ViewGroup.MarginLayoutParams).apply {
                height = (if (hasText) 28 else 96).dpToPx(resources)
                setMargins(margin, margin, margin, 0)
            }
            image.requestLayout()
            time.text = item.time
            time.isVisible = item.time != null && !(entry.filename != null && !hasText)
            pin.isVisible = item.pinned
            // don't write below the pin
            (text.layoutParams as ViewGroup.MarginLayoutParams).apply {
                marginStart = 12.dpToPx(resources) // both need to be set, or the other one is lost
                marginEnd = (if (item.pinned) 30 else 12).dpToPx(resources)
            }
            if (item.showActions && !actions.isVisible) {
                actions.scaleX = 0.85f
                actions.scaleY = 0.85f
                actions.alpha = 0f
                springBack(actions)
            }
            actions.isVisible = item.showActions
            togglePin.contentDescription = context.getString(if (item.pinned) R.string.clipboard_unpin else R.string.clipboard_pin)
            // an active pin can be removed
            togglePin.setImageDrawable(style.icon(if (item.pinned) R.drawable.ic_clipboard_unpin else pinnedIconResId, style.accentTextColor))
        }
    }

    companion object {
        fun getMediumTypeface(typeface: Typeface?): Typeface = when {
            typeface != null && typeface != Typeface.DEFAULT -> typeface // font selected by the user
            else -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

        fun getAge(context: Context, timestamp: Long, now: Long = System.currentTimeMillis()): String {
            val minutes = (now - timestamp) / 60_000
            return when {
                minutes < 1 -> context.getString(R.string.clipboard_time_now)
                minutes < 60 -> context.getString(R.string.clipboard_time_minutes, minutes.toInt())
                minutes < 24 * 60 -> context.getString(R.string.clipboard_time_hours, (minutes / 60).toInt())
                else -> context.getString(R.string.clipboard_time_days, (minutes / (24 * 60)).toInt())
            }
        }
    }
}
