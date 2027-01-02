package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.DockLayoutKind;

import org.junit.Test;

public class AzPlaceWatchTest {

    private static DockLayouts at(String edge) {
        DockLayouts shipped = DockLayoutDefaults.shipped(false, false, false);
        return shipped.with(DockLayoutKind.HOME, AzEdgeMigration.place(shipped.of(DockLayoutKind.HOME), edge));
    }

    @Test
    public void theFirstMoveAfterAStartIsAChange() {
        AzPlaceWatch watch = new AzPlaceWatch(at(AzEdgeMigration.OFF));
        assertTrue(watch.moved(at(AzEdgeMigration.LEFT)));
    }

    @Test
    public void aLayoutThatLeavesTheStripWhereItStoodIsNoChange() {
        AzPlaceWatch watch = new AzPlaceWatch(at(AzEdgeMigration.BOTTOM));
        assertFalse(watch.moved(at(AzEdgeMigration.BOTTOM)));
        assertTrue(watch.moved(at(AzEdgeMigration.OFF)));
        assertFalse(watch.moved(at(AzEdgeMigration.OFF)));
        assertTrue(watch.moved(at(AzEdgeMigration.RIGHT)));
    }
}
