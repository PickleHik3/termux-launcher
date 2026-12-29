package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.tiling.PaneMarkLook;

import java.util.function.Function;

/**
 * The Dock's Assistant widget: its face, as large as the cell holds, and beside it in a wide cell what it is
 * doing. In a place too low for its head, the top row, the face is its features alone.
 */
final class DockAssistantDrawer {

    private static final float EDGE_DP = 2f, GAP_DP = 8f, END_DP = 6f;
    /** The most the face grows to, and the least height that holds its head. */
    private static final float MOST_DP = 128f, HEAD_LEAST_DP = 30f;
    private static final float MARK_DP = 7f, MARK_HALO_DP = 1.5f;
    /** Beside a face of two lines and more the words are this much larger. */
    private static final float TALL_WORDS = 1.3f;
    /** How far its eyes go to the card over it, under it or beside it, in cells. */
    private static final float LOOK_UP = -2.6f, LOOK_DOWN = 1.6f, LOOK_ASIDE = 2.4f;
    private static final int RESTING = 205;
    /** On a light bar the states' colours are this much darker. */
    private static final float DARKER = .42f;

    @NonNull private final BarDrawKit kit;
    @NonNull private final Function<Float, DockAssistantFace> faces;
    /** Null until it is first needed, and while nobody gives one: its place is empty then. */
    @Nullable private DockAssistantFace face;
    @NonNull private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final FittedWords.Measure measure = new FittedWords.Measure(paint);
    @NonNull private DockAssistant value = DockAssistant.REST;
    @NonNull private String words;
    @NonNull private final String restWords;
    /** The face of the editor's picture, at rest whatever the Assistant does; null while it draws the Dock's own. */
    @Nullable private DockAssistantFace picture;
    private boolean picturing;

    /** {@code words}: what it says at rest; {@code faces} gives a face for a density, or null. */
    DockAssistantDrawer(@NonNull BarDrawKit kit, @NonNull String words, @NonNull Function<Float, DockAssistantFace> faces) {
        this.kit = kit;
        this.words = words;
        restWords = words;
        this.faces = faces;
    }

    @NonNull
    DockAssistant value() {
        return value;
    }

    /** {@code still}: a change is there at once, with no motion. */
    void set(@NonNull DockAssistant next, @NonNull String words, long now, boolean still) {
        boolean cheers = next.cheers > value.cheers;
        value = next;
        this.words = words;
        // From what it was to what it is: the draw gives the colours.
        turn(now, still);
        if (cheers && face != null) face.cheer(now, still);
    }

    /** What is drawn next is the editor's picture of the widget, or no more. */
    void setPicturing(boolean on) {
        picturing = on;
        picture = on ? faces.apply(kit.screenDensity) : null;
        if (picture != null) picture.show(DockAssistantFace.Mood.REST, 0f, 0f, colour(DockAssistant.State.REST), 0L, true);
    }

    /** Where its card stands from it: over it, under it from the top of the screen, beside it on a side Dock. */
    private float lookX, lookY = LOOK_UP;

    void setCardAt(boolean under, boolean toLeft, boolean toRight) {
        lookX = toLeft ? -LOOK_ASIDE : toRight ? LOOK_ASIDE : 0f;
        lookY = toLeft || toRight ? 0f : under ? LOOK_DOWN : LOOK_UP;
    }

    private void turn(long now, boolean still) {
        if (face == null) face = faces.apply(kit.screenDensity);
        if (face == null) return;
        DockAssistantFace.Mood mood;
        switch (value.state) {
            case WORKS: mood = DockAssistantFace.Mood.WORK; break;
            case ASKS: mood = DockAssistantFace.Mood.ASK; break;
            case FAILED: mood = DockAssistantFace.Mood.SORRY; break;
            case DONE: mood = DockAssistantFace.Mood.DONE; break;
            default: mood = DockAssistantFace.Mood.REST; break;
        }
        face.show(mood, value.looks ? lookX : 0f, value.looks ? lookY : 0f, colour(value.state), now, still);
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

    boolean movingAt(long now) {
        return face != null && face.movingAt(now);
    }

    /** {@code said}: with its words beside it. */
    void draw(@NonNull Canvas canvas, @NonNull RectF cell, boolean said, long now) {
        // The bar's inks may have changed since it was told.
        turn(now, false);
        float edge = kit.dp(EDGE_DP), room = Math.min(kit.dp(MOST_DP), cell.height() - 2f * edge);
        boolean bare = cell.height() < kit.dp(HEAD_LEAST_DP);
        if (!said) {
            float size = Math.min(room, cell.width() - 2f * edge);
            drawFace(canvas, cell.centerX(), cell.centerY(), bare ? cell.width() - 2f * edge : size, bare ? room : size, bare, now);
            return;
        }
        float gap = kit.dp(GAP_DP), end = kit.dp(END_DP);
        paint.setTypeface(kit.readingFace);
        paint.setTextSize(kit.sp(BarType.READING_SP) * (room > kit.dp(64f) ? TALL_WORDS : 1f));
        String shown = FittedWords.cut(measure, picturing ? restWords : words, Math.max(0f, cell.width() - room - gap - 2f * end), paint.getTextSize(),
            kit.readingFace, FittedWords.Cut.END);
        float text = shown.isEmpty() ? 0f : paint.measureText(shown);
        float left = cell.centerX() - (room + (text > 0f ? gap + text : 0f)) / 2f;
        drawFace(canvas, left + room / 2f, cell.centerY(), room, room, bare, now);
        if (text <= 0f) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(kit.ink);
        canvas.drawText(shown, left + room + gap, cell.centerY() - (paint.descent() + paint.ascent()) / 2f, paint);
    }

    private void drawFace(@NonNull Canvas canvas, float cx, float cy, float width, float height, boolean bare, long now) {
        if (width <= 0f || height <= 0f) return;
        DockAssistantFace shown = picturing ? picture : face;
        if (shown == null) return;
        shown.draw(canvas, cx, cy, width, height, bare, kit.ink, now);
        if (picturing || !value.waits || value.state == DockAssistant.State.ASKS) return;
        // What was put off still waits: at the head's rim, or beside the features.
        float r = kit.dp(MARK_DP) / 2f, size = Math.min(width, height);
        float out = size * (bare ? .72f : .31f), up = size * .31f;
        out = Math.min(out, width / 2f - r);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(kit.haloBacking());
        canvas.drawCircle(cx + out, cy - up, r + kit.dp(MARK_HALO_DP), paint);
        paint.setColor(kit.glow != 0 ? kit.accent : onBar(PaneMarkLook.ATTENTION_FILL));
        canvas.drawCircle(cx + out, cy - up, r, paint);
    }
}
