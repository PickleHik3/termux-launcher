package com.termux.app.controlbar.dock.edit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.StatusPlacement;
import com.termux.app.controlbar.StatusRow;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockNames;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.launcherctl.LauncherToolRegistry;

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
        KEYS, MODIFIERS, ACTIONS, BLOCKS, CUSTOM
    }

    /** Id of the entry that opens the Text form. */
    public static final String FORM_TEXT = "form:text";
    /** Id of the entry that opens the App form. */
    public static final String FORM_APP = "form:app";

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

        private Entry(@NonNull Group group, @NonNull String id, @Nullable DockButton button,
                      @Nullable DockBlock block) {
            this.group = group;
            this.id = id;
            this.button = button;
            this.block = block;
        }

        /** Whether picking it opens a form instead of adding at once. */
        public boolean opensForm() {
            return button == null && block == null;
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
                if (LauncherToolRegistry.isPaletteOnly(action)) continue;
                // A tool the table in force retires is not offered, as in the palette and Settings.
                if (LauncherToolRegistry.retiredNow(action)) continue;
                String id = "action:" + action;
                boolean seen = false;
                for (Entry e : out) if (e.id.equals(id)) { seen = true; break; }
                if (!seen) out.add(new Entry(Group.ACTIONS, id, DockButton.of(DockAct.action(action)), null));
            }
        }
        for (DockBlock block : DockBlock.values()) {
            if (editing != null && placed(editing, block)) continue;
            if (!StatusRow.offered(kind, block, statusPlace)) continue;
            out.add(new Entry(Group.BLOCKS, "block:" + block.id(), null, block));
        }
        out.add(new Entry(Group.CUSTOM, FORM_TEXT, null, null));
        out.add(new Entry(Group.CUSTOM, FORM_APP, null, null));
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

    private static boolean placed(@NonNull DockLayout layout, @NonNull DockBlock block) {
        for (DockRow row : layout.rows()) if (row.holds(block)) return true;
        return false;
    }
}
