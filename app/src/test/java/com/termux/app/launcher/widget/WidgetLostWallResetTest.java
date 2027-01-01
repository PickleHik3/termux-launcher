package com.termux.app.launcher.widget;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.os.Build;
import android.os.Bundle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Widgets none of which Android knows any more — Home was restored onto another device, or the host's
 * own data wiped — go together and that is said once, instead of leaving a page of placeholders. What is
 * the launcher's own stays, and so do the pages. One provider going while its neighbours stay is another matter.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class WidgetLostWallResetTest {
    @Test public void policyReadsOnlyTheWholesaleLossAsALostWall() {
        List<LauncherWidgetRecord> wall = Arrays.asList(
            record(5, LauncherWidgetRecord.State.ACTIVE),
            record(6, LauncherWidgetRecord.State.ACTIVE));
        assertTrue(WidgetProviderReconcilePolicy.isWallLost(wall, owned(), false));
        // One survivor is enough to keep this a per-widget matter.
        assertFalse(WidgetProviderReconcilePolicy.isWallLost(wall, owned(6), false));
        // An add in flight defers the question to the reconciliation after it settles.
        assertFalse(WidgetProviderReconcilePolicy.isWallLost(wall, owned(), true));
        // A single widget cannot be told apart from an ordinary uninstall.
        assertFalse(WidgetProviderReconcilePolicy.isWallLost(
            Collections.singletonList(record(5, LauncherWidgetRecord.State.ACTIVE)),
            owned(), false));
        assertFalse(WidgetProviderReconcilePolicy.isWallLost(
            Collections.<LauncherWidgetRecord>emptyList(), owned(), false));
    }

    @Test public void tombstonesCountAndDeletionsDoNot() {
        // Placeholders left by an earlier loss are part of the wall that is going.
        assertTrue(WidgetProviderReconcilePolicy.isWallLost(Arrays.asList(
            record(5, LauncherWidgetRecord.State.ACTIVE),
            record(6, LauncherWidgetRecord.State.PROVIDER_MISSING)), owned(), false));
        // A record already on its way out proves nothing either way.
        assertFalse(WidgetProviderReconcilePolicy.isWallLost(Arrays.asList(
            record(5, LauncherWidgetRecord.State.ACTIVE),
            record(6, LauncherWidgetRecord.State.DELETING)), owned(), false));
    }

    @Test public void onlyAndroidsWidgetsGoAndThatIsSaidOnce() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LauncherWidgetRepository repository = WidgetTestFixtures.repository();
        home(repository);
        WidgetTestFixtures.Platform platform = new WidgetTestFixtures.Platform(activity);
        // The host knows none of these IDs: exactly what a restore onto another device leaves.
        LauncherWidgetHostController controller =
            new LauncherWidgetHostController(activity, repository, platform);
        List<LauncherWidgetHostController.AddResult> heard = new ArrayList<>();
        controller.setListener(heard::add);
        controller.onProvidersChanged();

        assertStays(repository);
        assertTrue(platform.deleted.isEmpty());
        assertEquals(1, Collections.frequency(heard,
            LauncherWidgetHostController.AddResult.WIDGETS_LOST));

        // Nothing is left to lose, so a second pass is silent.
        heard.clear();
        controller.onProvidersChanged();
        assertFalse(heard.contains(LauncherWidgetHostController.AddResult.WIDGETS_LOST));
        assertStays(repository);
    }

    @Test public void oneProviderGoingWhileOthersLiveStillTombstonesThatWidgetAlone() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LauncherWidgetRepository repository = WidgetTestFixtures.repository();
        repository.putRecord(new LauncherWidgetRecord(5, WidgetTestFixtures.PROVIDER, 0,
            LauncherWidgetRecord.State.ACTIVE, new WidgetCellRect(0, 0, 1, 1), new Bundle(), null));
        repository.putRecord(new LauncherWidgetRecord(6, WidgetTestFixtures.PROVIDER, 0,
            LauncherWidgetRecord.State.ACTIVE, new WidgetCellRect(1, 0, 2, 1), new Bundle(), null));
        WidgetTestFixtures.Platform platform = new WidgetTestFixtures.Platform(activity);
        platform.info.put(5, WidgetTestFixtures.info(false));
        platform.info.put(6, WidgetTestFixtures.info(false));
        LauncherWidgetHostController controller =
            new LauncherWidgetHostController(activity, repository, platform);

        platform.info.remove(6);
        controller.onProvidersChanged();

        assertEquals(LauncherWidgetRecord.State.ACTIVE, repository.get(5).state);
        assertEquals(LauncherWidgetRecord.State.PROVIDER_MISSING, repository.get(6).state);
        assertEquals(Collections.singletonList(6), platform.deleted);
    }

    @Test public void anAddInFlightIsNotCollateral() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LauncherWidgetRepository repository = WidgetTestFixtures.repository();
        // The first cell is left free: that is where the reservation below sits.
        repository.putRecord(new LauncherWidgetRecord(5, WidgetTestFixtures.PROVIDER, 0,
            LauncherWidgetRecord.State.ACTIVE, new WidgetCellRect(1, 0, 2, 1), new Bundle(), null));
        repository.putRecord(new LauncherWidgetRecord(6, WidgetTestFixtures.PROVIDER, 0,
            LauncherWidgetRecord.State.ACTIVE, new WidgetCellRect(2, 0, 3, 1), new Bundle(), null));
        WidgetAddTransaction pending = new WidgetAddTransaction("token", 7,
            WidgetTestFixtures.PROVIDER, 0, WidgetAddTransaction.Stage.COMMITTING,
            new Bundle(), System.currentTimeMillis());
        repository.setPending(pending);
        WidgetTestFixtures.Platform platform = new WidgetTestFixtures.Platform(activity);
        platform.info.put(7, WidgetTestFixtures.info(false));
        LauncherWidgetHostController controller =
            new LauncherWidgetHostController(activity, repository, platform);

        controller.reconcileProviders();

        // The wall was not swept out from under the widget being added; the two it already held
        // take the per-widget path instead.
        assertEquals(LauncherWidgetRecord.State.PROVIDER_MISSING, repository.get(5).state);
        assertEquals(LauncherWidgetRecord.State.PROVIDER_MISSING, repository.get(6).state);
    }

    /** Home tidies empty pages away whenever something on it changes, and when it starts. */
    @Test public void aPageTheyLeaveEmptyStaysUntilSomethingHasBeenOnIt() {
        WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();
        LauncherWidgetRepository repository = new LauncherWidgetRepository(storage);
        home(repository);
        assertTrue(repository.removeAppWidgets());
        assertTrue(repository.trimEmptyPages());
        assertStays(repository);

        LauncherWidgetRepository started = new LauncherWidgetRepository(storage);
        assertTrue(started.trimEmptyPages());
        assertStays(started);

        started.putRecord(widget(7, new WidgetCellRect(0, 0, 1, 1), 1));
        started.removeRecord(7);
        assertTrue(started.trimEmptyPages());
        assertEquals("then it goes as every other", 2, started.pageCount());
    }

    /** Android counts from the beginning again: a new widget is no heir to the one that had its number. */
    @Test public void aNewWidgetWithALostOnesNumberStaysWhereItWasPut() {
        LauncherWidgetRepository repository = WidgetTestFixtures.repository();
        repository.applyOrientation("portrait", 5, 4);
        home(repository);
        repository.applyOrientation("landscape", 5, 4);
        assertTrue(repository.removeAppWidgets());
        WidgetCellRect put = new WidgetCellRect(2, 3, 3, 4);
        assertTrue(repository.putRecord(widget(5, put, 2)));

        assertTrue(repository.applyOrientation("portrait", 5, 4));

        assertEquals(put, repository.get(5).cell);
        assertEquals(2, repository.get(5).page);
        assertEquals("the launcher's own are where portrait has them", new WidgetCellRect(0, 2, 2, 4), repository.get(-1).cell);
    }

    /** The same for one that was taken off Home with the screen turned, before the others were lost. */
    @Test public void norToOneThatWasRemovedWithTheScreenTurned() {
        LauncherWidgetRepository repository = WidgetTestFixtures.repository();
        repository.applyOrientation("portrait", 5, 4);
        home(repository);
        repository.applyOrientation("landscape", 5, 4);
        assertTrue(repository.removeRecord(5));
        assertTrue(repository.removeAppWidgets());
        WidgetCellRect put = new WidgetCellRect(2, 3, 3, 4);
        assertTrue(repository.putRecord(widget(5, put, 2)));

        assertTrue(repository.applyOrientation("portrait", 5, 4));

        assertEquals(put, repository.get(5).cell);
    }

    /** Home came to a phone that holds fewer columns than it was laid out on, and the full page was cut round them. */
    @Test public void whatTheyPushedAsideOnASmallerScreenGoesBack() {
        LauncherWidgetRepository repository = WidgetTestFixtures.repository();
        WidgetGridDefinition chosen = new WidgetGridDefinition(4, 6), cut = new WidgetGridDefinition(4, 5);
        assertTrue(repository.setGridDefinition(chosen));
        repository.putRecord(widget(5, new WidgetCellRect(0, 0, 5, 2), 0));
        repository.putRecord(widget(6, new WidgetCellRect(0, 2, 5, 4), 0));
        WidgetCellRect corner = new WidgetCellRect(5, 3, 6, 4);
        assertTrue(repository.putRecord(LauncherWidgetRecord.app(-2, APP, corner, 0, null)));
        assertTrue(repository.setGridDefinition(cut, true));
        assertEquals("the icon is pushed off the page", 2, repository.pageCount());

        assertTrue(repository.removeAppWidgets());

        assertEquals(cut, repository.gridDefinition());
        assertEquals(1, repository.pageCount());
        assertEquals(0, repository.get(-2).page);
        assertTrue("a wider screen has it where it was", repository.setGridDefinition(chosen, true));
        assertEquals(corner, repository.get(-2).cell);
    }

    /** One of them stands on a page that is out of sight while its removal can be undone. */
    @Test public void onesOnAPageThatIsPutAsideGoToo() {
        WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();
        WidgetDropSettleTest.WallOwner wall = new WidgetDropSettleTest.WallOwner();
        LauncherWidgetRepository repository = new LauncherWidgetRepository(storage, wall);
        home(repository);
        List<Integer> pages = wall.ids;
        int second = pages.remove(1);
        repository.onHomePagesChanged();
        assertTrue(repository.removeAppWidgets());
        pages.add(1, second);
        repository.onHomePagesChanged();
        assertNull(repository.get(6));
        assertEquals(3, repository.pageCount());
    }

    @Test public void aHomeThatCannotBeSavedKeepsThem() {
        WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();
        LauncherWidgetRepository repository = new LauncherWidgetRepository(storage);
        home(repository);
        storage.fail = true;
        assertFalse(repository.removeAppWidgets());
        assertEquals(4, repository.records().size());
        assertTrue(repository.freshPages().isEmpty());
    }

    /** Three pages: a widget of Android's beside a clock of the launcher's, one alone, and an app icon. */
    private static void home(LauncherWidgetRepository repository) {
        while (repository.pageCount() < 3) repository.addPage();
        assertTrue(repository.putRecord(widget(5, new WidgetCellRect(0, 0, 2, 2), 0)));
        assertTrue(repository.putRecord(LauncherWidgetRecord.builtin(-1, "clock", new WidgetCellRect(0, 2, 2, 4), 0, null)));
        assertTrue(repository.putRecord(widget(6, new WidgetCellRect(1, 1, 3, 3), 1)));
        assertTrue(repository.putRecord(LauncherWidgetRecord.app(-2, APP, new WidgetCellRect(3, 4, 4, 5), 2, null)));
    }

    private static void assertStays(LauncherWidgetRepository repository) {
        assertEquals(2, repository.records().size());
        assertEquals(new WidgetCellRect(0, 2, 2, 4), repository.get(-1).cell);
        assertEquals(0, repository.get(-1).page);
        assertEquals(new WidgetCellRect(3, 4, 4, 5), repository.get(-2).cell);
        assertEquals(2, repository.get(-2).page);
        assertEquals(3, repository.pageCount());
        assertNull(repository.pending());
    }

    private static final com.termux.app.launcher.model.AppRef APP =
        new com.termux.app.launcher.model.AppRef("an.app", "an.app.Main", -1, 0, false, "An app");

    private static LauncherWidgetRecord widget(int id, WidgetCellRect cell, int page) {
        return new LauncherWidgetRecord(id, WidgetTestFixtures.PROVIDER, 0, LauncherWidgetRecord.State.ACTIVE, cell, new Bundle(), null)
            .withPage(page);
    }

    private static Set<Integer> owned(Integer... ids) {
        return new HashSet<>(Arrays.asList(ids));
    }

    private static LauncherWidgetRecord record(int id, LauncherWidgetRecord.State state) {
        return new LauncherWidgetRecord(id, new ComponentName("pkg", "Provider"), 0, state,
            new Bundle(), null);
    }
}
