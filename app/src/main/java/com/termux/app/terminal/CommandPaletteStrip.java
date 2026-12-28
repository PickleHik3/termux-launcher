package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.LauncherEntries;
import com.termux.launcherctl.LauncherToolRegistry;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Which rows the empty query's tiles offer: the rows used most, by decayed usage, whatever they
 * are (an action or contact run from the palette, an app opened anywhere: {@link #tileUsage}), then
 * the default actions for any slot usage leaves empty, with All apps among them and
 * {@link #people two people} last, on the line furthest from the keys. An app in reach where the
 * palette opened, in the Dock in front or on Home, steps behind every other row used.
 *
 * <p>Pure, like {@link CommandPaletteRanking}: the controller supplies the usage snapshot taken
 * when the palette opened and says which keys it can still turn into a row (an installed app, a
 * contact in the loaded cache, an enabled action), then resolves the answer into rows. Because the
 * snapshot is fixed for the show, the tiles never reshuffle under the user; they only fill in when
 * a cold cache lands.
 */
final class CommandPaletteStrip {

    /**
     * Tools the tiles never offer. A "search" tile under a search box reads as the box itself;
     * scrollback search stays one query away in the palette. A window's jump row names it by its
     * index or id, which no longer means the same window by the next show. Going to Terminal is no
     * tile either, nor is its app ({@link LauncherEntries#isOfferedByUse}).
     */
    static final Set<String> EXCLUDED_TOOLS = Collections.unmodifiableSet(new HashSet<>(
        java.util.Arrays.asList(LauncherToolRegistry.TOOL_TERMINAL_SEARCH_SCROLLBACK,
            LauncherToolRegistry.TOOL_WINDOW_SELECT, CommandPalettePlaceRows.TOOL_FOCUS_WINDOW,
            LauncherToolRegistry.TOOL_WALL_TERMINAL)));

    /** The row key of the Terminal app, which the tiles never offer. */
    private static final String TERMINAL_APP_KEY = appKey(LauncherEntries.terminal().stableId());

    private CommandPaletteStrip() {
    }

    /** The people the tiles end on: one line of them on an upright phone. */
    static final int PEOPLE = 2;
    /** The use a person keeps to stand before a starred one: one opening fades to it in four weeks. */
    static final double PERSON_IN_USE = 0.25;

    /**
     * The people the tiles offer, at most {@link #PEOPLE}: those opened from the palette lately,
     * most first, then the starred ones in the contacts' order, then those opened longer ago.
     * Calls and chats made elsewhere are not the launcher's to see.
     *
     * @param starred contact row keys ({@link #contactKey}) of the starred contacts
     */
    @NonNull
    static List<String> people(@NonNull Map<String, Double> usage, @NonNull List<String> starred,
                               @NonNull Predicate<String> resolvable) {
        List<String> now = new ArrayList<>();
        List<String> before = new ArrayList<>();
        for (Map.Entry<String, Double> entry : byUse(usage)) {
            if (!LauncherToolRegistry.TOOL_CONTACT_OPEN.equals(toolOf(entry.getKey()))) continue;
            (entry.getValue() >= PERSON_IN_USE ? now : before).add(entry.getKey());
        }
        now.addAll(starred);
        now.addAll(before);
        List<String> keys = new ArrayList<>(PEOPLE);
        Set<String> identities = new HashSet<>();
        for (String key : now) {
            if (keys.size() >= PEOPLE) break;
            offer(key, resolvable, keys, identities);
        }
        return keys;
    }

    /** The row key of a contact, as the palette writes it. */
    @NonNull
    static String contactKey(long contactId, @NonNull String lookupKey, @NonNull String number) {
        JSONObject arguments = new JSONObject();
        try {
            arguments.put("contact_id", contactId);
            arguments.put("lookup_key", lookupKey);
            arguments.put("number", number);
        } catch (JSONException ignored) {
        }
        return LauncherToolRegistry.TOOL_CONTACT_OPEN + " " + arguments;
    }

    /** The rows with any use, most first, the key breaking a tie so the order is stable. */
    @NonNull
    private static List<Map.Entry<String, Double>> byUse(@NonNull Map<String, Double> usage) {
        List<Map.Entry<String, Double>> used = new ArrayList<>(usage.entrySet());
        used.removeIf(entry -> entry.getValue() == null || entry.getValue() <= 0.0);
        used.sort((a, b) -> {
            int byScore = Double.compare(b.getValue(), a.getValue());
            return byScore != 0 ? byScore : a.getKey().compareTo(b.getKey());
        });
        return used;
    }

    /**
     * The most-used row keys, best first: keys with usage by decayed score, those of
     * {@code inReach} after all the others, then {@code fallbacks} in their order, each identity at
     * most once, excluded tools and keys {@code resolvable} rejects skipped, at most {@code limit}.
     *
     * @param inReach    app row keys ({@link #appKey}) one tap away already
     * @param usage      decayed palette runs by {@link CommandPaletteActionStats#keyFor row key}
     * @param resolvable whether a key still names a row that can be shown and run
     * @param fallbacks  default row keys for slots usage leaves empty
     */
    @NonNull
    static List<String> pickKeys(@NonNull Map<String, Double> usage, @NonNull Set<String> inReach,
                                 @NonNull Predicate<String> resolvable,
                                 @NonNull List<String> fallbacks, int limit) {
        List<Map.Entry<String, Double>> used = byUse(usage);
        // Stable, so each part keeps its order by use.
        used.sort(java.util.Comparator.comparing(entry -> inReach.contains(entry.getKey())));
        List<String> keys = new ArrayList<>(limit);
        Set<String> identities = new HashSet<>();
        for (Map.Entry<String, Double> entry : used) {
            if (keys.size() >= limit) return keys;
            offer(entry.getKey(), resolvable, keys, identities);
        }
        for (String fallback : fallbacks) {
            if (keys.size() >= limit) return keys;
            offer(fallback, resolvable, keys, identities);
        }
        return keys;
    }

    /**
     * The usage the tiles rank by: the palette's own runs ({@code rowUsage}), with each app at the
     * higher of its runs here and its launches anywhere ({@code appUsage}, the launcher's decayed
     * scores by stable id), so an app opened from the Dock, the drawer or Home ranks as one opened
     * from the palette. Both are {@link com.termux.app.launcher.data.LauncherUsageStatsStore#faded faded} uses.
     */
    @NonNull
    static Map<String, Double> tileUsage(@NonNull Map<String, Double> rowUsage,
                                         @NonNull Map<String, Double> appUsage) {
        Map<String, Double> out = new java.util.HashMap<>(rowUsage);
        for (Map.Entry<String, Double> app : appUsage.entrySet()) {
            Double score = app.getValue();
            if (score == null) continue;
            String key = appKey(app.getKey());
            Double here = out.get(key);
            if (here == null || here < score) out.put(key, score);
        }
        return out;
    }

    /** The row key of the app row for {@code stableId}, as the palette writes it. */
    @NonNull
    static String appKey(@NonNull String stableId) {
        JSONObject arguments = new JSONObject();
        try {
            arguments.put("query", stableId);
        } catch (JSONException ignored) {
        }
        return LauncherToolRegistry.TOOL_APP_LAUNCH + " " + arguments;
    }

    /**
     * The tile grid's rows for an empty query: {@link #pickKeys the most-used
     * rows} (actions, apps, contacts, by decayed use), and {@code required} (All apps) as one tile
     * among them, then {@code people}. Used, All apps stands where its use ranks it; unused, it
     * leads (a new install's grid opens on it), so the grid never loses it and never grows past
     * {@code limit}.
     */
    @NonNull
    static List<String> pickTileKeys(@NonNull Map<String, Double> usage, @NonNull Set<String> inReach,
                                     @NonNull List<String> people,
                                     @NonNull Predicate<String> resolvable,
                                     @NonNull List<String> fallbacks, int limit,
                                     @NonNull String required) {
        Set<String> asPeople = new HashSet<>();
        for (String person : people) asPeople.add(identityOf(person));
        int room = limit - people.size();
        List<String> keys = pickKeys(usage, inReach,
            key -> !asPeople.contains(identityOf(key)) && resolvable.test(key), fallbacks, room);
        if (!keys.contains(required) && resolvable.test(required) && room > 0) {
            if (keys.size() >= room) keys.remove(keys.size() - 1);
            keys.add(0, required);
        }
        keys.addAll(people);
        return keys;
    }

    private static void offer(@NonNull String key, @NonNull Predicate<String> resolvable,
                              @NonNull List<String> keys, @NonNull Set<String> identities) {
        if (EXCLUDED_TOOLS.contains(toolOf(key)) || TERMINAL_APP_KEY.equals(key)) return;
        String identity = identityOf(key);
        if (identities.contains(identity) || !resolvable.test(key)) return;
        identities.add(identity);
        keys.add(key);
    }

    /** The tool a row key runs: everything before the arguments. */
    @NonNull
    static String toolOf(@NonNull String key) {
        int space = key.indexOf(' ');
        return space < 0 ? key : key.substring(0, space);
    }

    /** A row key's arguments, or null for a bare tool or arguments that do not parse. */
    @Nullable
    static JSONObject argumentsOf(@NonNull String key) {
        int space = key.indexOf(' ');
        if (space < 0) return null;
        try {
            return new JSONObject(key.substring(space + 1));
        } catch (JSONException e) {
            return null;
        }
    }

    /**
     * What makes two keys the same tile. A contact row's key carries the number its search matched,
     * so one contact found by name and by number is two keys; the tiles name it once.
     */
    @NonNull
    static String identityOf(@NonNull String key) {
        if (!LauncherToolRegistry.TOOL_CONTACT_OPEN.equals(toolOf(key))) return key;
        JSONObject arguments = argumentsOf(key);
        String lookupKey = arguments == null ? "" : arguments.optString("lookup_key", "");
        return lookupKey.isEmpty() ? key : LauncherToolRegistry.TOOL_CONTACT_OPEN + " " + lookupKey;
    }
}
