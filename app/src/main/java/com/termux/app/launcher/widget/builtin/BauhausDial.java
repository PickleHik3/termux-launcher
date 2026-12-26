package com.termux.app.launcher.widget.builtin;

import android.graphics.Canvas;
import android.graphics.Paint;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

/**
 * The Bauhaus face: a half-disc with a round notch in its curve at the hour, a bar at the minute
 * and a hub, in three colours on a paper disc, with a mark for each hour. While Seconds is on a
 * dot in the hub's colour runs round the marks. The paper is its own ground, so its colours are
 * the same on every card, on glass and on the bare wallpaper. Every size is a share of the disc's
 * radius.
 */
final class BauhausDial {
    private BauhausDial() { }

    @ColorInt static final int PAPER = 0xFFF3EAD7;
    @ColorInt static final int HOUR = 0xFFD23C25;
    @ColorInt static final int MINUTE = 0xFF1C1A17;
    @ColorInt static final int HUB = 0xFF1F4FA3;

    /** The drawing's disc radius, in its own units: every size below is over it. */
    private static final float R = 90f;
    static final float HOUR_RADIUS = 58f / R;
    /** The bite out of the middle of the half-disc's curve: wider than the bar, which can cross it. */
    static final float NOTCH_RADIUS = 8f / R;
    static final float MINUTE_LENGTH = 70f / R;
    static final float MINUTE_WIDTH = 9f / R;
    static final float HUB_RADIUS = 15f / R;
    /** Where the marks stand: a square on every third hour, a dot on the others. */
    static final float MARKS = 79f / R;
    static final float SQUARE = 8f / R;
    static final float DOT_RADIUS = 2.2f / R;
    static final float SECOND_RADIUS = 5f / R;

    /**
     * Draws the dial about ({@code cx}, {@code cy}), the hands at {@code hour} and {@code minute}
     * degrees from the top. {@code second} is the seconds' angle, or negative for none.
     */
    static void draw(@NonNull Canvas canvas, @NonNull Paint fill, float cx, float cy, float radius,
                     float hour, float minute, float second) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(PAPER);
        canvas.drawCircle(cx, cy, radius, fill);
        fill.setColor(HOUR);
        float half = HOUR_RADIUS * radius;
        // A canvas angle starts at three o'clock, and the half reaches a quarter to either side.
        canvas.drawArc(cx - half, cy - half, cx + half, cy + half, hour - 180f, 180f, true, fill);
        fill.setColor(PAPER);
        double at = Math.toRadians(hour);
        canvas.drawCircle(cx + half * (float) Math.sin(at), cy - half * (float) Math.cos(at),
            NOTCH_RADIUS * radius, fill);
        fill.setColor(MINUTE);
        float marks = MARKS * radius;
        float square = SQUARE * radius / 2f;
        for (int i = 0; i < 12; i++) {
            double angle = Math.toRadians(i * 30);
            float x = cx + marks * (float) Math.sin(angle);
            float y = cy - marks * (float) Math.cos(angle);
            if (i % 3 == 0) canvas.drawRect(x - square, y - square, x + square, y + square, fill);
            else canvas.drawCircle(x, y, DOT_RADIUS * radius, fill);
        }
        float bar = MINUTE_WIDTH * radius / 2f;
        canvas.save();
        canvas.rotate(minute, cx, cy);
        canvas.drawRect(cx - bar, cy - MINUTE_LENGTH * radius, cx + bar, cy, fill);
        canvas.restore();
        fill.setColor(HUB);
        canvas.drawCircle(cx, cy, HUB_RADIUS * radius, fill);
        if (second < 0f) return;
        double angle = Math.toRadians(second);
        canvas.drawCircle(cx + marks * (float) Math.sin(angle), cy - marks * (float) Math.cos(angle),
            SECOND_RADIUS * radius, fill);
    }
}
