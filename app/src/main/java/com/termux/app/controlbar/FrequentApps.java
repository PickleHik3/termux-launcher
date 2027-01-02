package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.FrequentShow;
import com.termux.app.launcher.LauncherEntries;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.X11Apps;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

/**
 * The apps of the Dock's Frequent apps item: which ones, by how much each is used now, and where
 * each stands so the icons keep their places. Pure; the activity feeds it the catalogue and the
 * store's use ({@code LauncherUsageStatsStore#use}).
 */
public final class FrequentApps {

    /** The most apps handed to the item; it shows as many as fit. */
    public static final int LIMIT = 32;

    private FrequentApps() {}

    /** Whether {@code show} has a place for {@code ref}: never for Terminal; Display and Assistant are not Linux apps. */
    private static boolean shows(@NonNull FrequentShow show, @NonNull AppRef ref) {
        return show == FrequentShow.ALL ? LauncherEntries.isOfferedByUse(ref) : X11Apps.isLinuxApp(ref);
    }

    /**
     * The apps of {@code all} that {@code show} takes, the most used first, at most {@code limit}:
     * none in {@code left} (hidden from the item, or pinned beside it) and none never opened, so
     * there is nothing to show before anything was opened.
     */
    @NonNull
    public static List<LauncherAppEntry> rank(@NonNull List<LauncherAppEntry> all, @NonNull FrequentShow show,
                                              @NonNull Set<String> left, @NonNull ToDoubleFunction<String> use,
                                              int limit) {
        List<LauncherAppEntry> ranked = new ArrayList<>();
        Map<String, Double> uses = new HashMap<>();
        for (LauncherAppEntry entry : all) {
            String id = entry.appRef.stableId();
            if (left.contains(id) || !shows(show, entry.appRef)) continue;
            double used = use.applyAsDouble(id);
            if (!(used > 0.0)) continue;
            uses.put(id, used);
            ranked.add(entry);
        }
        // Stable, so apps of one use and label keep the catalogue's order.
        ranked.sort((a, b) -> {
            int byUse = Double.compare(uses.get(b.appRef.stableId()), uses.get(a.appRef.stableId()));
            return byUse != 0 ? byUse : label(a).compareToIgnoreCase(label(b));
        });
        return ranked.size() <= limit ? ranked : new ArrayList<>(ranked.subList(0, Math.max(0, limit)));
    }

    /**
     * The first {@code room} of {@code ranked} as they stand after {@code shown} (keys): one still
     * among them keeps its place, a newcomer takes the place of one that left, and the rest follow
     * in rank order.
     */
    @NonNull
    public static <T> List<T> arrange(@NonNull List<String> shown, @NonNull List<T> ranked,
                                      @NonNull Function<T, String> keyOf, int room) {
        List<T> best = ranked.subList(0, Math.max(0, Math.min(room, ranked.size())));
        Map<String, T> byKey = new HashMap<>();
        for (T app : best) byKey.put(keyOf.apply(app), app);
        List<T> out = new ArrayList<>(best.size());
        Set<String> kept = new HashSet<>();
        for (int i = 0; i < best.size(); i++) {
            T stays = i < shown.size() ? byKey.get(shown.get(i)) : null;
            // A key stands once, whatever the caller lists.
            out.add(stays != null && kept.add(shown.get(i)) ? stays : null);
        }
        int next = 0;
        for (T app : best) {
            if (kept.contains(keyOf.apply(app))) continue;
            while (next < out.size() && out.get(next) != null) next++;
            if (next >= out.size()) break;
            out.set(next, app);
        }
        out.removeIf(java.util.Objects::isNull);
        return out;
    }

    @NonNull
    private static String label(@NonNull LauncherAppEntry entry) {
        return entry.label == null ? "" : entry.label;
    }
}
