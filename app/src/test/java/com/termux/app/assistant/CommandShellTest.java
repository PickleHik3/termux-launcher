package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.Risk;
import com.termux.terminal.TerminalSession;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Collections;

/** One shell and what is typed at it, with no chat and no activity behind it. */
@RunWith(RobolectricTestRunner.class)
public class CommandShellTest {

    private final MainCalls main = new MainCalls(new Handler(Looper.getMainLooper()));
    private final CommandShell.Foreground foreground = new CommandShell.Foreground() {
        @Nullable @Override public Integer inFront(@NonNull TerminalSession shell) {
            return ((PretendBash) shell).inFront ? 99 : ((PretendBash) shell).self;
        }

        @Nullable @Override public String shellAt(int pid) { return pid == 99 ? null : "bash"; }
    };
    private boolean cancelled;
    @Nullable private Runnable meanwhile;
    private int typed;
    private Risk let = Risk.READ;
    private final CommandShell.Caller caller = new CommandShell.Caller() {
        @Override public boolean cancelled() {
            // Asked last just before a command is typed.
            if (meanwhile != null) meanwhile.run();
            return cancelled;
        }

        @Override public boolean asksUser() { return false; }

        @NonNull @Override public Risk let() { return let; }

        @Override public void typed() { typed++; }
    };

    private CommandShell started(PretendBash bash) {
        CommandShell shell = CommandShell.started(bash, foreground, main, true, false);
        assertTrue(shell.waitReady(MainCalls.now() + 5_000L, () -> false));
        return shell;
    }

    private AssistantTerminal.Result run(CommandShell shell, String line) {
        return shell.run(line, 300L, false, caller, result -> result);
    }

    @Test
    public void aCommandGivesWhatItPrintedAndItsCode() {
        PretendBash bash = new PretendBash(true, 0L);
        CommandShell shell = started(bash);
        assertFalse(shell.wasUsed());
        AssistantTerminal.Result failed = run(shell, "fail 3");
        assertNull(failed.problem);
        assertEquals(Integer.valueOf(3), failed.exitCode);
        assertEquals("ran fail 3", failed.output);
        assertEquals(1, typed);
        assertTrue(shell.wasUsed());
        assertEquals(CommandShell.Works.NOTHING, shell.works());
        assertEquals("fail 3", shell.seen().command);
    }

    @Test
    public void whatRunsKeepsTheNextCommandOutUntilItIsInterrupted() {
        PretendBash bash = new PretendBash(true, 0L);
        CommandShell shell = started(bash);
        assertTrue(run(shell, "serve").running);
        assertEquals(CommandShell.Works.COMMAND, shell.works());
        assertFalse(shell.isUnused());
        assertEquals(CommandShell.BUSY, run(shell, "ls").problem);
        shell.interrupt();
        assertNull(run(shell, "ls").problem);
        assertEquals(java.util.Arrays.asList("serve", "ls"), bash.ran);
    }

    @Test
    public void aCancelledCommandIsNotTyped() {
        PretendBash bash = new PretendBash(true, 0L);
        CommandShell shell = started(bash);
        cancelled = true;
        assertEquals(CommandShell.STOPPED, run(shell, "ls").problem);
        assertEquals(Collections.emptyList(), bash.ran);
        assertEquals(0, typed);
    }

    @Test
    public void nothingIsTypedInATerminalTheUserTookBack() {
        PretendBash bash = new PretendBash(true, 0L);
        CommandShell shell = CommandShell.ofUser(bash, foreground, main);
        assertNull(run(shell, "ls").problem);
        shell.takeBack();
        assertEquals(CommandShell.NOT_READY, run(shell, "rm -r old").problem);
        assertEquals(Collections.singletonList("ls"), bash.ran);
        assertEquals(AssistantTerminal.Result.takenBack().problem, shell.closing(20).problem);
    }

    /** Taken back while the command was being got ready: seen just before it is typed. */
    @Test
    public void nothingIsTypedInATerminalTakenBackMeanwhile() {
        PretendBash bash = new PretendBash(true, 0L);
        CommandShell shell = CommandShell.ofUser(bash, foreground, main);
        assertNull(run(shell, "ls").problem);
        meanwhile = shell::takeBack;
        assertEquals(CommandShell.NOT_READY, run(shell, "rm -r old").problem);
        assertEquals(Collections.singletonList("ls"), bash.ran);
        assertEquals(1, typed);
    }

    @Test
    public void noKeysReachWhatRunsInATerminalTheUserTookBack() {
        PretendBash bash = new PretendBash(true, 0L);
        CommandShell shell = CommandShell.ofUser(bash, foreground, main);
        assertTrue(run(shell, "serve").running);
        shell.takeBack();
        assertEquals(AssistantTerminal.Result.closed().problem, shell.type("\u0003", caller).problem);
        assertTrue(bash.inFront);
    }

    @Test
    public void whatTheUserStartsAfterACommandIsNotItsToInterrupt() {
        PretendBash bash = new PretendBash(true, 0L);
        CommandShell shell = started(bash);
        shell.giveToUser();
        assertNull(run(shell, "ls").problem);
        bash.write("serve\r");
        assertEquals(CommandShell.Works.OTHER, shell.works());
        shell.interrupt();
        assertTrue(bash.inFront);
    }

    @Test
    public void theLastCommandHoldsWhatItsCallWasLetDo() {
        CommandShell shell = started(new PretendBash(true, 0L));
        let = Risk.values()[Risk.values().length - 1];
        run(shell, "ls");
        assertEquals(let, shell.let());
        let = Risk.READ;
        shell.type("l", caller);
        assertEquals(Risk.READ, shell.let());
    }

    @Test
    public void linesStartedTogetherEachSayHowTheyWent() {
        CommandShell one = started(new PretendBash(true, 0L)), other = started(new PretendBash(true, 0L));
        CommandShell.Line ends = one.line("fail 2"), runs = other.line("serve");
        ends.start(() -> false);
        runs.start(() -> false);
        long until = MainCalls.now() + 600L;
        while (MainCalls.now() < until && MainCalls.sleep(CommandShell.LOOK_MS)) {
            ends.look();
            runs.look();
        }
        assertTrue(ends.told(false), ends.told(false).contains(": fail 2\n"));
        assertTrue(runs.told(false), runs.told(false).contains("): serve\nRunning. It shows:"));
    }
}
