package com.termux.app.terminal;



/**
 * The arithmetic of a <b>Home float</b> (Classic glossary): a window of the current session drawn
 * floating over one Home page instead of in the Terminal's row. Pure, so the room it is born into,
 * which page shows it, its memory of each orientation and the chip it is tucked into read as
 * arithmetic without a window to float.
 */
public final class HomeFloatPolicy {

    private HomeFloatPolicy() {}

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

    // --- Saved sessions ---
}
