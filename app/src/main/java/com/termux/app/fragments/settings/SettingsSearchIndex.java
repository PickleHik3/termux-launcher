package com.termux.app.fragments.settings;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.preference.Preference;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;

import com.termux.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Every screen and row Settings can show, searchable from any screen (F1). Built from
 * {@link SettingsTree}: each screen is an entry of its own (searching "Linux apps" finds the page),
 * and each titled row of a screen's XML is an entry that lands on that page, scrolled to the row.
 *
 * <p>Inflation uses a fresh {@link PreferenceManager} per XML, so nothing is persisted and keys
 * cannot collide with a live screen; one XML that fails to inflate is skipped, never fatal.
 */
public final class SettingsSearchIndex {

    /** The separator between the titles of a result's path, as in "Terminal › Text & display". */
    public static final String PATH_SEPARATOR = " › ";

    /** One searchable thing: a page, or a row on a page. */
    public static final class Entry {
        @NonNull public final String title;
        /** Where it lives, as the path of page titles from its section down. */
        @NonNull public final String breadcrumb;
        /** The page to open. */
        @NonNull public final String screenClass;
        /** The row to scroll to and ring, or null for the page itself. */
        @Nullable public final String key;
        @NonNull public final SettingsTree.Section section;
        @NonNull final String titleLower;
        @NonNull final String summaryLower;
        @NonNull final String termsLower;

        public Entry(@NonNull String title, @Nullable String summary, @NonNull String breadcrumb,
                     @NonNull String screenClass, @Nullable String key, @NonNull SettingsTree.Section section) {
            this(title, summary, null, breadcrumb, screenClass, key, section);
        }

        /** @param terms the row's {@code search_terms}: words it is found by without showing them */
        Entry(@NonNull String title, @Nullable String summary, @Nullable String terms, @NonNull String breadcrumb,
              @NonNull String screenClass, @Nullable String key, @NonNull SettingsTree.Section section) {
            this.termsLower = terms == null ? "" : terms.toLowerCase(Locale.ROOT);
            this.title = title;
            this.breadcrumb = breadcrumb;
            this.screenClass = screenClass;
            this.key = key;
            this.section = section;
            this.titleLower = title.toLowerCase(Locale.ROOT);
            this.summaryLower = summary == null ? "" : summary.toLowerCase(Locale.ROOT);
        }

        /** The words of the row's summary, lower case; empty for a page. */
        @NonNull
        public String summaryWords() {
            return summaryLower;
        }

        /** The words the row is found by without showing them, lower case; among {@link #summaryWords} too. */
        @NonNull
        public String searchTerms() {
            return termsLower;
        }
    }

    @NonNull private final List<Entry> mEntries;

    @VisibleForTesting
    public SettingsSearchIndex(@NonNull List<Entry> entries) {
        mEntries = entries;
    }

    @NonNull
    public List<Entry> entries() {
        return Collections.unmodifiableList(mEntries);
    }

    /** The index built once per process (and again for another language), shared by every box. */
    @Nullable private static SettingsSearchIndex sCached;
    @Nullable private static java.util.Locale sCachedLocale;
    /** Which of the rows a page shows only at times {@link #sCached} holds ({@link #times}). */
    @Nullable private static String sCachedTimes;

    /**
     * The index, built on the first query and kept: every search box of the process shares it, so
     * a keystroke never inflates anything; a language change builds it anew.
     */
    @NonNull
    public static synchronized SettingsSearchIndex get(@NonNull Context context) {
        java.util.Locale locale = context.getResources().getConfiguration().locale;
        String times = times(context);
        if (sCached == null || !locale.equals(sCachedLocale) || !times.equals(sCachedTimes)) {
            sCached = build(context);
            sCachedLocale = locale;
            sCachedTimes = times;
        }
        return sCached;
    }

    /** What decides the rows shown only at times, as one word: the index is built anew when it changes. */
    @NonNull
    private static String times(@NonNull Context context) {
        return (com.termux.ai.AgentAnswers.configurable(context) ? "a" : "-")
            + (com.termux.ai.TaiSpeechModels.dictatesHere(context.getApplicationContext()) ? "d" : "-")
            + (tidiesDictation(context) ? "t" : "-");
    }

    private static boolean tidiesDictation(@NonNull Context context) {
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(context.getApplicationContext(), true);
        return prefs == null || prefs.isInAppKeyboardVoicePolishEnabled();
    }

    /**
     * Builds the index of every screen in the tree. A screen the build leaves out is skipped. The
     * command palette calls this off the main thread, so a row's constructor may not count on it.
     */
    @NonNull
    public static SettingsSearchIndex build(@NonNull Context context) {
        List<Entry> entries = new ArrayList<>();
        for (SettingsTree.Screen screen : SettingsTree.screens()) {
            if (!availableInThisBuild(screen)) continue;
            List<SettingsTree.Screen> path = SettingsTree.path(screen.className);
            StringBuilder trail = new StringBuilder();
            for (int i = 0; i < path.size() - 1; i++) {
                if (trail.length() > 0) trail.append(PATH_SEPARATOR);
                trail.append(context.getString(path.get(i).titleRes));
            }
            String pageTitle = context.getString(screen.titleRes);
            String parentTrail = trail.length() == 0 ? context.getString(R.string.title_activity_termux_settings) : trail.toString();
            entries.add(new Entry(pageTitle, null, parentTrail, screen.className, null, screen.section));
            if (screen.xmlRes == 0) continue;
            String rowTrail = trail.length() == 0 ? pageTitle : trail + PATH_SEPARATOR + pageTitle;
            try {
                // A store that writes nothing: attaching the rows sets their defaults, which must
                // not land in the real preferences just because someone searched.
                PreferenceManager manager = new PreferenceManager(context);
                manager.setPreferenceDataStore(NO_WRITES);
                PreferenceScreen inflated = manager.inflateFromResource(context, screen.xmlRes, null);
                if (inflated != null) collect(inflated, rowTrail, screen, entries);
            } catch (Exception e) {
                // One XML that cannot inflate here costs its rows, not the whole search.
            }
        }
        return new SettingsSearchIndex(withoutDoors(entries));
    }

    /**
     * A row with the title of a page under its own page is that page's door (Settings › AI's "Read
     * aloud" row, set from code): the two are one result, the page, found by the row's words too.
     */
    @NonNull
    private static List<Entry> withoutDoors(@NonNull List<Entry> entries) {
        java.util.Map<String, Integer> pages = new java.util.HashMap<>();
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (entry.key != null) continue;
            List<SettingsTree.Screen> path = SettingsTree.path(entry.screenClass);
            if (path.size() > 1) pages.put(path.get(path.size() - 2).className + '\n' + entry.title, i);
        }
        List<Entry> out = new ArrayList<>(entries);
        java.util.Set<Entry> doors = new java.util.HashSet<>();
        for (Entry entry : entries) {
            Integer at = entry.key == null ? null : pages.get(entry.screenClass + '\n' + entry.title);
            if (at == null) continue;
            Entry page = out.get(at);
            String words = page.summaryLower.isEmpty() ? entry.summaryLower : page.summaryLower + " " + entry.summaryLower;
            out.set(at, new Entry(page.title, words, page.breadcrumb, page.screenClass, null, page.section));
            doors.add(entry);
        }
        out.removeAll(doors);
        return out;
    }

    /**
     * Rows a page hides, on every phone or on one that lacks their feature, so a result never
     * points at nothing. The clipboard page's engine row is always hidden: Settings offers it as
     * Terminal core on the Workspace page.
     */
    private static boolean hiddenOnThisPhone(@NonNull Context context, @Nullable String key) {
        return "terminal_engine".equals(key)
            // Dictation's page has them while a speech model on this phone takes dictation.
            || (("speech_model_accelerator".equals(key) || "speech_model_idle_unload".equals(key))
                && !com.termux.ai.TaiSpeechModels.dictatesHere(context.getApplicationContext()))
            || (("terminal_retro_effect".equals(key) || "terminal_retro_strength".equals(key)
                || "terminal_retro_controls".equals(key)
                || "terminal_retro_curve".equals(key) || "terminal_retro_assistant".equals(key)
                || "terminal_screen_events".equals(key)
                || "terminal_retro_composite".equals(key))
                && !com.termux.app.terminal.PaneRetroEffect.available())
            || ("terminal_clipboard_read_reset".equals(key)
                && !com.termux.terminal.TerminalEngine.isAvailable())
            || ("linux_display_backend".equals(key) && !com.termux.app.wayland.WaylandSupport.available());
    }

    /** Whether a section its page shows only at times is on it now. */
    private static boolean hasRowsNow(@NonNull Preference section, @NonNull SettingsTree.Screen screen) {
        String key = section.getKey();
        if ("tai_assistant_category".equals(key)) return com.termux.ai.AgentAnswers.configurable(section.getContext());
        // Tidy dictation's page is its switch alone while that is off.
        if (screen.className.endsWith(".TidyDictationPreferencesFragment")
            && ("tai_runs_on".equals(key) || "tidy_settings_category".equals(key))) {
            return tidiesDictation(section.getContext());
        }
        return true;
    }

    /** Reads give the default; writes go nowhere. */
    private static final androidx.preference.PreferenceDataStore NO_WRITES = new androidx.preference.PreferenceDataStore() {
        @Override public void putString(String key, @Nullable String value) {}
        @Override public void putStringSet(String key, @Nullable java.util.Set<String> values) {}
        @Override public void putInt(String key, int value) {}
        @Override public void putLong(String key, long value) {}
        @Override public void putFloat(String key, float value) {}
        @Override public void putBoolean(String key, boolean value) {}
        // With a store every row reads its initial value, default or not; a multi-select without
        // one would be handed null.
        @Nullable
        @Override public java.util.Set<String> getStringSet(String key, @Nullable java.util.Set<String> defValues) {
            return defValues != null ? defValues : new java.util.HashSet<>();
        }
    };

    private static boolean availableInThisBuild(@NonNull SettingsTree.Screen screen) {
        if (com.termux.BuildConfig.X11_SERVER) return true;
        for (SettingsTree.Screen step : SettingsTree.path(screen.className)) {
            if (step.className.endsWith(".X11DisplayPreferencesFragment")) return false;
        }
        return true;
    }

    private static void collect(@NonNull PreferenceGroup group, @NonNull String breadcrumb,
                                @NonNull SettingsTree.Screen screen, @NonNull List<Entry> out) {
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference row = group.getPreference(i);
            if (row instanceof PreferenceGroup) {
                // A section hidden in the XML is not offered, so neither are its rows.
                if (!row.isVisible() || !hasRowsNow(row, screen)) continue;
                // A section header is not a destination; its rows are. One with search terms of its
                // own is: a list its page fills in, found by those words and by its heading.
                String listTerms = row.peekExtras() == null ? null : row.peekExtras().getString("search_terms");
                if (listTerms != null && row.getTitle() != null && row.getKey() != null) {
                    out.add(new Entry(row.getTitle().toString(), listTerms, listTerms, breadcrumb, screen.className,
                        row.getKey(), screen.section));
                }
                collect((PreferenceGroup) row, breadcrumb, screen, out);
                continue;
            }
            if (row instanceof SettingsSearchPreference) continue;
            // A row that opens another page of the tree is found as that page.
            if (row.getFragment() != null && SettingsTree.find(row.getFragment()) != null) continue;
            CharSequence title = row.getTitle();
            if (title == null || title.length() == 0 || !row.isVisible()) continue;
            if (hiddenOnThisPhone(row.getContext(), row.getKey())) continue;
            CharSequence summary = summaryWords(row);
            // An <extra android:name="search_terms"> in the XML: words a row is found by without
            // showing them, such as a feature's old name. Matched as summary words.
            String terms = row.peekExtras() == null ? null : row.peekExtras().getString("search_terms");
            String searchable = summary == null ? terms
                : terms == null ? summary.toString() : summary + " " + terms;
            out.add(new Entry(title.toString(), searchable, terms, breadcrumb,
                screen.className, row.getKey(), screen.section));
        }
    }

    /**
     * The words a row's summary offers: a switch that says what it gives on and gives up off is
     * found by both, whichever way it is set.
     */
    @Nullable
    static CharSequence summaryWords(@NonNull Preference row) {
        if (row instanceof androidx.preference.TwoStatePreference) {
            androidx.preference.TwoStatePreference twoState = (androidx.preference.TwoStatePreference) row;
            CharSequence on = twoState.getSummaryOn();
            CharSequence off = twoState.getSummaryOff();
            if (on != null || off != null) {
                if (on == null) return off;
                if (off == null || off.toString().contentEquals(on)) return on;
                return on + " " + off;
            }
        }
        return row.getSummary();
    }

}
