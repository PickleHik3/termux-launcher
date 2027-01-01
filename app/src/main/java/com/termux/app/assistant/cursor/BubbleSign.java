package com.termux.app.assistant.cursor;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.termux.app.controlbar.DockAssistant.State;

/**
 * The Assistant's sign away from its page, where it has to say by itself whose it is: a speech bubble with the
 * {@link CursorSign cursor} cut out of it and three stars at its corner. At work the cursor turns an eighth and rests, and in
 * each rest one star fades and comes back: one thing moves at a time. What the user should look at, a "!", a check or a cross,
 * takes the whole bubble, and the stars go. The still ones are drawables too: {@code ic_rl_assistant}, {@code ic_assistant_asks},
 * {@code ic_assistant_done} and {@code ic_assistant_failed}.
 */
public final class BubbleSign extends TurningSign {

    /** From one eighth of the cursor's turn to the next; it turns first, then a star fades. */
    static final long STEP_MS = 2_000L, TURN_MS = 700L, FADE_MS = 1_200L;
    private static final long FADES_TO = TURN_MS + FADE_MS;
    /** What is left of a star at its faintest. */
    private static final float FAINTEST = .2f;

    /** The cursor's middle and size. */
    private static final float BAR_X = 7f, BAR_Y = 12.5f, BAR_WIDE = 3.5f, BAR_HIGH = 7.8f;
    /** The stars' middles and how far they reach; the first is the large one. Their line makes their points round. */
    private static final float[][] STARS = {{18.7f, 5.6f, 5.1f}, {11.9f, 3.2f, 2.2f}, {21.6f, 14f, 2.2f}};
    private static final float STAR_LINE = .5f;
    /** Kept free between the bubble and the large star, or the dot. */
    private static final float AROUND = 1.5f;
    private static final float DOT_X = 18.4f, DOT_Y = 6.4f, DOT_R = 3.3f;
    /** With nothing at its corner the bubble is larger, and the dot smaller: what is cut out of it stays whole. */
    private static final float WHOLE_DOT_X = 20.9f, WHOLE_DOT_Y = 3.3f, WHOLE_DOT_R = 2.8f, WHOLE_DOT_AROUND = 1.1f;
    private static final float LINE = 2.9f;

    /** The bubbles, with what stands still cut out of them; made once for all signs. */
    private static final class Shapes {
        static final Path STARRED = lowBubble(), DOTTED = lowBubble(), ASKS = wholeBubble(), DONE = wholeBubble(), FAILED = wholeBubble(),
            DONE_DOTTED = new Path(), FAILED_DOTTED = new Path(), BAR = new Path();
        static final Path[] STAR = new Path[STARS.length];

        static {
            for (int i = 0; i < STARS.length; i++) STAR[i] = star(STARS[i][0], STARS[i][1], STARS[i][2]);
            Path around = outline(STAR[0], 2f * AROUND);
            STARRED.op(STAR[0], Path.Op.DIFFERENCE);
            STARRED.op(around, Path.Op.DIFFERENCE);
            DOTTED.op(circle(DOT_X, DOT_Y, DOT_R + AROUND), Path.Op.DIFFERENCE);
            Path asks = circle(12f, 14.3f, 1.95f);
            asks.addRoundRect(10.2f, 4.2f, 13.8f, 11.4f, 1.8f, 1.8f, Path.Direction.CW);
            ASKS.op(asks, Path.Op.DIFFERENCE);
            Path check = new Path();
            check.moveTo(7.2f, 10.3f);
            check.lineTo(10.6f, 13.6f);
            check.lineTo(16.9f, 6.6f);
            DONE.op(outline(check, LINE), Path.Op.DIFFERENCE);
            for (float from : new float[] {8.3f, 15.7f}) {
                Path line = new Path();
                line.moveTo(from, 6.3f);
                line.lineTo(24f - from, 13.7f);
                FAILED.op(outline(line, LINE), Path.Op.DIFFERENCE);
            }
            Path dot = circle(WHOLE_DOT_X, WHOLE_DOT_Y, WHOLE_DOT_R + WHOLE_DOT_AROUND);
            DONE_DOTTED.op(DONE, dot, Path.Op.DIFFERENCE);
            FAILED_DOTTED.op(FAILED, dot, Path.Op.DIFFERENCE);
            BAR.addRoundRect(-BAR_WIDE / 2f, -BAR_HIGH / 2f, BAR_WIDE / 2f, BAR_HIGH / 2f, BAR_WIDE / 2f, BAR_WIDE / 2f, Path.Direction.CW);
        }

        /** A little lower and smaller, with room for the stars. */
        private static Path lowBubble() {
            Path path = new Path();
            path.moveTo(5.4f, 6.4f);
            path.lineTo(13.4f, 6.4f);
            path.quadTo(18.2f, 6.4f, 18.2f, 11.2f);
            path.lineTo(18.2f, 13.8f);
            path.quadTo(18.2f, 18.6f, 13.4f, 18.6f);
            path.lineTo(11f, 18.6f);
            path.lineTo(6.9f, 22.3f);
            path.quadTo(5.6f, 23.4f, 5.6f, 21.7f);
            path.lineTo(5.6f, 18.6f);
            path.lineTo(5.4f, 18.6f);
            path.quadTo(.6f, 18.6f, .6f, 13.8f);
            path.lineTo(.6f, 11.2f);
            path.quadTo(.6f, 6.4f, 5.4f, 6.4f);
            path.close();
            return path;
        }

        private static Path wholeBubble() {
            Path path = new Path();
            path.moveTo(6f, 2f);
            path.lineTo(18f, 2f);
            path.quadTo(23f, 2f, 23f, 7f);
            path.lineTo(23f, 13f);
            path.quadTo(23f, 18f, 18f, 18f);
            path.lineTo(12f, 18f);
            path.lineTo(7.4f, 22.1f);
            path.quadTo(6f, 23.2f, 6f, 21.4f);
            path.lineTo(6f, 18f);
            path.quadTo(1f, 18f, 1f, 13f);
            path.lineTo(1f, 7f);
            path.quadTo(1f, 2f, 6f, 2f);
            path.close();
            return path;
        }

        private static Path star(float x, float y, float r) {
            float in = .14f * r, out = .34f * r;
            Path path = new Path();
            path.moveTo(x, y - r);
            path.cubicTo(x + in, y - out, x + out, y - in, x + r, y);
            path.cubicTo(x + out, y + in, x + in, y + out, x, y + r);
            path.cubicTo(x - in, y + out, x - out, y + in, x - r, y);
            path.cubicTo(x - out, y - in, x - in, y - out, x, y - r);
            path.close();
            return path;
        }

        private static Path circle(float x, float y, float r) {
            Path path = new Path();
            path.addCircle(x, y, r, Path.Direction.CW);
            return path;
        }

        /** What a round line {@code wide} along {@code path} covers. */
        private static Path outline(Path path, float wide) {
            Paint line = new Paint();
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            line.setStrokeWidth(wide);
            Path out = new Path();
            line.getFillPath(path, out);
            return out;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path cut = new Path();
    private final Matrix turn = new Matrix();
    private int dot;

    public BubbleSign() {
        super(STEP_MS, TURN_MS);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(STAR_LINE);
    }

    @Override
    public void showWaits(int colour) {
        dot = colour;
    }

    @Override
    long waitAfterTurn(long worked, long next) {
        // The dot stands in the large star's place, and does not fade.
        boolean fades = dot == 0 || fading(worked) != 0;
        return fades && worked % STEP_MS < FADES_TO ? TURNS_EVERY_MS : next;
    }

    /** Whose rest it is: each star has every third one of the cursor's. */
    private static int fading(long worked) {
        return (int) (worked / STEP_MS % STARS.length);
    }

    /** How much of star {@code i} shows, {@code worked} ms into its work. */
    @VisibleForTesting
    static float starAt(int i, long worked) {
        if (worked < 0L || fading(worked) != i) return 1f;
        float t = (worked % STEP_MS - TURN_MS) / (float) FADE_MS;
        if (t <= 0f || t >= 1f) return 1f;
        float gone = t < .5f ? 2f * t : 2f - 2f * t;
        return 1f - (1f - FAINTEST) * gone * gone * (3f - 2f * gone);
    }

    @Override
    void paint(@NonNull Canvas canvas, @NonNull State state, float turned, long worked, float works, int lit) {
        boolean waits = dot != 0 && state != State.ASKS, bar = isBar(state);
        paint.setColor(lit);
        paint.setStyle(Paint.Style.FILL);
        if (bar) {
            turn.setRotate(turned);
            turn.postTranslate(BAR_X, BAR_Y);
            cut.set(waits ? Shapes.DOTTED : Shapes.STARRED);
            cut.setFillType(Path.FillType.EVEN_ODD);
            cut.addPath(Shapes.BAR, turn);
            canvas.drawPath(cut, paint);
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            for (int i = waits ? 1 : 0; i < STARS.length; i++) {
                paint.setColor(faded(lit, 1f - works * (1f - starAt(i, worked))));
                canvas.drawPath(Shapes.STAR[i], paint);
            }
        } else {
            canvas.drawPath(state == State.ASKS ? Shapes.ASKS : state == State.DONE ? (waits ? Shapes.DONE_DOTTED : Shapes.DONE)
                : waits ? Shapes.FAILED_DOTTED : Shapes.FAILED, paint);
        }
        if (!waits) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(dot);
        canvas.drawCircle(bar ? DOT_X : WHOLE_DOT_X, bar ? DOT_Y : WHOLE_DOT_Y, bar ? DOT_R : WHOLE_DOT_R, paint);
    }
}
