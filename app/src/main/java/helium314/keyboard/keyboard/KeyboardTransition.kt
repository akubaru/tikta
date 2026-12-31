// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.view.View
import android.view.animation.PathInterpolator
import androidx.core.view.doOnPreDraw

/** Moves and scales views from their old to their new position after changing the layout. */
object KeyboardTransition {
    private const val DURATION = 280L

    @JvmStatic
    fun run(views: List<View>, change: Runnable) {
        val root = views.firstOrNull { it.isShown && it.width > 0 }
        if (root == null) {
            change.run()
            return
        }
        // may still be moving
        val old = views.map { if (it.isShown) Bounds(it) else null }
        views.forEach { it.reset() }
        change.run()
        root.doOnPreDraw {
            views.forEachIndexed { i, view -> old[i]?.let { animate(view, it) } }
        }
        root.requestLayout()
        root.invalidate()
    }

    private fun animate(view: View, old: Bounds) {
        view.reset()
        val new = Bounds(view)
        if (!view.isShown || new == old || new.width <= 0 || new.height <= 0 || old.width <= 0 || old.height <= 0) return
        view.pivotX = 0f
        view.pivotY = 0f
        view.scaleX = old.width / new.width
        view.scaleY = old.height / new.height
        view.translationX = old.x - new.x
        view.translationY = old.y - new.y
        view.animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
            .setDuration(DURATION).setInterpolator(PathInterpolator(0.2f, 0f, 0f, 1f))
    }

    private fun View.reset() {
        animate().cancel()
        scaleX = 1f
        scaleY = 1f
        translationX = 0f
        translationY = 0f
    }

    private data class Bounds(val x: Float, val y: Float, val width: Float, val height: Float) {
        constructor(view: View) : this(view, IntArray(2).also { view.getLocationInWindow(it) })
        private constructor(view: View, location: IntArray) :
            this(location[0].toFloat(), location[1].toFloat(), view.width * view.scaleX, view.height * view.scaleY)
    }
}
