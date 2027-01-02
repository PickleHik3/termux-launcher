package com.termux.app.controlbar;

import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What a {@link ControlBarView} standing in the top spot does beyond the Dock: it stands under
 * Android's status bar and cutout ({@link TopStatusBar#topInLayerPx}), wears the Dock's glass while
 * it is shown and sized, and lets the glass go when hidden. The view calls in from its own hooks.
 *
 * <p>In Full screen it rises past the camera ({@link TopBarCamera}): its items stand
 * either side of the camera's gap and its glass becomes a card each side, the far one worn by a
 * plain view behind it, as large as that card ({@link #setFarCard}), since one view wears one
 * glass. The far view's place and glass are set in a posted step, never inside a layout pass.
 */
final class TopSpot {

    /**
     * Where the top spot's glass comes from: the Dock's own (the glass service wears one entry for
     * it as for the Dock) and where it is let go. Null source: no glass, the view's tint alone.
     */
    interface GlassSource {
        /** The glass for a capsule {@code radiusPx} round on {@code anchor}; null for none. */
        @Nullable Drawable glass(float radiusPx, @NonNull View anchor);

        /** The top spot is away: its glass lets its entry go. */
        void letGo(@NonNull View anchor);    }

    @NonNull private final View mView;
    /** The bar's corner as drawn, px: Global's Corners, half its height at most. */
    @NonNull private final java.util.function.DoubleSupplier mCornerPx;
    private final float mDensity;
    @Nullable private GlassSource mGlassSource;
    private boolean mGlassWorn;
    /** Where the layer stands in the window, reused by every {@link #follow}. */
    @NonNull private final int[] mLayerAt = new int[2];
    /**
     * The chrome layer starts below the root's status-bar padding, so where it starts is read after
     * every layout pass, once it is known, rather than at attach (when it still reads 0).
     */
    @NonNull private final ViewTreeObserver.OnGlobalLayoutListener mFollowLayout = this::follow;

    /** Takes the room the spot reaches up behind Android's status bar, px (Docked), else 0. */
    @NonNull private final java.util.function.IntConsumer mInset;
    /** Whether Global's Form is Docked: the spot then runs from the screen's top, square there. */
    private boolean mDocked;
    /** The room it reaches up by, as last handed to {@link #mInset}, px. */
    private int mInsetPx;
    /** Whether a bare window's title line is joined under the spot's left and its right end: square there. */
    private boolean mLineBelowLeft;
    private boolean mLineBelowRight;

    /** How much of that line shows, px: shorter than the corner, the corner's rim is part the spot's again. */
    private int mLineBelowPx = Integer.MAX_VALUE;

    void setLineBelow(boolean left, boolean right) {
        mLineBelowLeft = left;
        mLineBelowRight = right;
    }

    void setLineBelowPx(int px) {
        mLineBelowPx = px;
        cutToLine();
    }

    /** The spot's glass goes on past its bottom as far as the line under all of it, or past the corner. */
    private void cutToLine() {
        Drawable worn = mView.getBackground();
        if (!mLineBelowLeft || !mLineBelowRight || !(worn instanceof FlushGlass)) return;
        ((FlushGlass) worn).cut(0, Math.max(0, Math.round((float) mCornerPx.getAsDouble()) + 1 - mLineBelowPx));
    }

    /** Takes the camera's gap across the spot, its own x (equal for none): the view lays its cells round it. */
    interface GapSink {
        void gap(int fromPx, int toPx);
    }

    @Nullable private GapSink mGapSink;
    /** The camera's keep-out box in window px while Full screen hides Android's bars; null else. */
    @Nullable private int[] mCameraBox;
    /** How the spot meets the camera as last placed. */
    @NonNull private TopBarCamera.Answer mCamera = TopBarCamera.Answer.STAYS;
    /** Told when the spot rises past the camera or stops: what stands under it moves with it. */
    @Nullable private Runnable mRiseListener;
    /** Where the spot stands in the window, reused by every {@link #follow}. */
    @NonNull private final int[] mViewAt = new int[2];
    /** The plain view behind the spot that wears the far card's glass; null until given. */
    @Nullable private View mFar;
    private boolean mFarWorn;
    /** Whether the far card stands: both sides of the gap hold something; {@link #applyFar} applies it. */
    private boolean mFarWanted;
    private boolean mFarPosted;
    @NonNull private final Runnable mApplyFar = () -> {
        mFarPosted = false;
        applyFar();
    };
    /** The cards the view placed: whether there is a gap, and whether each side holds anything. */
    private boolean mCardsGap;
    private boolean mCardBefore;
    /** The span across the spot its glass wears ({@link #wornFromPx}); -1 for all of it. */
    private int mWornFromPx = -1;
    private int mWornToPx = -1;
    private boolean mCardAfter;
    private int mCardGapFromPx;
    private int mCardGapToPx;

    @NonNull private final FadingView mShown;
    /** Runs at each step of the spot's fade, and when it has gone. */
    @NonNull private Runnable mFades = () -> { };

    TopSpot(@NonNull View view, @NonNull java.util.function.DoubleSupplier cornerPx,
            @NonNull java.util.function.IntConsumer inset) {
        mView = view;
        mCornerPx = cornerPx;
        mInset = inset;
        mShown = new FadingView(view, this::fadeFar, this::gone);
        mDensity = view.getResources().getDisplayMetrics().density;
    }

    void setGlassSource(@Nullable GlassSource source) {
        if (source == mGlassSource) return;
        letGlassGo();
        mGlassSource = source;
        dressGlass();
    }

    /** Where the spot's glass starts across it, px: the card before or after the gap; -1 for all. */
    int wornFromPx() {
        return mWornFromPx;
    }

    /** Where the spot's glass ends across it, px; -1 for all of it. */
    int wornToPx() {
        return mWornToPx;
    }

    /** Whether it stands as a card each side of the camera's gap; a Docked bar stays one behind the camera. */
    boolean standsAsCards() {
        return !mDocked && mCardsGap && (mCardBefore || mCardAfter);
    }

    /** Whether the glass service's glass is worn. */
    boolean wearsGlass() {
        return mGlassWorn;
    }

    /**
     * Wears the Dock's glass while shown and sized, at the bar's corner: whole, or round the
     * camera's gap as a card each side that holds anything, the spot's own glass the first.
     */
    void dressGlass() {
        GlassSource source = mGlassSource;
        if (source == null || mView.getVisibility() != View.VISIBLE || mView.getWidth() <= 0
            || mView.getHeight() <= 0) {
            return;
        }
        float corner = (float) mCornerPx.getAsDouble();
        Drawable glass = source.glass(corner, mView);
        mGlassWorn = glass != null;
        boolean cards = glass != null && standsAsCards();
        int width = mView.getWidth();
        Drawable worn;
        if (cards) {
            // The spot's own card is the part before the gap when it holds anything, else the part after.
            worn = mCardBefore ? new CardGlass(glass, 0, mCardGapFromPx)
                : new CardGlass(glass, mCardGapToPx, width);
        } else {
            // Docked: the glass is laid past the top, where the outline's square corners clip it;
            // with a title line joined under all of it, past the bottom as well. A line that ends
            // beside a rail leaves part of the bottom edge bare: the glass is laid past the joined
            // side instead, so the edge keeps its rim.
            int extra = Math.round(corner) + 1;
            boolean whole = mLineBelowLeft && mLineBelowRight;
            worn = glass == null || (!mDocked && !mLineBelowLeft && !mLineBelowRight) ? glass
                : new FlushGlass(glass, mLineBelowLeft && !whole ? extra : 0, mDocked ? extra : 0,
                    mLineBelowRight && !whole ? extra : 0, whole ? extra : 0);
        }
        mView.setBackground(worn);
        cutToLine();
        mWornFromPx = cards ? (mCardBefore ? 0 : mCardGapToPx) : -1;
        mWornToPx = cards ? (mCardBefore ? mCardGapFromPx : width) : -1;
        boolean far = cards && mCardBefore && mCardAfter;
        if (far != mFarWanted || far) {
            mFarWanted = far;
            postFar();
        }
    }

    /** Applies the far card after this pass: its place, visibility and glass may ask for a layout. */
    private void postFar() {
        if (mFar == null || mFarPosted) return;
        mFarPosted = true;
        com.termux.app.window.AtOnce.post(mView, mApplyFar);
    }

    /**
     * The far card: the part after the gap while both sides hold something, worn by the view
     * behind the spot, standing where that part stands; else away, its glass let go.
     */
    private void applyFar() {
        View far = mFar;
        if (far == null) return;
        if (!mFarWanted || mGlassSource == null || mView.getVisibility() != View.VISIBLE) {
            hideFar();
            return;
        }
        fitFar();
        if (far.getVisibility() != View.VISIBLE) far.setVisibility(View.VISIBLE);
        fadeFar();
        dressFarGlass();
    }

    /** The far card's own glass, its whole size, once it is laid out. */
    private void dressFarGlass() {
        View far = mFar;
        GlassSource source = mGlassSource;
        if (far == null || source == null || !mFarWanted || far.getWidth() <= 0 || far.getHeight() <= 0) return;
        Drawable glass = source.glass((float) mCornerPx.getAsDouble(), far);
        mFarWorn = glass != null;
        far.setBackground(glass);
    }

    private void hideFar() {
        View far = mFar;
        if (far == null) return;
        if (mFarWorn && mGlassSource != null) mGlassSource.letGo(far);
        mFarWorn = false;
        if (far.getBackground() != null) far.setBackground(null);
        if (far.getVisibility() != View.GONE) far.setVisibility(View.GONE);
    }

    /**
     * Stands the far card over the part after the gap: the spot's place, in from its start by the
     * gap's end, as tall. Compares first, a layout only on a change; called outside layout passes.
     */
    private void fitFar() {
        View far = mFar;
        if (far == null) return;
        ViewGroup.LayoutParams own = mView.getLayoutParams();
        ViewGroup.LayoutParams its = far.getLayoutParams();
        if (own instanceof ViewGroup.MarginLayoutParams && its instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams a = (ViewGroup.MarginLayoutParams) own;
            ViewGroup.MarginLayoutParams b = (ViewGroup.MarginLayoutParams) its;
            int left = a.leftMargin + Math.max(0, mCardGapToPx);
            if (b.width != ViewGroup.LayoutParams.MATCH_PARENT || b.height != a.height || b.leftMargin != left
                || b.rightMargin != a.rightMargin || b.topMargin != a.topMargin) {
                b.width = ViewGroup.LayoutParams.MATCH_PARENT;
                b.height = a.height;
                b.leftMargin = left;
                b.rightMargin = a.rightMargin;
                b.topMargin = a.topMargin;
                far.setLayoutParams(b);
            }
        }
        if (far.getTranslationY() != mView.getTranslationY()) far.setTranslationY(mView.getTranslationY());
    }

    /**
     * The view behind the spot that wears the far card's glass: a plain view in the spot's layer,
     * under it, as large as the far card. Dressed again, in a posted step, whenever its size settles.
     */
    void setFarCard(@Nullable View far) {
        if (far == mFar) return;
        hideFar();
        mFar = far;
        if (far == null) return;
        far.setVisibility(View.GONE);
        far.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            // Inside this layout pass: its glass goes on in the posted step, which asks no layout here.
            if (r - l != or - ol || b - t != ob - ot) postFar();
        });
    }

    /**
     * The cards the view placed round the camera's gap ({@code gap}, {@code fromPx} to {@code toPx}
     * in the spot's x): whether the part before it and the part after it hold anything. Dressed
     * again only on a change.
     */
    void setCards(boolean gap, boolean before, boolean after, int fromPx, int toPx) {
        if (gap == mCardsGap && before == mCardBefore && after == mCardAfter && fromPx == mCardGapFromPx
            && toPx == mCardGapToPx) {
            return;
        }
        mCardsGap = gap;
        mCardBefore = before;
        mCardAfter = after;
        mCardGapFromPx = fromPx;
        mCardGapToPx = toPx;
        dressGlass();
    }

    /** Where the view takes the camera's gap; set once by the view. */
    void setGapSink(@Nullable GapSink sink) {
        mGapSink = sink;
    }

    /**
     * The camera's keep-out box, window px ({@code CameraHoleGeometry}), while Full screen hides
     * Android's bars; null otherwise. The spot rises past it where it can.
     */
    void setCameraBox(@Nullable int[] box) {
        if (java.util.Arrays.equals(box, mCameraBox)) return;
        mCameraBox = box == null ? null : box.clone();
        follow();
    }

    /** Told when the spot rises past the camera or stops rising. */
    void setRiseListener(@Nullable Runnable listener) {
        mRiseListener = listener;
    }

    /** Whether the spot stands at the screen's top past the camera rather than under it. */
    boolean rises() {
        // Out of Full screen it never rises, even while hidden and not yet followed.
        return mCameraBox != null && mCamera.rises;
    }

    /** Lets the glass go: its entry, and the background back to none; the far card's too. */
    void letGlassGo() {
        GlassSource source = mGlassSource;
        if (source != null) source.letGo(mView);
        mGlassWorn = false;
        FadingView.wearNothing(mView);
        hideFar();
    }

    /**
     * Brings the top spot in, or sends it away, by a fade; nothing happens when it already is. Its
     * glass goes with the last of it.
     */
    void show(boolean shown) {
        if (!mShown.show(shown) || !shown) return;
        follow();
        dressGlass();
    }

    /** Whether the spot stands: on its way out it draws on, but nothing is under or beside it. */
    boolean stands() {
        return mShown.stands();
    }

    /** Whether the spot only draws on, sent away. */
    boolean leaving() {
        return mShown.leaving();
    }

    /** The far card comes and goes with the spot. */
    private void fadeFar() {
        if (mFar != null) mFar.setAlpha(mView.getAlpha());
        mFades.run();
    }

    private void gone() {
        letGlassGo();
        mFades.run();
    }

    void setFadeListener(@NonNull Runnable fades) {
        mFades = fades;
    }

    void attached() {
        mView.getViewTreeObserver().addOnGlobalLayoutListener(mFollowLayout);
        follow();
    }

    void detached() {
        mView.getViewTreeObserver().removeOnGlobalLayoutListener(mFollowLayout);
    }

    /** Docked runs the spot from the screen's top behind Android's status bar; Floating stands it under. */
    void setDocked(boolean docked) {
        if (mDocked == docked) return;
        mDocked = docked;
        follow();
        dressGlass();
    }

    /**
     * Stands under Android's status bar and cutout (Floating), or from the screen's top with that
     * band as its room above the items (Docked); hidden or before insets, nothing moves. In Full
     * screen its items stand past the camera where it can ({@link TopBarCamera#answer}).
     */
    void follow() {
        if (mView.getVisibility() != View.VISIBLE) return;
        WindowInsets insets = mView.getRootWindowInsets();
        if (insets == null) return;
        // The status bar as it shows: hidden (fullscreen), it leaves no band to stand under.
        int status = androidx.core.view.WindowInsetsCompat.toWindowInsetsCompat(insets, mView)
            .getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars()).top;
        int cutout = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && insets.getDisplayCutout() != null) {
            cutout = insets.getDisplayCutout().getSafeInsetTop();
        }
        int layerTop = 0;
        if (mView.getParent() instanceof View) {
            ((View) mView.getParent()).getLocationInWindow(mLayerAt);
            layerTop = mLayerAt[1];
        }
        TopBarCamera.Answer camera = camera(status);
        boolean riseMoved = camera.rises != mCamera.rises;
        mCamera = camera;
        int under = TopBarCamera.cutoutUnderPx(camera.rises, cutout);
        float top = mDocked ? -layerTop : TopStatusBar.topInLayerPx(status, under, layerTop, mDensity);
        mInsetPx = mDocked ? TopStatusBar.dockedInsetPx(status, cutout, camera.rises, mDensity) : 0;
        mInset.accept(mInsetPx);
        if (mView.getTranslationY() != top) mView.setTranslationY(top);
        if (mGapSink != null) mGapSink.gap(camera.gapFromPx, camera.gapToPx);
        if (mFar != null && mFar.getVisibility() == View.VISIBLE) postFar();
        if (riseMoved && mRiseListener != null) mRiseListener.run();
    }

    /** How the spot, risen to the screen's top under a {@code statusPx} status bar, meets the camera. */
    @NonNull
    private TopBarCamera.Answer camera(int statusPx) {
        int[] box = mCameraBox;
        if (box == null || mView.getWidth() <= 0 || mView.getHeight() <= 0) {
            return TopBarCamera.Answer.STAYS;
        }
        mView.getLocationInWindow(mViewAt);
        int risenTop = StatusPlacement.topBarTopPx(statusPx, 0, mDensity);
        int minSide = com.termux.app.chrome.CameraHoleGeometry.minSidePx(
            (float) mCornerPx.getAsDouble(), mDensity);
        return TopBarCamera.answer(box, mViewAt[0], mViewAt[0] + mView.getWidth(), risenTop,
            risenTop + mView.getHeight() - mInsetPx, minSide);
    }
}
