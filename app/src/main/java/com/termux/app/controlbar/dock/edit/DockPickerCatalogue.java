package com.termux.app.controlbar.dock.edit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.StatusPlacement;
import com.termux.app.controlbar.StatusRow;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockCatalogue;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockNames;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.launcherctl.LauncherToolRegistry;
import com.termux.shared.termux.tools.ToolAliases;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The data of the "Add button" sheet: its groups in order and what each entry adds. Pure data: an
 * entry has a stable {@link Entry#id} and the button or block it adds, and the screen maps ids to
 * its strings.
 */
public final class DockPickerCatalogue {

    /** The sheet's groups, in the order they are shown. */
    public enum Group {
        /** Quick add's first list: the few things most Docks are made of, and the doors to the rest. */
        QUICK, KEYS, MODIFIERS, ACTIONS, BLOCKS, CUSTOM
    }

    /**
     * Quick add's pages (spec "Quick add"): the short first list, Extra keys (keys, modifiers and
     * actions) and Custom (Text or App shortcut). The hold menu and the Add sheet's Dock part show the
     * same pages.
     */
    public enum Page {
        TOP, KEYS, CUSTOM
    }

    /** Id of the Extra keys entry: it turns the list to {@link Page#KEYS}. */
    public static final String PAGE_KEYS = "page:keys";
    /** Id of the Custom entry: it turns the list to {@link Page#CUSTOM}. */
    public static final String PAGE_CUSTOM = "page:custom";
    /** Id of the entry that opens the Macro form (a key sequence). */
    public static final String FORM_MACRO = "form:macro";

    /** Id of the entry that opens the Text form. */
    public static final String FORM_TEXT = "form:text";
    /** Id of the entry that opens the App form. */
    public static final String FORM_APP = "form:app";

    /** The App drawer and Search actions, which quick add's short list offers by name. */
    private static final String DRAWER = "drawer";
    private static final String SEARCH = "search";

    /** The common terminal keys, in the order the sheet lists them. */
    private static final List<String> KEYS = Collections.unmodifiableList(Arrays.asList(
        "esc", "tab", "up", "down", "left", "right", "home", "end", "pgup", "pgdn", "enter", "bksp", "del", "ins",
        "f1", "f2", "f3", "f4", "f5", "f6", "f7", "f8", "f9", "f10", "f11", "f12",
        "/", "-", "|", "~"));

    /** One thing the sheet offers. Exactly one of {@link #button} and {@link #block} is set, or neither for a form. */
    public static final class Entry {
        @NonNull public final Group group;
        /** Stable, like {@code key:esc}, {@code mod:ctrl}, {@code action:keyboard}, {@code block:apps}, {@code form:text}. */
        @NonNull public final String id;
        @Nullable public final DockButton button;
        @Nullable public final DockBlock block;
        /** The table's section it stands in; null for a block (Items) and for an entry of the older lists. */
        @Nullable public final DockCatalogue.Section section;

        private Entry(@NonNull Group group, @NonNull String id, @Nullable DockButton button,
                      @Nullable DockBlock block) {
            this(group, id, button, block, null);
        }

        private Entry(@NonNull Group group, @NonNull String id, @Nullable DockButton button,
                      @Nullable DockBlock block, @Nullable DockCatalogue.Section section) {
            this.group = group;
            this.id = id;
            this.button = button;
            this.block = block;
            this.section = section;
        }

        /** Whether picking it opens a form instead of adding at once. */
        public boolean opensForm() {
            return button == null && block == null && opens() == null;
        }

        /** The page picking it turns the list to, or null when it adds or opens a form. */
        @Nullable
        public Page opens() {
            if (PAGE_KEYS.equals(id)) return Page.KEYS;
            if (PAGE_CUSTOM.equals(id)) return Page.CUSTOM;
            return null;
        }

        /** The quick add page it stands on: Keys, Modifiers and Actions on Extra keys, Text and App on Custom. */
        @NonNull
        public Page page() {
            switch (group) {
                case KEYS:
                case MODIFIERS:
                case ACTIONS:
                    return Page.KEYS;
                case CUSTOM:
                    return Page.CUSTOM;
                default:
                    return Page.TOP;
            }
        }

        @Override
        public String toString() {
            return "Entry{" + id + "}";
        }
    }

    private DockPickerCatalogue() {}

    /**
     * The entries for adding into {@code editing}: every group in order; Blocks holds the blocks
     * not placed anywhere in that layout, so one removed earlier can be added back.
     */
    @NonNull
    public static List<Entry> entries(@Nullable DockLayout editing) {
        return entries(editing, Collections.<String>emptyList());
    }

    /**
     * As {@link #entries(DockLayout)}, and every id in {@code launcherActions} (the action ids the
     * launcher knows) that is not already offered as a Dock tool is an Actions entry too. The root
     * restarts are never offered; a button can still be bound to one by hand in the config.
     */
    @NonNull
    public static List<Entry> entries(@Nullable DockLayout editing, @Nullable List<String> launcherActions) {
        return entries(editing, launcherActions, DockLayoutKind.HOME, StatusPlacement.DOCK);
    }

    /**
     * As {@link #entries(DockLayout, List)} for the layout of {@code kind} while status stands in
     * {@code statusPlace}: Home's status blocks (place chip, marks, readings) are offered only when
     * the Dock holds the status row, a Workspace's own place chip always;
     * with it on top they belong to the top bar's own list ({@link StatusRow#topAddable}).
     */
    @NonNull
    public static List<Entry> entries(@Nullable DockLayout editing, @Nullable List<String> launcherActions,
                                      @NonNull DockLayoutKind kind, @Nullable String statusPlace) {
        List<Entry> out = new ArrayList<>();
        for (String key : KEYS) {
            out.add(new Entry(Group.KEYS, "key:" + key, DockButton.of(DockAct.key(key)), null));
        }
        for (String modifier : DockAct.MODIFIERS) {
            out.add(new Entry(Group.MODIFIERS, "mod:" + modifier, DockButton.of(DockAct.modifier(modifier)), null));
        }
        for (String action : DockAct.TOOL_ACTIONS) {
            out.add(new Entry(Group.ACTIONS, "action:" + action, DockButton.of(DockAct.action(action)), null));
        }
        out.add(new Entry(Group.ACTIONS, "key:" + DockNames.PASTE, DockButton.of(DockAct.key(DockNames.PASTE)), null));
        out.add(new Entry(Group.ACTIONS, "key:" + DockNames.SCROLL, DockButton.of(DockAct.key(DockNames.SCROLL)), null));
        out.add(new Entry(Group.ACTIONS, "field", DockButton.of(DockAct.textField()), null));
        if (launcherActions != null) {
            for (String action : launcherActions) {
                if (action == null || DockAct.isToolAction(action) || !DockAct.isWord(action)) continue;
                if (LauncherToolRegistry.isPaletteOnly(action) || ToolAliases.isRetired(action)) continue;
                String id = "action:" + action;
                boolean seen = false;
                for (Entry e : out) if (e.id.equals(id)) { seen = true; break; }
                if (!seen) out.add(new Entry(Group.ACTIONS, id, DockButton.of(DockAct.action(action)), null));
            }
        }
        for (DockBlock block : DockBlock.values()) {
            if (!addable(editing, kind, block, statusPlace)) continue;
            out.add(new Entry(Group.BLOCKS, "block:" + block.id(), null, block));
        }
        out.add(new Entry(Group.CUSTOM, FORM_TEXT, null, null));
        out.add(new Entry(Group.CUSTOM, FORM_APP, null, null));
        return out;
    }

    /**
     * Whether {@code block} is offered for adding into {@code editing} of {@code kind}: not the A-Z
     * strip (an option of the Apps row), Status as one item on Home (its separate pieces never; a
     * Workspace offers its own chip), each only while the layout holds none of it, and status only
     * where the bar holding the row offers it.
     */
    private static boolean addable(@Nullable DockLayout editing, @NonNull DockLayoutKind kind,
                                   @NonNull DockBlock block, @Nullable String statusPlace) {
        if (block == DockBlock.AZ) return false;
        if (kind != DockLayoutKind.HOME && block == DockBlock.STATUS) return false;
        // On Home a loose piece is offered only while the layout holds pieces but no Status (older rows
        // that would not merge), so each can be put back; never beside a Status.
        if (kind == DockLayoutKind.HOME && block.isStatusPiece() && !looseOnly(editing)) return false;
        if (editing != null && placed(editing, block)) return false;
        if (block == DockBlock.STATUS && editing != null) {
            for (DockBlock piece : DockBlock.values()) if (piece.isStatusPiece() && placed(editing, piece)) return false;
        }
        return StatusRow.offered(kind, block, statusPlace);
    }

    /** Whether {@code editing} holds separate status pieces and no Status item. */
    private static boolean looseOnly(@Nullable DockLayout editing) {
        if (editing == null || placed(editing, DockBlock.STATUS)) return false;
        for (DockBlock piece : DockBlock.values()) if (piece.isStatusPiece() && placed(editing, piece)) return true;
        return false;
    }

    /**
     * Quick add's entries for adding into {@code editing} of {@code kind} while status stands in
     * {@code statusPlace}, every page in one list ({@link Entry#page} says where each stands): first
     * the short list (Apps row, App drawer, Search, Status, Extra keys, Macro, Custom; a block only
     * while it can be added), then Extra keys' Keys, Modifiers and Actions, then Custom's Text and
     * App shortcut.
     */
    @NonNull
    public static List<Entry> quick(@Nullable DockLayout editing, @Nullable List<String> launcherActions,
                                    @NonNull DockLayoutKind kind, @Nullable String statusPlace) {
        List<Entry> out = new ArrayList<>();
        if (addable(editing, kind, DockBlock.PINNED_APPS, statusPlace)) {
            out.add(new Entry(Group.QUICK, "block:" + DockBlock.PINNED_APPS.id(), null, DockBlock.PINNED_APPS));
        }
        out.add(new Entry(Group.QUICK, "action:" + DRAWER, DockButton.of(DockAct.action(DRAWER)), null));
        out.add(new Entry(Group.QUICK, "action:" + SEARCH, DockButton.of(DockAct.action(SEARCH)), null));
        DockBlock status = kind == DockLayoutKind.HOME ? DockBlock.STATUS : DockBlock.PLACE;
        if (addable(editing, kind, status, statusPlace)) {
            out.add(new Entry(Group.QUICK, "block:" + status.id(), null, status));
        }
        if (kind == DockLayoutKind.HOME) {
            // Loose pieces an older row could not merge are put back one by one.
            for (DockBlock piece : DockBlock.values()) {
                if (piece.isStatusPiece() && addable(editing, kind, piece, statusPlace)) {
                    out.add(new Entry(Group.QUICK, "block:" + piece.id(), null, piece));
                }
            }
        }
        out.add(new Entry(Group.QUICK, PAGE_KEYS, null, null));
        out.add(new Entry(Group.QUICK, FORM_MACRO, null, null));
        out.add(new Entry(Group.QUICK, PAGE_CUSTOM, null, null));
        for (Entry entry : entries(editing, launcherActions, kind, statusPlace)) {
            if (entry.group == Group.BLOCKS) continue;
            // App drawer and Search stand in the short list; Extra keys does not repeat them.
            if (entry.group == Group.ACTIONS && entry.button != null
                && (DRAWER.equals(entry.button.tap().value()) || SEARCH.equals(entry.button.tap().value()))) {
                continue;
            }
            out.add(entry);
        }
        return out;
    }

    /**
     * The Layout tab's table for the layout of {@code kind} while status stands in
     * {@code statusPlace}: the blocks the Dock can hold (placed ones too: the table dims them), then
     * every button of {@link DockCatalogue}, section by section. A number button offers the next
     * number {@code editing} does not hold yet.
     */
    @NonNull
    public static List<Entry> table(@Nullable DockLayout editing, @NonNull DockLayoutKind kind,
                                    @Nullable String statusPlace) {
        List<Entry> out = new ArrayList<>();
        for (DockBlock block : DockBlock.values()) {
            if (addable(null, kind, block, statusPlace)) {
                out.add(new Entry(Group.BLOCKS, "block:" + block.id(), null, block));
            }
        }
        for (DockCatalogue.Button button : DockCatalogue.buttons()) {
            String action = button.action();
            if (button.value == DockCatalogue.Value.APP || DockCatalogue.MACRO.equals(button.id)) {
                out.add(new Entry(Group.CUSTOM, button.id, null, null, button.section));
            } else if (button.value == DockCatalogue.Value.NUMBER && action != null) {
                String numbered = action + nextFree(editing, action);
                out.add(new Entry(Group.ACTIONS, "action:" + numbered, DockButton.of(DockAct.action(numbered)), null,
                    button.section));
            } else if (action != null) {
                out.add(new Entry(Group.ACTIONS, button.id, DockButton.of(DockAct.action(action)), null,
                    button.section));
            } else if (button.id.startsWith("key:")) {
                out.add(new Entry(Group.KEYS, button.id, DockButton.of(DockAct.key(button.id.substring(4))), null,
                    button.section));
            } else if (button.id.startsWith("mod:")) {
                out.add(new Entry(Group.MODIFIERS, button.id,
                    DockButton.of(DockAct.modifier(button.id.substring(4))), null, button.section));
            } else if (DockCatalogue.FIELD.equals(button.id)) {
                out.add(new Entry(Group.ACTIONS, button.id, DockButton.of(DockAct.textField()), null, button.section));
            }
        }
        return out;
    }

    /**
     * The least number from 1 that no button of {@code layout} carries for the number action
     * {@code prefix} ({@code pane.go.}), on a tap or a swipe up; the greatest when every one is taken.
     */
    public static int nextFree(@Nullable DockLayout layout, @NonNull String prefix) {
        boolean[] taken = new boolean[DockCatalogue.MAX_NUMBER + 1];
        if (layout != null) {
            for (DockRow row : layout.rows()) {
                for (List<DockItem> page : row.pages()) {
                    for (DockItem item : page) {
                        if (item.isBlock()) continue;
                        for (DockAct act : new DockAct[] {item.button().tap(), item.button().up()}) {
                            if (act == null || act.kind() != DockAct.Kind.ACTION) continue;
                            String value = ToolAliases.canonical(act.value());
                            int number = value.startsWith(prefix) ? DockCatalogue.numberOf(value) : -1;
                            if (number > 0) taken[number] = true;
                        }
                    }
                }
            }
        }
        for (int n = 1; n <= DockCatalogue.MAX_NUMBER; n++) if (!taken[n]) return n;
        return DockCatalogue.MAX_NUMBER;
    }

    /** The entries of {@code all} standing on {@code page}, in order. */
    @NonNull
    public static List<Entry> onPage(@NonNull List<Entry> all, @NonNull Page page) {
        List<Entry> out = new ArrayList<>();
        for (Entry entry : all) if (entry.page() == page) out.add(entry);
        return out;
    }

    /**
     * The status bar's own Add list while status stands on top: one entry per status block its bar
     * does not draw yet ({@link StatusRow#topAddable}), as {@link Group#BLOCKS} entries with the same
     * ids. {@code home} is Home's layout; no UI shows it yet.
     */
    @NonNull
    public static List<Entry> statusBarEntries(@Nullable DockLayout home) {
        List<Entry> out = new ArrayList<>();
        for (DockBlock block : StatusRow.topAddable(home)) {
            out.add(new Entry(Group.BLOCKS, "block:" + block.id(), null, block));
        }
        return out;
    }

    /** Whether {@code layout} holds {@code block} on any row: a block stands once in a Dock. */
    public static boolean placed(@NonNull DockLayout layout, @NonNull DockBlock block) {
        for (DockRow row : layout.rows()) if (row.holds(block)) return true;
        return false;
    }
}
