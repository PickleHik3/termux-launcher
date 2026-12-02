package com.termux.app.launcher.folder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** An open folder's order while one of its apps is dragged inside it. */
public class FolderDragOrderTest {

    @Test
    public void heldForwardTheAppsBetweenStepBack() {
        // A held from 1 over slot 3: B C D -> the held at 3, C and D one back.
        assertEquals(0, FolderDragOrder.shownSlot(0, 1, 3));
        assertEquals(3, FolderDragOrder.shownSlot(1, 1, 3));
        assertEquals(1, FolderDragOrder.shownSlot(2, 1, 3));
        assertEquals(2, FolderDragOrder.shownSlot(3, 1, 3));
        assertEquals(4, FolderDragOrder.shownSlot(4, 1, 3));
    }

    @Test
    public void heldBackTheAppsBetweenStepOn() {
        assertEquals(0, FolderDragOrder.shownSlot(3, 3, 0));
        assertEquals(1, FolderDragOrder.shownSlot(0, 3, 0));
        assertEquals(3, FolderDragOrder.shownSlot(2, 3, 0));
        assertEquals(4, FolderDragOrder.shownSlot(4, 3, 0));
    }

    @Test
    public void heldInItsOwnSlotMovesNothing() {
        for (int i = 0; i < 4; i++) assertEquals(i, FolderDragOrder.shownSlot(i, 2, 2));
    }

    @Test
    public void releaseMatchesWhatWasShown() {
        List<String> apps = new ArrayList<>(Arrays.asList("a", "b", "c", "d"));
        assertTrue(FolderDragOrder.move(apps, 1, 3));
        assertEquals(Arrays.asList("a", "c", "d", "b"), apps);
        String[] shown = new String[4];
        List<String> before = Arrays.asList("a", "b", "c", "d");
        for (int i = 0; i < 4; i++) shown[FolderDragOrder.shownSlot(i, 1, 3)] = before.get(i);
        assertEquals(apps, Arrays.asList(shown));
    }

    @Test
    public void outOfRangeMovesNothing() {
        List<String> apps = new ArrayList<>(Arrays.asList("a", "b"));
        assertFalse(FolderDragOrder.move(apps, 0, 2));
        assertFalse(FolderDragOrder.move(apps, -1, 0));
        assertFalse(FolderDragOrder.move(apps, 1, 1));
        assertEquals(Arrays.asList("a", "b"), apps);
    }
}
