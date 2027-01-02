package com.termux.app.sight;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class SightPlaceTest {
    private static void is(SightPlace.Kind kind, int number, String name) {
        SightPlace place = SightPlace.of(name);
        assertNotNull(name, place);
        assertEquals(name, kind, place.kind);
        assertEquals(name, number, place.number);
    }

    @Test
    public void aPlaceIsSaidByName() {
        is(SightPlace.Kind.FRONT, 0, null);
        is(SightPlace.Kind.FRONT, 0, "");
        is(SightPlace.Kind.FRONT, 0, "front");
        is(SightPlace.Kind.HOME, 0, " Home ");
        is(SightPlace.Kind.HOME, 2, "home:2");
        is(SightPlace.Kind.WORKSPACE, 0, "workspace");
        is(SightPlace.Kind.WORKSPACE, 12, "workspace:12");
        is(SightPlace.Kind.DISPLAY, 0, "display");
    }

    @Test
    public void whatIsNoPlaceIsNotGuessedAt() {
        for (String name : new String[] {"home:0", "home:-1", "home:", "home:x", "workspace:99999999999", "display:1", "front:1", "assistant", "dock", ":2"}) {
            assertNull(name, SightPlace.of(name));
        }
    }
}
