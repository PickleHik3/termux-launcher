package com.termux.app.glass;

import android.view.SurfaceView;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The one rule for what a glass backdrop or page-layer recording may hold. A SurfaceView's
 * RenderNode carries a position listener, so whichever renderer draws it moves the real surface to
 * where that renderer draws it (the capture's quarter scale puts the wallpaper at the window's
 * top-left for a frame). A recording therefore never draws one by reference; the skipped view
 * was a transparent hole in it, and its look comes from a stand-in (the scene's live frame, the
 * pane's glass slab). One per window, its glass service's ({@link GlassService#recording}): what
 * it holds goes with the window. Main thread only; no allocation.
 */
public final class BackdropRecording {

    /**
     * {@code view}'s window's rule; null in a window without a glass service (a popup's). Walks to
     * the root: look it up once (on attach), never per drawn child.
     */
    @Nullable
    public static BackdropRecording of(@NonNull View view) {
        GlassService service = GlassService.of(view);
        return service == null ? null : service.recording();
    }

    private int mDepth;

    private final java.util.ArrayList<SurfaceView> mSurfaces = new java.util.ArrayList<>(2);

    private int mGeneration;

    /**
     * Moves whenever a SurfaceView a recording leaves out joined or went ({@link #register},
     * {@link #unregister}), or its owner showed the view that stands in for it ({@link #changed}).
     * A recording made at another generation may hold a hole where there is now a
     * picture: a Linux window back on its view from its own layer is drawn only by a recording
     * made after.
     */
    public int generation() {
        return mGeneration;
    }

    /** What a recording would leave out changed without a register or unregister: see {@link #generation}. */
    public void changed() {
        mGeneration++;
    }

    /** A SurfaceView joined the window: containers above it are descended, never drawn whole. */
    public void register(@NonNull SurfaceView surface) {
        if (!mSurfaces.contains(surface)) {
            mSurfaces.add(surface);
            mGeneration++;
        }
    }

    public void unregister(@NonNull SurfaceView surface) {
        if (mSurfaces.remove(surface)) mGeneration++;
    }

    /**
     * Whether {@code view} is the ancestor of a SurfaceView, so drawing it whole would record
     * that view by reference. Walks each one's parents; no allocation.
     */
    public boolean holdsSurface(@NonNull View view) {
        return holds(mSurfaces, view);
    }

    private static boolean holds(java.util.ArrayList<? extends View> held, View view) {
        for (int i = 0; i < held.size(); i++) {
            android.view.ViewParent parent = held.get(i).getParent();
            while (parent != null) {
                if (parent == view) return true;
                parent = parent.getParent();
            }
        }
        return false;
    }

    /** Whether a recording may draw {@code view} by reference. */
    public boolean mayRecord(@NonNull View view) {
        return !(view instanceof SurfaceView);
    }

    /** Opens a stretch in which a recording draws a view subtree; pair with {@link #end}. */
    public void begin() {
        mDepth++;
    }

    public void end() {
        if (mDepth > 0) mDepth--;
    }

    /** Whether {@code child} must be left out of the draw now going on: inside a recording and not recordable. */
    public boolean skips(@NonNull View child) {
        return mDepth > 0 && !mayRecord(child);
    }

    /**
     * Draws {@code view}'s content into {@code canvas} (in the view's own coordinates), as
     * {@code view.draw(canvas)} would, but never a SurfaceView or a view left out, however deep.
     * {@code draw} draws each child by its existing display list, so a SurfaceView below a child
     * that did not draw again would be recorded by reference whatever {@link #skips} says: a
     * container that holds one ({@link #holdsSurface}) is descended instead, its background and
     * then each child at its place, the same rule {@code LiveBackdrop} applies to the views
     * beneath a surface. A wall page holding a Workspace window with the Display in it is one.
     * Main thread; allocates nothing.
     */
    public void drawWhole(@NonNull android.graphics.Canvas canvas, @NonNull View view) {
        if (!(view instanceof android.view.ViewGroup) || !holdsSurface(view)) {
            view.draw(canvas);
            return;
        }
        android.view.ViewGroup group = (android.view.ViewGroup) view;
        android.graphics.drawable.Drawable background = group.getBackground();
        if (background != null) background.draw(canvas);
        int save = canvas.save();
        canvas.translate(-group.getScrollX(), -group.getScrollY());
        try {
            int count = group.getChildCount();
            boolean ordered = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q;
            for (int i = 0; i < count; i++) {
                View child = group.getChildAt(ordered ? group.getChildDrawingOrder(i) : i);
                if (child == null || child.getVisibility() != View.VISIBLE || !mayRecord(child)) {
                    continue;
                }
                int childSave = canvas.save();
                if (enter(canvas, child)) drawWhole(canvas, child);
                canvas.restoreToCount(childSave);
            }
        } finally {
            canvas.restoreToCount(save);
        }
    }

    /**
     * Takes {@code canvas}, in the coordinates of {@code view}'s parent, to {@code view}'s own as its
     * display list would be drawn: at its place, cut to its clip and its outline's box, as faded as
     * it is. For a view drawn piece by piece; save the canvas before and restore it after. False
     * when nothing of it shows.
     */
    public boolean enter(@NonNull android.graphics.Canvas canvas, @NonNull View view) {
        float alpha = view.getAlpha();
        if (alpha <= 0f) return false;
        canvas.translate(view.getLeft(), view.getTop());
        android.graphics.Matrix own = view.getMatrix();
        if (!own.isIdentity()) canvas.concat(own);
        if (view.getClipBounds(mClip) && !canvas.clipRect(mClip)) return false;
        if (outlineBox(view) && !canvas.clipRect(mClip)) return false;
        if (alpha < 1f) {
            canvas.saveLayerAlpha(0f, 0f, view.getWidth(), view.getHeight(), Math.round(255f * alpha));
        }
        return true;
    }

    /** The box {@code view}'s outline cuts it to, into {@link #mClip}; false when it cuts nothing. */
    private boolean outlineBox(@NonNull View view) {
        android.view.ViewOutlineProvider provider = view.getClipToOutline() ? view.getOutlineProvider() : null;
        if (provider == null) return false;
        mOutline.setEmpty();
        provider.getOutline(view, mOutline);
        return mOutline.getRect(mClip);
    }

    @NonNull private final android.graphics.Rect mClip = new android.graphics.Rect();
    @NonNull private final android.graphics.Outline mOutline = new android.graphics.Outline();
    @NonNull private final float[] mMatrixValues = new float[9];

    /**
     * Where everything drawn piece by piece in a recording of {@code drawn} stands: another number
     * once a container that holds a SurfaceView, or a view such a container holds, moved, took another
     * size, was cut, faded or hid. What is drawn by reference is followed by the picture itself; these are in it
     * where they stood when it was recorded, so it is recorded again at another number. 0 with
     * none. Main thread; allocates nothing.
     */
    public long standing(@NonNull java.util.List<View> drawn) {
        long all = 0L;
        for (int i = 0; i < mSurfaces.size(); i++) {
            long one = 1L;
            android.view.ViewParent at = mSurfaces.get(i).getParent();
            while (at instanceof android.view.ViewGroup) {
                android.view.ViewGroup group = (android.view.ViewGroup) at;
                one = 31L * (31L * one + group.getScrollX()) + group.getScrollY();
                for (int c = 0; c < group.getChildCount(); c++) one = stands(one, group.getChildAt(c));
                if (drawn.indexOf(group) >= 0) {
                    all = 31L * all + stands(one, group);
                    break;
                }
                at = group.getParent();
            }
        }
        return all;
    }

    private long stands(long hash, @NonNull View view) {
        if (view.getVisibility() != View.VISIBLE || view.getAlpha() <= 0f) return 31L * hash;
        long h = 31L * hash + Float.floatToIntBits(view.getAlpha());
        h = 31L * (31L * h + view.getLeft()) + view.getTop();
        h = 31L * (31L * h + view.getRight()) + view.getBottom();
        android.graphics.Matrix own = view.getMatrix();
        if (!own.isIdentity()) {
            own.getValues(mMatrixValues);
            for (float value : mMatrixValues) h = 31L * h + Float.floatToIntBits(value);
        }
        if (view.getClipBounds(mClip)) h = 31L * h + mClip.hashCode();
        if (outlineBox(view)) h = 31L * h + mClip.hashCode();
        return h;
    }
}
