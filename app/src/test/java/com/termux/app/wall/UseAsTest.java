package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.page.PageKind;
import com.termux.app.page.StartInPolicy;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Use as: what Terminal only takes away (the Home page, Home's settings,
 * Home in Start in) and what it leaves, and that an install
 * which never answered is Home screen.
 */
public class UseAsTest {

    @Test public void anythingButTerminalReadsAsHomeScreen() {
        assertSame(UseAs.HOME, UseAs.read(null));
        assertSame(UseAs.HOME, UseAs.read(""));
        assertSame(UseAs.HOME, UseAs.read("home"));
        assertSame(UseAs.HOME, UseAs.read("launcher"));
        assertSame(UseAs.TERMINAL, UseAs.read("terminal"));
        assertEquals("home", UseAs.HOME.value);
        assertEquals("terminal", UseAs.TERMINAL.value);
    }

    @Test public void homeScreenShowsEverything() {
        UseAs home = UseAs.HOME;
        assertTrue(home.showsHomePage());
        assertTrue(home.showsHomeSettings());
        assertTrue(home.offersHomeStartIn());
        assertSame(PageKind.HOME, home.homePage());
    }

    /** Terminal first (2026-12-13): every Home question answers as Home screen's, and it opens on a Workspace. */
    @Test public void terminalHomeScreenKeepsHomeAndOpensOnAWorkspace() {
        UseAs mode = UseAs.read("terminal_home");
        assertSame(UseAs.TERMINAL_HOME, mode);
        assertEquals("terminal_home", mode.value);
        assertTrue(mode.showsHomePage());
        assertTrue(mode.showsHomeSettings());
        assertTrue(mode.offersHomeStartIn());
        assertTrue(mode.opensOnWorkspace());
        assertFalse(UseAs.HOME.opensOnWorkspace());
        assertFalse(UseAs.TERMINAL.opensOnWorkspace());
        assertEquals(UseAs.HOME.rowPages(), mode.rowPages());
        assertSame(UseAs.HOME.homePage(), mode.homePage());
    }

    @Test public void terminalOnlyTakesHomeAway() {
        UseAs terminal = UseAs.TERMINAL;
        assertFalse(terminal.showsHomePage());
        assertFalse(terminal.showsHomeSettings());
        assertFalse(terminal.offersHomeStartIn());
        assertSame(PageKind.TERMINAL, terminal.homePage());
    }

    @Test public void terminalOnlyRowIsTheTerminalAloneWindowOrNot() {
        assertEquals(Collections.singletonList(PageKind.TERMINAL), UseAs.TERMINAL.rowPages());
        assertEquals(Arrays.asList(PageKind.HOME, PageKind.TERMINAL), UseAs.HOME.rowPages());
    }

    @Test public void terminalOnlyReadsStartInHomeAsTheTerminal() {
        assertEquals(StartInPolicy.START_IN_TERMINAL, UseAs.TERMINAL.startIn(StartInPolicy.START_IN_HOME));
        assertEquals(StartInPolicy.START_IN_TERMINAL, UseAs.TERMINAL.startIn(null));
        assertEquals(StartInPolicy.START_IN_TERMINAL, UseAs.TERMINAL.startIn(StartInPolicy.START_IN_TERMINAL));
        assertEquals(StartInPolicy.START_IN_DISPLAY, UseAs.TERMINAL.startIn(StartInPolicy.START_IN_DISPLAY));
        assertEquals(StartInPolicy.START_IN_HOME, UseAs.HOME.startIn(StartInPolicy.START_IN_HOME));
        assertEquals(StartInPolicy.START_IN_HOME, UseAs.HOME.startIn("nonsense"));
    }

    @Test public void startInDropsHomeOnlyUnderTerminalOnly() {
        List<String> values = Arrays.asList(StartInPolicy.START_IN_HOME, StartInPolicy.START_IN_TERMINAL,
            StartInPolicy.START_IN_DISPLAY);
        assertEquals(Arrays.asList(0, 1, 2), UseAs.HOME.startInChoices(values));
        assertEquals("Terminal · Display", Arrays.asList(1, 2),
            UseAs.TERMINAL.startInChoices(values));
        assertEquals(Collections.singletonList(1), UseAs.TERMINAL.startInChoices(
            Arrays.asList(StartInPolicy.START_IN_HOME, StartInPolicy.START_IN_TERMINAL)));
    }

}
