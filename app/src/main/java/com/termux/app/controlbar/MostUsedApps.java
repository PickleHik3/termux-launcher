package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.launcher.model.LauncherAppEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * The apps on the bar's Most-used apps page ({@code drawer.most_used_page}): the apps opened most
 * that are not pinned, as v1's dock row ranks them ({@code LauncherUsageStatsStore#rankForAz}:
 * count down, then label) but only those opened at least once, so a launcher with no history has
 * no page at all rather than an alphabetical one. Pure; the activity feeds it the store's counts.
 */
public final class MostUsedApps {

    /** The most apps the host hands the bar; the deck shows as many as one page holds. */
    public static final int LIMIT = 16;

    private MostUsedApps() {}

    /**
     * The ranked apps from {@code all}, at most {@code limit}: those whose stable id is not in
     * {@code pinnedIds} (a folder's members count as pinned) and whose {@code launches} is above 0.
     */
    @NonNull
    public static List<LauncherAppEntry> rank(@NonNull List<LauncherAppEntry> all,
                                              @NonNull Set<String> pinnedIds,
                                              @NonNull ToIntFunction<String> launches, int limit) {
        List<Ranked> ranked = new ArrayList<>();
        for (LauncherAppEntry entry : all) {
            String id = entry.appRef.stableId();
            if (pinnedIds.contains(id)) continue;
            int count = launches.applyAsInt(id);
            if (count > 0) ranked.add(new Ranked(entry, count));
        }
        // Stable, so apps of one count and label keep the catalogue's order, as v1's do.
        Collections.sort(ranked, (a, b) -> {
            int byCount = Integer.compare(b.count, a.count);
            return byCount != 0 ? byCount : a.label().compareToIgnoreCase(b.label());
        });
        List<LauncherAppEntry> out = new ArrayList<>();
        for (int i = 0; i < ranked.size() && out.size() < limit; i++) out.add(ranked.get(i).entry);
        return out;
    }

    private static final class Ranked {
        final LauncherAppEntry entry;
        final int count;

        Ranked(@NonNull LauncherAppEntry entry, int count) {
            this.entry = entry;
            this.count = count;
        }

        String label() {
            return entry.label == null ? "" : entry.label;
        }
    }
}
