package com.termux.app.chrome;

import android.graphics.Outline;
import android.view.View;
import android.view.ViewOutlineProvider;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The outline of the keyboard's host: its bounds with the corners {@link KeyboardShape} gives it.
 * Allocation free, and a plain convex round rect, so {@code setClipToOutline} and the elevation
 * shadow keep working. A view that has no clip yet clips to its bounds.
 *
 * <p>The outline is built from the view's size when it is asked for, and a view only asks again on
 * its own for a size change when it draws a background of its own; {@link #follow} keeps the
 * outline in step with a host that draws none.
 */
public final class KeyboardOutlineProvider extends ViewOutlineProvider {
    @Nullable private KeyboardShape.Clip mClip;
    /** The outline's own scratch, so a build allocates nothing. */
    @NonNull private final int[] mRect = new int[4];
    /** The views this provider is kept in step with; weak, so a recreated view costs nothing. */
    @NonNull private final Map<View, Boolean> mFollowed = new WeakHashMap<>();
    @NonNull private final View.OnLayoutChangeListener mOnLayout =
        (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)
                view.invalidateOutline();
        };

    /**
     * @return true when the clip changed, so the caller knows to invalidate the outline
     */
    public boolean setClip(@Nullable KeyboardShape.Clip clip) {
        if (sameClip(mClip, clip)) return false;
        mClip = clip;
        return true;
    }

    /**
     * Rebuilds {@code view}'s outline whenever a layout pass changes its size, from then on.
     * Idempotent.
     */
    public void follow(@NonNull View view) {
        if (mFollowed.put(view, Boolean.TRUE) == null) view.addOnLayoutChangeListener(mOnLayout);
    }

    @Override
    public void getOutline(@NonNull View view, @NonNull Outline outline) {
        KeyboardShape.Clip clip = mClip;
        int[] rect = mRect;
        if (clip != null && clip.perCorner && android.os.Build.VERSION.SDK_INT >= 33) {
            // A screen corner raised some corners past the others: each at its own radius, which
            // only a path outline can say (and clip to, from Android 13).
            android.graphics.Path path = new android.graphics.Path();
            path.addRoundRect(0, 0, view.getWidth(), view.getHeight(), new float[] {
                clip.topLeft, clip.topLeft, clip.topRight, clip.topRight,
                clip.bottomRight, clip.bottomRight, clip.bottomLeft, clip.bottomLeft},
                android.graphics.Path.Direction.CW);
            outline.setPath(path);
            return;
        }
        float r = roundRect(clip, view.getWidth(), view.getHeight(), rect);
        if (clip == null) {
            outline.setRect(rect[0], rect[1], rect[2], rect[3]);
            return;
        }
        outline.setRoundRect(rect[0], rect[1], rect[2], rect[3], r);
    }

    /**
     * The round rect over a view {@code width} by {@code height} into {@code rect}, and its radius
     * (0 with no clip). A round rect has one radius, so a clip square along the bottom is grown by
     * that radius past it: the view's bounds cut the excess off.
     */
    static float roundRect(@Nullable KeyboardShape.Clip clip, int width, int height,
                           @NonNull int[] rect) {
        rect[0] = 0;
        rect[1] = 0;
        rect[2] = width;
        rect[3] = height;
        if (clip == null) return 0f;
        float r = clip.radius;
        int grow = Math.round(r);
        if (r > 0f) {
            if (clip.topLeft == 0f && clip.topRight == 0f) rect[1] -= grow;
            else if (clip.bottomLeft == 0f && clip.bottomRight == 0f) rect[3] += grow;
            if (clip.topLeft == 0f && clip.bottomLeft == 0f) rect[0] -= grow;
            else if (clip.topRight == 0f && clip.bottomRight == 0f) rect[2] += grow;
        }
        return r;
    }

    private static boolean sameClip(@Nullable KeyboardShape.Clip a,
                                    @Nullable KeyboardShape.Clip b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        return a.topLeft == b.topLeft && a.topRight == b.topRight
            && a.bottomRight == b.bottomRight && a.bottomLeft == b.bottomLeft
            && a.perCorner == b.perCorner;
    }
}
