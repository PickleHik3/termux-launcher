package com.termux.app.editmode;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.things.Thing;
import com.termux.app.things.ThingIds;
import com.termux.app.things.ThingProvider;
import com.termux.app.things.ThingRegistry;

import org.junit.Test;

import java.util.List;

/**
 * What a press on Arrange's board selects. In Arrange the place in front is the Dock, so the Dock's
 * own thing reads as a child of the Dock; taking it swallowed every press on a free cell, a page
 * dot and Add row before the board saw it (seen on an emulator, 2026-12-08).
 */
public class ArrangeHitTest {

    private static final ThingProvider NOBODY = new ThingProvider() {
        @Nullable @Override public Thing hitTest(float x, float y) { return null; }
        @Override public void things(@NonNull List<Thing> out) { }
    };

    private static ThingRegistry.Hit hit(String id, String parent) {
        return new ThingRegistry.Hit(NOBODY, new Thing(id, "kind", parent, "label", () -> null), null);
    }

    @Test public void aPressOnTheDockItselfIsLeftToTheBoard() {
        assertNull(EditModeController.arrangeHit(hit(ThingIds.DOCK, ThingIds.DOCK)));
    }

    @Test public void aDockRowOrItemIsTaken() {
        ThingRegistry.Hit item = hit(ThingIds.DOCK_ITEM_PREFIX + "2.0.3", ThingIds.DOCK);
        assertSame(item, EditModeController.arrangeHit(item));
    }

    @Test public void anythingOutsideTheDockIsNotTheBoards() {
        assertNull(EditModeController.arrangeHit(hit("widget:7", ThingIds.HOME)));
        assertNull(EditModeController.arrangeHit(null));
    }
}
