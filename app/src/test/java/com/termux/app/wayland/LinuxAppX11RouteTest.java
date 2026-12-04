package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.wayland.LinuxAppX11Route.Route;
import com.termux.app.wayland.LinuxAppX11Route.Stored;
import com.termux.app.x11.X11AppLaunchEnv;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** The Run through X11 row: what it stores, what it resolves to and the lines each route exports. */
public class LinuxAppX11RouteTest {
    private static final String SOCKET = "/p/tmp/wayland-0";

    @Test public void storedParsesAndUnknownIsAutomatic() {
        assertEquals(Stored.ON, Stored.parse("on"));
        assertEquals(Stored.OFF, Stored.parse(" off "));
        assertEquals(Stored.AUTOMATIC, Stored.parse(null));
        assertEquals(Stored.AUTOMATIC, Stored.parse("yes"));
        assertEquals(Stored.AUTOMATIC, Stored.parse("automatic"));
        assertEquals(null, Stored.AUTOMATIC.value);
    }

    @Test public void onAndOffAlwaysWinOverTheList() {
        for (boolean listed : new boolean[] {false, true}) {
            assertEquals(Route.X11, LinuxAppX11Route.resolve(Stored.ON, listed));
            assertEquals(Route.WAYLAND, LinuxAppX11Route.resolve(Stored.OFF, listed));
        }
    }

    @Test public void automaticFollowsTheList() {
        assertEquals(Route.NATIVE_OR_AUTO, LinuxAppX11Route.resolve(Stored.AUTOMATIC, false));
        assertEquals(Route.X11, LinuxAppX11Route.resolve(Stored.AUTOMATIC, true));
        assertEquals(Route.X11, LinuxAppX11Route.resolve(Stored.AUTOMATIC, "/opt/Discord/discord --flag"));
        assertEquals(Route.NATIVE_OR_AUTO, LinuxAppX11Route.resolve(Stored.AUTOMATIC, "gedit"));
    }

    @Test public void theListMatchesTheBasenameCaseInsensitively() {
        assertTrue(LinuxAppX11Route.onBuiltInList("code"));
        assertTrue(LinuxAppX11Route.onBuiltInList("/usr/bin/Code --no-sandbox"));
        assertTrue(LinuxAppX11Route.onBuiltInList("\"/opt/My Apps/Obsidian\" --x"));
        assertTrue(LinuxAppX11Route.onBuiltInList("env FOO=1 slack"));
        assertTrue(LinuxAppX11Route.onBuiltInList("SIGNAL-DESKTOP"));
        assertFalse(LinuxAppX11Route.onBuiltInList("codeblocks"));
        assertFalse(LinuxAppX11Route.onBuiltInList("/code/bin/gedit"));
        assertFalse(LinuxAppX11Route.onBuiltInList("gedit code"));
        assertFalse(LinuxAppX11Route.onBuiltInList(""));
        assertFalse(LinuxAppX11Route.onBuiltInList(null));
    }

    @Test public void chromiumIsNotOnTheList() {
        for (String name : new String[] {"chromium", "chromium-browser", "chrome", "google-chrome"}) {
            assertFalse(name, LinuxAppX11Route.onBuiltInList(name));
        }
        assertFalse(LinuxAppX11Route.BUILT_IN_LIST.contains("chromium"));
    }

    @Test public void automaticLinesAreExactlyTodays() {
        for (int x : new int[] {-1, 0, 3}) {
            assertEquals(LinuxWindowsEnv.forClient(SOCKET, x, "turnip-zink"),
                LinuxAppX11Route.clientLines(Route.NATIVE_OR_AUTO, SOCKET, x, "turnip-zink"));
        }
        assertEquals(Arrays.asList("WAYLAND_DISPLAY=" + SOCKET, "DISPLAY=:1",
            "GDK_BACKEND=wayland,x11", "QT_QPA_PLATFORM=wayland;xcb"),
            LinuxAppX11Route.clientLines(Route.NATIVE_OR_AUTO, SOCKET, 1, null));
    }

    @Test public void x11RoutePinsEveryToolkitAndKeepsDisplay() {
        List<String> lines = LinuxAppX11Route.clientLines(Route.X11, SOCKET, 2, null);
        assertEquals("DISPLAY=:2", lines.get(0));
        assertTrue(lines.containsAll(X11AppLaunchEnv.X11_DISPLAY_ONLY));
        assertTrue(lines.contains("WAYLAND_DISPLAY=" + WaylandDesktopServer.NO_WAYLAND_DISPLAY));
        assertTrue(lines.contains("ELECTRON_OZONE_PLATFORM_HINT=x11"));
        assertFalse(lines.contains("WAYLAND_DISPLAY=" + SOCKET));
        assertFalse(lines.contains("GDK_BACKEND=wayland,x11"));
    }

    @Test public void x11RouteWithoutXwaylandFallsBackToAutomatic() {
        assertEquals(Route.NATIVE_OR_AUTO, LinuxAppX11Route.usable(Route.X11, LinuxWindowsEnv.NO_X_DISPLAY));
        assertEquals(Route.X11, LinuxAppX11Route.usable(Route.X11, 0));
        assertEquals(Route.WAYLAND, LinuxAppX11Route.usable(Route.WAYLAND, LinuxWindowsEnv.NO_X_DISPLAY));
        assertEquals(LinuxWindowsEnv.forClient(SOCKET, -1, null),
            LinuxAppX11Route.clientLines(Route.X11, SOCKET, -1, null));
    }

    @Test public void waylandRoutePinsNativelyAndKeepsDisplayForHelpers() {
        List<String> lines = LinuxAppX11Route.clientLines(Route.WAYLAND, SOCKET, 1, null);
        assertEquals(Arrays.asList("WAYLAND_DISPLAY=" + SOCKET, "DISPLAY=:1", "GDK_BACKEND=wayland",
            "QT_QPA_PLATFORM=wayland", "MOZ_ENABLE_WAYLAND=1", "ELECTRON_OZONE_PLATFORM_HINT=wayland"), lines);
        for (String line : lines) assertFalse(line, line.startsWith("SDL_VIDEODRIVER="));
        for (String line : LinuxAppX11Route.clientLines(Route.WAYLAND, SOCKET, LinuxWindowsEnv.NO_X_DISPLAY, null)) {
            assertFalse(line, line.startsWith("DISPLAY="));
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void aRelativeSocketIsRefusedOnEveryRoute() {
        LinuxAppX11Route.clientLines(Route.WAYLAND, "wayland-0", 1, null);
    }

    @Test public void aContainerCarriesTheRoutesLines() {
        assertEquals(LinuxWindowsProot.env(SOCKET, 1),
            LinuxWindowsProot.env(SOCKET, 1, Route.NATIVE_OR_AUTO));
        assertEquals(LinuxAppX11Route.clientLines(Route.X11, SOCKET, 1, null),
            LinuxWindowsProot.env(SOCKET, 1, Route.X11));
    }
}
