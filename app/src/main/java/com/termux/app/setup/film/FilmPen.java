package com.termux.app.setup.film;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What every film is drawn with: a stage of {@link #W} by {@link #H}, solid blocks with bars for
 * text, hills, and a finger. Nothing is kept between two pictures but the paints.
 */
final class FilmPen {

    static final float W = 320f;
    static final float H = 400f;
    /** The panes' room on the stage, and the gap between two of them. */
    static final float LEFT = 24f;
    static final float TOP = 34f;
    static final float RIGHT = 296f;
    static final float BOTTOM = 366f;
    static final float GAP = 10f;

    @NonNull final FilmColours colours;
    @NonNull final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull final Path path = new Path();
    @NonNull private final RectF mBox = new RectF();
    @NonNull private final Typeface mFace;
    @NonNull private final Shader mGround;
    /** Everything drawn is this see-through, until it is set again. */
    float alpha = 1f;
    Canvas canvas;

    FilmPen(@NonNull FilmColours colours, @Nullable Typeface face) {
        this.colours = colours;
        mFace = face == null ? Typeface.MONOSPACE : face;
        mGround = new LinearGradient(0, 0, 0, H, colours.groundTop, colours.groundBottom, Shader.TileMode.CLAMP);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    // ---- time ----------------------------------------------------------------------------------

    static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    static float lerp(float a, float b, float p) {
        return a + (b - a) * p;
    }

    private static float ease(float p) {
        return p < .5f ? 4f * p * p * p : 1f - (float) Math.pow(-2f * p + 2f, 3) / 2f;
    }

    /** How far {@code t} is from {@code a} to {@code b}, 0 to 1, easing in and out. */
    static float seg(float t, float a, float b) {
        return ease(even(t, a, b));
    }

    /** The same at an even pace. */
    static float even(float t, float a, float b) {
        return clamp((t - a) / (b - a));
    }

    /** The same, passing the end a little and coming back to it. */
    static float settle(float t, float a, float b) {
        float p = even(t, a, b) - 1f;
        return 1f + 2.25f * p * p * p + 1.25f * p * p;
    }

    /** A value that moves through {@code at}: pairs of a time and the value there. */
    static float keys(float t, @NonNull float... at) {
        if (t <= at[0]) return at[1];
        for (int i = 2; i < at.length; i += 2)
            if (t <= at[i]) return lerp(at[i - 1], at[i + 1], seg(t, at[i - 2], at[i]));
        return at[at.length - 1];
    }

    /** The same number for the same {@code n}, 0 to 1. */
    static float hash(float n) {
        double s = Math.sin(n * 127.1) * 43758.5453;
        return (float) (s - Math.floor(s));
    }

    static float sin(float a) {
        return (float) Math.sin(a);
    }

    static float cos(float a) {
        return (float) Math.cos(a);
    }

    static boolean caret(float t) {
        return t * 1.6f % 1f < .55f;
    }

    // ---- shapes --------------------------------------------------------------------------------

    /** The paint filled with {@code colour}, as see-through as {@link #alpha} says. */
    @NonNull
    Paint fill(@ColorInt int colour) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colour);
        paint.setAlpha(Math.round(Color.alpha(colour) * clamp(alpha)));
        return paint;
    }

    @NonNull
    Paint stroke(@ColorInt int colour, float width) {
        fill(colour).setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        return paint;
    }

    @NonNull
    Paint shade(@NonNull Shader shader) {
        fill(Color.BLACK).setShader(shader);
        return paint;
    }

    void rect(float x, float y, float w, float h, @ColorInt int colour) {
        canvas.drawRect(x, y, x + w, y + h, fill(colour));
    }

    void round(float x, float y, float w, float h, float r, @ColorInt int colour) {
        round(x, y, w, h, r, fill(colour));
    }

    void round(float x, float y, float w, float h, float r, @NonNull Paint with) {
        if (w <= 0f || h <= 0f) return;
        float corner = Math.min(r, Math.min(w, h) / 2f);
        canvas.drawRoundRect(x, y, x + w, y + h, corner, corner, with);
    }

    void dot(float x, float y, float r, @ColorInt int colour) {
        canvas.drawCircle(x, y, r, fill(colour));
    }

    void clipRound(float x, float y, float w, float h, float r) {
        path.rewind();
        mBox.set(x, y, x + Math.max(0f, w), y + Math.max(0f, h));
        path.addRoundRect(mBox, r, r, Path.Direction.CW);
        canvas.clipPath(path);
    }

    void line(@ColorInt int colour, float width, @NonNull float... points) {
        path.rewind();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
        canvas.drawPath(path, stroke(colour, width));
    }

    /** What stands on the stage casts a shadow, a longer one the higher it is held. */
    void lift(float lift) {
        paint.setShadowLayer(7f + 13f * lift, 0f, 5f + 16f * lift, Color.argb(Math.round(115 * clamp(alpha)), 0, 0, 0));
    }

    void flat() {
        paint.clearShadowLayer();
    }

    float text(@NonNull String words, float x, float y, float size, boolean bold, @ColorInt int colour) {
        fill(colour);
        face(size, bold);
        canvas.drawText(words, x, y, paint);
        float width = paint.measureText(words);
        paint.setFakeBoldText(false);
        return width;
    }

    private void face(float size, boolean bold) {
        paint.setTypeface(mFace);
        paint.setTextSize(size);
        paint.setFakeBoldText(bold);
    }

    // ---- the stage -----------------------------------------------------------------------------

    void ground(float dy) {
        hills(dy, true);
    }

    void hills(float dy, boolean moon) {
        alpha = 1f;
        canvas.drawRect(0, 0, W, H, shade(mGround));
        if (moon) {
            alpha = .16f;
            dot(232f, 118f + dy * .3f, 54f, colours.sand);
            alpha = 1f;
        }
        ridge(300f + dy * .5f, colours.far, 3f);
        ridge(338f + dy, colours.near, 8f);
    }

    void ridge(float y, @ColorInt int colour, float seed) {
        path.rewind();
        path.moveTo(0, H);
        path.lineTo(0, y + 14f * sin(seed));
        for (int x = 0; x <= W; x += 40) {
            float a = y + 26f * sin(x * .013f + seed) + 9f * sin(x * .045f + seed * 2f);
            path.quadTo(x, a, x + 20f, a + 4f * sin(x + seed));
        }
        path.lineTo(W, H);
        path.close();
        canvas.drawPath(path, fill(colour));
    }

    /** How the bars that stand for text are set. */
    static final class Bars {
        float lineHeight = 15f;
        float thick = 6f;
        int words = 26;
        /** How many words are written so far; less than none is all of them. */
        float shown = -1f;
        /** The word being read, the others dimmed; less than none dims nothing. */
        float lit = -1f;
        float corner = 20f;
    }

    static final Bars PLAIN = new Bars();

    /** A pane: a solid block with text in it. */
    void block(float x, float y, float w, float h, @ColorInt int colour, int seed, float t) {
        block(x, y, w, h, colour, colours.ink, seed, t, 0f, PLAIN);
    }

    void block(float x, float y, float w, float h, @ColorInt int colour, @ColorInt int ink, int seed, float t,
               float lift, @NonNull Bars bars) {
        if (!open(x, y, w, h, colour, lift, bars.corner)) return;
        bars(x, y, w, h, seed, ink, t, bars);
        close();
    }

    /** Draws an empty pane and keeps what follows inside it until {@link #close}; false for none. */
    boolean open(float x, float y, float w, float h, @ColorInt int colour, float lift, float corner) {
        if (w < 2f || h < 2f || alpha <= 0f) return false;
        fill(colour);
        lift(lift);
        round(x, y, w, h, corner, paint);
        flat();
        canvas.save();
        clipRound(x, y, w, h, corner);
        rect(x, y, w, 1.5f, 0x29FFFFFF);
        return true;
    }

    void close() {
        canvas.restore();
    }

    /** Lines of text as bars, which wrap to the pane's own width. */
    void bars(float x0, float y0, float w0, float h0, int seed, @ColorInt int ink, float t, @NonNull Bars set) {
        float pad = 16f, room = w0 - pad * 2f, all = alpha;
        if (room < 18f) return;
        float left = x0 + pad, end = y0 + h0 - pad, x = left, y = y0 + pad + 4f;
        float shown = set.shown < 0f ? set.words : set.shown;
        for (int i = 0; i < set.words && y < end && i < shown; i++) {
            float w = Math.min(room, 14f + 34f * hash(seed * 31 + i));
            if (x + w > left + room || hash(seed * 7 + i) > .82f) {
                x = left;
                y += set.lineHeight;
            }
            if (y > end) break;
            alpha = all * (set.lit >= 0f ? (Math.abs(i - set.lit) < 1.2f ? 1f : .28f) : i % 7 == 0 ? .95f : .42f);
            float written = w * clamp(shown - i);
            round(x, y - set.thick / 2f, written, set.thick, set.thick / 2f, ink);
            x += written + 7f;
        }
        alpha = all;
        if (y <= end && caret(t)) round(Math.min(x, left + room), y - 6f, 7f, 12f, 2f, ink);
    }

    void finger(float x, float y, float down, float shown) {
        if (shown <= 0f) return;
        alpha = clamp(shown);
        fill(0xE0FFFFFF);
        lift(.2f);
        canvas.drawCircle(x, y, lerp(13f, 10f, down), paint);
        flat();
        if (down > 0f) {
            alpha = clamp(shown) * .35f * down;
            canvas.drawCircle(x, y, lerp(12f, 20f, down), stroke(Color.WHITE, 2f));
        }
        alpha = 1f;
    }
}
