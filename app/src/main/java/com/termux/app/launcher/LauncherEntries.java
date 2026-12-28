package com.termux.app.launcher;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.AppRef;

/**
 * The launcher's own entries: **Terminal**, which goes to the Terminal, **Assistant**, which goes
 * to the chat, and **Display**, which opens the bare display (ADR 0008). They go on the Dock or
 * Home from edit mode and the palette finds them; the drawer does not list them. Each is an {@link AppRef} under the reserved
 * {@link #PACKAGE}, the way a Linux app is one under {@code X11Apps.PACKAGE}, so everything keyed
 * by {@code stableId} (ranking, pins, folders, search) takes them unchanged; the few places that
 * ask Android about a package check {@link #isEntry} first.
 */
public final class LauncherEntries {

    /** Never a real Android package name: colons are not allowed in one. */
    public static final String PACKAGE = "launcher:entry";

    /** The Terminal entry: the Terminal at the window last shown; a long press opens a window. */
    public static final String TERMINAL = "terminal";

    /** The Display entry, under Linux Apps: the bare display, started if none is up. */
    public static final String DISPLAY = "display";

    /** The Assistant entry: the chat page, added to the wall first when it has none (ADR 0022). */
    public static final String ASSISTANT = "assistant";

    private LauncherEntries() {}

    @NonNull
    public static AppRef assistant() {
        return new AppRef(PACKAGE, ASSISTANT);
    }

    @NonNull
    public static AppRef terminal() {
        return new AppRef(PACKAGE, TERMINAL);
    }

    @NonNull
    public static AppRef display() {
        return new AppRef(PACKAGE, DISPLAY);
    }

    public static boolean isEntry(@Nullable AppRef ref) {
        return ref != null && PACKAGE.equals(ref.packageName);
    }

    /**
     * Whether {@code entry} shows as a bare glyph, white wherever nothing else is said: one of the
     * launcher's own with no icon picked for it. Whatever draws it gives it the ink of its place.
     */
    public static boolean wearsGlyph(@Nullable com.termux.app.launcher.model.LauncherAppEntry entry) {
        return entry != null && entry.icon == null && isEntry(entry.appRef);
    }

    /**
     * Whether {@code ref} is in every catalogue whatever the device holds: Terminal and Assistant
     * are. Display
     * comes and goes with Show Linux apps in drawer, so a Display pin can go unresolved.
     */
    public static boolean isAlwaysListed(@Nullable AppRef ref) {
        String id = idOf(ref);
        return TERMINAL.equals(id) || ASSISTANT.equals(id);
    }

    /**
     * Whether {@code ref} may stand where apps are offered by how much they are used: the
     * palette's tiles and the Dock's Frequent apps. Terminal may not: it is where
     * the user already is, and those places lead from it to the other apps.
     */
    public static boolean isOfferedByUse(@Nullable AppRef ref) {
        return !TERMINAL.equals(idOf(ref));
    }

    /** Which entry a ref names, or null for any other app. */
    @Nullable
    public static String idOf(@Nullable AppRef ref) {
        return isEntry(ref) ? ref.activityName : null;
    }

    /** Whether the entry {@code ref} names offers New float here: a Home float on the page in view. */
    public static boolean hasHomeFloat(@Nullable AppRef ref) {
        return TERMINAL.equals(idOf(ref));
    }

    /** Whether the entry {@code ref} names has a long-press action of its own (New window). */
    public static boolean hasAlternate(@Nullable AppRef ref) {
        return TERMINAL.equals(idOf(ref));
    }
}
