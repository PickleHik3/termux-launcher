package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.launcherctl.LauncherToolRegistry;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * The rows a typed search adds under its direct matches: actions found by a synonym, then
 * settings, then user-guide sections, each only on a strong match
 * ({@link CommandPalettePhrases}). The direct rows keep their order and stay first; only a row
 * the user picked before for this query moves above them ({@link CommandPaletteQueryMemory}).
 * Pure over the loaded {@link Index}, so the whole order is unit-tested without the app.
 */
final class CommandPaletteExtras {

    static final int MAX_SETTINGS = 3;
    static final int MAX_GUIDE = 2;
    /** Rows that open a setting's place, or a guide section; the palette runs them, no tool does. */
    static final String TOOL_OPEN_SETTING = "palette.open_setting";
    static final String TOOL_OPEN_GUIDE = "palette.open_guide";
    static final String CATEGORY_SETTINGS = "settings";
    static final String CATEGORY_GUIDE = "guide";
    /** The one argument of each of those rows. */
    static final String ARG_TARGET = "target";
    /**
     * Actions that throw something away and are not confirmed: found by a synonym, they wait for
     * a tap (or the arrows), since ⏎ on words that are not their name could not have meant them.
     * The ones that are confirmed ({@link CommandPaletteFilter.Entry#isDestructive}) ask first.
     */
    private static final Set<String> RESETS_UNASKED =
        Collections.singleton(LauncherToolRegistry.TOOL_TERMINAL_RESET);

    /** One setting as the search knows it. */
    static final class Setting {
        @NonNull final String title;
        /** Where it lives, as the row's second line says it. */
        @NonNull final String breadcrumb;
        /** What opening it needs; also the row's identity for query memory. */
        @NonNull final String target;
        /** Whether it opens edit mode rather than a Settings page. */
        final boolean editMode;
        /** One name per stored value and place, so a setting is listed once. */
        @NonNull final String identity;
        @NonNull private final String titleLower;
        @NonNull private final List<String> titleWords;
        @NonNull private final List<String> summaryWords;
        @NonNull private final List<List<String>> phrases;

        Setting(@NonNull String title, @NonNull String summary, @NonNull List<String> phrases,
                @NonNull String breadcrumb, @NonNull String target, boolean editMode,
                @NonNull String identity) {
            this.title = title;
            this.breadcrumb = breadcrumb;
            this.target = target;
            this.editMode = editMode;
            this.identity = identity;
            this.titleLower = title.toLowerCase(Locale.ROOT);
            this.titleWords = CommandPalettePhrases.words(title);
            this.summaryWords = CommandPalettePhrases.words(summary);
            this.phrases = CommandPalettePhrases.phrases(phrases);
        }

        /** 0 for no strong match; a title outranks a phrase, a phrase the summary. */
        private int score(@NonNull String needle, @NonNull List<String> query,
                          @NonNull ToIntFunction<String> titles) {
            if (needle.length() >= 3) {
                int rank = titles.applyAsInt(titleLower);
                if (rank >= 0) return 400 - rank;
            }
            if (CommandPalettePhrases.score(query, titleWords) != CommandPalettePhrases.NONE)
                return 300;
            int phrase = CommandPalettePhrases.best(query, phrases);
            if (phrase != CommandPalettePhrases.NONE) return 200 + phrase;
            return namesWithSummary(query) ? 100 : 0;
        }

        /**
         * Whether two or more words name this row between its title and its summary. The summary
         * is prose and words scattered through it say nothing, so those the title does not hold
         * have to stand together in it: "see through" beside a title that says "Dock".
         */
        private boolean namesWithSummary(@NonNull List<String> query) {
            if (query.size() < 2) return false;
            List<String> rest = new ArrayList<>();
            for (String word : query) {
                if (word.length() < 3) return false;
                if (titleWords.stream().noneMatch(
                    titled -> CommandPalettePhrases.begins(titled, word))) rest.add(word);
            }
            return rest.isEmpty() || CommandPalettePhrases.beginRun(rest, summaryWords);
        }
    }

    /** One user-guide section as the search knows it. */
    static final class Section {
        @NonNull final String heading;
        /** The headings above it, the row's second line; empty for a page's title. */
        @NonNull final String above;
        /** {@code Page.md#anchor}: what opening it needs. */
        @NonNull final String target;
        @NonNull private final List<String> headingWords;
        @NonNull private final List<String> pathWords;
        @NonNull private final List<List<String>> asked;

        Section(@NonNull String heading, @NonNull String path, @NonNull String target,
                @NonNull List<String> asked) {
            this.heading = heading;
            int cut = path.lastIndexOf(" › ");
            this.above = cut < 0 ? "" : path.substring(0, cut);
            this.target = target;
            this.headingWords = CommandPalettePhrases.words(heading);
            this.pathWords = CommandPalettePhrases.words(path);
            this.asked = CommandPalettePhrases.phrases(asked);
        }

        /** Pages about driving the app from programs: a person is after the others first. */
        private boolean forPrograms() {
            return target.startsWith("LauncherCtl") || target.startsWith("Developer_Docs");
        }

        private int score(@NonNull List<String> query) {
            int score = strength(query);
            return score > 0 && forPrograms() ? 1 : score;
        }

        private int strength(@NonNull List<String> query) {
            int heading = CommandPalettePhrases.score(query, headingWords);
            if (heading != CommandPalettePhrases.NONE) return 300 + heading;
            int phrase = CommandPalettePhrases.best(query, asked);
            if (phrase != CommandPalettePhrases.NONE) return 200 + phrase;
            // Words from the headings above, taken together with its own.
            if (CommandPalettePhrases.score(query, pathWords) != CommandPalettePhrases.NONE)
                return 100;
            return 0;
        }
    }


    /** Everything the extra rows are found in: built off the main thread, held while open. */
    static final class Index {
        /** Tool name to its synonym phrases, each as words. */
        @NonNull final Map<String, List<List<String>>> synonyms;
        @NonNull final List<Setting> settings;
        @NonNull final List<Section> sections;
        @NonNull final Function<String, ToIntFunction<String>> titleRanks;
        /** Action titles as words, filled as searches meet them. */
        @NonNull private final Map<String, List<String>> titleWords = new HashMap<>();
        @NonNull final CommandPaletteSources.GuideOrder guideOrder;

        Index(@NonNull Map<String, List<List<String>>> synonyms, @NonNull List<Setting> settings,
              @NonNull List<Section> sections,
              @NonNull Function<String, ToIntFunction<String>> titleRanks,
              @NonNull CommandPaletteSources.GuideOrder guideOrder) {
            this.titleRanks = titleRanks;
            this.synonyms = synonyms;
            this.settings = settings;
            this.sections = sections;
            this.guideOrder = guideOrder;
        }
    }

    /** The words the added rows end in, and the guide rows' second line's lead. */
    static final class Labels {
        @NonNull final String settings;
        @NonNull final String editMode;
        @NonNull final String guide;

        Labels(@NonNull String settings, @NonNull String editMode, @NonNull String guide) {
            this.settings = settings;
            this.editMode = editMode;
            this.guide = guide;
        }
    }

    private CommandPaletteExtras() {}

    /** Whether a row added under the direct matches is left for a tap rather than ⏎. */
    static boolean needsTap(@NonNull CommandPaletteFilter.Entry row) {
        return RESETS_UNASKED.contains(row.toolName);
    }

    /**
     * {@code direct} with the extra rows for {@code query} under it.
     *
     * @param actions     every action row the palette offers, where synonyms are looked up
     * @param actionsOnly a {@code >} search: synonym actions, no settings and no guide
     * @param remembered  rows picked before for this exact query
     */
    @NonNull
    static List<CommandPaletteFilter.Entry> extend(
        @NonNull List<CommandPaletteFilter.Entry> direct,
        @NonNull List<CommandPaletteFilter.Entry> actions, @NonNull Index index,
        @NonNull String query, boolean actionsOnly, @NonNull Labels labels,
        @NonNull Map<String, CommandPaletteQueryMemory.Remembered> remembered) {
        List<String> words = CommandPalettePhrases.words(query);
        String needle = query.trim().toLowerCase(Locale.ROOT);
        List<CommandPaletteFilter.Entry> extras = new ArrayList<>();
        if (needle.isEmpty()) return direct;
        addActions(extras, direct, actions, index, words);
        if (!actionsOnly) {
            addSettings(extras, index, needle, words, labels);
            addSections(extras, index, needle, words, labels);
        }
        // Edit mode's own row is the door its action already is.
        Set<String> named = new HashSet<>();
        for (CommandPaletteFilter.Entry row : direct) named.add(row.title);
        extras.removeIf(row -> row.title.equals(row.hint) && named.contains(row.title));
        nameTwins(extras);
        List<CommandPaletteFilter.Entry> out = new ArrayList<>(direct);
        out.addAll(extras);
        CommandPaletteFilter.Entry picked = picked(extras, remembered);
        if (picked != null) {
            CommandPaletteFilter.Entry pickedDirect = picked(direct, remembered);
            if (pickedDirect == null || remembered.get(CommandPaletteActionStats.keyFor(picked))
                .outranks(remembered.get(CommandPaletteActionStats.keyFor(pickedDirect)))) {
                out.remove(picked);
                out.add(0, picked);
            }
        }
        return out;
    }

    /**
     * A result chip shows its title and its end's words alone, so two rows alike in both say where
     * each one leads: "Edit mode · Dock" and "Edit mode · Global". Two that would still read the
     * same are two doors to one place, and the first stands for both.
     */
    private static void nameTwins(@NonNull List<CommandPaletteFilter.Entry> rows) {
        Map<String, Integer> seen = new HashMap<>();
        for (CommandPaletteFilter.Entry row : rows)
            seen.merge(row.title + '\n' + row.hint, 1, Integer::sum);
        for (int i = 0; i < rows.size(); i++) {
            CommandPaletteFilter.Entry row = rows.get(i);
            if (row.hint == null || row.subtitle.isEmpty()
                || seen.get(row.title + '\n' + row.hint) < 2) continue;
            String place = row.subtitle.substring(row.subtitle.lastIndexOf('›') + 1).trim();
            rows.set(i, row.withHint(row.hint + " · " + place));
        }
        Set<String> listed = new HashSet<>();
        rows.removeIf(row -> !listed.add(row.title + '\n' + row.hint));
    }

    /** The enabled row of {@code rows} picked most for the query, or null. */
    @Nullable
    private static CommandPaletteFilter.Entry picked(
        @NonNull List<CommandPaletteFilter.Entry> rows,
        @NonNull Map<String, CommandPaletteQueryMemory.Remembered> remembered) {
        CommandPaletteFilter.Entry best = null;
        CommandPaletteQueryMemory.Remembered weight = null;
        for (CommandPaletteFilter.Entry row : rows) {
            CommandPaletteQueryMemory.Remembered found =
                row.enabled ? remembered.get(CommandPaletteActionStats.keyFor(row)) : null;
            // Open windows stay below everything, remembered or not.
            if (found == null || CommandPalettePlaceRows.CATEGORY_WINDOWS.equals(row.category))
                continue;
            if (weight == null || found.outranks(weight)) {
                best = row;
                weight = found;
            }
        }
        return best;
    }

    private static void addActions(@NonNull List<CommandPaletteFilter.Entry> out,
                                   @NonNull List<CommandPaletteFilter.Entry> direct,
                                   @NonNull List<CommandPaletteFilter.Entry> actions,
                                   @NonNull Index index, @NonNull List<String> query) {
        Set<String> listed = new HashSet<>();
        for (CommandPaletteFilter.Entry entry : direct)
            listed.add(CommandPaletteActionStats.keyFor(entry));
        List<CommandPaletteFilter.Entry> found = new ArrayList<>();
        List<Integer> scores = new ArrayList<>();
        for (CommandPaletteFilter.Entry entry : actions) {
            List<List<String>> phrases = index.synonyms.get(entry.toolName);
            // Rows that supply their own value share their tool's name; the plain row stands.
            if (phrases == null || entry.arguments != null) continue;
            // The title counts as a phrase too: "open a new window" holds all of "New window".
            int score = Math.max(CommandPalettePhrases.best(query, phrases),
                CommandPalettePhrases.score(query, index.titleWords
                    .computeIfAbsent(entry.title, CommandPalettePhrases::words)));
            if (score == CommandPalettePhrases.NONE
                || !listed.add(CommandPaletteActionStats.keyFor(entry))) continue;
            // An action that cannot run now follows the ones that can.
            if (!entry.enabled) score -= CommandPalettePhrases.EXACT;
            int at = 0;
            while (at < scores.size() && scores.get(at) >= score) at++;
            scores.add(at, score);
            found.add(at, entry);
        }
        out.addAll(found);
    }

    private static void addSettings(@NonNull List<CommandPaletteFilter.Entry> out,
                                    @NonNull Index index, @NonNull String needle,
                                    @NonNull List<String> query, @NonNull Labels labels) {
        List<int[]> hits = new ArrayList<>();
        ToIntFunction<String> titles = index.titleRanks.apply(needle);
        for (int i = 0; i < index.settings.size(); i++) {
            int score = index.settings.get(i).score(needle, query, titles);
            if (score > 0) hits.add(new int[] {score, i});
        }
        // Stable: equal matches keep the index's order, Settings' own rows before the older pages'.
        Collections.sort(hits, (a, b) -> b[0] - a[0]);
        Set<String> seen = new HashSet<>();
        for (int[] hit : hits) {
            if (seen.size() >= MAX_SETTINGS) break;
            Setting setting = index.settings.get(hit[1]);
            if (!seen.add(setting.identity)) continue;
            out.add(row(TOOL_OPEN_SETTING, setting.title, setting.breadcrumb, CATEGORY_SETTINGS,
                setting.target).withHint(setting.editMode ? labels.editMode : labels.settings));
        }
    }

    private static void addSections(@NonNull List<CommandPaletteFilter.Entry> out,
                                    @NonNull Index index, @NonNull String needle,
                                    @NonNull List<String> query, @NonNull Labels labels) {
        List<int[]> hits = new ArrayList<>();
        for (int i = 0; i < index.sections.size(); i++) {
            int score = index.sections.get(i).score(query);
            if (score > 0) hits.add(new int[] {score, i});
        }
        if (hits.isEmpty()) return;
        List<Integer> order = index.guideOrder.order(needle);
        Collections.sort(hits, (a, b) -> {
            if (a[0] != b[0]) return b[0] - a[0];
            return Integer.compare(place(order, a[1]), place(order, b[1]));
        });
        for (int i = 0; i < hits.size() && i < MAX_GUIDE; i++) {
            Section section = index.sections.get(hits.get(i)[1]);
            out.add(row(TOOL_OPEN_GUIDE, section.heading, section.above, CATEGORY_GUIDE,
                section.target).withHint(labels.guide));
        }
    }

    private static int place(@NonNull List<Integer> order, int section) {
        int at = order.indexOf(section);
        return at < 0 ? Integer.MAX_VALUE : at;
    }

    @NonNull
    private static CommandPaletteFilter.Entry row(@NonNull String tool, @NonNull String title,
                                                  @NonNull String subtitle,
                                                  @NonNull String category,
                                                  @NonNull String target) {
        JSONObject arguments = new JSONObject();
        try {
            arguments.put(ARG_TARGET, target);
        } catch (JSONException ignored) {
        }
        return new CommandPaletteFilter.Entry(tool, title, subtitle, category,
            Collections.<String>emptyList(), true, null, false,
            LauncherToolRegistry.ToolRisk.LOW, arguments);
    }
}
