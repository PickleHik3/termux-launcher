package com.termux.app.terminal;

import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where a hosted Home float is drawn instead of the float layer: a terminal widget on a Home
 * page ({@link TerminalPaneController#attachHostedFloat}). The widget is the float's frame — its
 * card, its corner, its Glass switch — and the grid moves and sizes it like any widget, so a new
 * cell size is a new terminal size.
 */
public interface HostedFloatSlot {
    /** The frame the pane fills. */
    @NonNull FrameLayout paneFrame();

    /** What rises over the keyboard while the pane is focused: the widget as the grid lays it out. */
    @NonNull View liftTarget();

    /** The radius the widget's card is cut to; the terminal keeps its text clear of it. */
    float cornerRadiusPx();

    /** The room the terminal fills edge to edge with no card round it (a bare window's pane); null in a card. */
    @Nullable
    default View bareRoom() {
        return null;
    }

    /** The pane is a tile of a Workspace, under the veil wherever it shows; false for one that stands on Home. */
    default boolean tiled() {
        return false;
    }

    /**
     * Whether the controller lifts it over the keyboard while its pane is focused: a terminal widget. The
     * desktop's panes and Floats stand clear of the keyboard by themselves.
     */
    default boolean liftedOverKeyboard() {
        return !tiled();
    }

    /**
     * How far down the slot the text starts, in px ({@link com.termux.view.TerminalView#setTextTopInsetPx}):
     * a bare Workspace pane reaches under the top bar and keeps its grid below it. 0 elsewhere.
     */
    default int textTopInsetPx() {
        return 0;
    }

    /**
     * How far up from the slot's bottom the text ends, in px
     * ({@link com.termux.view.TerminalView#setTextBottomInsetPx}): a bare Workspace pane folded
     * reaches under the capsules and keeps its grid above them. 0 elsewhere.
     */
    default int textBottomInsetPx() {
        return 0;
    }

    /**
     * How far in from the slot's left the terminal stands, in px, more than its corner asks
     * ({@link PaneContentFrame#setSideInsets}): a Workspace pane beside a camera at the screen's side
     * runs under it and keeps its grid clear. 0 elsewhere.
     */
    default int textLeftInsetPx() {
        return 0;
    }

    /** {@link #textLeftInsetPx} for the slot's right. */
    default int textRightInsetPx() {
        return 0;
    }

    /**
     * Whether the lines that scrolled away show in that inset
     * ({@link com.termux.view.TerminalView#setHistoryBand}); false elsewhere.
     */
    default boolean historyBand() {
        return false;
    }

    /**
     * How opaque the terminal's own ground is over the card: whole on a plain card, see-through on
     * a glass one so the wallpaper shows, as the card's own fill does.
     */
    int groundAlpha();

    /**
     * A pane came into this slot: {@code layAgain} lays its ground as {@link #groundAlpha(int, int)}
     * and {@link #groundColour} have it then, and nothing else, for a card that changes under it.
     */
    default void groundedBy(@NonNull Runnable layAgain) { }

    /** The colour of the terminal's own ground over the card: the palette's background, or that moved by a Tint. */
    default int groundColour(int paletteBackground) {
        return paletteBackground;
    }

    /**
     * {@link #groundAlpha()} for a terminal drawn in {@code paletteForeground} on
     * {@code paletteBackground}: at least that, and as much more of the background as the
     * foreground needs to read on what the widget stands on. The terminal's ink is the palette's
     * and never moves, so this is its veil.
     */
    default int groundAlpha(int paletteBackground, int paletteForeground) {
        return groundAlpha();
    }

    /**
     * The screen effect the terminal in this slot is drawn through, of its own; null (every slot
     * but a widget's) for the one the terminals share.
     */
    @Nullable
    default PaneRetroStyle ownScreenEffect() {
        return null;
    }

    /**
     * The terminal's picture is curved by {@code bend} over {@code rect}, {@code left, top, right,
     * bottom} in {@link #paneFrame()}'s px, 0 for a flat one: the glass behind it takes the same
     * curve ({@link com.termux.app.chrome.ScreenCurve}). Told only as it changes; {@code rect} is
     * the caller's scratch.
     */
    default void curved(float bend, @NonNull float[] rect) {}

    /**
     * The ground round the terminal in this slot (its titlebar) is multiplied by {@code tint}, RGB,
     * as the terminal's own is: the phosphor's colour where no veil lays it; white for nothing.
     */
    default void tinted(int tint) {}

    /**
     * What lies behind that ground where text in {@code foreground} is to read on it, opaque; transparent where a
     * see-through ground has nothing measured behind it.
     */
    default int behindGround(int foreground) {
        return android.graphics.Color.TRANSPARENT;
    }

    /** The terminal's ground as it now wears it (ARGB), {@link #groundColour} at {@link #groundAlpha}. */
    default void woreGround(int argb) {}
}
