package com.termux.app.launcher.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import com.termux.app.launcher.drawer.AppDrawerCategory;
import com.termux.app.launcher.drawer.AppDrawerCategoryList;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class LauncherCategoryListStoreTest {

    private SharedPreferences preferences;

    @Before public void setUp() {
        preferences = RuntimeEnvironment.getApplication()
            .getSharedPreferences("category-list-test", Context.MODE_PRIVATE);
        preferences.edit().clear().commit();
        LauncherCategoryListStore.resetForTests();
    }

    @Test public void anUpgradedInstallIsOfferedTheAiCategoryNotGivenIt() {
        LauncherCategoryListStore.pinForUpgrade(preferences, false);

        AppDrawerCategoryList list = new LauncherCategoryListStore(preferences).current();

        assertFalse(list.contains(AppDrawerCategory.AI));
        assertTrue(list.pending().contains("ai"));
    }

    @Test public void aNewInstallHasTheAiCategoryAndKeepsItAfterLaterUpgrades() {
        LauncherCategoryListStore.pinForUpgrade(preferences, true);
        LauncherCategoryListStore.pinForUpgrade(preferences, false);

        AppDrawerCategoryList list = new LauncherCategoryListStore(preferences).current();

        assertTrue(list.contains(AppDrawerCategory.AI));
        assertTrue(list.pending().isEmpty());
    }

    @Test public void aListStoredBeforeTheSplitIsUnchangedAndOfferedBothCategories() {
        preferences.edit().putString("app_launcher_category_list_v1",
            "{\"categories\":[{\"slug\":\"ai\"},{\"slug\":\"utilities\"},{\"slug\":\"games\"}]}").commit();

        AppDrawerCategoryList list = new LauncherCategoryListStore(preferences).current();

        assertFalse(list.has(AppDrawerCategory.DEVICES_HOME));
        assertFalse(list.has(AppDrawerCategory.PERSONALISATION));
        assertTrue(list.pending().contains("devices_home"));
        assertTrue(list.pending().contains("personalisation"));
    }

    @Test public void aNewInstallHasBothCategoriesAfterUtilities() {
        LauncherCategoryListStore.pinForUpgrade(preferences, true);

        AppDrawerCategoryList list = new LauncherCategoryListStore(preferences).current();

        int utilities = list.slugs().indexOf("utilities");
        assertEquals(java.util.Arrays.asList("utilities", "devices_home", "personalisation"),
            list.slugs().subList(utilities, utilities + 3));
    }

    @Test public void aCategoryThePersonMadeUnderANewDefaultsNameStaysTheirs() {
        preferences.edit().putString("app_launcher_category_list_v1",
            "{\"categories\":[{\"slug\":\"utilities\"},"
                + "{\"slug\":\"personalisation\",\"title\":\"Personalisation\",\"description\":\"mine\"}]}")
            .commit();
        LauncherCategoryListStore store = new LauncherCategoryListStore(preferences);
        store.write(store.current());
        LauncherCategoryListStore.resetForTests();

        AppDrawerCategoryList list = store.current();

        assertFalse(list.fromSlug("personalisation").isBuiltIn());
        assertEquals("mine", list.description("personalisation"));
        assertFalse(list.pending().contains("personalisation"));
        assertTrue(list.pending().contains("devices_home"));
        // The rules put nothing in it that they would not have before.
        assertEquals(AppDrawerCategory.UTILITIES, list.place(AppDrawerCategory.PERSONALISATION));
    }

    @Test public void aRenamedNewDefaultIsStillThatDefaultAfterARestart() {
        LauncherCategoryListStore store = new LauncherCategoryListStore(preferences);
        store.write(AppDrawerCategoryList.defaults().renamed("devices_home", "Gadgets"));
        LauncherCategoryListStore.resetForTests();

        AppDrawerCategoryList list = store.current();

        assertTrue(list.has(AppDrawerCategory.DEVICES_HOME));
        assertEquals("Gadgets", list.fromSlug("devices_home").title);
    }

    @Test public void namesTitlesDescriptionsAndRemovalsSurviveARestart() {
        AppDrawerCategoryList list = AppDrawerCategoryList.defaults()
            .withCategory("Audio", "headphones and DACs", null).list
            .renamed("productivity", "Work")
            .without("travel");
        new LauncherCategoryListStore(preferences).write(list);
        LauncherCategoryListStore.resetForTests();

        AppDrawerCategoryList read = new LauncherCategoryListStore(preferences).current();

        assertEquals(list, read);
        assertEquals("headphones and DACs", read.description("audio"));
        assertEquals("Work", read.fromSlug("productivity").title);
        assertTrue(read.removed().contains("travel"));
    }
}
