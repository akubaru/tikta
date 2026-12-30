// SPDX-License-Identifier: GPL-3.0-only
// based on jni_swipe.cpp of LeanType-Swipe-Plugin (MIT)
#include <jni.h>
#include <string>
#include <utility>
#include <vector>
#include "swipekb/swipe_engine.hpp"
#include "swipekb/swipe_layout.hpp"

using namespace swipekb;

#define GLIDE_FN(type, name) extern "C" JNIEXPORT type JNICALL Java_helium314_keyboard_latin_gesture_GlideEngine_##name

// labels: one code point per key; boxes: center x, center y, half width, half height per key; words: "word\tfrequency\n" lines
GLIDE_FN(jlong, nativeCreate)(JNIEnv *env, jobject, jintArray labels, jfloatArray boxes, jbyteArray words) {
    const int n = env->GetArrayLength(labels);
    if (n == 0 || env->GetArrayLength(boxes) != 4 * n) return 0;
    std::vector<jint> l(n);
    std::vector<jfloat> b(4 * n);
    env->GetIntArrayRegion(labels, 0, n, l.data());
    env->GetFloatArrayRegion(boxes, 0, 4 * n, b.data());
    std::string lines(env->GetArrayLength(words), '\0');
    env->GetByteArrayRegion(words, 0, lines.size(), reinterpret_cast<jbyte *>(lines.data()));
    std::vector<SwipeKey> keys;
    for (int i = 0; i < n; ++i) keys.push_back({char32_t(l[i]), b[4 * i], b[4 * i + 1], b[4 * i + 2], b[4 * i + 3]});
    auto *engine = new SwipeEngine();
    engine->setLayout(SwipeLayout(std::move(keys)));
    engine->setWords(lines);
    if (!engine->ready()) {
        delete engine;
        return 0;
    }
    return reinterpret_cast<jlong>(engine);
}

// points: x, y (0..1 of the letter area), milliseconds per point. Returns "word\tscore" lines, best first.
GLIDE_FN(jbyteArray, nativeDecode)(JNIEnv *env, jobject, jlong handle, jfloatArray points, jfloat aspect, jint count) {
    auto *engine = reinterpret_cast<SwipeEngine *>(handle);
    std::vector<jfloat> p(env->GetArrayLength(points));
    env->GetFloatArrayRegion(points, 0, p.size(), p.data());
    std::vector<SwipePoint> trace;
    for (size_t i = 0; i + 2 < p.size(); i += 3) trace.push_back({p[i], p[i + 1], p[i + 2]});
    std::string out;
    const auto candidates = engine->decode(trace, aspect, count);
    for (const auto &c : candidates) {
        out += engine->lexicon().text(c.word);
        out += '\t';
        out += std::to_string(c.score - candidates.front().score); // relative to the best word, 0 or less
        out += '\n';
    }
    jbyteArray result = env->NewByteArray(out.size());
    if (result) env->SetByteArrayRegion(result, 0, out.size(), reinterpret_cast<const jbyte *>(out.data()));
    return result;
}

GLIDE_FN(void, nativeDestroy)(JNIEnv *, jobject, jlong handle) {
    delete reinterpret_cast<SwipeEngine *>(handle);
}
