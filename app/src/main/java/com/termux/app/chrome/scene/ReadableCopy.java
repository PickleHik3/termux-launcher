package com.termux.app.chrome.scene;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.function.Function;

/**
 * The software copy of one frame, for a canvas that cannot draw the frame itself: a hardware
 * frame is copied the first time it is asked for and the copy is reused while the same frame is
 * asked for again; a software frame is its own copy. One frame at a time; one thread.
 */
final class ReadableCopy<K, B> {

    @Nullable private K mKey;
    @Nullable private B mCopy;

    /**
     * {@code frame} itself when it is software, else its copy: the kept one for {@code key}, or a
     * new one from {@code copier}. Null when the copy could not be made (asked again next time).
     */
    @Nullable
    B get(@NonNull K key, @NonNull B frame, boolean hardware, @NonNull Function<B, B> copier) {
        if (!hardware) return frame;
        if (key == mKey && mCopy != null) return mCopy;
        B copy = copier.apply(frame);
        mKey = copy == null ? null : key;
        mCopy = copy;
        return copy;
    }

    /** Lets the kept copy go. */
    void drop() {
        mKey = null;
        mCopy = null;
    }
}
