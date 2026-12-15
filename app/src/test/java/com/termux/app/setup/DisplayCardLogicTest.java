package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.AppEdition;
import com.termux.app.x11.GuiAppsSetup;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

public class DisplayCardLogicTest {

    @Test
    public void nixOffersNoRoute() {
        assertTrue(DisplayCardLogic.offeredRoutes(AppEdition.NIX).isEmpty());
        assertNull(DisplayCardLogic.resolveRoute("x11", Collections.<GuiAppsSetup.Route>emptyList()));
    }

    @Test
    public void bothRoutesAreOffered() {
        List<GuiAppsSetup.Route> routes = DisplayCardLogic.offeredRoutes(AppEdition.TERMUX);
        assertTrue(routes.contains(GuiAppsSetup.Route.DISTRO));
        assertTrue(routes.contains(GuiAppsSetup.Route.X11_REPO));
    }

    @Test
    public void userNamesAreLowercaseWordsNotStartingWithADigit() {
        assertTrue(DisplayCardLogic.isValidUser("user"));
        assertTrue(DisplayCardLogic.isValidUser("_a1"));
        assertFalse(DisplayCardLogic.isValidUser(""));
        assertFalse(DisplayCardLogic.isValidUser(null));
        assertFalse(DisplayCardLogic.isValidUser("1abc"));
        assertFalse(DisplayCardLogic.isValidUser("Alice"));
        assertFalse(DisplayCardLogic.isValidUser("a-b"));
        assertFalse(DisplayCardLogic.isValidUser("a b"));
        assertFalse(DisplayCardLogic.isValidUser("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"));
    }

    @Test
    public void passwordsNeedFourCharactersOnOneLine() {
        assertTrue(DisplayCardLogic.isValidPassword("abcd"));
        assertTrue(DisplayCardLogic.isValidPassword("a'b\"c"));
        assertFalse(DisplayCardLogic.isValidPassword("abc"));
        assertFalse(DisplayCardLogic.isValidPassword(null));
        assertFalse(DisplayCardLogic.isValidPassword("abc\ndef"));
    }

    @Test
    public void aDistroRunGetsTheAccountAndAnX11RunDoesNot() {
        String distro = DisplayCardLogic.command(GuiAppsSetup.Route.DISTRO,
            GuiAppsSetup.Distro.DEBIAN, AppEdition.TERMUX, "alice", "s3cret");
        assertTrue(distro.contains("LUSER='alice'"));
        assertTrue(distro.contains("chpasswd"));
        assertFalse(distro.contains("read -r"));
        String x11 = DisplayCardLogic.command(GuiAppsSetup.Route.X11_REPO,
            GuiAppsSetup.Distro.DEBIAN, AppEdition.TERMUX, "alice", "s3cret");
        assertFalse(x11.contains("s3cret"));
    }

    @Test
    public void storedRouteFallsBackToFirstOffered() {
        List<GuiAppsSetup.Route> offered = Collections.singletonList(GuiAppsSetup.Route.X11_REPO);
        assertEquals(GuiAppsSetup.Route.X11_REPO, DisplayCardLogic.resolveRoute("distro", offered));
        assertEquals(GuiAppsSetup.Route.X11_REPO, DisplayCardLogic.resolveRoute(null, offered));
    }

    @Test
    public void commandIsTheGuidesCommandWithDefaultStarters() {
        String command = DisplayCardLogic.command(GuiAppsSetup.Route.X11_REPO,
            GuiAppsSetup.Distro.DEBIAN, AppEdition.TERMUX, null, null);
        assertEquals(GuiAppsSetup.command(GuiAppsSetup.Route.X11_REPO, GuiAppsSetup.Distro.DEBIAN,
            GuiAppsSetup.defaultStarters(), AppEdition.TERMUX), command);
        assertTrue(command.contains("pkg install -y x11-repo"));
    }

}
