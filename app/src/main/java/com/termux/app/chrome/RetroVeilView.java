package com.termux.app.chrome;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.terminal.PaneRetroEffect;
import com.termux.app.terminal.PaneRetroStyle;
import com.termux.app.terminal.RetroVeil;

/**
 * The terminal effect's scanlines, stripes and tint over the whole Workspace in one draw
 * ({@link RetroVeil}): the panes, the top row and the pills their text runs under, the Dock and the
 * keyboard are one screen, with one unbroken pattern across them. It stands over the chrome layer
 * and under the sheets, the menus and the editor, which stay plain.
 *
 * <p>Home is no terminal: the veil comes in with the Workspace as the stack leaves Home
 * ({@link #setShare}) and is gone at rest there.
 *
 * <p>It multiplies what is under it, and lays the same rows behind the window's clear pixels
 * ({@link RetroVeil#BEHIND_AGSL}) for the wallpaper the system draws there, read off a frame the
 * glass keeps anyway ({@link Behind}). It holds no pixels of its own and costs two passes in the frames the window draws anyway; it never asks
 * for one of its own at rest.
 */
public final class RetroVeilView extends View {

    @NonNull private PaneRetroStyle mStyle = PaneRetroStyle.NONE;
    private float mAmount = 1f;
    private float mShare;
    @NonNull private final RetroVeilPainter mPainter = new RetroVeilPainter();
    /** The shell's root, whose bounds the veil covers: the system bars' too. */
    @Nullable private View mShell;
    /** The shell's bounds in this view's px, as last drawn. */
    private float mLeft;
    private float mTop;
    private float mRight;
    private float mBottom;
    /** The shell's padding can move this view without resizing it: it is drawn again where it is. */
    private final ViewTreeObserver.OnGlobalLayoutListener mOnLayout = () -> {
        if (measureShell()) invalidate();
    };

    public RetroVeilView(@NonNull Context context) {
        this(context, null);
    }

    public RetroVeilView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        show();
    }

    /**
     * The look and how much of it ({@link com.termux.app.terminal.RetroTuning#amount}). A look the
     * panes alone wear (Starfield) and none at all take the veil away.
     */
    public void setLook(@Nullable PaneRetroStyle style, float amount) {
        PaneRetroStyle next = style == null || !style.wearsVeil() || !PaneRetroEffect.available()
            ? PaneRetroStyle.NONE : style;
        // Material's phosphor moves with the theme under one style, so a look set again is redrawn.
        mStyle = next;
        mAmount = amount;
        show();
        invalidate();
    }

    /** How far the stack stands from Home toward a Workspace, 0 to 1 ({@link WorkspaceGround#share}). */
    public void setShare(float share) {
        if (share == mShare) return;
        mShare = share;
        show();
        invalidate();
    }

    /** What stands behind the window, asked before each drawn frame while the veil is in sight. */
    public interface Behind {
        /** A stored copy of the wallpaper that is resident now, never made for this; null for none. */
        @Nullable Bitmap frame();
        /** The screen rect the frame stands for. */
        @NonNull Rect frameRect();
        @NonNull WallpaperParallax parallax();
        /**
         * Fills {@code into} with the screen rects, four numbers each, where a surface stands
         * between the wallpaper and the window, and answers how many.
         */
        int surfaces(@NonNull float[] into);
        /**
         * Fills {@code into} the same way with where a pane lays these lines over itself: a veil that
         * lies under the panes ({@link #setUnderPanes}) leaves those out.
         */
        default int screens(@NonNull float[] into) {
            return 0;
        }
    }

    /**
     * Whether it lies on the ground, under the panes and the chrome, and lines only what shows round them.
     */
    public void setUnderPanes(boolean under) {
        mUnderPanes = under;
    }

    private boolean mUnderPanes;
    @NonNull private final float[] mScreens = new float[MOST_SURFACES * 4];
    @NonNull private final float[] mNextScreens = new float[MOST_SURFACES * 4];
    private int mScreenCount;

    private static final int MOST_SURFACES = 16;

    @Nullable private Behind mBehind;
    @Nullable private Bitmap mFrame;
    @NonNull private final float[] mAim = {1f, 1f, 0f, 0f};
    @NonNull private final float[] mNextAim = new float[4];
    @NonNull private final float[] mSurfaces = new float[MOST_SURFACES * 4];
    @NonNull private final float[] mNextSurfaces = new float[MOST_SURFACES * 4];
    private int mSurfaceCount;
    @NonNull private final int[] mOrigin = new int[2];

    public void setBehind(@Nullable Behind behind) {
        mBehind = behind;
    }

    /** The wallpaper frame held now, null for none. */
    @androidx.annotation.VisibleForTesting
    @Nullable Bitmap heldFrame() {
        return mFrame;
    }

    /** Whether {@link #followBehind} has anything to follow: a tint, or panes to leave out, in sight. */
    public boolean followsBehind() {
        return mBehind != null && share() > 0f && (mUnderPanes || RetroVeil.tintAmount(mStyle) > 0f);
    }

    /**
     * Reads what stands behind the window and draws again when it moved: before every drawn frame
     * while {@link #followsBehind}, a few reads and a compare at rest. Out of sight, or untinted,
     * it lets the frame go.
     */
    public void followBehind() {
        Behind behind = followsBehind() ? mBehind : null;
        followScreens(mUnderPanes ? behind : null);
        Bitmap frame = behind == null || RetroVeil.tintAmount(mStyle) <= 0f ? null : behind.frame();
        int count = 0;
        if (frame != null) {
            // The place it is laid out: the editor scales the wallpaper with the shell.
            GlassAnchor.layoutOriginOnScreen(this, mOrigin, mRootScratch);
            WallpaperParallax parallax = behind.parallax();
            SharedFrameDrawable.aim(mNextAim, behind.frameRect(), frame.getWidth(), frame.getHeight(),
                mOrigin[0], mOrigin[1], parallax.offsetPx(), parallax.offsetYPx());
            count = Math.min(MOST_SURFACES, behind.surfaces(mNextSurfaces));
            for (int i = 0; i < count * 4; i++) mNextSurfaces[i] -= mOrigin[i & 1];
        }
        boolean same = frame == mFrame && count == mSurfaceCount;
        for (int i = 0; same && frame != null && i < 4; i++) same = mAim[i] == mNextAim[i];
        for (int i = 0; same && i < count * 4; i++) same = mSurfaces[i] == mNextSurfaces[i];
        if (same) return;
        mFrame = frame;
        mSurfaceCount = count;
        System.arraycopy(mNextAim, 0, mAim, 0, 4);
        System.arraycopy(mNextSurfaces, 0, mSurfaces, 0, count * 4);
        mPainter.setBehind(frame, mAim, mSurfaces, count);
        invalidate();
    }

    private void followScreens(@Nullable Behind behind) {
        int count = behind == null ? 0 : Math.min(MOST_SURFACES, behind.screens(mNextScreens));
        if (count > 0) getLocationOnScreen(mOrigin);
        boolean same = count == mScreenCount;
        for (int i = 0; i < count * 4; i++) {
            mNextScreens[i] -= mOrigin[i & 1];
            same &= mScreens[i] == mNextScreens[i];
        }
        if (same) return;
        mScreenCount = count;
        System.arraycopy(mNextScreens, 0, mScreens, 0, count * 4);
        invalidate();
    }

    /**
     * Lays the lines whole over {@code box} of {@code pane}, in whose px {@code canvas} is, on the rows
     * they have on the screen: for a pane that draws none itself while the veil lays none
     * (a Linux window under a case, {@link RetroCaseSkin}).
     */
    public void drawOver(@NonNull Canvas canvas, @NonNull View pane, @NonNull android.graphics.RectF box) {
        if (mStyle == PaneRetroStyle.NONE || mPainter.failed()) return;
        GlassAnchor.layoutOriginOnScreen(this, mOrigin, mRootScratch);
        int x = mOrigin[0];
        int y = mOrigin[1];
        GlassAnchor.layoutOriginOnScreen(pane, mOrigin, mRootScratch);
        x = mOrigin[0] - x;
        y = mOrigin[1] - y;
        int save = canvas.save();
        canvas.clipRect(box);
        canvas.translate(-x, -y);
        mPainter.draw(canvas, box.left + x, box.top + y, box.right + x, box.bottom + y, mStyle,
            getResources().getDisplayMetrics().density, mAmount, 1f);
        canvas.restoreToCount(save);
    }

    @NonNull private final int[] mRootScratch = new int[2];

    /** How much of the veil is drawn now, 0 for none: what the panes under it divide out. */
    public float share() {
        return mStyle == PaneRetroStyle.NONE || mPainter.failed() ? 0f : mShare;
    }

    private void show() {
        // Invisible, never gone: the panes read their rows from where it is laid out.
        if (mFrame != null && !followsBehind()) followBehind();
        int visibility = share() > 0f ? VISIBLE : INVISIBLE;
        if (getVisibility() != visibility) setVisibility(visibility);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mShell = null;
        for (ViewParent p = getParent(); p instanceof View; p = p.getParent()) {
            if (((View) p).getId() == R.id.activity_termux_root_view) mShell = (View) p;
        }
        getViewTreeObserver().addOnGlobalLayoutListener(mOnLayout);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnGlobalLayoutListener(mOnLayout);
        super.onDetachedFromWindow();
    }

    /** The lines' height follows the density. */
    @Override
    protected void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        invalidate();
    }

    /** Finds the shell's bounds in this view's px; true when they are not the ones last found. */
    private boolean measureShell() {
        float left = 0f;
        float top = 0f;
        float right = getWidth();
        float bottom = getHeight();
        View shell = mShell;
        if (shell != null) {
            for (View v = this; v != shell; v = (View) v.getParent()) {
                left -= v.getLeft();
                top -= v.getTop();
            }
            right = left + shell.getWidth();
            bottom = top + shell.getHeight();
        }
        if (left == mLeft && top == mTop && right == mRight && bottom == mBottom) return false;
        mLeft = left;
        mTop = top;
        mRight = right;
        mBottom = bottom;
        return true;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (share() <= 0f || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        measureShell();
        for (int i = 0; i < mScreenCount; i++) {
            canvas.clipOutRect(mScreens[4 * i], mScreens[4 * i + 1], mScreens[4 * i + 2], mScreens[4 * i + 3]);
        }
        mPainter.draw(canvas, mLeft, mTop, mRight, mBottom, mStyle,
            getResources().getDisplayMetrics().density, mAmount, mShare);
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }
}
