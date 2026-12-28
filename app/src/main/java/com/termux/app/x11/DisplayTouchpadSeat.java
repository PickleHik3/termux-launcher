package com.termux.app.x11;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where mouse mode's touchpad stands: over the whole of the keyboard's frame. Holds the pad. Main
 * thread only.
 */
public final class DisplayTouchpadSeat {

    @Nullable private DisplayTouchpadView mDisplayTouchpad;

    /** The pad while it is up; null otherwise. */
    @Nullable
    public DisplayTouchpadView touchpad() {
        return mDisplayTouchpad;
    }

    public void setTouchpad(@Nullable DisplayTouchpadView pad) {
        mDisplayTouchpad = pad;
    }

    /** Sizes the touchpad to the keyboard frame it stands in; a pad of that size is left alone. */
    public void applyDisplayTouchpadFrame(@NonNull DisplayTouchpadView pad, @Nullable View keyboardView) {
        FrameLayout.LayoutParams wanted = frameOver(keyboardView);
        ViewGroup.LayoutParams current = pad.getLayoutParams();
        if (current != null && current.width == wanted.width && current.height == wanted.height) return;
        pad.setLayoutParams(wanted);
    }

    /**
     * The pad's layout over {@code keyboardView}. The host wraps its content, so a pad that asked
     * for its height would take every pixel above the keyboard too; a keyboard not measured yet
     * leaves the pad wrapping its own.
     */
    @NonNull
    public FrameLayout.LayoutParams frameOver(@Nullable View keyboardView) {
        int height = keyboardView == null ? 0 : keyboardView.getHeight();
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            height > 0 ? height : ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
    }
}
