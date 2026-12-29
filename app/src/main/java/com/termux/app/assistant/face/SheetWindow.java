package com.termux.app.assistant.face;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.ByteBuffer;

/**
 * What lies under the AI page's sheet and shows through its open window. {@link DotSheetView}
 * places it; it cuts its children to the window's outline, or, while the water moves, to where the
 * dots have thinned out. Its header stays at the top and takes touches; what is under that is for
 * watching: no touch reaches it.
 */
public class SheetWindow extends FrameLayout {

    private final Path outline = new Path();
    private final RectF shown = new RectF(), over = new RectF();
    private final Paint keep = new Paint(Paint.FILTER_BITMAP_FLAG);
    @Nullable private Bitmap mask;
    private final byte[] bytes = new byte[DotWater.MASK_W * DotWater.MASK_H];
    private boolean masked, covered;
    private float slide;
    @Nullable private View head;

    public SheetWindow(@NonNull Context context) {
        super(context);
        keep.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        setWillNotDraw(false);
    }

    /** Adds the header, over the rest of the window and never slid. */
    protected void setHead(@NonNull View view, int heightPx) {
        head = view;
        addView(view, new LayoutParams(LayoutParams.MATCH_PARENT, heightPx));
    }

    private int headPx() {
        return head == null ? 0 : head.getBottom();
    }

    /** The bottom of what the child has to show, own px: a lower window keeps this in view. */
    protected float contentBottom() {
        return getHeight();
    }

    /** How far the child stands up so that its bottom shows, px. */
    float slide() {
        return slide;
    }

    /** Where the window is now, in the parent's px. */
    void place(WindowShape s) {
        float left = s.x - getLeft(), top = s.y - getTop();
        shown.set(left, top, left + s.w, top + s.h);
        outline.rewind();
        outline.addRoundRect(shown, s.r, s.r, Path.Direction.CW);
        slide = slideNow();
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
        // The dots move on for seconds after the last of it is covered.
        covered = masked;
        for (int i = 0; covered && i < bytes.length; i++) covered = bytes[i] == 0;
        invalidate();
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (shown.isEmpty() || covered) return;
        boolean kept = masked && mask != null;
        // Past the outline, whose edge pixels are half its own.
        if (kept) over.set(shown.left - 1f, shown.top - 1f, shown.right + 1f, shown.bottom + 1f);
        int layer = kept ? canvas.saveLayer(over, null) : canvas.save();
        int save = canvas.save();
        canvas.clipPath(outline);
        super.dispatchDraw(canvas);
        canvas.restoreToCount(save);
        // Not under that clip: it would leave some of the window along its edge where the mask has none.
        if (kept) canvas.drawBitmap(mask, null, over, keep);
        canvas.restoreToCount(layer);
    }

    @Override
    protected boolean drawChild(@NonNull Canvas canvas, @NonNull View child, long drawingTime) {
        if (child == head) return super.drawChild(canvas, child, drawingTime);
        int save = canvas.save();
        canvas.clipRect(0f, headPx(), getWidth(), getHeight());
        canvas.translate(0f, -slide);
        boolean more = super.drawChild(canvas, child, drawingTime);
        canvas.restoreToCount(save);
        return more;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return ev.getY() >= headPx();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return false;
    }
}
