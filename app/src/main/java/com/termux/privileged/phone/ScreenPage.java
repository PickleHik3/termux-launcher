package com.termux.privileged.phone;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What one look at the screen found, without Android's own objects: which windows are the app's in front, and the words
 * of its elements in the order they stand, each before what is inside it. It tells whether a later look shows the same.
 */
final class ScreenPage {

    /** A window as Android lists it, the topmost first. */
    static final class Window {
        /** One of Android's own, as its bars and its dialogs are; else an app's. */
        final boolean system;
        @NonNull final String owner;
        final boolean active, focused;

        Window(boolean system, @NonNull String owner, boolean active, boolean focused) {
            this.system = system;
            this.owner = owner;
            this.active = active;
            this.focused = focused;
        }
    }

    /**
     * The window in front: the one the user works in, which need not be the topmost, as a small window of another app
     * or the other half of a split screen may lie above it. Null when Android does not say.
     */
    @Nullable
    static Window front(@NonNull List<Window> windows) {
        for (Window each : windows) if (each.active) return each;
        // Android's bars are never the app, focused or not.
        for (Window each : windows) if (each.focused && !each.system) return each;
        return null;
    }

    /** Whether {@code window} is read where {@code front} is in front: it and its app's others, never the launcher's. */
    static boolean isRead(@NonNull Window window, @Nullable Window front, @NonNull String own) {
        if (front == null || window.owner.equals(own) || !window.owner.equals(front.owner)) return false;
        return !window.system || window.active;
    }

    private static final class Element {
        final String words;
        final boolean field, scrolls;
        /** The number of the first after it that is not inside it. */
        int end;

        Element(String words, boolean field, boolean scrolls) {
            this.words = words;
            this.field = field;
            this.scrolls = scrolls;
        }
    }

    private final List<Element> elements = new ArrayList<>();

    int size() {
        return elements.size();
    }

    /** One more element, until {@link #ended} the one that the next ones are inside of. {@code words}: all it says itself. */
    int add(@NonNull String words, boolean field, boolean scrolls) {
        elements.add(new Element(words, field, scrolls));
        return elements.size() - 1;
    }

    void ended(int number) {
        elements.get(number).end = elements.size();
    }

    /**
     * Whether element {@code number} is {@code there} in {@code now}: it and what is inside it say the same, but for a
     * figure that goes on counting, as a clock's does. {@code asked}: the user said yes to it, so every figure counts,
     * and so does the row it stands in and what is written in the fields, which is what a press on Send sends.
     */
    boolean same(int number, @NonNull ScreenPage now, int there, boolean asked) {
        String was = said(number), is = now.said(there);
        if (!asked) return counted(was).equals(counted(is));
        return was.equals(is) && counted(said(row(number))).equals(counted(now.said(now.row(there)))) && fields().equals(now.fields());
    }

    /** Whether all of it says the same, but for the figures outside of its fields. */
    boolean same(@NonNull ScreenPage now) {
        return counted(all()).equals(counted(now.all())) && fields().equals(now.fields());
    }

    private String said(int number) {
        StringBuilder out = new StringBuilder();
        for (int i = number; i < elements.get(number).end; i++) out.append(elements.get(i).words);
        return out.toString();
    }

    private String all() {
        StringBuilder out = new StringBuilder();
        for (Element each : elements) out.append(each.words);
        return out.toString();
    }

    private List<String> fields() {
        List<String> out = new ArrayList<>();
        for (Element each : elements) if (each.field) out.add(each.words);
        return out;
    }

    /** What lies directly in the list that {@code number} is in, and holds it; itself where nothing around it scrolls. */
    private int row(int number) {
        int row = number;
        boolean next = false;
        for (int i = 0; i <= number; i++) {
            if (i != number && elements.get(i).end <= number) continue;
            if (next) row = i;
            next = elements.get(i).scrolls;
        }
        return row;
    }

    private static String counted(String words) {
        return words.replaceAll("\\d+", "0");
    }
}
