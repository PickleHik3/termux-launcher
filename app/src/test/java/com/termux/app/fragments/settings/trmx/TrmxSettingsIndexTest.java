package com.termux.app.fragments.settings.trmx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.shared.termux.settings.registry.SettingDeclarations;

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
    public void aSettingIsFoundByItsTitleInItsGroup() {
        TrmxSettingsSearch.Entry hit = first(TrmxSettingsIndex.build(context), "scrollback");
        assertEquals(SettingDeclarations.TERMINAL_SCROLLBACK.id, hit.id);
        assertEquals(TrmxSettingsTree.Group.WORKSPACE, hit.group);
    }

    @Test
    public void homesIconRowsTheAiPageAndTheFreeAssistantAreFoundWhereTheyStand() {
        TrmxSettingsSearch search = TrmxSettingsIndex.build(context);
        TrmxSettingsSearch.Entry mono = first(search, "monochrome");
        assertEquals(SettingDeclarations.HOME_MONOCHROME_ICONS.id, mono.id);
        assertEquals(TrmxSettingsTree.Group.HOME, mono.group);
        TrmxSettingsSearch.Entry ai = first(search, "AI page");
        assertEquals(SettingDeclarations.HOME_AI_PAGE.id, ai.id);
        assertEquals(TrmxSettingsTree.Group.HOME, ai.group);
        TrmxSettingsSearch.Entry free = first(search, "free online assistant");
        assertEquals(TrmxSettingsTree.FREE_ASSISTANT_PAGE, free.page);
        assertEquals(TrmxSettingsTree.Group.AI, free.group);
        TrmxSettingsSearch.Entry keyboard = first(search, "phone's keyboard");
        assertEquals(com.termux.app.settings.InputMethodAdapter.ID, keyboard.id);
        assertEquals(TrmxSettingsTree.Group.KEYBOARD, keyboard.group);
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
    public void aCardRowIsFoundAsEditModeOnItsCard() {
        TrmxSettingsSearch.Entry pack = null;
        for (TrmxSettingsSearch.Entry entry : TrmxSettingsIndex.build(context).search("icon pack", 20)) {
            if (entry.kind == TrmxSettingsSearch.Kind.EDIT_MODE && entry.breadcrumb.startsWith("Home")) pack = entry;
        }
        assertNotNull(pack);
        assertEquals("GLOBAL", pack.card);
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
        java.util.Map<String, String> cards = new java.util.HashMap<>();
        for (TrmxSettingsSearch.Entry hit : hits) {
            if (hit.kind == TrmxSettingsSearch.Kind.EDIT_MODE) cards.put(hit.id, hit.card);
        }
        assertEquals("BAR", cards.get("look.control-bar.opacity"));
        assertEquals("KEYBOARD", cards.get("look.keyboard.opacity"));
        assertEquals("WINDOWS", cards.get("look.windows.opacity"));
        for (TrmxSettingsSearch.Entry hit : hits) {
            if (hit.kind != TrmxSettingsSearch.Kind.EDIT_MODE) continue;
            assertTrue(hit.breadcrumb, hit.breadcrumb.startsWith("Edit mode"));
            // A hit opens the launcher's edit mode on that card, through the one door.
            assertEquals(com.termux.app.editmode.EditModeController.Card.valueOf(hit.card),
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
