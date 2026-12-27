package com.termux.app.launcher.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.termux.app.launcher.LauncherEntries;
import com.termux.app.launcher.drawer.AppDrawerCategory;
import com.termux.app.launcher.drawer.AppDrawerCategoryBucket;
import com.termux.app.launcher.drawer.AppDrawerCategoryClassifier;
import com.termux.app.launcher.drawer.AppDrawerCuratedCategoryMap;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.shared.termux.TermuxConstants;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class LauncherUsageStatsStoreTest {
    private static final String KEY = "app_launcher_az_usage_stats_v1";
    private Context context;
    private SharedPreferences preferences;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        preferences = context.getSharedPreferences(
            TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE);
        preferences.edit().remove(KEY).commit();
    }

    @Test public void suggestionsExcludeZeroAndOrderCountLastLabelThenStableId() {
        LauncherAppEntry countTwo = app("com.example.count", "Zulu", -1);
        LauncherAppEntry recentBeta = app("com.example.beta", "Beta", -1);
        LauncherAppEntry recentAlphaZ = app("com.example.zed", "Alpha", -1);
        LauncherAppEntry recentAlphaA = app("com.example.alpha", "Alpha", -1);
        LauncherAppEntry zero = app("com.example.zero", "Zero", -1);
        put("{\"" + countTwo.appRef.stableId() + "\":{\"count\":2,\"last\":1},"
            + "\"" + recentBeta.appRef.stableId() + "\":{\"count\":1,\"last\":9},"
            + "\"" + recentAlphaZ.appRef.stableId() + "\":{\"count\":1,\"last\":8},"
            + "\"" + recentAlphaA.appRef.stableId() + "\":{\"count\":1,\"last\":8},"
            + "\"" + zero.appRef.stableId() + "\":{\"count\":0,\"last\":99}}");
        List<LauncherAppEntry> ranked = new LauncherUsageStatsStore(context)
            .rankForSuggestions(Arrays.asList(zero, recentAlphaZ, recentBeta,
                recentAlphaA, countTwo));
        assertEquals(Arrays.asList(countTwo, recentBeta, recentAlphaA, recentAlphaZ), ranked);
    }

    @Test public void profileStableIdsRankIndependently() {
        LauncherAppEntry primary = app("com.example.same", "Same", -1);
        LauncherAppEntry profile = app("com.example.same", "Same clone", 10);
        put("{\"" + profile.appRef.stableId() + "\":{\"count\":3,\"last\":7}}");
        assertEquals(Arrays.asList(profile), new LauncherUsageStatsStore(context)
            .rankForSuggestions(Arrays.asList(primary, profile)));
    }

    @Test public void suggestionRankingDecaysCountsWithAFourteenDayHalfLife() {
        long now = 2_000_000_000_000L;
        long day = 24L * 60L * 60L * 1000L;
        LauncherAppEntry stale = app("com.example.stale", "Stale", -1);
        LauncherAppEntry fresh = app("com.example.fresh", "Fresh", -1);
        // 10 launches 28 days ago decay to 2.5; 3 launches today stay at 3.0.
        put("{\"" + stale.appRef.stableId() + "\":{\"count\":10,\"last\":" + (now - 28L * day)
            + "},\"" + fresh.appRef.stableId() + "\":{\"count\":3,\"last\":" + now + "}}");
        assertEquals(Arrays.asList(fresh, stale), new LauncherUsageStatsStore(context)
            .rankForSuggestions(Arrays.asList(stale, fresh), now));
        assertEquals(2.5, LauncherUsageStatsStore.faded(10, now - 28L * day, now), 1e-9);
        // Future launch timestamps clamp to age zero rather than inflating the score.
        assertEquals(3.0, LauncherUsageStatsStore.faded(3, now + day, now), 1e-9);
    }

    @Test public void decayedScoresCoverOnlyUsedEntriesAndKeyByStableId() {
        long now = 2_000_000_000_000L;
        long day = 24L * 60L * 60L * 1000L;
        LauncherAppEntry used = app("com.example.used", "Used", -1);
        LauncherAppEntry never = app("com.example.never", "Never", -1);
        put("{\"" + used.appRef.stableId() + "\":{\"count\":4,\"last\":" + (now - 14L * day)
            + "}}");
        Map<String, Double> scores = new LauncherUsageStatsStore(context)
            .decayedScores(Arrays.asList(used, never), now);
        assertEquals(1, scores.size());
        assertEquals(2.0, scores.get(used.appRef.stableId()), 1e-9);
    }

    @Test public void rankForAzStillIgnoresRecencyIncludesNeverUsedAndKeepsStableTies() {
        LauncherAppEntry firstTie = app("com.example.zed", "Alpha", -1);
        LauncherAppEntry secondTie = app("com.example.alpha", "Alpha", -1);
        LauncherAppEntry never = app("com.example.never", "Never", -1);
        put("{\"" + firstTie.appRef.stableId() + "\":{\"count\":1,\"last\":1},"
            + "\"" + secondTie.appRef.stableId() + "\":{\"count\":1,\"last\":99}}");
        List<LauncherAppEntry> ranked = new LauncherUsageStatsStore(context)
            .rankForAz(Arrays.asList(firstTie, secondTie, never));
        assertEquals(Arrays.asList(firstTie, secondTie, never), ranked);
        assertTrue(new LauncherUsageStatsStore(context).rankForSuggestions(
            Arrays.asList(never)).isEmpty());
    }

    /** Hundreds of launches from last year are gone: one launch today counts one, not the old hundreds. */
    @Test public void oneLaunchTodayDoesNotBringAnOldHabitBack() {
        String old = "com.example.old/Main";
        String now = "com.example.now/Main";
        long today = System.currentTimeMillis();
        long day = 24L * 60L * 60L * 1000L;
        put("{\"" + old + "\":{\"count\":900,\"last\":" + (today - 200L * day) + "}}");
        LauncherUsageStatsStore store = new LauncherUsageStatsStore(context);
        store.recordLaunch(old);
        for (int i = 0; i < 3; i++) store.recordLaunch(now);
        assertTrue(store.use(now, today) > store.use(old, today));
        assertEquals(901, store.launchCount(old));
        assertEquals("half in two weeks", store.use(now, today) / 2.0, store.use(now, today + 14L * day), 0.01);

        // Read back from the store, the use is the one kept, not the count again.
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(
            java.time.Duration.ofSeconds(1));
        assertEquals(store.use(old, today), new LauncherUsageStatsStore(context).use(old, today), 0.01);
    }

    /** An app left open for days is used without being launched: its use grows, the launch rankings stay. */
    @Test public void goingBackToAnOpenWindowIsAUseAndNotALaunch() {
        String open = "x11:linux/gimp";
        LauncherUsageStatsStore store = new LauncherUsageStatsStore(context);
        store.recordLaunch(open);
        store.recordReturn(open);
        store.recordReturn("x11:linux/mpv");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(
            java.time.Duration.ofSeconds(1));
        LauncherUsageStatsStore read = new LauncherUsageStatsStore(context);
        long now = System.currentTimeMillis();
        assertEquals(2.0, read.use(open, now), 0.01);
        assertEquals(1.0, read.use("x11:linux/mpv", now), 0.01);
        assertEquals(1, read.launchCount(open));
        assertEquals(0, read.launchCount("x11:linux/mpv"));
    }

    /** The drawer's tiles and Suggestions follow what is used now: launches fade, and a return counts. */
    @Test public void drawerCategoriesFollowPresentUseAndNotLifetimeLaunches() {
        LauncherAppEntry old = app("com.example.na", "App a", -1);
        LauncherAppEntry open = app("com.example.nb", "App b", -1);
        LauncherAppEntry now = app("com.example.nc", "App c", -1);
        LauncherAppEntry never = app("com.example.nd", "App d", -1);
        long today = System.currentTimeMillis();
        long day = 24L * 60L * 60L * 1000L;
        put("{\"" + old.appRef.stableId() + "\":{\"count\":900,\"last\":" + (today - 200L * day) + "}}");
        LauncherUsageStatsStore store = new LauncherUsageStatsStore(context);
        store.recordLaunch(old.appRef.stableId());
        for (int i = 0; i < 3; i++) store.recordLaunch(now.appRef.stableId());
        for (int i = 0; i < 2; i++) store.recordReturn(open.appRef.stableId());

        List<AppDrawerCategoryBucket> buckets = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.empty()).classify(Arrays.asList(never, old, open, now), store,
            Collections.emptyMap(), System.currentTimeMillis());

        assertEquals(AppDrawerCategory.SUGGESTIONS, buckets.get(0).category);
        assertEquals(Arrays.asList(now, open, old), buckets.get(0).entries());
        assertEquals(AppDrawerCategory.OTHER, buckets.get(1).category);
        assertEquals(Arrays.asList(now, open, old, never), buckets.get(1).previews());
    }

    /** Suggestions are for the other apps: Terminal is used all day and would always lead them. */
    @Test public void suggestionsLeaveTerminalOut() {
        LauncherAppEntry terminal = new LauncherAppEntry(LauncherEntries.terminal(), "Terminal", null);
        LauncherAppEntry maps = app("com.example.maps", "Maps", -1);
        LauncherUsageStatsStore store = new LauncherUsageStatsStore(context);
        for (int i = 0; i < 5; i++) store.recordLaunch(terminal.appRef.stableId());
        store.recordLaunch(maps.appRef.stableId());
        assertEquals(Collections.singletonList(maps), store.rankForSuggestions(Arrays.asList(terminal, maps)));
    }

    private void put(String json) { preferences.edit().putString(KEY, json).commit(); }

    private static LauncherAppEntry app(String pkg, String label, int userId) {
        return new LauncherAppEntry(new AppRef(pkg, "Main", userId, -1L,
            userId >= 0, userId >= 0 ? "Clone" : ""), label, null);
    }
}
