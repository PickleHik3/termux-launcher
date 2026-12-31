package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.tiling.PaneMarkLook;

import java.util.function.Supplier;

/** The Dock's Assistant widget: its sign, as large as the cell holds, and beside it in a wide cell what it is doing. */
final class DockAssistantDrawer {

    private static final float EDGE_DP = 2f, GAP_DP = 8f, END_DP = 6f;
    /** The most the sign grows to. */
    private static final float MOST_DP = 96f;
    /** How much of its cell's height it takes: as an icon of the row does. */
    private static final float SHARE = .72f;
    private static final float MARK_DP = 7f, MARK_HALO_DP = 1.5f;
    /** Beside a sign of two lines and more the words are this much larger. */
    private static final float TALL_WORDS = 1.3f;
    /** On a light bar the states' colours are this much darker. */
    private static final float DARKER = .42f;

    @NonNull private final BarDrawKit kit;
    @NonNull private final Supplier<DockAssistantSign> signs;
    /** Null until it is first needed, and while nobody gives one: its place is empty then. */
    @Nullable private DockAssistantSign sign;
    @NonNull private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final FittedWords.Measure measure = new FittedWords.Measure(paint);
    @NonNull private DockAssistant value = DockAssistant.REST;
    @NonNull private String words;
    @NonNull private final String restWords;
    /** The sign of the editor's picture, at rest whatever the Assistant does; null while it draws the Dock's own. */
    @Nullable private DockAssistantSign picture;
    private boolean picturing;

    /** {@code words}: what it says at rest; {@code signs} gives a sign, or null. */
    DockAssistantDrawer(@NonNull BarDrawKit kit, @NonNull String words, @NonNull Supplier<DockAssistantSign> signs) {
        this.kit = kit;
        this.words = words;
        restWords = words;
        this.signs = signs;
    }

    @NonNull
    DockAssistant value() {
        return value;
    }

    /** {@code still}: a change is there at once, and nothing of it moves. */
    void set(@NonNull DockAssistant next, @NonNull String words, long now, boolean still) {
        value = next;
        this.words = words;
        // From what it was to what it is: the draw gives the colours.
        turn(now, still);
    }

    /** What is drawn next is the editor's picture of the widget, or no more. */
    void setPicturing(boolean on) {
        picturing = on;
        picture = on ? signs.get() : null;
        if (picture != null) picture.show(DockAssistant.State.REST, colour(DockAssistant.State.REST), 0L, true);
    }

    private void turn(long now, boolean still) {
        if (sign == null) sign = signs.get();
        if (sign != null) sign.show(value.state, colour(value.state), now, still);
    }

    /** The state's colour on this bar; on a display, the display's. */
    private int colour(@NonNull DockAssistant.State state) {
        if (kit.glow != 0) return kit.accent;
        switch (state) {
            case ASKS:
            case FAILED: return onBar(PaneMarkLook.ATTENTION_FILL);
            case DONE: return onBar(PaneMarkLook.FINISHED_RING);
            case WORKS: return kit.accent;
            default: return ColorUtils.blendARGB(kit.ink, kit.accent, .35f);
        }
    }

    private int onBar(int colour) {
        return ColorUtils.calculateLuminance(kit.ink) < .4 ? ColorUtils.blendARGB(colour, 0xFF000000, DARKER) : colour;
    }

    /** In how many ms it is worth another frame ({@link DockAssistantSign#waitAt}). */
    long waitAt(long now) {
        return sign == null ? DockAssistantSign.STILL : sign.waitAt(now);
    }

    /** {@code said}: with its words beside it. */
    void draw(@NonNull Canvas canvas, @NonNull RectF cell, boolean said, long now) {
        // The bar's inks may have changed since it was told.
        turn(now, false);
        float edge = kit.dp(EDGE_DP), room = Math.min(kit.dp(MOST_DP), SHARE * (cell.height() - 2f * edge));
        if (!said) {
            drawSign(canvas, cell.centerX(), cell.centerY(), Math.min(room, cell.width() - 2f * edge), now);
            return;
        }
        float gap = kit.dp(GAP_DP), end = kit.dp(END_DP);
        paint.setTypeface(kit.readingFace);
        paint.setTextSize(kit.sp(BarType.READING_SP) * (room > kit.dp(64f) ? TALL_WORDS : 1f));
        String shown = FittedWords.cut(measure, picturing ? restWords : words, Math.max(0f, cell.width() - room - gap - 2f * end), paint.getTextSize(),
            kit.readingFace, FittedWords.Cut.END);
        float text = shown.isEmpty() ? 0f : paint.measureText(shown);
        float left = cell.centerX() - (room + (text > 0f ? gap + text : 0f)) / 2f;
        drawSign(canvas, left + room / 2f, cell.centerY(), room, now);
        if (text <= 0f) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(kit.ink);
        canvas.drawText(shown, left + room + gap, cell.centerY() - (paint.descent() + paint.ascent()) / 2f, paint);
    }

    private void drawSign(@NonNull Canvas canvas, float cx, float cy, float size, long now) {
        DockAssistantSign shown = picturing ? picture : sign;
        if (size <= 0f || shown == null) return;
        shown.draw(canvas, cx, cy, size, now);
        if (picturing || !value.waits || value.state == DockAssistant.State.ASKS) return;
        // What was put off still waits: beside the cursor's head.
        float r = kit.dp(MARK_DP) / 2f, out = Math.max(.3f * size, r), up = .32f * size;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(kit.haloBacking());
        canvas.drawCircle(cx + out, cy - up, r + kit.dp(MARK_HALO_DP), paint);
        paint.setColor(kit.glow != 0 ? kit.accent : onBar(PaneMarkLook.ATTENTION_FILL));
        canvas.drawCircle(cx + out, cy - up, r, paint);
    }
}
