package com.termux.app.launcher.drawer;

import static org.junit.Assert.*;

import android.app.Application;
import android.os.Build;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppDrawerLayoutConfigTest {
    @Test public void defaultsExplicitValuesInvalidFallbackAndEquality() {
        assertEquals(new AppDrawerLayoutConfig(AppDrawerViewType.VERTICAL, 0, 0, 0, 0, 0),
            AppDrawerLayoutConfig.defaults());
        for (int icon : new int[]{0, 48, 54, 60})
            assertEquals(icon, new AppDrawerLayoutConfig(AppDrawerViewType.HORIZONTAL,
                icon, 4, 5, 6, 3).iconSizeDp);
        for (int icon : new int[]{36, 40, 44, 50, 72})
            assertEquals(0, new AppDrawerLayoutConfig(AppDrawerViewType.HORIZONTAL,
                icon, 4, 5, 6, 3).iconSizeDp);
        for (int rows : new int[]{3, 4, 5, 6})
            assertEquals(rows, new AppDrawerLayoutConfig(AppDrawerViewType.HORIZONTAL,
                0, 4, 5, rows, 3).horizontalRows);
        assertEquals(0, new AppDrawerLayoutConfig(AppDrawerViewType.HORIZONTAL,
            0, 4, 5, 2, 3).horizontalRows);
        AppDrawerLayoutConfig invalid = new AppDrawerLayoutConfig(AppDrawerViewType.CATEGORIES,
            37, 3, 7, 1, 4);
        assertEquals(0, invalid.iconSizeDp);
        assertEquals(0, invalid.verticalColumns);
        assertEquals(0, invalid.horizontalColumns);
        assertEquals(0, invalid.horizontalRows);
        assertEquals(0, invalid.categoryColumns);
        assertEquals(AppDrawerViewType.VERTICAL, AppDrawerViewType.fromPreference("unknown"));
        assertNotEquals(AppDrawerLayoutConfig.defaults(), invalid);
    }

    /**
     * The drawer is the sheet in every type: the stored type decides the layout, sizes kept. A
     * guard against pinning the type again, not a fail-before test: {@code from()} never pinned it
     * (AppDrawerViewTypeAndSearchPlaceTest holds the one that fails on the old sheet reader).
     */
    @Test public void eachStoredTypeYieldsThatTypeWithTheSizesKept() {
        Application app = RuntimeEnvironment.getApplication();
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(app, false);
        preferences.setAppLauncherDrawerIconSize("54");
        preferences.setAppLauncherDrawerColumns("5");
        preferences.setAppLauncherDrawerRows("4");
        String[] stored = {"default", "vertical", "horizontal", "categories"};
        AppDrawerViewType[] types = {AppDrawerViewType.DEFAULT, AppDrawerViewType.VERTICAL,
            AppDrawerViewType.HORIZONTAL, AppDrawerViewType.CATEGORIES};
        for (int i = 0; i < stored.length; i++) {
            preferences.setAppLauncherDrawerViewType(stored[i]);
            AppDrawerLayoutConfig config = AppDrawerLayoutConfig.from(preferences);
            assertEquals(stored[i], types[i], config.viewType);
            assertEquals(54, config.iconSizeDp);
            assertEquals(5, config.verticalColumns);
            assertEquals(5, config.horizontalColumns);
            assertEquals(4, config.horizontalRows);
        }
    }

    @Test public void aGarbageStoredTypeFallsBackToVerticalAndNeverCrashes() {
        Application app = RuntimeEnvironment.getApplication();
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(app, false);
        preferences.setAppLauncherDrawerViewType("corrupt-future-value");
        assertEquals(AppDrawerViewType.VERTICAL, AppDrawerLayoutConfig.from(preferences).viewType);
        assertEquals(AppDrawerViewType.VERTICAL, AppDrawerViewType.fromPreference(null));
    }

    @Test public void aTypeChangeIsAChangeAndTheSameConfigIsNot() {
        AppDrawerLayoutConfig vertical = new AppDrawerLayoutConfig(AppDrawerViewType.VERTICAL, 54, 5, 5, 3, 0);
        AppDrawerLayoutConfig pages = new AppDrawerLayoutConfig(AppDrawerViewType.HORIZONTAL, 54, 5, 5, 3, 0);
        assertNotEquals(vertical, pages);
        assertEquals(vertical, new AppDrawerLayoutConfig(AppDrawerViewType.VERTICAL, 54, 5, 5, 3, 0));
    }
}
