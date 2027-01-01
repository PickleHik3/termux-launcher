package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.link.AgentCall;
import com.termux.app.assistant.link.AgentEnd;
import com.termux.app.assistant.link.AgentHost;
import com.termux.app.assistant.link.AgentLink;
import com.termux.app.assistant.link.CodingAgent;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;

/**
 * An agent that will not open the conversation, as Codex 0.180.0 and OpenCode 2.7.0 do for one they do not know: they say so and
 * run on. Every message is told of it; none waits for an answer that cannot come. (Claude Code and pi end themselves then.)
 */
public class RefusedConversationTest {
    private static final CodingAgent[] RUN_ON = {CodingAgent.CODEX, CodingAgent.OPENCODE};
    private static final String WHY = "no rollout found";

    @Rule public final TemporaryFolder own = new TemporaryFolder();
    private final ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor();
    private final List<Refuses> started = new CopyOnWriteArrayList<>();
    private AgentLinks links;
    /** Whether the programs to come take the greeting. */
    private boolean greets = true;

    @Before
    public void setUp() {
        links = new AgentLinks(new AgentLinks.Programs() {
            @NonNull @Override public File find(@NonNull CodingAgent agent) {
                return new File("/bin/" + agent.program);
            }

            @NonNull @Override public AgentLink.Starter starter(long chatId) {
                return (argv, folder, more) -> {
                    if (argv.contains("--version")) return new ProcessBuilder("echo", "2.7.0").start();
                    started.add(new Refuses(greets));
                    return started.get(started.size() - 1);
                };
            }

            @Override public void end(@NonNull Process process) {
                process.destroy();
            }
        }, own.getRoot(), clock);
    }

    @After
    public void tearDown() {
        clock.shutdownNow();
    }

    @Test(timeout = 60_000)
    public void everyMessageIsToldThatTheConversationWasRefused() throws Exception {
        for (CodingAgent agent : RUN_ON) {
            started.clear();
            for (int message = 1; message <= 3; message++) {
                isToldWhy(agent, turn(agent, stop -> { }, () -> last().refuse()));
                assertEquals(agent + " is asked anew", message, started.size());
                assertTrue(agent + " does not stay", last().ended);
            }
            links.close(1L);
        }
    }

    /** The refusal is there before the message is asked, when nobody listens yet. */
    @Test(timeout = 60_000)
    public void soIsOneThatComesAfterTheRefusal() throws Exception {
        for (CodingAgent agent : RUN_ON) {
            started.clear();
            isToldWhy(agent, turn(agent, stop -> last().refuseAndWait(), () -> { }));
            assertTrue(agent + " does not stay", last().ended);
            links.close(1L);
        }
    }

    /** One that refuses the greeting refuses what follows too, for want of it: the first says why. */
    @Test(timeout = 60_000)
    public void theFirstRefusalSaysWhy() throws Exception {
        greets = false;
        for (CodingAgent agent : RUN_ON) {
            started.clear();
            isToldWhy(agent, turn(agent, stop -> last().refuseAndWait(), () -> { }), "too old");
            links.close(1L);
        }
    }

    /** Stopped before it was asked, a message leaves the program as it is; the refusal comes then. */
    @Test(timeout = 60_000)
    public void soIsOneAfterAMessageThatWasStopped() throws Exception {
        for (CodingAgent agent : RUN_ON) {
            started.clear();
            assertEquals(AgentEnd.How.STOPPED, turn(agent, Runnable::run, () -> { }).how);
            assertFalse(last().ended);
            last().refuseAndWait();
            isToldWhy(agent, turn(agent, stop -> { }, () -> { }));
            assertTrue(agent + " does not stay", last().ended);
            links.close(1L);
        }
    }

    private static void isToldWhy(CodingAgent agent, AgentEnd end) {
        isToldWhy(agent, end, WHY);
    }

    private static void isToldWhy(CodingAgent agent, AgentEnd end, String why) {
        assertEquals(agent + "", AgentEnd.How.FAILED, end.how);
        assertEquals(agent + "", why, end.why);
    }

    private Refuses last() {
        return started.get(started.size() - 1);
    }

    /** A message to {@code agent}. {@code listens} runs while it is waited for, after it was asked. */
    private AgentEnd turn(CodingAgent agent, Consumer<Runnable> stops, Runnable listens) throws IOException {
        return links.turn(new StartedAgent(1L, agent, "one", null, null, "gone", 0L), own.getRoot(), "Hello", new AgentHost() {
            @Override public void session(@NonNull String id) {
            }

            @Override public void says(@NonNull String words) {
            }

            @Override public void thinks(@NonNull String words) {
            }

            @Override public void begins(@NonNull String id, @NonNull AgentCall call) {
            }

            @Nullable @Override public String refuses(@NonNull String id, @NonNull AgentCall call) {
                return null;
            }

            @Override public void ends(@NonNull String id, @NonNull String printed, @Nullable Integer exit, boolean failed) {
            }

            @NonNull @Override public List<String> heard() {
                listens.run();
                return Collections.emptyList();
            }
        }, stops);
    }

    /** Says no to the conversation, once it is let, and runs on. */
    private static final class Refuses extends Process {
        private static final int CONVERSATION = 2;

        /** Whether it says yes to the greeting. */
        private final boolean greets;
        private final CountDownLatch asked = new CountDownLatch(1), read = new CountDownLatch(1);
        private final ByteArrayOutputStream line = new ByteArrayOutputStream();
        private byte[] says = new byte[0];
        private boolean refused;
        volatile boolean ended;

        Refuses(boolean greets) {
            this.greets = greets;
        }

        private final OutputStream hears = new OutputStream() {
            @Override public void write(int b) throws IOException {
                if (ended) throw new IOException("Broken pipe");
                if (b != '\n') {
                    line.write(b);
                    return;
                }
                try {
                    int id = new JSONObject(new String(line.toByteArray(), StandardCharsets.UTF_8)).optInt("id");
                    if (id == CONVERSATION) asked.countDown();
                    else if (id > 0) say("{\"id\":" + id + (greets ? ",\"result\":{}}" : ",\"error\":{\"code\":-32600,\"message\":\"too old\"}}"));
                } catch (JSONException e) {
                    throw new IOException(e);
                }
                line.reset();
            }
        };

        private final InputStream out = new InputStream() {
            @Override public int read() {
                throw new UnsupportedOperationException();
            }

            @Override public int read(@NonNull byte[] to, int at, int most) {
                synchronized (Refuses.this) {
                    // Who asks for more has taken in all there was.
                    if (says.length == 0 && refused) read.countDown();
                    try {
                        while (says.length == 0 && !ended) Refuses.this.wait();
                    } catch (InterruptedException e) {
                        return -1;
                    }
                    if (says.length == 0) return -1;
                    int some = Math.min(most, says.length);
                    System.arraycopy(says, 0, to, at, some);
                    says = java.util.Arrays.copyOfRange(says, some, says.length);
                    return some;
                }
            }
        };

        private synchronized void say(String words) {
            byte[] more = (words + "\n").getBytes(StandardCharsets.UTF_8);
            byte[] all = java.util.Arrays.copyOf(says, says.length + more.length);
            System.arraycopy(more, 0, all, says.length, more.length);
            says = all;
            notifyAll();
        }

        synchronized void refuse() {
            if (refused || asked.getCount() > 0L) return;
            refused = true;
            say("{\"id\":" + CONVERSATION + ",\"error\":{\"code\":-32600,\"message\":\"" + WHY + "\"}}");
        }

        /** Until the launcher has read it. */
        void refuseAndWait() {
            try {
                asked.await();
                refuse();
                read.await();
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        }

        @Override public OutputStream getOutputStream() {
            return hears;
        }

        @Override public InputStream getInputStream() {
            return out;
        }

        @Override public InputStream getErrorStream() {
            return new ByteArrayInputStream(new byte[0]);
        }

        @Override public int waitFor() {
            return 0;
        }

        @Override public int exitValue() {
            if (!ended) throw new IllegalThreadStateException();
            return 0;
        }

        @Override public synchronized void destroy() {
            ended = true;
            notifyAll();
        }
    }
}
