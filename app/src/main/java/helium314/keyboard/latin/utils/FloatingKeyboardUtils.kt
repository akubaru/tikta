package helium314.keyboard.latin.utils

import android.content.Context
import android.content.res.Resources
import android.graphics.Outline
import android.graphics.Rect
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import helium314.keyboard.keyboard.FloatingBounds
import helium314.keyboard.keyboard.FloatingHandleBar
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.R
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.defaultFloatingHeight
import helium314.keyboard.latin.settings.defaultFloatingWidth
import helium314.keyboard.latin.settings.setFloatingSize

object FloatingKeyboardUtils {
    private val TAG = this::class.java.simpleName
    private val windowFrame = Rect()
    private var extraHeight = 0f

    @JvmStatic
    fun setFloating(view: View?) {
        val lp = view?.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        view.getWindowVisibleDisplayFrame(windowFrame)
        // On Android 15+ (edge-to-edge) getWindowVisibleDisplayFrame includes the area behind the navbar, so we remove it here
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            val navBarBottom = ViewCompat.getRootWindowInsets(view)
                ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
            windowFrame.bottom -= navBarBottom
        }
        extraHeight = getSuggestionStripHeight(view.resources) + getFloatingHandleHeight(view.resources)
        val (x, y) = readPosition(
            view.context,
            windowFrame.right - windowFrame.left - Settings.getValues().mFloatingWidth,
            windowFrame.bottom - windowFrame.top - extraHeight.toInt() - Settings.getValues().mFloatingHeight
        )
        if (DebugFlags.DEBUG_ENABLED)
            Log.d(TAG, "place floating view at $x, $y, width ${Settings.getValues().mFloatingWidth}, height ${Settings.getValues().mFloatingHeight}")
        ViewLayoutUtils.placeViewAt(view, x, y, Settings.getValues().mFloatingWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
        (lp as? FrameLayout.LayoutParams)?.gravity = Gravity.TOP or Gravity.LEFT // margins are ignored in right to left languages otherwise
        view.requestLayout()
        setCardStyle(view, true)
        view.findViewById<View>(R.id.float_handle_container)?.isVisible = true
    }

    @JvmStatic
    fun disableFloating(view: View?) {
        val lp = view?.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (lp.width == ViewGroup.LayoutParams.MATCH_PARENT) return // not floating
        if (DebugFlags.DEBUG_ENABLED)
            Log.d(TAG, "disable floating view")
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT
        lp.leftMargin = 0
        lp.topMargin = 0
        view.findViewById<View>(R.id.float_handle_container)?.isGone = true
        FloatingHandleBar.close(view)
        setCardStyle(view, false)
        view.requestLayout()
    }

    @JvmStatic
    fun getFloatingHandleHeight(resources: Resources) = resources.getDimension(R.dimen.config_floating_handle_height)

    @JvmStatic
    fun readPosition(context: Context, maxX: Int, maxY: Int): Pair<Int, Int> {
        // got a crash report where max was < 0 -> probably some crap like visibleDisplayFrame size 0
        val maxX = maxX.coerceAtLeast(0)
        val maxY = maxY.coerceAtLeast(0)
        val width = context.resources.displayMetrics.widthPixels
        val x = context.prefs().getInt(Settings.PREF_FLOATING_POS_X_PREFIX + width, maxX / 2)
        val y = context.prefs().getInt(Settings.PREF_FLOATING_POS_Y_PREFIX + width, (maxY - 80.dpToPx(context.resources)).coerceAtLeast(0))
        if (x > maxX || y > maxY)
            savePosition(context, maxX, maxY)
        return x.coerceIn(0, maxX) to y.coerceIn(0, maxY)
    }

    private fun savePosition(context: Context, x: Int, y: Int) {
        val width = context.resources.displayMetrics.widthPixels
        context.prefs().edit {
            putInt(Settings.PREF_FLOATING_POS_X_PREFIX + width, x)
            putInt(Settings.PREF_FLOATING_POS_Y_PREFIX + width, y)
        }
    }

    private fun getSuggestionStripHeight(resources: Resources) =
        if (Settings.getValues().mToolbarMode == ToolbarMode.HIDDEN) 0
        else resources.getDimension(R.dimen.config_suggestions_strip_height).toInt()

    @JvmStatic
    fun getBounds(view: View): FloatingBounds {
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams
        val sv = Settings.getValues()
        return FloatingBounds(lp?.leftMargin?.toFloat() ?: 0f, lp?.topMargin?.toFloat() ?: 0f, sv.mFloatingWidth.toFloat(), sv.mFloatingHeight.toFloat())
    }

    fun getLimits(resources: Resources): FloatingBounds.Limits {
        val areaWidth = (windowFrame.right - windowFrame.left).toFloat()
        val areaHeight = (windowFrame.bottom - windowFrame.top).toFloat()
        // min size should be independent of orientation
        val minWidth = minOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels) * 0.45f
        return FloatingBounds.Limits(areaWidth, areaHeight, extraHeight, minWidth, areaWidth * 0.94f, minWidth * 0.5f, areaHeight * 0.6f)
    }

    /** moves the view without storing the position */
    fun moveTo(view: View, bounds: FloatingBounds) {
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        lp.leftMargin = bounds.x.toInt()
        lp.topMargin = bounds.y.toInt()
        view.layoutParams = lp // to update immediately
    }

    fun savePosition(context: Context, bounds: FloatingBounds) = savePosition(context, bounds.x.toInt(), bounds.y.toInt())

    /** changes size and position, and reloads the keyboard */
    fun setBounds(context: Context, bounds: FloatingBounds) {
        savePosition(context, bounds)
        setFloatingSize(context, bounds.width.toInt(), bounds.height.toInt())
        // updating the window is done in setFloating, called when loading the keyboard
        KeyboardSwitcher.getInstance().reloadKeyboard()
    }

    fun resetSize(context: Context) = KeyboardSwitcher.getInstance().animateChange(true) {
        setFloatingSize(context, defaultFloatingWidth(context), defaultFloatingHeight(context))
        KeyboardSwitcher.getInstance().reloadKeyboard()
    }

    private fun setCardStyle(view: View, floating: Boolean) {
        val frame = view.findViewById<View>(R.id.main_keyboard_frame) ?: return
        // shadow and animations are outside of the view
        (view as? ViewGroup)?.clipChildren = !floating
        (view.parent as? ViewGroup)?.clipChildren = false
        frame.outlineProvider = if (floating) cardOutline else ViewOutlineProvider.BACKGROUND
        frame.clipToOutline = floating
        frame.elevation = if (floating) 6.dpToPx(view.resources).toFloat() else 0f
        // the navigation bar is not below the keys when floating
        for (id in intArrayOf(R.id.keyboard_view, R.id.emoji_palettes_view, R.id.clipboard_history_view)) {
            val v = view.findViewById<View>(id) ?: continue
            v.fitsSystemWindows = !floating
            if (floating) v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, 0)
        }
        if (!floating) view.requestApplyInsets()
    }

    private val cardOutline = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) =
            outline.setRoundRect(0, 0, view.width, view.height, 20.dpToPx(view.resources).toFloat())
    }

    /** distance from the corner in dp where resizing can be started */
    const val CORNER_REACH = 26
}
