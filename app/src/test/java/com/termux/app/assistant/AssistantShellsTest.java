package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.HostedFloatSlot;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** The Assistant's shell, over a real screen and a pretend bash that sends the app's marks. */
@RunWith(RobolectricTestRunner.class)
public class AssistantShellsTest {

    /** Reads lines as bash does: an open quote goes on at a second prompt, ctrl+c drops it. */
    private static final class Bash extends TerminalSession {
        final TerminalEmulator emulator = new TerminalEmulator(this, false, 60, 20, 10, 20, 2000, null);
        final List<String> ran = new ArrayList<>();
        private final StringBuilder line = new StringBuilder();
        private boolean loaded, inFront;
        /** Its process group: 0 for the one the terminal started, another for one that opened in it. */
        private int self;
        /** Marks its prompts, and not when a command starts. */
        private boolean silentStarts;
        /** Killed by the page. */
        private boolean killed;
        /** Its start-up file runs until then; what is typed meanwhile is echoed and waits. */
        private long startsAt;
        private final StringBuilder waiting = new StringBuilder();

        Bash(boolean ownMarks, long startMs) {
            super("/bin/bash", "/", new String[0], new String[0], 2000, null);
            loaded = ownMarks;
            startsAt = System.nanoTime() + startMs * 1_000_000L;
            started();
        }

        private void started() {
            if (startsAt == 0L || System.nanoTime() < startsAt) return;
            startsAt = 0L;
            prompt(0);
            byte[] typed = waiting.toString().getBytes(StandardCharsets.UTF_8);
            if (typed.length > 0) write(typed, 0, typed.length);
        }

        private void print(String text) {
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            emulator.append(bytes, bytes.length);
        }

        private void prompt(int exit) {
            print((loaded ? "\033]133;D;" + exit + "\007\033]133;A\007" : "") + "~ $ ");
        }

        @Override public void write(byte[] data, int offset, int count) {
            String typed = new String(data, offset, count, StandardCharsets.UTF_8);
            if (typed.equals("\033[A")) typed = "rm -r old";
            for (char c : typed.toCharArray()) {
                if (startsAt != 0L) {
                    if (c == 3) waiting.setLength(0);
                    else waiting.append(c);
                    print(c == 3 ? "^C" : c == '\r' ? "\r\n" : String.valueOf(c));
                } else if (c == 3) {
                    line.setLength(0);
                    inFront = false;
                    print("^C\r\n");
                    prompt(130);
                } else if (c != '\r' && c != '\n') {
                    line.append(c);
                    print(String.valueOf(c));
                } else if (line.chars().filter(q -> q == '\'').count() % 2 == 1) {
                    line.append('\n');
                    print("\r\n> ");
                } else {
                    run(line.toString());
                    line.setLength(0);
                }
            }
        }

        private void run(String command) {
            print("\r\n" + (loaded && !silentStarts ? "\033]133;C\007" : ""));
            if (command.contains("termux-launcher.bash")) {
                loaded = true;
                print("\033[H\033[2J\033[3J");
            } else {
                ran.add(command);
                if (command.equals("exec bash")) loaded = false;
                if (command.equals("fish")) {
                    self++;
                    print("\033]133;A\007~ $ ");
                    return;
                }
                if (command.startsWith("serve")) {
                    inFront = true;
                    print("serving on 3000\r\n");
                    return;
                }
                print("ran " + command + "\r\n");
            }
            prompt(0);
        }

        @Override public void onColorsChanged() { }

        @Override public TerminalEmulator getEmulator() {
            if (emulator != null) started();
            return emulator;
        }

        @Override public synchronized boolean isRunning() {
            return !killed;
        }
    }

    private Bash bash;
    private final AssistantShells shells = new AssistantShells(new Handler(Looper.getMainLooper()));
    private final AssistantShells.Host host = new AssistantShells.Host() {
        @Override public boolean shellsReady() { return true; }

        @Nullable @Override public TerminalSession createShell() { return bash; }

        @Override public void killShell(@NonNull TerminalSession shell) { ((Bash) shell).killed = true; }

        @Nullable @Override public Integer inFront(@NonNull TerminalSession shell) {
            return ((Bash) shell).inFront ? 99 : ((Bash) shell).self;
        }

        @Override public boolean showShell(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot) { return false; }

        @Override public void hideShell(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot) { }

        @Override public boolean openInWorkspace(@NonNull TerminalSession shell) { return false; }
    };

    private AssistantTerminal.Result run(String command) {
        return shells.run(1, command, 300, () -> false);
    }

    private void open(boolean ownMarks) {
        open(ownMarks, 0L);
    }

    private void open(boolean ownMarks, long startMs) {
        bash = new Bash(ownMarks, startMs);
        shells.attach(host);
    }

    @Test
    public void aCommandLeftOpenRunsNeitherAloneNorInsideTheNext() {
        open(false);
        assertEquals("ran ls", run("ls").output);
        AssistantTerminal.Result open = shells.run(1, "git commit -m 'don't'", 5_000, () -> false);
        assertEquals(AssistantShells.UNFINISHED, open.problem);
        AssistantTerminal.Result next = run("pwd");
        assertEquals("ran pwd", next.output);
        assertEquals(Integer.valueOf(0), next.exitCode);
        assertEquals(java.util.Arrays.asList("ls", "pwd"), bash.ran);
    }

    /** The user's own rc file may load the marks: the first line's end is not the first command's. */
    @Test
    public void theFirstCommandIsToldFromTheShellsOwnFirstLine() {
        open(true);
        AssistantTerminal.Result first = run("make");
        assertEquals("ran make", first.output);
        assertEquals(Integer.valueOf(0), first.exitCode);
    }

    /** With nvm or conda in it, the rc file runs for seconds, and the shell looks idle all the while. */
    @Test
    public void aSlowStartIsWaitedForNotInterrupted() {
        open(false, 2_000L);
        AssistantTerminal.Result first = run("make");
        assertEquals("ran make", first.output);
        assertEquals(Integer.valueOf(0), first.exitCode);
    }

    @Test
    public void aShellThatTookItsPlaceWithoutMarksIsNotBusyForGood() {
        open(false);
        run("ls");
        assertFalse(shells.run(1, "exec bash", 5_000, () -> false).running);
        AssistantTerminal.Result next = shells.run(1, "pwd", 5_000, () -> false);
        assertEquals("ran pwd", next.output);
        assertFalse(next.running);
    }

    /** "fish" as the last line of ~/.bashrc: the shell the user works in is not the one the terminal started. */
    @Test
    public void aShellOpenedInTheFirstOneIsNoProgramInFront() {
        open(false);
        bash.self = 7;
        assertEquals(Integer.valueOf(0), run("ls").exitCode);
        // Nor one that a command opens, whose first prompt comes with no ended command.
        assertFalse(shells.run(1, "fish", 5_000, () -> false).running);
        assertEquals("ran pwd", run("pwd").output);
        assertEquals(java.util.Arrays.asList("ls", "fish", "pwd"), bash.ran);
        assertFalse(shells.type(1, "fish\r", () -> false).running);
    }

    /** The second line's program stood in front when the first one's prompt was marked, and was taken for the shell. */
    @Test
    public void aProgramOfALineTypedAheadIsNotTheShell() {
        open(false);
        run("ls");
        assertTrue(shells.type(1, "cd site\nserve\r", () -> false).running);
        Bash first = bash;
        bash = new Bash(false, 0L);
        shells.run(2, "ls", 300, () -> false);
        assertFalse(first.killed);
        shells.interrupt(1);
        assertFalse(first.inFront);
        assertEquals("ran pwd", run("pwd").output);
        assertEquals(java.util.Arrays.asList("ls", "cd site", "serve", "pwd"), first.ran);
    }

    /** The user typed "exit" in the shell a command had opened, in the Workspace they took it to. */
    @Test
    public void aShellLeftByTheUserGivesTheFirstOneBack() {
        open(false);
        shells.run(1, "fish", 5_000, () -> false);
        assertEquals("ran ls", run("ls").output);
        bash.self = 0;
        bash.write("\r");
        assertEquals("ran pwd", run("pwd").output);
    }

    /** Taken for a line left open, it got ctrl+c in the middle. */
    @Test
    public void aProgramIsKnownToRunWhereOnlyPromptsAreMarked() {
        open(false);
        bash.silentStarts = true;
        assertTrue(shells.run(1, "serve", 3_500, () -> false).running);
        assertTrue(bash.inFront);
        assertEquals(AssistantShells.BUSY, run("ls").problem);
    }

    @Test
    public void stopReachesAProgramThatWasTypedAtThePrompt() {
        open(false);
        run("ls");
        assertTrue(shells.type(1, "serve\r", () -> false).running);
        shells.interrupt(1);
        assertFalse(bash.inFront);
        // Again after one that was stopped.
        run("serve");
        shells.interrupt(1);
        assertTrue(shells.type(1, "serve\r", () -> false).running);
        shells.interrupt(1);
        assertFalse(bash.inFront);
    }

    /** What a key brought back to the line would run joined to the next command. */
    @Test
    public void whatAKeyLeftOnTheLineIsNotRunWithTheCommand() {
        open(false);
        run("ls");
        shells.run(1, "exec bash", 5_000, () -> false);
        shells.type(1, "\033[A", () -> false);
        shells.run(1, "pwd", 5_000, () -> false);
        assertEquals(java.util.Arrays.asList("ls", "exec bash", "pwd"), bash.ran);
    }

    @Test
    public void whatTheUserLeftOnTheLineIsNotRunWithTheCommand() {
        open(false);
        run("ls");
        bash.write("rm -r ");
        assertEquals("ran pwd", run("pwd").output);
        assertEquals(java.util.Arrays.asList("ls", "pwd"), bash.ran);
    }

    @Test
    public void stopReachesACommandLeftRunningButNothingAtThePrompt() {
        open(false);
        AssistantTerminal.Result serves = run("serve");
        assertTrue(serves.running);
        assertNull(serves.exitCode);
        shells.interrupt(1);
        assertFalse(bash.inFront);
        int prompts = bash.emulator.getPromptsBegun();
        shells.interrupt(1);
        run("ls");
        shells.interrupt(1);
        assertEquals(prompts + 1, bash.emulator.getPromptsBegun());
    }
}
