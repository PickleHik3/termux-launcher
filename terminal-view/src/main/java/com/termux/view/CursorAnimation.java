package com.termux.view;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalRow;
import com.termux.terminal.TextStyle;

/**
 * What a blinking cursor does while it waits in an empty cell: a few still pictures drawn one after
 * another, a few times a second. A plain blink is no animation (null everywhere). Over a character
 * the cursor blinks as ever, so what stands under it can be read.
 */
public enum CursorAnimation {

    /** Six dots with a lit one going round, a tail behind it. */
    DOTS("dots", 200, 6),
    /** The cursor's own shape, fading out and in. */
    BREATHE("breathe", 100, 16),
    /** The cursor's own shape, filling up and emptying. */
    GROW("grow", 120, 14),
    /** A lit quarter of the cell going round. */
    TURN("turn", 250, 4);

    /** How long after the cursor last moved the animation stops, as the plain cursor (kitty's rule for its blink). */
    static final long REST_AFTER_MILLIS = 15_000;

    private static final float[] DOT_X = {.3f, .7f, .7f, .7f, .3f, .3f};
    private static final float[] DOT_Y = {.2f, .2f, .5f, .8f, .8f, .5f};
    private static final float DOT_RADIUS = .155f;
    /** What an unlit dot or quarter keeps, so the cell reads as one cursor. */
    private static final float DOT_UNLIT = .12f;
    private static final float QUARTER_UNLIT = .22f;
    private static final float[] FILLED = {.1f, .25f, .4f, .55f, .7f, .85f, 1f, 1f, .85f, .7f, .55f, .4f, .25f, .1f};

    /** Marks a cursor shape as one picture of an animation; the emulator's own shapes are 0 to 2. */
    private static final int PICTURE = 1 << 8;

    /** Its name in termux.properties and launcherctl. */
    @NonNull public final String id;
    /** How long each picture stands. */
    public final int stepMillis;
    /** How many pictures there are before the first comes again. */
    public final int pictures;

    CursorAnimation(@NonNull String id, int stepMillis, int pictures) {
        this.id = id;
        this.stepMillis = stepMillis;
        this.pictures = pictures;
    }

    /** The animation called {@code id}; null for the plain blink and for a name that is none. */
    @Nullable
    public static CursorAnimation fromId(@Nullable String id) {
        for (CursorAnimation animation : values()) if (animation.id.equals(id)) return animation;
        return null;
    }

    /** {@code shape} drawn as this animation's {@code picture}: a shape of its own, so a row is recorded again for each. */
    int shapeAt(int shape, int picture) {
        return PICTURE | ordinal() << 9 | (picture % pictures) << 16 | shape;
    }

    /** Whether {@code shape} came from {@link #shapeAt}. */
    static boolean isPicture(int shape) {
        return (shape & PICTURE) != 0;
    }

    /** Draws the picture {@code shape} names into the cell; {@code paint}'s colour is changed. */
    static void draw(@NonNull Canvas canvas, int shape, float left, float top, float right, float bottom, int color,
                     @NonNull Paint paint) {
        values()[(shape >> 9) & 0x7f].draw(canvas, shape & 0xff, shape >> 16, left, top, right, bottom, color, paint);
    }

    /** Draws {@code picture} of a cursor of {@code shape} into the cell; {@code paint}'s colour is changed. */
    public void draw(@NonNull Canvas canvas, int shape, int picture, float left, float top, float right, float bottom,
                     int color, @NonNull Paint paint) {
        final float width = right - left, height = bottom - top;
        final int at = picture % pictures;
        switch (this) {
            case DOTS:
                for (int dot = 0; dot < DOT_X.length; dot++) {
                    int behind = (at - dot + pictures) % pictures;
                    paint.setColor(faded(color, behind < 3 ? 1f - behind * .3f : DOT_UNLIT));
                    canvas.drawCircle(left + width * DOT_X[dot], top + height * DOT_Y[dot], width * DOT_RADIUS, paint);
                }
                return;
            case TURN: {
                float middle = Math.round(left + width / 2f), centre = Math.round(top + height / 2f);
                for (int quarter = 0; quarter < 4; quarter++) {
                    boolean rightHalf = quarter == 1 || quarter == 2, lower = quarter >= 2;
                    paint.setColor(faded(color, quarter == at ? 1f : QUARTER_UNLIT));
                    canvas.drawRect(rightHalf ? middle : left, lower ? centre : top, rightHalf ? right : middle,
                        lower ? bottom : centre, paint);
                }
                return;
            }
            default:
        }
        // The other two are the cursor's own shape, as the plain one draws it.
        final boolean underline = shape == TerminalEmulator.TERMINAL_CURSOR_STYLE_UNDERLINE;
        final float shapeTop = underline ? bottom - height / 4f : top;
        final float shapeRight = shape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR ? left + width / 4f : right;
        if (this == BREATHE) {
            paint.setColor(faded(color, .15f + .85f * (.5f + .5f * (float) Math.cos(at * 2 * Math.PI / pictures))));
            canvas.drawRect(left, shapeTop, shapeRight, bottom, paint);
            return;
        }
        paint.setColor(color);
        if (underline) canvas.drawRect(left, shapeTop, Math.round(left + width * FILLED[at]), bottom, paint);
        else canvas.drawRect(left, Math.round(bottom - height * FILLED[at]), shapeRight, bottom, paint);
    }

    private static int faded(int color, float share) {
        return Math.round(Color.alpha(color) * share) << 24 | color & 0xffffff;
    }

    /** Whether the cell at {@code column} holds nothing to read: the only cell an animation is drawn in. */
    static boolean cellIsEmpty(@NonNull TerminalRow row, int column) {
        final int index = row.findStartOfColumn(column);
        if (index < 0 || index >= row.getSpaceUsed() || row.mText[index] != ' ') return false;
        // A mark can stand on a space.
        if (index + 1 < row.getSpaceUsed() && row.getDisplayWidthAt(index + 1) <= 0) return false;
        final long style = row.getStyle(column);
        return !TextStyle.isBitmap(style) && !row.isTextSizeCell(column);
    }
}
