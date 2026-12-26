package com.termux.app.setup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.wall.UseAs;

import java.util.List;

/**
 * The first launch's draft: every choice the flow holds until it finishes. Nothing here is written
 * or started before that, so leaving the flow, or a phone's own page in the middle of it, changes
 * nothing.
 */
final class FlowPicks {
    /** The layout picked; null while it is the one the launcher has. */
    @Nullable UseAs useAs;
    /** The Dock's pins in order; null until they are read. */
    @Nullable List<PinnedItem> pins;
    /** The pins are the flow's to write: a fresh install's starting ones, or changed by the person. */
    boolean pinsChanged;
    /** Runs once the starting pins are read: the page up now, whichever activity it is in. */
    @Nullable Runnable pinsRead;
    boolean pinsReading;
    /** The flow ended before the pins were read: they are stored when they are. */
    boolean pinsSaveWhenRead;
    /** A new Home starts with {@link FirstHome}'s cards and a floating terminal. */
    boolean homeStart;
    /** The terminal engine a fresh install starts on, libghostty when true; Settings changes it. */
    boolean fastEngine = true;
    /** Linux apps; which ones is the Linux guide's own pick ({@code GuiAppsSetupGuide}). */
    boolean guiApps;
    /** The guide's ticks as they were before the flow moved them, by their key; null for one never set. */
    @NonNull final java.util.Map<String, Boolean> linuxTicksBefore = new java.util.HashMap<>();
    /** How AI runs: on this phone, with a key, or not now. */
    @NonNull FirstTimeSetupPlan.Ai ai = FirstTimeSetupPlan.Ai.NOT_NOW;
    /** The outside service picked, by its id in the free providers list; Groq to start. */
    @NonNull String assistantProvider = "groq";
    /** The service AI used before the flow, by its id there (empty when not in the list), and its name; else null. */
    @Nullable String keptProvider;
    @Nullable String keptService;
    /** The key pasted for it; empty until pasted. Held in memory only until the flow finishes. */
    @NonNull String assistantKey = "";
    /** The terminal's font, a catalog id; {@link FirstFont#KEEP} leaves the one there is. */
    @NonNull String font = FirstFont.KEEP;
    /** The terminal's text size in dp; 0 leaves the one there is. */
    int textDp;
    boolean textSeeded;
    boolean lookSeeded;
    /** The Look to wear, as a Look id; null leaves the one there is with everything set on it. */
    @Nullable String lookId;
    /**
     * The wallpaper to wear inside the launcher: one of the app's own by id, or the phone's
     * ({@code SetupWallpaper.PHONE}); null leaves the one there is.
     */
    @Nullable String wallpaper;
    /** The starting wallpaper was picked once; what the person picks after it stands. */
    boolean wallpaperSeeded;
    /** What the wallpaper picker could change, as it stood when the flow stepped aside for it. */
    @Nullable String wallpaperMark;
    /** The Appearance page showed what reads the wallpaper, so passing it by is an answer. */
    boolean wallpaperOffered;
    /** A double tap on Home turns the screen off; null while nobody chose. */
    @Nullable Boolean doubleTapSleep;
    /** What the phone was found to be once its GPU was named; null until then. */
    @Nullable DeviceTier.Tier tier;
    /** The starting picks are set; a page built again keeps what the person chose. */
    boolean seeded;
    /** The flow's end has started these picks; a second end of the same run starts nothing more. */
    boolean started;
}
