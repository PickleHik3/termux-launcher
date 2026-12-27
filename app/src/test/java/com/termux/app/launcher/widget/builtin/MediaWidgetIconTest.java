package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;

import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.statusbar.TopPaneFeed;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.util.ReflectionHelpers;

import java.util.Collections;
import java.util.List;

/** Home's Media card, offering the last app again with nothing playing. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class MediaWidgetIconTest {
    private static final String PKG = "com.example.player";

    private static final BuiltinWidgetServices.Host HOST = new BuiltinWidgetServices.Host() {
        @Override public void requestCalendarPermission() { }
        @Override public boolean openCommandWindow(@NonNull List<String> command, String title) { return false; }
        @Override public Typeface monoTypeface() { return null; }
    };

    private Activity activity;
    private ShadowPackageManager packages;
    private LauncherAppDataProvider provider;

    @Before public void setUp() {
        LauncherAppDataProvider.resetForTest();
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        packages = shadowOf(activity.getPackageManager());
        install(Color.RED, 1L);
        provider = LauncherAppDataProvider.getInstance(activity);
        provider.getAllAppsBlocking();
        TopPaneFeed.setMedia(null);
        TopPaneFeed.setListenerConnected(true);
        activity.getSharedPreferences("builtin_media_widget", Context.MODE_PRIVATE).edit()
            .putString("last_package", PKG).commit();
    }

    @After public void tearDown() {
        TopPaneFeed.setListenerConnected(false);
        LauncherAppDataProvider.resetForTest();
    }

    @Test public void theLastAppsNewIconShowsOnTheCardInFront() {
        BuiltinWidgetServices services = new BuiltinWidgetServices(activity, HOST);
        BuiltinWidgetView card = BuiltinWidgetFactory.create(activity, BuiltinWidgetKind.MEDIA, services,
            BuiltinWidgetStyle.resolve(activity, BuiltinWidgetStyle.Numerals.values()[0], false, null));
        card.setCells(4, 2);
        card.bind(null);
        FrameLayout home = new FrameLayout(activity);
        home.addView(card, new FrameLayout.LayoutParams(376, 208));
        activity.setContentView(home);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Color.RED, shown(card));

        install(Color.BLUE, 2L);
        provider.refreshAfterPackageChange(Collections.singleton(PKG), null);
        provider.loadBlockingForTest();
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals(Color.BLUE, shown(card));
        services.destroy();
    }

    /** After a cold start the card is up before the apps are listed: it takes the drawer's icon once they are. */
    @Test public void aCardUpBeforeTheAppsAreListedTakesTheDrawersIcon() {
        packages.setApplicationIcon(PKG, new ColorDrawable(Color.GREEN));
        LauncherAppDataProvider.resetForTest();
        provider = LauncherAppDataProvider.getInstance(activity);
        BuiltinWidgetServices services = new BuiltinWidgetServices(activity, HOST);
        BuiltinWidgetView card = BuiltinWidgetFactory.create(activity, BuiltinWidgetKind.MEDIA, services,
            BuiltinWidgetStyle.resolve(activity, BuiltinWidgetStyle.Numerals.values()[0], false, null));
        card.setCells(4, 2);
        card.bind(null);
        FrameLayout home = new FrameLayout(activity);
        home.addView(card, new FrameLayout.LayoutParams(376, 208));
        activity.setContentView(home);
        // The first layout draws the card, with no app listed unless the card asked for the list.
        shadowOf(Looper.getMainLooper()).idle();

        provider.loadBlockingForTest();
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals("the drawer's, not the app's own", Color.RED, shown(card));
        services.destroy();
    }

    private static int shown(View card) {
        ImageView art = ReflectionHelpers.getField(card, "art");
        assertEquals("the app is offered again", View.VISIBLE, art.getVisibility());
        return ((ColorDrawable) art.getDrawable()).getColor();
    }

    private void install(int color, long updated) {
        PackageInfo info = new PackageInfo();
        info.packageName = PKG;
        info.lastUpdateTime = updated;
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = PKG;
        info.applicationInfo.nonLocalizedLabel = "Player";
        packages.installPackage(info);
        packages.setApplicationIcon(PKG, new ColorDrawable(color));
        ComponentName main = new ComponentName(PKG, PKG + ".Main");
        packages.addActivityIfNotPresent(main);
        IntentFilter launcher = new IntentFilter(Intent.ACTION_MAIN);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        packages.addIntentFilterForActivity(main, launcher);
        packages.addActivityIcon(main, new ColorDrawable(color));
    }
}
