package com.termux.app.help;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;


import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.termux.app.page.PageKind;

/** The one catalogue the whole help centre reads: complete, stable and self-consistent. */
public class HelpTopicsTest {

    /**
     * Every target id {@code HelpTargets.measure()} can emit that a topic is bound to, per place.
     * The Dock is one bar with one view, boxed once on every place; the window marks, the status
     * items and the keys in it have no view of their own, so their topics are read, not pointed at.
     */
    private static final List<String> TERMINAL_TARGETS = Arrays.asList("dock", "settings",
        "divider", "az", "prefix", "space");
    private static final List<String> DISPLAY_TARGETS = Arrays.asList("dock", "settings", "scale",
        "touchpad");
    private static final List<String> WIDGETS_TARGETS = Arrays.asList("dock", "widget", "empty");
    /** The Assistant page has no controls of its own yet (ADR 0022); the Dock stands under it. */
    private static final List<String> ASSISTANT_TARGETS = Arrays.asList("dock");

    /** The forty-five topics of the guide, by group, in the order the guide lists them. */
    private static final List<String> THE_GUIDE = Arrays.asList(
        "places", "corners", "palette", "stats",
        "dock", "az", "organize_apps", "widget", "pages",
        "copy_paste", "mouse_mode", "find_text", "hierarchy", "pictures", "text_size",
        "keyboard_swipe", "keyboard", "keys", "shortcuts", "space",
        "settings", "voice", "clipboard",
        "panes", "float_pane", "move_panes", "windows", "workspaces",
        "appearance_editor", "themes",
        "tlstore", "on_device_ai",
        "scale", "display_apps", "display_keys", "gui_apps", "touchpad",
        "fix_keyboard", "fix_dock", "fix_action", "fix_shortcuts", "fix_stats", "fix_display",
        "fix_process_limit", "fix_support");

    private static List<String> targetsOf(PageKind place) {
        switch (place) {
            case TERMINAL: return TERMINAL_TARGETS;
            // A Linux window takes the display window's help place (Linux apps).
            case DISPLAY:
            case LINUX: return DISPLAY_TARGETS;
            case ASSISTANT: return ASSISTANT_TARGETS;
            default: return WIDGETS_TARGETS;
        }
    }

    private List<String> ids(PageKind place) {
        List<String> ids = new ArrayList<>();
        for (HelpTopics.Entry entry : HelpTopics.forPlace(place)) ids.add(entry.id);
        return ids;
    }

    @Test public void everyTopicCarriesAGroupAKindAndItsThreeSentences() {
        assertFalse(HelpTopics.all().isEmpty());
        for (HelpTopics.Entry entry : HelpTopics.all()) {
            assertNotNull(entry.id);
            assertFalse(entry.id.isEmpty());
            assertNotNull(entry.id, entry.group);
            assertNotNull(entry.id, entry.kind);
            assertNotEquals(entry.id, 0, entry.titleRes);
            assertNotEquals(entry.id, 0, entry.summaryRes);
            assertNotEquals(entry.id, 0, entry.actionRes);
            assertNotEquals(entry.id, 0, entry.group.labelRes);
            assertNotEquals(entry.id, 0, entry.group.sectionRes);
            assertTrue(entry.id, entry.stepsRes.size() <= 3);
            for (int step : entry.stepsRes) assertNotEquals(entry.id, 0, step);
        }
    }

    @Test public void idsAreUniqueAcrossTheWholeCatalogue() {
        List<String> ids = new ArrayList<>();
        for (HelpTopics.Entry entry : HelpTopics.all()) ids.add(entry.id);
        assertEquals(ids.size(), new HashSet<>(ids).size());
        for (String id : ids) assertNotNull(id, HelpTopics.entry(id));
        assertNull(HelpTopics.entry("nothing_by_this_name"));
        assertNull(HelpTopics.entry((String) null));
    }

    @Test public void theGuideIsTheFortyFiveTopicsInTheirGroups() {
        List<String> ids = new ArrayList<>();
        for (HelpTopics.Entry entry : HelpTopics.all()) ids.add(entry.id);
        assertEquals(THE_GUIDE, ids);
        for (String gone : new String[] {"hold_terminal", "start", "setup", "base_values",
            "distro_apps"}) {
            assertNull(gone, HelpTopics.entry(gone));
        }
        assertEquals(Arrays.asList("tlstore", "on_device_ai"),
            idsOf(HelpTopics.inGroup(HelpTopics.Group.TOOLS)));
        assertEquals("GUI apps lives with the Linux display", HelpTopics.Group.DISPLAY,
            HelpTopics.entry("gui_apps").group);
    }

    private static List<String> idsOf(List<HelpTopics.Entry> entries) {
        List<String> ids = new ArrayList<>();
        for (HelpTopics.Entry entry : entries) ids.add(entry.id);
        return ids;
    }

    @Test public void theEightSectionsAreAllAuthoredAndTheLastOneIsTwoShelves() {
        for (HelpTopics.Group group : HelpTopics.Group.values()) {
            assertFalse(group.name(), HelpTopics.inGroup(group).isEmpty());
        }
        // Linux display and Something missing? are one section of the guide, read as two lists.
        assertEquals(HelpTopics.Group.DISPLAY.sectionRes, HelpTopics.Group.MISSING.sectionRes);
        assertNotEquals(HelpTopics.Group.DISPLAY.labelRes, HelpTopics.Group.MISSING.labelRes);
        assertEquals(9, HelpTopics.Group.values().length);
        assertEquals(45, HelpTopics.all().size());
    }

    @Test public void theCatalogueIsListedGroupByGroup() {
        int group = -1;
        Set<Integer> seen = new HashSet<>();
        for (HelpTopics.Entry entry : HelpTopics.all()) {
            if (entry.group.ordinal() == group) continue;
            group = entry.group.ordinal();
            assertTrue(entry.id + " reopens its group", seen.add(group));
        }
    }

    @Test public void onlyTheSomethingMissingShelfIsFixes() {
        for (HelpTopics.Entry entry : HelpTopics.all()) {
            assertEquals(entry.id, entry.group == HelpTopics.Group.MISSING
                ? HelpTopics.Kind.FIX : HelpTopics.Kind.GUIDE, entry.kind);
        }
        assertFalse(HelpTopics.inGroup(HelpTopics.Group.MISSING).isEmpty());
    }

    @Test public void everyTargetTheLauncherMeasuresHasExactlyOneTopicOnThatPlace() {
        for (PageKind place : PageKind.values()) {
            for (String targetId : targetsOf(place)) {
                HelpTopics.Entry entry = HelpTopics.forTarget(place, targetId);
                assertNotNull(place + "/" + targetId, entry);
                assertEquals(targetId, entry.targetId);
                int bound = 0;
                for (HelpTopics.Entry other : HelpTopics.forPlace(place)) {
                    if (targetId.equals(other.targetId)) bound++;
                }
                assertEquals(place + "/" + targetId, 1, bound);
            }
        }
    }

    @Test public void aTopicIsBoundOnlyToPlacesThatMeasureItsTarget() {
        for (HelpTopics.Entry entry : HelpTopics.all()) {
            if (entry.targetId == null) {
                assertTrue(entry.id, entry.places.isEmpty());
                continue;
            }
            assertFalse(entry.id, entry.places.isEmpty());
            for (PageKind place : entry.places) {
                assertTrue(entry.id + " on " + place, targetsOf(place).contains(entry.targetId));
            }
        }
    }

    @Test public void theSameControlOnSeveralPlacesIsOneTopic() {
        // The cog sits on the in-app keyboard, which the Widgets page keeps down.
        HelpTopics.Entry settings = HelpTopics.entry("settings");
        assertTrue(settings.onPlace(PageKind.TERMINAL));
        assertTrue(settings.onPlace(PageKind.DISPLAY));
        assertEquals(settings, HelpTopics.forTarget(PageKind.TERMINAL, "settings"));
        assertEquals(settings, HelpTopics.forTarget(PageKind.DISPLAY, "settings"));
        assertNull(HelpTopics.forTarget(PageKind.HOME, "settings"));
    }

    @Test public void theDockIsBoxedOnEveryPlace() {
        for (PageKind place : PageKind.values()) {
            assertEquals(place.name(), "dock", HelpTopics.forTarget(place, "dock").id);
        }
    }

    @Test public void theControlsThatWentWithOnePointXAreNoLongerTargets() {
        // The page border, the keyboard's pill, the corner tab, the status widgets, the window
        // chips and the extra keys row are gone from the 2.0 desktop.
        for (PageKind place : PageKind.values()) {
            for (String gone : new String[] {"border", "keyboard_grabber", "corners", "stats",
                "windows", "keys"}) {
                assertNull(place + "/" + gone, HelpTopics.forTarget(place, gone));
            }
        }
        for (String id : new String[] {"places", "keyboard_swipe", "corners", "stats", "windows",
            "keys", "display_apps"}) {
            assertNull(id + " is read, not pointed at", HelpTopics.entry(id).targetId);
        }
    }

    @Test public void everyPlacesCatalogueIsTheTopicsWhoseControlItHas() {
        assertEquals(6, HelpTopics.sizeFor(PageKind.TERMINAL));
        assertEquals(4, HelpTopics.sizeFor(PageKind.DISPLAY));
        assertEquals(3, HelpTopics.sizeFor(PageKind.HOME));
        assertEquals(1, HelpTopics.sizeFor(PageKind.ASSISTANT));
        for (PageKind place : PageKind.values()) {
            List<String> ids = ids(place);
            assertEquals(ids.size(), new HashSet<>(ids).size());
            Set<Integer> indices = new HashSet<>();
            for (HelpTopics.Entry entry : HelpTopics.forPlace(place)) {
                assertTrue(entry.id, entry.onPlace(place));
                int index = HelpTopics.identityIndex(place, entry.id);
                assertTrue(entry.id, index >= 0 && index < ids.size());
                assertTrue(entry.id, indices.add(index));
                assertEquals(entry.id, index, HelpTopics.identityIndex(place, entry.targetId));
            }
        }
        assertNull("pinned notifications are gone", HelpTopics.forTarget(PageKind.DISPLAY, "pinned"));
        assertNull("the display has no Set up or Start topic any more",
            HelpTopics.forTarget(PageKind.DISPLAY, "setup"));
        assertNull(HelpTopics.forTarget(PageKind.DISPLAY, "start"));
        assertNull("the session number is gone", HelpTopics.forTarget(PageKind.TERMINAL, "sessions"));
        assertNull(HelpTopics.forTarget(PageKind.TERMINAL, "widget"));
    }

    @Test public void aLookupTakesEitherATopicIdOrATargetId() {
        assertEquals("scale", HelpTopics.entry(PageKind.DISPLAY, "scale").id);
        assertEquals("display_apps", HelpTopics.entry(PageKind.DISPLAY, "display_apps").id);
        assertEquals("pages", HelpTopics.entry(PageKind.HOME, "empty").id);
        assertEquals("hierarchy", HelpTopics.entry(PageKind.TERMINAL, "hierarchy").id);
        assertEquals("shortcuts", HelpTopics.entry(PageKind.TERMINAL, "prefix").id);
        // A topic with no control at all still resolves: it is read, not pointed at.
        assertEquals("copy_paste", HelpTopics.entry(PageKind.HOME, "copy_paste").id);
        assertNull(HelpTopics.entry(PageKind.TERMINAL, "nothing_by_this_name"));
        // A target id names a control on its own place only.
        assertNull(HelpTopics.entry(PageKind.HOME, "divider"));
    }

    @Test public void aGestureIsOfferedOnlyWhereOneIsImplemented() {
        // Only the A-Z scrub and the space bar's swipe up are traced; every other topic offers no
        // Show gesture.
        Set<String> withGesture = new HashSet<>();
        for (HelpTopics.Entry entry : HelpTopics.all()) {
            if (entry.gesture == null) continue;
            withGesture.add(entry.id);
            assertNotNull(entry.id, entry.targetId);
        }
        assertEquals(new HashSet<>(Arrays.asList("space", "az")), withGesture);
        assertEquals(HelpGesture.SWIPE_UP, HelpTopics.entry("space").gesture);
        assertEquals(HelpGesture.SCRUB, HelpTopics.entry("az").gesture);
    }

    @Test public void relatedTopicsAndGlossaryTermsAllExist() {
        for (HelpTopics.Entry entry : HelpTopics.all()) {
            for (String relatedId : entry.relatedIds) {
                assertNotEquals(entry.id, entry.id, relatedId);
                assertNotNull(entry.id + " -> " + relatedId, HelpTopics.entry(relatedId));
            }
            for (String termId : entry.termIds) {
                assertNotNull(entry.id + " -> " + termId, HelpGlossary.term(termId));
            }
            assertEquals(entry.id, new HashSet<>(entry.relatedIds).size(), entry.relatedIds.size());
        }
    }

    @Test public void aHiddenControlSaysHowToBringItBackAndTheRestDoNotPretendTo() {
        // A topic with no control of its own says how to bring something back only when that
        // something is an item of the Dock, which edit mode puts back.
        Set<String> dockItems = new HashSet<>(Arrays.asList("stats", "keys", "windows",
            "display_apps"));
        for (HelpTopics.Entry entry : HelpTopics.all()) {
            if (entry.targetId == null && !dockItems.contains(entry.id)) {
                assertEquals(entry.id, 0, entry.revealRes);
            }
        }
        assertNotEquals(0, HelpTopics.entry("space").revealRes);
        assertNotEquals(0, HelpTopics.entry("dock").revealRes);
        // An action that changes a mode or a layout says how to come back out of it.
        assertNotEquals(0, HelpTopics.entry("mouse_mode").wayBackRes);
        assertNotEquals(0, HelpTopics.entry("float_pane").wayBackRes);
        assertNotEquals(0, HelpTopics.entry("appearance_editor").wayBackRes);
    }

    @Test public void everyTopicIsSearchableAndTheOnesWithPagesPointAtRealFiles() {
        int withAliases = 0;
        for (HelpTopics.Entry entry : HelpTopics.all()) {
            if (entry.aliasesRes != 0) withAliases++;
            if (entry.docPath == null) continue;
            assertTrue(entry.id + ": " + entry.docPath, entry.docPath.endsWith(".md")
                || entry.docPath.contains(".md#"));
            assertFalse(entry.id, entry.docPath.startsWith("/"));
        }
        assertEquals("every topic carries aliases", HelpTopics.all().size(), withAliases);
    }
}
