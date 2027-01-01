package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import com.termux.app.page.ModelMark;
import com.termux.app.page.PageDock;

/**
 * The Dock's model item: its mark ({@link ModelMark}), the model's name with its level and a chevron, at the end of the line
 * where it stands there, else in the middle of its cell. Without room for both the level goes, and then the name is cut.
 */
final class DockModelDrawer {

    private static final float GAP_DP = 7f, AFTER_MARK_DP = 4f, CHEVRON_DP = 16f, EDGE_DP = 8f;
    private static final int QUIET = 178;
    private static final Typeface LEVEL_FACE = Typeface.DEFAULT;

    @NonNull private final BarDrawKit kit;
    @NonNull private final ToolDrawer tools;
    @NonNull private final Drawable chevron;
    @NonNull private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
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
        boolean none = model.state == PageDock.Model.NONE;
        float mark = none ? 0f : kit.dp(ModelMark.SIDE_DP), gap = kit.dp(GAP_DP);
        float arrow = kit.dp(CHEVRON_DP), edge = kit.dp(EDGE_DP);
        float lead = none ? 0f : mark + kit.dp(AFTER_MARK_DP), room = cell.width() - 2f * edge - lead - gap / 2f - arrow;
        paint.setTypeface(kit.readingFace);
        paint.setTextSize(kit.sp(BarType.READING_SP));
        String name = room <= 0f ? "" : FittedWords.cut(measure, shown, room, paint.getTextSize(), kit.readingFace,
            FittedWords.Cut.END);
        float text = name.isEmpty() ? 0f : paint.measureText(name), space = paint.measureText(" "), level = 0f;
        if (!none && !model.level.isEmpty() && name.equals(shown)) {
            paint.setTypeface(LEVEL_FACE);
            level = space + paint.measureText(model.level);
            if (text + level > room) level = 0f;
            paint.setTypeface(kit.readingFace);
        }
        float width = lead + text + level + (text > 0f ? gap / 2f : 0f) + arrow;
        float left = lineEnd - cell.right < cell.width() / 2f ? cell.right - edge - width : cell.centerX() - width / 2f;
        left = Math.max(cell.left, left);
        float middle = cell.centerY();
        drawMark(canvas, left + mark / 2f, middle);
        left += lead;
        if (text > 0f) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(none ? ColorUtils.setAlphaComponent(kit.ink, QUIET) : kit.ink);
            canvas.drawText(name, left, middle - (paint.descent() + paint.ascent()) / 2f, paint);
            if (level > 0f) {
                paint.setTypeface(LEVEL_FACE);
                paint.setColor(ColorUtils.setAlphaComponent(kit.ink, QUIET));
                canvas.drawText(model.level, left + text + space, middle - (paint.descent() + paint.ascent()) / 2f, paint);
            }
            left += text + level + gap / 2f;
        }
        box.set(left, middle - arrow / 2f, left + arrow, middle + arrow / 2f);
        tools.drawIcon(canvas, chevron, box, arrow, ColorUtils.setAlphaComponent(kit.ink, QUIET));
    }

    /** Its mark, around ({@code x}, {@code y}). */
    private void drawMark(@NonNull Canvas canvas, float x, float y) {
        ModelMark.draw(canvas, paint, x, y, kit.dp(1f), model.state, model.percent, kit.ink, kit.accent);
    }

    /** Its state alone: at the corner of a glyph, where a ring has no room, and where no chat is meant. */
    void drawDot(@NonNull Canvas canvas, float x, float y) {
        ModelMark.draw(canvas, paint, x, y, kit.dp(1f), model.state, ModelMark.NO_RING, kit.ink, kit.accent);
    }
}
