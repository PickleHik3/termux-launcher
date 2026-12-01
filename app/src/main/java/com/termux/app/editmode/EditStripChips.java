package com.termux.app.editmode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.editmode.EditModeController.Card;

/**
 * Edit mode's strip chips (Global, Wallpaper, Home, Dock, Workspace, Keyboard): each opens its own
 * card, over whatever card is open, so the chips stand beside an open card too; the open card's
 * chip is lit. The Dock and Workspace chips stand only where there is a bar or windows. The names
 * are #482's (2026-12-01): All glass, Bar and Windows before it.
 *
 * <p>Pure.
 */
public final class EditStripChips {

    private EditStripChips() {}

    /**
     * Whether {@code chip}'s chip shows: every card's chip stands whatever card is open and whether
     * or not its surface is on screen (the Keyboard's with the keyboard up too, review of round 2),
     * wherever its surface can be edited ({@code available}: the Dock card has a bar, the Workspace
     * card windows).
     */
    public static boolean shown(@NonNull Card chip, boolean available) {
        return available;
    }

    /** Whether {@code chip}'s chip is lit: its card is the open one. */
    public static boolean lit(@NonNull Card chip, @Nullable Card open) {
        return chip == open;
    }

    /**
     * How the strip's row stands (#483): every chip whole, in order, on as many lines as it takes,
     * a new line starting at chip {@code breakBefore} (Global, Wallpaper, Home, Dock / Workspace,
     * Keyboard); the three glyph buttons at the end of the last chips' line when they fit beside
     * it, else on a line of their own below.
     *
     * @param innerPx the row's width inside its padding
     * @param chipPx each shown chip's own width, in order
     * @param buttonsPx Undo, Revert and Done together
     * @param breakBefore the index of the chip that starts the second line; -1 or past the end for none
     */
    @NonNull
    public static Flow flow(int innerPx, @NonNull int[] chipPx, int buttonsPx, int breakBefore) {
        int inner = Math.max(0, innerPx);
        int[] line = new int[chipPx.length];
        int[] x = new int[chipPx.length];
        int[] width = new int[chipPx.length];
        int current = 0;
        int used = 0;
        boolean any = false;
        for (int i = 0; i < chipPx.length; i++) {
            int w = Math.min(inner, Math.max(0, chipPx[i]));
            if (any && (i == breakBefore || used + w > inner)) {
                current++;
                used = 0;
            }
            line[i] = current;
            x[i] = used;
            width[i] = w;
            used += w;
            any = true;
        }
        int buttons = Math.max(0, buttonsPx);
        int actionsLine = current;
        if (any && used + buttons > inner) actionsLine = current + 1;
        return new Flow(line, x, width, actionsLine);
    }

    /** Where {@link #flow} stands the strip's pieces; x in px from the row's inner start. */
    public static final class Flow {
        /** Each chip's line, from 0 at the top. */
        @NonNull public final int[] chipLine;
        @NonNull public final int[] chipX;
        @NonNull public final int[] chipWidth;
        /** The line the buttons stand on: the last one. */
        public final int actionsLine;

        Flow(@NonNull int[] chipLine, @NonNull int[] chipX, @NonNull int[] chipWidth, int actionsLine) {
            this.chipLine = chipLine;
            this.chipX = chipX;
            this.chipWidth = chipWidth;
            this.actionsLine = actionsLine;
        }

        /** How many lines the strip stands on. */
        public int lines() {
            return actionsLine + 1;
        }
    }
}
