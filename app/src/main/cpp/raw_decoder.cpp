/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 only. See LICENSE. */
#include <jni.h>

#include <new>
#include <string>
#include <vector>

#include "libraw/libraw.h"

namespace {

struct ProgressData {
    JNIEnv *env;
    jobject callback;
    jmethodID onStage;
    jmethodID isCancelled;
    const char *stage;
    int startPercent;
    int endPercent;
};

struct RawContext {
    LibRaw decoder;
    int width;
    int height;
    bool developed;

    RawContext() : width(0), height(0), developed(false) {}
};

RawContext *contextFrom(jlong handle) {
    return reinterpret_cast<RawContext *>(handle);
}

bool cancelled(ProgressData *data) {
    if (data->env->ExceptionCheck()) return true;
    return data->env->CallBooleanMethod(data->callback, data->isCancelled) == JNI_TRUE
            || data->env->ExceptionCheck();
}

int onProgress(void *opaque, enum LibRaw_progress, int iteration, int expected) {
    ProgressData *data = static_cast<ProgressData *>(opaque);
    if (cancelled(data)) return 1;
    int percent = expected > 0
            ? data->startPercent + iteration * (data->endPercent - data->startPercent) / expected
            : data->startPercent;
    jstring stage = data->env->NewStringUTF(data->stage);
    if (stage == NULL) return 1;
    data->env->CallVoidMethod(data->callback, data->onStage, stage, percent);
    data->env->DeleteLocalRef(stage);
    return cancelled(data) ? 1 : 0;
}

void throwException(JNIEnv *env, const char *className, const std::string &message) {
    if (env->ExceptionCheck()) return;
    jclass exceptionClass = env->FindClass(className);
    if (exceptionClass != NULL) {
        env->ThrowNew(exceptionClass, message.c_str());
        env->DeleteLocalRef(exceptionClass);
    }
}

bool initializeProgress(JNIEnv *env, jobject callback, ProgressData *data) {
    jclass callbackClass = env->GetObjectClass(callback);
    if (callbackClass == NULL) return false;
    data->env = env;
    data->callback = callback;
    data->onStage = env->GetMethodID(callbackClass, "onStage", "(Ljava/lang/String;I)V");
    data->isCancelled = env->GetMethodID(callbackClass, "isCancelled", "()Z");
    data->stage = "Reading RAW";
    data->startPercent = 2;
    data->endPercent = 4;
    env->DeleteLocalRef(callbackClass);
    return data->onStage != NULL && data->isCancelled != NULL;
}

} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_org_darkroom_RawDecoder_nativeOpen(JNIEnv *env, jclass, jstring path, jobject callback,
        jboolean halfSize) {
    if (path == NULL || callback == NULL) {
        throwException(env, "java/io/IOException", "Missing RAW decoder input");
        return 0;
    }

    ProgressData progress;
    if (!initializeProgress(env, callback, &progress)) return 0;

    const char *pathChars = env->GetStringUTFChars(path, NULL);
    if (pathChars == NULL) return 0;
    RawContext *context = new (std::nothrow) RawContext();
    if (context == NULL) {
        env->ReleaseStringUTFChars(path, pathChars);
        throwException(env, "java/io/IOException", "Not enough memory to start RAW decoder");
        return 0;
    }

    context->decoder.set_progress_handler(onProgress, &progress);
    int result = context->decoder.open_file(pathChars);
    env->ReleaseStringUTFChars(path, pathChars);
    if (result == LIBRAW_SUCCESS && !env->ExceptionCheck()) {
        progress.stage = "Unpacking RAW";
        progress.startPercent = 4;
        progress.endPercent = 7;
        context->decoder.imgdata.params.use_camera_wb = 1;
        context->decoder.imgdata.params.no_auto_bright = 1;
        context->decoder.imgdata.params.output_color = 1;
        context->decoder.imgdata.params.output_bps = 8;
        context->decoder.imgdata.params.user_qual = 0;
        context->decoder.imgdata.params.user_flip = 1;
        context->decoder.imgdata.params.half_size = halfSize == JNI_TRUE ? 1 : 0;
        result = context->decoder.unpack();
    }

    if (env->ExceptionCheck()) {
        delete context;
        return 0;
    }
    if (result == LIBRAW_CANCELLED_BY_CALLBACK || cancelled(&progress)) {
        delete context;
        if (!env->ExceptionCheck()) {
            throwException(env, "java/lang/InterruptedException", "RAW development cancelled");
        }
        return 0;
    }
    if (result != LIBRAW_SUCCESS) {
        std::string message = "RAW decode failed: ";
        message += LibRaw::strerror(result);
        throwException(env, "java/io/IOException", message);
        delete context;
        return 0;
    }

    jstring stage = env->NewStringUTF("Demosaicing RAW");
    if (stage != NULL) {
        env->CallVoidMethod(callback, progress.onStage, stage, 8);
        env->DeleteLocalRef(stage);
    }
    if (env->ExceptionCheck() || cancelled(&progress)) {
        delete context;
        if (!env->ExceptionCheck()) {
            throwException(env, "java/lang/InterruptedException", "RAW development cancelled");
        }
        return 0;
    }

    return reinterpret_cast<jlong>(context);
}

extern "C" JNIEXPORT jint JNICALL
Java_org_darkroom_RawDecoder_nativeGetWidth(JNIEnv *, jclass, jlong handle) {
    RawContext *context = contextFrom(handle);
    return context == NULL ? 0 : context->width;
}

extern "C" JNIEXPORT jint JNICALL
Java_org_darkroom_RawDecoder_nativeGetHeight(JNIEnv *, jclass, jlong handle) {
    RawContext *context = contextFrom(handle);
    return context == NULL ? 0 : context->height;
}

extern "C" JNIEXPORT void JNICALL
Java_org_darkroom_RawDecoder_nativeDevelop(JNIEnv *env, jclass, jlong handle, jobject callback) {
    RawContext *context = contextFrom(handle);
    if (context == NULL || callback == NULL) {
        throwException(env, "java/io/IOException", "RAW decoder is not open");
        return;
    }

    ProgressData progress;
    if (!initializeProgress(env, callback, &progress)) return;
    progress.stage = "Demosaicing RAW";
    progress.startPercent = 8;
    progress.endPercent = 9;
    context->decoder.set_progress_handler(onProgress, &progress);
    int result = context->decoder.dcraw_process();
    if (env->ExceptionCheck()) return;
    if (cancelled(&progress) || result == LIBRAW_CANCELLED_BY_CALLBACK) {
        throwException(env, "java/lang/InterruptedException", "RAW development cancelled");
        return;
    }
    if (result != LIBRAW_SUCCESS) {
        std::string message = "RAW demosaic failed: ";
        message += LibRaw::strerror(result);
        throwException(env, "java/io/IOException", message);
        return;
    }

    context->width = context->decoder.imgdata.sizes.width;
    context->height = context->decoder.imgdata.sizes.height;
    context->developed = context->decoder.imgdata.image != NULL
            && context->decoder.imgdata.color.curve != NULL
            && context->width > 0 && context->height > 0;
    if (!context->developed) {
        throwException(env, "java/io/IOException", "RAW decoder returned an empty image");
        return;
    }
    jstring stage = env->NewStringUTF("Demosaicing RAW");
    if (stage != NULL) {
        env->CallVoidMethod(callback, progress.onStage, stage, 9);
        env->DeleteLocalRef(stage);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_org_darkroom_RawDecoder_nativeReadRows(JNIEnv *env, jclass, jlong handle,
        jint top, jint rows, jintArray pixels) {
    RawContext *context = contextFrom(handle);
    if (context == NULL || !context->developed || pixels == NULL || top < 0 || rows < 1
            || top > context->height - rows) {
        throwException(env, "java/io/IOException", "Invalid RAW image row range");
        return;
    }

    jlong needed = static_cast<jlong>(context->width) * rows;
    if (needed > env->GetArrayLength(pixels)) {
        throwException(env, "java/io/IOException", "RAW row buffer is too small");
        return;
    }

    int colors = context->decoder.imgdata.idata.colors;
    if (colors != 1 && colors < 3) {
        throwException(env, "java/io/IOException", "RAW decoder returned unsupported color data");
        return;
    }

    try {
        std::vector<jint> output(static_cast<size_t>(needed));
        ushort (*image)[4] = context->decoder.imgdata.image;
        const ushort *curve = context->decoder.imgdata.color.curve;
        for (int y = 0; y < rows; ++y) {
            size_t source = static_cast<size_t>(top + y) * context->width;
            size_t target = static_cast<size_t>(y) * context->width;
            for (int x = 0; x < context->width; ++x) {
                const ushort *pixel = image[source + x];
                int red = curve[pixel[0]] >> 8;
                int green = curve[pixel[colors > 1 ? 1 : 0]] >> 8;
                int blue = curve[pixel[colors > 2 ? 2 : 0]] >> 8;
                output[target + x] = static_cast<jint>(0xff000000u
                        | (static_cast<unsigned>(red) << 16)
                        | (static_cast<unsigned>(green) << 8)
                        | static_cast<unsigned>(blue));
            }
        }
        env->SetIntArrayRegion(pixels, 0, static_cast<jsize>(needed), output.data());
    } catch (const std::bad_alloc &) {
        throwException(env, "java/io/IOException", "Not enough memory to read RAW image rows");
    }
}

extern "C" JNIEXPORT void JNICALL
Java_org_darkroom_RawDecoder_nativeClose(JNIEnv *, jclass, jlong handle) {
    delete contextFrom(handle);
}
