package com.termux.app.launcher.icon;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;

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
