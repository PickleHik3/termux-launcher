package com.termux.app.launcher.icon;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;

import com.termux.app.launcher.data.IconPackChoices;
import com.termux.app.launcher.data.LauncherAppDataProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;

/** The icons beside notifications, on Home's card and in the Dock's Notifications item. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PackageIconsTest {
    private static final String PKG = "com.example.notifies";

    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void anUpdatedAppIsDrawnAgain() {
        PackageIcons icons = new PackageIcons(1 << 20);
        install(Color.RED, 1L);
        BitmapDrawable first = icons.read(context, PKG, 24);
        assertSame("held while the app is the same", first, icons.read(context, PKG, 24));

        install(Color.BLUE, 2L);

        assertEquals(Color.BLUE, icons.read(context, PKG, 24).getBitmap().getPixel(12, 12));
    }

    /** The icon a notification shows is the one the drawer shows for its app, and follows it when that changes. */
    @Test public void theIconIsTheDrawersOwn() {
        LauncherAppDataProvider.resetForTest();
        install(Color.RED, 1L);
        LauncherAppDataProvider apps = listInDrawer();
        PackageIcons icons = new PackageIcons(1 << 20);

        assertEquals(Color.GREEN, icons.read(context, PKG, 24).getBitmap().getPixel(12, 12));

        apps.icons().setMonochrome(true);
        apps.icons().invalidateAll();
        int grey = icons.read(context, PKG, 24).getBitmap().getPixel(12, 12);
        assertEquals("grey as the drawer's", Color.red(grey), Color.green(grey));
    }

    /** A place with System icons of its own keeps them whatever the launcher's icon pack draws. */
    @Test public void aPlaceWithItsOwnIconsLeavesTheLaunchersPack() {
        LauncherAppDataProvider.resetForTest();
        install(Color.RED, 1L);
        LauncherAppDataProvider apps = listInDrawer();
        apps.iconPackIdentity(); // Named first: the store drops what it held under another.
        apps.icons().prime(apps.findDefaultByPackage(PKG).appRef, new ColorDrawable(Color.BLUE));
        PackageIcons icons = new PackageIcons(1 << 20);
        assertEquals("the launcher's pack", Color.BLUE, icons.read(context, PKG, 24).getBitmap().getPixel(12, 12));

        PackageIcons.Pack system = PackageIcons.Pack.of(context, IconPackChoices.SYSTEM);
        assertEquals(Color.GREEN, icons.read(context, PKG, 24, system).getBitmap().getPixel(12, 12));

        PackageIcons.Pack uninstalled = PackageIcons.Pack.of(context, "com.example.gonepack");
        assertEquals("a pack that is gone follows the launcher", Color.BLUE,
            icons.read(context, PKG, 24, uninstalled).getBitmap().getPixel(12, 12));
    }

    /** {@link #PKG} listed in the drawer, green there. */
    private LauncherAppDataProvider listInDrawer() {
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        ResolveInfo resolve = new ResolveInfo();
        resolve.nonLocalizedLabel = "Notifies";
        resolve.activityInfo = new ActivityInfo();
        resolve.activityInfo.packageName = PKG;
        resolve.activityInfo.name = PKG + ".Main";
        resolve.activityInfo.applicationInfo = new ApplicationInfo();
        resolve.activityInfo.applicationInfo.packageName = PKG;
        shadowOf(context.getPackageManager()).addResolveInfoForIntent(launcher, resolve);
        shadowOf(context.getPackageManager()).addActivityIcon(new ComponentName(PKG, PKG + ".Main"), new ColorDrawable(Color.GREEN));
        LauncherAppDataProvider apps = LauncherAppDataProvider.getInstance(context);
        apps.getAllAppsBlocking();
        return apps;
    }

    private void install(int color, long updated) {
        PackageInfo info = new PackageInfo();
        info.packageName = PKG;
        info.lastUpdateTime = updated;
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = PKG;
        shadowOf(context.getPackageManager()).installPackage(info);
        shadowOf(context.getPackageManager()).setApplicationIcon(PKG, new ColorDrawable(color));
    }
}
