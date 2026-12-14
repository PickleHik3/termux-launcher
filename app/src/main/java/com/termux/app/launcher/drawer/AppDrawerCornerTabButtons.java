package com.termux.app.launcher.drawer;

import androidx.annotation.NonNull;

/**
 * Which buttons the drawer's corner tab carries, in reading order, as {@link AppDrawerEditModel}
 * answers them. Pure: the tab turns each id into a drawn action, so putting a button in or out
 * is a change here and in the tab's one id switch, never a rewrite of the tab.
 */
final class AppDrawerCornerTabButtons {

    static final int SETTINGS = 1;
    static final int EDIT = 2;
    static final int GRID_SIZE = 3;
    static final int TICK = 4;
    static final int RESET_ORDER = 5;

    /** Whether the Edit button is shown at all. */
    static final boolean EDIT_BUTTON_SHIPPED = true;

    private AppDrawerCornerTabButtons() {
    }

    /** The ids to show: edit, grid size and tick come before the settings gear. */
    @NonNull
    static int[] ids(@NonNull AppDrawerEditModel model, @NonNull AppDrawerViewType type,
                     @NonNull AppDrawerSection section, boolean editShipped) {
        return ids(model, type, section, editShipped, false);
    }

    /**
     * As above; {@code customOrder} says the category tiles have a stored order, which edit mode
     * on the tiles then offers to put back (Reset order, before the tick).
     */
    @NonNull
    static int[] ids(@NonNull AppDrawerEditModel model, @NonNull AppDrawerViewType type,
                     @NonNull AppDrawerSection section, boolean editShipped, boolean customOrder) {
        int[] out = new int[5];
        int n = 0;
        if (model.showsEditButton() && editShipped) out[n++] = EDIT;
        if (model.showsGridSizeButton(type, section)) out[n++] = GRID_SIZE;
        if (model.isEditing() && customOrder && showsCategoryTiles(type, section)) {
            out[n++] = RESET_ORDER;
        }
        if (model.showsTickButton()) out[n++] = TICK;
        if (model.showsSettingsButton()) out[n++] = SETTINGS;
        return java.util.Arrays.copyOf(out, n);
    }

    /** Whether this type and section lay the category tiles out, the only thing that reorders. */
    static boolean showsCategoryTiles(@NonNull AppDrawerViewType type,
                                      @NonNull AppDrawerSection section) {
        return type == AppDrawerViewType.CATEGORIES
            || (type == AppDrawerViewType.DEFAULT && section == AppDrawerSection.CATEGORIES);
    }
}
