package com.termux.app.launcher.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.os.Build;

import com.termux.app.launcher.model.LauncherAppEntry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.shadows.ShadowPackageManager;

import java.util.Collections;
import java.util.List;

/**
 * An app installed after the catalogue loaded reaches the snapshot through the refresh the
 * launcher runs when no dock is reading it: the drawer, Home's icons and search list from the
 * same snapshot, and an install heard on a page without the apps row used to leave them on the
 * old list.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class LauncherAppDataProviderPackageChangeTest {
    private Context context;
    private ShadowPackageManager packages;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        packages = shadowOf(context.getPackageManager());
        LauncherAppDataProvider.resetForTest();
    }

    @After public void tearDown() {
        LauncherCategoryListStore.resetForTests();
    }

    @Test public void anAppInstalledAfterTheLoadIsListedOnceThePackageChangeIsRefreshed() {
        String held = "com.example.held";
        String sideloaded = "com.example.sideloaded";
        installLauncherApp(held, held + ".Main");
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        LauncherAppEntry heldEntry = onlyEntryFor(held, provider.getAllAppsBlocking());
        assertNotNull(heldEntry);

        installLauncherApp(sideloaded, sideloaded + ".Main");
        assertNull("sanity: the held snapshot predates the install",
            onlyEntryFor(sideloaded, provider.getAllApps()));

        provider.refreshAfterPackageChange(Collections.singleton(sideloaded), null);
        // One worker, FIFO: this returns after the refresh above has landed.
        provider.loadBlockingForTest();

        List<LauncherAppEntry> apps = provider.getAllApps();
        assertNotNull("the new app is listed without a restart or a rebuild from elsewhere",
            onlyEntryFor(sideloaded, apps));
        assertSame("an untouched package keeps its entry",
            heldEntry, onlyEntryFor(held, apps));
    }

    /** What draws apps by itself, the Dock's pins among them, hears of an app that left the list too. */
    @Test public void anAppThatLeavesTheCatalogueIsNewsToWhatDrawsIt() {
        String gone = "com.example.gone";
        installLauncherApp(gone, gone + ".Main");
        installLauncherApp("com.example.held", "com.example.held.Main");
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        provider.getAllAppsBlocking();
        int[] told = {0};
        LauncherAppDataProvider.IconArtworkListener listener = new LauncherAppDataProvider.IconArtworkListener() {
            @Override public void onIconArtworkInvalidated() { }
            @Override public void onAppIconsUpdated() { told[0]++; }
        };
        provider.addIconArtworkListener(listener);

        Intent launcher = new Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER);
        packages.removeResolveInfosForIntent(launcher, gone);
        provider.refreshAsync(Collections.emptySet(), null);
        provider.loadBlockingForTest();
        shadowOf(android.os.Looper.getMainLooper()).idle();

        assertNull("sanity: it left the list", onlyEntryFor(gone, provider.getAllApps()));
        assertEquals(1, told[0]);
    }

    /** Pins read the list as it is: one emptied by a category change drew a Dock without them. */
    @Test public void aCategoryChangeKeepsTheListForThePins() throws Exception {
        String held = "com.example.held";
        installLauncherApp(held, held + ".Main");
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        LauncherAppEntry pinned = onlyEntryFor(held, provider.getAllAppsBlocking());

        new LauncherCategoryEdits(context, new LauncherCategoryListStore(context),
            new LauncherCategoryOrderStore(context), new LauncherCategoryOverrideStore(context))
            .delete("games", provider.getAllApps());

        assertNotNull(provider.findByRef(pinned.appRef));
    }

    /** Artwork picked for the old Display size has too few pixels, though the store's cap did not rise. */
    @Test public void aNewDisplaySizeLoadsTheIconsAgain() {
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        com.termux.app.launcher.model.AppRef ref =
            new com.termux.app.launcher.model.AppRef("com.example.held", "Main");
        LauncherAppEntry entry = new LauncherAppEntry(ref, "Held", null);
        provider.icons().prime(ref, new android.graphics.drawable.BitmapDrawable(context.getResources(),
            android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888)));
        assertNotNull("sanity: held", provider.icons().peek(entry));

        provider.onDisplayScaleChanged();

        assertNull(provider.icons().peek(entry));
    }

    /** Every surface draws from here, so the setting reaches the Dock and Home as it does the drawer. */
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void monochromeIconsTurnsEveryIconGreyAndBack() {
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(context, false);
        int orange = 0xFFF0B020;
        assertEquals(orange, iconColour(provider, orange));

        preferences.setAppLauncherBwIconsEnabled(true);
        int grey = iconColour(provider, orange);
        assertEquals((grey >> 16) & 0xFF, grey & 0xFF);
        assertEquals((grey >> 8) & 0xFF, grey & 0xFF);

        preferences.setAppLauncherBwIconsEnabled(false);
        assertEquals(orange, iconColour(provider, orange));
    }

    /** The colour an app's icon is handed out in: what is held from before, or {@code colour} loaded now. */
    private int iconColour(LauncherAppDataProvider provider, int colour) {
        com.termux.app.launcher.model.AppRef ref =
            new com.termux.app.launcher.model.AppRef("com.example.held", "Main");
        LauncherAppEntry entry = new LauncherAppEntry(ref, "Held", null);
        if (provider.icons().peek(entry) == null) {
            android.graphics.Bitmap icon =
                android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888);
            icon.eraseColor(colour);
            provider.icons().prime(ref, new android.graphics.drawable.BitmapDrawable(context.getResources(), icon));
        }
        return ((android.graphics.drawable.BitmapDrawable) provider.icons().peek(entry)).getBitmap().getPixel(24, 24);
    }

    /** The Dock redraws its pins from the list as the icons reload, and leaves out what it lacks. */
    @Test public void aNewDisplaySizeKeepsTheAppListWhileTheIconsLoad() {
        String held = "com.example.held";
        installLauncherApp(held, held + ".Main");
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        LauncherAppEntry entry = onlyEntryFor(held, provider.getAllAppsBlocking());

        provider.onDisplayScaleChanged();

        assertNotNull(provider.findByRef(entry.appRef));
        provider.loadBlockingForTest();
        assertNotNull(provider.findByRef(entry.appRef));
    }

    /** Picking an icon pack in Edit redraws the pins at once, from the same list. */
    @Test public void aNewIconPackKeepsTheAppListWhileTheIconsLoad() {
        String held = "com.example.held";
        installLauncherApp(held, held + ".Main");
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        LauncherAppEntry entry = onlyEntryFor(held, provider.getAllAppsBlocking());

        IconPackChoices.applyLive(context, com.termux.shared.termux.settings.preferences
            .TermuxAppSharedPreferences.build(context, false), IconPackChoices.KEY_GLOBAL, "pack.beta");

        assertNotNull(provider.findByRef(entry.appRef));
    }

    private void installLauncherApp(String pkg, String activity) {
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.packageName = pkg;
        packageInfo.applicationInfo = new ApplicationInfo();
        packageInfo.applicationInfo.packageName = pkg;
        packages.installPackage(packageInfo);

        Intent launcher = new Intent(Intent.ACTION_MAIN, null);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        ResolveInfo resolve = new ResolveInfo();
        resolve.nonLocalizedLabel = activity;
        resolve.activityInfo = new ActivityInfo();
        resolve.activityInfo.packageName = pkg;
        resolve.activityInfo.name = activity;
        resolve.activityInfo.nonLocalizedLabel = activity;
        resolve.activityInfo.applicationInfo = new ApplicationInfo();
        resolve.activityInfo.applicationInfo.packageName = pkg;
        packages.addResolveInfoForIntent(launcher, resolve);
    }

    private static LauncherAppEntry onlyEntryFor(String pkg, List<LauncherAppEntry> entries) {
        for (LauncherAppEntry entry : entries)
            if (pkg.equals(entry.appRef.packageName)) return entry;
        return null;
    }
}
