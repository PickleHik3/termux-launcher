package com.termux.app.assistant.extensions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.tools.BashTool;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** The host's side of the pipe, against a process that says and takes what the test makes it. */
@RunWith(RobolectricTestRunner.class)
@Config(application = android.app.Application.class)
public class NodeExtensionHostTest {
    /** A process whose output the test writes, and which may never read what it is sent. */
    private static final class Fake extends Process implements BashTool.Starter {
        /** What it says, in pieces; an empty one ends it. Not a pipe of the JDK's, which breaks when its writer's thread ends. */
        private final java.util.concurrent.BlockingQueue<byte[]> says = new java.util.concurrent.LinkedBlockingQueue<>();
        private final InputStream out = new InputStream() {
            private byte[] piece = new byte[0];
            private int at;

            @Override public int read() {
                byte[] one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
            }

            @Override public int read(byte[] b, int off, int len) {
                try {
                    if (at == piece.length) {
                        piece = says.take();
                        at = 0;
                        if (piece.length == 0) {
                            says.add(piece);
                            return -1;
                        }
                    }
                } catch (InterruptedException e) {
                    return -1;
                }
                int n = Math.min(len, piece.length - at);
                System.arraycopy(piece, at, b, off, n);
                at += n;
                return n;
            }
        };
        final AtomicBoolean reads = new AtomicBoolean(true);
        final CountDownLatch ended = new CountDownLatch(1);
        final List<String> heard = new CopyOnWriteArrayList<>();
        private final StringBuilder line = new StringBuilder();

        void say(String text) {
            says.add((text + "\n").getBytes(StandardCharsets.UTF_8));
        }

        @NonNull @Override public Process start(@NonNull String command, @NonNull File directory) {
            say("{\"type\":\"ready\",\"protocol\":1}");
            return this;
        }

        @Override public void end(@NonNull Process process) {
            destroy();
        }

        @Override public OutputStream getOutputStream() {
            return new OutputStream() {
                @Override public void write(int b) throws IOException {
                    write(new byte[] {(byte) b}, 0, 1);
                }

                @Override public void write(byte[] b, int off, int len) throws IOException {
                    // A full pipe: the writer waits until the process is ended.
                    while (!reads.get()) {
                        try {
                            if (ended.await(10, TimeUnit.MILLISECONDS)) throw new IOException("Broken pipe");
                        } catch (InterruptedException e) {
                            throw new IOException(e);
                        }
                    }
                    for (int i = off; i < off + len; i++) {
                        if (b[i] == '\n') {
                            heard.add(line.toString());
                            line.setLength(0);
                        } else {
                            line.append((char) b[i]);
                        }
                    }
                }
            };
        }

        @Override public InputStream getInputStream() {
            return out;
        }

        @Override public InputStream getErrorStream() {
            return out;
        }

        @Override public int waitFor() throws InterruptedException {
            ended.await();
            return 0;
        }

        @Override public int exitValue() {
            if (ended.getCount() > 0) throw new IllegalThreadStateException();
            return 0;
        }

        @Override public void destroy() {
            ended.countDown();
            says.add(new byte[0]);
        }
    }

    private final List<Throwable> uncaught = new CopyOnWriteArrayList<>();
    private Thread.UncaughtExceptionHandler before;
    private Fake fake;
    private volatile ExtensionHost.Listener listener = message -> { };
    private NodeExtensionHost host;

    @Before
    public void start() throws Exception {
        before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, thrown) -> uncaught.add(thrown));
        fake = new Fake();
        host = new NodeExtensionHost(fake, "node", new File("."), message -> listener.onMessage(message), 10_000, 200, () -> false);
    }

    @After
    public void end() {
        host.close();
        fake.destroy();
        Thread.setDefaultUncaughtExceptionHandler(before);
    }

    private static void until(BooleanSupplier done) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!done.getAsBoolean() && System.nanoTime() < end) Thread.sleep(10);
    }

    private static String repeat(char c, int times) {
        char[] out = new char[times];
        java.util.Arrays.fill(out, c);
        return new String(out);
    }

    private void assertEnded() throws InterruptedException {
        until(() -> !host.alive());
        assertFalse(host.alive());
        Thread.sleep(100);
        assertTrue(uncaught.toString(), uncaught.isEmpty());
    }

    @Test
    public void aLineNestedTooDeepEndsTheHostAndNothingElse() throws Exception {
        fake.say("{\"type\":\"diagnostic\",\"message\":" + repeat('[', 1_000_000));
        assertEnded();
    }

    /** Its output stays open, as when the end has not been read yet. */
    @Test
    public void aHostWhoseProcessEndedIsNotAlive() {
        assertTrue(host.alive());
        fake.ended.countDown();
        assertFalse(host.alive());
    }

    @Test
    public void aLineOfMoreThanAFewMegabytesEndsTheHost() throws Exception {
        fake.say("{\"type\":\"diagnostic\",\"message\":\"" + repeat('x', 12 * 1024 * 1024) + "\"}");
        assertEnded();
    }

    @Test
    public void anErrorWhileALineIsTakenEndsTheHostAndNothingElse() throws Exception {
        listener = message -> {
            throw new OutOfMemoryError("too much");
        };
        fake.say("{\"type\":\"diagnostic\"}");
        assertEnded();
    }

    @Test
    public void aBracketInsideAStringIsNoNesting() throws Exception {
        List<JSONObject> got = new CopyOnWriteArrayList<>();
        listener = got::add;
        fake.say("{\"type\":\"diagnostic\",\"message\":\"\\\"" + repeat('[', 5000) + "\"}");
        until(() -> !got.isEmpty());
        assertEquals(1, got.size());
        assertTrue(host.alive());
    }

    @Test
    public void onlyTheNewestUpdateWaitsWhileACallIsAnswered() throws Exception {
        List<String> updates = new CopyOnWriteArrayList<>();
        ExtensionHost.Waiting waiting = new ExtensionHost.Waiting().limit(10_000)
            .updates(update -> updates.add(update.optString("content")))
            .answering(asked -> {
                for (int i = 0; i < 500; i++) fake.say("{\"type\":\"update\",\"id\":1,\"content\":\"" + i + "\"}");
                fake.say("{\"type\":\"response\",\"id\":1,\"result\":{}}");
                try {
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
                return new JSONObject();
            });
        new Thread(() -> {
            try {
                until(() -> !fake.heard.isEmpty());
            } catch (InterruptedException ignored) {
                return;
            }
            fake.say("{\"type\":\"call\",\"parent\":1,\"call\":1}");
        }).start();
        host.request("execute", new JSONObject(), waiting);
        assertEquals(java.util.Collections.singletonList("499"), updates);
    }

    private static JSONObject large(int chars) throws Exception {
        return new JSONObject().put("text", repeat('x', chars));
    }

    /** What the request came to; it has to come to something. */
    private String within(JSONObject params, long limitMs) throws Exception {
        String[] said = {null};
        Thread asking = new Thread(() -> {
            try {
                host.request("event", params, new ExtensionHost.Waiting().limit(limitMs));
                said[0] = "answered";
            } catch (IOException e) {
                said[0] = String.valueOf(e.getMessage());
            }
        });
        asking.setDaemon(true);
        asking.start();
        asking.join(5000);
        assertFalse("the request never ended", asking.isAlive());
        return said[0];
    }

    @Test
    public void aHostThatReadsNoMoreIsEndedOnceARequestIsGivenUp() throws Exception {
        fake.reads.set(false);
        within(large(200_000), 300);
        until(() -> !host.alive());
        assertFalse("the hung host was not ended", host.alive());
    }

    @Test
    public void aRequestThatCannotEvenBeSentKeepsItsTimeLimit() throws Exception {
        fake.reads.set(false);
        host.send(new JSONObject());
        Thread.sleep(200);
        for (int i = 0; i < 256; i++) host.send(new JSONObject());
        assertTrue(within(large(10), 300).contains("longer"));
        until(() -> !host.alive());
        assertFalse(host.alive());
    }
}
