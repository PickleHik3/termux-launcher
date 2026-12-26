package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Bundle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

/**
 * An app widget taken off Home waits for its Undo: whatever else gives host ids back meanwhile, it
 * can come back until the offer is over, and Android has it once it is.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class WidgetRemovalHoldTest {

    @Test public void theWidgetOnOfferCanComeBackAndEveryOtherOneIsAndroids() {
        for (long seed = 0; seed < 60; seed++) run(seed);
    }

    private static void run(long seed) {
        Random random = new Random(seed);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LauncherWidgetRepository repository = WidgetTestFixtures.repository();
        WidgetTestFixtures.Platform platform = new WidgetTestFixtures.Platform(activity);
        LauncherWidgetHostController widgets =
            new LauncherWidgetHostController(activity, repository, platform);
        Set<Integer> home = new TreeSet<>(), android = new TreeSet<>();
        for (int id = 1; id <= 4; id++) {
            platform.info.put(id, WidgetTestFixtures.info(false));
            assertTrue(repository.putRecord(new LauncherWidgetRecord(id, WidgetTestFixtures.PROVIDER,
                0, LauncherWidgetRecord.State.ACTIVE, new WidgetCellRect(id - 1, 0, id, 1), 0,
                new Bundle(), null)));
            home.add(id);
        }
        LauncherWidgetRecord offered = null;
        StringBuilder steps = new StringBuilder("seed " + seed + ":");
        for (int step = 0; step < 14; step++) {
            int id = 1 + random.nextInt(4);
            switch (random.nextInt(5)) {
                case 0:
                case 1:
                    LauncherWidgetRecord record = repository.get(id);
                    if (record == null) continue;
                    steps.append(" remove ").append(id);
                    // A new offer takes the place of the one before it.
                    if (offered != null) android.add(offered.appWidgetId);
                    widgets.removeForUndo(id);
                    offered = record;
                    home.remove(id);
                    break;
                case 2:
                    if (offered == null) continue;
                    steps.append(" undo");
                    assertTrue(steps.toString(),
                        repository.releasing().contains(offered.appWidgetId));
                    assertTrue(steps.toString(), repository.putRecord(offered));
                    home.add(offered.appWidgetId);
                    offered = null;
                    break;
                case 3:
                    steps.append(" over");
                    widgets.giveBackRemoved();
                    if (offered != null) android.add(offered.appWidgetId);
                    offered = null;
                    break;
                default:
                    // The edit bar's Undo, and coming back to the launcher.
                    steps.append(" sweep");
                    widgets.releasePending();
                    widgets.onStop();
                    widgets.onStart();
            }
            Set<Integer> stands = new TreeSet<>();
            for (LauncherWidgetRecord on : repository.records()) stands.add(on.appWidgetId);
            assertEquals(steps.toString(), home, stands);
            assertEquals(steps.toString(), android, new TreeSet<>(platform.deleted));
        }
    }
}
