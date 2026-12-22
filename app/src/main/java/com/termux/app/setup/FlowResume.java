package com.termux.app.setup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;

/**
 * What a first-launch run keeps for the life of the process, so a new activity carries on where
 * the run was. Pressing Home after making Trmx the home app starts one: without this the flow
 * began again at its first step, with the picks gone and the person taken for someone updating
 * (the Layout step has stored Use as by then). A killed process starts the flow over.
 */
final class FlowResume {

    private static int sIndex = -1;
    private static boolean sUpdater;
    /** The page opened from the step to change something, or null on the step itself. */
    @Nullable private static Class<? extends SetupSection> sEditor;
    /** The wallpaper picker has the screen, the flow waiting behind it. */
    private static boolean sPicking;
    @Nullable private static FlowPicks sPicks;
    /**
     * The state of the activity that showed the run last: two can have it open. Weak, since it leads
     * to its activity and a run outlives the window it was in.
     */
    @NonNull private static java.lang.ref.WeakReference<SetupState> sHolder =
        new java.lang.ref.WeakReference<>(null);

    /** What the system covered of the window the pages last stood in. */
    @NonNull private static Insets sCovered = Insets.NONE;

    /** Whether the launcher's status bar icons were dark before the run's pages; null before it hid them. */
    @Nullable private static Boolean sIconsWereDark;

    private FlowResume() {}

    /** A run is under way in this process. */
    static boolean pending() {
        return sIndex >= 0 && sPicks != null;
    }

    /** A run starts: who it is for and the picks it will fill. */
    static void begin(boolean updater, @NonNull FlowPicks picks) {
        sIndex = 0;
        sUpdater = updater;
        sPicks = picks;
        sEditor = null;
    }

    /** The activity with {@code state} shows the run now. */
    static void heldBy(@NonNull SetupState state) {
        if (pending()) sHolder = new java.lang.ref.WeakReference<>(state);
    }

    static boolean isHeldBy(@NonNull SetupState state) {
        return pending() && sHolder.get() == state;
    }

    /** The run is on this step. */
    static void at(int index) {
        if (pending()) sIndex = Math.max(0, index);
    }

    /** The run has {@code editor} open over its step; null when it closed. */
    static void editing(@Nullable Class<? extends SetupSection> editor) {
        if (pending()) sEditor = editor;
    }

    @Nullable
    static Class<? extends SetupSection> editor() {
        return sEditor;
    }

    /** The step to open on, within a flow of {@code steps}. */
    static int index(int steps) {
        return Math.max(0, Math.min(sIndex, steps - 1));
    }

    static void picking(boolean picking) {
        sPicking = picking;
    }

    static boolean isPicking() {
        return pending() && sPicking;
    }

    static boolean updater() {
        return sUpdater;
    }

    /**
     * The launcher's own icon colour, {@code dark} being the window's now. A window rebuilt during
     * the run comes up with the pages' colour, so the first answer of a run stands.
     */
    static boolean launcherIcons(boolean dark) {
        if (!pending()) return dark;
        if (sIconsWereDark == null) sIconsWereDark = dark;
        return sIconsWereDark;
    }

    static void covered(@NonNull Insets covered) {
        sCovered = covered;
    }

    @NonNull
    static Insets covered() {
        return sCovered;
    }

    @Nullable
    static FlowPicks picks() {
        return sPicks;
    }

    /** The run ended; the picks (a pasted key among them) go with it. */
    static void clear() {
        sIndex = -1;
        sUpdater = false;
        sPicking = false;
        sPicks = null;
        sHolder.clear();
        sEditor = null;
        sIconsWereDark = null;
    }
}
