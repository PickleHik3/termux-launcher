package com.termux.app.setup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.wall.UseAs;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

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
    boolean androidIntegration;
    /** Voice Dictate; the Permissions card shows Microphone when this is on. */
    boolean voiceDictate;
    /** Voice Dictate's model: the English-only one (smaller) or the one for every language. */
    boolean voiceEnglishOnly;
    boolean readAloud;
    boolean codingAgents;
    /** The coding agents picked, by store id; switching the row on picks OpenCode. */
    @NonNull final Set<String> agents = new LinkedHashSet<>();
    boolean assistant;
    /** The Assistant runs on this phone (true) or through an outside service (false). */
    boolean assistantLocal = true;
    /** The outside service picked, by its id in the free providers list; Groq to start. */
    @NonNull String assistantProvider = "groq";
    /** The key pasted for it; empty until pasted. Held in memory only until the flow finishes. */
    @NonNull String assistantKey = "";
    /** Your terminal: the Trmx setup (Fish) when true, the edition's own or present shell when false. */
    boolean trmxShell;
    boolean shellSeeded;
    boolean fastfetch;
    /** The terminal's font, a catalog id; {@link FirstFont#KEEP} leaves the one there is. */
    @NonNull String font = FirstFont.KEEP;
    /** The terminal's text size in dp; 0 leaves the one there is. */
    int textDp;
    boolean textSeeded;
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
    /** The card has set its starting picks; a card built again keeps what the person chose. */
    boolean seeded;
    /** The flow's end has started these picks; a second end of the same run starts nothing more. */
    boolean started;
}
