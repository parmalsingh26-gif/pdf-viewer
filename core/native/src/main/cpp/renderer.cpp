#include <jni.h>
#include <memory>
#include <string>

extern "C" JNIEXPORT jlong JNICALL
Java_com_omnidoc_core_nativebridge_NativeRenderBridge_openDocument(
        JNIEnv *env,
        jobject,
        jstring path) {
    (void) env;
    (void) path;
    // Placeholder native document handle.
    return 1L;
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_omnidoc_core_nativebridge_NativeRenderBridge_renderPage(
        JNIEnv *env,
        jobject,
        jlong handle,
        jint page,
        jint width,
        jint height) {
    (void) handle;
    (void) page;
    const int size = width * height;
    jintArray out = env->NewIntArray(size);
    if (out == nullptr) return nullptr;
    std::unique_ptr<jint[]> buffer(new jint[size]);
    for (int i = 0; i < size; ++i) {
        buffer[i] = 0xFFFFFFFF;
    }
    env->SetIntArrayRegion(out, 0, size, buffer.get());
    return out;
}

extern "C" JNIEXPORT void JNICALL
Java_com_omnidoc_core_nativebridge_NativeRenderBridge_closeDocument(
        JNIEnv *,
        jobject,
        jlong) {
}
