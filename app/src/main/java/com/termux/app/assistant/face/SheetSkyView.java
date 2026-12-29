package com.termux.app.assistant.face;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.StarfieldSky;

/**
 * The night under the AI page's dots ({@link SheetSky}): a view for each depth, so that a slide of the page only
 * moves them, the far ones least, and draws nothing again. At rest it asks for no frame.
 */
final class SheetSkyView extends FrameLayout {

    /** The panes' star colours. */
    private static final int BLUE = Color.rgb(191, 217, 255), WARM = Color.rgb(255, 217, 166);

    private final Depth[] depths = new Depth[StarfieldSky.LAYERS.length];
    private float amount;

    SheetSkyView(@NonNull Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        for (int i = 0; i < depths.length; i++) {
            depths[i] = new Depth(context, StarfieldSky.LAYERS[i]);
            addView(depths[i], new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    /** How much of the look is drawn ({@link com.termux.app.terminal.RetroTuning#amount}). */
    void setAmount(float amount) {
        if (this.amount == amount) return;
        this.amount = amount;
        int[] bottom = night(StarfieldSky.SKY_BOTTOM), top = night(StarfieldSky.SKY_TOP);
        android.graphics.drawable.GradientDrawable night = new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
            new int[] {Color.argb(bottom[0], bottom[1], bottom[2], bottom[3]), Color.argb(top[0], top[1], top[2], top[3])});
        setBackground(night);
        for (Depth depth : depths) depth.invalidate();
    }

    /** One of the sky's two ends as much as it lies over the glass: alpha, red, green, blue. */
    private int[] night(float[] rgb) {
        return new int[] {Math.round(255f * StarfieldSky.NIGHT_TINT * Math.min(1f, amount)), Math.round(255f * rgb[0]),
            Math.round(255f * rgb[1]), Math.round(255f * rgb[2])};
    }

    /** The page stands {@code x} px from its place: each depth goes with it only as far as it rides with it. */
    void slide(float x) {
        for (Depth depth : depths) depth.setTranslationX(-x * (1f - depth.layer.ride));
    }

    private static final class Depth extends View {
        private static final int LEVELS = 6;

        final StarfieldSky.Layer layer;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Nullable private SheetSky sky;
        private float[] points = new float[0];

        Depth(@NonNull Context context, @NonNull StarfieldSky.Layer layer) {
            super(context);
            this.layer = layer;
            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            sky = null;
        }

        /** The page's width of it is enough: what a layer that stays behind leaves bare is past the screen's edge. */
        @NonNull
        private SheetSky sky() {
            if (sky == null) {
                android.util.DisplayMetrics screen = getResources().getDisplayMetrics();
                sky = SheetSky.build(layer, getWidth(), getHeight(), screen.heightPixels,
                    screen.heightPixels >= screen.widthPixels);
                points = new float[2 * sky.count];
            }
            return sky;
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float amount = ((SheetSkyView) getParent()).amount;
            if (amount <= 0f) return;
            SheetSky s = sky();
            run(canvas, s, true, amount);
            run(canvas, s, false, amount);
            glints(canvas, s, amount);
        }

        /** Every star's halo, or every star: one run of points for each colour and step of brightness. */
        private void run(Canvas canvas, SheetSky s, boolean halo, float amount) {
            paint.setStrokeWidth(2f * s.radius * (halo ? SheetSky.HALO : 1f));
            for (int warm = 0; warm < 2; warm++) {
                for (int level = 0; level < LEVELS; level++) {
                    int n = 0;
                    for (int i = 0; i < s.count; i++) {
                        int at = i * SheetSky.STRIDE;
                        if ((s.stars[at + 3] == SheetSky.WARM) != (warm == 1)) continue;
                        if (Math.min(LEVELS - 1, (int) (s.stars[at + 2] * LEVELS)) != level) continue;
                        points[n++] = s.stars[at];
                        points[n++] = s.stars[at + 1];
                    }
                    if (n == 0) continue;
                    float bright = (level + .5f) / LEVELS * (halo ? SheetSky.HALO_ALPHA : 1f) * amount;
                    paint.setColor(warm == 1 ? WARM : BLUE);
                    paint.setAlpha(Math.round(255f * Math.min(1f, bright)));
                    canvas.drawPoints(points, 0, n, paint);
                }
            }
        }

        /** The cross of light on the brightest few. */
        private void glints(Canvas canvas, SheetSky s, float amount) {
            if (layer.glint <= 0f) return;
            paint.setColor(BLUE);
            paint.setStrokeWidth(Math.max(1f, .3f * s.radius));
            for (int i = 0; i < s.count; i++) {
                int at = i * SheetSky.STRIDE;
                if (s.stars[at + 3] != SheetSky.GLINT) continue;
                float x = s.stars[at], y = s.stars[at + 1];
                for (int k = 1; k <= 3; k++) {
                    float reach = s.radius * (1f + 1.1f * k);
                    paint.setAlpha(Math.round(255f * Math.min(1f, .3f * amount * s.stars[at + 2])));
                    canvas.drawLine(x - reach, y, x + reach, y, paint);
                    canvas.drawLine(x, y - reach, x, y + reach, paint);
                }
            }
        }

        @Override
        public boolean hasOverlappingRendering() {
            return false;
        }
    }
}
