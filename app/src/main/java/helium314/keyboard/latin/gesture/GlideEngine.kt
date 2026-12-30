// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.gesture

import helium314.keyboard.latin.utils.Log

/** Connection to the native glide typing engine, see jni/swipe */
object GlideEngine {
    /** whether the library could be loaded, nothing else may be called otherwise */
    val isAvailable = try {
        System.loadLibrary("jni_glide")
        true
    } catch (e: UnsatisfiedLinkError) {
        Log.w("GlideEngine", "could not load glide typing library: ${e.message}")
        false
    }

    external fun nativeCreate(labels: IntArray, boxes: FloatArray, words: ByteArray): Long
    external fun nativeDecode(handle: Long, points: FloatArray, aspect: Float, count: Int): ByteArray
    external fun nativeDestroy(handle: Long)
}
