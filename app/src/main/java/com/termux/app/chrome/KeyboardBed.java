package com.termux.app.chrome;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A flat colour the in-app keyboard's host wears over its own material, whatever that is (glass,
 * the Docked sheet's, a floating card's), with a hairline round a card: the keyboard while it
 * types into a Linux app's window. The host's outline gives it its shape. Whole, the material
 * under it is not drawn. One instance per keyboard; allocation free.
 */
public final class KeyboardBed {

    @NonNull private final Layers mLayers;
    private float mShare;

    /** @param hairlinePx the width of the line round a card */
    public KeyboardBed(float hairlinePx) {
        mLayers = new Layers(hairlinePx);
    }

    /** Whether the host wears the bed at all. */
    public boolean worn() {
        return mShare > 0f;
    }

    /**
     * The bed's fill and hairline, and how much of it lies over the host's material (0..1).
     *
     * @return whether the host starts or stops wearing it, so its background is to be set again
     */
    public boolean set(@ColorInt int fill, @ColorInt int edge, float share) {
        boolean was = worn();
        mShare = Math.max(0f, Math.min(1f, share));
        mLayers.set(fill, edge, mShare);
        return was != worn();
    }

    /** The corner radius of the card the hairline goes round; negative where the keyboard is no card. */
    public void setCard(float radiusPx) {
        mLayers.setCard(radiusPx);
    }

    /** What the fill carries over its colour: a case's own drawing, null for none ({@link RetroCaseSkin#drawFinish}). */
    public void setFinish(@Nullable RetroCaseSkin skin) {
        mLayers.setFinish(skin);
    }

    /** What the host's background is, given its own: {@code inner} itself while the bed is not worn. */
    @Nullable
    public Drawable dress(@Nullable Drawable inner) {
        if (!worn()) {
            mLayers.setInner(null);
            return inner;
        }
        mLayers.setInner(inner);
        return mLayers;
    }

    private static final class Layers extends Drawable {
        @Nullable private Drawable mInner;
        @NonNull private final Paint mFill = new Paint();
        @NonNull private final Paint mEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float mRadius = -1f;
        private float mShare;
        private boolean mWhole;
        @Nullable private RetroCaseSkin mFinish;

        Layers(float hairlinePx) {
            mEdge.setStyle(Paint.Style.STROKE);
            mEdge.setStrokeWidth(hairlinePx);
        }

        void set(@ColorInt int fill, @ColorInt int edge, float share) {
            mShare = share;
            int fillNow = GlassGround.faded(fill, Math.round(255f * share));
            int edgeNow = GlassGround.faded(edge, Math.round(255f * share));
            if (fillNow == mFill.getColor() && edgeNow == mEdge.getColor()) return;
            mFill.setColor(fillNow);
            mEdge.setColor(edgeNow);
            mWhole = (fillNow >>> 24) == 255;
            invalidateSelf();
        }

        void setCard(float radiusPx) {
            if (radiusPx == mRadius) return;
            mRadius = radiusPx;
            invalidateSelf();
        }

        void setFinish(@Nullable RetroCaseSkin skin) {
            if (skin == mFinish) return;
            mFinish = skin;
            invalidateSelf();
        }

        void setInner(@Nullable Drawable inner) {
            if (mInner == inner) return;
            // The glass let go of has its own tint again.
            GlassWash.apply(mInner, 1f);
            mInner = inner;
            if (inner != null) inner.setBounds(getBounds());
            invalidateSelf();
        }

        @Override
        protected void onBoundsChange(@NonNull Rect bounds) {
            if (mInner != null) mInner.setBounds(bounds);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (mInner != null && !mWhole) {
                // A case is the only colour over the glass, as on the bars (SwappingGlass); a window's colour is whole.
                GlassWash.apply(mInner, mFinish == null ? 1f : 1f - mShare);
                mInner.draw(canvas);
            }
            Rect b = getBounds();
            canvas.drawRect(b, mFill);
            if (mFinish != null) mFinish.drawFinish(canvas, b, 0f, mFill.getAlpha() / 255f);
            if (mRadius < 0f) return;
            float in = mEdge.getStrokeWidth() / 2f;
            float radius = Math.max(0f, mRadius - in);
            canvas.drawRoundRect(b.left + in, b.top + in, b.right - in, b.bottom - in, radius, radius, mEdge);
        }

        // Neutral to the host's layout, as the sheet's layers are (KeyboardSheetSkin).
        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(@Nullable ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public int getIntrinsicWidth() { return 0; }
        @Override public int getIntrinsicHeight() { return 0; }
        @Override public int getMinimumWidth() { return 0; }
        @Override public int getMinimumHeight() { return 0; }
    }
}
