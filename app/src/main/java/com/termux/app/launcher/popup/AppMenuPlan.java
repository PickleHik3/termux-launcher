package com.termux.app.launcher.popup;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Which rows the App menu shows, and in which groups, as a pure answer.
 *
 * <p>The card is the same on the dock, on Home and in the drawer; only the inputs differ. Groups run
 * top to bottom: the notifications row (only while the app is badged), the app's shortcuts, Move to category
 * (alone, where the drawer can sort the app), then the
 * actions in Launcher3's order — Widgets, App info, Add to home, Pin or Unpin, Change icon (with
 * Reset icon beside it once a custom icon is set), Uninstall, then Hide in the drawer.
 * With root, a group of its own follows: Force stop, Clear cache and Freeze or Unfreeze. An app in a dock folder trades Pin for
 * Move to dock and Remove from folder, the two things only a folder member can do. An icon on Home
 * has no Add to home (it is there already) and offers Remove from Home before Uninstall: the same
 * thing its drag onto the Remove target does. An icon on the dock adds Edit dock, alone in the last
 * group: the dock's card, two taps away (editor-redesign §3). An icon on the Trmx bar is the dock's
 * card with Remove from dock for Unpin and no Add to Home; one among the Dock's Frequent apps can be
 * hidden from them. Hide ends the drawer's card for any app.
 */
public final class AppMenuPlan {

    /** Most shortcuts the card lists; five or more show this many, then the More row. */
    public static final int MAX_SHORTCUT_ROWS = 4;

    public enum Row {
        NOTIFICATIONS,
        SHORTCUT,
        MORE_SHORTCUTS,
        MOVE_TO_CATEGORY,
        WIDGETS,
        APP_INFO,
        ADD_TO_HOME,
        ADD_TO_FOLDER,
        PIN,
        UNPIN,
        /** The Trmx bar's own word for Unpin; it offers an Undo. */
        REMOVE_FROM_DOCK,
        MOVE_TO_DOCK,
        REMOVE_FROM_FOLDER,
        REMOVE_FROM_HOME,
        CHANGE_ICON,
        RESET_ICON,
        UNINSTALL,
        HIDE,
        /** The Dock's Frequent apps item leaves this app out; it stays everywhere else. */
        HIDE_FROM_FREQUENT,
        FORCE_STOP,
        FREEZE,
        UNFREEZE,
        CLEAR_CACHE,
        EDIT_DOCK
    }

    /** Where the long-pressed icon lives, which decides the Pin slot. */
    public enum Source {
        /** A drawer cell for an app not on the dock. */
        UNPINNED,
        /** A dock icon, or a drawer cell for an app that is on the dock. */
        PINNED,
        /** An app inside a dock folder. */
        FOLDER_MEMBER,
        /** An app icon on a Home page; {@link Inputs#pinnedToDock} picks Pin or Unpin. */
        HOME,
        /**
         * An app of the Dock's Frequent apps item; {@link Inputs#pinnedToDock} picks Pin or Unpin (a
         * Dock without the pinned apps lists them too).
         */
        FREQUENT,
        /**
         * An app held on the Trmx bar: the card is the bar's own, with Remove from dock and Edit
         * dock where the drawer's has Pin, Add to Home, Move to category, Add to folder and Hide.
         */
        BAR
    }

    /** What the host knows about the app; every flag defaults to "not offered". */
    public static final class Inputs {
        @NonNull public Source source = Source.UNPINNED;
        /** Shortcut-like actions the app offers, the launcher entries' own first. */
        public int shortcutCount;
        public boolean badged;
        /** False for a Linux app or a launcher entry: no Android package to ask about. */
        public boolean androidPackage;
        public boolean hasWidgets;
        public boolean canAddToHome;
        public boolean customIcon;
        /** For {@link Source#HOME}: the app is also on the dock, so the row is Unpin. */
        public boolean pinnedToDock;
        /** The icon was pressed on the dock itself (not the drawer, Home or a folder's popup). */
        public boolean onDock;
        /** The drawer can reassign categories (the host has its picker); see {@link #movesToCategory}. */
        public boolean canMoveToCategory;
        /** The drawer has a folder this app can still join; see {@link #addsToFolder}. */
        public boolean canAddToFolder;
        /** The host can hide this app from the drawer (any app but the launcher's own entries); see {@link #hidesFromDrawer}. */
        public boolean canHide;
        /** Root is active, the app is an Android app and not the launcher itself: the root rows show. */
        public boolean rootActions;
        /** The app is frozen (disabled); the root group offers Unfreeze instead of Freeze. */
        public boolean appDisabled;
    }

    private AppMenuPlan() {
    }

    /** How many shortcut rows the card lists for {@code count} shortcuts. */
    public static int visibleShortcutCount(int count) {
        if (count <= MAX_SHORTCUT_ROWS) return Math.max(0, count);
        // Past the cap the card shows the cap and then the More row.
        return MAX_SHORTCUT_ROWS;
    }

    /**
     * Whether Move to category shows: the drawer can take the answer, and the app is an Android
     * app in the drawer or on Home (a dock icon's menu is the dock's, and a dock folder's member
     * is not sorted by category).
     */
    public static boolean movesToCategory(@NonNull Inputs in) {
        return in.canMoveToCategory && in.androidPackage && !in.onDock
            && in.source != Source.FOLDER_MEMBER && in.source != Source.BAR && in.source != Source.FREQUENT;
    }

    /** Whether Add to folder shows: from the drawer, on an app that is not in a folder or on Home. */
    public static boolean addsToFolder(@NonNull Inputs in) {
        return in.canAddToFolder && !in.onDock
            && (in.source == Source.UNPINNED || in.source == Source.PINNED);
    }

    /**
     * Whether Hide shows: any app pressed in the drawer (its grid, search results or category
     * tiles). Never on the dock, the bar, Home or in a dock folder, where the app is a pin rather
     * than a drawer entry.
     */
    public static boolean hidesFromDrawer(@NonNull Inputs in) {
        return in.canHide && !in.onDock
            && (in.source == Source.UNPINNED || in.source == Source.PINNED);
    }

    /** The groups, top to bottom; never an empty group. */
    @NonNull
    public static List<List<Row>> groups(@NonNull Inputs in) {
        List<List<Row>> groups = new ArrayList<>(3);
        if (in.badged) groups.add(Collections.singletonList(Row.NOTIFICATIONS));

        int visible = visibleShortcutCount(in.shortcutCount);
        if (visible > 0) {
            List<Row> shortcuts = new ArrayList<>(visible + 1);
            for (int i = 0; i < visible; i++) shortcuts.add(Row.SHORTCUT);
            if (visible < in.shortcutCount) shortcuts.add(Row.MORE_SHORTCUTS);
            groups.add(shortcuts);
        }

        if (movesToCategory(in)) groups.add(Collections.singletonList(Row.MOVE_TO_CATEGORY));

        List<Row> actions = new ArrayList<>(8);
        if (in.androidPackage && in.hasWidgets) actions.add(Row.WIDGETS);
        if (in.androidPackage) actions.add(Row.APP_INFO);
        if (in.canAddToHome && in.source != Source.FOLDER_MEMBER && in.source != Source.HOME
            && in.source != Source.BAR) {
            actions.add(Row.ADD_TO_HOME);
        }
        if (addsToFolder(in)) actions.add(Row.ADD_TO_FOLDER);
        switch (in.source) {
            case FOLDER_MEMBER:
                actions.add(Row.MOVE_TO_DOCK);
                actions.add(Row.REMOVE_FROM_FOLDER);
                break;
            case PINNED:
                actions.add(Row.UNPIN);
                break;
            case BAR:
                actions.add(Row.REMOVE_FROM_DOCK);
                break;
            case HOME:
            case FREQUENT:
                actions.add(in.pinnedToDock ? Row.UNPIN : Row.PIN);
                break;
            default:
                actions.add(Row.PIN);
                break;
        }
        actions.add(Row.CHANGE_ICON);
        if (in.customIcon) actions.add(Row.RESET_ICON);
        if (in.source == Source.HOME) actions.add(Row.REMOVE_FROM_HOME);
        if (in.androidPackage) actions.add(Row.UNINSTALL);
        if (hidesFromDrawer(in)) actions.add(Row.HIDE);
        if (in.source == Source.FREQUENT) actions.add(Row.HIDE_FROM_FREQUENT);
        groups.add(actions);
        if (in.rootActions) {
            List<Row> root = new ArrayList<>(3);
            root.add(Row.FORCE_STOP);
            root.add(Row.CLEAR_CACHE);
            root.add(in.appDisabled ? Row.UNFREEZE : Row.FREEZE);
            groups.add(root);
        }
        if (in.onDock) groups.add(Collections.singletonList(Row.EDIT_DOCK));
        return groups;
    }
}
