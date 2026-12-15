package com.termux.x11;

/**
 * The two decisions {@link LorieView} makes about its native context pointer, kept apart from the
 * view because the native library cannot load in a JVM test. The pointer is zero before the first
 * attach and after every detach (the view destroys it there); the launcher reuses one view across
 * windows, so every attach to a window finds it zero again.
 */
final class NativeContextState {
    private NativeContextState() {}

    /** True when the view has just been attached and holds no live context: make a new one. */
    static boolean needsNewContext(long context) {
        return context == 0;
    }

    /** True when a connection or a surface handed to this context reaches the server. */
    static boolean canTakeConnection(long context) {
        return context != 0;
    }
}
