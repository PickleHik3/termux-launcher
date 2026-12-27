package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.os.Build;

import androidx.annotation.ChecksSdkIntAtLeast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.util.List;

/**
 * One arrangement of the bar's items giving way to another in the same rows: what stood there fades
 * out and what stands there now fades in, only where the two differ, so the rest of the bar does not
 * dim on the way. Android 10 on, where a drawing can be kept without a bitmap.
 */
final class DockItemsFade {

    /** How long it takes, ms. */
    static final long MS = 220L;

    /** The items as they stand, in the room's coordinates. */
    interface Items {
        void draw(@NonNull Canvas canvas);
    }

    /** Where the two arrangements differ. */
    @NonNull private final RectF mWhere = new RectF();
    @Nullable private Object mLeaving;
    @Nullable private Object mArriving;
    private float mAt = 1f;

    boolean running() {
        return mLeaving != null;
    }

    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.Q)
    static boolean can() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q;
    }

    /** The items as they stand before the change, for {@link #begin}. */
    @RequiresApi(Build.VERSION_CODES.Q)
    @NonNull
    static Object keep(int width, int height, @NonNull Items items) {
        // Through a flat picture: the apps' icons are nodes of their own, which would go to their new places in here too.
        android.graphics.Picture flat = new android.graphics.Picture();
        items.draw(flat.beginRecording(Math.max(1, width), Math.max(1, height)));
        flat.endRecording();
        RenderNode node = new RenderNode("dock-items-leaving");
        record(node, width, height, canvas -> canvas.drawPicture(flat));
        return node;
    }

    /** Sets out from {@code leaving}; false when {@code before} and {@code after} stand alike. */
    boolean begin(@NonNull Object leaving, @NonNull List<DockGlide.Piece> before, @NonNull List<DockGlide.Piece> after) {
        mWhere.setEmpty();
        differing(before, after);
        differing(after, before);
        if (mWhere.isEmpty()) return false;
        mLeaving = leaving;
        mAt = 0f;
        return true;
    }

    /** Adds the cells of every one of {@code pieces} that {@code others} do not hold in the same place. */
    private void differing(@NonNull List<DockGlide.Piece> pieces, @NonNull List<DockGlide.Piece> others) {
        for (DockGlide.Piece piece : pieces) {
            boolean stays = false;
            for (DockGlide.Piece other : others) stays |= other.item.equals(piece.item) && other.to.equals(piece.to);
            if (!stays) mWhere.union(piece.to);
        }
    }

    /** {@code f} of the way, 1 there. */
    void at(float f) {
        mAt = f;
    }

    void end() {
        mAt = 1f;
        mLeaving = null;
        mArriving = null;
    }

    /** Draws the bar's {@code items} on the way; as they stand where {@code canvas} keeps no drawings. */
    void draw(@NonNull Canvas canvas, int width, int height, @NonNull Items items) {
        if (!running() || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !(canvas instanceof RecordingCanvas)) {
            items.draw(canvas);
            return;
        }
        int saved = canvas.save();
        canvas.clipOutRect(mWhere);
        items.draw(canvas);
        canvas.restoreToCount(saved);
        saved = canvas.save();
        canvas.clipRect(mWhere);
        RenderNode leaving = (RenderNode) mLeaving;
        leaving.setAlpha(1f - mAt);
        canvas.drawRenderNode(leaving);
        if (mArriving == null) mArriving = new RenderNode("dock-items-arriving");
        RenderNode arriving = (RenderNode) mArriving;
        record(arriving, width, height, items);
        arriving.setAlpha(mAt);
        canvas.drawRenderNode(arriving);
        canvas.restoreToCount(saved);
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private static void record(@NonNull RenderNode node, int width, int height, @NonNull Items items) {
        node.setPosition(0, 0, Math.max(1, width), Math.max(1, height));
        Canvas canvas = node.beginRecording();
        try {
            items.draw(canvas);
        } finally {
            node.endRecording();
        }
    }
}
