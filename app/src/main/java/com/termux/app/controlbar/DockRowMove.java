package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.util.List;

/**
 * The Dock while an item comes or goes on its own and one row grows or shrinks with it, to nothing
 * when the item stood there alone. The rows above that one ride on the Dock's top edge and those below
 * stand on its bottom, each drawn once; only the row between them fades from what stood in it to what
 * stands there now. For Android 10 on, as {@link DockItemsFade}.
 */
final class DockRowMove {

    /** The parts as they stood before; null while nothing moves. */
    @Nullable private Object mLeaving;
    private int mOldRoom;
    /** What stands above the row, from the room's top, and below it, from its bottom, px: the same before and after. */
    private float mAbove;
    private float mBelow;

    boolean on() {
        return mLeaving != null;
    }

    /** Sets out from {@code leaving}, as {@link DockItemsFade#keep} kept it, in a room {@code oldRoom} high. */
    void begin(@NonNull Object leaving, int oldRoom, float above, float below) {
        mLeaving = leaving;
        mOldRoom = oldRoom;
        mAbove = above;
        mBelow = below;
    }

    void end() {
        mLeaving = null;
    }

    /** Where the rows above {@code row} of {@code rows} end: halfway between two; 0 above the first. */
    static float above(@NonNull List<RectF> rows, int row) {
        return row <= 0 ? 0f : (rows.get(row - 1).bottom + rows.get(row).top) / 2f;
    }

    /** How much of {@code room} the rows below {@code row} take, cut the same way; 0 below the last. */
    static float below(@NonNull List<RectF> rows, int row, float room) {
        return row >= rows.size() - 1 ? 0f : room - (rows.get(row).bottom + rows.get(row + 1).top) / 2f;
    }

    /** How far from its place in the new {@code room} what stands at {@code y} there is, {@code f} of the way. */
    float ride(float y, int room, float f) {
        return on() && y < mAbove ? (room - mOldRoom) * (1f - f) : 0f;
    }

    /** Draws the Dock {@code f} of the way; {@code canvas} stands at the top of the new {@code room}. */
    @RequiresApi(Build.VERSION_CODES.Q)
    void draw(@NonNull RecordingCanvas canvas, int width, int room, float f, @NonNull DockItemsFade.Items now) {
        RenderNode leaving = (RenderNode) mLeaving;
        if (leaving == null) return;
        // Where the old room's top is, and the Dock's on this frame, from the new room's.
        float old = room - mOldRoom;
        float top = old * (1f - f);
        float foot = room - mBelow;
        part(canvas, width, top, top + mAbove, top, now);
        part(canvas, width, foot, room, 0f, now);
        leaving.setAlpha(1f - f);
        part(canvas, width, Math.max(top, old) + mAbove, foot, old,
            over -> ((RecordingCanvas) over).drawRenderNode(leaving));
        float from = Math.max(top, 0f) + mAbove;
        if (foot <= from) return;
        int layer = canvas.saveLayerAlpha(0f, from, width, foot, Math.round(255f * f));
        now.draw(canvas);
        canvas.restoreToCount(layer);
    }

    private static void part(@NonNull Canvas canvas, int width, float top, float bottom, float down,
                             @NonNull DockItemsFade.Items items) {
        if (bottom <= top) return;
        int saved = canvas.save();
        canvas.clipRect(0f, top, width, bottom);
        canvas.translate(0f, down);
        items.draw(canvas);
        canvas.restoreToCount(saved);
    }
}
