package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A shell at its prompt is no program at work; whatever it started is, even once it let go of it. */
public class RunningProgramsTest {

    private static final String APP = "com.termux";
    private static final int SHELL = 10;

    private final Map<Integer, List<String>> argv = new HashMap<>();
    private final Map<Integer, Integer> parents = new HashMap<>();
    private final Set<Integer> busy = new HashSet<>();

    private void process(int pid, int parent, String... line) {
        argv.put(pid, Arrays.asList(line));
        parents.put(pid, parent);
    }

    private void works(boolean expected) {
        assertEquals(expected, new RunningPrograms(argv, parents, busy).any(Collections.singletonList(SHELL), APP));
    }

    private void session(String... line) {
        argv.clear();
        parents.clear();
        process(1000, 1, APP);
        process(1001, 1, APP + ":x11");
        process(SHELL, 1000, line);
    }

    @Test public void aShellAtItsPromptIsIdle() {
        session("/data/data/com.termux/files/usr/bin/fish", "-l");
        works(false);
        session("-bash");
        works(false);
    }

    @Test public void aShellWaitingInsideAShellIsIdle() {
        session("/data/data/com.termux/files/usr/bin/fish", "-l");
        process(11, SHELL, "bash");
        works(false);
        process(12, 11, "make");
        works(true);
    }

    @Test public void aLoopOfTheShellsOwnIsAtWork() {
        session("-bash");
        busy.add(SHELL);
        works(true);
        busy.clear();
        // The same put in the background: a copy of the shell.
        process(11, SHELL, "-bash");
        works(true);
    }

    @Test public void whatTheShellRunsIsAtWork() {
        session("-bash");
        process(11, SHELL, "make", "-j8");
        works(true);
    }

    @Test public void aJobThatOutlivedItsShellIsAtWork() {
        session("-bash");
        process(12, 1, "bash", "build.sh");
        works(true);
    }

    @Test public void aSessionThatIsItselfAProgramIsAtWork() {
        session("bash", "build.sh");
        works(true);
        session("sh", "-c", "sleep 60");
        works(true);
        session("nvim");
        works(true);
    }

    /** Read from real processes: the shell that runs the script names its pane, an editor of it does not. */
    @Test public void whoAsksIsThePaneRunningTheScript() throws Exception {
        java.io.File script = new java.io.File(java.nio.file.Files.createTempDirectory("asks").toFile(), "ask-for-it");
        java.nio.file.Files.write(script.toPath(), "read wait\n".getBytes());
        assertNull(paneOf(script, "tail", "-f", script.getPath()));
        assertEquals("a-b", paneOf(script, "sh", script.getPath()));
        assertEquals("a-b", paneOf(script, "sh", "-c", "read wait", "am", "-a", "test.ask_for_it"));
    }

    private static String paneOf(java.io.File script, String... command) throws Exception {
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.environment().put("TERMUX_LAUNCHER_PANE", "a-b");
        Process process = builder.start();
        try {
            Thread.sleep(300);
            assertTrue(process.isAlive());
            return RunningPrograms.paneAsking("test.ask_for_it", script.getName());
        } finally {
            process.destroy();
            process.waitFor();
        }
    }

    @Test public void helpersAndEndedProcessesAreNot() {
        session("-zsh");
        process(13, 1, "ssh-agent", "-s");
        process(14, SHELL, "/data/data/com.termux/files/home/.cache/gitstatus/gitstatusd-linux-aarch64", "-s");
        process(15, SHELL);
        works(false);
    }

    @Test public void aNixShellIsIdleInsideItsProot() {
        session("/data/data/com.termux.nix/files/usr/bin/proot-static", "-b", "/x:/nix");
        process(16, SHELL, "/nix/store/x-bash/bin/bash", "-l");
        works(false);
        process(17, 16, "nix", "build");
        works(true);
    }
}
