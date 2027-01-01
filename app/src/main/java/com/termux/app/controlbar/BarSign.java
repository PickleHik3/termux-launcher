package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.controlbar.DockAssistant.State;
import com.termux.app.tiling.PaneMarkLook;

import java.util.function.Supplier;

/**
 * One of the Assistant's signs in a bar. It moves by itself: where the bar stands on screen, a step of it draws the sign and
 * nothing else of the bar ({@link ItemNode}). Main thread.
 */
final class BarSign {

    /** On a light bar the check is this much darker. */
    private static final float DARKER = .42f;

    @NonNull private final Supplier<DockAssistantSign> signs;
    @NonNull private final ItemNode node;
    @NonNull private final SignTurn turn;
    /** Null until it is first needed, and while nobody gives one: its place is empty then. */
    @Nullable private DockAssistantSign sign;
    /** Where the bar drew it; empty: it does not. */
    @NonNull private final RectF at = new RectF();
    @NonNull private State state = State.REST;
    private int lit, dot;
    private boolean drawing, alone, drawn;

    BarSign(@NonNull View bar, @NonNull String name, @NonNull Supplier<DockAssistantSign> signs) {
        this.signs = signs;
        node = new ItemNode(bar, name, this::paint);
        turn = new SignTurn(bar.getContext(), node::redraw);
    }

    /** Reads whether it may move. */
    void read() {
        turn.read();
    }

    boolean isStill() {
        return turn.isStill();
    }

    /** From what it was to this; {@code dot}: {@link DockAssistantSign#showWaits}. Whether there is a sign to show it. */
    boolean show(@NonNull State state, int lit, int dot, long now) {
        this.state = state;
        this.lit = lit;
        this.dot = dot;
        if (sign == null) sign = signs.get();
        if (sign == null) return false;
        sign.showWaits(dot);
        sign.show(state, lit, now, turn.isStill());
        return true;
    }

    /** The bar came on screen or left it; whether it is then to be drawn. */
    boolean setVisible(boolean visible) {
        turn.setSeen(visible);
        return visible && stands();
    }

    /** The bar shows it. */
    boolean stands() {
        return !at.isEmpty();
    }

    /** The bar left its window. */
    void release() {
        turn.setSeen(false);
        at.setEmpty();
        node.clear();
    }

    /** Around the bar's own draw, as it stands on screen. {@code alone}: the sign may then move with nothing else of the bar drawn. */
    void beginDraw(boolean alone) {
        drawing = true;
        drawn = false;
        this.alone = alone;
    }

    void endDraw(long now) {
        drawing = false;
        if (drawn) return;
        at.setEmpty();
        node.clear();
        turn.drawn(null, now);
    }

    /** As part of the bar's draw; in a picture of the bar, as it is now. */
    void draw(@NonNull Canvas canvas, @NonNull RectF where, long now) {
        if (where.isEmpty() || sign == null) return;
        if (!drawing) {
            sign.draw(canvas, where.centerX(), where.centerY(), where.width(), now);
            return;
        }
        at.set(where);
        drawn = true;
        node.draw(canvas, at, now, alone);
    }

    private void paint(@NonNull Canvas canvas, long now) {
        if (!show(state, lit, dot, now)) return;
        sign.draw(canvas, at.centerX(), at.centerY(), at.width(), now);
        turn.drawn(sign, now);
    }

    // ------------------------------------------------------------------------------- its colours

    /** Of {@code value}'s state on this bar, {@code rest} with nothing going on; on a display, the display's. */
    static int colour(@NonNull BarDrawKit kit, @NonNull DockAssistant value, int rest) {
        if (kit.glow != 0) return kit.accent;
        switch (value.sign()) {
            case ASKS: return value.ask != null && value.ask.loses ? AskInk.loses(pale(kit)) : AskInk.waits(pale(kit));
            case FAILED: return AskInk.loses(pale(kit));
            case DONE: return pale(kit) ? PaneMarkLook.FINISHED_RING : ColorUtils.blendARGB(PaneMarkLook.FINISHED_RING, 0xFF000000, DARKER);
            case WORKS: return kit.accent;
            default: return rest;
        }
    }

    /** Of the dot for a question put off; 0 for none. */
    static int dot(@NonNull BarDrawKit kit, @NonNull DockAssistant value) {
        return !value.marksWaiting() ? 0 : kit.glow != 0 ? kit.accent : AskInk.waits(pale(kit));
    }

    /** The bar's ink is light, so what is under it is dark. */
    static boolean pale(@NonNull BarDrawKit kit) {
        return ColorUtils.calculateLuminance(kit.ink) >= .4;
    }
}
