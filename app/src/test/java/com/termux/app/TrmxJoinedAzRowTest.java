package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.termux.R;
import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.launcher.AppShelf;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.page.PageKind;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Home's A–Z under Trmx (Trmx decisions 2026-11-28; review P1 and P2), through the activity's own
 * population and scrub: at the bottom the letters are the control bar's row, which the activity
 * fills and scrubs; on a side the grouped column waits for its band's layout with no re-post.
 *
 * <p>The screen is the real layout and store in a window. The control bar itself needs the tiling desktop; what the letters
 * need of it is the row it lends them ({@code mAzJoinedRowView}), stood here in the window.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class,
    qualifiers = "w400dp-h800dp-port-mdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
@LooperMode(LooperMode.Mode.PAUSED)
public class TrmxJoinedAzRowTest {

    private static final int SCREEN_WIDTH = 400;
    private static final int SCREEN_HEIGHT = 800;
    private static final char LETTER = 'B';

    private Context context;
    private TermuxActivity screen;
    private FrameLayout window;
    private ActivityController<Activity> activity;
    private float durationScaleBefore;

    @Before
    public void setUp() {
        durationScaleBefore = ReflectionHelpers.getStaticField(ValueAnimator.class, "sDurationScale");
        ReflectionHelpers.setStaticField(ValueAnimator.class, "sDurationScale", 1f);
        context = RuntimeEnvironment.getApplication().getApplicationContext();
    }

    @After
    public void tearDown() {
        if (activity != null) activity.pause().stop().destroy();
        ReflectionHelpers.setStaticField(ValueAnimator.class, "sDurationScale", durationScaleBefore);
    }

    /** Review P1: the activity fills the joined row, and it scrubs. */
    @Test
    public void theJoinedRowIsFilledAndScrubsOnHome() {
        AzScrubRowView joined = homeWithTheJoinedRow();
        ReflectionHelpers.callInstanceMethod(screen, "setUpAppShelf");
        ReflectionHelpers.callInstanceMethod(screen, "syncAzBarHosts");
        ReflectionHelpers.callInstanceMethod(screen, "syncAzScrubLettersAndTint");
        layoutWindow();
        idle();

        assertSame("the scrub serves the joined row", joined,
            ReflectionHelpers.getField(screen, "mAzScrubRowView"));
        assertTrue((Boolean) ReflectionHelpers.callInstanceMethod(screen, "isAzIndexEnabled"));
        List<Character> visible = visibleLetters(joined);
        assertTrue("the activity filled the row's letters: " + visible, visible.contains(LETTER));

        List<Character> letters = visibleLetters(joined);
        float along = (letters.indexOf(LETTER) + 0.5f) / letters.size();
        int[] at = new int[2];
        joined.getLocationOnScreen(at);
        dispatchOn(screen.getWindow().getDecorView(), MotionEvent.ACTION_DOWN,
            at[0] + joined.getWidth() * along, at[1] + joined.getHeight() * 0.5f);
        idle();

        assertEquals("the finger is on the letter", letters.indexOf(LETTER),
            (int) (Integer) ReflectionHelpers.getField(joined, "activeLetterIndex"));
        List<LauncherAppEntry> matches = screen.azEngine().azMatches().visible();
        assertFalse("the scrub produced the letter's apps", matches.isEmpty());
        for (LauncherAppEntry entry : matches)
            assertEquals(LETTER, Character.toUpperCase(entry.label.charAt(0)));
    }

    /**
     * Pong 2026-12-11: the letters as a Dock item parted under the thumb, but no apps fanned beside
     * it. The scrub must lay the matches out on the floating strip and put the layer that draws
     * it on screen.
     */
    @Test
    public void theJoinedRowFansTheLettersAppsOnScreen() {
        AzScrubRowView joined = homeWithTheJoinedRow();
        ReflectionHelpers.callInstanceMethod(screen, "setUpAppShelf");
        ReflectionHelpers.callInstanceMethod(screen, "syncAzBarHosts");
        ReflectionHelpers.callInstanceMethod(screen, "syncAzScrubLettersAndTint");
        layoutWindow();
        idle();

        List<Character> letters = visibleLetters(joined);
        float along = (letters.indexOf(LETTER) + 0.5f) / letters.size();
        int[] at = new int[2];
        joined.getLocationOnScreen(at);
        dispatchOn(screen.getWindow().getDecorView(), MotionEvent.ACTION_DOWN,
            at[0] + joined.getWidth() * along, at[1] + joined.getHeight() * 0.5f);
        idle();

        com.termux.app.launcher.az.AzFloatingStripPolicy.Strip strip =
            ReflectionHelpers.getField(screen.azEngine(), "mAzStrip");
        assertNotNull("the matches were never laid out into a band", strip);
        assertFalse("the band has no slots", strip.isEmpty());
        assertTrue("the band is off screen: " + strip.top + ".." + strip.bottom,
            strip.bottom > 0f && strip.top < SCREEN_HEIGHT);
        View fx = screen.findViewById(R.id.apps_bar_az_label_overlay);
        assertNotNull(fx);
        assertEquals("the layer that draws the strip is not on screen",
            View.VISIBLE, fx.getVisibility());

        dispatchOn(screen.getWindow().getDecorView(), MotionEvent.ACTION_UP,
            at[0] + joined.getWidth() * along, at[1] + joined.getHeight() * 0.5f);
        idle();
        assertNull("the band outlived the finger", ReflectionHelpers.getField(screen.azEngine(), "mAzStrip"));
        assertEquals("the layer is still on screen after the lift", View.GONE, fx.getVisibility());
    }

    /** Review P2: a side column whose band has no height waits for its layout, posting nothing. */
    @Test
    public void aGroupedColumnWaitsForItsBandsLayoutWithoutReposting() {
        homeWithTheJoinedRow();
        FrameLayout band = new FrameLayout(screen);
        FrameLayout host = new FrameLayout(screen);
        band.addView(host);

        assertNull(ReflectionHelpers.callInstanceMethod(screen, "trmxGroupedAzColumn",
            ReflectionHelpers.ClassParameter.from(View.class, host)));
        assertNull(ReflectionHelpers.callInstanceMethod(screen, "trmxGroupedAzColumn",
            ReflectionHelpers.ClassParameter.from(View.class, host)));
        assertSame("it listens on the band", band, ReflectionHelpers.getField(screen, "mAzGroupedBand"));
        assertTrue("nothing queued while the band has no height",
            Shadows.shadowOf(Looper.getMainLooper()).isIdle());

        band.measure(View.MeasureSpec.makeMeasureSpec(40, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY));
        band.layout(0, 0, 40, 300);

        assertNull("laid out: the wait is over", ReflectionHelpers.getField(screen, "mAzGroupedBand"));
    }

    /** Side letters on the wallpaper stay readable by an outline chosen on what is behind them. */
    @Test
    public void aSideColumnIsInkedOnceItStandsSomewhere() {
        homeWithTheJoinedRow();
        ReflectionHelpers.<com.termux.app.page.RestingPage>getField(screen, "mResting")
            .rest(PageKind.HOME, com.termux.app.page.RestingPage.NO_HOME_PAGE);
        DockLayoutStore docks = DockLayoutStore.shared(screen);
        try {
            docks.placeAz("left");
            ReflectionHelpers.callInstanceMethod(screen, "forgetPageLayouts");
            ReflectionHelpers.callInstanceMethod(screen, "syncAzBarHosts");
            AzScrubRowView column = ReflectionHelpers.getField(screen, "mAzBarHostRowView");
            assertNotNull(column);
            layoutWindow();
            idle();

            assertTrue(column.getHeight() > 0);
            assertNotEquals("measured where it stands", android.graphics.Color.TRANSPARENT,
                column.glassBackdrop());
        } finally {
            docks.placeAz("bottom");
        }
    }

    /** What stands bare on Home's wallpaper was read before its tint stood, or on a Workspace's ground. */
    @Test
    public void aNewGroundWithHomeInFrontInksItsNamesAndSideLettersAgain() throws Exception {
        homeWithTheJoinedRow();
        ReflectionHelpers.<com.termux.app.page.RestingPage>getField(screen, "mResting")
            .rest(PageKind.HOME, com.termux.app.page.RestingPage.NO_HOME_PAGE);
        // Home's names ask the page's style for its Look each time they are read.
        int[] names = {0};
        com.termux.app.wall.WidgetPaneFrame home = new com.termux.app.wall.WidgetPaneFrame(screen);
        Class<?> style = com.termux.app.terminal.PaneSurfaceStyle.class;
        ReflectionHelpers.setField(home, "mStyle", java.lang.reflect.Proxy.newProxyInstance(style.getClassLoader(),
            new Class<?>[] {style}, (proxy, method, args) -> {
                names[0]++;
                return ReflectionHelpers.defaultValueForType(method.getReturnType().getName());
            }));
        com.termux.app.wall.PaneWallLayout row = new com.termux.app.wall.PaneWallLayout(screen);
        com.termux.app.wall.PaneWallController wall = new com.termux.app.wall.PaneWallController(
            row, com.termux.app.wall.WallFacts.NONE);
        ReflectionHelpers.setField(wall, "mWidgetsPage", home);
        DockLayoutStore docks = DockLayoutStore.shared(screen);
        try {
            docks.placeAz("left");
            ReflectionHelpers.callInstanceMethod(screen, "forgetPageLayouts");
            ReflectionHelpers.callInstanceMethod(screen, "syncAzBarHosts");
            layoutWindow();
            idle();
            ReflectionHelpers.setField(screen, "mPaneWallController", wall);
            AzScrubRowView column = ReflectionHelpers.getField(screen, "mAzBarHostRowView");
            com.termux.app.chrome.ScreenGround.Host ground = (com.termux.app.chrome.ScreenGround.Host)
                ReflectionHelpers.callConstructor(Class.forName("com.termux.app.TermuxActivity$GroundHost"),
                    ReflectionHelpers.ClassParameter.from(TermuxActivity.class, screen));

            column.setTextColor(android.graphics.Color.RED);
            ReflectionHelpers.setField(screen, "mStackPosition", 1f);
            ground.onGroundChanged(false);
            assertEquals("a Workspace's ground is not theirs", android.graphics.Color.RED, column.getCurrentTextColor());
            assertEquals(0, names[0]);

            ReflectionHelpers.setField(screen, "mStackPosition", 0f);
            ReflectionHelpers.setField(row, "mCurrent", PageKind.ASSISTANT);
            ground.onGroundChanged(false);
            assertEquals("nor the Assistant's", android.graphics.Color.RED, column.getCurrentTextColor());
            assertEquals(0, names[0]);

            ReflectionHelpers.setField(row, "mCurrent", PageKind.HOME);
            ground.onGroundChanged(false);
            assertNotEquals("Home's is", android.graphics.Color.RED, column.getCurrentTextColor());
            assertTrue(names[0] > 0);

            column.setTextColor(android.graphics.Color.RED);
            names[0] = 0;
            ReflectionHelpers.callInstanceMethod(screen, "inkOnPicture");
            assertNotEquals("Home turned to another of its pages", android.graphics.Color.RED,
                column.getCurrentTextColor());
            assertTrue(names[0] > 0);

            names[0] = 0;
            ReflectionHelpers.callInstanceMethod(screen, "doSettlePlaceChrome",
                ReflectionHelpers.ClassParameter.from(PageKind.class, PageKind.HOME));
            assertTrue("a slide hears of its ground before it may be read", names[0] > 0);
        } finally {
            docks.placeAz("bottom");
        }
    }

    /** Hide in the letters' popup used to write a layout nothing on Home reads. */
    @Test
    public void hidePutsHomesSideLettersAway() throws Exception {
        homeWithTheJoinedRow();
        ReflectionHelpers.<com.termux.app.page.RestingPage>getField(screen, "mResting")
            .rest(PageKind.HOME, com.termux.app.page.RestingPage.NO_HOME_PAGE);
        DockLayoutStore docks = DockLayoutStore.shared(screen);
        try {
            docks.placeAz("left");
            ReflectionHelpers.callInstanceMethod(screen, "forgetPageLayouts");
            ReflectionHelpers.callInstanceMethod(screen, "syncAzBarHosts");
            AzScrubRowView column = ReflectionHelpers.getField(screen, "mAzBarHostRowView");
            assertTrue("the letters stand on the side", column.isShown());

            com.termux.app.surfaces.SurfaceLongPress.Host popup =
                (com.termux.app.surfaces.SurfaceLongPress.Host) ReflectionHelpers.callConstructor(
                    Class.forName("com.termux.app.TermuxActivity$SurfaceLongPressHost"),
                    ReflectionHelpers.ClassParameter.from(TermuxActivity.class, screen));
            popup.hideLetters();
            ReflectionHelpers.callInstanceMethod(screen, "forgetPageLayouts");
            ReflectionHelpers.callInstanceMethod(screen, "syncAzBarHosts");

            assertFalse("and are put away", column.isShown());
        } finally {
            docks.placeAz("bottom");
        }
    }

    /** Home with the A–Z at the bottom: the row the control bar lends the letters, in the window. */
    private AzScrubRowView homeWithTheJoinedRow() {
        screen = Robolectric.buildActivity(TermuxActivity.class).get();
        screen.setContentView(R.layout.activity_termux);
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(screen, false);
        assertNotNull(preferences);
        // An install that had the letters at the bottom: the migration reads it once into Home's layout.
        preferences.getSharedPreferences().edit()
            .putString(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_HOME_AZ_EDGE, "bottom")
            .commit();
        ReflectionHelpers.setField(screen, "mPreferences", preferences);

        AppShelf shelf = new AppShelf(screen.findViewById(android.R.id.content));
        ReflectionHelpers.setField(screen, "mAppShelf", shelf);
        shelf.setAppDataProvider(loadedCatalogue());
        shelf.reloadAllApps();

        AzScrubRowView joined = new AzScrubRowView(screen);
        ViewGroup content = screen.findViewById(android.R.id.content);
        content.addView(joined, new FrameLayout.LayoutParams(SCREEN_WIDTH - 20, 24,
            android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL));
        ReflectionHelpers.setField(screen, "mAzJoinedRowView", joined);

        activity = Robolectric.buildActivity(Activity.class).setup();
        window = new FrameLayout(activity.get());
        activity.get().setContentView(window);
        window.addView(screen.getWindow().getDecorView(),
            new FrameLayout.LayoutParams(SCREEN_WIDTH, SCREEN_HEIGHT));
        layoutWindow();
        idle();
        return joined;
    }

    private static List<Character> visibleLetters(AzScrubRowView letters) {
        char[] shown = ReflectionHelpers.getField(letters, "visibleLetters");
        List<Character> visible = new ArrayList<>(shown.length);
        for (char c : shown) visible.add(c);
        return visible;
    }

    private void layoutWindow() {
        window.measure(View.MeasureSpec.makeMeasureSpec(SCREEN_WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(SCREEN_HEIGHT, View.MeasureSpec.EXACTLY));
        window.layout(0, 0, SCREEN_WIDTH, SCREEN_HEIGHT);
    }

    private void dispatchOn(View view, int action, float x, float y) {
        long now = android.os.SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, y, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    private LauncherAppDataProvider loadedCatalogue() {
        ShadowPackageManager packageManager = Shadows.shadowOf(context.getPackageManager());
        Intent launcherIntent = new Intent(Intent.ACTION_MAIN, null);
        launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        for (char letter : new char[] {'B', 'C'}) {
            for (int i = 0; i < 3; i++) {
                ResolveInfo resolveInfo = new ResolveInfo();
                resolveInfo.activityInfo = new ActivityInfo();
                resolveInfo.activityInfo.packageName = "com.example." + letter + i;
                resolveInfo.activityInfo.name = "Main" + letter + i;
                resolveInfo.activityInfo.applicationInfo = context.getApplicationInfo();
                resolveInfo.activityInfo.nonLocalizedLabel = letter + "ravo " + i;
                packageManager.addResolveInfoForIntent(launcherIntent, resolveInfo);
            }
        }
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        provider.invalidate();
        provider.getAllAppsBlocking();
        assertTrue(provider.hasLoadedApps());
        return provider;
    }

    private void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS);
    }
}
