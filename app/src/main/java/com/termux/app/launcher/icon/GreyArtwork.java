package com.termux.app.launcher.icon;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * App artwork in grey, for Monochrome icons. It is what it was in everything but colour: a bitmap
 * keeps its size, an adaptive icon keeps its two layers (the Dock composes it from them), and
 * artwork that holds no pixels still holds none.
 */
final class GreyArtwork {

    private static final float THIRD = 0.33f;

    private GreyArtwork() {
    }

    @Nullable
    static Drawable of(@NonNull Resources resources, @Nullable Drawable source) {
        if (source == null || source instanceof Grey) return source;
        if (source instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable) source;
            return new AdaptiveIconDrawable(layer(resources, adaptive.getBackground()),
                layer(resources, adaptive.getForeground()));
        }
        Bitmap bitmap = source instanceof BitmapDrawable ? ((BitmapDrawable) source).getBitmap() : null;
        if (bitmap == null) return layer(resources, source);
        try {
            Bitmap grey = Bitmap.createBitmap(bitmap.getWidth(), bitmap.getHeight(), Bitmap.Config.ARGB_8888);
            grey.setDensity(bitmap.getDensity());
            new Canvas(grey).drawBitmap(bitmap, 0f, 0f, greyPaint());
            return MaskedArtwork.is(source)
                ? MaskedArtwork.of(resources, grey) : new BitmapDrawable(resources, grey);
        } catch (RuntimeException | OutOfMemoryError e) {
            // The same pixels, turned grey each time they are drawn.
            return layer(resources, source);
        }
    }

    /** {@code colour} as the grey it is drawn in, its alpha kept. */
    static int of(int colour) {
        int grey = Math.round(THIRD * (Color.red(colour) + Color.green(colour) + Color.blue(colour)));
        return Color.argb(Color.alpha(colour), grey, grey, grey);
    }

    /** {@code source} drawn grey; its own copy, since a layer belongs to the icon it came in. */
    @Nullable
    private static Drawable layer(@NonNull Resources resources, @Nullable Drawable source) {
        if (source == null) return null;
        Drawable.ConstantState state = source.getConstantState();
        return new Grey(state == null ? source : state.newDrawable(resources).mutate());
    }

    @NonNull
    private static Paint greyPaint() {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        paint.setColorFilter(new ColorMatrixColorFilter(new float[] {
            THIRD, THIRD, THIRD, 0, 0,
            THIRD, THIRD, THIRD, 0, 0,
            THIRD, THIRD, THIRD, 0, 0,
            0, 0, 0, 1, 0
        }));
        return paint;
    }

    /** Draws what it wraps in grey, holding no pixels of its own. */
    private static final class Grey extends DrawableWrapper {
        private final Paint grey = greyPaint();
        private final RectF box = new RectF();
        /** A tint asked of this drawable goes over the grey, not under it. */
        @Nullable private Paint tint;

        Grey(@NonNull Drawable source) {
            super(source);
        }

        @Override public void draw(@NonNull Canvas canvas) {
            // Bounded: a layer without bounds is as large as the canvas it is drawn on.
            box.set(getBounds());
            int outer = tint == null ? canvas.save() : canvas.saveLayer(box, tint);
            canvas.saveLayer(box, grey);
            super.draw(canvas);
            canvas.restoreToCount(outer);
        }

        @Override public void setColorFilter(@Nullable ColorFilter filter) {
            tint = filter == null ? null : new Paint();
            if (tint != null) tint.setColorFilter(filter);
            invalidateSelf();
        }

        /** Null when the wrapped drawable cannot be copied, as for any drawable. */
        @Nullable @Override public ConstantState getConstantState() {
            Drawable source = getDrawable();
            ConstantState state = source == null ? null : source.getConstantState();
            return state == null ? null : new State(state);
        }

        private static final class State extends ConstantState {
            private final ConstantState source;

            State(@NonNull ConstantState source) {
                this.source = source;
            }

            @NonNull @Override public Drawable newDrawable() {
                return new Grey(source.newDrawable());
            }

            @NonNull @Override public Drawable newDrawable(@Nullable Resources resources) {
                return new Grey(source.newDrawable(resources));
            }

            @Override public int getChangingConfigurations() {
                return source.getChangingConfigurations();
            }
        }
    }
}
