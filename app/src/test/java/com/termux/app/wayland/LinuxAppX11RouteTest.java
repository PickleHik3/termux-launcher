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

    /** A switch written after an env -S string is appended to the program's arguments, so it goes too. */
    @Test public void replacesOzoneSwitchAfterSplitString() {
        String out = LinuxAppX11Route.withOzoneFlag(
            "env -S 'chromium --incognito' --ozone-platform=wayland %U", Route.X11);
        assertTrue(out, out.contains("--ozone-platform=x11"));
        assertFalse(out, out.contains("--ozone-platform=wayland"));
        assertEquals(out, out.indexOf("--ozone-platform"), out.lastIndexOf("--ozone-platform"));
        assertTrue(out, out.contains("--incognito"));
        assertTrue(out, out.contains("%U"));
    }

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

    /** Measured faster through Xwayland on a phone (2026-12-04), so Automatic sends it there. */
    @Test public void theChromiumFamilyIsOnTheList() {
        for (String name : LinuxAppX11Route.OZONE_FLAG_BROWSERS) {
            assertTrue(name, LinuxAppX11Route.onBuiltInList(name));
        }
        assertTrue(LinuxAppX11Route.onBuiltInList("/usr/bin/chromium-browser --incognito %U"));
        assertFalse(LinuxAppX11Route.onBuiltInList("chrome"));
        assertFalse(LinuxAppX11Route.onBuiltInList("firefox"));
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

    @Test public void automaticRecognizesAbsoluteEnvWrapper() {
        assertEquals(Route.X11, LinuxAppX11Route.resolve(Stored.AUTOMATIC, "/usr/bin/env FOO=1 /usr/bin/code"));
        assertEquals(Route.X11, LinuxAppX11Route.resolve(Stored.AUTOMATIC, "/usr/bin/env -u FOO -i slack %U"));
        assertEquals(Route.NATIVE_OR_AUTO, LinuxAppX11Route.resolve(Stored.AUTOMATIC, "/usr/bin/env FOO=1 gedit"));
    }

    @Test public void theFlagIsPlacedRightAfterTheProgramAndReplacesOldOnes() {
        assertEquals("code --ozone-platform=x11 --foo %U",
            LinuxAppX11Route.withOzoneFlag("code --foo %U", Route.X11));
        assertEquals("/usr/bin/code --ozone-platform=wayland --foo %U",
            LinuxAppX11Route.withOzoneFlag("/usr/bin/code --ozone-platform=x11 --foo --ozone-platform-hint=auto %U",
                Route.WAYLAND));
        assertEquals("env A=1 chromium --ozone-platform=wayland --incognito http://x",
            LinuxAppX11Route.withOzoneFlag("env A=1 chromium --incognito --ozone-platform=x11 http://x", Route.WAYLAND));
        assertEquals("\"/opt/My Apps/Discord\" --ozone-platform=x11 --a --b",
            LinuxAppX11Route.withOzoneFlag("\"/opt/My Apps/Discord\" --a --ozone-platform=wayland --b", Route.X11));
        assertEquals("/usr/bin/env FOO=1 /usr/bin/google-chrome-stable --ozone-platform=x11 %U",
            LinuxAppX11Route.withOzoneFlag("/usr/bin/env FOO=1 /usr/bin/google-chrome-stable %U", Route.X11));
    }

    @Test public void quotedOzoneFlagsAreReplaced() {
        assertEquals("chromium --ozone-platform=wayland",
            LinuxAppX11Route.withOzoneFlag("chromium \"--ozone-platform=x11\"", Route.WAYLAND));
        assertEquals("chromium --ozone-platform=x11 --a",
            LinuxAppX11Route.withOzoneFlag("chromium '--ozone-platform=wayland' \"--ozone-platform-hint=auto\" --a",
                Route.X11));
    }

    @Test public void envSplitStringRoutesChromium() {
        assertTrue(LinuxAppX11Route.onBuiltInList("/usr/bin/env -S \"chromium --incognito\""));
        assertTrue(LinuxAppX11Route.onBuiltInList("env --split-string='FOO=1 slack'"));
        assertEquals(Route.X11, LinuxAppX11Route.resolve(Stored.AUTOMATIC, "/usr/bin/env -S \"chromium --incognito\" %U"));
        assertFalse(LinuxAppX11Route.onBuiltInList("env -S \"gedit chromium\""));
        assertEquals("/usr/bin/env -S \"chromium --ozone-platform=wayland --incognito --b\" %U",
            LinuxAppX11Route.withOzoneFlag(
                "/usr/bin/env -S \"chromium --incognito --ozone-platform=x11 --b\" %U", Route.WAYLAND));
        assertEquals("env --split-string=\"A=1 chromium --ozone-platform=x11 --incognito\"",
            LinuxAppX11Route.withOzoneFlag("env --split-string=\"A=1 chromium --incognito\"", Route.X11));
    }

    @Test public void automaticAndUnlistedProgramsAreUntouched() {
        for (String exec : new String[] {"chromium --x  %U", "code --ozone-platform=x11", "gedit --y", "firefox %u", ""}) {
            assertEquals(exec, LinuxAppX11Route.withOzoneFlag(exec, Route.NATIVE_OR_AUTO));
        }
        assertEquals("gedit --y  %U", LinuxAppX11Route.withOzoneFlag("gedit --y  %U", Route.X11));
        assertEquals("firefox %u", LinuxAppX11Route.withOzoneFlag("firefox %u", Route.WAYLAND));
        // Chromium goes through X11 on Automatic and On, natively only on Off.
        assertEquals(Route.X11, LinuxAppX11Route.resolve(Stored.AUTOMATIC, "chromium"));
        assertEquals(Route.X11, LinuxAppX11Route.resolve(Stored.AUTOMATIC, "/usr/bin/brave-browser"));
        assertEquals(Route.WAYLAND, LinuxAppX11Route.resolve(Stored.OFF, "chromium"));
        assertEquals("chromium --ozone-platform=x11 %U", LinuxAppX11Route.withOzoneFlag("chromium %U", Route.X11));
    }
}
