package com.termux.app.terminal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.color.MaterialColors;
import com.termux.R;

/**
 * One frame's border: the shared glass rim, or the plain line. Held by whoever owns the frame, one
 * instance per frame, and re-applied on every render; it reuses the live drawable when nothing has
 * changed. Shared by the pages that stand beside the desktop: Home's, the AI page and the Display.
 */
public final class PaneRim {

    /** The plain stroke's width: the shared rim's hairline, the line a corner tab lines up against. */
    public static final float STOCK_STROKE_DP = 1f;

    /** {@link #STOCK_STROKE_DP} in pixels. */
    public static float stockStrokePx(float density) {
        return STOCK_STROKE_DP * density;
    }

    /**
     * How wide the edge of a glass surface is at this density: 1dp, painted just inside its bounds,
     * so it is also how far in from its box anything lining up against that edge (a corner tab, the
     * keyboard's pill) has to start.
     */
    public static float glassStrokePx(float density) {
        return Math.max(1f, density);
    }

    /**
     * Whether a page with no glass still wears the plain line: the border preference is on
     * ({@link PaneSurfaceStyle#paneBorderEnabled}), so every place's frame draws its line.
     */
    public static boolean plainBorderWanted(@Nullable PaneSurfaceStyle style) {
        return style != null && style.paneBorderEnabled();
    }

    private Drawable mDrawable;
    private boolean mGlass;
    private boolean mGradientRim;
    private boolean mDocked;
    private boolean mOpeningLine;
    /** The slab whose own edge the resting rim yields to, or null; see {@link #slabEdgeOf}. */
    @Nullable private SlabEdge mSlab;
    private float mRadiusPx;
    /**
     * How much of the rim the wall's travel leaves showing, 1 at rest: a page mid-slide draws
     * no outline, so two frames are never seen side by side (PaneWallPolicy#outlineAlpha).
     */
    private float mTravelAlpha = 1f;

    /**
     * Puts the border on {@code frame}.
     *
     * @param glass whether the page is a glass slab
     * @param radiusPx the pane's radius as the surface asks for it; every drawable caps it
     *                 against the frame's live bounds on each draw ({@link PaneShape})
     * @param style where the shared rim comes from; null in a bare test
     * @return true while the frame carries a border
     */
    public boolean apply(@NonNull FrameLayout frame, boolean glass, float radiusPx,
                         @Nullable PaneSurfaceStyle style) {
        float radius = Math.max(0f, radiusPx);
        boolean gradientRim = style != null && style.paneGlassRimWanted();
        SlabEdge slab = glass && style != null ? slabEdgeOf(frame) : null;
        boolean docked = style != null && style.paneDocked();
        boolean openingLine = style != null && style.paneOpeningLine();

        boolean reusable = mDrawable != null && frame.getForeground() == mDrawable
            && mGlass == glass && mRadiusPx == radius && mGradientRim == gradientRim && mDocked == docked
            && mOpeningLine == openingLine && mSlab == slab;
        if (reusable) return true;

        releaseDrawable();
        mGlass = glass;
        mGradientRim = gradientRim;
        mDocked = docked;
        mOpeningLine = openingLine;
        mSlab = slab;
        mRadiusPx = radius;
        float density = frame.getResources().getDisplayMetrics().density;
        // The Docked insert wears the opening's line rather than the glass's rim: a SharedRim with no
        // style to build from is that line. Over a glass slab the rim yields to the slab's own edge
        // whenever its program draws one.
        mDrawable = docked ? new PaneDividerEdges(frame, lineColour(frame.getContext()), density)
            : new SharedRim(frame.getContext(), openingLine ? null : style, radius, density,
                openingLine ? null : slab);
        frame.setForeground(mDrawable);
        mDrawable.setAlpha(Math.round(255 * mTravelAlpha));
        return true;
    }

    /**
     * A pane's glass slab as its border sees it: whether the slab's program draws the outline right
     * now, and a way to hear when that changes. {@link PaneGlassBackdropView} is the one in the
     * app; the border asks the slab, never the look, so a slab drawn plain keeps its line.
     */
    public interface SlabEdge {
        /** True while the slab's own program draws its outline, the gathered light. */
        boolean drawsEdge();

        /** Run once {@link #drawsEdge} has changed; null for no one. One listener per slab. */
        void setOnEdgeChanged(@Nullable Runnable onEdgeChanged);
    }

    /**
     * The glass slab standing in {@code frame}: a direct child, or one level down, that answers
     * {@link SlabEdge}; null for a frame with none. Read on a border's build, never per draw.
     */
    @Nullable
    static SlabEdge slabEdgeOf(@NonNull android.view.ViewGroup frame) {
        for (int i = 0; i < frame.getChildCount(); i++) {
            android.view.View child = frame.getChildAt(i);
            if (child instanceof SlabEdge) return (SlabEdge) child;
        }
        for (int i = 0; i < frame.getChildCount(); i++) {
            android.view.View child = frame.getChildAt(i);
            if (!(child instanceof android.view.ViewGroup)) continue;
            android.view.ViewGroup group = (android.view.ViewGroup) child;
            for (int j = 0; j < group.getChildCount(); j++)
                if (group.getChildAt(j) instanceof SlabEdge) return (SlabEdge) group.getChildAt(j);
        }
        return null;
    }

    /**
     * The plain line's colour: the theme's outline role (so light, dark, black and the scheme's
     * chrome each resolve their own) at the divider's strength. Also the Docked opening's line.
     */
    public static int lineColour(@NonNull Context context) {
        return ColorUtils.setAlphaComponent(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOutline,
            ContextCompat.getColor(context, R.color.termux_outline_variant)), 150);
    }

    private static Drawable stroke(float radius, int colour, float density) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.TRANSPARENT);
        d.setCornerRadius(radius);
        d.setStroke(Math.max(1, Math.round(stockStrokePx(density))), colour);
        return d;
    }

    /**
     * How much of the border the wall's slide leaves showing, 0 to 1.
     */
    public void setTravelAlpha(float alpha) {
        float clamped = Float.isNaN(alpha) ? 1f : Math.max(0f, Math.min(1f, alpha));
        if (mTravelAlpha == clamped) return;
        mTravelAlpha = clamped;
        if (mDrawable != null) mDrawable.setAlpha(Math.round(255 * mTravelAlpha));
    }

    /** Take the border off {@code frame}. */
    public void clear(@NonNull FrameLayout frame) {
        releaseDrawable();
        frame.setForeground(null);
    }

    private void releaseDrawable() {
        if (mSlab != null && mDrawable instanceof SharedRim) mSlab.setOnEdgeChanged(null);
        mDrawable = null;
    }

    /**
     * The rim every other surface wears, cut at this pane's radius capped for its live bounds.
     * The style builds it (hairline or gradient, per preset); with no style it is the
     * outline-colour hairline, which is also the Docked opening's line ({@link #openingLine}).
     * Over a slab whose program draws the edge ({@link SlabEdge#drawsEdge}) it draws nothing, asked
     * on every draw and redrawn when the slab says it changed: the frame still carries its border,
     * so the decision and its reuse read as for any rim, and a slab that goes plain gets it back.
     */
    private static final class SharedRim extends Drawable {
        private final PaneSurfaceStyle mStyle;
        private final float mRequestedRadiusPx;
        private final float mDensity;
        private final int mFallbackColour;
        /** The slab whose own edge this rim yields to, or null for none. */
        @Nullable private final SlabEdge mSlab;
        private Drawable mInner;
        private float mInnerRadiusPx = -1f;
        private int mAlpha = 255;

        SharedRim(@NonNull Context context, @Nullable PaneSurfaceStyle style, float radiusPx,
                  float density, @Nullable SlabEdge slab) {
            mStyle = style;
            mRequestedRadiusPx = radiusPx;
            mDensity = density;
            mFallbackColour = lineColour(context);
            mSlab = slab;
            if (slab != null) slab.setOnEdgeChanged(this::invalidateSelf);
        }

        @Override
        protected void onBoundsChange(@NonNull Rect bounds) {
            android.os.Trace.beginSection("Pane.rim.resize");
            try {
                onBoundsChangeImpl(bounds);
            } finally {
                android.os.Trace.endSection();
            }
        }

        private void onBoundsChangeImpl(@NonNull Rect bounds) {
            float radius = PaneShape.radiusForBounds(mRequestedRadiusPx, bounds.width(),
                bounds.height());
            if (mInner == null || radius != mInnerRadiusPx) {
                Drawable built = mStyle == null ? null : mStyle.paneRimDrawable(radius);
                mInner = built != null ? built : stroke(radius, mFallbackColour, mDensity);
                mInnerRadiusPx = radius;
                mInner.setAlpha(mAlpha);
            }
            mInner.setBounds(bounds);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (mSlab != null && mSlab.drawsEdge()) return;
            if (mInner != null) mInner.draw(canvas);
        }

        @Override public void setAlpha(int alpha) {
            mAlpha = alpha;
            if (mInner != null) mInner.setAlpha(alpha);
            invalidateSelf();
        }

        @Override public void setColorFilter(@Nullable ColorFilter colorFilter) {
            if (mInner != null) mInner.setColorFilter(colorFilter);
        }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
