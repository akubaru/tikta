// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.isVisible
import helium314.keyboard.event.Event
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.ExpressivePopup
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.KeyboardTypeface
import helium314.keyboard.keyboard.Spring
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.R
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.dpToPx
import java.text.BreakIterator
import java.text.Normalizer
import kotlin.math.min

/**
 *  Searching for emojis as part of the keyboard: the search field is at the position of the emoji categories, the
 *  results are in a row between it and the letters. Typed text goes to the field instead of the app.
 */
internal class EmojiKeyboardSearch(private val inputView: ViewGroup, private val host: Host) {
    interface Host {
        /** puts an emoji in the text field of the app */
        fun onEmojiSelected(emoji: String)
        /** back to the emojis */
        fun onSearchClosed()
        fun onOpenDictionarySettings()
    }

    private val context = inputView.findViewById<View>(R.id.emoji_tab_strip).context
    private val colors = Settings.getValues().mColors
    private val frame = inputView.findViewById<ViewGroup>(R.id.main_keyboard_frame)
    private val stripContainer = inputView.findViewById<ViewGroup>(R.id.strip_container)
    private val textColor = colors.get(ColorType.EMOJI_SEARCH_TEXT) or OPAQUE
    private val messageColor = colors.get(ColorType.EMOJI_KEY_TEXT) or OPAQUE

    private val queryView = QueryView(context)
    private val clearButton = createButton(R.drawable.ic_expressive_close, R.string.delete) { setQuery("") }
    private val field = LinearLayout(context).apply {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        isClickable = true // the compact field is below
        setPadding(dp(6), 0, dp(6), 0)
        addView(createButton(R.drawable.ic_expressive_arrow_back, R.string.spoken_description_action_previous) { host.onSearchClosed() },
            LinearLayout.LayoutParams(dp(44), MATCH_PARENT))
        addView(queryView, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        addView(clearButton, LinearLayout.LayoutParams(dp(44), MATCH_PARENT))
        visibility = View.GONE
    }
    private val scrollView = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        isHorizontalFadingEdgeEnabled = true // shows that there is more
        setFadingEdgeLength(dp(32))
    }
    private val nothingFound = createText(R.string.emoji_search_nothing_found)
    private val dictionaryMissing = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), 0, dp(10), 0)
        addView(createText(R.string.emoji_search_needs_dictionary).apply { maxLines = 2 }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val accent = colors.get(ColorType.EMOJI_CATEGORY_SELECTED) or OPAQUE
        addView(createText(R.string.dictionary_settings_category).apply {
            setTextColor(ExpressivePopup.contrastingColor(accent))
            background = GradientDrawable().apply {
                setColor(accent)
                cornerRadius = dp(18).toFloat()
            }
            gravity = Gravity.CENTER
            setPadding(dp(16), 0, dp(16), 0)
            setOnClickListener { host.onOpenDictionarySettings() }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(36)).apply { marginStart = dp(10) })
    }
    private val messages = listOf(nothingFound, dictionaryMissing)
    /** contains the results */
    private val row = FrameLayout(context).apply {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        addView(scrollView, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(nothingFound, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        addView(dictionaryMissing, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        visibility = View.GONE
    }
    private var keyboard: EmojiSearchKeyboard? = null
    private var bar: ExpressiveEmojiSearchBar? = null
    private var rowHeight = 0

    var isActive = false
        private set
    var query = ""
        private set

    /** 0: the row is hidden, 1: it's fully visible */
    private val slide = Spring(0f, 420f, 1f)
    private val change = Spring(1f, 500f, 0.65f)
    private var running = false
    private var lastFrame = 0L
    private val onFrame = Runnable { onFrame() }

    init {
        stripContainer.addView(field, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        frame.addView(row, frame.indexOfChild(stripContainer) + 1, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        messages.forEach { it.visibility = View.GONE }
        // the animation of the suggestions includes the bounds of all parents, this would move the entire keyboard when adding the row
        disableParentAnimation(inputView.findViewById(R.id.suggestion_strip_view))
    }

    private fun disableParentAnimation(view: View) {
        if (view !is ViewGroup) return
        view.layoutTransition?.setAnimateParentHierarchy(false)
        for (i in 0..<view.childCount) disableParentAnimation(view.getChildAt(i))
    }

    /** space above the keyboard that is necessary in addition to the strip */
    val height get() = if (isActive) rowHeight else 0

    /** how far the keyboard is moved up, because a floating keyboard would grow downwards */
    val floatingShift get() = if (isActive) calculateFloatingShift() else 0

    private fun calculateFloatingShift(): Int {
        if (!Settings.getValues().mIsFloatingKeyboard) return 0
        val top = (inputView.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
        return min(rowHeight, top)
    }

    fun start(searchBar: ExpressiveEmojiSearchBar) {
        if (isActive) return
        isActive = true
        bar = searchBar
        if (keyboard?.width.let { it == null || it != EmojiSearchKeyboard.currentWidth(context) }) createKeyboard()
        query = ""
        queryView.text = ""
        clearButton.visibility = View.INVISIBLE
        searchBar.open(field)
        row.visibility = View.VISIBLE
        search(false)
        if (Settings.getValues().mIsFloatingKeyboard) slide.snapTo(1f)
        slide.target = 1f
        startAnimation()
    }

    /** hides everything that belongs to the search, the caller needs to show a different keyboard */
    fun stop(animate: Boolean) {
        if (!isActive) return
        isActive = false
        slide.target = 0f
        queryView.stop()
        if (Settings.getValues().mIsFloatingKeyboard || !animate) slide.snapTo(0f)
        if (!animate) bar?.close()
        startAnimation()
    }

    /** must be called after showing a keyboard, because this usually shows the suggestions */
    fun updateStrip() {
        row.setPadding(stripContainer.paddingLeft, 0, stripContainer.paddingRight, 0)
    }

    private fun createKeyboard() {
        val new = EmojiSearchKeyboard(context, null)
        new.view.background = Color.TRANSPARENT.toDrawable()
        new.view.setEmojiViewCallback(object : EmojiViewCallback {
            override fun onPressKey(key: Key) = feedback()
            override fun onReleaseKey(key: Key) = select(key)
            override fun getDescription(emoji: String) = EmojiSearchActivity.getEmojiDescription(emoji)
            override fun onRemoveRecentsKey(key: Key) {}
        })
        scrollView.removeAllViews()
        scrollView.addView(new.view)
        new.view.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        rowHeight = new.view.measuredHeight
        row.layoutParams = row.layoutParams.apply { height = rowHeight }
        keyboard = new
    }

    private fun select(key: Key) {
        if (!isActive) return // released after closing
        val emoji = EmojiSearchKeyboard.getEmoji(key) ?: return
        if (!Settings.getValues().mIncognitoModeEnabled) RecentEmojis.add(emoji)
        host.onEmojiSelected(emoji)
    }

    private fun feedback() = AudioAndHapticFeedbackManager.getInstance()
        .performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, inputView, HapticEvent.KEY_PRESS)

    /** Text and deleting is for the search. Returns false if the event does not belong to the search. */
    fun onEvent(event: Event): Boolean {
        if (event.isFunctionalKeyEvent) {
            if (event.keyCode != KeyCode.DELETE) return false
            delete(1)
        } else if (event.codePoint == Constants.CODE_ENTER) {
            val key = keyboard?.firstKey
            if (key == null || query.isBlank()) return true
            select(key)
            host.onSearchClosed()
        } else {
            append(Character.toString(event.codePoint))
        }
        return true
    }

    fun append(text: String) {
        if (text.isBlank() && (query.isEmpty() || query.endsWith(' '))) return
        setQuery(Normalizer.normalize(query + text.replace('\n', ' '), Normalizer.Form.NFC))
    }

    /** for glide typing */
    fun appendWord(word: String) = append(if (query.isEmpty() || query.endsWith(' ')) word else " $word")

    fun delete(count: Int) {
        var end = query.length
        val characters = BreakIterator.getCharacterInstance().apply { setText(query) }
        repeat(count) { if (end > 0) end = characters.preceding(end) }
        setQuery(query.substring(0, end))
    }

    private fun setQuery(newQuery: String) {
        if (query == newQuery) return
        query = newQuery
        queryView.text = newQuery
        setVisible(clearButton, newQuery.isNotEmpty())
        search(true)
    }

    /** to be called if the language changed */
    fun updateResults() {
        if (isActive) search(true)
    }

    private fun search(animate: Boolean) {
        val hasDictionary = EmojiSearchActivity.prepareDictionary(context)
        val emojis = when {
            !hasDictionary -> emptyList()
            query.isBlank() -> RecentEmojis.get().take(SuggestedWords.MAX_SUGGESTIONS)
            else -> EmojiSearchActivity.findEmojis(query.trim())
        }
        if (keyboard!!.setEmojis(emojis)) {
            keyboard!!.view.requestLayout()
            scrollView.scrollTo(0, 0)
            if (animate) {
                change.snapTo(0f)
                change.target = 1f
                startAnimation()
            }
        }
        setVisible(dictionaryMissing, !hasDictionary)
        setVisible(nothingFound, hasDictionary && emojis.isEmpty() && query.isNotBlank())
    }

    private fun setVisible(view: View, visible: Boolean) {
        val hidden = if (view === clearButton) View.INVISIBLE else View.GONE // the text should not move
        if (view.tag == visible || view.tag == null && view.isVisible == visible) return
        view.tag = visible
        view.animate().cancel()
        if (!ExpressivePopup.animationsEnabled()) {
            view.visibility = if (visible) View.VISIBLE else hidden
            return
        }
        if (visible) {
            if (!view.isVisible) {
                view.alpha = 0f
                view.scaleX = 0.7f
                view.scaleY = 0.7f
            }
            view.visibility = View.VISIBLE
            view.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(OvershootInterpolator(1.5f)).withEndAction(null)
        } else {
            view.animate().alpha(0f).scaleX(0.7f).scaleY(0.7f).setDuration(120).setInterpolator(null)
                .withEndAction { view.visibility = hidden }
        }
    }

    private fun startAnimation() {
        if (!ExpressivePopup.animationsEnabled()) {
            slide.snapTo(slide.target)
            change.snapTo(change.target)
        } else if (!running) {
            running = true
            lastFrame = SystemClock.uptimeMillis()
            frame.postOnAnimation(onFrame)
        }
        update()
    }

    private fun onFrame() {
        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrame) / 1000f).coerceIn(0f, 0.05f)
        lastFrame = now
        val sliding = slide.step(dt, 0.002f)
        running = (change.step(dt, 0.002f) || sliding) && frame.isAttachedToWindow
        if (running) {
            frame.postOnAnimation(onFrame)
        } else {
            slide.snapTo(slide.target)
            change.snapTo(change.target)
        }
        update()
    }

    /**
     *  The row has its full size immediately, otherwise the app would need to adjust its size in every frame.
     *  So the top of the keyboard moves up, while everything below the row stays at its position.
     */
    private fun update() {
        val progress = slide.value.coerceIn(0f, 1f)
        if (!isActive && progress == 0f) {
            row.visibility = View.GONE
            frame.translationY = 0f
            moveKeyboard(0f)
            return
        }
        val hidden = (1 - progress) * rowHeight
        frame.translationY = hidden - floatingShift
        moveKeyboard(-hidden)
        row.alpha = progress
        scrollView.alpha = (0.4f + 0.6f * change.value).coerceIn(0f, 1f) // never invisible, the old results are already gone
        val scale = 0.85f + 0.15f * change.value
        scrollView.scaleX = scale
        scrollView.scaleY = scale
    }

    private fun moveKeyboard(distance: Float) {
        for (i in frame.indexOfChild(row) + 1..<frame.childCount) frame.getChildAt(i).translationY = distance
    }

    private fun createButton(icon: Int, description: Int, onClick: () -> Unit) = ImageButton(context).apply {
        setImageResource(icon)
        colorFilter = PorterDuffColorFilter(textColor, PorterDuff.Mode.SRC_IN)
        contentDescription = context.getString(description)
        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        setPadding(dp(12), dp(10), dp(12), dp(10))
        val ripple = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
        setBackgroundResource(ripple.resourceId)
        setOnClickListener {
            feedback()
            onClick()
        }
    }

    private fun createText(text: Int) = TextView(context).apply {
        setText(text)
        setTextColor(messageColor)
        textSize = 14f
        KeyboardTypeface.customTypeface()?.let { typeface = it }
    }

    private fun dp(dp: Int) = dp.dpToPx(context.resources)

    /** Text with a cursor at the end, which is always visible. There is no focus in the keyboard, so a text field can't be used. */
    @SuppressLint("ViewConstructor")
    private inner class QueryView(context: Context) : View(context) {
        private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = 16 * resources.displayMetrics.density * resources.configuration.fontScale.coerceAtMost(1.3f)
            KeyboardTypeface.customTypeface()?.let { typeface = it }
        }
        private val hint = context.getString(R.string.emoji_search_title)
        private var cursorVisible = true
        private val blink = object : Runnable {
            override fun run() {
                cursorVisible = !cursorVisible
                invalidate()
                postDelayed(this, 500)
            }
        }

        var text = ""
            set(value) {
                field = value
                contentDescription = value.ifEmpty { hint }
                cursorVisible = true
                removeCallbacks(blink)
                postDelayed(blink, 500)
                invalidate()
            }

        fun stop() = removeCallbacks(blink)

        override fun onDetachedFromWindow() {
            super.onDetachedFromWindow()
            stop()
        }

        override fun onDraw(canvas: Canvas) {
            val shown = text.ifEmpty { hint }
            val rtl = TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(shown, 0, shown.length)
            val textWidth = paint.measureText(shown)
            val cursorWidth = dp(2).toFloat()
            val space = width - 2 * cursorWidth
            val left = when {
                rtl -> if (textWidth > space) 2 * cursorWidth else width - textWidth - if (text.isEmpty()) 3 * cursorWidth else 0f
                text.isEmpty() -> 3 * cursorWidth
                else -> min(0f, space - textWidth)
            }
            val baseline = height / 2f - (paint.ascent() + paint.descent()) / 2
            paint.alpha = if (text.isEmpty()) 190 else 255
            canvas.save()
            canvas.clipRect(0, 0, width, height)
            canvas.drawText(shown, left, baseline, paint)
            if (cursorVisible) {
                paint.alpha = 255
                val x = when {
                    text.isEmpty() -> if (rtl) width - cursorWidth else 0f
                    rtl -> left - 2 * cursorWidth
                    else -> left + textWidth + cursorWidth
                }
                canvas.drawRoundRect(x, height / 2f - dp(10), x + cursorWidth, height / 2f + dp(10), cursorWidth, cursorWidth, paint)
            }
            canvas.restore()
        }
    }

    companion object {
        private const val OPAQUE = 0xFF000000.toInt()

        /** to be called after replacing the visible keyboard [view] */
        @JvmStatic
        fun fadeIn(view: View) {
            view.animate().cancel()
            if (!ExpressivePopup.animationsEnabled()) return
            view.alpha = 0f
            view.animate().alpha(1f).setDuration(200).setInterpolator(null)
        }
    }
}
