package com.termux.shared.termux.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The one table of retired action ids and the ids that replaced them
 * (project-docs/active/action-set-2026-12-08.md). A stored binding, extra key, Dock button or
 * script naming an old id runs, draws and reads as the new one. Every place that takes an id
 * from storage or from a caller asks {@link #canonical} first; nothing else knows an old id.
 *
 * <p>An id cut with no successor is not here: it resolves to nothing, as an unknown id does.
 */
public final class ToolAliases {

    private ToolAliases() {}

    /** {@code pane.go.N} was {@code window.go.N}; {@code pane.send.N} was {@code window.send.N}. */
    private static final String OLD_GO_PREFIX = "window.go.";
    private static final String NEW_GO_PREFIX = "pane.go.";
    private static final String OLD_SEND_PREFIX = "window.send.";
    private static final String NEW_SEND_PREFIX = "pane.send.";

    private static final Map<String, String> TABLE = build();

    /**
     * The retired tools that took a direction, and the argument that named it: each direction
     * now has its own action ({@link #canonical(String, String)}).
     */
    private static final Map<String, String> DIRECTIONAL = directional();

    private static Map<String, String> directional() {
        Map<String, String> table = new LinkedHashMap<>();
        table.put("pane.focus_direction", "direction");
        table.put("pane.move_to_edge", "edge");
        table.put("pane.resize", "direction");
        return Collections.unmodifiableMap(table);
    }

    private static Map<String, String> build() {
        Map<String, String> table = new LinkedHashMap<>();
        // Workspace.
        table.put("workspace.layout.toggle", "workspace.auto_tile");
        table.put("session.next", "workspace.next");
        table.put("session.previous", "workspace.previous");
        table.put("session.browser", "overview.toggle");
        table.put("session.panel", "overview.toggle");
        table.put("app.open_drawer", "overview.toggle");
        table.put("workspace.picker", "overview.toggle");
        table.put("workspace.save_prompt", "overview.toggle");
        // Window.
        table.put("window.new_bay", "window.new");
        table.put("window.new_left", "window.new");
        // Pane.
        table.put("session.new", "pane.new");
        table.put("window.split", "pane.split");
        table.put("pane.split_vertical", "pane.split");
        table.put("pane.split_horizontal", "pane.split");
        table.put("window.split_other", "pane.split_other");
        table.put("pane.kill_focused", "pane.close_focused");
        table.put("window.close", "pane.close_focused");
        table.put("window.focus_up", "pane.focus_up");
        table.put("window.focus_down", "pane.focus_down");
        table.put("window.focus_first", "pane.focus_first");
        table.put("window.focus_last", "pane.focus_last");
        table.put("window.move_left", "pane.move_left");
        table.put("window.move_right", "pane.move_right");
        table.put("window.move_up", "pane.move_up");
        table.put("window.move_down", "pane.move_down");
        table.put("window.wider", "pane.width_increase");
        table.put("window.narrower", "pane.width_decrease");
        table.put("window.taller", "pane.height_increase");
        table.put("window.shorter", "pane.height_decrease");
        table.put("window.width_next", "pane.size_next");
        table.put("window.width_previous", "pane.size_previous");
        table.put("window.full_width", "pane.maximise");
        table.put("window.fullscreen", "pane.fullscreen");
        table.put("window.float", "pane.float");
        table.put("pane.toggle_float", "pane.float");
        table.put("window.pin", "pane.pin");
        table.put("window.pop_out", "pane.pop_out");
        table.put("window.tab", "pane.tab");
        // The surface editor was once listed as the glass lab.
        table.put("appearance.glass_lab", "appearance.surface_editor");
        return Collections.unmodifiableMap(table);
    }

    /** The id {@code name} is now: its successor when it is a retired id, else itself. Null stays null. */
    @Nullable
    public static String canonical(@Nullable String name) {
        if (name == null) return null;
        String successor = TABLE.get(name);
        if (successor != null) return successor;
        if (name.startsWith(OLD_GO_PREFIX)) return NEW_GO_PREFIX + name.substring(OLD_GO_PREFIX.length());
        if (name.startsWith(OLD_SEND_PREFIX)) return NEW_SEND_PREFIX + name.substring(OLD_SEND_PREFIX.length());
        return name;
    }

    /**
     * The argument a retired directional tool took its direction from ({@code direction} or
     * {@code edge}), or null when {@code name} is not one.
     */
    @Nullable
    public static String directionArgument(@Nullable String name) {
        return name == null ? null : DIRECTIONAL.get(name);
    }

    /**
     * The id {@code name} is now, given the direction a retired directional tool was called with:
     * {@code pane.focus_direction} + left is {@code pane.focus_left}, {@code pane.move_to_edge}
     * + up is {@code pane.move_up}, and {@code pane.resize} (grow toward a side) is
     * {@code pane.width_increase} or {@code pane.height_increase}. Any other name, or a
     * direction that is none of the four, reads as {@link #canonical(String)} does.
     */
    @Nullable
    public static String canonical(@Nullable String name, @Nullable String direction) {
        if (name == null || direction == null || !DIRECTIONAL.containsKey(name)) return canonical(name);
        direction = direction.toLowerCase(java.util.Locale.ROOT);
        switch (direction) {
            case "left": case "right": case "up": case "down": break;
            default: return canonical(name);
        }
        switch (name) {
            case "pane.focus_direction": return "pane.focus_" + direction;
            case "pane.move_to_edge": return "pane.move_" + direction;
            default:
                return "left".equals(direction) || "right".equals(direction)
                    ? "pane.width_increase" : "pane.height_increase";
        }
    }

    /**
     * A key spec ({@code tool:<id>} or {@code tool:<id>:<arguments>}) with its id made canonical;
     * any other spec, a plain key's name, comes back as it was.
     */
    @Nullable
    public static String canonicalSpec(@Nullable String spec) {
        if (spec == null || !spec.startsWith("tool:")) return spec;
        int end = spec.indexOf(':', 5);
        String id = end < 0 ? spec.substring(5) : spec.substring(5, end);
        String argument = directionArgument(id);
        if (argument != null && end >= 0) {
            // tool:pane.focus_direction:direction=left (or :left, as the picker wrote it) ->
            // tool:pane.focus_left; the direction was its only argument, so nothing else rides along.
            for (String pair : spec.substring(end + 1).split(",")) {
                int equals = pair.indexOf('=');
                String direction = equals < 0 ? pair.trim()
                    : argument.equals(pair.substring(0, equals).trim()) ? pair.substring(equals + 1).trim() : null;
                if (direction == null) continue;
                String now = canonical(id, direction);
                if (!now.equals(id)) return "tool:" + now;
            }
        }
        String now = canonical(id);
        if (now.equals(id)) return spec;
        return "tool:" + now + (end < 0 ? "" : spec.substring(end));
    }

    /**
     * Whether {@code name} is one of the classic wall's orientation splits ({@code pane.split_vertical},
     * {@code pane.split_horizontal}). A bindings file written for the classic wall bound them to
     * Ctrl+Alt+V and H; under Trmx's table those lines give way to its own keys (Float on V)
     * rather than splitting there, while everywhere else they run as {@code pane.split}.
     */
    public static boolean isClassicSplit(@Nullable String name) {
        return "pane.split_vertical".equals(name) || "pane.split_horizontal".equals(name);
    }

    /** Whether {@code name} is a retired id: one that resolves to another, or a directional tool. */
    public static boolean isRetired(@Nullable String name) {
        return name != null && (!name.equals(canonical(name)) || DIRECTIONAL.containsKey(name));
    }

    /** The table of retired ids and their successors, for tests and docs. */
    @NonNull
    public static Map<String, String> table() {
        return TABLE;
    }
}
