package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Application;
import android.content.ComponentName;
import android.os.Build;
import android.os.Bundle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.LinkedHashMap;
import java.util.Map;

/** Where a wall's items land when Columns or Rows change; nothing is ever dropped. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class WidgetGridReflowTest {

    private static LauncherWidgetRecord record(int id, WidgetCellRect cell, int page) {
        return new LauncherWidgetRecord(id, new ComponentName("pkg", "P" + id), 0,
            LauncherWidgetRecord.State.ACTIVE, cell, page, new Bundle(), null);
    }

    private static Map<Integer, LauncherWidgetRecord> wall(LauncherWidgetRecord... records) {
        LinkedHashMap<Integer, LauncherWidgetRecord> map = new LinkedHashMap<>();
        for (LauncherWidgetRecord record : records) map.put(record.appWidgetId, record);
        return map;
    }

    @Test public void aGridThatStillHoldsEverythingMovesNothing() {
        Map<Integer, LauncherWidgetRecord> before = wall(
            record(1, new WidgetCellRect(0, 0, 2, 2), 0), record(2, new WidgetCellRect(2, 1, 3, 2), 0));
        int[] pages = {1};
        Map<Integer, LauncherWidgetRecord> after =
            WidgetGridReflow.reflow(before, new WidgetGridDefinition(8, 6), pages);
        assertNotNull(after);
        assertEquals(new WidgetCellRect(0, 0, 2, 2), after.get(1).cell);
        assertEquals(new WidgetCellRect(2, 1, 3, 2), after.get(2).cell);
        assertEquals(1, pages[0]);
    }

    @Test public void anItemPastTheNewEdgeMovesInward() {
        int[] pages = {1};
        Map<Integer, LauncherWidgetRecord> after = WidgetGridReflow.reflow(
            wall(record(1, new WidgetCellRect(5, 7, 6, 8), 0)), new WidgetGridDefinition(3, 4), pages);
        assertEquals(new WidgetCellRect(3, 2, 4, 3), after.get(1).cell);
        assertEquals(0, after.get(1).page);
    }

    @Test public void aWideItemIsCutToTheGridAndKeptOnItsPage() {
        int[] pages = {1};
        Map<Integer, LauncherWidgetRecord> after = WidgetGridReflow.reflow(
            wall(record(1, new WidgetCellRect(0, 0, 8, 2), 0)), new WidgetGridDefinition(3, 6), pages);
        assertEquals(new WidgetCellRect(0, 0, 6, 2), after.get(1).cell);
        assertEquals(0, after.get(1).page);
    }

    @Test public void anItemWithNoRoomOnItsPageGetsANewPage() {
        int[] pages = {1};
        Map<Integer, LauncherWidgetRecord> after = WidgetGridReflow.reflow(wall(
            record(1, new WidgetCellRect(0, 0, 4, 3), 0),
            record(2, new WidgetCellRect(0, 3, 4, 5), 0)), new WidgetGridDefinition(2, 4), pages);
        assertEquals(0, after.get(1).page);
        assertEquals(1, after.get(2).page);
        assertEquals(2, pages[0]);
    }

    @Test public void everyItemSurvivesTheSmallestGrid() {
        LinkedHashMap<Integer, LauncherWidgetRecord> many = new LinkedHashMap<>();
        for (int i = 1; i <= 12; i++) {
            many.put(i, record(i, new WidgetCellRect(i % 6, i % 8, i % 6 + 2, i % 8 + 2), 0));
        }
        int[] pages = {1};
        Map<Integer, LauncherWidgetRecord> after =
            WidgetGridReflow.reflow(many, new WidgetGridDefinition(3, 3), pages);
        assertNotNull(after);
        assertEquals(12, after.size());
        for (LauncherWidgetRecord record : after.values()) {
            assertEquals(true, record.cell.right <= 3 && record.cell.bottom <= 3);
        }
    }
}
