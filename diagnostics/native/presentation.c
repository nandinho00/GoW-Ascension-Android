#include <android/native_window_jni.h>
#include <jni.h>
#include <stdio.h>

#include "rsx_vulkan_backend.h"

/* All three calls are serialized on the Activity's render worker. */
static ANativeWindow* window;
/* Required by the synthetic host stubs. The presentation path does not access guest VM. */
uint8_t* vm_base;

JNIEXPORT jboolean JNICALL
Java_com_nandogaming_ascension_diagnostics_PresentationActivity_open(
    JNIEnv* env, jclass type, jobject surface, jint trace_fd)
{
    (void)type;
    rsx_vulkan_android_set_trace_fd(trace_fd);
    dprintf(trace_fd, "ANativeWindow_fromSurface: begin\n");
    window = ANativeWindow_fromSurface(env, surface);
    if (!window) {
        dprintf(trace_fd, "ANativeWindow_fromSurface: null\n");
        rsx_vulkan_android_set_trace_fd(-1);
        return JNI_FALSE;
    }
    dprintf(trace_fd, "ANativeWindow: %dx%d format=%d\n", ANativeWindow_getWidth(window),
            ANativeWindow_getHeight(window), ANativeWindow_getFormat(window));
    if (!rsx_vulkan_android_init(window, NULL)) return JNI_TRUE;
    ANativeWindow_release(window);
    window = NULL;
    rsx_vulkan_android_set_trace_fd(-1);
    return JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_nandogaming_ascension_diagnostics_PresentationActivity_frame(
    JNIEnv* env, jclass type, jint argb)
{
    (void)env; (void)type;
    return rsx_vulkan_android_frame((u32)argb);
}

JNIEXPORT jlong JNICALL
Java_com_nandogaming_ascension_diagnostics_PresentationActivity_allocated(
    JNIEnv* env, jclass type)
{
    (void)env; (void)type;
    return (jlong)rsx_vulkan_android_allocated();
}

JNIEXPORT void JNICALL
Java_com_nandogaming_ascension_diagnostics_PresentationActivity_close(
    JNIEnv* env, jclass type)
{
    (void)env; (void)type;
    if (!window) return;
    rsx_vulkan_backend_shutdown();
    ANativeWindow_release(window);
    window = NULL;
    rsx_vulkan_android_set_trace_fd(-1);
}
