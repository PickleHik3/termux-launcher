package com.termux.app.setup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * What the terminal step and the First time setup card hold until the flow finishes: the shell and
 * what to download and install. Nothing here is written or started before {@link FirstLaunchJobs#start}.
 */
final class FlowPicks {
    /** The terminal engine a fresh install starts on, libghostty when true; Settings changes it. */
    boolean fastEngine = true;
    /** Linux apps; which ones is the Linux guide's own pick ({@code GuiAppsSetupGuide}). */
    boolean guiApps;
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
    boolean shellSkipped;
    boolean fastfetch;
    /**
     * The card was passed with Skip: nothing on it is written, downloaded or installed, whatever
     * its rows start switched to. Continue on the card clears it.
     */
    boolean skipped;
    /** The terminal's font, a catalog id; {@link FirstFont#KEEP} leaves the one there is. */
    @NonNull String font = FirstFont.KEEP;
    /** The terminal's text size in dp; 0 leaves the one there is. */
    int textDp;
    boolean textSeeded;
    /** The Look tapped on its step, as a Look id; null until that step was shown. */
    @Nullable String lookId;
    /** The Look step showed what reads the wallpaper, so passing it by is an answer. */
    boolean wallpaperOffered;
    /** The card has set its starting picks; a card built again keeps what the person chose. */
    boolean seeded;
    /** The flow's end has started these picks; a second end of the same run starts nothing more. */
    boolean started;
}
