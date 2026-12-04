package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.wayland.WaylandAppRunner;
import com.termux.shared.termux.TermuxConstants;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** What an app's script exports when it opens under Wayland Display. */
public class X11LinuxAppRunnerWaylandTest {

    private static LinuxAppCatalog.LinuxApp app(String exec) {
        return new LinuxAppCatalog.LinuxApp("gedit", "Text Editor", exec, "gedit", "");
    }

    @Test public void theSocketIsAnAbsolutePathUnderThePrefixTmp() {
        assertEquals(TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH + "/wayland-0",
            WaylandAppRunner.socketPath());
        assertTrue(WaylandAppRunner.socketPath().startsWith("/"));
    }

    @Test public void theEnvironmentIsTheWindowsEnvThenTheAppsOwnLines() {
        List<String> appEnv = Arrays.asList("GALLIUM_DRIVER=zink", "GDK_SCALE=2");
        List<String> env = X11LinuxAppRunner.waylandEnv("/p/tmp/wayland-0", ":1", null, appEnv);
        assertEquals(Arrays.asList("WAYLAND_DISPLAY=/p/tmp/wayland-0", "DISPLAY=:1",
            "GDK_BACKEND=wayland,x11", "QT_QPA_PLATFORM=wayland;xcb",
            "GALLIUM_DRIVER=zink", "GDK_SCALE=2"), env);
        // The input list is not touched.
        assertEquals(2, appEnv.size());
    }

    @Test public void theAutomaticRouteIsByteForByteTheEnvironmentWithoutARoute() {
        List<String> appEnv = Arrays.asList("GALLIUM_DRIVER=zink");
        assertEquals(X11LinuxAppRunner.waylandEnv("/p/tmp/wayland-0", ":1", "turnip-zink", appEnv),
            X11LinuxAppRunner.waylandEnv("/p/tmp/wayland-0", ":1", "turnip-zink", appEnv,
                com.termux.app.wayland.LinuxAppX11Route.Route.NATIVE_OR_AUTO));
    }

    @Test public void theX11RouteLeadsAndTheGpuLinesStayLast() {
        List<String> env = X11LinuxAppRunner.waylandEnv("/p/tmp/wayland-0", ":1", null,
            Collections.singletonList("GALLIUM_DRIVER=zink"),
            com.termux.app.wayland.LinuxAppX11Route.Route.X11);
        assertEquals("DISPLAY=:1", env.get(0));
        assertTrue(env.contains("GDK_BACKEND=x11"));
        assertEquals("GALLIUM_DRIVER=zink", env.get(env.size() - 1));
        String script = X11LinuxAppRunner.script(app("code"), ":1", env);
        assertTrue(script, script.contains("\nexport WAYLAND_DISPLAY=\n"));
    }

    @Test public void noXwaylandDisplayLeavesDisplayOut() {
        for (String line : X11LinuxAppRunner.waylandEnv("/s/wayland-0", null, null, Collections.emptyList())) {
            assertFalse(line, line.startsWith("DISPLAY="));
        }
    }

    @Test public void theRuntimeDirectoryIsTheShellsDefaultNotTheEnvironments() {
        List<String> env = X11LinuxAppRunner.waylandEnv("/s/wayland-0", null, null, Collections.emptyList());
        for (String line : env) assertFalse(line, line.startsWith("XDG_RUNTIME_DIR="));
        String script = X11LinuxAppRunner.script(app("gedit"), ":2", env);
        assertTrue(script.contains(RuntimeFolderProfile.prefixLaunchBlock()));
    }

    @Test public void theScriptExportsTheXwaylandDisplayAndTheSocketBeforeTheGpuLines() {
        List<String> env = X11LinuxAppRunner.waylandEnv("/s/wayland-0", ":2", null,
            Collections.singletonList("MESA_LOADER_DRIVER_OVERRIDE=zink"));
        String script = X11LinuxAppRunner.script(app("gedit --new-window"), ":2", env);
        assertEquals("export DISPLAY=:2\n" + RuntimeFolderProfile.prefixLaunchBlock()
            + "export MOZ_USE_XINPUT2=1\n"
            + "export WAYLAND_DISPLAY=/s/wayland-0\nexport DISPLAY=:2\n"
            + "export GDK_BACKEND=wayland,x11\nexport QT_QPA_PLATFORM='wayland;xcb'\n"
            + "export MESA_LOADER_DRIVER_OVERRIDE=zink\n" + X11LinuxAppRunner.cursorBlock()
            + X11LinuxAppRunner.inputMethodBlock(":2")
            + "cd \"$HOME\"\n"
            + "exec gedit --new-window\n", script);
    }

    @Test public void noExportedValueRunsAsACommand() {
        List<String> env = X11LinuxAppRunner.waylandEnv("/s/wayland-0", ":2", null,
            Collections.singletonList("LD_LIBRARY_PATH=/g/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"));
        String script = X11LinuxAppRunner.script(app("mousepad"), ":2", env);
        assertTrue(script, script.contains("\nexport QT_QPA_PLATFORM='wayland;xcb'\n"));
        // A value that expands a variable keeps expanding.
        assertTrue(script, script.contains("\nexport LD_LIBRARY_PATH=/g/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}\n"));
        for (String line : script.split("\n")) {
            if (!line.startsWith("export ")) continue;
            assertFalse(line, line.replaceAll("'[^']*'", "").contains(";"));
        }
    }

    @Test public void anExportLineQuotesOnlyWhatTheShellWouldSplit() {
        assertEquals("export A=b\n", X11LinuxAppRunner.exportLine("A=b"));
        assertEquals("export A='x;y'\n", X11LinuxAppRunner.exportLine("A=x;y"));
        assertEquals("export A='a b'\n", X11LinuxAppRunner.exportLine("A=a b"));
        assertEquals("export A=\"$B x\"\n", X11LinuxAppRunner.exportLine("A=$B x"));
        assertEquals("export A=\"$B \\\"q\\\"\"\n", X11LinuxAppRunner.exportLine("A=$B \"q\""));
    }

    @Test public void explicitRouteOverridesElectronOzoneFlag() {
        com.termux.app.wayland.LinuxAppX11Route.Route on = com.termux.app.wayland.LinuxAppX11Route.Route.X11;
        com.termux.app.wayland.LinuxAppX11Route.Route off = com.termux.app.wayland.LinuxAppX11Route.Route.WAYLAND;
        String pinned = "code --ozone-platform=wayland --unity-launch %U";
        String x11 = app(pinned).withExec(
            com.termux.app.wayland.LinuxAppX11Route.withOzoneFlag(pinned, on)).command();
        assertEquals("code --ozone-platform=x11 --unity-launch %U", x11);
        String native1 = app("chromium --ozone-platform=x11 --incognito").withExec(
            com.termux.app.wayland.LinuxAppX11Route.withOzoneFlag("chromium --ozone-platform=x11 --incognito", off)).command();
        assertEquals("chromium --ozone-platform=wayland --incognito", native1);
        // A container's login carries the changed command inside it.
        String line = com.termux.app.wayland.LinuxAppX11Route.withOzoneFlag("/usr/bin/code --ozone-platform=wayland", on);
        assertEquals("/usr/bin/code --ozone-platform=x11", line);
        String login = ProotDistro.loginCommand(new ProotDistro.Container("debian",
            new java.io.File("/r"), "root", "/root"), line,
            new ProotDistro.LoginExtras(Collections.emptyList(), Collections.emptyList()));
        assertTrue(login, login.contains("--ozone-platform=x11"));
        assertFalse(login, login.contains("--ozone-platform=wayland"));
    }

    @Test public void explicitRouteWinsOverExecEnvironment() {
        com.termux.app.wayland.LinuxAppX11Route.Route on = com.termux.app.wayland.LinuxAppX11Route.Route.X11;
        com.termux.app.wayland.LinuxAppX11Route.Route off = com.termux.app.wayland.LinuxAppX11Route.Route.WAYLAND;
        String exec = "env GDK_BACKEND=x11 FOO=1 -u QT_QPA_PLATFORM gedit %U";
        assertEquals("env FOO=1 gedit %U",
            com.termux.app.wayland.LinuxAppX11Route.forLaunch(exec, off));
        assertEquals(exec, com.termux.app.wayland.LinuxAppX11Route.forLaunch(exec,
            com.termux.app.wayland.LinuxAppX11Route.Route.NATIVE_OR_AUTO));
        assertEquals("env FOO=1 gedit",
            com.termux.app.wayland.LinuxAppX11Route.forLaunch("env GDK_BACKEND=wayland FOO=1 gedit", on));
        assertEquals("/usr/bin/env -S \" FOO=1 chromium --ozone-platform=wayland\"",
            com.termux.app.wayland.LinuxAppX11Route.forLaunch("/usr/bin/env -S \"GDK_BACKEND=x11 FOO=1 chromium\"", off));
        // Words after the program are the program's own arguments.
        assertEquals(" gedit GDK_BACKEND=x11",
            com.termux.app.wayland.LinuxAppX11Route.forLaunch("GDK_BACKEND=x11 gedit GDK_BACKEND=x11", off));
    }
}
