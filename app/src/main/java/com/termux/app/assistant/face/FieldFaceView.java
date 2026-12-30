package com.termux.app.assistant.face;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The face in the text field: its shapes ({@link FacePose}) with smooth edges, for as small as that the sheet's dots
 * say nothing. Another of these goes between the large face and this one ({@link #stand}).
 */
public final class FieldFaceView extends View implements BotDirector.Sink {
    /** What a cell of the large face is here. */
    public static final float CELL_DP = 1.3f;
    /** Its room, in cells: the features, and as far as they go with a look. */
    private static final float WIDE = 23f, HIGH = 23f;
    /** The middle of the features, in the pose's cells. */
    private static final float MIDDLE_X = FacePose.CX, MIDDLE_Y = 15.9f;
    /** So far under the middle of the sheet's face that is, in cells. */
    public static final float UNDER = MIDDLE_Y - BotRaster.ROWS / 2f;

    private final float cell;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path(), lids = new Path();
    @Nullable private BotDirector director;
    @Nullable private FacePose pose;
    private int colour;

    public FieldFaceView(@NonNull Context context) {
        super(context);
        cell = CELL_DP * context.getResources().getDisplayMetrics().density;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setColour(int colour) {
        if (this.colour == colour) return;
        this.colour = colour;
        invalidate();
    }

    /** Takes the face from {@code d}; null lets it go. */
    public void bind(@Nullable BotDirector d) {
        if (director == d) return;
        if (director != null) director.setSink(null);
        director = d;
        if (d != null) d.setSink(this);
    }

    /** How large one of its cells is drawn now, px. */
    public float cell() {
        return cell * getScaleX();
    }

    /** The middle of the features, in the px of what draws it, and their pitch. */
    public void stand(float x, float y, float cellPx) {
        setTranslationX(x - getWidth() / 2f);
        setTranslationY(y - getHeight() / 2f);
        setScaleX(cellPx / cell);
        setScaleY(cellPx / cell);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(resolveSize(Math.round(WIDE * cell), widthMeasureSpec), resolveSize(Math.round(HIGH * cell), heightMeasureSpec));
    }

    @Override
    public boolean onBotPose(@NonNull FacePose now) {
        pose = now;
        invalidate();
        return true;
    }

    @Override
    public void onBotFrame(@NonNull float[] lit, @NonNull float[] round) {
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        FacePose p = pose;
        if (p == null) return;
        canvas.save();
        canvas.translate(getWidth() / 2f, getHeight() / 2f);
        canvas.scale(cell, cell);
        canvas.translate(-MIDDLE_X, -MIDDLE_Y);
        paint.setColor(colour);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 2; i++) eye(canvas, p, i);
        paint.setStyle(Paint.Style.STROKE);
        if (p.browStrength > 0f) {
            strong(p.browStrength);
            paint.setStrokeWidth(2f * FacePose.BROW_HALF_THICKNESS);
            canvas.drawLine(p.brows[0], p.brows[1], p.brows[2], p.brows[3], paint);
            canvas.drawLine(p.brows[4], p.brows[5], p.brows[6], p.brows[7], paint);
        }
        if (p.mouthStrength > 0f) {
            strong(p.mouthStrength);
            paint.setStrokeWidth(2f * p.mouthHalfThickness);
            shape.rewind();
            shape.moveTo(p.mouthX0, p.mouthY0);
            shape.quadTo(p.mouthX1, p.mouthY1, p.mouthX2, p.mouthY0);
            canvas.drawPath(shape, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < FacePose.DOTS; i++) {
            if (p.dotStrength[i] <= 0f) continue;
            strong(p.dotStrength[i]);
            canvas.drawCircle(p.dotX[i], p.dotY, FacePose.DOT_RADIUS, paint);
        }
        canvas.restore();
    }

    private void strong(float strength) {
        paint.setColor(colour);
        paint.setAlpha(Math.round(paint.getAlpha() * Math.min(1f, strength)));
    }

    private void eye(@NonNull Canvas canvas, @NonNull FacePose p, int i) {
        float x = p.eyeX[i], w = p.eyeHalfWidth, h = p.eyeHalfHeight;
        // Clear of the eye both lids leave it whole.
        boolean falls = p.topY + p.topSag > p.eyeY - h && p.topY > p.eyeY - h, lifts = p.lidY < p.eyeY + h;
        canvas.save();
        if (p.eyeTurn[i] != 0f) canvas.rotate((float) Math.toDegrees(p.eyeTurn[i]), x, p.eyeY);
        if (!falls && !lifts) {
            canvas.drawRoundRect(x - w, p.eyeY - h, x + w, p.eyeY + h, w, Math.min(w, h), paint);
        } else {
            shape.rewind();
            shape.addRoundRect(x - w, p.eyeY - h, x + w, p.eyeY + h, w, Math.min(w, h), Path.Direction.CW);
            float foot = Math.min(p.lidY, p.eyeY + h + 1f), side = p.topY + p.topSag;
            lids.rewind();
            lids.moveTo(x - w, side);
            // Bent so far that it comes through the lid's middle.
            lids.quadTo(x, 2f * p.topY - side, x + w, side);
            lids.lineTo(x + w, foot);
            lids.quadTo(x, foot - .1f * w * w, x - w, foot);
            lids.close();
            shape.op(lids, Path.Op.INTERSECT);
            canvas.drawPath(shape, paint);
        }
        canvas.restore();
    }
}
