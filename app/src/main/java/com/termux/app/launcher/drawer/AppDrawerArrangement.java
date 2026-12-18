package com.termux.app.launcher.drawer;

import androidx.annotation.NonNull;

/**
 * How the drawer's chrome is arranged inside the sheet, pure: where the search bar stands and what
 * each view type brings with it. The drawer is always the sheet; the view type and the search
 * position are the two choices Settings still leaves to the user. The controller reads them
 * (once per open and on a reload); what each choice means for the chrome is decided only here.
 *
 * <p>The search is Trmx's capsule wherever it stands: the search field and, where the type has
 * one, the Apps / Categories switch in one row, at the sheet's floor or at its top. A search's
 * results show as the grid under the capsule at the bottom and as the categories search's rows
 * (icon, name and category) under it on top.
 */
final class AppDrawerArrangement {

    private AppDrawerArrangement() {}

    /** The search and the switch stand in one capsule, at the bottom and on top alike. */
    static boolean capsule() {
        return true;
    }

    /** A search shows the categories search's rows (on top), else the grid (at the bottom). */
    static boolean searchShowsRows(boolean searchAtBottom) {
        return !searchAtBottom;
    }

    /**
     * The A-Z strip's side for {@code type}. Default is the sheet's own rail, always there on the
     * user's side; Vertical keeps the strip the user chose, Off included; Pages and Categories
     * have no strip.
     */
    @NonNull
    static AppDrawerAzSide azSide(@NonNull AppDrawerViewType type, @NonNull AppDrawerAzSide chosen) {
        return type == AppDrawerViewType.DEFAULT ? chosen.forSheet() : chosen;
    }

    /**
     * Whether a drawer arranged as {@code shown} must be laid out again for {@code next}: its view
     * type, sizes or search position changed. An open with nothing changed does nothing.
     */
    static boolean changed(@NonNull AppDrawerLayoutConfig shown, boolean shownSearchAtBottom,
                           @NonNull AppDrawerLayoutConfig next, boolean nextSearchAtBottom) {
        return shownSearchAtBottom != nextSearchAtBottom || !shown.equals(next);
    }
}
