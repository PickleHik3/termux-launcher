package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** The {@code /proc/<pid>/stat} read that tells a shell at its prompt from one running a program. */
public class ShellForegroundTest {

    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private File write(File dir, String name, String content) throws IOException {
        File file = new File(dir, name);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private File statFile(String pid, String afterComm) throws IOException {
        return write(temp.newFolder("proc-" + pid), "stat", pid + " (sh) " + afterComm + "\n");
    }

    @Test public void aShellThatIsItsOwnForegroundGroupReadsAsIdle() throws IOException {
        // pid (comm) state ppid pgrp session tty_nr tpgid ...  -- tpgid (6th field after ")") ==
        // pid itself: nothing else has taken over the pane's foreground.
        File stat = statFile("500", "S 1 500 500 34816 500 0 0");
        assertEquals(Boolean.TRUE, ShellForeground.readIsIdle(stat, 500));
    }

    @Test public void aShellWhoseForegroundGroupIsSomethingElseReadsAsNotIdle() throws IOException {
        // htop (or proot-distro, for a container app) took the foreground: tpgid (600) differs
        // from the shell's own pid (500). No process name is read anywhere in this decision.
        File stat = statFile("500", "S 1 500 500 34816 600 0 0");
        assertEquals(Boolean.FALSE, ShellForeground.readIsIdle(stat, 500));
    }

    @Test public void aDetachedTpgidReadsAsIdle() throws IOException {
        // tpgid <= 0: no controlling terminal owns the foreground right now either way.
        File stat = statFile("500", "S 1 500 500 34816 0 0 0");
        assertEquals(Boolean.TRUE, ShellForeground.readIsIdle(stat, 500));
    }

    @Test public void aCommContainingSpacesAndParenthesesDoesNotShiftTheFields() throws IOException {
        File stat = write(temp.newFolder("proc-odd"), "stat",
            "500 (my (odd) prog) S 1 500 500 34816 500 0 0\n");
        assertEquals(Boolean.TRUE, ShellForeground.readIsIdle(stat, 500));
    }

    @Test public void aMissingOrUnparsableStatFileIsUnknownNotAGuess() throws IOException {
        assertNull(ShellForeground.readIsIdle(new File(temp.getRoot(), "no-such-file"), 500));
        assertNull(ShellForeground.readIsIdle(statFile("501", "garbage"), 501));
        assertNull(ShellForeground.readIsIdle(statFile("502", "S 1 502"), 502));
    }

    @Test public void aStartUpFileIsNothingToRun() {
        assertEquals("bash", ShellForeground.waitingShell(java.util.List.of("/usr/bin/bash", "--noprofile", "--rcfile", "/home/set-up.sh", "-i")));
        assertNull(ShellForeground.waitingShell(java.util.List.of("bash", "--rcfile", "/home/set-up.sh", "build.sh")));
    }

    /** "(make; make test)" at the user's prompt is their work: ctrl+c there would end it. */
    @Test(timeout = 20_000) public void aJobTheShellRunsInACopyOfItselfIsNoWaitingShell() throws IOException {
        Process shell = new ProcessBuilder("bash").redirectErrorStream(true).start();
        try (java.io.BufferedReader says = new java.io.BufferedReader(new java.io.InputStreamReader(shell.getInputStream()))) {
            shell.getOutputStream().write("echo $$; (sleep 9; :) & echo $!\n".getBytes(StandardCharsets.UTF_8));
            shell.getOutputStream().flush();
            assertEquals("bash", ShellForeground.waitingShell(Integer.parseInt(says.readLine())));
            assertNull(ShellForeground.waitingShell(Integer.parseInt(says.readLine())));
        } finally {
            shell.destroy();
        }
    }

    /** The names as an Android 16 emulator gave them, bash at its prompt and bash with tmux in its start-up file. */
    @Test
    public void aShellThatWaitsForItsProgramIsTold() {
        assertTrue(ShellForeground.isWait("do_wait"));
        assertTrue(ShellForeground.isWait("sigsuspend"));
        assertTrue(ShellForeground.isWait("do_sigsuspend"));
        assertFalse(ShellForeground.isWait("do_select"));
        assertFalse("reads its terminal", ShellForeground.isWait("wait_woken"));
        assertFalse("not told", ShellForeground.isWait("0"));
    }
}
