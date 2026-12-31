// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

/**
 *  Empty space in the split keyboard. [left] and [right] are relative to the width of the keyboard,
 *  [spacer] is the width relative to the keys, like SettingsValues.mSplitKeyboardSpacerRelativeWidth
 */
data class SplitGap(val left: Float, val right: Float, val spacer: Float) {
    /** Moves the [left] or right side of the gap by [distance], positive makes the gap wider. [spacerAt100] is the spacer at 100% */
    fun drag(isLeft: Boolean, distance: Float, spacerAt100: Float): SplitGap {
        // all keys get smaller when the gap gets wider, so the other side moves too
        val keys = if (isLeft) left else 1 - right
        val newSpacer = (1 + spacer) * keys / (keys - distance).coerceAtLeast(0.01f) - 1
        return withSpacer(newSpacer.coerceIn(spacerAt100 * MIN_SCALE, spacerAt100 * MAX_SCALE))
    }

    private fun withSpacer(newSpacer: Float): SplitGap {
        val factor = (1 + spacer) / (1 + newSpacer)
        return SplitGap(left * factor, 1 - (1 - right) * factor, newSpacer)
    }

    companion object {
        const val MIN_SCALE = 0.5f // same as in appearance settings
        const val MAX_SCALE = 2f // same as in appearance settings

        /** returns the space that is empty in all split rows, or null if the [keyboard] is not split */
        fun find(keyboard: Keyboard, spacer: Float): SplitGap? {
            if (!keyboard.mId.isSplitLayout || spacer <= 0) return null
            val width = keyboard.mOccupiedWidth.toFloat()
            val minGap = width * spacer / (1 + spacer) / 3 // ignore normal gaps, not every row needs to be split
            val gaps = keyboard.sortedKeys.filterNot { it.isSpacer }.groupBy { it.y }.values.mapNotNull { row ->
                row.sortedBy { it.x }.zipWithNext { a, b -> (a.x + a.width).toFloat() to b.x.toFloat() }
                    .maxByOrNull { it.second - it.first }?.takeIf { it.second - it.first > minGap }
            }
            if (gaps.isEmpty()) return null
            val left = gaps.maxOf { it.first } / width
            val right = gaps.minOf { it.second } / width
            return if (left < right) SplitGap(left, right, spacer) else null
        }
    }
}
