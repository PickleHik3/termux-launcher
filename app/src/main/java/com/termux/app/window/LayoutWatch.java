package com.termux.app.window;

import android.view.View;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Runs a callback after every layout pass of a view's window, for as long as the view is in it.
 *
 * <p>{@code recreate()} hands the window, and with it the observer, to the next activity. A listener
 * put on the observer and left there keeps the old activity for as long as the window lives, and runs
 * for it on every layout.
 */
public final class LayoutWatch implements View.OnAttachStateChangeListener,
    ViewTreeObserver.OnGlobalLayoutListener {

    @NonNull private final Runnable mCallback;
    /** The observer the listener is on, or null while it is on none. */
    @Nullable private ViewTreeObserver mObserver;

    private LayoutWatch(@NonNull Runnable callback) {
        mCallback = callback;
    }

    /** Runs {@code callback} after each layout pass of the window {@code view} is in, now or later. */
    public static void follow(@NonNull View view, @NonNull Runnable callback) {
        LayoutWatch watch = new LayoutWatch(callback);
        view.addOnAttachStateChangeListener(watch);
        if (view.isAttachedToWindow()) watch.onViewAttachedToWindow(view);
    }

    @Override
    public void onGlobalLayout() {
        mCallback.run();
    }

    @Override
    public void onViewAttachedToWindow(@NonNull View view) {
        if (mObserver != null) return;
        mObserver = view.getViewTreeObserver();
        mObserver.addOnGlobalLayoutListener(this);
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull View view) {
        ViewTreeObserver observer = mObserver;
        mObserver = null;
        if (observer != null && observer.isAlive()) observer.removeOnGlobalLayoutListener(this);
    }
}
