package com.termux.app.launcher.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.data.LauncherCategorySuggestions.Applied;
import com.termux.app.launcher.data.LauncherCategorySuggestions.Change;
import com.termux.app.launcher.drawer.AppDrawerCategoryList;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class LauncherCategorySuggestionsTest {

    private static final AppDrawerCategoryList LIST = AppDrawerCategoryList.defaults();

    /** What the phone shows: Portuguese names, and a few apps. */
    private static final Map<String, String> LABELS = new HashMap<>();
    private static final Map<String, List<String>> APPS = new HashMap<>();
    static {
        LABELS.put("games", "Jogos");
        LABELS.put("entertainment", "Mídia");
        APPS.put("entertainment", Arrays.asList("YouTube", "Netflix", "Spotify"));
        APPS.put("utilities", Arrays.asList("FiiO Control", "Wavelet", "Poweramp", "Clock"));
    }

    private static List<Change> parse(String reply) {
        return LauncherCategorySuggestions.parse(reply, LIST, APPS, LABELS);
    }

    private static List<Change.Type> types(List<Change> changes) {
        List<Change.Type> types = new ArrayList<>();
        for (Change change : changes) types.add(change.type);
        return types;
    }

    @Test public void aReplyWrappedInProseStillYieldsItsChanges() {
        String reply = "Sure! Here are my suggestions:\n```json\n{\"changes\": ["
            + "{\"type\": \"add\", \"name\": \"Audio\", \"description\": \"music players and DACs\", \"after\": \"entertainment\"},"
            + "{\"type\": \"rename\", \"id\": \"information_reading\", \"name\": \"News & Reading\"},"
            + "{\"type\": \"merge\", \"id\": \"shopping_food\", \"into\": \"finance\"}"
            + "]}\n```\nLet me know!";

        List<Change> changes = parse(reply);

        assertEquals(Arrays.asList(Change.Type.ADD, Change.Type.RENAME, Change.Type.MERGE), types(changes));
        assertEquals("entertainment", changes.get(0).after);
        assertEquals("finance", changes.get(2).into);
    }

    @Test public void aDefaultThePhoneIsStillToBeOfferedIsNotSuggestedASecondTime() {
        AppDrawerCategoryList before = AppDrawerCategoryList.restore(
            Collections.singletonList(com.termux.app.launcher.drawer.AppDrawerCategory.UTILITIES),
            Collections.emptyMap(), Collections.emptyList(), Collections.emptyList());
        Map<String, String> labels = Collections.singletonMap("devices_home", "Dispositivos e casa");

        List<Change> changes = LauncherCategorySuggestions.parse("{\"changes\": ["
            + "{\"type\": \"add\", \"name\": \"Personalization\"},"
            + "{\"type\": \"add\", \"name\": \"Dispositivos e casa\"},"
            + "{\"type\": \"add\", \"name\": \"Audio\"}]}", before, APPS, labels);

        assertEquals(1, changes.size());
        assertEquals("Audio", changes.get(0).name);
    }

    @Test public void changesToFixedCategoriesUnknownIdsAndExistingNamesAreDropped() {
        String reply = "{\"changes\": ["
            + "{\"type\": \"rename\", \"id\": \"other\", \"name\": \"Misc\"},"
            + "{\"type\": \"merge\", \"id\": \"linux_apps\", \"into\": \"utilities\"},"
            + "{\"type\": \"rename\", \"id\": \"no_such\", \"name\": \"Stuff\"},"
            + "{\"type\": \"merge\", \"id\": \"finance\", \"into\": \"other\"},"
            + "{\"type\": \"add\", \"name\": \"Games\"},"
            + "{\"type\": \"split\", \"id\": \"utilities\", \"into\": [{\"name\": \"Tools\"}]},"
            + "{\"type\": \"rename\", \"id\": \"games\", \"name\": \"Play\"},"
            + "{\"type\": \"merge\", \"id\": \"games\", \"into\": \"entertainment\"}"
            + "]}";

        List<Change> changes = parse(reply);

        assertEquals(Collections.singletonList(Change.Type.RENAME), types(changes));
        assertEquals("games", changes.get(0).slug);
    }

    @Test public void addsStopAtTheCategoryLimit() {
        StringBuilder reply = new StringBuilder("{\"changes\": [");
        for (int i = 0; i < 10; i++) reply.append(i == 0 ? "" : ",")
            .append("{\"type\": \"add\", \"name\": \"Group ").append(i).append("\"}");
        reply.append("]}");

        int before = LIST.editable().size();
        List<Change> changes = parse(reply.toString());

        assertEquals(LauncherCategorySuggestions.MAX_CATEGORIES - before, changes.size());
        // A default on offer is listed beside them and takes a place of its own.
        AppDrawerCategoryList older = AppDrawerCategoryList.restore(LIST.without("ai").all(),
            Collections.emptyMap(), Collections.singletonList("ai"), Collections.emptyList());
        assertEquals(changes.size(),
            LauncherCategorySuggestions.parse(reply.toString(), older, APPS, LABELS).size());
    }

    @Test public void aSplitReplacesItsCategoryAndAMergeCanJoinACategoryAddedAlongsideIt() {
        List<Change> accepted = Arrays.asList(
            Change.split("utilities", Arrays.asList(
                new LauncherCategorySuggestions.Part("Phone tools", null),
                new LauncherCategorySuggestions.Part("Audio", "music players and DACs"))),
            Change.add("Kuwait services", "government, banks and telecoms", "finance"),
            Change.merge("travel", "Kuwait services"),
            Change.rename("games", "Play"));

        Applied applied = LauncherCategorySuggestions.apply(LIST, accepted);

        assertNull(applied.list.fromSlug("utilities"));
        assertEquals(Collections.singletonList("utilities"), applied.split);
        List<String> slugs = applied.list.slugs();
        assertEquals(slugs.indexOf("phone_tools") + 1, slugs.indexOf("audio"));
        assertEquals(slugs.indexOf("finance") + 1, slugs.indexOf("kuwait_services"));
        assertNull(applied.list.fromSlug("travel"));
        assertEquals("kuwait_services", applied.mergedInto.get("travel"));
        assertEquals("Play", applied.list.fromSlug("games").title);
        assertNotNull(applied.list.fromSlug("other"));
    }

    @Test public void aMergeIntoANameThatWasNotAddedIsSkipped() {
        Applied applied = LauncherCategorySuggestions.apply(LIST,
            Collections.singletonList(Change.merge("travel", "Kuwait services")));

        assertNotNull(applied.list.fromSlug("travel"));
        assertTrue(applied.mergedInto.isEmpty());
    }

    @Test public void aSplitPartNamedLikeACategoryThePhoneHasIsDropped() {
        String reply = "{\"changes\": [{\"type\": \"split\", \"id\": \"entertainment\", \"into\": ["
            + "{\"name\": \"Games\"}, {\"name\": \"Music\"}, {\"name\": \"Video\"}]}]}";

        List<Change> changes = parse(reply);

        assertEquals(1, changes.size());
        assertEquals(2, changes.get(0).parts.size());
        assertEquals("Music", changes.get(0).parts.get(0).name);
    }

    @Test public void aNameTheCategoryOrAnotherAlreadyShowsIsNoRename() {
        assertTrue(parse("{\"changes\": [{\"type\": \"rename\", \"id\": \"games\", \"name\": \"jogos\"},"
            + "{\"type\": \"rename\", \"id\": \"travel\", \"name\": \"Mídia\"}]}").isEmpty());
    }

    @Test public void aNewGroupNeedsAppsOfItsOwn() {
        List<Change> changes = parse("{\"changes\": ["
            + "{\"type\": \"add\", \"name\": \"Streaming\", \"apps\": [\"YouTube\", \"Netflix\", \"Spotify\"]},"
            + "{\"type\": \"add\", \"name\": \"Clocks\", \"apps\": [\"Clock\", \"Made up\", \"Another\"]},"
            + "{\"type\": \"add\", \"name\": \"Audio gear\", \"apps\": [\"FiiO Control\", \"Wavelet\", \"Poweramp\"]}]}");

        assertEquals(1, changes.size());
        assertEquals("Audio gear", changes.get(0).name);
    }

    @Test public void aReplyCutShortIsUnreadNotAnEmptyAnswer() {
        assertNull(parse("{\"changes\": [{\"type\": \"add\", \"name\": \"Audio\"}, {\"type\": \"re"));
        assertNull(parse("I can't help with that."));
        assertTrue(parse("{\"changes\": []}").isEmpty());
    }
}
