package com.termux.app.assistant.cursor;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.DockAssistant.State;

/**
 * The Assistant's sign on its own page: a terminal's cursor. At rest it stands; at work it turns in place, an eighth at a
 * time; it is a "!" when it needs the user, a check when done and a cross when it broke off. The shape says the state, the
 * colour only says it again. Everywhere else it stands in a speech bubble ({@link BubbleSign}).
 */
public final class CursorSign extends TurningSign {

    private static final float BAR_LEFT = 8.7f, BAR_TOP = 2.9f, BAR_WIDE = 6.6f, BAR_HIGH = 18.2f;
    private static final float ASK_LEFT = 9.6f, ASK_TOP = 2.2f, ASK_WIDE = 4.8f, ASK_HIGH = 12.6f, DOT_Y = 19.3f, DOT_R = 2.5f;
    private static final float LINE = 4.3f;

    /** An eighth of a turn, with the moment it holds in it. */
    static final long STEP_MS = 600L;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path check = new Path(), cross = new Path();

    public CursorSign() {
        super(STEP_MS, STEP_MS);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(LINE);
        check.moveTo(4.8f, 12.8f);
        check.lineTo(9.6f, 17.6f);
        check.lineTo(19.2f, 6.8f);
        cross.moveTo(6.3f, 6.3f);
        cross.lineTo(17.7f, 17.7f);
        cross.moveTo(17.7f, 6.3f);
        cross.lineTo(6.3f, 17.7f);
    }

    @Override
    void paint(@NonNull Canvas canvas, @NonNull State state, float turned, long worked, float works, int lit) {
        paint.setColor(lit);
        paint.setStyle(state == State.DONE || state == State.FAILED ? Paint.Style.STROKE : Paint.Style.FILL);
        switch (state) {
            case ASKS:
                canvas.drawRoundRect(ASK_LEFT, ASK_TOP, ASK_LEFT + ASK_WIDE, ASK_TOP + ASK_HIGH, ASK_WIDE / 2f, ASK_WIDE / 2f, paint);
                canvas.drawCircle(BOX / 2f, DOT_Y, DOT_R, paint);
                break;
            case DONE:
                canvas.drawPath(check, paint);
                break;
            case FAILED:
                canvas.drawPath(cross, paint);
                break;
            default:
                if (turned % 180f != 0f) canvas.rotate(turned, BOX / 2f, BOX / 2f);
                canvas.drawRoundRect(BAR_LEFT, BAR_TOP, BAR_LEFT + BAR_WIDE, BAR_TOP + BAR_HIGH, BAR_WIDE / 2f, BAR_WIDE / 2f, paint);
        }
    }
}
