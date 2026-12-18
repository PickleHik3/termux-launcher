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
     * A view left out (a window switch's frost) does not move it: glass keeps what it sampled
     * before. A recording made at another generation may hold a hole where there is now a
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

    private final java.util.ArrayList<View> mLeftOut = new java.util.ArrayList<>(1);

    /**
     * A view that stands in for a ground only on screen (the frost under a window switch's gap,
     * {@code GroundFrostView}): while it is left out, recordings skip it as they skip a SurfaceView,
     * so glass beneath it keeps sampling what it sampled before. Pair with {@link #keepIn}.
     */
    public void leaveOut(@NonNull View view) {
        if (!mLeftOut.contains(view)) mLeftOut.add(view);
    }

    public void keepIn(@NonNull View view) {
        mLeftOut.remove(view);
    }

    /**
     * Whether {@code view} is the ancestor of a SurfaceView or of a view left out, so drawing it
     * whole would record that view by reference. Walks each one's parents; no allocation.
     */
    public boolean holdsSurface(@NonNull View view) {
        return holds(mSurfaces, view) || holds(mLeftOut, view);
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
        return !(view instanceof SurfaceView) && !mLeftOut.contains(view);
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
                canvas.translate(child.getLeft(), child.getTop());
                android.graphics.Matrix own = child.getMatrix();
                if (!own.isIdentity()) canvas.concat(own);
                if (child.getAlpha() < 1f) {
                    canvas.saveLayerAlpha(0f, 0f, child.getWidth(), child.getHeight(),
                        Math.round(255f * Math.max(0f, child.getAlpha())));
                }
                drawWhole(canvas, child);
                canvas.restoreToCount(childSave);
            }
        } finally {
            canvas.restoreToCount(save);
        }
    }
}
