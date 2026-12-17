package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

/** The script a drawer tap runs, and which GPU profile it gets. */
public class X11LinuxAppRunnerTest {

    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private static LinuxAppCatalog.LinuxApp app(String exec) {
        return new LinuxAppCatalog.LinuxApp("firefox", "Firefox", exec, "firefox", "");
    }

    /** A whole desktop in the prefix, as a session root's parse hands one over. */
    private static LinuxAppCatalog.LinuxApp session(String file, String exec, String desktopNames) {
        return session(ProotDistro.Container.PREFIX, file, exec, desktopNames);
    }

    private static LinuxAppCatalog.LinuxApp session(ProotDistro.Container container, String file,
                                                    String exec, String desktopNames) {
        return new LinuxAppCatalog.LinuxApp(container, file, file, exec, "", "", "", false,
            true, desktopNames);
    }

    /** A desktop read from the prefix's Wayland sessions. */
    private static LinuxAppCatalog.LinuxApp waylandSession(String file, String exec) {
        return new LinuxAppCatalog.LinuxApp(ProotDistro.Container.PREFIX, file, file, exec, "", "",
            "", false, true, "", true);
    }

    /**
     * #409, the launch decision: a hand-installed Wayland desktop opens under Wayland Display
     * whatever the main setting and its own choice say; a build without Wayland Display keeps X11.
     */
    @Test public void aWaylandDesktopAlwaysOpensUnderWaylandDisplay() {
        LinuxAppCatalog.LinuxApp sway = waylandSession("sway", "sway");
        assertTrue(X11LinuxAppRunner.isWaylandDesktop(sway));
        assertFalse(X11LinuxAppRunner.isWaylandDesktop(session("xfce", "startxfce4", "XFCE")));
        assertFalse(X11LinuxAppRunner.isWaylandDesktop(app("firefox")));
        com.termux.app.wayland.LinuxDisplayBackend X = com.termux.app.wayland.LinuxDisplayBackend.X11;
        com.termux.app.wayland.LinuxDisplayBackend W = com.termux.app.wayland.LinuxDisplayBackend.WAYLAND;
        for (com.termux.app.wayland.LinuxDisplayBackend.Choice choice
                : com.termux.app.wayland.LinuxDisplayBackend.Choice.values()) {
            for (com.termux.app.wayland.LinuxDisplayBackend main : new com.termux.app.wayland.LinuxDisplayBackend[]{X, W}) {
                assertEquals(W, com.termux.app.wayland.LinuxDisplayBackend.forApp(true, main, choice,
                    sway.session, X11LinuxAppRunner.isWaylandDesktop(sway), false));
                assertEquals(X, com.termux.app.wayland.LinuxDisplayBackend.forApp(false, main, choice,
                    sway.session, X11LinuxAppRunner.isWaylandDesktop(sway), false));
            }
        }
    }

    /**
     * #409: the desktop's own command, no wrapper: the shells' runtime folder default, the
     * launcher's socket, the pid the one-desktop rule's stop script needs, then exec.
     */
    @Test public void aWaylandDesktopRunsItsOwnCommandWithTheSocketAndThePidWrittenDown() {
        String script = X11LinuxAppRunner.waylandDesktopScript(waylandSession("sway", "sway"),
            "/p/tmp/wayland-0");
        assertTrue(script.startsWith(RuntimeFolderProfile.prefixLaunchBlock()));
        assertTrue(script.contains("export WAYLAND_DISPLAY='/p/tmp/wayland-0'\n"));
        assertTrue(script.contains("export " + X11LinuxAppRunner.SESSION_MARKER_VAR + "=$$\n"));
        assertTrue(script.contains("echo $$ > '" + X11LinuxAppRunner.SESSION_PID_PATH + "'\n"));
        assertTrue(script.endsWith("\nexec sway\n"));
        // Nothing of an X11 desktop's: no display, no bus, no X server.
        assertFalse(script.contains("DISPLAY=:"));
        assertFalse(script.contains("DBUS"));
        assertFalse(script.contains("Xwayland"));
    }

    /** A phone has no DRM node: wlroots desktops get pixman and shm unless the user chose otherwise. */
    @Test public void aWlrootsDesktopGetsPixmanAndShmDefaultsTheUserCanOverride() {
        for (String exec : Arrays.asList("sway", "labwc", "/p/bin/sway --unsupported-gpu")) {
            String script = X11LinuxAppRunner.waylandDesktopScript(waylandSession("w", exec),
                "/p/tmp/wayland-0");
            assertTrue(exec, script.contains(": \"${WLR_RENDERER:=pixman}\" \"${WLR_ALLOCATOR:=shm}\"\n"
                + "export WLR_RENDERER WLR_ALLOCATOR\n"));
            assertTrue("after the socket", script.indexOf("WAYLAND_DISPLAY=")
                < script.indexOf("WLR_RENDERER"));
            assertTrue("before the desktop", script.indexOf("WLR_ALLOCATOR") < script.indexOf("exec "));
            assertFalse(script.contains("WLR_BACKENDS"));
        }
        assertFalse(X11LinuxAppRunner.waylandDesktopScript(waylandSession("river", "river"),
            "/p/tmp/wayland-0").contains("WLR_"));
        // An X11 launch never gets them.
        assertFalse(X11LinuxAppRunner.sessionScript(session("xfce", "startxfce4", "XFCE"), ":1",
            Collections.emptyList(), null).contains("WLR_"));
    }

    /**
     * XFCE on X11 Display: the bus a desktop uses (its own, or the fcitx5 one) activates services
     * with the bus's environment, so the pinned display variables are pushed to it before the
     * desktop starts.
     */
    @Test public void aDesktopsBusActivatesServicesWithTheSessionsDisplayVariables() {
        String body = X11LinuxAppRunner.sessionBody(session("xfce", "startxfce4", "XFCE"));
        String block = X11LinuxAppRunner.ACTIVATION_ENV_BLOCK;
        assertTrue(block.contains("command -v dbus-update-activation-environment"));
        for (String v : Arrays.asList("DISPLAY", "WAYLAND_DISPLAY", "GDK_BACKEND", "QT_QPA_PLATFORM",
                "SDL_VIDEODRIVER", "MOZ_ENABLE_WAYLAND", "XDG_RUNTIME_DIR")) {
            assertTrue(v, block.contains(" " + v));
        }
        assertTrue("after the own bus", body.indexOf(X11LinuxAppRunner.OWN_BUS_BLOCK) < body.indexOf(block));
        assertTrue("before the desktop", body.indexOf(block) < body.indexOf("exec startxfce4"));
        // A desktop that keeps the fcitx5 bus (no bus of its own to start) gets it too.
        String lxqt = X11LinuxAppRunner.sessionBody(session("lxqt", "startlxqt", "LXQt"));
        assertTrue(lxqt.contains(block));
        assertFalse(lxqt.contains("dbus-launch"));
        // A Wayland desktop and an app on the shared apps bus never see the X11 pin.
        assertFalse(X11LinuxAppRunner.waylandDesktopScript(
            new LinuxAppCatalog.LinuxApp(ProotDistro.Container.PREFIX, "sway", "sway", "sway", "", "",
                "", false, true, "", true), "/p/tmp/wayland-0").contains("dbus-update-activation"));
    }

    @Test public void theScriptSetsTheDisplayTheEnvironmentAndRunsTheCommand() {
        String script = X11LinuxAppRunner.script(app("firefox --new-window"), ":1",
            Arrays.asList("MESA_LOADER_DRIVER_OVERRIDE=zink", "TU_DEBUG=noconform"));

        assertEquals("export DISPLAY=:1\n" + RuntimeFolderProfile.prefixLaunchBlock()
            + "export MOZ_USE_XINPUT2=1\n"
            + "export MESA_LOADER_DRIVER_OVERRIDE=zink\n"
            + "export TU_DEBUG=noconform\n" + X11LinuxAppRunner.cursorBlock()
            + X11LinuxAppRunner.inputMethodBlock(":1")
            + "cd \"$HOME\"\n"
            + "exec firefox --new-window\n", script);
    }

    @Test public void anAppInThePrefixMeetsFcitx5OnTheDisplaysBusWhenBothAreThere() {
        String script = X11LinuxAppRunner.script(app("gedit"), ":1", Collections.emptyList());
        String fcitx5 = com.termux.shared.termux.TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH
            + "/fcitx5";
        String bus = com.termux.shared.termux.TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH
            + "/termux-x11-im-bus-1";
        // fcitx5 installed, its helper's bus up for this display and the helper that made it
        // still alive: the toolkits load fcitx5's module and find it on the same bus. Anything
        // less and the app runs exactly as before.
        String block = "if [ -x '" + fcitx5 + "' ] && [ -S '" + bus + "' ]"
            + " && { read -r termux_x11_im_pid < '" + bus + ".pid'; } 2>/dev/null"
            + " && kill -0 \"$termux_x11_im_pid\" 2>/dev/null; then\n"
            + "export GTK_IM_MODULE=fcitx\n"
            + "export QT_IM_MODULE=fcitx\n"
            + "export XMODIFIERS=@im=fcitx\n"
            + "export DBUS_SESSION_BUS_ADDRESS='unix:path=" + bus + "'\n"
            + "fi\n";
        assertTrue(script.contains(block));
        assertTrue("set before the app runs", script.indexOf(block) < script.indexOf("exec "));
        assertEquals("the helper and the runner name the same bus", bus,
            X11CliInstaller.imBusPath(":1"));
        assertEquals("each display has its own", bus.substring(0, bus.length() - 1) + "0",
            X11CliInstaller.imBusPath(":0"));
    }

    @Test public void aContainerAppAndAContainerDesktopAreNotGivenTheInputMethod() {
        // The helper's fcitx5 is the prefix's; a container has neither it nor its modules.
        ProotDistro.Container debian =
            new ProotDistro.Container("debian", temp.getRoot(), "", "");
        LinuxAppCatalog.LinuxApp inDebian = new LinuxAppCatalog.LinuxApp(debian, "gedit",
            "gedit", "gedit", "", "", "", false);
        assertFalse(X11LinuxAppRunner.script(inDebian, ":1", Collections.emptyList())
            .contains("IM_MODULE"));
        assertFalse(X11LinuxAppRunner.sessionScript(
            session(debian, "xfce", "startxfce4", "XFCE"), ":1", Collections.emptyList(), null)
            .contains("IM_MODULE"));
    }

    @Test public void aPrefixDesktopIsGivenTheInputMethodAfterTheEnvironment() {
        // XFCE's apps are the prefix's, so a focused text field must reach fcitx5 and open the
        // Android keyboard, as it does for a prefix app.
        String script = X11LinuxAppRunner.sessionScript(session("xfce", "startxfce4", "XFCE"),
            ":1", Arrays.asList("FOO=bar"), null);
        String block = X11LinuxAppRunner.inputMethodBlock(":1");
        assertTrue(script.contains(block));
        assertTrue(script.indexOf(block) > script.indexOf("export FOO=bar"));
        assertTrue(script.indexOf(block) < script.indexOf("cd \"$HOME\""));
    }

    @Test public void aPrefixDesktopsMenuListsTheStoresAppsAndAContainerOneIsLeftAlone() {
        // The store puts its menu entries under $PREFIX/local/share/applications.
        String prefix = com.termux.shared.termux.TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        assertEquals("export XDG_DATA_DIRS='" + prefix + "/local/share':\"${XDG_DATA_DIRS:-"
            + prefix + "/share}\"\n", X11LinuxAppRunner.menuDirsBlock());
        assertTrue(X11LinuxAppRunner.sessionScript(session("xfce", "startxfce4", "XFCE"), ":1",
            Collections.emptyList(), null).contains(X11LinuxAppRunner.menuDirsBlock()));
        ProotDistro.Container debian =
            new ProotDistro.Container("debian", temp.getRoot(), "", "");
        assertFalse(X11LinuxAppRunner.sessionScript(session(debian, "xfce", "startxfce4", "XFCE"),
            ":1", Collections.emptyList(), null).contains("XDG_DATA_DIRS"));
    }

    @Test public void aPrefixAppGetsTheCursorLinesBeforeTheInputMethod() {
        String script = X11LinuxAppRunner.script(app("herdr"), ":1", Collections.emptyList());
        String block = X11LinuxAppRunner.cursorBlock();
        assertTrue(script.contains(block));
        assertTrue(script.indexOf(block)
            < script.indexOf(X11LinuxAppRunner.inputMethodBlock(":1")));
    }

    @Test public void aContainerAppAndADesktopAreNotGivenTheCursorLines() {
        ProotDistro.Container debian =
            new ProotDistro.Container("debian", temp.getRoot(), "", "");
        LinuxAppCatalog.LinuxApp inDebian = new LinuxAppCatalog.LinuxApp(debian, "gedit",
            "gedit", "gedit", "", "", "", false);
        assertFalse(X11LinuxAppRunner.script(inDebian, ":1", Collections.emptyList())
            .contains("XCURSOR"));
        assertFalse(X11LinuxAppRunner.sessionScript(session("xfce", "startxfce4", "XFCE"), ":1",
            Collections.emptyList(), null).contains("XCURSOR"));
    }

    @Test public void theCursorBlockKeepsWhatIsSetAndOnlyFillsAnEmptyTheme() {
        String block = X11LinuxAppRunner.cursorBlock();
        String prefix = com.termux.shared.termux.TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        assertTrue(block.contains("export XCURSOR_PATH=\"${XCURSOR_PATH:-"));
        assertTrue(block.contains(prefix + "/share/icons:" + prefix + "/share/pixmaps}"));
        assertTrue(block.contains("-z \"${XCURSOR_THEME:-}\""));
        assertTrue(block.contains("'" + prefix + "/share/icons/default'"));
        assertTrue(block.contains("'" + prefix + "/share/icons/Adwaita/cursors'"));
        assertTrue(block.contains("export XCURSOR_THEME=Adwaita\n"));
        assertTrue(block.contains("export XCURSOR_THEME=core\n"));
    }

    @Test public void noScriptStartsASoundServerOfItsOwn() {
        // The launcher runs one server for everything (LauncherSound) and hands its address to
        // the app's task like to every shell; a distro finds it through its own drop-in.
        ProotDistro.Container debian =
            new ProotDistro.Container("debian", temp.getRoot(), "", "");
        LinuxAppCatalog.LinuxApp inDebian = new LinuxAppCatalog.LinuxApp(debian, "chromium",
            "chromium", "chromium", "", "", "", false);
        for (String script : new String[]{
                X11LinuxAppRunner.script(app("chromium"), ":1", Collections.emptyList()),
                X11LinuxAppRunner.script(inDebian, ":1", Collections.emptyList()),
                X11LinuxAppRunner.sessionScript(session("xfce", "startxfce4", "XFCE"), ":1",
                    Collections.emptyList(), null),
                X11LinuxAppRunner.sessionScript(session(debian, "xfce", "startxfce4", "XFCE"),
                    ":1", Collections.emptyList(), null)}) {
            assertFalse(script, script.contains("pulseaudio"));
            assertFalse(script, script.contains("PULSE_"));
            assertFalse(script, script.contains("pactl"));
        }
        assertFalse(String.join(" ", ProotDistro.FORWARDED_ENV).contains("PULSE"));
    }

    @Test public void theNoSandboxOverloadAppendsTheFlagToTheAppsOwnCommand() {
        // D7's retry: the app's exec line, not the whole script, gets the extra flag.
        String script = X11LinuxAppRunner.script(app("firefox --new-window"), ":1",
            Collections.emptyList(), true);
        assertTrue(script.endsWith("exec firefox --new-window --no-sandbox\n"));
        // The plain overload is unaffected — same output as before the flag existed.
        assertEquals(X11LinuxAppRunner.script(app("firefox --new-window"), ":1", Collections.emptyList()),
            X11LinuxAppRunner.script(app("firefox --new-window"), ":1", Collections.emptyList(), false));
    }

    @Test public void everyAppIsRunWithTouchThroughXInput2() {
        // Without it Firefox takes the server's pointer emulation and a finger cannot scroll.
        assertTrue(X11LinuxAppRunner.TOUCH_ENV.contains("MOZ_USE_XINPUT2=1"));
        assertTrue("even with no GPU profile installed",
            X11LinuxAppRunner.script(app("firefox"), ":1", Collections.emptyList())
                .contains("\nexport MOZ_USE_XINPUT2=1\n"));
    }

    @Test public void onlyAnInstalledGpuProfileIsUsedAndSoftwareMeansNothingExtra() {
        X11GpuProbe.Inputs adreno = new X11GpuProbe.Inputs();
        adreno.kgsl = true;
        adreno.vulkanVendor = "adreno";
        assertTrue("nothing installed: no exports that would break GL",
            X11LinuxAppRunner.installedEnv(X11GpuProbe.evaluate(adreno)).isEmpty());

        adreno.mesaDri = true;
        adreno.icdFiles = Collections.singletonList("freedreno_icd.aarch64.json");
        assertEquals(Arrays.asList("MESA_LOADER_DRIVER_OVERRIDE=zink", "TU_DEBUG=noconform"),
            X11LinuxAppRunner.installedEnv(X11GpuProbe.evaluate(adreno)));

        X11GpuProbe.Inputs emulator = new X11GpuProbe.Inputs();
        emulator.eglVendor = "emulation";
        emulator.mesaDri = true;
        assertTrue(X11LinuxAppRunner.installedEnv(X11GpuProbe.evaluate(emulator)).isEmpty());
    }

    private static X11GpuProbe.Inputs adrenoWithTurnipAndVirgl() {
        X11GpuProbe.Inputs adreno = new X11GpuProbe.Inputs();
        adreno.kgsl = true;
        adreno.mesaDri = true;
        adreno.virglServer = true;
        adreno.icdFiles = Collections.singletonList("freedreno_icd.aarch64.json");
        return adreno;
    }

    @Test public void aPickedInstalledProfileIsUsedOverTheRanking() {
        X11GpuProbe.Result gpu = X11GpuProbe.evaluate(adrenoWithTurnipAndVirgl());
        X11LinuxAppRunner.GpuChoice choice = X11LinuxAppRunner.installedEnv(gpu, "virgl", false);
        assertEquals(X11GpuProbe.Profile.VIRGL, choice.profile);
        assertTrue(choice.env.contains("GALLIUM_DRIVER=virpipe"));
        assertFalse(choice.fellBack);

        assertEquals("virgl's server comes with the pick", "virgl_test_server_android", choice.server);

        X11LinuxAppRunner.GpuChoice auto = X11LinuxAppRunner.installedEnv(gpu, X11GpuProfileStore.AUTO, false);
        assertEquals("auto keeps the ranking", X11GpuProbe.Profile.TURNIP_ZINK, auto.profile);
        assertEquals(null, auto.server);
    }

    @Test public void aProfilesServerIsStartedOnceAndDetachedBeforeTheApp() {
        assertEquals("", X11LinuxAppRunner.gpuServerBlock(null));
        assertEquals("if ! pgrep -f '^([^ ]*/)?virgl_test_server_android( |$)' >/dev/null 2>&1; then\n"
            + "(virgl_test_server_android --angle-gl >/dev/null 2>&1 &)\n"
            + "sleep 1\n"
            + "fi\n", X11LinuxAppRunner.gpuServerBlock("virgl_test_server_android --angle-gl"));
    }

    @Test public void theServerCheckDoesNotFindTheScriptThatRunsIt() {
        // The block runs as `bash -c <script>`; pgrep -f sees that shell's command line.
        String block = X11LinuxAppRunner.gpuServerBlock("virgl_test_server_android");
        java.util.regex.Pattern running = java.util.regex.Pattern.compile(
            X11LinuxAppRunner.serverPattern("virgl_test_server_android"));
        assertFalse(running.matcher("bash -c " + block).find());
        assertTrue(running.matcher("virgl_test_server_android --angle-gl").find());
        assertTrue(running.matcher("/data/data/com.termux/files/usr/bin/virgl_test_server_android").find());
    }

    @Test public void aPickThatIsNotInstalledDrawsInSoftwareAndSaysSo() {
        X11GpuProbe.Inputs adreno = adrenoWithTurnipAndVirgl();
        adreno.virglServer = false;
        X11GpuProbe.Result gpu = X11GpuProbe.evaluate(adreno);
        X11LinuxAppRunner.GpuChoice choice = X11LinuxAppRunner.installedEnv(gpu, "virgl", false);
        assertEquals(X11GpuProbe.Profile.SOFTWARE, choice.profile);
        assertTrue(choice.fellBack);
        assertEquals(gpu.software().env, choice.env);

        X11LinuxAppRunner.GpuChoice notForThisGpu = X11LinuxAppRunner.installedEnv(gpu, "virgl-angle", false);
        assertTrue("a profile this GPU has no row for falls back too", notForThisGpu.fellBack);
    }

    @Test public void anAppsSoftwareSwitchWinsOverThePick() {
        X11GpuProbe.Result gpu = X11GpuProbe.evaluate(adrenoWithTurnipAndVirgl());
        X11LinuxAppRunner.GpuChoice choice = X11LinuxAppRunner.installedEnv(gpu, "virgl", true);
        assertEquals(X11GpuProbe.Profile.SOFTWARE, choice.profile);
        assertFalse(choice.fellBack);
        assertTrue(choice.env.contains("GALLIUM_DRIVER=llvmpipe"));
        assertFalse("no virgl driver reaches the app", X11LinuxAppRunner.usesVirgl(choice.env));
    }

    @Test public void onAKnownFreezeGpuAutoDrawsInSoftwareEvenWithVirglInstalled() {
        X11GpuProbe.Inputs mali = new X11GpuProbe.Inputs();
        mali.eglVendor = "mali";
        mali.glRenderer = "Mali-G52 MC2";
        mali.virglServer = true;
        mali.angle = true;
        mali.mesaDri = true;
        X11GpuProbe.Result gpu = X11GpuProbe.evaluate(mali);

        X11LinuxAppRunner.GpuChoice auto = X11LinuxAppRunner.installedEnv(gpu, X11GpuProfileStore.AUTO, false);
        assertEquals(X11GpuProbe.Profile.SOFTWARE, auto.profile);
        assertTrue(auto.env.contains("LIBGL_ALWAYS_SOFTWARE=1"));
        assertFalse(X11LinuxAppRunner.usesVirgl(auto.env));
        assertTrue("the exports for a shell are software's too", gpu.toEnv().contains("LIBGL_ALWAYS_SOFTWARE=1"));

        X11LinuxAppRunner.GpuChoice chosen = X11LinuxAppRunner.installedEnv(gpu, "virgl-angle", false);
        assertEquals("the user may still choose it, warned", X11GpuProbe.Profile.VIRGL_ANGLE, chosen.profile);
    }

    @Test public void anElectronRetryUnderVirglAlsoDisablesTheGpu() {
        String virgl = X11LinuxAppRunner.script(app("code-oss"), ":1",
            Arrays.asList("GALLIUM_DRIVER=virpipe"), true);
        assertTrue(virgl, virgl.endsWith("exec code-oss --no-sandbox --disable-gpu\n"));
        String software = X11LinuxAppRunner.script(app("code-oss"), ":1",
            Arrays.asList("GALLIUM_DRIVER=llvmpipe"), true);
        assertTrue(software, software.endsWith("exec code-oss --no-sandbox\n"));
    }

    // --- whole desktop sessions ---------------------------------------------------------------

    @Test public void aDesktopGetsTheSessionEnvironmentAnAppDoesNot() {
        String script = X11LinuxAppRunner.sessionScript(session("xfce", "startxfce4", "XFCE"),
            ":1", Collections.emptyList(), null);

        // Everything an app's script does, first and unchanged.
        // Then the inherited bus is dropped (#391) before the input method may hand one.
        assertTrue(script.startsWith("export DISPLAY=:1\n" + RuntimeFolderProfile.prefixLaunchBlock()
            + "export MOZ_USE_XINPUT2=1\n"
            + X11LinuxAppRunner.DROP_INHERITED_BUS
            + X11LinuxAppRunner.inputMethodBlock(":1") + X11LinuxAppRunner.menuDirsBlock()
            + "cd \"$HOME\"\n"));
        // Then what only a desktop needs. The runtime directory stays the shells' own, so a
        // socket kept there (herdr-core's) is the same one inside the desktop and outside it.
        assertFalse(script.contains("export XDG_RUNTIME_DIR=\""));
        assertTrue(script.contains(
            "export XDG_SESSION_TYPE=x11\n"
            + "export XDG_CURRENT_DESKTOP='XFCE'\n"));
        assertTrue("the desktop is what the shell becomes", script.endsWith("exec startxfce4\n"));
        // An app's own script exports none of it.
        assertFalse(X11LinuxAppRunner.script(app("firefox"), ":1", Collections.emptyList())
            .contains("export XDG_SESSION_TYPE"));
    }

    @Test public void aDesktopThatNamesNoDesktopNamesIsToldNothingAboutItself() {
        // Nine of the nineteen session files in Termux's x11 repository have no DesktopNames key;
        // an empty XDG_CURRENT_DESKTOP would be worse than none, so the line simply is not there.
        String script = X11LinuxAppRunner.sessionScript(session("i3", "i3", ""), ":1",
            Collections.emptyList(), null);
        assertFalse(script.contains("XDG_CURRENT_DESKTOP"));
        assertTrue(script.contains("export XDG_SESSION_TYPE=x11\n"));
    }

    @Test public void onlyADesktopKnownToStartNoBusIsGivenOne() {
        // XFCE starts none on the X11 path, so it is wrapped — but only when there is no bus
        // already and dbus-launch is actually installed, which comes from another repository.
        String xfce = X11LinuxAppRunner.sessionScript(session("xfce", "startxfce4", "XFCE"), ":1",
            Collections.emptyList(), null);
        assertTrue(xfce.contains("if [ -z \"$DBUS_SESSION_BUS_ADDRESS\" ]"
            + " && command -v dbus-launch > /dev/null 2>&1; then\n"
            + X11LinuxAppRunner.OWN_BUS_BLOCK
            + "fi\n"
            + X11LinuxAppRunner.ACTIVATION_ENV_BLOCK
            + "exec startxfce4\n"));
    }

    @Test public void theBusTheScriptStartsIsTheSessionsOwn() {
        // #391: dbus-launch --exit-with-session exec'd into the desktop left the bus, and the
        // xfconfd it had activated, running after the desktop closed. The script starts the bus
        // itself, after the session's marker is exported, so the bus and every service it
        // activates carry the marker and end with the session's sweep.
        String block = X11LinuxAppRunner.OWN_BUS_BLOCK;
        assertTrue(block.contains("eval \"$(dbus-launch --sh-syntax)\"\n"));
        assertTrue(block.contains("export DBUS_SESSION_BUS_ADDRESS\n"));
        assertFalse(block.contains("--exit-with-session"));
        String body = X11LinuxAppRunner.sessionBody(session("xfce", "startxfce4", "XFCE"));
        assertTrue("the marker and the sweep come before the bus",
            body.indexOf(X11LinuxAppRunner.SESSION_END_BLOCK) < body.indexOf(block));

        // LXQt and MATE start their own; a second bus is a second bus, not a spare.
        for (LinuxAppCatalog.LinuxApp own : Arrays.asList(
                session("lxqt", "startlxqt", "LXQt"),
                session("mate", "mate-session", "MATE"),
                session("openbox", "/data/data/com.termux/files/usr/bin/openbox-session", ""))) {
            String script = X11LinuxAppRunner.sessionScript(own, ":1", Collections.emptyList(), null);
            assertFalse(own.name + " must not be handed a bus", script.contains("dbus-launch"));
            assertFalse(X11LinuxAppRunner.needsOwnBus(own));
        }
        // An absolute Exec is still recognised by the program it names, the way Debian writes it.
        assertTrue(X11LinuxAppRunner.needsOwnBus(session("xfce", "/usr/bin/startxfce4", "XFCE")));
        // An ordinary app is never wrapped, whatever it is called.
        assertFalse(X11LinuxAppRunner.needsOwnBus(app("startxfce4")));
    }

    @Test public void aDesktopIgnoresAnInheritedBus() {
        // #391 on pong: xfce4-session inherited the launcher's own bus (termux-launcher-bus), so
        // the bus of its own never started and xfconfd lived on the launcher's. Every desktop
        // drops the inherited address before anything else picks one; only the display's fcitx5
        // bus (the input-method block, after it) may hand it one, and otherwise it starts its own.
        String drop = "unset DBUS_SESSION_BUS_ADDRESS DBUS_SESSION_BUS_PID DBUS_SESSION_BUS_WINDOWID "
            + com.termux.app.sound.LauncherSound.DISTRO_BUS_VARIABLE + "\n";
        String xfce = X11LinuxAppRunner.sessionScript(session("xfce", "startxfce4", "XFCE"), ":1",
            Collections.emptyList(), null);
        assertTrue(xfce, xfce.contains(drop));
        assertTrue("dropped before the input-method block may set one",
            xfce.indexOf(drop) < xfce.indexOf(X11LinuxAppRunner.inputMethodBlock(":1")));
        assertTrue("and before the guard that starts the desktop's own",
            xfce.indexOf(drop) < xfce.indexOf("if [ -z \"$DBUS_SESSION_BUS_ADDRESS\" ]"));
        // A desktop that starts its own bus is left without one, so it does.
        String lxqt = X11LinuxAppRunner.sessionScript(session("lxqt", "startlxqt", "LXQt"), ":1",
            Collections.emptyList(), null);
        assertTrue(lxqt.contains(drop));
        // An app keeps the launcher's bus (media controls, the input method).
        assertFalse(X11LinuxAppRunner.script(app("firefox"), ":1", Collections.emptyList())
            .contains("unset DBUS_SESSION_BUS_ADDRESS"));
    }

    @Test public void theWatcherWaitsForTheShellAndNoLonger() throws Exception {
        assertWatcherWaitsForItsShell(null);
    }

    @Test public void theWatcherStillWaitsWhereTailCannotWatchAPid() throws Exception {
        // busybox's tail refuses --pid: the loop behind it has to do the waiting.
        File bin = temp.newFolder("bin");
        File tail = new File(bin, "tail");
        try (FileOutputStream out = new FileOutputStream(tail)) {
            out.write("#!/bin/sh\nexit 1\n".getBytes(StandardCharsets.UTF_8));
        }
        assertTrue(tail.setExecutable(true));
        assertWatcherWaitsForItsShell(bin);
    }

    /**
     * Runs the watcher's wait as the session script does: in a subshell of a shell that ends a
     * second later. The subshell writes "early" if the wait returns while the shell lives, and
     * "done" once it has returned.
     */
    private void assertWatcherWaitsForItsShell(File pathFirst) throws Exception {
        Assume.assumeTrue("needs sh", new File("/bin/sh").canExecute());
        File done = new File(temp.getRoot(), "done-" + (pathFirst == null ? "tail" : "loop"));
        File script = temp.newFile(done.getName() + ".sh");
        try (FileOutputStream out = new FileOutputStream(script)) {
            out.write(("(" + X11LinuxAppRunner.SESSION_END_WAIT
                + "kill -0 $$ 2>/dev/null && echo early\n"
                + "echo done) > '" + done.getAbsolutePath() + ".tmp' 2>/dev/null &\n"
                + "sleep 1\n").getBytes(StandardCharsets.UTF_8));
        }
        ProcessBuilder builder = new ProcessBuilder("/bin/sh", script.getAbsolutePath());
        if (pathFirst != null) {
            builder.environment().put("PATH",
                pathFirst.getAbsolutePath() + File.pathSeparator + System.getenv("PATH"));
        }
        builder.redirectInput(ProcessBuilder.Redirect.from(new File("/dev/null")));
        builder.redirectOutput(ProcessBuilder.Redirect.to(new File("/dev/null")));
        builder.redirectError(ProcessBuilder.Redirect.to(new File("/dev/null")));
        Process shell = builder.start();
        assertTrue("the shell hung", shell.waitFor(10, TimeUnit.SECONDS));
        File result = new File(done.getAbsolutePath() + ".tmp");
        String text = "";
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < until) {
            text = new String(Files.readAllBytes(result.toPath()), StandardCharsets.UTF_8);
            if (text.contains("done")) break;
            Thread.sleep(100);
        }
        assertEquals("the wait returns once the shell is gone, not before", "done\n", text);
    }

    @Test public void everythingTheDesktopLeftBehindEndsWithIt() {
        // #391: xfconfd daemonised (ppid 1) and outlived the desktop, as did its panel. Every
        // process of the session carries the marker, so once the desktop's process is gone the
        // sweep ends each one by the marker in its environment, wherever it was reparented.
        String block = X11LinuxAppRunner.SESSION_END_BLOCK;
        String marker = X11LinuxAppRunner.SESSION_MARKER_VAR;
        assertTrue("the desktop's world carries the marker (a container's too)",
            block.startsWith("export " + marker + "=$$\n"));
        assertTrue("one waiting tail where tail can, the polling loop behind it where it cannot",
            block.contains("tail --pid=$$ -f /dev/null 2>/dev/null\n"
                + "while kill -0 $$ 2>/dev/null; do sleep 1; done\n"));
        assertTrue(block.contains(X11LinuxAppRunner.SESSION_END_WAIT));
        assertTrue(block.contains("tl_me=$(exec sh -c 'echo \"$PPID\"')\n"));
        assertTrue("the sweep spares itself",
            block.contains("[ \"${d#/proc/}\" = \"$tl_me\" ] && continue\n"));
        assertTrue(block, block.contains("tr '\\0' '\\n' 2>/dev/null < \"$d/environ\" | grep -qx \""
            + marker + "=$$\" && kill -\"$tl_sig\" \"${d#/proc/}\" 2>/dev/null\n"));
        assertTrue("asked first, then insisted", block.contains("for tl_sig in TERM KILL; do\n"));
        assertTrue(block.endsWith(") &\n"));

        // Every desktop gets it, in the prefix and in a container's login alike.
        for (LinuxAppCatalog.LinuxApp desktop : Arrays.asList(
                session("xfce", "startxfce4", "XFCE"), session("lxqt", "startlxqt", "LXQt"),
                session("i3", "i3", ""))) {
            String body = X11LinuxAppRunner.sessionBody(desktop);
            assertTrue(desktop.name, body.contains(block));
            assertTrue("before the desktop starts", body.indexOf(block) < body.indexOf("exec " + desktop.exec));
        }
    }

    @Test public void ourOwnWindowManagerStandsDownBeforeTheDesktopStarts() {
        String stop = X11WindowManager.stopCommand(
            "openbox --config-file " + X11CliInstaller.OPENBOX_RC_PATH);
        assertNotNull(stop);
        String script = X11LinuxAppRunner.sessionScript(session("xfce", "startxfce4", "XFCE"),
            ":1", Collections.emptyList(), stop);

        int stopAt = script.indexOf(stop);
        assertTrue("the manager is stopped", stopAt > 0);
        assertTrue("and stopped before the desktop starts",
            stopAt < script.indexOf("exec startxfce4"));
        // Nothing is stopped when there is no manager at all.
        assertFalse(X11LinuxAppRunner.sessionScript(session("xfce", "startxfce4", "XFCE"), ":1",
            Collections.emptyList(), null).contains("kill \"$wm\""));
    }

    @Test public void theShellWritesDownThePidItIsAboutToBecome() {
        // The only handle there is on something already running: the shell records its own pid and
        // then execs, so that number is the desktop's.
        String script = X11LinuxAppRunner.sessionScript(session("xfce", "startxfce4", "XFCE"),
            ":1", Collections.emptyList(), null);
        assertTrue(script.contains("echo $$ > '" + X11LinuxAppRunner.SESSION_PID_PATH + "'\n"));
        assertTrue(script.indexOf("echo $$") < script.indexOf("exec startxfce4"));

        String stop = X11LinuxAppRunner.stopSessionScript();
        assertTrue(stop.startsWith("pid=$(cat '" + X11LinuxAppRunner.SESSION_PID_PATH
            + "' 2>/dev/null)\n"));
        assertTrue("asked first, so the desktop closes its own clients",
            stop.contains("kill \"$pid\" 2>/dev/null\n"));
        assertTrue("and waited for, so nothing starts into its teardown",
            stop.contains("while [ \"$n\" -lt 40 ] && kill -0 \"$pid\" 2>/dev/null; do\n"));
        assertTrue("insisted on afterwards", stop.contains("kill -9 \"$pid\" 2>/dev/null\n"));
    }

    @Test public void aContainersDesktopIsGivenItsEnvironmentInsideTheContainer() throws IOException {
        // No host variable crosses a proot-distro login that is not forwarded with -e, so the
        // session's environment has to be set on the far side of it.
        ProotDistro.Container debian = debian();
        String script = X11LinuxAppRunner.sessionScript(
            session(debian, "xfce", "startxfce4", "XFCE"), ":1", Collections.emptyList(), null);

        int login = script.indexOf("exec proot-distro login debian ");
        assertTrue("the desktop is run through the container's own login", login > 0);
        assertTrue("the pid is written on the host side, before the login",
            script.indexOf("echo $$") < login);
        assertTrue("and XDG_CURRENT_DESKTOP inside it",
            script.indexOf("XDG_CURRENT_DESKTOP") > login);
        // The whole body is one quoted word for the container's own shell.
        assertTrue(script.contains("-- /bin/sh -c 'export XDG_RUNTIME_DIR=\""
            + RuntimeFolderProfile.CONTAINER_FOLDER + "\"\n"));
        assertTrue(script.endsWith("exec startxfce4\n'\n"));
    }

    @Test public void theWindowManagerComesBackOnTheSameDisplayAndSaysWhatItIs() {
        // Started beside the shell rather than exec'd into, so the script is still there to tell a
        // real start from a refusal and to take its own pid file away afterwards.
        assertEquals("export DISPLAY=:1\n"
                + "openbox --config-file /rc.xml &\n"
                + "wm=$!\n"
                + "sleep 1\n"
                + "kill -0 \"$wm\" 2>/dev/null || exit 0\n"
                + "echo \"$wm\" > '" + X11WindowManager.WM_PID_PATH + "'\n"
                + "wait \"$wm\"\n"
                + "[ \"$(cat '" + X11WindowManager.WM_PID_PATH + "' 2>/dev/null)\" = \"$wm\" ]"
                + " && rm -f '" + X11WindowManager.WM_PID_PATH + "'\n",
            X11LinuxAppRunner.windowManagerScript("openbox --config-file /rc.xml", ":1"));
    }

    /**
     * The safety net's whole basis: a manager that finds the screen taken must leave the pid file
     * alone. Writing it would name a process that has already gone, and the cleanup would then
     * take away the file naming the manager that really is running — so the next desktop would
     * have nothing to stop and would land right back in the fault this guards against.
     */
    @Test public void aRefusedWindowManagerNeverTouchesThePidFile() {
        String script = X11LinuxAppRunner.windowManagerScript("openbox", ":0");

        int refusal = script.indexOf("kill -0 \"$wm\" 2>/dev/null || exit 0");
        int claim = script.indexOf("echo \"$wm\" > ");
        assertTrue("it has to test whether the manager survived", refusal > 0);
        assertTrue("and the test has to come before the claim", refusal < claim);
    }

    /** A container fixture, read the way the launcher reads a real one. */
    private ProotDistro.Container debian() throws IOException {
        File containers = temp.newFolder("containers");
        File rootfs = new File(containers, "debian/rootfs");
        assertTrue(new File(rootfs, "usr/share/xsessions").mkdirs());
        write(rootfs, "etc/passwd", "root:x:0:0:root:/root:/bin/bash\n");
        ProotDistro.Container found =
            ProotDistro.byName(ProotDistro.containers(containers), "debian");
        assertNotNull(found);
        return found;
    }

    private static void write(File dir, String path, String contents) throws IOException {
        File file = new File(dir, path);
        assertTrue(file.getParentFile().isDirectory() || file.getParentFile().mkdirs());
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(contents.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    public void anAppOnADisplayItJustStartedWaitsForTheManagerBeforeItRuns() {
        String wait = X11WindowManager.awaitCommand(X11WindowManager.AWAIT_MANAGER_FOR_APP_TRIES);
        String script = X11LinuxAppRunner.script(app("firefox"), ":1", Collections.emptyList(),
            false, wait);
        assertTrue(script.contains(wait));
        assertTrue("the wait comes before the app", script.indexOf(wait) < script.indexOf("exec "));
        assertTrue(wait.contains("kill -0 \"$wm\""));
        assertTrue(wait.contains("-lt " + X11WindowManager.AWAIT_MANAGER_FOR_APP_TRIES + " ]"));
        // Without one the script is what it always was.
        assertEquals(X11LinuxAppRunner.script(app("firefox"), ":1", Collections.emptyList(), false),
            X11LinuxAppRunner.script(app("firefox"), ":1", Collections.emptyList(), false, null));
    }

    @Test public void aKnownFreezeGpuStartsEveryAppInSoftwareEvenWithVirglInstalled() {
        X11GpuProbe.Inputs in = new X11GpuProbe.Inputs();
        in.eglVendor = "mali";
        in.glRenderer = "Mali-G52 MC2";
        in.virglServer = true;
        in.angle = true;
        in.mesaDri = true;
        java.util.List<String> env = X11LinuxAppRunner.installedEnv(X11GpuProbe.evaluate(in));
        org.junit.Assert.assertTrue(env.toString(), env.contains("GALLIUM_DRIVER=llvmpipe"));
        org.junit.Assert.assertFalse(X11LinuxAppRunner.usesVirgl(env));
    }

    @Test public void aDesktopWritesToALogFileNotTheHostsPipes() {
        String script = X11LinuxAppRunner.sessionScript(session("xfce", "startxfce4", "XFCE"),
            ":1", Collections.emptyList(), null);
        String redirect = "exec > '" + X11LinuxAppRunner.SESSION_LOG_PATH + "' 2>&1\n";
        int log = script.indexOf(redirect);
        assertTrue(script, log >= 0);
        assertTrue("before the desktop runs", log < script.indexOf("exec startxfce4"));
    }

    @Test public void theStopScriptKillsOnlyAProcessCarryingTheSessionMarker() {
        String stop = X11LinuxAppRunner.stopSessionScript();
        String check = "grep -qx \"" + X11LinuxAppRunner.SESSION_MARKER_VAR + "=$pid\" || exit 0\n";
        assertTrue(stop, stop.contains(check));
        assertTrue("the check comes before any kill", stop.indexOf(check) < stop.indexOf("kill "));
        String script = X11LinuxAppRunner.sessionScript(session("xfce", "startxfce4", "XFCE"),
            ":1", Collections.emptyList(), null);
        assertTrue("the session exports the marker as its own pid",
            script.contains("export " + X11LinuxAppRunner.SESSION_MARKER_VAR + "=$$\n"));
        assertTrue("before it writes the pid file", script.indexOf(
            "export " + X11LinuxAppRunner.SESSION_MARKER_VAR) < script.indexOf("echo $$ >"));
    }

    @Test public void anXfceDesktopWritesItsScaleAfterItsBusAndBeforeStarting() {
        String body = X11LinuxAppRunner.sessionBody(session("xfce", "startxfce4", "XFCE"), 2f, 3);
        int bus = body.indexOf(X11LinuxAppRunner.OWN_BUS_BLOCK);
        int write = body.indexOf("xfconf-query -c xsettings");
        assertTrue(bus >= 0 && write > bus);
        assertTrue(write < body.indexOf("exec startxfce4"));
        assertTrue(body.contains("tl-desktop-x3.bus"));
        // No scale (X11 Display), or a desktop that is not XFCE: nothing is written.
        assertFalse(X11LinuxAppRunner.sessionBody(session("xfce", "startxfce4", "XFCE")).contains("xfconf"));
        assertFalse(X11LinuxAppRunner.sessionBody(session("lxqt", "startlxqt", "LXQt"), 2f, 3)
            .contains("xfconf"));
    }

    /**
     * An app sent to X11 Display stays there: the shells' runtime folder holds the Wayland
     * socket, and libwayland finds {@code wayland-0} there whenever {@code WAYLAND_DISPLAY} is
     * unset, so the script sets it empty and pins each toolkit to X11.
     * Under Wayland Display none of it is added.
     */
    @Test public void anAppOnX11DisplayIsKeptOffTheWaylandSocket() {
        java.util.List<String> gpu = Collections.singletonList("TU_DEBUG=noconform");
        java.util.List<String> onX11 = X11AppLaunchEnv.forDisplay(
            com.termux.app.wayland.LinuxDisplayBackend.X11, gpu);
        java.util.List<String> onWayland = X11AppLaunchEnv.forDisplay(
            com.termux.app.wayland.LinuxDisplayBackend.WAYLAND, gpu);
        String[] pins = {
            "export WAYLAND_DISPLAY=" + com.termux.app.wayland.WaylandDesktopServer.NO_WAYLAND_DISPLAY + "\n",
            "export GDK_BACKEND=x11\n", "export QT_QPA_PLATFORM=xcb\n",
            "export SDL_VIDEODRIVER=x11\n", "export MOZ_ENABLE_WAYLAND=0\n"};
        String[] x11Scripts = {
            X11LinuxAppRunner.script(app("gedit"), ":1", onX11),
            X11LinuxAppRunner.sessionScript(session("xfce", "startxfce4", "XFCE"), ":1", onX11, null)};
        String[] waylandScripts = {
            X11LinuxAppRunner.script(app("gedit"), ":1", onWayland),
            X11LinuxAppRunner.sessionScript(session("xfce", "startxfce4", "XFCE"), ":1", onWayland, null)};
        for (String script : x11Scripts) {
            for (String pin : pins) assertTrue(pin + script, script.contains(pin));
            // The GPU profile still has the last word.
            assertTrue(script, script.indexOf("export MOZ_ENABLE_WAYLAND=0\n")
                < script.indexOf("export TU_DEBUG=noconform\n"));
        }
        for (String script : waylandScripts) {
            for (String pin : pins) assertFalse(pin + script, script.contains(pin));
            assertTrue(script, script.contains("export TU_DEBUG=noconform\n"));
        }
        // An app in a container is handed the same pins through its X11 Display login.
        for (String pin : X11AppLaunchEnv.X11_DISPLAY_ONLY) {
            assertTrue(pin, ProotDistro.FORWARDED_ENV.contains(pin));
        }
    }

    private static LinuxAppCatalog.LinuxApp prefixApp(String desktopFile) {
        return new LinuxAppCatalog.LinuxApp(desktopFile, "App", "app", "", "");
    }

    @Test
    public void firefoxFollowingAVirglPickDrawsInSoftwareWithNoServer() {
        X11GpuProbe.Inputs in = adrenoWithTurnipAndVirgl();
        X11GpuProbe.Result gpu = X11GpuProbe.evaluate(in);
        X11LinuxAppRunner.GpuChoice choice = X11LinuxAppRunner.appChoice(gpu, prefixApp("firefox"),
            "virgl", null, false);
        assertEquals(X11GpuProbe.Profile.SOFTWARE, choice.profile);
        assertEquals(null, choice.server);
    }

    @Test
    public void firefoxOnAutomaticThatResolvesToVirglDrawsInSoftware() {
        // A GPU no profile names: the ranking puts virgl first, so Automatic means virgl.
        X11GpuProbe.Inputs in = new X11GpuProbe.Inputs();
        in.eglVendor = "somevendor";
        in.mesaDri = true;
        in.virglServer = true;
        X11GpuProbe.Result gpu = X11GpuProbe.evaluate(in);
        X11LinuxAppRunner.GpuChoice automatic = X11LinuxAppRunner.installedEnv(gpu,
            X11GpuProfileStore.AUTO, false);
        assertEquals(X11GpuProbe.Profile.VIRGL, automatic.profile);
        X11LinuxAppRunner.GpuChoice choice = X11LinuxAppRunner.appChoice(gpu, prefixApp("firefox"),
            X11GpuProfileStore.AUTO, null, false);
        assertEquals(X11GpuProbe.Profile.SOFTWARE, choice.profile);
        assertEquals(null, choice.server);
        assertEquals(X11GpuProbe.Profile.VIRGL, X11LinuxAppRunner.appChoice(gpu, prefixApp("xterm"),
            X11GpuProfileStore.AUTO, null, false).profile);
    }

    @Test
    public void anExplicitPerAppVirglChoiceStaysVirgl() {
        X11GpuProbe.Result gpu = X11GpuProbe.evaluate(adrenoWithTurnipAndVirgl());
        assertEquals(X11GpuProbe.Profile.VIRGL, X11LinuxAppRunner.appChoice(gpu,
            prefixApp("firefox"), "turnip-zink", "virgl", false).profile);
    }

    @Test
    public void anAppNotOnTheListStaysOnVirgl() {
        X11GpuProbe.Result gpu = X11GpuProbe.evaluate(adrenoWithTurnipAndVirgl());
        assertEquals(X11GpuProbe.Profile.VIRGL, X11LinuxAppRunner.appChoice(gpu,
            prefixApp("xterm"), "virgl", null, false).profile);
    }

    @Test
    public void aDesktopSessionIsLeftAlone() {
        X11GpuProbe.Result gpu = X11GpuProbe.evaluate(adrenoWithTurnipAndVirgl());
        LinuxAppCatalog.LinuxApp desktop = new LinuxAppCatalog.LinuxApp(
            ProotDistro.Container.PREFIX, "firefox", "Desk", "startx", "", "", "", false,
            true, "");
        assertEquals(X11GpuProbe.Profile.VIRGL,
            X11LinuxAppRunner.appChoice(gpu, desktop, "virgl", null, false).profile);
    }
}
