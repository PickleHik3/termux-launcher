package com.termux.app.chrome;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;

/**
 * Draws a page into the frozen page layer's capture ({@link PageLayerCapture}, a renderer of its
 * own) without handing that renderer a node the window draws with live glass in it. A view
 * recorded by reference brings its node and every node under it: a slab on the live route brings
 * its effect node and the live picture's holders, and two renderers syncing, layering and
 * releasing those nodes made the window replay them wrongly (a small copy of the wallpaper in the
 * top-left, dark flashes around a pane).
 *
 * <p>So a slab whose recording holds its live node is drawn here as its still frame and dressing
 * ({@link Glass#drawStandIn}), with no node of its own; every view above such a slab is drawn
 * straight into the capture's canvas, never by its node; everything else is recorded by
 * reference as before ({@link #route}). A group that draws anything of its own (a pane's frame,
 * a widget cell's clip) is {@link Routed}: it draws itself and asks {@link #drawChild} for each
 * child. Main thread only; nothing is allocated per capture.</p>
 */
public final class CaptureStandIn {

    /** A view whose recording may hold a node with live glass in it: a pane's slab. */
    public interface Glass {
        /** Whether its recording now holds its live node, so a capture draws its stand-in. */
        boolean holdsLiveNode();

        /** Its still frame, tint and veil in its own coordinates, drawn with no node of its own. */
        void drawStandIn(@NonNull Canvas canvas);
    }

    /**
     * A group with drawing of its own, drawn whole by its own {@code draw} during a capture. Its
     * {@code drawChild} first offers each child to {@link #drawChild}, and draws it as usual when
     * that returns false.
     */
    public interface Routed {
    }

    /** How a capture draws one view. */
    public enum Route {
        /** Recorded as the window has it: by its node, or its own draw with its children's nodes. */
        RECORD,
        /** A slab holding its live node: its still frame and dressing, no node. */
        STAND_IN,
        /** A {@link Routed} group above a stand-in: its own draw, its children offered here. */
        OWN_DRAW,
        /** Any other group above a stand-in: background, each child routed, foreground. */
        WALK
    }

    /**
     * The route for one view. {@code standIn}: a {@link Glass} holding its live node;
     * {@code holdsStandIn}: a group with such a slab somewhere beneath it; {@code routed}: a
     * {@link Routed} group. Pure.
     */
    @NonNull
    static Route route(boolean standIn, boolean holdsStandIn, boolean routed) {
        if (standIn) return Route.STAND_IN;
        if (!holdsStandIn) return Route.RECORD;
        return routed ? Route.OWN_DRAW : Route.WALK;
    }

    /** The capture drawing now, or null: what a {@link Routed} group's draw asks. */
    @Nullable private static CaptureStandIn sActive;

    @NonNull private final ArrayList<View> mStandIns = new ArrayList<>();
    @NonNull private final Rect mRect = new Rect();
    @NonNull private final RectF mRectF = new RectF();
    @NonNull private final Outline mOutline = new Outline();
    @NonNull private final Path mPath = new Path();

    /**
     * Draws {@code page} into {@code canvas} in its own coordinates, as {@code page.draw} does,
     * with every live slab in it standing in for itself.
     */
    void drawPage(@NonNull Canvas canvas, @NonNull View page) {
        mStandIns.clear();
        find(page);
        if (mStandIns.isEmpty()) {
            page.draw(canvas);
            return;
        }
        CaptureStandIn outer = sActive;
        sActive = this;
        try {
            Route route = routeOf(page);
            drawOwn(canvas, page, route == Route.RECORD ? Route.OWN_DRAW : route);
        } finally {
            sActive = outer;
            mStandIns.clear();
        }
    }

    /**
     * Called first from a {@link Routed} group's {@code drawChild}: during a capture, draws
     * {@code child} the way its route says and returns true; false when the group draws it as
     * usual (no capture, or a child recorded by reference).
     */
    public static boolean drawChild(@NonNull Canvas canvas, @NonNull ViewGroup parent,
                                    @NonNull View child) {
        CaptureStandIn pass = sActive;
        if (pass == null) return false;
        Route route = pass.routeOf(child);
        if (route == Route.RECORD) return false;
        pass.drawPlaced(canvas, parent, child, route);
        return true;
    }

    @NonNull
    private Route routeOf(@NonNull View view) {
        return route(mStandIns.contains(view), holdsStandIn(view), view instanceof Routed);
    }

    /** Collects the visible slabs under {@code view} whose recordings hold their live nodes. */
    private void find(@NonNull View view) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof Glass) {
            if (((Glass) view).holdsLiveNode()) mStandIns.add(view);
            return;
        }
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) find(group.getChildAt(i));
    }

    private boolean holdsStandIn(@NonNull View view) {
        if (!(view instanceof ViewGroup)) return false;
        for (int i = 0; i < mStandIns.size(); i++) {
            for (ViewParent p = mStandIns.get(i).getParent(); p instanceof View; p = p.getParent()) {
                if (p == view) return true;
            }
        }
        return false;
    }

    /** {@code view}'s drawing in its own coordinates (its scroll already applied), by route. */
    private void drawOwn(@NonNull Canvas canvas, @NonNull View view, @NonNull Route route) {
        switch (route) {
            case STAND_IN:
                ((Glass) view).drawStandIn(canvas);
                return;
            case WALK:
                walk(canvas, (ViewGroup) view);
                return;
            default:
                // A Routed group's own draw asks drawChild for each child; any other view draws
                // its own content with its children by their nodes.
                view.draw(canvas);
        }
    }

    /** A group with no drawing of its own: its background, each child routed, its foreground. */
    private void walk(@NonNull Canvas canvas, @NonNull ViewGroup group) {
        Drawable background = group.getBackground();
        if (background != null) {
            background.setBounds(0, 0, group.getWidth(), group.getHeight());
            int save = canvas.save();
            canvas.translate(group.getScrollX(), group.getScrollY());
            background.draw(canvas);
            canvas.restoreToCount(save);
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            Route route = routeOf(child);
            if (route == Route.RECORD && group instanceof LiveBackdrop.Container) {
                // By its node, exactly as the group's own draw records it.
                ((LiveBackdrop.Container) group).drawChildForBackdrop(canvas, child);
            } else {
                drawPlaced(canvas, group, child, route);
            }
        }
        group.onDrawForeground(canvas);
    }

    /**
     * {@code child} drawn straight into {@code canvas} (its parent's content coordinates) at its
     * place, with what its node would apply: transform, the parent's clip, clip bounds, outline
     * clip and alpha.
     */
    private void drawPlaced(@NonNull Canvas canvas, @NonNull ViewGroup parent, @NonNull View child,
                            @NonNull Route route) {
        if (child.getVisibility() != View.VISIBLE) return;
        float alpha = child.getAlpha() * child.getTransitionAlpha();
        if (alpha <= 0f) return;
        int width = child.getWidth();
        int height = child.getHeight();
        int save = canvas.save();
        try {
            canvas.translate(child.getLeft(), child.getTop());
            Matrix matrix = child.getMatrix();
            if (!matrix.isIdentity()) canvas.concat(matrix);
            if (parent.getClipChildren()) canvas.clipRect(0, 0, width, height);
            if (child.getClipBounds(mRect)) canvas.clipRect(mRect);
            if (child.getClipToOutline()) clipToOutline(canvas, child);
            if (alpha < 1f) canvas.saveLayerAlpha(0f, 0f, width, height, Math.round(alpha * 255f));
            canvas.translate(-child.getScrollX(), -child.getScrollY());
            drawOwn(canvas, child, route);
        } finally {
            canvas.restoreToCount(save);
        }
    }

    /** Clips to {@code view}'s outline when it is a rect or round rect; a path outline is left. */
    private void clipToOutline(@NonNull Canvas canvas, @NonNull View view) {
        ViewOutlineProvider provider = view.getOutlineProvider();
        if (provider == null) return;
        mOutline.setEmpty();
        provider.getOutline(view, mOutline);
        if (mOutline.isEmpty() || !mOutline.getRect(mRect)) return;
        float radius = mOutline.getRadius();
        if (radius <= 0f) {
            canvas.clipRect(mRect);
            return;
        }
        mRectF.set(mRect);
        mPath.rewind();
        mPath.addRoundRect(mRectF, radius, radius, Path.Direction.CW);
        canvas.clipPath(mPath);
    }
}
