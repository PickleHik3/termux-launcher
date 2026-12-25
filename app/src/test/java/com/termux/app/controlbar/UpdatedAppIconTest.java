package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Looper;
import android.widget.FrameLayout;

import com.termux.app.launcher.AppShelf;
import com.termux.app.TermuxApplication;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.icon.AppDeckArt;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedIconOverride;
import com.termux.app.statusbar.TopPaneFeed;
import com.termux.app.statusbar.TopPaneMediaState;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.util.ReflectionHelpers;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** An app update that brings a new icon reaches every surface holding a render of the old one. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class UpdatedAppIconTest {
    private static final int SIZE = 48;
    private static final String PKG = "com.example.updated";
    private static final String OTHER = "com.example.untouched";
    private static final String PACK = "com.example.pack";

    private Context context;
    private ShadowPackageManager packages;
    private LauncherAppDataProvider provider;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        packages = shadowOf(context.getPackageManager());
        LauncherAppDataProvider.resetForTest();
        install(PKG, Color.RED, 1L);
        install(OTHER, Color.GREEN, 1L);
        provider = LauncherAppDataProvider.getInstance(context);
        provider.getAllAppsBlocking();
    }

    @After public void tearDown() {
        LauncherAppDataProvider.resetForTest();
    }

    /** The Dock's Apps and Frequent apps items: they ask again only when the catalogue tells them. */
    @Test public void theDocksAppsDrawTheNewIconOnceTold() throws Exception {
        DeckArtFeed feed = new DeckArtFeed(context, 2f, () -> { });
        LauncherAppDataProvider.IconArtworkListener told = new LauncherAppDataProvider.IconArtworkListener() {
            @Override public void onIconArtworkInvalidated() {}
            @Override public void onAppIconsUpdated() { show(feed); }
        };
        provider.addIconArtworkListener(told);
        show(feed);
        assertHue("before", Color.RED, art(feed));

        updateTo(Color.BLUE);

        assertHue("after the update", Color.BLUE, art(feed));
    }

    @Test public void theDrawerAndTheAppsRowRedrawOnlyTheUpdatedApp() {
        AppShelf shelf = new AppShelf(new android.view.View(context));
        shelf.setAppDataProvider(provider);
        Drawable untouched = shelf.getRenderedIcon(entry(OTHER), SIZE);
        shelf.getRenderedIcon(entry(PKG), SIZE);

        install(PKG, Color.BLUE, 2L);
        ReflectionHelpers.callInstanceMethod(shelf, "refreshAllApps",
            ReflectionHelpers.ClassParameter.from(Set.class, Collections.singleton(PKG)));
        land();

        assertHue("the updated app", Color.BLUE, shelf.getRenderedIcon(entry(PKG), SIZE));
        assertSame("the other app's drawing is kept", untouched, shelf.getRenderedIcon(entry(OTHER), SIZE));
    }

    private void updateTo(int color) {
        install(PKG, color, 2L);
        provider.refreshAfterPackageChange(Collections.singleton(PKG), null);
        land();
    }

    /**
     * The pack that dresses one app was updated: nothing about the app itself moved, so its version
     * cannot tell the old drawing from the new.
     */
    @Test public void theDocksAppsDrawAnUpdatedPacksIcon() throws Exception {
        dressFromPack();
        DeckArtFeed feed = new DeckArtFeed(context, 2f, () -> { });
        LauncherAppDataProvider.IconArtworkListener told = () -> show(feed);
        provider.addIconArtworkListener(told);
        AppShelf shelf = new AppShelf(new android.view.View(context));
        shelf.setAppDataProvider(provider);
        show(feed);
        assertHue("before", Color.RED, art(feed));
        assertHue("the drawer, before", Color.RED, shelf.getRenderedIcon(entry(PKG), SIZE));

        redraw(PKG, Color.BLUE);
        ReflectionHelpers.callInstanceMethod(shelf, "refreshAllApps",
            ReflectionHelpers.ClassParameter.from(Set.class, Collections.singleton(PACK)));
        land();

        assertHue("the Dock", Color.BLUE, art(feed));
        assertHue("the drawer", Color.BLUE, shelf.getRenderedIcon(entry(PKG), SIZE));
    }

    /** Change icon, on one app: the Dock's Apps and Frequent apps draw it too. */
    @Test public void theDocksAppsDrawAnIconChosenForOneApp() throws Exception {
        DeckArtFeed feed = new DeckArtFeed(context, 2f, () -> { });
        LauncherAppDataProvider.IconArtworkListener told = () -> show(feed);
        provider.addIconArtworkListener(told);
        AppShelf shelf = new AppShelf(new android.view.View(context));
        shelf.setAppDataProvider(provider);
        show(feed);
        assertHue("before", Color.RED, art(feed));

        dressFromPack();
        redraw(PKG, Color.BLUE);
        ReflectionHelpers.callInstanceMethod(shelf, "refreshAfterAppIconOverride");
        land();

        assertHue("after the choice", Color.BLUE, art(feed));
    }

    /** A refresh the row did not ask for (the palette's, a Linux app's with the row off) reaches its folders. */
    @Test public void aDrawerFoldersSmallIconFollowsARefreshFromElsewhere() {
        AppShelf shelf = new AppShelf(new android.view.View(context));
        shelf.setAppDataProvider(provider);
        PinnedAppItem member = new PinnedAppItem(new AppRef(PKG, PKG + ".Main"));
        assertHue("before", Color.RED, shelf.getRenderedIcon(shelf.resolveFolderMemberForDrawer(member), SIZE));

        updateTo(Color.BLUE);

        assertHue("after", Color.BLUE, shelf.getRenderedIcon(shelf.resolveFolderMemberForDrawer(member), SIZE));
    }

    /** Monochrome icons reaches the Dock as it does the drawer, and a folder's app the catalogue lacks. */
    @Test public void monochromeIconsGreysTheDockAndTheDrawerAndGivesTheColoursBack() throws Exception {
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context, false);
        DeckArtFeed feed = new DeckArtFeed(context, 2f, () -> { });
        LauncherAppDataProvider.IconArtworkListener told = () -> show(feed);
        provider.addIconArtworkListener(told);
        AppShelf shelf = new AppShelf(new android.view.View(context));
        shelf.setAppDataProvider(provider);
        shelf.attach();
        String unlisted = "com.example.unlisted";
        PackageInfo info = new PackageInfo();
        info.packageName = unlisted;
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = unlisted;
        packages.installPackage(info);
        packages.setApplicationIcon(unlisted, new ColorDrawable(Color.RED));
        PinnedAppItem member = new PinnedAppItem(new AppRef(unlisted, ""));
        show(feed);

        for (boolean on : new boolean[] {true, false}) {
            preferences.setAppLauncherBwIconsEnabled(on);
            land();
            int expected = on ? Color.GRAY : Color.RED;
            assertHue("the Dock", expected, art(feed));
            assertHue("the drawer", expected, shelf.getRenderedIcon(entry(PKG), SIZE));
            assertHue("the folder's", expected,
                shelf.getRenderedIcon(shelf.resolveFolderMemberForDrawer(member), SIZE));
        }
    }

    /** The status card is kept between openings; the app playing may be updated while it is shut. */
    @Test public void theMediaCardDrawsTheNewIconWhenOpenedAgain() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        ReadingCardView card = new ReadingCardView(activity, () -> { });
        packages.setApplicationIcon(PKG, new ColorDrawable(Color.RED));
        TopPaneFeed.setListenerConnected(true);
        TopPaneFeed.setMedia(new TopPaneMediaState(PKG, "Song", "Artist", PKG, null, 0L, 100L, true));
        try {
            root.addView(card);
            card.bind(new ReadingDetails(), false);
            card.tabAt(4).performClick();
            assertHue("before", Color.RED, ReflectionHelpers.<Drawable>getField(card, "mMediaIcon"));
            root.removeView(card);
            packages.setApplicationIcon(PKG, new ColorDrawable(Color.BLUE));
            root.addView(card);
            assertHue("opened again", Color.BLUE, ReflectionHelpers.<Drawable>getField(card, "mMediaIcon"));
        } finally {
            TopPaneFeed.setMedia(null);
            TopPaneFeed.setListenerConnected(false);
        }
    }

    /** An app's icon can have a night version, and no package changes when the night comes. */
    @Test public void theNightDrawsEveryIconAgain() throws Exception {
        DeckArtFeed feed = new DeckArtFeed(context, 2f, () -> { });
        LauncherAppDataProvider.IconArtworkListener told = () -> show(feed);
        provider.addIconArtworkListener(told);
        show(feed);
        assertHue("by day", Color.RED, art(feed));

        redraw(PKG, Color.BLUE);
        Configuration night = new Configuration(context.getResources().getConfiguration());
        night.uiMode = (night.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | Configuration.UI_MODE_NIGHT_YES;
        TermuxApplication app = new TermuxApplication();
        ReflectionHelpers.callInstanceMethod(app, "attachBaseContext",
            ReflectionHelpers.ClassParameter.from(Context.class, context));
        ReflectionHelpers.setField(app, "mReady", true);
        TermuxAppSharedPreferences.build(context, false).setTerminalDynamicColorsEnabled(false);
        app.onConfigurationChanged(night);
        land();

        assertHue("by night", Color.BLUE, art(feed));
    }

    /** The refresh asked for has landed, and everyone it tells has been told. */
    private void land() {
        provider.loadBlockingForTest();
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** {@link #PKG} alone takes its icon from {@link #PACK}. */
    private void dressFromPack() {
        LauncherConfigRepository.getInstance(context).saveAppIconOverride(new AppRef(PKG, PKG + ".Main"),
            new PinnedIconOverride(PinnedIconOverride.SOURCE_ICON_PACK, PACK, "icon", "Icon"));
    }

    /** {@code pkg}'s icon is another picture though the app is the same: what a pack's change looks like from here. */
    private void redraw(String pkg, int color) {
        packages.addActivityIcon(new ComponentName(pkg, pkg + ".Main"), new ColorDrawable(color));
    }

    private void show(DeckArtFeed feed) {
        feed.setApps(Collections.singletonList(new ControlBarView.PinnedApp(null, "", PKG, entry(PKG))));
    }

    private Bitmap art(DeckArtFeed feed) throws Exception {
        CountDownLatch rendered = new CountDownLatch(1);
        feed.execute(rendered::countDown);
        assertTrue(rendered.await(10, TimeUnit.SECONDS));
        shadowOf(Looper.getMainLooper()).idle();
        AppDeckArt art = feed.art(0);
        assertNotNull(art);
        return art.icon;
    }

    private LauncherAppEntry entry(String pkg) {
        LauncherAppEntry entry = provider.findByRef(new AppRef(pkg, pkg + ".Main"));
        assertNotNull(entry);
        return entry;
    }

    private static void assertHue(String when, int color, Drawable icon) {
        Bitmap drawn = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        icon.setBounds(0, 0, SIZE, SIZE);
        icon.draw(new Canvas(drawn));
        assertHue(when, color, drawn);
    }

    /** The middle's strongest channel: a render may shade or desaturate the artwork's colour. */
    private static void assertHue(String when, int color, Bitmap drawn) {
        int middle = drawn.getPixel(drawn.getWidth() / 2, drawn.getHeight() / 2);
        assertEquals(when, name(color), name(middle));
    }

    private static String name(int color) {
        int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
        return r > g && r > b ? "red" : g > r && g > b ? "green" : b > r && b > g ? "blue" : "none";
    }

    private void install(String pkg, int color, long updated) {
        ApplicationInfo app = new ApplicationInfo();
        app.packageName = pkg;
        PackageInfo info = new PackageInfo();
        info.packageName = pkg;
        info.applicationInfo = app;
        info.lastUpdateTime = updated;
        packages.installPackage(info);
        String activity = pkg + ".Main";
        Intent launcher = new Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER);
        ResolveInfo resolve = new ResolveInfo();
        resolve.nonLocalizedLabel = pkg;
        resolve.activityInfo = new ActivityInfo();
        resolve.activityInfo.packageName = pkg;
        resolve.activityInfo.name = activity;
        resolve.activityInfo.nonLocalizedLabel = pkg;
        resolve.activityInfo.applicationInfo = app;
        packages.addResolveInfoForIntent(launcher, resolve);
        packages.addActivityIcon(new ComponentName(pkg, activity), new ColorDrawable(color));
    }
}
