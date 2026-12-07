package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class DockToolSwitchesTest {

    @Test
    public void appDrawerAndSearchAreNotSwitches() {
        assertEquals(Arrays.asList("navigation", "new_terminal"),
            DockToolSwitches.shown(Arrays.asList("drawer", "navigation", "search", "new_terminal")));
    }

    @Test
    public void theStoredListKeepsThemWhereTheyStood() {
        // Navigation turned off: the drawer stays first and search stays on.
        assertEquals("drawer,search", DockToolSwitches.written("drawer,navigation,search",
            Collections.<String>emptyList()));
        // New window turned on: it follows the tools already there.
        assertEquals("drawer,navigation,search,new_terminal", DockToolSwitches.written("drawer,navigation,search",
            Arrays.asList("navigation", "new_terminal")));
        assertEquals("navigation", DockToolSwitches.written("-", Collections.singletonList("navigation")));
        assertEquals("-", DockToolSwitches.written(null, Collections.<String>emptyList()));
    }
}
