package com.termux.app.wayland;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.termux.R;

/**
 * The Trackpad touch mode's pointer over a Linux window: the host draws no cursor, so a small
 * drawable sits in the overlay of the window view's parent, tip at the pointer. It moves only
 * when the pointer does, and leaves when the view is detached or {@link #hide} is called.
 */
final class LinuxPointerCursor implements View.OnAttachStateChangeListener {

    @NonNull private final Drawable drawable;
    private final int width;
    private final int height;
    private final float[] point = new float[2];
    @Nullable private ViewGroup host;
    @Nullable private View view;
    private int left = Integer.MIN_VALUE;
    private int top = Integer.MIN_VALUE;

    LinuxPointerCursor(@NonNull Context context) {
        Drawable d = ContextCompat.getDrawable(context, R.drawable.ic_linux_pointer);
        drawable = d != null ? d.mutate() : new android.graphics.drawable.ColorDrawable(0);
        width = Math.max(1, drawable.getIntrinsicWidth());
        height = Math.max(1, drawable.getIntrinsicHeight());
    }

    /** Shows the pointer at ({@code x}, {@code y}) in {@code v}'s own pixels. */
    void show(@NonNull View v, float x, float y) {
        if (!(v.getParent() instanceof ViewGroup) || !v.isAttachedToWindow()) {
            hide();
            return;
        }
        ViewGroup parent = (ViewGroup) v.getParent();
        if (parent != host) {
            hide();
            host = parent;
            parent.getOverlay().add(drawable);
        }
        if (view != v) {
            if (view != null) view.removeOnAttachStateChangeListener(this);
            view = v;
            v.addOnAttachStateChangeListener(this);
        }
        point[0] = x;
        point[1] = y;
        v.getMatrix().mapPoints(point);
        int l = Math.round(point[0] + v.getLeft());
        int t = Math.round(point[1] + v.getTop());
        if (l == left && t == top) return;
        left = l;
        top = t;
        drawable.setBounds(l, t, l + width, t + height);
        parent.invalidate();
    }

    void hide() {
        if (host != null) host.getOverlay().remove(drawable);
        host = null;
        left = top = Integer.MIN_VALUE;
    }

    @Override
    public void onViewAttachedToWindow(@NonNull View v) {}

    @Override
    public void onViewDetachedFromWindow(@NonNull View v) {
        hide();
    }
}
