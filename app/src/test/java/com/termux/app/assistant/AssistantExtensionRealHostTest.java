package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Application;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.app.assistant.extensions.AssistantExtensions;
import com.termux.app.assistant.extensions.NodeExtensionHosts;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/**
 * The real host in Node, started and spoken to as on the phone. Skipped where node or pi 1.12.0 is
 * missing; {@code PI_DIR} names the pi-coding-agent folder.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantExtensionRealHostTest extends ExtensionHarness {
    private static final File PI = new File(System.getenv("PI_DIR") != null ? System.getenv("PI_DIR")
        : System.getProperty("user.home") + "/.pi/agent/install/releases/1.12.0/node_modules/@earendil-works/pi-coding-agent");

    private final java.util.List<Process> started = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** No host outlives its test, however it was stuck. */
    @org.junit.After
    public void nothingIsLeftRunning() throws InterruptedException {
        extensions.close();
        for (Process process : started) assertTrue("a host is left", process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS));
    }

    @NonNull @Override protected AssistantExtensions.Hosts hosts() {
        BashTool.Starter starter = (command, directory) -> {
            ProcessBuilder builder = new ProcessBuilder("/bin/bash", "-c", command).directory(directory).redirectErrorStream(true);
            // Nothing of this machine's own pi or Assistant is read or written.
            builder.environment().put("HOME", home.getPath());
            Process process = builder.start();
            started.add(process);
            return process;
        };
        return NodeExtensionHosts.forTest(starter, homeOfHosts(), () -> new FileInputStream("src/main/assets/assistant/extension-host/host.mjs"), PI);
    }

    private File homeOfHosts() {
        return home;
    }

    private static void assumeNode() {
        boolean node = false;
        try {
            node = new ProcessBuilder("node", "-e", "const [a,b]=process.versions.node.split('.').map(Number);process.exit(a>22||(a==22&&b>=19)?0:1)")
                .start().waitFor() == 0;
        } catch (IOException ignored) {
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        assumeTrue("node 22.19 or later", node);
        assumeTrue("pi at " + PI, new File(PI, "package.json").isFile());
    }

    private void example(String name) throws Exception {
        String source = new String(java.nio.file.Files.readAllBytes(new File(PI, "examples/extensions/" + name).toPath()), "UTF-8");
        enable(name, source);
    }

    @Test
    public void piExamplesRunAsTheyAre() throws Exception {
        assumeNode();
        example("hello.ts");
        example("todo.ts");
        example("permission-gate.ts");
        replies.add(new String[] {"hello", "{\"name\":\"Ada\"}", "todo", "{\"action\":\"add\",\"text\":\"water plants\"}",
            "bash", "{\"command\":\"sudo ls\"}"});
        replies.add("Done.");
        engine.send(chat, "go");
        // todo.ts also listens for moves in the session's tree, which a chat here has none of: that is said, nothing else.
        assertEquals(1, extensions.diagnostics().size());
        assertTrue(extensions.diagnostics().get(0).message.contains("session_tree"));
        String sent = bodies.get(1).toString();
        assertTrue(sent, sent.contains("Hello, Ada!"));
        assertTrue(sent, sent.contains("Added todo #1: water plants"));
        // The gate's dialog has no page to show it: it is cancelled, and the gate blocks.
        assertTrue(sent, sent.contains("Blocked by user"));
        assertTrue(ran.isEmpty());

        // A new process: the list comes back from the chat.
        extensions.close();
        extensions = new AssistantExtensions(store, home, enabledStore, hosts(), engine.extensionsApp(), AssistantExtensions.IDLE_MS);
        engine.setExtensions(extensions);
        replies.add(new String[] {"todo", "{\"action\":\"list\"}"});
        replies.add("Listed.");
        engine.send(chat, "list");
        assertTrue(lastResult(), lastResult().contains("#1: water plants"));
    }

    @Test
    public void anExtensionThatNeverReturnsIsEndedAndTheAnswerGoesOn() throws Exception {
        assumeNode();
        enable("spin.ts", "export default function (pi) {\n"
            + "  pi.registerTool({ name: 'spin', label: 'Spin', description: 'x', parameters: { type: 'object', properties: {} },\n"
            + "    annotations: { readOnlyHint: true }, async execute() { for (;;) {} } });\n}\n");
        replies.add(new String[] {"spin", "{}"});
        replies.add("Gave up.");
        Thread stop = new Thread(() -> {
            try {
                Thread.sleep(3000);
            } catch (InterruptedException ignored) {
            }
            engine.stop(chat);
        });
        stop.start();
        long before = System.nanoTime();
        engine.send(chat, "spin");
        assertEquals(AssistantMessage.STATE_STOPPED, answer().state);
        assertTrue((System.nanoTime() - before) / 1_000_000 < 15_000);
    }
}
