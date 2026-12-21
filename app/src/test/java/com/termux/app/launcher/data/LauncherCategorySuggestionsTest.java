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
import java.util.List;

public class LauncherCategorySuggestionsTest {

    private static final AppDrawerCategoryList LIST = AppDrawerCategoryList.defaults();

    private static List<Change.Type> types(List<Change> changes) {
        List<Change.Type> types = new ArrayList<>();
        for (Change change : changes) types.add(change.type);
        return types;
    }

    @Test public void aReplyWrappedInProseStillYieldsItsChanges() {
        String reply = "Sure! Here are my suggestions:\n```json\n{\"changes\": ["
            + "{\"type\": \"add\", \"name\": \"Audio\", \"description\": \"music players and DACs\", \"after\": \"entertainment\"},"
            + "{\"type\": \"rename\", \"id\": \"information_reading\", \"name\": \"News & Reading\"},"
            + "{\"type\": \"merge\", \"id\": \"shopping_food\", \"into\": \"other\"}"
            + "]}\n```\nLet me know!";

        List<Change> changes = LauncherCategorySuggestions.parse(reply, LIST);

        assertEquals(Arrays.asList(Change.Type.ADD, Change.Type.RENAME, Change.Type.MERGE), types(changes));
        assertEquals("entertainment", changes.get(0).after);
        assertEquals("other", changes.get(2).into);
    }

    @Test public void changesToFixedCategoriesUnknownIdsAndExistingNamesAreDropped() {
        String reply = "{\"changes\": ["
            + "{\"type\": \"rename\", \"id\": \"other\", \"name\": \"Misc\"},"
            + "{\"type\": \"merge\", \"id\": \"linux_apps\", \"into\": \"utilities\"},"
            + "{\"type\": \"rename\", \"id\": \"no_such\", \"name\": \"Stuff\"},"
            + "{\"type\": \"add\", \"name\": \"Games\"},"
            + "{\"type\": \"split\", \"id\": \"utilities\", \"into\": [{\"name\": \"Tools\"}]},"
            + "{\"type\": \"rename\", \"id\": \"games\", \"name\": \"Play\"},"
            + "{\"type\": \"merge\", \"id\": \"games\", \"into\": \"entertainment\"}"
            + "]}";

        List<Change> changes = LauncherCategorySuggestions.parse(reply, LIST);

        assertEquals(Collections.singletonList(Change.Type.RENAME), types(changes));
        assertEquals("games", changes.get(0).slug);
    }

    @Test public void addsStopAtTheCategoryLimit() {
        StringBuilder reply = new StringBuilder("{\"changes\": [");
        for (int i = 0; i < 10; i++) reply.append(i == 0 ? "" : ",")
            .append("{\"type\": \"add\", \"name\": \"Group ").append(i).append("\"}");
        reply.append("]}");

        int before = LIST.editable().size();
        List<Change> changes = LauncherCategorySuggestions.parse(reply.toString(), LIST);

        assertEquals(LauncherCategorySuggestions.MAX_CATEGORIES - before, changes.size());
        assertTrue(LauncherCategorySuggestions.parse("I can't help with that.", LIST).isEmpty());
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

        List<Change> changes = LauncherCategorySuggestions.parse(reply, LIST);

        assertEquals(1, changes.size());
        assertEquals(2, changes.get(0).parts.size());
        assertEquals("Music", changes.get(0).parts.get(0).name);
    }
}
