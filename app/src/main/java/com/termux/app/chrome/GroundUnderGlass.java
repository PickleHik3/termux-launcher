package com.termux.app.chrome;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

/**
 * The ground of the page beneath a glass, drawn into that glass over its frame ({@link
 * GlassGround}, #283). A bar's glass draws it between its frost and its tint; the dock's backdrop
 * wears it in its overlay; a glass stack ({@link GlassStack#build}: the keyboard, the joined Docked
 * frame, the under-keyboard card) holds it as the layer right over its frame, and its view is
 * found through the drawable's callbacks. A glass whose picture already holds the strip (the
 * dock's Live picture records what is beneath it) is told so ({@link #setCarried}) and draws
 * nothing more.
 *
 * <p>It draws the Wallpaper tint whole ({@link GroundStripView#drawUnder}), windows included, so
 * it belongs on glass that stands over the page, never on a surface inside a Workspace window:
 * what is behind a pane is the panes' own look's to decide. (The arcs painted outside a window's
 * rounded corners stand on the page, so they draw it.) Base chrome in the Floating style lays
 * none of a Workspace's tint ({@link #setChrome}).</p>
 *
 * <p>Every draw reads the strip's bands where the glass stands now, over its bounds; the strip
 * redraws its riders when the bands move ({@link GroundStripView#addRider}). Allocates nothing in
 * {@link #draw}; the strip is looked up once, on the first draw that has a view.</p>
 */
public final class GroundUnderGlass extends Drawable {

    /** How deep a stack's callbacks are followed to find its view. */
    private static final int MAX_CALLBACK_DEPTH = 8;

    @Nullable private final View mFixedHost;
    /**
     * The view a stack's ground is drawn on, named where the stack is built ({@link #bind}): the
     * wrappers a stack is worn through (a layout-neutral or rounded sheet, a crossfade) do not
     * all pass their callbacks on, so the callbacks alone cannot be trusted to reach the view.
     */
    @Nullable private View mBoundHost;
    @NonNull private final String mTag;
    @Nullable private GroundStripView mStrip;
    private boolean mCarried;
    /** {@link #belowOnly}. */
    private boolean mBelowOnly;
    /** Base chrome in the Floating style: it lays no Workspace tint ({@link #setChrome}). */
    private boolean mChrome;
    private int mAlpha = 255;
    /** {@link #setOwnBlurDp}. */
    private int mOwnBlurDp;
    /** {@link #setFrameBends}: the Blur of the frame that bends under it, dp; -1 for none. */
    private int mBendingFrameBlurDp = -1;

    /** A glass that is {@code host} itself, or its overlay: the bars and the dock's backdrop. */
    public GroundUnderGlass(@NonNull View host, @NonNull String tag) {
        mFixedHost = host;
        mTag = tag;
    }

    /**
     * A ground laid in {@code host}'s overlay, over what the view draws (a stored frost), kept to
     * its bounds as it lays out, and riding the strip. Made once per view, by its owner; null
     * while the gate is off.
     */
    @Nullable
    public static GroundUnderGlass onOverlay(@NonNull View host, @NonNull String tag) {
        if (!GlassGround.ON) return null;
        GroundUnderGlass ground = new GroundUnderGlass(host, tag);
        host.getOverlay().add(ground);
        ground.setBounds(0, 0, host.getWidth(), host.getHeight());
        host.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
            ground.setBounds(0, 0, r - l, b - t));
        ground.attach();
        return ground;
    }

    /** A layer of a glass stack: its view is the one its callbacks lead to. */
    public GroundUnderGlass(@NonNull String tag) {
        mFixedHost = null;
        mTag = tag;
    }

    /**
     * The layer over a Live picture, which holds the strip already: only the colour of a Linux
     * window's keyboard ({@link GroundStripView#setBelow}), as a glass on a stored frame lays it.
     */
    @NonNull
    static GroundUnderGlass belowOnly(@NonNull String tag) {
        GroundUnderGlass ground = new GroundUnderGlass(tag);
        ground.mBelowOnly = true;
        return ground;
    }

    /** The view this ground is drawn in, or null while it is not on one. */
    @Nullable
    public View host() {
        if (mFixedHost != null) return mFixedHost;
        if (mBoundHost != null) return mBoundHost;
        Callback callback = getCallback();
        for (int i = 0; i < MAX_CALLBACK_DEPTH && callback instanceof Drawable; i++)
            callback = ((Drawable) callback).getCallback();
        return callback instanceof View ? (View) callback : null;
    }

    /** Whether it still draws on a view in a window: a rider that is not may give its place. */
    boolean live() {
        View host = host();
        return host != null && host.isAttachedToWindow();
    }

    /** The strip moved its bands: draw again. */
    void redraw() {
        View named = mFixedHost != null ? mFixedHost : mBoundHost;
        if (named != null) named.invalidate();
        else invalidateSelf();
    }

    /** The view this ground was bound to ({@link #bind}), or null. */
    @Nullable
    View boundHost() {
        return mBoundHost;
    }

    /**
     * Names {@code host} as the view the grounds in {@code stack} (a {@link GlassStack#build}
     * result: the ground itself or a layer of a {@code LayerDrawable}) are drawn on, and rides the
     * strip with them. Called where a stack is built for a view, once per build, never per frame.
     */
    public static void bind(@Nullable Drawable stack, @NonNull View host) {
        if (!GlassGround.ON || stack == null) return;
        if (stack instanceof GroundUnderGlass) {
            GroundUnderGlass ground = (GroundUnderGlass) stack;
            ground.mBoundHost = host;
            ground.attach();
            return;
        }
        if (stack instanceof android.graphics.drawable.LayerDrawable) {
            android.graphics.drawable.LayerDrawable layers =
                (android.graphics.drawable.LayerDrawable) stack;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) bind(layers.getDrawable(i), host);
        } else if (stack instanceof OutlinedGlass) {
            bind(((OutlinedGlass) stack).getDrawable(), host);
        }
    }

    /**
     * Finds the window's ground strip from the host and rides it. Nothing when the gate is off,
     * there is no host yet or the window has no strip.
     */
    public void attach() {
        if (!GlassGround.ON) return;
        if (mStrip == null) {
            View host = host();
            if (host == null) return;
            View found = host.getRootView().findViewById(R.id.ground_strip);
            if (!(found instanceof GroundStripView)) return;
            mStrip = (GroundStripView) found;
        }
        mStrip.addRider(this);
    }

    /** Whether the window has a ground showing for this to draw; false while the wall is opaque. */
    public boolean inSight() {
        if (mStrip == null) attach();
        return mStrip != null && mStrip.groundInSight();
    }

    public void detach() {
        if (mStrip != null) mStrip.removeRider(this);
    }

    /**
     * Whether this glass is base chrome in the Floating style (the Dock, the top bar, the fold
     * pills, the keyboard), a hole in the Workspaces' tint as the windows are
     * ({@link WorkspaceGround#chromeAlpha}).
     */
    public void setChrome(boolean chrome) {
        if (chrome == mChrome) return;
        mChrome = chrome;
        redraw();
    }

    /**
     * The Blur of the glass's own frost, dp: a bare window's glass no less blurred is drawn under
     * the ground in its place, so the glass sees through the window (spec bare-window-glass).
     */
    public void setOwnBlurDp(int blurDp) {
        if (blurDp == mOwnBlurDp) return;
        mOwnBlurDp = blurDp;
        redraw();
    }

    /**
     * The glass's own frame bends ({@link SharedFrameDrawable#refracts}) and is taken at
     * {@code frameBlurDp}; -1 when it does not. The bend, edge and rim are drawn in that frame,
     * under this ground: over a bare window whose glass is no blurrier than the frame, the ground
     * lays that glass's tint only, never its picture over them.
     */
    public void setFrameBends(int frameBlurDp) {
        int blur = Math.max(-1, frameBlurDp);
        if (blur == mBendingFrameBlurDp) return;
        mBendingFrameBlurDp = blur;
        redraw();
    }

    /** The glass's picture already holds the strip (a Live recording): draw nothing more. */
    public void setCarried(boolean carried) {
        if (carried == mCarried) return;
        mCarried = carried;
        redraw();
    }

    /**
     * Whether this ground covers the glass's own frame whole ({@link GroundStripView#belowHides}):
     * the frame is not drawn then, or it would show through as a thin line along round corners.
     */
    boolean hidesFrame() {
        View host = host();
        return GlassGround.ON && !mCarried && mAlpha == 255 && mStrip != null && host != null
            && mStrip.belowHides(host);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (!GlassGround.ON || mCarried || mAlpha == 0) return;
        if (mStrip == null) attach();
        GroundStripView strip = mStrip;
        View host = host();
        if (strip == null || host == null) return;
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;
        if (mBelowOnly) strip.drawBelowOn(canvas, host, bounds, mAlpha);
        else strip.drawUnder(canvas, host, bounds.left, bounds.top, bounds.right, bounds.bottom,
            mAlpha, mChrome, mOwnBlurDp, mBendingFrameBlurDp);
        strip.edgeBelow(canvas, host, mAlpha);
    }

    /** A stack's one alpha (a fade, {@link GlassStack#applyStackAlpha}) fades the ground too. */
    @Override public void setAlpha(int alpha) {
        int clamped = Math.max(0, Math.min(255, alpha));
        if (clamped == mAlpha) return;
        mAlpha = clamped;
        invalidateSelf();
    }

    @Override public int getAlpha() {
        return mAlpha;
    }

    @Override public void setColorFilter(@Nullable ColorFilter colorFilter) {}

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
