# SPDX-License-Identifier: GPL-3.0-only
LOCAL_PATH := $(call my-dir)

GLIDE_CPPFLAGS := -std=c++20 -O3 -fvisibility=hidden -ffunction-sections -fdata-sections

ifeq ($(TARGET_ARCH_ABI), arm64-v8a)
# needs its own flags, the engine uses it only after checking the CPU
include $(CLEAR_VARS)
LOCAL_MODULE := glide_fp16
LOCAL_C_INCLUDES := $(LOCAL_PATH)/include
LOCAL_CPPFLAGS := $(GLIDE_CPPFLAGS) -march=armv8.2-a+fp16
LOCAL_SRC_FILES := src/swipe_fp16.cpp
include $(BUILD_STATIC_LIBRARY)
endif

include $(CLEAR_VARS)
LOCAL_MODULE := jni_glide
LOCAL_C_INCLUDES := $(LOCAL_PATH)/include
LOCAL_CPPFLAGS := $(GLIDE_CPPFLAGS)
LOCAL_SRC_FILES := glide_jni.cpp $(addprefix src/, \
    swipe_beam.cpp swipe_engine.cpp swipe_geo.cpp swipe_layout.cpp swipe_net.cpp)
LOCAL_LDFLAGS := -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384
ifeq ($(TARGET_ARCH_ABI), arm64-v8a)
LOCAL_STATIC_LIBRARIES := glide_fp16
endif
include $(BUILD_SHARED_LIBRARY)
