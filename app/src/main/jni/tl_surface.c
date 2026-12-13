/*
 * The size of a Surface's buffers, set from the side that draws into it.
 *
 * SurfaceHolder.setFixedSize changes the buffers' size at once but the scale that fits them to
 * the view only with the window's next frame, so for as long as the main thread is busy a smaller
 * buffer shows unscaled in the view's corner. Set here, each buffer carries "scale me to the
 * window" itself, and the view's own geometry never changes.
 */
#include <jni.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>

/* width and height 0: the window's own size again. Returns 0, or a negative error. */
JNIEXPORT jint JNICALL
Java_com_termux_app_chrome_scene_SurfaceBuffers_nativeSetSize(JNIEnv *env, jclass clazz,
                                                             jobject surface, jint width, jint height) {
    (void) clazz;
    if (surface == NULL || width < 0 || height < 0) return -1;
    ANativeWindow *window = ANativeWindow_fromSurface(env, surface);
    if (window == NULL) return -1;
    /* Format 0 keeps the window's own. */
    int32_t result = ANativeWindow_setBuffersGeometry(window, width, height, 0);
    ANativeWindow_release(window);
    return result;
}
