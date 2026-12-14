package com.termux.app.setup;

import androidx.annotation.NonNull;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * What the First time setup card holds until the flow finishes: the terminal engine and what to
 * download and install. Nothing here is written or started before {@link FirstLaunchJobs#start}.
 */
final class FlowPicks {
    /** The terminal engine: libghostty (Fast) when true, Termux (Standard) when false. */
    boolean fastEngine = true;
    /** GUI apps, and which display they open on. */
    boolean guiApps;
    boolean wayland = true;
    boolean androidIntegration;
    /** Voice Dictate; the Permissions card shows Microphone when this is on. */
    boolean voiceDictate;
    boolean readAloud;
    boolean codingAgents;
    /** The coding agents picked, by id; switching the row on picks OpenCode. */
    @NonNull final Set<String> agents = new LinkedHashSet<>();
    boolean assistant;
    boolean shellTools;
    boolean fastfetch;
}
