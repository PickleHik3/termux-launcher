package com.termux.app.terminal;

import android.graphics.RectF;

import androidx.annotation.NonNull;

/**
 * The arithmetic of a <b>Home float</b> (Classic glossary): a window of the current session drawn
 * floating over one Home page instead of in the Terminal's row. Pure, so the room it is born into,
 * which page shows it, its memory of each orientation and the chip it is tucked into read as
 * arithmetic without a window to float.
 */
public final class HomeFloatPolicy {

    private HomeFloatPolicy() {}

    /**
     * A Home float's shape {@code candidate}, fractions of its room ({@code roomWidthPx} by
     * {@code roomHeightPx}), held inside that room: a float never hangs off any side of it, so its
     * titlebar, its buttons and its text stay on screen in either orientation. A float as wide (or
     * tall) as its room cannot move along that axis at all; a smaller one moves up to the room's
     * edges and no further. Never smaller than {@code minWidthPx} by {@code minHeightPx}, nor
     * larger than the room.
     *
     * <p>A move ({@code resizing} false) keeps the float's size and stops it at the edge it runs
     * into. A resize keeps its top-left corner (inside the room, with room for the minimum size)
     * and stops its bottom-right corner at the room's edge, so dragging the corner past the edge
     * does not shove the float the other way.
     *
     * <p>Stricter than {@link TerminalPaneController#clampFloatFractions} on purpose: that clamp
     * lets a window's floating pane hang off sideways while 48 dp of its handle stays reachable,
     * and on a Home float, whose room is the whole screen's width, that let a full-width float be
     * dragged until its titlebar and text were clipped off the screen.
     */
    @NonNull
    public static RectF clampInRoom(@NonNull RectF candidate, float roomWidthPx, float roomHeightPx,
                                    float minWidthPx, float minHeightPx, boolean resizing) {
        if (roomWidthPx <= 0f || roomHeightPx <= 0f) return new RectF(candidate);
        float minWidth = Math.max(0f, Math.min(1f, minWidthPx / roomWidthPx));
        float minHeight = Math.max(0f, Math.min(1f, minHeightPx / roomHeightPx));
        if (resizing) {
            float left = clamp(candidate.left, 0f, 1f - minWidth);
            float top = clamp(candidate.top, 0f, 1f - minHeight);
            float right = clamp(candidate.right, left + minWidth, 1f);
            float bottom = clamp(candidate.bottom, top + minHeight, 1f);
            return new RectF(left, top, right, bottom);
        }
        float width = clamp(candidate.width(), minWidth, 1f);
        float height = clamp(candidate.height(), minHeight, 1f);
        float left = clamp(candidate.left, 0f, 1f - width);
        float top = clamp(candidate.top, 0f, 1f - height);
        return new RectF(left, top, Math.min(1f, left + width), Math.min(1f, top + height));
    }

    private static float clamp(float value, float low, float high) {
        return Math.max(low, Math.min(high, value));
    }

    /**
     * How far a terminal widget may rise: what its cursor row asks ({@code wantedPx}), but never
     * past {@code roomTopPx}, so it stays below the status bar. {@code floatTopPx} is its laid-out
     * top. Home floats are not lifted: they take their shape above the keyboard
     * ({@link #keyboardRoom}).
     */
    public static int liftPx(int wantedPx, int floatTopPx, int roomTopPx) {
        return Math.max(0, Math.min(wantedPx, floatTopPx - roomTopPx));
    }

    /**
     * How far a focused terminal widget rises over the keyboard: its cursor row's bottom past
     * the keyboard's top, never higher than {@code ceilingPx} (the room's top, or the top of the
     * grid that clips the widget, whichever is lower), nothing while the keyboard is down. A
     * widget is lifted, never resized: its size is the user's, set in edit mode. All in one
     * coordinate space, read without any lift applied.
     */
    public static int hostedLiftPx(boolean keyboardShown, int cursorRowBottomPx, int keyboardTopPx,
                                   int widgetTopPx, int ceilingPx) {
        if (!keyboardShown || keyboardTopPx < 0) return 0;
        return liftPx(Math.max(0, cursorRowBottomPx - keyboardTopPx), widgetTopPx, ceilingPx);
    }

    /**
     * The ground a widget's terminal stands on: the terminal palette's background, so its ink
     * reads as in the Terminal, at {@code alpha} (whole on a plain card, the card's own
     * see-through over glass). A palette background left transparent is taken at its colour.
     */
    public static int hostedGround(int paletteBackground, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return (a << 24) | (paletteBackground & 0x00FFFFFF);
    }

    /** Whether Home page {@code page} shows a float pinned to {@code floatPage}. */
    /**
     * Whether what covers the float layer may reach it now. The dock's and the keyboard's tops are
     * read off live views, which a crossing moves on every frame (the keyboard rises or sinks
     * toward the arriving rest, the stack stands the other half's rows), so a float would be
     * re-laid out, and its shell resized, mid-slide. It keeps Home's rest through the whole
     * crossing; the pass that follows the landing gives it the rest it lands on, which is the
     * same one unless Home's own rest changed.
     *
     * @param crossing a crossing has begun and not landed
     * @param homeFront Home is the committed page: the stack and the keyboard the pass reads are
     *     Home's. With the Terminal in front they are its (its keyboard, its rows), and a float,
     *     hidden there, would take a size from them that its shell is resized to the moment a
     *     crossing shows it again
     */
    public static boolean obstructionsMayMove(boolean crossing, boolean homeFront) {
        return !crossing && homeFront;
    }

    // --- Launching ---

    /** What asked for a new terminal, for {@link #launchesAsFloat}. */
    public enum Launch {
        /**
         * A tap on the Terminal entry (the dock, the drawer): it goes to the Terminal while there
         * is one, so it launches a terminal only when the Terminal is empty.
         */
        ENTRY_TAP,
        /** A new terminal or window: a keybind, the palette, the local API, Home's own Terminal items. */
        NEW_TERMINAL,
        /** The Terminal entry's New window: a window of the row, by name. */
        NEW_WINDOW
    }

    /**
     * Whether a new terminal asked for by {@code launch} opens as a Home float on the page in view
     * instead of as a window of the Terminal's row. Every terminal launched while Home is in front
     * ({@code homeInFront}) is a Home float, the first one included and with no window anywhere,
     * so a launch from Home never takes the screen. A tap on the Terminal entry launches only into
     * an empty Terminal ({@code terminalOnRow} false); with a Terminal it goes there. New window
     * names a window and stays one. Where Home cannot carry a float ({@code canFloat} false:
     * compatibility mode, no Home pages) the row takes it as before.
     */
    public static boolean launchesAsFloat(@NonNull Launch launch, boolean homeInFront,
                                          boolean terminalOnRow, boolean canFloat) {
        if (!canFloat || !homeInFront) return false;
        switch (launch) {
            case ENTRY_TAP: return !terminalOnRow;
            case NEW_TERMINAL: return true;
            case NEW_WINDOW:
            default: return false;
        }
    }

    // --- Saved sessions ---
}
