package com.termux.app.assistant;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Arrays;

/**
 * What a bubble or a card stands on. While that grows its lower end can be drawn higher than it is
 * ({@link #setCut}), with its corners, so a line that comes under the others opens its own room.
 */
final class AssistantGround extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();
    private float[] radii = new float[8];
    private int fill, edge, cut;
    private float edgePx;

    void wear(int fill, int edge, float edgePx, @NonNull float[] radii) {
        if (this.fill == fill && this.edge == edge && this.edgePx == edgePx && Arrays.equals(this.radii, radii)) return;
        this.fill = fill;
        this.edge = edge;
        this.edgePx = edgePx;
        this.radii = radii;
        shape();
    }

    void setCut(int px) {
        if (cut == px) return;
        cut = px;
        shape();
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        shape();
    }

    private void shape() {
        Rect b = getBounds();
        float in = edge == 0 ? 0f : edgePx / 2f;
        box.set(b.left + in, b.top + in, b.right - in, Math.max(b.top + in, b.bottom - cut - in));
        path.rewind();
        path.addRoundRect(box, radii, Path.Direction.CW);
        invalidateSelf();
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (fill >>> 24 != 0) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(fill);
            canvas.drawPath(path, paint);
        }
        if (edge == 0) return;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(edgePx);
        paint.setColor(edge);
        canvas.drawPath(path, paint);
    }

    /** The colour under the words. */
    @androidx.annotation.VisibleForTesting
    int fill() {
        return fill;
    }

    @Override
    public void getOutline(@NonNull Outline outline) {
        if (!box.isEmpty()) outline.setRoundRect(getBounds(), radii[0]);
        outline.setAlpha(0f);
    }

    @Override public void setAlpha(int alpha) { }

    @Override public void setColorFilter(@Nullable ColorFilter filter) { }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
