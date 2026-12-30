package com.termux.app.assistant.phone;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The screen of the app in front as {@code ScreenDriver} read it, and the words it is told to a model in: a line for
 * each thing to press, fill or read, the rest left out.
 */
public final class PhoneScreen {
    private static final int LINES_MOST = 160, LINE_MOST = 220;

    /** One element. What is inside something that can be pressed belongs to that. */
    public static final class Node {
        final int number;
        @NonNull final String type;
        /** The app's own name for it, which is the same in every language; "" for none. */
        @NonNull final String id;
        @NonNull final String text;
        @NonNull final String says;
        @NonNull final String hint;
        @NonNull final String state;
        @NonNull private final String is;
        final int left, top, right, bottom;
        /** The one it is part of that can be pressed; -1 for none. */
        final int in;
        /** The number of its window, the topmost first. */
        private final int window;

        private Node(int number, @NonNull JSONObject from) throws JSONException {
            this.number = number;
            type = from.optString("type");
            id = from.optString("id");
            text = clean(from.optString("text"));
            says = clean(from.optString("says"));
            hint = clean(from.optString("hint"));
            state = clean(from.optString("state"));
            is = from.optString("is");
            in = from.optInt("in", -1);
            window = from.optInt("window");
            JSONArray at = from.getJSONArray("at");
            left = at.getInt(0);
            top = at.getInt(1);
            right = at.getInt(2);
            bottom = at.getInt(3);
        }

        private boolean is(char what) {
            return is.indexOf(what) >= 0;
        }

        boolean pressed() { return is('c'); }
        boolean field() { return is('e'); }
        boolean password() { return is('p'); }
        boolean scrolls() { return is('s'); }
        boolean switches() { return is('x') || is('X'); }
        boolean on() { return is('X'); }
        boolean selected() { return is('S'); }
        boolean focused() { return is('f'); }
        boolean off() { return is('d'); }
        boolean slides() { return type.contains("SeekBar") || type.contains("Slider"); }

        boolean covers(int x, int y) {
            return x >= left && x < right && y >= top && y < bottom;
        }

        private long size() {
            return (long) (right - left) * (bottom - top);
        }
    }

    /** The app in front, by its package; "" when Android did not say. */
    @NonNull final String app;
    @NonNull final String title;
    final int look;
    /** Whether the user sees the Stop button now. */
    final boolean stop;
    /** Whether something of Android's lies over it, as a notification does for some seconds. */
    final boolean covered;
    @NonNull final List<Node> nodes;
    private final Map<Integer, List<Node>> inside = new HashMap<>();

    PhoneScreen(@NonNull JSONObject from) throws JSONException {
        app = from.optString("app");
        title = clean(from.optString("title"));
        look = from.optInt("look");
        stop = from.optBoolean("stop");
        covered = from.optBoolean("covered");
        List<Node> read = new ArrayList<>();
        JSONArray list = from.optJSONArray("nodes");
        for (int i = 0; list != null && i < list.length(); i++) read.add(new Node(i, list.getJSONObject(i)));
        nodes = read;
        for (Node node : nodes) if (node.in >= 0) inside.computeIfAbsent(node.in, in -> new ArrayList<>()).add(node);
    }

    /** One line, without what only moves the text about: it is shown to the user and to the model. */
    @NonNull
    private static String clean(@NonNull String text) {
        return text.replaceAll("[\\p{Cntrl}\\u200b-\\u200f\\u202a-\\u202e\\u2060-\\u2069\\ufeff]+", " ").replaceAll("\\s+", " ").trim();
    }

    @Nullable
    Node node(int number) {
        return number >= 0 && number < nodes.size() ? nodes.get(number) : null;
    }

    /** What stands at a point of the screen in the topmost window there, the smallest that can be pressed or says something. */
    @Nullable
    Node at(int x, int y) {
        int window = Integer.MAX_VALUE;
        for (Node node : nodes) if (node.covers(x, y)) window = Math.min(window, node.window);
        Node best = null;
        for (Node node : nodes) {
            if (node.window != window || !node.covers(x, y)) continue;
            if (!node.pressed() && !node.field() && !node.switches() && words(node).isEmpty()) continue;
            if (best == null || node.size() <= best.size()) best = node;
        }
        return best == null || best.pressed() || best.in < 0 ? best : nodes.get(best.in);
    }

    /** What {@code node} is called: what it says, else the app's name for it. */
    @NonNull
    String label(@NonNull Node node) {
        String says = says(node);
        return says.isEmpty() ? node.id.replace('_', ' ') : says;
    }

    /** What a user reads of it: its own words, else those inside it; "" for none. */
    @NonNull
    String says(@NonNull Node node) {
        String own = words(node);
        StringBuilder all = new StringBuilder(own);
        if (node.pressed() || node.switches()) {
            for (Node part : inside.getOrDefault(node.number, new ArrayList<>())) {
                String says = part.pressed() || part.field() ? "" : words(part);
                if (!says.isEmpty() && all.indexOf(says) < 0) all.append(all.length() == 0 ? "" : " · ").append(says);
            }
        }
        return all.toString();
    }

    @NonNull
    private static String words(@NonNull Node node) {
        if (node.field()) return node.hint.isEmpty() ? node.says : node.hint;
        return node.says.isEmpty() ? node.text : node.says;
    }

    /** The switch that {@code node} is or has inside. */
    @Nullable
    Node switchOf(@NonNull Node node) {
        if (node.switches()) return node;
        for (Node part : inside.getOrDefault(node.number, new ArrayList<>())) if (part.switches()) return part;
        return null;
    }

    /** The fields in which something is written, the one with the cursor first; no password's. */
    @NonNull
    List<Node> filled() {
        List<Node> out = new ArrayList<>();
        for (Node node : nodes) if (node.field() && !node.password() && !node.text.isEmpty()) out.add(node.focused() ? 0 : out.size(), node);
        return out;
    }

    @Nullable
    Node focused() {
        for (Node node : nodes) if (node.field() && node.focused()) return node;
        return null;
    }

    boolean scrolls() {
        for (Node node : nodes) if (node.scrolls()) return true;
        return false;
    }

    /** All it says, for a button that alone says only Yes. */
    @NonNull
    String allWords() {
        return allWords(true);
    }

    /** What it says beside its buttons and fields. */
    @NonNull
    String texts() {
        return allWords(false);
    }

    @NonNull
    private String allWords(boolean buttons) {
        StringBuilder out = new StringBuilder();
        for (Node node : nodes) {
            if (!buttons && (node.pressed() || node.field() || node.in >= 0)) continue;
            String says = words(node);
            if (!says.isEmpty()) out.append(says).append('\n');
        }
        return out.toString();
    }

    /** {@code name}: what the user calls the app. */
    @NonNull
    String forModel(@NonNull String name) {
        StringBuilder out = new StringBuilder("App: ").append(name);
        if (!title.isEmpty() && !title.equals(name)) out.append(" — ").append(title);
        int lines = 0;
        for (Node node : nodes) {
            String line = line(node);
            if (line == null) continue;
            if (++lines > LINES_MOST) {
                out.append("\n… more on this screen is left out");
                break;
            }
            out.append('\n').append(line.length() > LINE_MOST ? line.substring(0, LINE_MOST) + "…" : line);
        }
        if (lines == 0) out.append("\nNothing here can be read as a list. Take a picture.");
        if (scrolls()) out.append("\n(It scrolls.)");
        return out.toString();
    }

    @Nullable
    private String line(@NonNull Node node) {
        String label = label(node);
        if (node.field()) {
            return "[" + node.number + "] " + (node.password() ? "password field" : "field") + quoted(label)
                + (node.text.isEmpty() || node.password() ? "" : ", holds" + quoted(node.text)) + (node.focused() ? ", has the cursor" : "");
        }
        Node toggle = switchOf(node);
        if (node.pressed() || node.switches() && node.in < 0) {
            return "[" + node.number + "] " + (toggle != null ? "switch" : kind(node)) + quoted(label)
                + (toggle == null ? "" : toggle.on() ? ", on" : ", off")
                + (node.selected() ? ", selected" : "") + (node.off() ? ", cannot be used now" : "")
                + (node.state.isEmpty() || toggle != null ? "" : ", " + node.state);
        }
        // Part of something that has a line of its own already.
        if (node.in >= 0) return null;
        String says = words(node);
        return says.isEmpty() ? null : says;
    }

    @NonNull
    private static String quoted(@NonNull String label) {
        return label.isEmpty() ? "" : " \"" + label + "\"";
    }

    @NonNull
    private static String kind(@NonNull Node node) {
        String type = node.type;
        if (type.contains("Button")) return "button";
        if (type.contains("Image")) return "icon";
        if (type.contains("Tab")) return "tab";
        if (node.slides()) return "slider";
        return "item";
    }
}
