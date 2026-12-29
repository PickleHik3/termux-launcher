package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

/**
 * The Dock's model item: a dot for its state, the model's name and a chevron, at the end of the line
 * where it stands there, else in the middle of its cell. The name is cut to its room.
 */
final class DockModelDrawer {

    private static final float DOT_DP = 7f, RING_DP = 1.5f, GAP_DP = 7f, CHEVRON_DP = 16f, EDGE_DP = 8f;
    private static final int QUIET = 178;

    @NonNull private final BarDrawKit kit;
    @NonNull private final ToolDrawer tools;
    @NonNull private final Drawable chevron;
    @NonNull private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final FittedWords words = new FittedWords();
    @NonNull private final FittedWords.Measure measure = new FittedWords.Measure(paint);
    @NonNull private final RectF box = new RectF();
    @NonNull private DockModel model = DockModel.UNKNOWN;
    @NonNull private String shown = "";

    DockModelDrawer(@NonNull BarDrawKit kit, @NonNull ToolDrawer tools, @NonNull Drawable chevron) {
        this.kit = kit;
        this.tools = tools;
        this.chevron = chevron;
    }

    void set(@NonNull DockModel model, @NonNull String shown) {
        this.model = model;
        this.shown = shown;
    }

    @NonNull
    DockModel model() {
        return model;
    }

    /** {@code lineEnd}: where the item's line ends, px; an item there keeps to that end. */
    void draw(@NonNull Canvas canvas, @NonNull RectF cell, float lineEnd) {
        float dot = model.state == DockModel.State.NONE ? 0f : kit.dp(DOT_DP), gap = kit.dp(GAP_DP);
        float arrow = kit.dp(CHEVRON_DP), edge = kit.dp(EDGE_DP);
        float lead = dot > 0f ? dot + gap : 0f, room = cell.width() - 2f * edge - lead - gap / 2f - arrow;
        paint.setTypeface(kit.readingFace);
        paint.setTextSize(kit.sp(BarType.READING_SP));
        String name = room <= 0f ? "" : FittedWords.cut(measure, shown, room, paint.getTextSize(), kit.readingFace,
            FittedWords.Cut.END);
        float text = name.isEmpty() ? 0f : paint.measureText(name);
        float width = lead + text + (text > 0f ? gap / 2f : 0f) + arrow;
        float left = lineEnd - cell.right < cell.width() / 2f ? cell.right - edge - width : cell.centerX() - width / 2f;
        left = Math.max(cell.left, left);
        float middle = cell.centerY();
        drawDot(canvas, left + dot / 2f, middle, dot);
        left += lead;
        if (text > 0f) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(model.state == DockModel.State.NONE ? ColorUtils.setAlphaComponent(kit.ink, QUIET) : kit.ink);
            canvas.drawText(name, left, middle - (paint.descent() + paint.ascent()) / 2f, paint);
            left += text + gap / 2f;
        }
        box.set(left, middle - arrow / 2f, left + arrow, middle + arrow / 2f);
        tools.drawIcon(canvas, chevron, box, arrow, ColorUtils.setAlphaComponent(kit.ink, QUIET));
    }

    /** Its state as a dot: filled when it can answer, a ring while it loads or is not loaded. */
    void drawDot(@NonNull Canvas canvas, float x, float y, float size) {
        if (size <= 0f || model.state == DockModel.State.NONE) return;
        boolean ready = model.state == DockModel.State.READY;
        float ring = kit.dp(RING_DP);
        paint.setColor(model.state == DockModel.State.IDLE ? ColorUtils.setAlphaComponent(kit.ink, QUIET) : kit.accent);
        paint.setStyle(ready ? Paint.Style.FILL : Paint.Style.STROKE);
        paint.setStrokeWidth(ring);
        canvas.drawCircle(x, y, ready ? size / 2f : (size - ring) / 2f, paint);
        paint.setStyle(Paint.Style.FILL);
    }
}
