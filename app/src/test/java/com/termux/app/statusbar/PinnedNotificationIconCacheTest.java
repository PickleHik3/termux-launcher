package com.termux.app.statusbar;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Looper;

import com.termux.app.launcher.data.LauncherAppDataProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPackageManager;

/** A pinned card stays up for as long as it is pinned: its icon has to follow the launcher's. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class PinnedNotificationIconCacheTest {
    private static final String PKG = "com.example.notifies";

    private Context context;
    private ShadowPackageManager packages;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        packages = shadowOf(context.getPackageManager());
        LauncherAppDataProvider.resetForTest();
        PackageInfo info = new PackageInfo();
        info.packageName = PKG;
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = PKG;
        packages.installPackage(info);
    }

    @After public void tearDown() {
        LauncherAppDataProvider.resetForTest();
    }

    @Test public void theIconFollowsTheLaunchersArtwork() {
        packages.setApplicationIcon(PKG, new ColorDrawable(Color.RED));
        int[] told = {0};
        PinnedNotificationIconCache icons = new PinnedNotificationIconCache(context, () -> told[0]++);
        assertEquals(Color.RED, ((ColorDrawable) icons.get(PKG)).getColor());

        packages.setApplicationIcon(PKG, new ColorDrawable(Color.BLUE));
        LauncherAppDataProvider.getInstance(context).invalidateIconArtwork();
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals("the card is drawn again", 1, told[0]);
        assertEquals(Color.BLUE, ((ColorDrawable) icons.get(PKG)).getColor());

        packages.setApplicationIcon(PKG, new ColorDrawable(Color.GREEN));
        icons.onAppIconsUpdated();
        assertEquals("an updated app", Color.GREEN, ((ColorDrawable) icons.get(PKG)).getColor());
    }
}
