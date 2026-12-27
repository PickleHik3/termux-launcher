package com.termux.view;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalRow;
import com.termux.terminal.TextStyle;

/**
 * What the cursor does besides standing there: a few still pictures drawn one after another inside
 * its cell, at most ten a second. Those with an {@link #id} are the user's choice for a cursor that
 * waits; a plain blink is no animation (null everywhere). The last three say how a command is doing.
 *
 * <p>Over a character all but {@link #COMET} give way to the plain blink, so what stands under the
 * cursor can be read. An animation with a shape of its own gives way too while a program has set
 * another cursor shape than the user's: there the shape says something (vim's modes).
 */
public enum CursorAnimation {

    /** The cursor's own shape, fading out and in. */
    BREATHE("breathe", 100, 22, 7),
    /** A light running along an underline. */
    COMET("comet", 100, 10, 4),
    /** Four segments lighting up from the bottom. */
    PIXEL_STACK("pixel_stack", 100, 16, 6),
    /** A thin bar sending out a wave that fades. */
    ECHO("echo", 100, 15, 3),

    /** A command runs: a line going down and up in a frame. */
    RUNNING(null, 100, 15, 0),
    /** A command ended well: the cell fills from its middle and fades, once. */
    DONE(null, 50, 7, 0),
    /** A command failed: a block in the scheme's red shakes and fades, once. */
    FAILED(null, 50, 8, 0);

    /** How long after the cursor last moved the animation stops, as a still cursor (kitty's rule for its blink). */
    static final long REST_AFTER_MILLIS = 15_000;
    /** How long a command runs before the cursor says so: a quick one only says how it ended. */
    static final long RUNNING_AFTER_MILLIS = 300;
    /** How long after the prompt is back the cursor says how the command ended; a trail on its way there lands first. */
    static final long ENDED_AFTER_MILLIS = 120;
    /** How long an end waits for a trail that does not land. */
    static final long TRAIL_LANDS_WITHIN_MILLIS = 600;
    /** The picture an animation rests on: all of it lit, nothing moving. */
    static final int STILL = -1;

    /** The box the shapes are given in; a cell is this stretched. */
    private static final float BOX_WIDTH = 12f, BOX_HEIGHT = 21f;
    /** Where the comet's line and the echo's bar stand in it. */
    private static final float COMET_TOP = 18.4f, COMET_HEIGHT = 2.2f, ECHO_LEFT = 5f, ECHO_WIDTH = 2f;
    private static final float[] DONE_GROWN = {.35f, .6f, .85f, 1f, 1f, 1f, 1f};
    private static final float[] DONE_LIT = {1f, 1f, 1f, 1f, .75f, .5f, .25f};
    private static final int DONE_FADES_FROM = 4;
    private static final int[] FAILED_ASIDE = {-2, 2, -2, 2, 0, 0, 0, 0};
    private static final float[] FAILED_LIT = {1f, 1f, 1f, 1f, 1f, .75f, .5f, .25f};
    private static final int FAILED_FADES_FROM = 5;

    /** Marks a cursor shape as one picture of an animation; the emulator's own shapes are 0 to 2. */
    private static final int PICTURE = 1 << 8;

    /** Its name in termux.properties and launcherctl; null for one that is no choice. */
    @Nullable public final String id;
    /** How long each picture stands. */
    public final int stepMillis;
    /** How many pictures there are before the first comes again. */
    public final int pictures;
    /** The picture that best tells it from the others while it stands still in a list. */
    public final int telling;

    CursorAnimation(@Nullable String id, int stepMillis, int pictures, int telling) {
        this.id = id;
        this.stepMillis = stepMillis;
        this.pictures = pictures;
        this.telling = telling;
    }

    /** The animation called {@code id}; null for the plain blink and for a name that is none. */
    @Nullable
    public static CursorAnimation fromId(@Nullable String id) {
        if (id == null) return null;
        for (CursorAnimation animation : values()) if (id.equals(animation.id)) return animation;
        return null;
    }

    /** How a command that ended with {@code exitCode} is shown; null for one that says nothing or that the user stopped. */
    @Nullable
    static CursorAnimation ofExit(int exitCode) {
        switch (exitCode) {
            case 0:
                return DONE;
            case TerminalEmulator.COMMAND_EXIT_CODE_UNKNOWN:
            case 130: // Ctrl+C
            case 131: // Ctrl+\
            case 148: // Ctrl+Z
                return null;
            default:
                return FAILED;
        }
    }

    /**
     * How many pictures of a command's end are played before {@code next} (null: the plain cursor)
     * goes on in {@code shape}. It fades to make way for a smaller cursor; a block is there already.
     */
    int picturesBefore(@Nullable CursorAnimation next, int shape) {
        final boolean block = shape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK && (next == null || next == BREATHE);
        return !block ? pictures : this == DONE ? DONE_FADES_FROM : FAILED_FADES_FROM;
    }

    /** Whether it is drawn where the terminal's cursor stands now; if not, the plain cursor is. */
    boolean drawsAt(@NonNull TerminalEmulator emulator) {
        if (id != null && this != BREATHE && emulator.isCursorStyleFromProgram()) return false;
        final TerminalRow row = emulator.getContent().row(emulator.getCursorRow());
        final int column = emulator.getCursorCol();
        return this == COMET ? !TextStyle.isBitmap(row.getStyle(column)) && !row.isTextSizeCell(column)
            : cellIsEmpty(row, column);
    }

    /** Narrows {@code cell} to where this cursor stands in it; false when that is the cursor's own shape. */
    boolean narrow(@NonNull RectF cell) {
        final float left = cell.left, top = cell.top, width = cell.width(), height = cell.height();
        switch (this) {
            case COMET:
                cell.top = Math.round(top + height * COMET_TOP / BOX_HEIGHT);
                cell.bottom = Math.round(top + height * (COMET_TOP + COMET_HEIGHT) / BOX_HEIGHT);
                return true;
            case ECHO:
                cell.left = Math.round(left + width * ECHO_LEFT / BOX_WIDTH);
                cell.right = Math.round(left + width * (ECHO_LEFT + ECHO_WIDTH) / BOX_WIDTH);
                return true;
            default:
                return this == PIXEL_STACK;
        }
    }

    /** {@code shape} drawn as this animation's {@code picture}: a shape of its own, so a row is recorded again for each. */
    int shapeAt(int shape, int picture) {
        return PICTURE | ordinal() << 9 | (picture == STILL ? pictures : picture % pictures) << 16 | shape;
    }

    /** Whether {@code shape} came from {@link #shapeAt}. */
    static boolean isPicture(int shape) {
        return (shape & PICTURE) != 0;
    }

    /** Draws the picture {@code shape} names into the cell; {@code paint}'s colour is changed. */
    static void draw(@NonNull Canvas canvas, int shape, float left, float top, float right, float bottom,
                     @NonNull int[] palette, int cursorColor, @NonNull Paint paint) {
        CursorAnimation animation = values()[(shape >> 9) & 0x7f];
        int picture = shape >> 16;
        animation.draw(canvas, shape & 0xff, picture == animation.pictures ? STILL : picture, left, top, right, bottom,
            animation == FAILED ? palette[1] : cursorColor, paint);
    }

    /** Draws {@code picture} of a cursor of {@code shape} into the cell; {@code paint}'s colour is changed. */
    public void draw(@NonNull Canvas canvas, int shape, int picture, float left, float top, float right, float bottom,
                     int color, @NonNull Paint paint) {
        final Cell cell = new Cell(canvas, left, top, right, bottom, color, paint);
        final boolean still = picture == STILL;
        final int at = still ? 0 : picture % pictures;
        switch (this) {
            case BREATHE: {
                // The cursor's own shape, as the plain one draws it.
                final boolean underline = shape == TerminalEmulator.TERMINAL_CURSOR_STYLE_UNDERLINE;
                final boolean bar = shape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR;
                paint.setColor(faded(color, still ? 1f : 1f - .85f * wave(at, pictures)));
                canvas.drawRect(left, underline ? bottom - (bottom - top) / 4f : top,
                    bar ? left + (right - left) / 4f : right, bottom, paint);
                return;
            }
            case COMET: {
                cell.rect(0, COMET_TOP, 12, COMET_HEIGHT, still ? 1f : .3f);
                if (still) return;
                // Out to the right in two thirds of the time, and faster back.
                float share = at / (float) pictures;
                float out = share < .65f ? wave(share / .65f / 2f) : wave(.5f + (share - .65f) / .35f / 2f);
                for (int part = 0; part < 7; part++)
                    cell.rect(-2 + 7 * out + part, COMET_TOP, 1, COMET_HEIGHT, (.4f + .6f * out) * (part + 1) / 7f);
                return;
            }
            case PIXEL_STACK:
                for (int segment = 0; segment < 4; segment++) {
                    float share = ((at - segment * 1.3f + pictures) % pictures) / pictures;
                    cell.rect(0, 16.8f - segment * 5.6f, 12, 4.2f, still || share >= .25f && share < .8f ? 1f : .15f);
                }
                return;
            case ECHO: {
                float gone = 1f - Math.min(1f, at / (pictures * .75f));
                float reach = 1f - gone * gone, width = 2 + 8 * reach;
                if (!still) cell.rect(6 - width / 2f, 0, width, 21, .7f * (1f - reach));
                cell.rect(ECHO_LEFT, 0, ECHO_WIDTH, 21, still ? 1f : 1f - .5f * wave(at, pictures));
                return;
            }
            case RUNNING:
                cell.frame(.9f);
                cell.rect(2, still ? 9.5f : 2 + 15 * wave(at, pictures), 8, 2, 1f);
                return;
            case DONE: {
                float width = BOX_WIDTH * DONE_GROWN[at], height = BOX_HEIGHT * DONE_GROWN[at];
                cell.rect((BOX_WIDTH - width) / 2f, (BOX_HEIGHT - height) / 2f, width, height, DONE_LIT[at]);
                return;
            }
            case FAILED:
                cell.rect(2 + FAILED_ASIDE[at], 1.5f, 8, 18, FAILED_LIT[at]);
                return;
            default:
        }
    }

    /** From 0 up to 1 and back, softly, over {@code period} steps. */
    private static float wave(int step, int period) {
        return wave(step / (float) period);
    }

    private static float wave(float share) {
        return .5f - .5f * (float) Math.cos(share * 2 * Math.PI);
    }

    private static int faded(int color, float share) {
        return Math.round(Color.alpha(color) * share) << 24 | color & 0xffffff;
    }

    /** One cell to draw in, in the box's units, its edges on whole pixels. */
    private static final class Cell {
        private final Canvas mCanvas;
        private final float mLeft, mTop, mRight, mBottom;
        private final int mColor;
        private final Paint mPaint;

        Cell(Canvas canvas, float left, float top, float right, float bottom, int color, Paint paint) {
            mCanvas = canvas;
            mLeft = left;
            mTop = top;
            mRight = right;
            mBottom = bottom;
            mColor = color;
            mPaint = paint;
        }

        void rect(float x, float y, float width, float height, float share) {
            float from = Math.max(mLeft, x(x)), to = Math.min(mRight, x(x + width));
            if (to <= from) return;
            mPaint.setColor(faded(mColor, share));
            mCanvas.drawRect(from, y(y), to, Math.max(y(y) + 1, y(y + height)), mPaint);
        }

        void frame(float share) {
            float line = Math.max(1, Math.round((mRight - mLeft) / BOX_WIDTH));
            mPaint.setColor(faded(mColor, share));
            mCanvas.drawRect(mLeft, mTop, mRight, mTop + line, mPaint);
            mCanvas.drawRect(mLeft, mBottom - line, mRight, mBottom, mPaint);
            mCanvas.drawRect(mLeft, mTop + line, mLeft + line, mBottom - line, mPaint);
            mCanvas.drawRect(mRight - line, mTop + line, mRight, mBottom - line, mPaint);
        }

        private float x(float x) {
            return Math.round(mLeft + (mRight - mLeft) * x / BOX_WIDTH);
        }

        private float y(float y) {
            return Math.round(mTop + (mBottom - mTop) * y / BOX_HEIGHT);
        }
    }

    /** Whether the cell at {@code column} holds nothing to read. */
    private static boolean cellIsEmpty(@NonNull TerminalRow row, int column) {
        final int index = row.findStartOfColumn(column);
        if (index < 0 || index >= row.getSpaceUsed() || row.mText[index] != ' ') return false;
        // A mark can stand on a space.
        if (index + 1 < row.getSpaceUsed() && row.getDisplayWidthAt(index + 1) <= 0) return false;
        final long style = row.getStyle(column);
        return !TextStyle.isBitmap(style) && !row.isTextSizeCell(column);
    }
}
