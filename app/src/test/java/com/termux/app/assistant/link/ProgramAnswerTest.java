package com.termux.app.assistant.link;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** With real programs, as the pipes of one that ended are what this is about. */
public class ProgramAnswerTest {
    private static final List<String> NOTHING = Collections.emptyList();
    /** Ends while it is listened to, and leaves a program running that holds its output open; which one it writes to a file. */
    private static final String LEAVES = "echo one; sleep 20 & echo $! > '%s'; sleep .5";

    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private int kills;

    @After
    public void endWhatIsLeft() throws Exception {
        if (leftFile().isFile()) kill("-9");
    }

    private File leftFile() {
        return new File(folder.getRoot(), "left");
    }

    /** Whether the program that was left running took the signal: it is there. */
    private boolean kill(String signal) throws Exception {
        String pid = new String(Files.readAllBytes(leftFile().toPath()), StandardCharsets.UTF_8).trim();
        return new ProcessBuilder("sh", "-c", "kill " + signal + " " + pid + " 2>/dev/null").start().waitFor() == 0;
    }

    private static Process runs(String script) throws IOException {
        return new ProcessBuilder("sh", "-c", script).start();
    }

    /** Ends {@code process} and what it started, as the phone's own does with the group. */
    private void kill(Process process) {
        kills++;
        process.destroy();
        try {
            if (leftFile().isFile()) kill("-15");
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    @Test
    public void allItSaidIsTheAnswerOfOneThatEnds() throws Exception {
        assertEquals(Arrays.asList("one", "two"), ProgramAnswer.of(runs("echo one; echo two"), NOTHING, line -> false, 5000L, this::kill));
    }

    @Test
    public void oneThatTalksOnIsHeardUntilItsAnswer() throws Exception {
        Process talks = runs("read a; echo \"hello $a\"; echo answer; sleep 20");
        assertEquals(Arrays.asList("hello you", "answer"),
            ProgramAnswer.of(talks, Collections.singletonList("you"), line -> line.equals("answer"), 5000L, this::kill));
        assertTrue("and then ended", talks.waitFor(3, TimeUnit.SECONDS));
    }

    @Test
    public void oneThatFailsOrSaysNothingInTimeHasNone() throws Exception {
        Process fails = runs("echo one; exit 3");
        assertThrows(IOException.class, () -> ProgramAnswer.of(fails, NOTHING, line -> false, 5000L, this::kill));
        Process waits = runs("sleep 20");
        assertThrows(IOException.class, () -> ProgramAnswer.of(waits, NOTHING, line -> false, 300L, this::kill));
        assertTrue("and then ended", waits.waitFor(3, TimeUnit.SECONDS));
    }

    /** What it started holds its output open: that is not waited for, and it ends with it. */
    @Test(timeout = 10_000L)
    public void whatAnEndedOneLeftRunningHoldsNothingUp() throws Exception {
        Process leaves = runs(String.format(LEAVES, leftFile()));
        assertEquals(Collections.singletonList("one"), ProgramAnswer.of(leaves, NOTHING, line -> false, 60_000L, this::kill));
        assertTrue(kills > 0);
        for (int i = 0; i < 100 && kill("-0"); i++) Thread.sleep(20L);
        assertFalse("it ended too", kill("-0"));
    }

    /** Also where that does not end when it is told to. */
    @Test(timeout = 15_000L)
    public void norOneThatCannotBeEnded() throws Exception {
        Process leaves = runs(String.format(LEAVES, leftFile()));
        assertEquals(Collections.singletonList("one"), ProgramAnswer.of(leaves, NOTHING, line -> false, 60_000L, process -> kills++));
        assertTrue("it is still there", kill("-0"));
    }

    /** What it left may talk on and on. */
    @Test(timeout = 10_000L)
    public void norOneThatGoesOnTalking() throws Exception {
        Process leaves = runs("echo one; (while :; do echo noise; sleep .02; done) & echo $! > '" + leftFile() + "'; sleep .3");
        assertEquals("one", ProgramAnswer.of(leaves, NOTHING, line -> false, 60_000L, process -> kills++).get(0));
        assertTrue("it is still there", kill("-0"));
    }

    /** The last words of one that ended are on their way for a moment, and ending it closes its output: that comes after them. */
    @Test(timeout = 10_000L)
    public void theLastWordsOfAnEndedOneAreHeard() throws Exception {
        PipedOutputStream says = new PipedOutputStream();
        PipedInputStream out = new PipedInputStream(says);
        Process ended = new Process() {
            @Override public OutputStream getOutputStream() { return new ByteArrayOutputStream(); }
            @Override public InputStream getInputStream() { return out; }
            @Override public InputStream getErrorStream() { return new ByteArrayInputStream(new byte[0]); }
            @Override public int waitFor() { return 0; }
            @Override public int exitValue() { return 0; }
            @Override public void destroy() { }
        };
        Thread late = new Thread(() -> {
            try {
                Thread.sleep(200L);
                says.write("late\n".getBytes(StandardCharsets.UTF_8));
                says.flush();
            } catch (IOException | InterruptedException e) {
                // It was closed before: nothing is heard.
            }
        });
        late.start();
        assertEquals(Collections.singletonList("late"), ProgramAnswer.of(ended, NOTHING, line -> false, 60_000L, process -> {
            try {
                out.close();
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        }));
    }
}
