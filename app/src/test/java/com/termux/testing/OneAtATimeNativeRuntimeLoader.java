package com.termux.testing;

import org.robolectric.nativeruntime.DefaultNativeRuntimeLoader;

/**
 * Loads Robolectric's native runtime in one sandbox of the process at a time. Robolectric takes it from
 * {@code META-INF/services/org.robolectric.pluginapi.NativeRuntimeLoader}.
 *
 * <p>Every sandbox (one per SDK and set of options) loads its own copy, which takes seconds, and opens the same
 * jar of fonts for it. A thread that an earlier test left running can still be in there when the next
 * sandbox starts: the second to open the jar gets a {@code FileSystemAlreadyExistsException}, and as Robolectric
 * calls that sandbox loaded all the same, each later native call in it is an {@code UnsatisfiedLinkError}.
 */
public final class OneAtATimeNativeRuntimeLoader extends DefaultNativeRuntimeLoader {

    /** This class is loaded once per sandbox, and so are its statics; a literal is one object in the process. */
    static final String PROCESS_LOCK = "com.termux.testing.OneAtATimeNativeRuntimeLoader";

    /** This sandbox's copy is loaded: asked before every native call, so without the lock. */
    private static volatile boolean sLoaded;

    @Override
    public void ensureLoaded() {
        if (sLoaded) return;
        synchronized (PROCESS_LOCK) {
            super.ensureLoaded();
            sLoaded = true;
        }
    }
}
