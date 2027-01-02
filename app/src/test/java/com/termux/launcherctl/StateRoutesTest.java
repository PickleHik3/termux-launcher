package com.termux.launcherctl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StateRoutesTest {
    @Test
    public void onlyWhatMayChangeTheLauncherIsLookedAtTwice() {
        String get = "{\"op\":\"get\",\"id\":\"set\"}", set = "{\"op\":\"set\",\"id\":\"get\"}";
        for (String path : new String[] {"/v1/config", "/v1/look", "/v1/layout", "/v1/home"}) {
            assertFalse(path, StateRoutes.mayChange("POST", path, get));
            assertTrue(path, StateRoutes.mayChange("POST", path, set));
            assertTrue("in an order launcherctl does not write", StateRoutes.mayChange("POST", path, "{ \"id\":\"a\",\"op\":\"get\"}"));
        }
        assertFalse(StateRoutes.mayChange("POST", "/v1/home", "{\"op\":\"widgets\"}"));
        assertTrue(StateRoutes.mayChange("POST", "/v1/actions/run", "{}"));
        assertTrue(StateRoutes.mayChange("POST", "/v1/wallpaper", "{}"));
        assertFalse(StateRoutes.mayChange("GET", "/v1/wallpaper", null));
        assertTrue(StateRoutes.mayChange("POST", StateRoutes.RESTORE, "{}"));
        assertFalse(StateRoutes.mayChange("POST", StateRoutes.PATH, "{}"));
        assertFalse(StateRoutes.mayChange("POST", "/v1/notify", "{}"));
    }

    @Test
    public void theRoutesAreThese() {
        assertTrue(StateRoutes.handles("GET", "/v1/state") && StateRoutes.handles("POST", "/v1/state") && StateRoutes.handles("POST", "/v1/state/restore"));
        assertEquals(false, StateRoutes.handles("GET", "/v1/state/restore") || StateRoutes.handles("DELETE", "/v1/state"));
    }
}
