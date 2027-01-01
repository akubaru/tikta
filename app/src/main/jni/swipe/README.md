# Glide typing engine

`src/` and `include/` are unmodified copies of the engine in [LeanType-Swipe-Plugin](https://github.com/LeanBitLab/LeanType-Swipe-Plugin) (commit 8e6a8fc, `plugin/app/src/main/cpp/engine`), which is a modified version of [OpenSwipe](https://github.com/itsdestin/openswipe) by Destin Moss. Both are MIT licensed, see `LICENSE`. The license is also part of the APK (`assets/licenses/glide_engine.txt`).

Tikta only uses the shape matching: the path of the finger is compared with the words of the installed dictionaries. This works for every language without training data. The neural network of the engine needs a separate model file, which is not included.

`glide_jni.cpp` connects the engine to `GlideEngine.kt`.
