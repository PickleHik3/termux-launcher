package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * One layout as {@code terl.conf} text, for the editor's "Copy as terl.conf": the buttons the layout
 * uses first, then the layout's own lines, each as {@code id = value}, then {@code default} for the
 * rows it lacks and for the page after each row's last, so the text pasted onto any Dock gives
 * exactly this layout. Pure.
 */
public final class DockLayoutExport {

    /** Rows a fresh Dock can hold at most, as far as an export clears the ones the layout lacks. */
    private static final int SURPLUS_ROWS = DockLimits.MOST_ROWS;
    private static final String DEFAULT = "default";
    /** The highest row or page number a settings line can name. */
    public static final int MOST_LINE_NUMBER = 999;

    private DockLayoutExport() {}

    /**
     * The lines of {@code kind} in {@code layouts}, newline separated, without a trailing newline.
     * A Linux apps that follows Terminal is the one line {@code bar.linux_apps = follow}.
     */
    @NonNull
    public static String lines(@NonNull DockLayouts layouts, @NonNull DockLayoutKind kind) {
        Map<String, String> all = DockLayoutText.format(layouts, DockNames.INSTANCE);
        StringBuilder text = new StringBuilder();
        Set<String> used = new LinkedHashSet<>();
        DockLayout layout = layouts.of(kind);
        boolean linked = kind == DockLayoutKind.LINUX_APPS && layouts.isLinked();
        if (!linked) {
            for (DockRow row : layout.rows()) {
                for (java.util.List<DockItem> page : row.pages()) {
                    for (DockItem item : page) {
                        if (!item.isBlock() && item.button().name() != null) used.add(item.button().name());
                    }
                }
            }
        }
        for (String name : used) append(text, "bar.button." + name, all.get("bar.button." + name));
        String prefix = "bar." + kind.id();
        // A file is a patch applied line by line to the reader's own Dock: the rows this layout
        // lacks are removed, highest first.
        if (all.containsKey(prefix)) append(text, prefix, all.get(prefix));
        for (Map.Entry<String, String> entry : all.entrySet()) {
            String id = entry.getKey();
            if (id.equals(prefix) || !id.startsWith(prefix + ".")) continue;
            append(text, id, entry.getValue());
        }
        if (!linked) {
            // The Dock's own rows: Home's top row has a line of its own, taken away while it is empty.
            java.util.List<DockRow> rows = new java.util.ArrayList<>();
            for (DockRow each : layout.rows()) if (!each.isTop()) rows.add(each);
            if (kind == DockLayoutKind.HOME && !all.containsKey(prefix + ".top")) append(text, prefix + ".top", DEFAULT);
            // A Dock that follows the keyboard takes a reader's steady away.
            if (!layout.steady()) append(text, prefix + ".keyboard", DEFAULT);
            // Reflection and Background on: a reader's switched off goes back on (off writes its own line).
            if (layout.look().reflection()) append(text, prefix + ".reflection", DEFAULT);
            if (layout.look().outline()) append(text, prefix + ".outline", DEFAULT);
            // The usual Frequent apps: a reader's own choice goes back to it.
            if (layout.frequent() == null) append(text, prefix + ".frequent", DEFAULT);
            // The page after each row's last goes, and with it every later page the reader's row has.
            for (int row = 0; row < rows.size(); row++) {
                int next = rows.get(row).pages().size() + 1;
                // A row already at the highest page a line can name has no page after it to take away.
                if (next <= MOST_LINE_NUMBER) append(text, prefix + ".row." + (row + 1) + ".page." + next, DEFAULT);
            }
            for (int row = SURPLUS_ROWS; row > rows.size(); row--) {
                append(text, prefix + ".row." + row, DEFAULT);
            }
        }
        return text.toString();
    }

    private static void append(@NonNull StringBuilder text, @NonNull String id, String value) {
        if (value == null) return;
        if (text.length() > 0) text.append('\n');
        text.append(id).append(" = ").append(value);
    }
}
