package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Looper;

import com.termux.app.launcher.data.LauncherUsageStatsStore;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.shared.termux.TermuxConstants;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The palette's tiles take an app's use from two stores, its runs here and its launches anywhere,
 * at the higher of the two: an old favourite opened once must stay down in both.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class CommandPaletteUsageFadeTest {

    @Test public void oneRunDoesNotBringAnOldFavouriteBack() throws Exception {
        LauncherAppEntry old = app("com.example.old");
        LauncherAppEntry now = app("com.example.now");
        LauncherAppEntry open = app("com.example.open");
        String oldKey = CommandPaletteStrip.appKey(old.appRef.stableId());
        String nowKey = CommandPaletteStrip.appKey(now.appRef.stableId());
        String openKey = CommandPaletteStrip.appKey(open.appRef.stableId());
        long longAgo = System.currentTimeMillis() - 200L * 24L * 60L * 60L * 1000L;
        JSONObject habit = new JSONObject().put("count", 900).put("last", longAgo);
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(
            TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE).edit()
            .putString("app_launcher_az_usage_stats_v1",
                new JSONObject().put(old.appRef.stableId(), habit).toString())
            .putString("command_palette_action_stats_v1",
                new JSONObject().put(oldKey, habit).toString())
            .commit();

        LauncherUsageStatsStore launches = new LauncherUsageStatsStore(context);
        CommandPaletteActionStats runs = new CommandPaletteActionStats(context);
        launches.recordLaunch(old.appRef.stableId());
        runs.recordRun(oldKey);
        for (int i = 0; i < 3; i++) {
            launches.recordLaunch(now.appRef.stableId());
            runs.recordRun(nowKey);
        }
        // Gone back to twice and never launched: used all the same.
        for (int i = 0; i < 2; i++) launches.recordReturn(open.appRef.stableId());

        List<LauncherAppEntry> apps = Arrays.asList(old, now, open);
        List<String> expected = Arrays.asList(nowKey, openKey, oldKey);
        assertEquals(expected, tiles(runs, launches, apps));

        // Read back from the stores, each use is the one kept, not the count again.
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertEquals(expected, tiles(new CommandPaletteActionStats(context),
            new LauncherUsageStatsStore(context), apps));
    }

    private static List<String> tiles(CommandPaletteActionStats runs, LauncherUsageStatsStore launches,
                                      List<LauncherAppEntry> apps) {
        long now = System.currentTimeMillis();
        return CommandPaletteStrip.pickKeys(CommandPaletteStrip.tileUsage(runs.decayedScores(now),
            launches.decayedScores(apps, now)), Collections.emptySet(), key -> true, Collections.emptyList(), 4);
    }

    private static LauncherAppEntry app(String pkg) {
        return new LauncherAppEntry(new AppRef(pkg, "Main", -1, -1L, false, ""), pkg, null);
    }
}
