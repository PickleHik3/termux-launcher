package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class AppDrawerCategoryListTest {

    /** The built-ins of an install from before the AI category. */
    private static List<AppDrawerCategory> beforeAi() {
        List<AppDrawerCategory> list = new ArrayList<>(AppDrawerCategory.builtIns());
        list.remove(AppDrawerCategory.AI);
        return list;
    }

    @Test public void aDefaultTheStoreNeverSawIsOfferedNotAdded() {
        AppDrawerCategoryList list = AppDrawerCategoryList.restore(beforeAi(),
            Collections.emptyMap(), Collections.emptyList(), Collections.emptyList());

        assertFalse(list.contains(AppDrawerCategory.AI));
        assertEquals(Collections.singletonList("ai"), list.pending());
    }

    @Test public void adoptingAPendingDefaultPutsItWhereItShips() {
        AppDrawerCategoryList list = AppDrawerCategoryList.restore(beforeAi(),
            Collections.emptyMap(), Collections.emptyList(), Collections.emptyList()).adopting("ai");

        List<String> slugs = list.slugs();
        assertEquals(slugs.indexOf("productivity") + 1, slugs.indexOf("ai"));
        assertTrue(list.pending().isEmpty());
    }

    @Test public void aDeclinedOrDeletedDefaultIsNotOfferedAgain() {
        AppDrawerCategoryList declined = AppDrawerCategoryList.restore(beforeAi(),
            Collections.emptyMap(), Collections.emptyList(), Collections.emptyList()).declining("ai");
        AppDrawerCategoryList deleted = AppDrawerCategoryList.defaults().without("travel");

        AppDrawerCategoryList declinedAgain = AppDrawerCategoryList.restore(declined.all(),
            declined.descriptions(), declined.pending(), declined.removed());
        AppDrawerCategoryList deletedAgain = AppDrawerCategoryList.restore(deleted.all(),
            deleted.descriptions(), deleted.pending(), deleted.removed());

        assertTrue(declinedAgain.pending().isEmpty());
        assertFalse(declinedAgain.contains(AppDrawerCategory.AI));
        assertTrue(deletedAgain.pending().isEmpty());
        assertFalse(deletedAgain.contains(AppDrawerCategory.TRAVEL));
    }

    @Test public void aNewCategoryGoesLastAboveOther() {
        AppDrawerCategoryList.Added added =
            AppDrawerCategoryList.defaults().withCategory("Kuwait services", null, null);

        assertEquals("kuwait_services", added.category.slug);
        assertEquals("Kuwait services", added.category.title);
        List<String> slugs = added.list.slugs();
        assertEquals(slugs.indexOf("other") - 1, slugs.indexOf("kuwait_services"));
    }

    @Test public void twoCategoriesWithOneNameGetTwoSlugs() {
        AppDrawerCategoryList list = AppDrawerCategoryList.defaults()
            .withCategory("Audio", null, null).list;
        AppDrawerCategoryList.Added second = list.withCategory("audio!", null, null);

        assertEquals("audio_2", second.category.slug);
    }

    @Test public void makingACategoryNamedLikeADeletedDefaultBringsTheDefaultBack() {
        AppDrawerCategoryList list = AppDrawerCategoryList.defaults().without("games");
        AppDrawerCategoryList.Added added = list.withCategory("Games", null, null);

        assertTrue(added.category.isBuiltIn());
        assertTrue(added.list.contains(AppDrawerCategory.GAMES));
        assertFalse(added.list.removed().contains("games"));
    }

    @Test public void theDrawersOwnGroupsCannotBeRenamedOrDeleted() {
        AppDrawerCategoryList list = AppDrawerCategoryList.defaults();

        assertSame(list, list.without("other"));
        assertSame(list, list.without("linux_apps"));
        assertSame(list, list.renamed("suggestions", "Mine"));
        assertFalse(list.editable().contains(AppDrawerCategory.OTHER));
    }

    @Test public void aRenamedDefaultShowsItsNewNameAndAnEmptyNameGivesTheOldOneBack() {
        AppDrawerCategoryList renamed = AppDrawerCategoryList.defaults().renamed("productivity", "Work");

        assertEquals("Work", renamed.fromSlug("productivity").title);
        assertEquals(AppDrawerCategory.PRODUCTIVITY, renamed.resolveName("Work"));
        assertNull(renamed.renamed("productivity", " ").fromSlug("productivity").title);
    }

    @Test public void aNameResolvesAsSlugWordsOrTitle() {
        AppDrawerCategoryList list = AppDrawerCategoryList.defaults()
            .withCategory("Kuwait services", null, null).list;

        assertEquals("kuwait_services", list.resolveName("kuwait_services").slug);
        assertEquals("kuwait_services", list.resolveName("Kuwait Services").slug);
        assertEquals(AppDrawerCategory.PHOTO_VIDEO, list.resolveName("photo_video"));
        assertNull(list.resolveName("Pets"));
    }

    @Test public void slugsKeepLettersInAnyScript() {
        assertEquals("خدمات_الكويت", AppDrawerCategoryList.slugFor("خدمات الكويت"));
        assertEquals("look_feel", AppDrawerCategoryList.slugFor("Look & Feel"));
        assertEquals("category", AppDrawerCategoryList.slugFor("!!"));
    }

    @Test public void theModelIsOfferedOtherButNeverTheLinuxGroups() {
        List<AppDrawerCategory> offered = AppDrawerCategoryList.defaults().offeredToModel();

        assertTrue(offered.contains(AppDrawerCategory.OTHER));
        assertTrue(offered.contains(AppDrawerCategory.AI));
        assertFalse(offered.contains(AppDrawerCategory.LINUX_APPS));
        assertFalse(offered.contains(AppDrawerCategory.DESKTOPS));
        assertFalse(offered.contains(AppDrawerCategory.SUGGESTIONS));
    }

    @Test public void aSectionTypedUnderTheNameTheDrawerShowsFindsThatCategory() {
        AppDrawerCategoryList list = AppDrawerCategoryList.defaults();

        assertEquals(AppDrawerCategory.PRODUCTIVITY, list.resolveName("Work & School"));
        assertEquals(AppDrawerCategory.SOCIAL, list.resolveName("communication & social"));
        assertEquals(AppDrawerCategory.INFORMATION_READING, list.resolveName("News & Reading"));
    }
}
