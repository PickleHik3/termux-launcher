package com.termux.app.launcher.items;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.items.ItemTargets.Kind;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedFolderItem;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The table of what each drop target takes (spec section 4.3) and the landing values. */
public class ItemTargetContractTest {

    private static final Payload APP = new Payload.App(new AppRef("com.a", "com.a.Main"));
    private static final Payload APP_B = new Payload.App(new AppRef("com.b", "com.b.Main"));
    private static final Payload FOLDER = new Payload.Folder(new PinnedFolderItem("f", "F"));
    private static final Payload SHORTCUT = new Payload.Shortcut(-3);
    private static final Payload WIDGET = new Payload.Widget(12);

    /** One row of the table: app, folder, shortcut, widget. */
    private static void row(Kind target, boolean app, boolean folder, boolean shortcut,
                            boolean widget) {
        assertEquals(target + " app", app, ItemTargets.takes(target, APP));
        assertEquals(target + " folder", folder, ItemTargets.takes(target, FOLDER));
        assertEquals(target + " shortcut", shortcut, ItemTargets.takes(target, SHORTCUT));
        assertEquals(target + " widget", widget, ItemTargets.takes(target, WIDGET));
    }

    @Test public void everyTargetTakesWhatTheTableSays() {
        row(Kind.HOME_PAGE, true, true, true, true);
        row(Kind.DOCK, true, true, false, false);
        row(Kind.OPEN_FOLDER, true, false, false, false);
        row(Kind.REMOVE, true, true, true, true);
        row(Kind.UNINSTALL, true, false, false, false);
        row(Kind.V1_DOCK, true, false, false, false);
    }

    @Test public void aStackGoesToTheDockAsItsAppsAndFoldersInPickOrder() {
        Payload.Stack stack = new Payload.Stack(Arrays.asList(WIDGET, APP, FOLDER, SHORTCUT, APP_B));
        List<Payload> dock = ItemTargets.takenOf(Kind.DOCK, stack);
        assertEquals(3, dock.size());
        assertSame(APP, dock.get(0));
        assertSame(FOLDER, dock.get(1));
        assertSame(APP_B, dock.get(2));
        assertEquals(Arrays.asList(APP, APP_B), ItemTargets.takenOf(Kind.V1_DOCK, stack));
        assertTrue(ItemTargets.takes(Kind.DOCK, stack));
        assertTrue(ItemTargets.takes(Kind.HOME_PAGE, stack));
        assertFalse(ItemTargets.takes(Kind.REMOVE, stack));
        assertFalse(ItemTargets.takes(Kind.OPEN_FOLDER, stack));
    }

    @Test public void aStackOfWidgetsOnlyIsNotTakenByTheDock() {
        Payload.Stack stack = new Payload.Stack(Arrays.asList(WIDGET, SHORTCUT));
        assertFalse(ItemTargets.takes(Kind.DOCK, stack));
        assertFalse(ItemTargets.takes(Kind.V1_DOCK, stack));
        assertTrue(ItemTargets.takes(Kind.HOME_PAGE, stack));
    }

    @Test public void anOpenFolderTakesAStackOnlyWhenEveryItemIsAnApp() {
        assertTrue(ItemTargets.takes(Kind.OPEN_FOLDER, new Payload.Stack(Arrays.asList(APP, APP_B))));
        assertFalse(ItemTargets.takes(Kind.OPEN_FOLDER,
            new Payload.Stack(Arrays.asList(APP, FOLDER))));
    }

    @Test public void onlyASingleAppArmsAMergeOnTheDock() {
        assertTrue(ItemTargets.armsMerge(Kind.DOCK, APP));
        assertFalse(ItemTargets.armsMerge(Kind.DOCK, FOLDER));
        assertFalse(ItemTargets.armsMerge(Kind.DOCK, new Payload.Stack(Arrays.asList(APP, APP_B))));
        assertTrue(ItemTargets.armsMerge(Kind.HOME_PAGE,
            new Payload.Stack(Arrays.asList(APP, APP_B))));
        assertFalse(ItemTargets.armsMerge(Kind.HOME_PAGE,
            new Payload.Stack(Arrays.asList(APP, WIDGET))));
    }

    @Test public void aStackInAStackIsLaidFlat() {
        Payload.Stack inner = new Payload.Stack(Arrays.asList(APP, APP_B));
        Payload.Stack outer = new Payload.Stack(Arrays.asList(inner, FOLDER));
        assertEquals(Arrays.asList(APP, APP_B, FOLDER), outer.items);
    }

    @Test public void landingsAreValues() {
        assertEquals(ItemTarget.Landing.insert(2), ItemTarget.Landing.insert(2));
        assertNotEquals(ItemTarget.Landing.insert(2), ItemTarget.Landing.merge(2));
        assertEquals(ItemTarget.Landing.append(), ItemTarget.Landing.append());
        assertEquals(ItemTarget.Landing.at(1f, 2f), ItemTarget.Landing.at(1f, 2f));
        assertNotEquals(ItemTarget.Landing.at(1f, 2f), ItemTarget.Landing.at(1f, 3f));
    }

    @Test public void aStackDropThatTookNothingIsRefused() {
        assertSame(ItemTarget.Dropped.REFUSED,
            ItemTarget.Dropped.took(Collections.<Payload>emptyList(), null));
        ItemTarget.Dropped took = ItemTarget.Dropped.took(Collections.singletonList(APP), null);
        assertTrue(took.taken);
        assertEquals(Collections.singletonList(APP), took.took);
    }
}
