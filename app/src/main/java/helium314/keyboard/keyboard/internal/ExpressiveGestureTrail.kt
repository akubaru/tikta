// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.internal

import android.content.res.TypedArray
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import androidx.core.graphics.ColorUtils
import helium314.keyboard.keyboard.KeyPressAnimation
import helium314.keyboard.keyboard.PointerTracker
import helium314.keyboard.keyboard.Spring
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.CoordinateUtils
import helium314.keyboard.latin.common.ResizableIntArray
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.dpToPx
import kotlin.math.ceil
import kotlin.math.hypot

/**
 *  Trail shown while gliding, in Expressive style.
 *  A smooth ribbon that gets narrow and softer at the end, with a round head that grows below the finger.
 *  Looks like in other styles if typing animations are disabled.
 */
class ExpressiveGestureTrail(private val view: View, attributes: TypedArray) : GestureTrailsDrawingPreview(attributes) {
    private val resources = view.resources
    private val color: Int
    private val tailColor: Int
    private val alpha: Int
    private val ribbonWidth = 12.dpToPx(resources).toFloat()
    private val headRadius = 10.dpToPx(resources).toFloat()
    private val haloRadius = 24.dpToPx(resources).toFloat()
    private val stepLength = 3.dpToPx(resources).toFloat()
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val headPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val strokes = ArrayList<Stroke>() // more than one if the next word is started before the trail is gone
    private var keyboardWidth = 0
    private var keyboardHeight = 0
    private var lastFrame = 0L
    private var running = false
    private val frame = Runnable { onFrame() }

    init {
        val colors = Settings.getValues().mColors
        val trailColor = colors.get(ColorType.GESTURE_TRAIL)
        alpha = (Color.alpha(trailColor) * OPACITY).toInt()
        color = trailColor or OPAQUE
        tailColor = ColorUtils.blendARGB(color, colors.get(ColorType.MAIN_BACKGROUND) or OPAQUE, 0.5f)
    }

    /** One movement of a finger. The position of the finger itself is not part of the points. */
    private inner class Stroke(val tracker: PointerTracker) {
        private val points = tracker.gestureStrokeDrawingPoints
        private val id = points.gestureStrokeId
        private val times = ResizableIntArray(CAPACITY)
        private val xs = ResizableIntArray(CAPACITY)
        private val ys = ResizableIntArray(CAPACITY)
        private val types = ResizableIntArray(0)
        private var startTime = 0L
        private val finger = CoordinateUtils.newInstance()
        private var fingerTime = 0L
        private var first = 0 // older points are not visible any more
        private var isGliding = true
        val head = Spring(0f, STIFFNESS, DAMPING).apply { target = 1f }

        fun belongsTo(other: PointerTracker) = other === tracker && other.gestureStrokeDrawingPoints.gestureStrokeId == id

        fun addPoints() {
            val isNew = times.length == 0
            points.appendPreviewStroke(times, xs, ys, types)
            if (isNew && times.length > 0) startTime = tracker.downTime - times[0]
            tracker.getLastCoordinates(finger)
        }

        /** returns whether anything is moving */
        fun step(now: Long, dt: Float): Boolean {
            if (isGliding && !(tracker.isGliding && belongsTo(tracker))) {
                isGliding = false
                head.target = 0f
            }
            if (isGliding) fingerTime = now
            while (first < times.length && progress(now - startTime - times[first]) >= 1f) first++
            val headMoves = head.step(dt, 0.005f)
            if (!isGliding && head.value < 0.1f) head.snapTo(0f) // would become negative
            return headMoves || first < times.length || progress(now - fingerTime) in 0.001f..0.999f
        }

        fun isFinished(now: Long) = !isGliding && head.value == 0f && first >= times.length && progress(now - fingerTime) >= 1f

        val isWaiting get() = isGliding

        fun drawHalo(canvas: Canvas) {
            if (head.value <= 0f) return
            headPaint.color = ColorUtils.setAlphaComponent(color, (alpha * HALO_OPACITY * head.value.coerceAtMost(1f)).toInt())
            canvas.drawCircle(CoordinateUtils.x(finger).toFloat(), CoordinateUtils.y(finger).toFloat(), haloRadius * head.value, headPaint)
        }

        fun draw(canvas: Canvas, now: Long) {
            val size = times.length - first
            // points are followed by the finger
            fun x(i: Int) = (if (i >= size) CoordinateUtils.x(finger) else xs[first + i]).toFloat()
            fun y(i: Int) = (if (i >= size) CoordinateUtils.y(finger) else ys[first + i]).toFloat()
            fun age(i: Int) = (if (i >= size) now - fingerTime else now - startTime - times[first + i]).toFloat()
            // curves from the middle of two points to the middle of the next two points, so there are no corners
            for (i in 1..size) {
                val isLast = i == size
                val fromX = if (i == 1) x(0) else (x(i - 1) + x(i)) / 2
                val fromY = if (i == 1) y(0) else (y(i - 1) + y(i)) / 2
                val fromAge = if (i == 1) age(0) else (age(i - 1) + age(i)) / 2
                val toX = if (isLast) x(i) else (x(i) + x(i + 1)) / 2
                val toY = if (isLast) y(i) else (y(i) + y(i + 1)) / 2
                val toAge = if (isLast) age(i) else (age(i) + age(i + 1)) / 2
                val length = hypot(x(i) - fromX, y(i) - fromY) + hypot(toX - x(i), toY - y(i))
                val steps = ceil(length / stepLength).toInt().coerceIn(1, 8)
                var lastX = fromX
                var lastY = fromY
                for (step in 1..steps) {
                    val t = step / steps.toFloat()
                    val a = (1 - t) * (1 - t)
                    val b = 2 * t * (1 - t)
                    val c = t * t
                    val nextX = a * fromX + b * x(i) + c * toX
                    val nextY = a * fromY + b * y(i) + c * toY
                    val p = progress((a * fromAge + b * age(i) + c * toAge).toLong())
                    val width = ribbonWidth * (1 - p * p)
                    if (width > 0.5f) {
                        linePaint.strokeWidth = width
                        linePaint.color = ColorUtils.blendARGB(color, tailColor, p)
                        canvas.drawLine(lastX, lastY, nextX, nextY, linePaint)
                    }
                    lastX = nextX
                    lastY = nextY
                }
            }
            if (head.value > 0f) {
                headPaint.color = color
                canvas.drawCircle(CoordinateUtils.x(finger).toFloat(), CoordinateUtils.y(finger).toFloat(), headRadius * head.value, headPaint)
            }
        }
    }

    /** 0 for a new part of the trail, 1 if it's gone */
    private fun progress(age: Long) =
        ((age - FADE_DELAY) / Settings.getValues().mGestureTrailFadeoutDuration.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

    override fun setKeyboardViewGeometry(originCoords: IntArray, width: Int, height: Int) {
        super.setKeyboardViewGeometry(originCoords, width, height)
        keyboardWidth = width
        keyboardHeight = height
    }

    override fun setPreviewPosition(tracker: PointerTracker) {
        if (!KeyPressAnimation.isEnabled() || !view.isAttachedToWindow) return super.setPreviewPosition(tracker)
        if (!isPreviewEnabled) return
        val stroke = strokes.lastOrNull { it.belongsTo(tracker) } ?: Stroke(tracker).also { strokes.add(it) }
        stroke.addPoints()
        invalidateDrawingView()
        if (running) return
        running = true
        lastFrame = SystemClock.uptimeMillis()
        view.postOnAnimation(frame)
    }

    private fun onFrame() {
        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrame) / 1000f).coerceIn(0f, 0.05f)
        lastFrame = now
        var active = false
        for (stroke in strokes) active = stroke.step(now, dt) or active
        active = strokes.removeAll { it.isFinished(now) } or active
        if (active) invalidateDrawingView()
        running = view.isAttachedToWindow && (active || strokes.any { it.isWaiting })
        if (running) view.postOnAnimation(frame)
        else strokes.clear()
    }

    override fun drawPreview(canvas: Canvas) {
        super.drawPreview(canvas) // does nothing if there is no trail in the normal style
        if (!isPreviewEnabled || strokes.isEmpty()) return
        val now = SystemClock.uptimeMillis()
        val top = -keyboardHeight * GestureStrokeRecognitionPoints.EXTRA_GESTURE_TRAIL_AREA_ABOVE_KEYBOARD_RATIO
        for (stroke in strokes) stroke.drawHalo(canvas)
        // parts of the trail overlap, which must not be visible
        canvas.saveLayerAlpha(-haloRadius, top, keyboardWidth + haloRadius, keyboardHeight + haloRadius, alpha)
        for (stroke in strokes) stroke.draw(canvas, now)
        canvas.restore()
    }

    override fun onDeallocateMemory() {
        super.onDeallocateMemory()
        view.removeCallbacks(frame)
        running = false
        strokes.clear()
    }

    companion object {
        private const val OPAQUE = 0xFF000000.toInt()
        private const val OPACITY = 0.85f // letters should be visible
        private const val HALO_OPACITY = 0.25f
        private const val FADE_DELAY = 100
        private const val STIFFNESS = 800f
        private const val DAMPING = 0.6f
        private const val CAPACITY = 128
    }
}
