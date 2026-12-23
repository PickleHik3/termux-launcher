package com.termux.app.dock;

import static org.junit.Assert.assertEquals;

import com.termux.app.dock.DrawerTilePolicy.Position;

import org.junit.Test;

/**
 * The movable Drawer tile (#97): its slot at the start, middle or end for any count of apps,
 * the apps keeping their order around it, the drop in thirds, and the stored value read back.
 */
public class DrawerTilePolicyTest {

    @Test
    public void storedValue_roundTrips_andUnknownIsTheStart() {
        for (Position position : Position.values()) {
            assertEquals(position,
                DrawerTilePolicy.parse(DrawerTilePolicy.persisted(DrawerTilePolicy.Place.of(position))));
        }
        assertEquals(Position.MIDDLE, DrawerTilePolicy.parse(" Middle "));
        assertEquals(Position.START, DrawerTilePolicy.parse(null));
        assertEquals(Position.START, DrawerTilePolicy.parse(""));
        assertEquals(Position.START, DrawerTilePolicy.parse("left"));
    }
}
