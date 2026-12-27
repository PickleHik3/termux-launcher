package com.termux.app.assistant.face;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.ByteBuffer;

/**
 * What lies under the AI page's sheet and shows through its open window. {@link DotSheetView}
 * places it; it cuts its child to the window's outline, or, while the water moves, to where the
 * dots have thinned out. It is for watching: no touch reaches the child.
 */
public class SheetWindow extends FrameLayout {

    private final Path outline = new Path();
    private final RectF shown = new RectF();
    private final Paint keep = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint veil = new Paint();
    @Nullable private Bitmap mask;
    private final byte[] bytes = new byte[DotWater.MASK_W * DotWater.MASK_H];
    private boolean masked;
    private float slide;
    /** The small face's place, own px, and how far it is there. */
    private float faceX, faceY, faceCell, gathered;
    private int ground = 0xFF000000;
    private int veilOf;
    private float veilRadius;

    public SheetWindow(@NonNull Context context) {
        super(context);
        keep.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        setWillNotDraw(false);
    }

    /** The colour of the child's ground, laid under the small face so no text runs through it. */
    protected void setGround(int argb) {
        if (ground == argb) return;
        ground = argb;
        invalidate();
    }

    /** The bottom of what the child has to show, own px: a lower window keeps this in view. */
    protected float contentBottom() {
        return getHeight();
    }

    /** How far the child stands up so that its bottom shows, px. */
    float slide() {
        return slide;
    }

    /** Where the window is now, in the parent's px, and the face in its corner. */
    void place(WindowShape s, DotSheet.Place face, float gathered) {
        float left = s.x - getLeft(), top = s.y - getTop();
        shown.set(left, top, left + s.w, top + s.h);
        outline.rewind();
        outline.addRoundRect(shown, s.r, s.r, Path.Direction.CW);
        slide = slideNow();
        faceX = face.cx - getLeft();
        faceY = face.cy - getTop();
        faceCell = face.cell;
        this.gathered = gathered;
        invalidate();
    }

    private float slideNow() {
        return Math.max(0f, Math.min(contentBottom(), getHeight()) - shown.bottom);
    }

    /** The child has more to show than when it was placed. */
    void follow() {
        float next = slideNow();
        if (next == slide) return;
        slide = next;
        invalidate();
    }

    /** Shows the child where the water has opened; null once it stands still. */
    void showThrough(@Nullable DotWater water) {
        masked = water != null;
        if (water == null) {
            mask = null;
        } else {
            if (mask == null) mask = Bitmap.createBitmap(DotWater.MASK_W, DotWater.MASK_H, Bitmap.Config.ALPHA_8);
            water.mask(bytes);
            mask.copyPixelsFromBuffer(ByteBuffer.wrap(bytes));
        }
        invalidate();
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (shown.isEmpty()) return;
        int save = masked ? canvas.saveLayer(shown, null) : canvas.save();
        canvas.clipPath(outline);
        int moved = canvas.save();
        canvas.translate(0f, -slide);
        super.dispatchDraw(canvas);
        canvas.restoreToCount(moved);
        drawVeil(canvas);
        if (masked && mask != null) canvas.drawBitmap(mask, null, shown, keep);
        canvas.restoreToCount(save);
    }

    private void drawVeil(Canvas canvas) {
        if (gathered <= 0f || faceCell <= 0f) return;
        float r = 26f * faceCell;
        if (veilOf != ground || veilRadius != r) {
            veilOf = ground;
            veilRadius = r;
            int clear = ground & 0x00FFFFFF;
            veil.setShader(new RadialGradient(0f, 0f, r, new int[] {ground, ground, clear | 0xE6000000, clear},
                new float[] {0f, .39f, .73f, 1f}, Shader.TileMode.CLAMP));
        }
        veil.setAlpha(Math.round(255f * gathered));
        canvas.save();
        canvas.translate(faceX, faceY);
        canvas.drawRect(-r, -r, r, r, veil);
        canvas.restore();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return false;
    }
}
