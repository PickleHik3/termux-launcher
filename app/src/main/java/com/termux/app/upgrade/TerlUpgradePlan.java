package com.termux.app.upgrade;

import androidx.annotation.NonNull;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * What the upgrade from v1 to Terl removes from the launcher's preferences, given what they hold:
 * every key whose fate ({@link TerlUpgradeFates}) is {@code DROP} or {@code FRESH}. Keys v1 does
 * not name stay. Once {@link #KEY_DONE} is stored the plan is empty, so the upgrade runs once. An
 * install that ran Terl before the switch-over ({@link #alreadyTerl}) keeps everything.
 */
public final class TerlUpgradePlan {

    /** The one-time marker: the upgrade version this install has run (absent for none). */
    public static final String KEY_DONE = "terl_upgrade_done";
    /** The version the marker stores. */
    public static final int VERSION = 1;

    /**
     * The developer switch of the pre-releases, which a build from before the switch-over stored
     * as true on an install that already runs Terl. Read here only; nothing else reads it now.
     */
    public static final String KEY_SWITCH_BEFORE =
        com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_TERL_DESKTOP;

    /** Whether the upgrade still has to run. */
    public final boolean due;
    /**
     * Whether the install was on Terl already (the pre-releases' switch was on): nothing is
     * removed, since its look and its desktop are Terl's own, and only the marker is stored.
     */
    public final boolean alreadyTerl;
    /** The keys it removes, sorted; empty when not {@link #due}. */
    @NonNull public final Set<String> removed;

    private TerlUpgradePlan(boolean due, boolean alreadyTerl, @NonNull Set<String> removed) {
        this.due = due;
        this.alreadyTerl = alreadyTerl;
        this.removed = Collections.unmodifiableSet(removed);
    }

    @NonNull
    public static TerlUpgradePlan of(@NonNull Map<String, ?> stored) {
        if (stored.containsKey(KEY_DONE)) return new TerlUpgradePlan(false, false, new TreeSet<>());
        if (Boolean.TRUE.equals(stored.get(KEY_SWITCH_BEFORE)))
            return new TerlUpgradePlan(true, true, new TreeSet<>());
        Set<String> removed = new TreeSet<>();
        for (String key : stored.keySet()) {
            if (key != null && TerlUpgradeFates.removes(key)) removed.add(key);
        }
        return new TerlUpgradePlan(true, false, removed);
    }
}
