package com.termux.app.assistant.web;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What a page shows, as the browser tells it: its lines, what can be used in it, and what it offers agents to call. */
final class WebPage {
    /** Asked of the page itself. No page can write over its address, which is asked for twice; the title is its own to choose. */
    static final String URL = "location.href", URL_AFTER = "window.location.href", TITLE = "document.title";
    /** The most of a page told at once. */
    static final int PART_CHARS = 12_000;
    private static final int LABEL_MOST = 200, OFFERS_MOST = 30, OFFER_CHARS = 1500, VALUE_MOST = 20_000;
    private static final Pattern REF = Pattern.compile("[\\[ ]ref=(e\\d+)[,\\]]");
    /** Says only that the page listens for a tap there. */
    private static final Pattern NOISE = Pattern.compile(" \\[cursor:[^\\]]*\\]$");
    private static final String TEXT = "- StaticText ";
    private static final String LEFT_OUT = " (left out, it may be another site's: show the page if it is needed)";

    /** Something in the page that can be used or named. */
    static final class Node {
        @NonNull final String ref, role;
        /** What is written on it: its name, or else the words inside it. */
        @NonNull final String label;
        final boolean off;
        /** The words of the dialog it stands in; "" for none. */
        @NonNull final String dialog;
        /** What stands in it, for a field. */
        @NonNull final String value;

        Node(@NonNull String ref, @NonNull String role, @NonNull String label, boolean off, @NonNull String dialog, @NonNull String value) {
            this.value = value;
            this.ref = ref;
            this.role = role;
            this.label = label;
            this.off = off;
            this.dialog = dialog;
        }

        /** Whether {@code other} says the same of itself. What stands in a field may differ. */
        boolean says(@Nullable Node other) {
            // A clock may run in the dialog.
            return other != null && role.equals(other.role) && label.equals(other.label) && dialog.replaceAll("\\d", "").equals(other.dialog.replaceAll("\\d", ""));
        }

        boolean field() {
            return role.equals("textbox") || role.equals("searchbox") || role.equals("combobox") || role.equals("spinbutton");
        }
    }

    /** One of the page's own actions for agents (WebMCP). */
    static final class Offer {
        @NonNull final String name, says, takes;
        /** Whether the page says that it changes nothing. */
        final boolean reads;

        Offer(@NonNull String name, @NonNull String says, @NonNull String takes, boolean reads) {
            this.name = name;
            this.says = says;
            this.takes = takes;
            this.reads = reads;
        }
    }

    @NonNull final String url, title;
    /** How many tabs there are; a link may have opened another. */
    final int tabs;
    @NonNull private final List<String> lines = new ArrayList<>();
    @NonNull private final Map<String, Node> nodes = new HashMap<>();
    @NonNull final List<Offer> offers = new ArrayList<>();

    /**
     * Of what the browser answered to the browser's look, each by its command's name; {@code before} for what is missing.
     * {@code frames}: with what stands in frames, which may be of other sites; nothing in the list tells of which.
     */
    WebPage(@NonNull Map<String, JSONObject> told, @Nullable WebPage before, boolean frames) {
        JSONObject address = told.get(URL), named = told.get(TITLE), tab = told.get("tab"), seen = told.get("snapshot"), calls = told.get("webmcp");
        title = named != null ? named.optString("result") : before == null ? "" : before.title;
        JSONArray all = tab == null ? null : tab.optJSONArray("tabs");
        tabs = all == null ? 1 : all.length();
        // With a box of the page's open only the list of tabs still tells where it is.
        url = address == null ? active(all) : address.optString("result");
        if (seen != null) read(seen, frames);
        if (calls == null && before != null && isAt(before.url)) offers.addAll(before.offers);
        JSONArray offered = calls == null ? null : calls.optJSONArray("tools");
        for (int i = 0; offered != null && i < Math.min(OFFERS_MOST, offered.length()); i++) {
            JSONObject each = offered.optJSONObject(i), notes = each.optJSONObject("annotations"), takes = each.optJSONObject("inputSchema");
            offers.add(new Offer(each.optString("name"), cut(each.optString("description"), OFFER_CHARS), takes == null ? "{}" : cut(takes.toString(), OFFER_CHARS),
                notes != null && notes.optBoolean("readOnly")));
        }
    }

    private static String active(@Nullable JSONArray tabs) {
        for (int i = 0; tabs != null && i < tabs.length(); i++) if (tabs.optJSONObject(i).optBoolean("active")) return tabs.optJSONObject(i).optString("url");
        return "";
    }

    private void read(JSONObject seen, boolean frames) {
        String[] all = seen.optString("snapshot").split("\n");
        JSONObject refs = seen.optJSONObject("refs");
        Set<Integer> framed = frames || refs == null ? Collections.emptySet() : framed(all, refs);
        Map<String, Integer> at = new HashMap<>();
        // A page can write a line of its own into a field with several, but the true one stands there as well.
        Set<String> twice = new HashSet<>(), inFrames = new HashSet<>();
        for (int i = 0; i < all.length; i++) {
            Matcher ref = REF.matcher(all[i]);
            while (ref.find()) {
                JSONObject its = refs == null ? null : refs.optJSONObject(ref.group(1));
                // A page can write such a mark into its own texts: the true one follows the element's role and name.
                if (its == null || ref.start() < start(all[i], its)) continue;
                if (at.putIfAbsent(ref.group(1), i) != null) twice.add(ref.group(1));
                if (framed.contains(i)) inFrames.add(ref.group(1));
                break;
            }
        }
        for (Iterator<String> each = refs == null ? Collections.<String>emptyIterator() : refs.keys(); each.hasNext(); ) {
            String ref = each.next();
            JSONObject its = refs.optJSONObject(ref);
            Integer line = at.get(ref);
            if (line == null ? !framed.isEmpty() : inFrames.contains(ref)) continue;
            String name = clean(its.optString("name")).trim();
            nodes.put(ref, new Node(ref, its.optString("role").toLowerCase(Locale.ROOT), name.isEmpty() && line != null ? cut(inside(all, line), LABEL_MOST) : name,
                line != null && marks(all[line], its).contains("disabled") || twice.contains(ref), line == null ? "" : dialog(all, line), line == null ? "" : value(all, line, its)));
        }
        for (int i = 0; i < all.length; i++) {
            if (framed.contains(i)) continue;
            String plain = NOISE.matcher(all[i]).replaceFirst("") + (framed.contains(i + 1) ? LEFT_OUT : "");
            int text = plain.indexOf(TEXT);
            // A field's text and an option's stand in the line above already.
            if (text >= 0 && plain.trim().startsWith(TEXT) && !lines.isEmpty() && repeats(lines.get(lines.size() - 1), plain.substring(text + TEXT.length()))) continue;
            lines.add(text >= 0 && plain.trim().startsWith(TEXT) ? plain.substring(0, text) + plain.substring(text + TEXT.length()) : plain);
        }
    }

    /** The lines of what stands in frames. It is put under the first line with the frame's mark, which may be one that the page wrote; so it is left out under each. */
    private static Set<Integer> framed(String[] all, JSONObject refs) {
        Set<Integer> out = new HashSet<>();
        for (Iterator<String> each = refs.keys(); each.hasNext(); ) {
            String ref = each.next();
            if (!refs.optJSONObject(ref).optString("role").equalsIgnoreCase("iframe")) continue;
            for (int i = 0; i < all.length; i++) {
                if (!all[i].contains("ref=" + ref + "]")) continue;
                for (int in = i + 1; in < all.length && depth(all[in]) > depth(all[i]); in++) out.add(in);
            }
        }
        return out;
    }

    /** A name as the list has it, which is not how it is told beside the list: without what nobody sees, and with plain spaces. */
    private static String clean(String name) {
        return name.replace('\u00a0', ' ').replaceAll("[\\ufeff\\u200b-\\u200d\\u2060]", "");
    }

    /** Where in {@code line} the marks of an element begin that has this role and name; past its end when it is another's. */
    private static int start(String line, JSONObject its) {
        String name = clean(its.optString("name")), head = "- " + its.optString("role") + (its.optString("name").isEmpty() ? "" : " " + JSONObject.quote(name).replace("\\/", "/"));
        return line.trim().startsWith(head) ? line.length() - line.trim().length() + head.length() : line.length();
    }

    /** The marks after an element's name, as {@code [checked=false, ref=e12]}. */
    private static String marks(String line, JSONObject its) {
        int from = start(line, its), to = line.indexOf(']', from);
        return to < 0 ? "" : line.substring(from, to + 1);
    }

    private static String value(String[] all, int at, JSONObject its) {
        String rest = all[at].substring(Math.min(all[at].length(), start(all[at], its) + marks(all[at], its).length()));
        // What is written in an editor stands in the lines below it.
        return !rest.startsWith(": ") ? inside(all, at) : its.optString("role").equals("textbox") ? withItsLines(rest.substring(2), all, at).trim() : rest.substring(2).trim();
    }

    /** A text field's {@code first} line and those after it, which stand in the list as they are; what is inside the field comes after them. */
    private static String withItsLines(String first, String[] all, int at) {
        StringBuilder out = new StringBuilder(first);
        String inside = all[at].substring(0, depth(all[at])) + "  - ";
        for (int i = at + 1; i < all.length && out.length() < VALUE_MOST; i++) {
            if (all[i].startsWith(inside)) return out.toString();
            out.append('\n').append(all[i]);
        }
        return first;
    }

    private static boolean repeats(String above, String quoted) {
        String words = quoted.length() > 2 ? quoted.substring(1, quoted.length() - 1) : "";
        return above.endsWith("]: " + words) || above.contains(" \"" + words + "\" [");
    }

    private static int depth(String line) {
        int spaces = 0;
        while (spaces < line.length() && line.charAt(spaces) == ' ') spaces++;
        return spaces;
    }

    /** The words of what stands inside line {@code at}. */
    private static String inside(String[] all, int at) {
        StringBuilder out = new StringBuilder();
        for (int i = at + 1; i < all.length && depth(all[i]) > depth(all[at]) && out.length() < 4000; i++) {
            int open = all[i].indexOf('"'), close = all[i].lastIndexOf('"');
            if (close > open) out.append(out.length() == 0 ? "" : " ").append(all[i], open + 1, close);
        }
        return out.toString().trim();
    }

    private static String dialog(String[] all, int at) {
        int depth = depth(all[at]);
        for (int i = at - 1; i >= 0 && depth > 0; i--) {
            if (depth(all[i]) >= depth) continue;
            depth = depth(all[i]);
            String line = all[i].trim();
            if (line.startsWith("- dialog") || line.startsWith("- alertdialog")) return inside(all, i) + " " + line;
        }
        return "";
    }

    private static String cut(String text, int most) {
        return text.length() > most ? text.substring(0, most) + "…" : text;
    }

    /** As the model gives it: {@code e3}, {@code @e3} or {@code ref=e3}. */
    @Nullable
    Node node(@NonNull String ref) {
        return nodes.get(ref.trim().replaceFirst("^(?:@|\\[?ref=)", "").replace("]", ""));
    }

    @Nullable
    Offer offer(@NonNull String name) {
        for (Offer each : offers) if (each.name.equals(name)) return each;
        return null;
    }

    /** The field that holds {@code text}, which was typed into {@code ref}: a page may have made it anew. Null once it holds nothing of it. */
    @Nullable
    Node holds(@NonNull String ref, @NonNull String text) {
        Node its = nodes.get(ref);
        if (its != null && !its.value.isEmpty()) return its;
        String start = text.trim().split("\n", 2)[0];
        // Something short, such as a number of pieces, stands in many a field that holds more.
        for (Node each : nodes.values()) if (each.field() && !start.isEmpty() && (start.length() < 4 ? each.value.equals(start) : each.value.contains(start))) return each;
        return null;
    }

    /** Whether it is the page at {@code address}, at any place in it. */
    boolean isAt(@NonNull String address) {
        return url.split("#", 2)[0].equals(address.split("#", 2)[0]);
    }

    /** Whose page it is, as the user is told. */
    @NonNull
    String host() {
        return WebAddress.host(url);
    }

    /** Part {@code part} of it, from 1; or with {@code find} only the lines that hold it, each with the element it is in. */
    @NonNull
    String forModel(int part, @NonNull String find) {
        StringBuilder out = new StringBuilder();
        out.append('"').append(cut(title, LABEL_MOST)).append("\" ").append(url).append('\n');
        List<String> told = find.isEmpty() ? lines : found(find.toLowerCase(Locale.ROOT));
        if (told.isEmpty()) return out.append(find.isEmpty() ? "The page is empty so far. Wait, then look again." : "Nothing on it holds \"" + find + "\".").toString();
        List<String> parts = parts(told);
        int its = Math.max(1, Math.min(part, parts.size()));
        out.append(parts.get(its - 1));
        if (parts.size() > 1) out.append("[Part ").append(its).append(" of ").append(parts.size()).append(". Look with part for another, or with find for the lines that hold a word.]\n");
        if (!offers.isEmpty() && its == 1 && find.isEmpty()) {
            out.append("It offers these actions of its own; prefer one (use) to pressing about:\n");
            for (Offer each : offers) out.append("- ").append(each.name).append(each.reads ? " (reads)" : "").append(' ').append(each.takes).append(": ").append(each.says).append('\n');
        }
        return out.toString();
    }

    /** What is new on it since {@code before}, which the model has read; all of it where most is new. */
    @NonNull
    String since(@NonNull WebPage before) {
        List<String> old = new ArrayList<>(before.lines), added = new ArrayList<>();
        int length = 0;
        for (String line : lines) {
            if (old.remove(line)) continue;
            added.add(line);
            length += line.length();
        }
        if (!url.equals(before.url) || length > PART_CHARS / 2 || added.size() * 2 > lines.size()) return forModel(1, "");
        String head = "\"" + cut(title, LABEL_MOST) + "\" " + url + "\n";
        if (added.isEmpty()) return head + (old.isEmpty() ? "Nothing on the page changed." : "Some of it is gone and nothing is new. Look for the whole page.");
        return head + "The rest of the page is as it was. New or changed on it:\n" + String.join("\n", added) + "\n";
    }

    private static List<String> parts(List<String> told) {
        List<String> out = new ArrayList<>();
        StringBuilder part = new StringBuilder();
        for (String each : told) {
            String line = cut(each, PART_CHARS / 4);
            if (part.length() + line.length() > PART_CHARS) {
                out.add(part.toString());
                part.setLength(0);
            }
            part.append(line).append('\n');
        }
        out.add(part.toString());
        return out;
    }

    private List<String> found(String word) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (!lines.get(i).toLowerCase(Locale.ROOT).contains(word)) continue;
            // A price or a name is read with what it stands in.
            for (int up = i - 1, depth = depth(lines.get(i)); up >= 0 && depth > 0; up--) {
                if (depth(lines.get(up)) >= depth) continue;
                if (lines.get(up).contains("ref=") && !out.contains(lines.get(up))) out.add(lines.get(up));
                break;
            }
            if (!out.contains(lines.get(i))) out.add(lines.get(i));
        }
        return out;
    }
}
