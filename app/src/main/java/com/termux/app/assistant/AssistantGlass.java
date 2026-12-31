package com.termux.app.assistant;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle;

/**
 * One piece of the glass the Assistant's controls and cards are made of (ADR 0097): a body lit from its upper left, a
 * light edge on top and a hairline all round. It blurs nothing by itself: the page under it is blurred already, and what
 * opens in the Dock stands on the Dock's own glass.
 */
final class AssistantGlass extends Drawable {

    /** How much of what is under it shows. */
    enum Body {
        /** A control on the page. */ CLEAR,
        /** A card that is read. */ CARD,
        /** For a page that has no glass itself, and who asked for contrast. */ SOLID
    }

    private final float density;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final int[] body;
    private final int rim, light;
    private final float radiusPx;
    private int alpha = 255;

    AssistantGlass(@NonNull AssistantUi.Palette p, @NonNull Body kind, float radiusDp, float density) {
        this.density = density;
        radiusPx = radiusDp * density;
        body = body(p, kind);
        boolean dark = isDark(p);
        rim = ColorUtils.setAlphaComponent(dark ? Color.WHITE : p.onSurface, dark ? 24 : 28);
        light = ColorUtils.setAlphaComponent(Color.WHITE, dark ? 51 : 255);
        edge.setStyle(Paint.Style.STROKE);
    }

    static boolean isDark(@NonNull AssistantUi.Palette p) {
        return ColorUtils.calculateLuminance(p.onSurface) > .5;
    }

    /** Its colour at the top, in the middle and at the foot, of the hue the page's surfaces have. */
    @NonNull
    static int[] body(@NonNull AssistantUi.Palette p, @NonNull Body kind) {
        boolean dark = isDark(p);
        double[] tones = !dark ? new double[] {100, 99, 97} : kind == Body.CLEAR ? new double[] {48, 20, 17} : new double[] {29, 14, 11};
        int[] alphas = kind == Body.SOLID ? new int[] {255, 255, 255}
            : dark ? kind == Body.CLEAR ? new int[] {107, 133, 148} : new int[] {219, 230, 235}
            : kind == Body.CLEAR ? new int[] {219, 204, 189} : new int[] {247, 245, 242};
        int[] out = new int[3];
        for (int i = 0; i < out.length; i++) out[i] = ColorUtils.setAlphaComponent(BuiltinWidgetStyle.atTone(p.surfaceHighest, tones[i]), alphas[i]);
        return out;
    }

    /** What its words are read on at the least, over {@code under}. */
    @ColorInt
    static int ground(@NonNull AssistantUi.Palette p, @NonNull Body kind, @ColorInt int under) {
        return ColorUtils.compositeColors(body(p, kind)[0], ColorUtils.setAlphaComponent(under, 255));
    }

    @Override
    protected void onBoundsChange(@NonNull Rect b) {
        // From the upper left to the lower right, steep: a wide piece is lit along its top.
        float lean = b.height() * .21f;
        fill.setShader(new LinearGradient(b.left, b.top, b.left + lean, b.bottom, body, new float[] {0f, .45f, 1f}, Shader.TileMode.CLAMP));
        float r = Math.min(radiusPx, b.height() / 2f);
        edge.setShader(new LinearGradient(0f, b.top, 0f, b.top + Math.max(1f, Math.min(r, b.height() / 2f)),
            ColorUtils.compositeColors(light, rim), rim, Shader.TileMode.CLAMP));
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float r = Math.min(radiusPx, Math.min(b.width(), b.height()) / 2f);
        fill.setAlpha(alpha);
        edge.setAlpha(alpha);
        rect.set(b);
        canvas.drawRoundRect(rect, r, r, fill);
        float line = Math.max(1f, density);
        edge.setStrokeWidth(line);
        rect.inset(line / 2f, line / 2f);
        canvas.drawRoundRect(rect, r - line / 2f, r - line / 2f, edge);
    }

    @Override
    public void getOutline(@NonNull android.graphics.Outline outline) {
        Rect b = getBounds();
        outline.setRoundRect(b, Math.min(radiusPx, Math.min(b.width(), b.height()) / 2f));
        outline.setAlpha(0f);
    }

    @Override
    public void setAlpha(int alpha) {
        if (this.alpha == alpha) return;
        this.alpha = alpha;
        invalidateSelf();
    }

    @Override public int getAlpha() { return alpha; }
    @Override public void setColorFilter(@Nullable ColorFilter filter) { fill.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
