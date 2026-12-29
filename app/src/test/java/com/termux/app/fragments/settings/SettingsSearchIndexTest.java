package com.termux.app.fragments.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** F1's index: every screen of the tree and its rows, ranked with the searched-from section first. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.Q, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class SettingsSearchIndexTest {

    private static final String PAGES = "com.termux.app.fragments.settings.termux.";

    private static SettingsSearchIndex index() {
        return SettingsSearchIndex.build(RuntimeEnvironment.getApplication());
    }

    @Test
    public void everyScreenIsIndexedAsAPageAndEveryXmlScreenByItsRows() {
        List<SettingsSearchIndex.Entry> entries = index().entries();
        Set<String> pages = new HashSet<>();
        Set<String> withRows = new HashSet<>();
        for (SettingsSearchIndex.Entry entry : entries) {
            if (entry.key == null && pages.add(entry.screenClass)) continue;
            withRows.add(entry.screenClass);
        }
        for (SettingsTree.Screen screen : SettingsTree.screens()) {
            assertTrue("page " + screen.className, pages.contains(screen.className));
            if (screen.xmlRes != 0) {
                assertTrue("rows of " + screen.className, withRows.contains(screen.className));
            }
        }
    }

    @Test
    public void everyIndexedRowLandsOnTheVeryPageThatHoldsIt() {
        // A row's link must not be sent elsewhere by the old-link redirect.
        for (SettingsSearchIndex.Entry entry : index().entries()) {
            if (entry.key == null) continue;
            assertEquals(entry.title + " (" + entry.key + ")", entry.screenClass,
                SettingsTree.redirect(entry.screenClass, entry.key));
        }
    }

    @Test
    public void rowsAreFoundOnThePagesTheyMovedTo() {
        SettingsSearchIndex index = index();
        assertFirst(index, "keep clear of the camera", PAGES + "StatusBarPreferencesFragment",
            "status_bar_cutout_mode");
        assertFirst(index, "tools that follow", PAGES + "TuiAppThemesPreferencesFragment",
            "theme_templates_enabled");
        assertFirst(index, "start in", PAGES + "GeneralPreferencesFragment", "app_launcher_start_in");
        assertFirst(index, "linux apps", PAGES + "X11DisplayPreferencesFragment", null);
        assertFirst(index, "keyboard style", PAGES + "KeyboardColorSchemeFragment", null);
    }

    /** A row its page shows only at times is still found: the page hides it in code, not in its XML. */
    @Test
    public void useFirstIsFoundThoughItsPageShowsItOnlyWithTwoModels() {
        boolean found = false;
        for (SettingsSearchIndex.Entry entry : index().entries()) {
            if ("tai_remote_routing_row".equals(entry.key)) found = true;
        }
        assertTrue(found);
    }

    /** Settings › AI's row for a feature and the feature's page are one result: the page, found by the row's words. */
    @Test
    public void aFeaturesRowAndItsPageAreOneResult() {
        SettingsSearchIndex index = index();
        int named = 0;
        for (SettingsSearchIndex.Entry entry : index.entries()) {
            if (entry.title.equals("Read aloud") && entry.breadcrumb.equals("AI")) named++;
            assertFalse("the row gave way to the page", "tai_read_aloud".equals(entry.key));
            assertFalse("tai_feature_tidy_dictation".equals(entry.key));
        }
        assertEquals(1, named);
        assertFirst(index, "reads text out loud", PAGES + "ReadAloudPreferencesFragment", null);
        assertFirst(index, "cleans up what you said", PAGES + "TidyDictationPreferencesFragment", null);
    }

    /**
     * What a feature runs on is a list its page makes: found by its heading and by "model", and
     * Dictation's by the name of the Speech engine row it took over.
     */
    @Test
    public void aFeaturesListIsFoundThoughItsRowsAreMadeOnThePage() {
        SettingsSearchIndex index = index();
        assertFirst(index, "speech engine", PAGES + "KeyboardVoicePreferencesFragment", "tai_runs_on");
        Set<String> pages = new HashSet<>();
        for (SettingsSearchIndex.Entry hit : search(index, "model")) {
            if ("tai_runs_on".equals(hit.key)) pages.add(hit.screenClass.substring(PAGES.length()));
        }
        assertEquals(new HashSet<>(java.util.Arrays.asList("AssistantPreferencesFragment", "KeyboardVoicePreferencesFragment",
            "TidyDictationPreferencesFragment", "ReadAloudPreferencesFragment", "AppCategoriesAiPreferencesFragment",
            "SearchByMeaningPreferencesFragment")), pages);
        // The rows under it that are there only at times start hidden, so no result points at nothing.
        for (SettingsSearchIndex.Entry entry : index.entries()) {
            assertFalse("tai_runs_on_processor".equals(entry.key));
            assertFalse("tai_runs_on_check".equals(entry.key));
        }
    }

    /**
     * Rows a page shows only at times are results only then: Dictation's rows about a model of the
     * phone's while one takes dictation, Tidy dictation's list and level while its switch is on.
     */
    @Test
    public void rowsAPageShowsOnlyAtTimesAreResultsOnlyThen() {
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(RuntimeEnvironment.getApplication());
        prefs.setInAppKeyboardVoicePolishEnabled(false);
        Set<String> off = new HashSet<>();
        for (SettingsSearchIndex.Entry entry : index().entries()) off.add(entry.screenClass.substring(entry.screenClass.lastIndexOf('.') + 1) + '#' + entry.key);
        // No speech model is here: Android takes dictation.
        assertFalse(off.contains("KeyboardVoicePreferencesFragment#speech_model_accelerator"));
        assertFalse(off.contains("KeyboardVoicePreferencesFragment#speech_model_idle_unload"));
        assertTrue("the list is always there", off.contains("KeyboardVoicePreferencesFragment#tai_runs_on"));
        assertTrue(off.contains("TidyDictationPreferencesFragment#keyboard_voice_polish"));
        assertFalse(off.contains("TidyDictationPreferencesFragment#keyboard_voice_polish_level"));
        assertFalse(off.contains("TidyDictationPreferencesFragment#tai_runs_on"));

        // The index every search box shares is the one built before the switch went on, until it does.
        boolean kept = false;
        for (SettingsSearchIndex.Entry entry : SettingsSearchIndex.get(RuntimeEnvironment.getApplication()).entries()) {
            kept |= "keyboard_voice_polish_level".equals(entry.key);
        }
        assertFalse(kept);
        prefs.setInAppKeyboardVoicePolishEnabled(true);
        for (SettingsSearchIndex.Entry entry : SettingsSearchIndex.get(RuntimeEnvironment.getApplication()).entries()) {
            kept |= "keyboard_voice_polish_level".equals(entry.key);
        }
        assertTrue("the kept index is made again when what a page shows changes", kept);
        Set<String> on = new HashSet<>();
        for (SettingsSearchIndex.Entry entry : index().entries()) on.add(entry.screenClass.substring(entry.screenClass.lastIndexOf('.') + 1) + '#' + entry.key);
        assertTrue(on.contains("TidyDictationPreferencesFragment#keyboard_voice_polish_level"));
        assertTrue(on.contains("TidyDictationPreferencesFragment#tai_runs_on"));
    }

    /** A switch that says what it gives on and gives up off is found by the words of either. */
    @Test
    public void aSwitchIsFoundByWhatItGivesAndWhatItGivesUp() {
        SettingsSearchIndex index = index();
        assertNotNull("on words", firstRow(search(index, "must send the bearer token"), "Require API token"));
        assertNotNull("off words", firstRow(search(index, "accepted without a token"), "Require API token"));
    }

    /**
     * The old Look page's rows live in the Appearance editor now (spec §4). Each is still found by
     * its title, and the hit names the Appearance door, which opens the editor.
     */
    @Test
    public void everyFormerLookRowIsStillASearchHitThatOpensTheEditor() {
        SettingsSearchIndex index = index();
        String door = PAGES + "TermuxStylePreferencesFragment";
        assertTrue(SettingsTree.find(door).door);
        String[][] rows = {
            {"app theme", "theme_mode"},
            {"wallpaper colors", "terminal_dynamic_colors_enabled"},
            {"terminal contrast", "terminal_contrast_level"},
            {"widgets on glass", "widgets_on_glass"},
            {"monochrome icons", "app_launcher_bw_icons"},
            {"icon pack", "app_launcher_icon_pack_package"},
            {"pinned-app icon pack", "app_launcher_pinned_icon_pack_package"},
        };
        for (String[] row : rows) assertHit(index, row[0], door, row[1]);
        // The rows the editor's cards hold since #289: Settings keeps one home per setting.
        String[][] moved = {
            {"icon size", "app_launcher_home_icon_scale"},
            {"label size", "app_launcher_home_label_size"},
            {"two-line labels", "app_launcher_home_label_two_lines"},
            {"label shadow", "app_launcher_home_label_shadow"},
            {"folder density", "app_launcher_home_folder_density"},
            {"widget numerals", "app_launcher_builtin_widget_style"},
            {"page bar", "app_launcher_home_page_indicator"},
            {"wallpaper scrolls", "wallpaper_parallax"},
            {"12-hour time", "top_pane_clock_am_pm"},
            {"cpu usage", "status_widget_cpu"},
            {"gpu", "status_widget_gpu"},
            {"text size button", "status_widget_font_toggle"},
            {"memory usage", "status_widget_ram"},
            {"battery", "status_widget_battery"},
            {"fahrenheit", "status_widget_weather_fahrenheit"},
            {"cursor trail", "terminal_cursor_trail_style"},
            {"split-pane controls", "split_pane_controls"},
            {"automatic tiling", "pane_dwindle_default"},
            {"focus active pane", "pane_focus_grows"},
            {"floating keyboard width", "in_app_keyboard_floating_width"},
            {"floating keyboard height", "in_app_keyboard_floating_height"},
        };
        for (String[] row : moved) assertHit(index, row[0], door, row[1]);
        // Its own control in Settings again, with a sample (#533).
        assertHit(index, "font size", PAGES + "TermuxFontsPreferencesFragment", "fonts_size");
        assertHit(index, "wallpaper", door, "use_system_wallpaper");
        assertHit(index, "appearance", door, null);
    }

    /**
     * The clipboard page always hides its engine row (Settings offers Terminal core instead), so
     * the search never lands on that page for it (emulator, 2026-12-13).
     */
    @Test
    public void theHiddenEngineRowIsNoHit() {
        for (SettingsSearchIndex.Entry entry : index().entries()) {
            assertFalse("terminal_engine".equals(entry.key));
        }
    }

    /** The rows {@code query} finds, best first, by the rule Settings' search ranks with. */
    static List<SettingsSearchIndex.Entry> search(SettingsSearchIndex index, String query) {
        String[] words = query.split(" ");
        String singular = SettingsSearchRank.singularOf(query);
        List<SettingsSearchIndex.Entry> hits = new ArrayList<>();
        Map<SettingsSearchIndex.Entry, Integer> ranks = new HashMap<>();
        for (SettingsSearchIndex.Entry entry : index.entries()) {
            int rank = SettingsSearchRank.of(entry.titleLower, entry.summaryLower, query, singular, words);
            if (rank < 0) continue;
            ranks.put(entry, 2 * rank + (entry.key == null ? 0 : 1));
            hits.add(entry);
        }
        hits.sort(Comparator.comparing(ranks::get));
        return hits;
    }

    private static void assertHit(SettingsSearchIndex index, String query, String page, String key) {
        for (SettingsSearchIndex.Entry hit : search(index, query)) {
            if (hit.screenClass.equals(page) && (key == null ? hit.key == null : key.equals(hit.key))) return;
        }
        throw new AssertionError(query + " finds no " + key + " on " + page);
    }

    private static SettingsSearchIndex.Entry firstRow(List<SettingsSearchIndex.Entry> hits, String title) {
        for (SettingsSearchIndex.Entry hit : hits) if (hit.title.equals(title)) return hit;
        throw new AssertionError("no " + title);
    }

    private static void assertFirst(SettingsSearchIndex index, String query, String page, String key) {
        List<SettingsSearchIndex.Entry> hits = search(index, query);
        assertFalse(query, hits.isEmpty());
        assertEquals(query, page, hits.get(0).screenClass);
        assertEquals(query, key, hits.get(0).key);
    }
}
