package com.termux.app.editmode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.OverlayRegistry;

/**
 * What edit mode carries over a rebuilt window. A rebuild (a colour scheme or theme pick) stops the
 * old pane before it saves its state, and the stop closes edit mode, which drops the carry; so a
 * stop inside a rebuild keeps the visit as it stood.
 */
public final class EditModeCarry {

    private EditModeCarry() { }

    /**
     * Whether a close for {@code reason} rebuilds edit mode in place, on the same card and session,
     * rather than leaving it: a new look (the theme) or a turn of the phone (rotation) keeps the
     * visit; every other reason leaves.
     */
    public static boolean reopensInPlace(@NonNull OverlayRegistry.CloseReason reason) {
        return reason == OverlayRegistry.CloseReason.THEME
            || reason == OverlayRegistry.CloseReason.ROTATION;
    }

    /**
     * Whether a close for {@code reason} leaves edit mode open: the pane stops because edit mode
     * itself opened a screen that answers back ({@code settingsTrip}: a Settings page, a widget's
     * setup), and Back from it returns to the card.
     */
    public static boolean staysThroughStop(@NonNull OverlayRegistry.CloseReason reason, boolean settingsTrip) {
        return settingsTrip && reason == OverlayRegistry.CloseReason.STOP;
    }

    /**
     * The carry to hold after the window stops: during a rebuild with edit mode open, the visit as it
     * is now (falling back to the one already taken); otherwise nothing, as every other leave clears it.
     */
    @Nullable
    public static String afterStop(boolean rebuilding, boolean editModeOpen,
                                   @Nullable String carriedNow, @Nullable String alreadyCarried) {
        if (!rebuilding || !editModeOpen) return null;
        return carriedNow != null ? carriedNow : alreadyCarried;
    }

    /**
     * The first line of a carry: the open card, its tab (0 the first), the places edit mode came
     * from and went to, and whether the sheet stood raised.
     */
    public static final class Header {
        @NonNull public final String card;
        /** The tab standing on the open card, 0 for the first (every card with tabs). */
        public final int tab;
        public final int startPlace;
        public final int movedTo;
        public final boolean raised;
        /** Whether Arrange stood (the Dock as a board). */
        public final boolean arranging;
        /** Whether that board is what edit mode was opened on: Back from it leaves. */
        public final boolean boardIsTheDoor;

        public Header(@NonNull String card, int tab, int startPlace, int movedTo) {
            this(card, tab, startPlace, movedTo, false);
        }

        public Header(@NonNull String card, int tab, int startPlace, int movedTo, boolean raised) {
            this(card, tab, startPlace, movedTo, raised, false);
        }

        public Header(@NonNull String card, int tab, int startPlace, int movedTo, boolean raised,
                      boolean arranging) {
            this(card, tab, startPlace, movedTo, raised, arranging, false);
        }

        public Header(@NonNull String card, int tab, int startPlace, int movedTo, boolean raised,
                      boolean arranging, boolean boardIsTheDoor) {
            this.arranging = arranging;
            this.boardIsTheDoor = boardIsTheDoor;
            this.card = card;
            this.tab = Math.max(0, tab);
            this.startPlace = startPlace;
            this.movedTo = movedTo;
            this.raised = raised;
        }
    }

    /** {@code CARD;tab=N;start=N;moved=N;raised=1}; the tab, places and height are left out at their defaults. */
    @NonNull
    public static String encode(@NonNull Header header) {
        StringBuilder out = new StringBuilder(header.card);
        if (header.tab > 0) out.append(";tab=").append(header.tab);
        if (header.startPlace != EditPlaces.STAY) out.append(";start=").append(header.startPlace);
        if (header.movedTo != EditPlaces.STAY) out.append(";moved=").append(header.movedTo);
        if (header.raised) out.append(";raised=1");
        if (header.arranging) out.append(";arrange=1");
        if (header.boardIsTheDoor) out.append(";door=1");
        return out.toString();
    }

    /** Reads a header, old ones (the card alone) included; unreadable parts take their defaults. */
    @NonNull
    public static Header decode(@NonNull String line) {
        String[] parts = line.split(";");
        int tab = 0;
        boolean raised = false;
        boolean arranging = false;
        boolean door = false;
        int start = EditPlaces.STAY;
        int moved = EditPlaces.STAY;
        for (int i = 1; i < parts.length; i++) {
            int eq = parts[i].indexOf('=');
            if (eq < 0) continue;
            String key = parts[i].substring(0, eq);
            String value = parts[i].substring(eq + 1);
            try {
                if (key.equals("tab")) tab = Math.max(0, Integer.parseInt(value));
                else if (key.equals("text")) tab = value.equals("1") ? 1 : 0;
                else if (key.equals("raised")) raised = value.equals("1");
                else if (key.equals("arrange")) arranging = value.equals("1");
                else if (key.equals("door")) door = value.equals("1");
                else if (key.equals("start")) start = Integer.parseInt(value);
                else if (key.equals("moved")) moved = Integer.parseInt(value);
            } catch (NumberFormatException ignored) {
                // keeps the default
            }
        }
        return new Header(parts.length == 0 ? "" : parts[0], tab, start, moved, raised, arranging, door);
    }
}
