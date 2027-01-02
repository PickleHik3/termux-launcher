package com.termux.app.controlbar.dock.edit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockCatalogue;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.shared.termux.tools.ToolAliases;

import java.util.ArrayList;
import java.util.List;

/**
 * The Layout tab's table as data: what each entry adds, section by section. Pure data: an entry
 * has a stable {@link Entry#id} and the button or block it adds, and the screen maps ids to its
 * strings.
 */
public final class DockPickerCatalogue {

    /**
     * The widgets in the order the sheet shows them: the apps, what plays and the windows, then the clock
     * and the readings.
     * Text size is not among them: the Switch text size button does it. A placed one stays.
     */
    static final List<DockBlock> WIDGETS = java.util.Collections.unmodifiableList(java.util.Arrays.asList(
        DockBlock.PINNED_APPS, DockBlock.FREQUENT_APPS, DockBlock.MEDIA, DockBlock.PLACE, DockBlock.MARKS,
        DockBlock.CLOCK, DockBlock.BATTERY, DockBlock.CPU, DockBlock.MEMORY, DockBlock.WEATHER,
        DockBlock.NOTIFICATIONS, DockBlock.ASSISTANT, DockBlock.GPU, DockBlock.AZ, DockBlock.MODEL));

    /** What the sheet offers first on Home's Dock, and on a Workspace's: an entry's {@link Entry#id} each. */
    private static final List<String> SUGGESTED_HOME = java.util.Collections.unmodifiableList(java.util.Arrays.asList(
        "block:frequent", "block:media", "block:clock", "block:battery", "block:notifications", "action:app.launch",
        "action:drawer", "action:search", "block:" + DockBlock.ASSISTANT.id(), "action:wall.terminal", "action:wall.display",
        "action:app.open_settings", "action:overview.toggle"));
    private static final List<String> SUGGESTED_WORKSPACE = java.util.Collections.unmodifiableList(java.util.Arrays.asList(
        "block:frequent", "block:media", "block:clock", "block:battery", "block:notifications", "key:esc", "key:tab", "mod:ctrl", "action:clipboard.paste",
        "action:pane.split", "block:" + DockBlock.ASSISTANT.id(), "action:clipboard.copy_selected", "action:voice.dictate", "action:pane.fullscreen",
        "action:terminal.search_scrollback", "key:left", "key:right"));

    private static final List<String> SUGGESTED_ASSISTANT = java.util.Collections.unmodifiableList(java.util.Arrays.asList(
        "block:" + DockBlock.MODEL.id(), "action:assistant.chats", "action:assistant.share_terminal", "action:assistant.new_chat", "action:search",
        "block:apps", "block:marks", "action:voice.dictate", "action:keyboard", "block:clock", "block:battery",
        "action:wall.widgets", "action:wall.terminal"));

    /** The entries the sheet offers first for the layout of {@code kind}: those {@code editing} does not hold yet. */
    @NonNull
    public static List<String> suggested(@Nullable DockLayout editing, @NonNull DockLayoutKind kind) {
        List<String> out = new ArrayList<>(kind == DockLayoutKind.HOME ? SUGGESTED_HOME
            : kind == DockLayoutKind.ASSISTANT ? SUGGESTED_ASSISTANT : SUGGESTED_WORKSPACE);
        if (editing == null) return out;
        for (DockRow row : editing.rows()) {
            if (row.frequentPage()) out.remove("block:" + DockBlock.FREQUENT_APPS.id());
            for (List<DockItem> page : row.pages()) {
                for (DockItem item : page) {
                    if (item.isBlock()) {
                        out.remove("block:" + item.block().id());
                        continue;
                    }
                    DockAct tap = item.button().tap();
                    switch (tap.kind()) {
                        case ACTION:
                            out.remove("action:" + ToolAliases.canonical(tap.value()));
                            break;
                        case KEY:
                            out.remove("key:" + tap.value());
                            break;
                        case MODIFIER:
                            out.remove("mod:" + tap.value());
                            break;
                        default:
                            break;
                    }
                }
            }
        }
        return out;
    }

    /** The sheet's groups, in the order they are shown. */
    public enum Group {
        KEYS, MODIFIERS, ACTIONS, BLOCKS, CUSTOM
    }

    /** Id of the entry that opens the Macro form (a key sequence). */
    public static final String FORM_MACRO = DockCatalogue.MACRO;
    public static final String FORM_TEXT = DockCatalogue.TEXT;

    /** One thing the sheet offers. Exactly one of {@link #button} and {@link #block} is set, or neither for a form. */
    public static final class Entry {
        @NonNull public final Group group;
        /** Stable, like {@code key:esc}, {@code mod:ctrl}, {@code action:keyboard}, {@code block:apps}, {@code form:macro}. */
        @NonNull public final String id;
        @Nullable public final DockButton button;
        @Nullable public final DockBlock block;
        /** The table's section it stands in; null for a block (Status and widgets). */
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
            return button == null && block == null;
        }

        @Override
        public String toString() {
            return "Entry{" + id + "}";
        }
    }

    private DockPickerCatalogue() {}

    /**
     * Whether {@code block} is offered for adding into {@code editing} of {@code kind}: each only
     * while the layout holds none of it, and the model on the Assistant's Dock alone.
     */
    static boolean addable(@Nullable DockLayout editing, @NonNull DockLayoutKind kind,
                                   @NonNull DockBlock block) {
        if (block == DockBlock.MODEL && kind != DockLayoutKind.ASSISTANT) return false;
        return editing == null || !placed(editing, block);
    }

    /**
     * The Layout tab's table for the layout of {@code kind}: the blocks the Dock can hold (placed ones too: the table dims them), then
     * every button of {@link DockCatalogue}, section by section. A number button offers the next
     * number {@code editing} does not hold yet.
     */
    @NonNull
    public static List<Entry> table(@Nullable DockLayout editing, @NonNull DockLayoutKind kind) {
        List<Entry> out = new ArrayList<>();
        for (DockBlock block : WIDGETS) {
            if (addable(null, kind, block)) {
                out.add(new Entry(Group.BLOCKS, "block:" + block.id(), null, block));
            }
        }
        for (DockCatalogue.Button button : DockCatalogue.buttons()) {
            String action = button.action();
            // The Assistant's widget took its place: a Dock may still hold one, and none is offered.
            if (com.termux.app.controlbar.dock.DockLayoutText.ASSISTANT_ACTION.equals(action)) continue;
            if (button.value == DockCatalogue.Value.APP || DockCatalogue.MACRO.equals(button.id)
                || DockCatalogue.TEXT.equals(button.id)) {
                out.add(new Entry(Group.CUSTOM, button.id, null, null, button.section));
            } else if (button.value == DockCatalogue.Value.NUMBER && action != null) {
                String numbered = action + nextFree(editing, action);
                out.add(new Entry(Group.ACTIONS, "action:" + numbered, DockButton.of(DockAct.action(numbered)), null,
                    button.section));
            } else if (button.defaultValue() != null) {
                // Placed carrying its default value; its card opens to pick another.
                String carried = button.carrying(button.defaultValue());
                out.add(new Entry(Group.ACTIONS, "action:" + carried, DockButton.of(DockAct.action(carried)), null,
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

    /** Whether {@code layout} holds {@code block} on any row: a block stands once in a Dock. */
    public static boolean placed(@NonNull DockLayout layout, @NonNull DockBlock block) {
        for (DockRow row : layout.rows()) if (placed(row, block)) return true;
        return false;
    }

    /** Whether {@code row} shows {@code block}: the frequent apps as the last page of its Apps item too. */
    static boolean placed(@NonNull DockRow row, @NonNull DockBlock block) {
        return row.holds(block) || block == DockBlock.FREQUENT_APPS && row.frequentPage();
    }
}
