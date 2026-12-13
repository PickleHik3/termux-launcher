package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** The environment file every shell reads, its reader run by a real sh, and the switches file. */
public class ShellEnvironmentTest {

    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private static Map<String, String> waylandSession() {
        Map<String, String> session = new LinkedHashMap<>();
        session.put("WAYLAND_DISPLAY", "wayland-0");
        session.put("DISPLAY", ":1");
        session.put("MESA_VK_WSI_DEBUG", "sw");
        return session;
    }

    @Test public void theFileHoldsEveryVariableWithWhatItIsFor() {
        String text = ShellEnvironment.fileText("/p/tmp", waylandSession());
        assertTrue(text.startsWith(ShellEnvironment.MARKER));
        assertTrue(text.contains("\nXDG_RUNTIME_DIR=${TMPDIR:-/p/tmp}\n"));
        assertTrue(text.contains("\nWAYLAND_DISPLAY=wayland-0\n"));
        assertTrue(text.contains("\nDISPLAY=:1\n"));
        assertTrue(text.contains("\nMESA_VK_WSI_DEBUG=sw\n"));
        for (ShellEnvironment.Variable variable : ShellEnvironment.VARIABLES) {
            assertTrue(variable.name, text.contains("\n# " + variable.name + ": "));
        }
        for (String line : text.split("\n")) assertTrue(line, line.length() <= 100);
    }

    @Test public void aVariableNotHeldNowSaysSo() {
        String text = ShellEnvironment.fileText("/p/tmp", Collections.emptyMap());
        assertTrue(text.contains("\n# WAYLAND_DISPLAY is not set now.\n"));
        assertTrue(text.contains("\n# MESA_VK_WSI_DEBUG is not set now.\n"));
        assertTrue(text.contains("\nXDG_RUNTIME_DIR=${TMPDIR:-/p/tmp}\n"));
    }

    @Test public void onlySwitchableVariablesAreReadAsSwitchedOff() {
        assertEquals(Collections.singletonList("MESA_VK_WSI_DEBUG"), ShellEnvironment.switchedOff(
            ShellEnvironment.switchesText(Arrays.asList("MESA_VK_WSI_DEBUG"))));
        assertEquals(Collections.emptyList(), ShellEnvironment.switchedOff("XDG_RUNTIME_DIR=\n# MESA_VK_WSI_DEBUG=\n"));
        assertNull(ShellEnvironment.switchesText(Collections.emptyList()));
    }

    @Test public void theSwitchesFileIsWrittenAndRemovedButNeverOverAUsersFile() throws IOException {
        File home = temp.newFolder("home");
        File file = new File(home, ShellEnvironment.SWITCHES_FILE);
        assertTrue(ShellEnvironmentFiles.setSwitchedOff(home, "MESA_VK_WSI_DEBUG", true));
        assertTrue(read(file).contains("\nMESA_VK_WSI_DEBUG=\n"));
        assertTrue(ShellEnvironmentFiles.setSwitchedOff(home, "MESA_VK_WSI_DEBUG", false));
        assertFalse(file.exists());

        Files.write(file.getParentFile().toPath().resolve(file.getName()), "MESA_VK_WSI_DEBUG=x\n".getBytes(StandardCharsets.UTF_8));
        assertFalse(ShellEnvironmentFiles.setSwitchedOff(home, "MESA_VK_WSI_DEBUG", true));
        assertEquals("MESA_VK_WSI_DEBUG=x\n", read(file));
    }

    /**
     * Before the bootstrap nothing is written; then the reader, both hooks and the variables once
     * per process, and the runtime folder's old files go when they are the launcher's.
     */
    @Test public void thePrefixFilesAreWrittenOncePerProcessAndNotBeforeEtc() throws IOException {
        File prefix = temp.newFolder("prefix");
        File oldSh = new File(prefix, "etc/profile.d/termux-launcher-runtime.sh");
        ShellEnvironmentFiles.resetForTest();
        try {
            ShellEnvironmentFiles.ensurePrefix(prefix, asset());
            assertFalse(new File(prefix, "etc").exists());

            assertTrue(oldSh.getParentFile().mkdirs());
            Files.write(oldSh.toPath(), (ShellEnvironment.MARKER + " for the runtime folder\n").getBytes(StandardCharsets.UTF_8));
            ShellEnvironmentFiles.ensurePrefix(prefix, asset());
            for (String path : new String[] {ShellEnvironment.READER_PATH, ShellEnvironment.SH_HOOK_PATH,
                    ShellEnvironment.FISH_HOOK_PATH, ShellEnvironment.FILE_PATH}) {
                assertTrue(path, new File(prefix, path).isFile());
            }
            assertFalse(oldSh.exists());
            assertFalse(read(new File(prefix, ShellEnvironment.READER_PATH)).contains("@PREFIX@"));

            File hook = new File(prefix, ShellEnvironment.SH_HOOK_PATH);
            assertTrue(hook.delete());
            ShellEnvironmentFiles.ensurePrefix(prefix, asset());
            assertFalse(hook.exists());
        } finally {
            ShellEnvironmentFiles.resetForTest();
        }
    }

    /** The launcher's lines fill only empty variables; the user's win, and an empty one of theirs removes. */
    @Test public void theReaderAppliesTheLaunchersFileThenTheUsers() throws Exception {
        File sh = new File("/bin/sh");
        assumeTrue(sh.canExecute());
        File prefix = temp.newFolder("p");
        File home = temp.newFolder("h");
        write(new File(prefix, ShellEnvironment.READER_PATH), ShellEnvironment.readerText(asset(), prefix.getPath()));
        write(new File(prefix, ShellEnvironment.FILE_PATH), ShellEnvironment.fileText("/p/tmp", waylandSession()));
        write(new File(home, ShellEnvironment.USER_DIR + "/50-mine.conf"),
            "# mine\nDISPLAY=:7\nFOO=\"$HOME/x\"\nBAR='$HOME'\n1BAD=x\n");
        write(new File(home, ShellEnvironment.SWITCHES_FILE),
            ShellEnvironment.switchesText(Collections.singletonList("MESA_VK_WSI_DEBUG")));

        ProcessBuilder builder = new ProcessBuilder("/bin/sh", "-c",
            ". \"$1\"; printf '%s|%s|%s|%s|%s|%s\\n' \"$XDG_RUNTIME_DIR\" \"$WAYLAND_DISPLAY\" \"$DISPLAY\" "
                + "\"${MESA_VK_WSI_DEBUG-unset}\" \"$FOO\" \"$BAR\"; set | grep -c '^_tl_env' || true",
            "sh", new File(prefix, ShellEnvironment.READER_PATH).getPath());
        builder.environment().clear();
        builder.environment().put("HOME", home.getPath());
        builder.environment().put("PATH", "/usr/bin:/bin");
        builder.environment().put("TMPDIR", "/t");
        builder.environment().put("WAYLAND_DISPLAY", "already");
        builder.redirectErrorStream(true);
        Process process = builder.start();
        assertTrue(process.waitFor(20, TimeUnit.SECONDS));
        String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals("/t|already|:7|unset|" + home.getPath() + "/x|$HOME\n0\n", out);
    }

    /** A user's line is never run as a command, and one that cannot be read is skipped, not fatal. */
    @Test public void theReaderRunsNothingFromAValueAndSkipsWhatItCannotRead() throws Exception {
        File sh = new File("/bin/sh");
        assumeTrue(sh.canExecute());
        File prefix = temp.newFolder("p");
        File home = temp.newFolder("h");
        File mark = new File(home, "ran");
        write(new File(prefix, ShellEnvironment.READER_PATH), ShellEnvironment.readerText(asset(), prefix.getPath()));
        write(new File(prefix, ShellEnvironment.FILE_PATH), ShellEnvironment.fileText("/p/tmp", waylandSession()));
        write(new File(home, ShellEnvironment.USER_DIR + "/50-mine.conf"),
            "A=$(touch " + mark.getPath() + ")\nB=say \"hi\nC=back`touch " + mark.getPath() + "`\n"
                + "D=trail\\\nE=${broken\nF=${NOPE:-fallback}/bin\nG=after\n");

        ProcessBuilder builder = new ProcessBuilder("/bin/sh", "-c",
            ". \"$1\"; printf '%s|%s|%s|%s|%s|%s|%s\\n' \"${A-unset}\" \"$B\" \"$C\" \"$D\" \"${E-unset}\" \"$F\" \"$G\"",
            "sh", new File(prefix, ShellEnvironment.READER_PATH).getPath());
        builder.environment().clear();
        builder.environment().put("HOME", home.getPath());
        builder.environment().put("PATH", "/usr/bin:/bin");
        builder.redirectErrorStream(true);
        Process process = builder.start();
        assertTrue(process.waitFor(20, TimeUnit.SECONDS));
        String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals("unset|say \"hi|back`touch " + mark.getPath() + "`|trail\\|unset|fallback/bin|after\n", out);
        assertTrue("no command in a value ran", !mark.exists());
    }

    private static String asset() throws IOException {
        for (String root : new String[] {"src/main/assets", "app/src/main/assets"}) {
            File file = new File(root, ShellEnvironment.READER_ASSET);
            if (file.isFile()) return read(file);
        }
        throw new IOException("no " + ShellEnvironment.READER_ASSET);
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static void write(File file, String text) throws IOException {
        assertTrue(file.getParentFile().isDirectory() || file.getParentFile().mkdirs());
        Files.write(Paths.get(file.getPath()), text.getBytes(StandardCharsets.UTF_8));
    }
}
