package com.termux.app.controlbar;

import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What a {@link ControlBarView} standing in the top spot does beyond the Dock: it stands under
 * Android's status bar and cutout ({@link TopStatusBar#topInLayerPx}), wears the Dock's glass while
 * it is shown and sized, and lets the glass go when hidden. The view calls in from its own hooks.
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
        void letGo(@NonNull View anchor);
    }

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

    TopSpot(@NonNull View view, @NonNull java.util.function.DoubleSupplier cornerPx,
            @NonNull java.util.function.IntConsumer inset) {
        mView = view;
        mCornerPx = cornerPx;
        mInset = inset;
        mDensity = view.getResources().getDisplayMetrics().density;
    }

    void setGlassSource(@Nullable GlassSource source) {
        if (source == mGlassSource) return;
        letGlassGo();
        mGlassSource = source;
        dressGlass();
    }

    /** Whether the glass service's glass is worn. */
    boolean wearsGlass() {
        return mGlassWorn;
    }

    /** Wears the Dock's glass while shown and sized, at the bar's corner. */
    void dressGlass() {
        GlassSource source = mGlassSource;
        if (source == null || mView.getVisibility() != View.VISIBLE || mView.getWidth() <= 0
            || mView.getHeight() <= 0) {
            return;
        }
        float corner = (float) mCornerPx.getAsDouble();
        Drawable glass = source.glass(corner, mView);
        mGlassWorn = glass != null;
        // Docked: the glass is laid past the top, where the outline's square corners clip it.
        mView.setBackground(glass != null && mDocked
            ? new FlushGlass(glass, ControlBarPlacement.FlushEdge.TOP, Math.round(corner) + 1) : glass);
    }

    /** Lets the glass go: its entry, and the background back to none. */
    void letGlassGo() {
        GlassSource source = mGlassSource;
        if (source != null) source.letGo(mView);
        mGlassWorn = false;
        if (mView.getBackground() != null) mView.setBackground(null);
    }

    /** Shows or hides the top spot; nothing happens when it already is. */
    void show(boolean shown) {
        int visibility = shown ? View.VISIBLE : View.GONE;
        if (mView.getVisibility() == visibility) return;
        mView.setVisibility(visibility);
        if (shown) {
            follow();
            dressGlass();
        } else {
            letGlassGo();
        }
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
     * band as its room above the items (Docked); hidden or before insets, nothing moves.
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
        float top = mDocked ? -layerTop : TopStatusBar.topInLayerPx(status, cutout, layerTop, mDensity);
        mInset.accept(mDocked ? TopStatusBar.dockedInsetPx(status, cutout) : 0);
        if (mView.getTranslationY() != top) mView.setTranslationY(top);
    }
}
