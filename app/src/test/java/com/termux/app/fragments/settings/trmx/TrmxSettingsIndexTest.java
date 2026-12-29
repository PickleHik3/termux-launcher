package com.termux.app.fragments.settings.trmx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import com.termux.app.editmode.EditModeController;
import com.termux.app.editmode.EditModeDoor;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.List;

/** The search built from Trmx's tree reaches every row Trmx shows, and nothing that retired. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TrmxSettingsIndexTest {

    private final Context context = RuntimeEnvironment.getApplication();

    private TrmxSettingsSearch.Entry first(TrmxSettingsSearch search, String query) {
        List<TrmxSettingsSearch.Entry> hits = search.search(query, 5);
        assertFalse("no hit for " + query, hits.isEmpty());
        return hits.get(0);
    }

    @Test
    public void everyShownSettingRowAndLinkIsFound() {
        TrmxSettingsSearch search = TrmxSettingsIndex.build(context);
        for (TrmxSettingsTree.Group group : TrmxSettingsTree.groups()) {
            if (!TrmxSettings.shows(context, group)) continue;
            boolean groupFound = false;
            for (TrmxSettingsSearch.Entry entry : search.entries()) {
                groupFound |= entry.kind == TrmxSettingsSearch.Kind.GROUP && entry.group == group;
            }
            assertTrue(group + " is not found", groupFound);
            for (TrmxSettingsTree.Item item : TrmxSettingsTree.items(group)) {
                if (item.kind == TrmxSettingsTree.Item.Kind.HEADING) continue;
                // Home's helper line is a hint shown while a gesture's action needs a helper, no setting.
                if ("home_gestures_helper".equals(item.id)) continue;
                // A row this build has no use for (Linux apps without the X server) is not offered.
                if (!TrmxSettings.has(context, item.need)) continue;
                boolean found = false;
                for (TrmxSettingsSearch.Entry entry : search.entries()) {
                    if (item.kind == TrmxSettingsTree.Item.Kind.CARD) {
                        // A card row is found as edit mode on its card, under its group.
                        found |= entry.kind == TrmxSettingsSearch.Kind.EDIT_MODE
                            && item.page.equals(entry.card)
                            && entry.breadcrumb.startsWith(context.getString(group.titleRes));
                    } else if (item.kind == TrmxSettingsTree.Item.Kind.ACTION) {
                        // An action row is found like Tips, by its row key.
                        found |= item.key().equals(entry.id);
                    } else {
                        found |= item.id != null ? item.id.equals(entry.id)
                            : entry.kind == TrmxSettingsSearch.Kind.LINK && item.page.equals(entry.page);
                    }
                }
                assertTrue(item.key() + " is not found", found);
            }
        }
    }

    /**
     * The Assistant links to a setting it may not change by searching Settings for its name. It
     * searched for the English one, which a translated app has nowhere.
     */
    @Test
    public void everySettingTheAssistantLinksToIsFoundInTheAppsLanguage() {
        android.content.res.Configuration german =
            new android.content.res.Configuration(context.getResources().getConfiguration());
        german.setLocale(java.util.Locale.GERMAN);
        Context inGerman = context.createConfigurationContext(german);
        TrmxSettingsSearch search = TrmxSettingsIndex.build(inGerman);
        List<String> lost = new java.util.ArrayList<>();
        int linked = 0;
        for (SettingsRegistry.Entry each : TrmxSettings.registry(context).list()) {
            String id = each.declaration.id;
            int name = TrmxSettings.foundAs(id);
            // It neither offers nor links to its own settings.
            if (each.declaration.mayOffer || name == 0 || id.startsWith("assistant.")) continue;
            // A row this build has no use for is on no page here.
            if (TrmxSettingsTree.setting(id) != null && !TrmxSettings.shows(context, id)) continue;
            linked++;
            boolean found = false;
            for (TrmxSettingsSearch.Entry hit : search.search(inGerman.getString(name), 50)) found |= id.equals(hit.id);
            if (!found) lost.add(id + ": " + inGerman.getString(name));
        }
        assertTrue(linked > 0);
        assertEquals(java.util.Collections.emptyList(), lost);
    }

    /**
     * The AI page switch is a setting of the AI group whose row is on the Assistant's page: found by
     * the words people say for it, once, and opened on that page's row.
     */
    @Test
    public void theAiPageSwitchIsFoundByItsWordsOnTheAssistantsPage() {
        TrmxSettingsSearch search = TrmxSettingsIndex.build(context);
        TrmxSettingsSearch.Entry hit = null;
        for (TrmxSettingsSearch.Entry each : search.search("remove the assistant page", 20)) {
            if (SettingDeclarations.HOME_AI_PAGE.id.equals(each.id)) hit = each;
        }
        assertNotNull("not found by a phrase of the setting's", hit);
        assertEquals(TrmxSettingsSearch.Kind.PAGE_ROW, hit.kind);
        assertEquals("com.termux.app.fragments.settings.termux.AssistantPreferencesFragment", hit.page);
        assertEquals("terl_ai_page", hit.key);
        assertEquals(TrmxSettingsTree.Group.AI, hit.group);
        int rows = 0;
        for (TrmxSettingsSearch.Entry each : search.entries()) if ("terl_ai_page".equals(each.key)) rows++;
        assertEquals("the row is one entry, not also a row of its page", 1, rows);
    }

    @Test
    public void underTerminalEveryHomeHitCarriesTheHomeIsOffNote() {
        TrmxSettings.registry(context).set(com.termux.app.settings.UseAsAdapter.ID,
            com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.USE_AS_TERMINAL);
        int homeHits = 0;
        for (TrmxSettingsSearch.Entry entry : TrmxSettingsIndex.build(context).entries()) {
            if (entry.group != TrmxSettingsTree.Group.HOME) continue;
            homeHits++;
            assertTrue(entry.title + ": " + entry.breadcrumb, entry.breadcrumb.endsWith("Home is off"));
        }
        assertTrue(homeHits > 0);
    }

    @Test
    public void theGestureRowsAreFoundOnGesturesOwnPage() {
        TrmxSettingsSearch search = TrmxSettingsIndex.build(context);
        TrmxSettingsSearch.Entry dock = first(search, "swipe on the dock");
        assertEquals(SettingDeclarations.DOCK_SWIPE_NAVIGATES.id, dock.id);
        assertEquals(TrmxSettingsTree.Group.GESTURES, dock.group);
        // Home's gesture rows and the terminal swipe land on their row of Gestures' own page.
        String[][] rows = {{"swipe on the terminal", "terminal_body_swipe"},
            {"double tap", "app_launcher_home_gesture_double_tap"},
            {"two-finger", "app_launcher_home_gesture_two_finger_up"}};
        for (String[] row : rows) {
            TrmxSettingsSearch.Entry hit = null;
            for (TrmxSettingsSearch.Entry entry : search.search(row[0], 10)) {
                if (row[1].equals(entry.id)) hit = entry;
            }
            assertNotNull(row[0], hit);
            assertEquals(row[0], TrmxSettingsSearch.Kind.SETTING, hit.kind);
            assertEquals(row[0], TrmxSettingsTree.Group.GESTURES, hit.group);
        }
    }

    @Test
    public void theAssistantsOwnPagesAreFoundUnderIt() {
        TrmxSettingsSearch search = TrmxSettingsIndex.build(context);
        TrmxSettingsSearch.Entry readAloud = null;
        for (TrmxSettingsSearch.Entry entry : search.search("read aloud", 10)) {
            if (entry.page != null && entry.page.endsWith("ReadAloudPreferencesFragment")) readAloud = entry;
        }
        assertNotNull(readAloud);
        assertEquals(TrmxSettingsTree.Group.AI, readAloud.group);
        assertTrue(readAloud.breadcrumb, readAloud.breadcrumb.startsWith("AI"));
    }

    /** A page keeps answering to the names it had, which people learned and still type. */
    @Test
    public void dictationIsFoundByItsOldNames() {
        TrmxSettingsSearch search = TrmxSettingsIndex.build(context);
        for (String name : new String[] {"dictation", "voice input", "voice typing", "dictate"})
            assertTrue(name, first(search, name).page.endsWith("KeyboardVoicePreferencesFragment"));
    }

    /**
     * What a feature runs on is a list its page makes, with no row in any XML: the search box finds it
     * by the words its page gave it, Dictation's by the name of the Speech engine row it took over.
     */
    @Test
    public void aFeaturesRunsOnListIsFoundByTheWordsItsPageGaveIt() {
        TrmxSettingsSearch search = TrmxSettingsIndex.build(context);
        TrmxSettingsSearch.Entry engine = first(search, "speech engine");
        assertTrue(engine.page, engine.page.endsWith("KeyboardVoicePreferencesFragment"));
        assertEquals("tai_runs_on", engine.key);
        boolean tidy = false;
        for (TrmxSettingsSearch.Entry each : search.search("model", 60)) {
            tidy |= "tai_runs_on".equals(each.key) && each.page != null && each.page.endsWith("TidyDictationPreferencesFragment");
        }
        assertTrue("Tidy dictation's list is found by \"model\"", tidy);
    }

    @Test
    public void retiredRowsAreNotFound() {
        TrmxSettingsSearch search = TrmxSettingsIndex.build(context);
        for (String retired : new String[] {"Page transition", "Dock style", "Pinned notifications",
                "Adaptive touch accuracy", "Battery in the status bar"}) {
            for (TrmxSettingsSearch.Entry entry : search.search(retired, 40)) {
                assertFalse(retired + " found as " + entry.title + " in " + entry.breadcrumb,
                    entry.title.equalsIgnoreCase(retired));
            }
        }
    }

    @Test
    public void opacityFindsTheBarsKeyboardsAndWindowsControlsEachWithItsCard() {
        List<TrmxSettingsSearch.Entry> hits = TrmxSettingsIndex.build(context).search("opacity", 40);
        java.util.Map<String, EditModeController.Card> cards = new java.util.HashMap<>();
        for (TrmxSettingsSearch.Entry hit : hits) {
            if (hit.kind == TrmxSettingsSearch.Kind.EDIT_MODE) cards.put(hit.id, EditModeDoor.cardOf(hit.card));
        }
        assertEquals(EditModeController.Card.BAR, cards.get("look.control-bar.opacity"));
        assertEquals(EditModeController.Card.KEYBOARD, cards.get("look.keyboard.opacity"));
        assertEquals(EditModeController.Card.WINDOWS, cards.get("look.windows.opacity"));
        for (TrmxSettingsSearch.Entry hit : hits) {
            if (hit.kind != TrmxSettingsSearch.Kind.EDIT_MODE) continue;
            assertTrue(hit.breadcrumb, hit.breadcrumb.startsWith("Edit mode"));
            // A hit opens the launcher's edit mode on that card, through the one door.
            assertEquals(EditModeDoor.cardOf(hit.card),
                com.termux.app.editmode.EditModeControls.cardOf(hit.id));
        }
    }

    @Test
    public void underTerminalAHomeRowIsStillFoundWithItsNote() {
        TrmxSettings.registry(context).set(com.termux.app.settings.UseAsAdapter.ID,
            com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.USE_AS_TERMINAL);
        TrmxSettingsSearch search = TrmxSettingsIndex.build(context);
        TrmxSettingsSearch.Entry home = first(search, "home");
        assertTrue(home.title + ": " + home.breadcrumb, home.breadcrumb.endsWith("Home is off"));
    }
}
