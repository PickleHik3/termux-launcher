package com.termux.launcherctl;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * The installed {@code launcherctl} script itself, run by the host's {@code sh} against a small
 * fake of the launcher's local server: group help, usage errors that must never reach the
 * launcher, {@code pane current}, {@code --print-id}, the caller's directory as the default, and
 * {@code pane wait}'s arguments. Skipped where there is no {@code sh} or {@code curl}.
 */
public class LauncherCtlCliScriptTest {

    private static final String[] GROUPS = {"launch", "apps", "action", "workspace", "pane", "window", "agent", "notify", "progress",
        "clipboard", "notifications", "keyboard", "vibrate", "torch", "battery", "motion-log", "look", "config", "layout", "volume", "toast",
        "wallpaper", "x11", "linux-apps", "linux-app", "dns", "media", "root", "run", "start", "status", "read", "wait", "send", "stop",
        "show", "settings", "screenshot", "state", "home"};
    /** Those the first page names. */
    private static final String[] FIRST = {"run", "start", "status", "read", "wait", "send", "stop", "show", "launch", "notify", "apps",
        "settings", "clipboard", "battery", "volume", "torch", "screenshot"};

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private File script;
    /** What LAUNCHERCTL_CALLER is in the next run; null for unset. */
    @Nullable private String caller;
    private File home;
    private File work;
    private FakeServer server;

    @Before
    public void install() throws IOException {
        Assume.assumeTrue("needs sh", new File("/bin/sh").canExecute());
        Assume.assumeTrue("needs curl", onPath("curl"));
        script = folder.newFile("launcherctl");
        Files.write(script.toPath(), scriptText().getBytes(StandardCharsets.UTF_8));
        home = folder.newFolder("home");
        work = folder.newFolder("work");
        server = new FakeServer();
        File dir = new File(home, ".launcherctl");
        assertTrue(dir.mkdirs());
        Files.write(new File(dir, "token").toPath(), "secret".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(dir, "endpoint").toPath(),
            ("http://127.0.0.1:" + server.port() + "\n").getBytes(StandardCharsets.UTF_8));
    }

    @After
    public void stop() throws IOException {
        if (server != null) server.close();
    }

    @Test
    public void everyGroupHasHelpAndTheOverviewNamesThem() throws Exception {
        Run first = run(null, "--help");
        assertEquals(first.err, 0, first.code);
        for (String group : FIRST) assertTrue(group, first.out.contains("\n  " + group) || first.out.contains(" | " + group));
        Run overview = run(null, "--help", "all");
        assertEquals(overview.err, 0, overview.code);
        for (String group : GROUPS) {
            assertTrue(group, overview.out.contains(group));
            Run help = run(null, group, "--help");
            assertEquals(group + help.err, 0, help.code);
            assertTrue(group + ": " + help.out, help.out.startsWith("launcherctl " + group + " - "));
            Run shortHelp = run(null, group, "-h");
            assertEquals(help.out, shortHelp.out);
            Run named = run(null, "help", group);
            assertEquals(help.out, named.out);
        }
        assertTrue(server.requests.isEmpty());
    }

    @Test
    public void aGroupThatNeedsACommandExplainsItselfInsteadOfActing() throws Exception {
        for (String group : new String[]{"launch", "workspace", "root", "pane", "window", "agent", "progress", "clipboard",
                "keyboard", "torch", "wallpaper", "x11", "linux-app", "media", "config", "layout", "home"}) {
            Run bare = run(null, group);
            assertEquals(group, 2, bare.code);
            assertEquals(group, "", bare.out);
            assertTrue(group + ": " + bare.err, bare.err.startsWith("launcherctl " + group + " - "));
        }
        assertTrue(server.requests.toString(), server.requests.isEmpty());
    }

    @Test
    public void missingOrMalformedArgumentsNeverReachTheLauncher() throws Exception {
        String[][] mistakes = {
            {"pane", "get"},
            {"pane", "focus"},
            {"pane", "close", ""},
            {"pane", "close", "../x"},
            {"pane", "read", "p1", "--lines"},
            {"pane", "read", "p1", "--lines", "ten"},
            {"pane", "write"},
            {"pane", "open", "--cwd"},
            {"pane", "open", "--from"},
            {"pane", "open", "--bogus"},
            {"pane", "wait"},
            {"pane", "wait", "p1"},
            {"pane", "wait", "p1", "--match"},
            {"pane", "wait", "p1", "--match", ""},
            {"pane", "wait", "p1", "--match", "a", "--regex", "b"},
            {"pane", "wait", "p1", "--match", "a", "--timeout", "soon"},
            {"pane", "wait", "p1", "--match", "a", "--timeout", "300001"},
            {"pane", "wait", "p1", "--match", "a", "--timeout", "99999999999999999999"},
            {"pane", "wait", "p1", "--match", "a", "--lines", "-3"},
            {"pane", "wait", "--help-me"},
            {"pane", "current"},
            {"pane", "current", "x"},
            {"pane", "open", "--title", "--tag", "x"},
            {"pane", "write", "p1", "--entr", "ls"},
            {"pane", "resize", "p1"},
            {"workspace", "nonsense"},
            {"workspace", "list", "2"},
            {"workspace", "go"},
            {"workspace", "rename", "2"},
            {"progress", "nonsense"},
            {"notify"},
            {"notify", "--title"},
            {"toast"},
            {"battery", "x"},
            {"root", "nonsense"},
            {"window", "open", "--title"},
            {"window", "focus"},
            {"pane", "nonsense"},
            {"media", "nonsense"},
            {"linux-app", "nonsense"},
            {"linux-app", "open"},
            {"linux-app", "open", ""},
            {"linux-app", "open", "a", "b"},
            {"linux-apps", "--bogus"},
            {"action", "nonsense"},
            {"action", "list", "--yaml"},
            {"action", "run"},
            {"action", "run", ""},
            {"action", "run", "wall.go", "display"},
            {"dns", "nonsense"},
            {"dns", "sync", "now"},
            {"media", "gone"},
            {"media", "gone", "org.example.NotAPlayer"},
            {"media", "gone", "org.mpris.MediaPlayer2.x&y=1"},
            {"media", "seeked", "org.mpris.MediaPlayer2.kew"},
            {"media", "seeked", "org.mpris.MediaPlayer2.kew", "soon"},
            {"media", "streams"},
            {"media", "streams", "-1"},
            {"media", "player", "org.mpris.MediaPlayer2.kew/../x"},
            {"config", "get"},
            {"config", "get", ""},
            {"config", "set", "cutout.inset"},
            {"config", "set", "cutout.inset", "120", "extra"},
            {"config", "list", "--yaml"},
            {"config", "export", "extra"},
            {"config", "apply"},
            {"config", "apply", "a", "b"},
            {"config", "apply", "no-such-file.conf"},
        };
        for (String[] mistake : mistakes) {
            Run result = run(null, mistake);
            assertEquals(Arrays.toString(mistake) + result.err, 2, result.code);
            assertFalse(Arrays.toString(mistake), result.err.isEmpty());
        }
        assertTrue(server.requests.toString(), server.requests.isEmpty());
    }

    @Test
    public void dnsShowsAndSyncsThroughItsTwoRoutes() throws Exception {
        server.answer(200, "text/plain; charset=utf-8", "Following Wi-Fi (wlan0): 192.168.0.1");
        Run shown = run(null, "dns");
        assertEquals(shown.err, 0, shown.code);
        assertEquals("Following Wi-Fi (wlan0): 192.168.0.1\n", shown.out);
        assertEquals("GET /v1/dns", server.requests.poll().line);

        server.answer(200, "text/plain; charset=utf-8", "Following Wi-Fi (wlan0): 10.0.0.1");
        assertEquals(0, run(null, "dns", "sync").code);
        assertEquals("POST /v1/dns/sync", server.requests.poll().line);
    }

    @Test
    public void actionRunSendsTheIdAndItsValuesAsJson() throws Exception {
        server.answer(200, "application/json", "{\"ok\":true}");
        Run plain = run(null, "action", "run", "wall.widgets");
        assertEquals(plain.err, 0, plain.code);
        Request request = server.requests.poll();
        assertEquals("POST /v1/actions/run", request.line);
        assertEquals("{\"id\":\"wall.widgets\",\"arguments\":{}}", request.body);

        server.answer(200, "application/json", "{\"ok\":true}");
        run(null, "action", "run", "pane.rename", "name=a \"b\"=c", "x=1");
        assertEquals("{\"id\":\"pane.rename\",\"arguments\":{\"name\":\"a \\\"b\\\"=c\",\"x\":\"1\"}}",
            server.requests.poll().body);

        server.answer(403, "application/json", "{\"ok\":false,\"error\":\"needs_user\"}");
        assertEquals(1, run(null, "action", "run", "pane.close_focused").code);
    }

    @Test
    public void linuxAppsListsAndOpensByIdAndPrintsTheLaunchersLine() throws Exception {
        server.answer(200, "text/plain; charset=utf-8", "a\tA\ttermux\nb\tB\tarch");
        Run listed = run(null, "linux-apps");
        assertEquals(listed.err, 0, listed.code);
        assertEquals("a\tA\ttermux\nb\tB\tarch\n", listed.out);
        assertEquals("GET /v1/linux-apps", server.requests.poll().line);

        server.answer(200, "application/json", "{\"apps\":[]}");
        assertEquals(0, run(null, "linux-apps", "--json").code);
        assertEquals("GET /v1/linux-apps?format=json", server.requests.poll().line);

        server.answer(200, "text/plain; charset=utf-8", "opened distro:arch:firefox");
        Run opened = run(null, "linux-app", "open", "distro:arch:firefox");
        assertEquals(opened.err, 0, opened.code);
        assertEquals("opened distro:arch:firefox\n", opened.out);
        Request request = server.requests.poll();
        assertEquals("POST /v1/linux-apps/open", request.line);
        assertEquals("{\"id\":\"distro:arch:firefox\"}", request.body);

        server.answer(404, "text/plain; charset=utf-8", "linux-app: no Linux app with id nope");
        Run unknown = run(null, "linux-app", "open", "nope");
        assertEquals(1, unknown.code);
        assertEquals("linux-app: no Linux app with id nope\n", unknown.out);
    }

    @Test
    public void paneCurrentAsksForThisPaneAndExplainsWhenThereIsNone() throws Exception {
        Run outside = run(null, "pane", "current");
        assertEquals(2, outside.code);
        assertTrue(outside.err, outside.err.contains("TERMUX_LAUNCHER_PANE"));

        server.answer(200, "application/json", "{\"ok\":true,\"pane\":{\"id\":\"p7\"}}");
        Run inside = run("p7", "pane", "current");
        assertEquals(inside.err, 0, inside.code);
        assertEquals("{\"ok\":true,\"pane\":{\"id\":\"p7\"}}\n", inside.out);
        assertEquals("GET /v1/panes/p7", server.requests.poll().line);

        server.answer(200, "application/json", "{\"ok\":true}");
        assertEquals(0, run(null, "pane", "get", "abc-1").code);
        assertEquals("GET /v1/panes/abc-1", server.requests.poll().line);
    }

    @Test
    public void printIdAsksForTheIdAndPrintsExactlyThatLine() throws Exception {
        server.answer(200, "text/plain; charset=utf-8", "4f1c-77\n");
        Run opened = run(null, "pane", "open", "--print-id", "--no-focus", "--", "make", "test");
        assertEquals(opened.err, 0, opened.code);
        assertEquals("4f1c-77\n", opened.out);
        Request request = server.requests.poll();
        assertEquals("POST /v1/panes", request.line);
        assertTrue(request.body, request.body.contains("\"print\":\"id\""));
        assertTrue(request.body, request.body.contains("\"focus\":false"));
        assertTrue(request.body, request.body.contains("\"command\":[\"make\",\"test\"]"));
        // No --cwd: the directory this ran in, not the launcher's default.
        assertTrue(request.body, request.body.contains("\"cwd\":\"" + work.getCanonicalPath() + "\""));

        server.answer(200, "text/plain; charset=utf-8", "9a-2\n");
        Run window = run(null, "window", "open", "--print-id", "--cwd", "/tmp", "--", "htop");
        assertEquals(window.err, 0, window.code);
        assertEquals("9a-2\n", window.out);
        Request windowRequest = server.requests.poll();
        assertEquals("POST /v1/windows", windowRequest.line);
        assertTrue(windowRequest.body, windowRequest.body.contains("\"print\":\"id\""));
        assertTrue(windowRequest.body, windowRequest.body.contains("\"cwd\":\"/tmp\""));

        // A refusal is still the JSON answer, and exit 1.
        server.answer(409, "application/json", "{\"ok\":false,\"error\":\"pane_open_failed\"}");
        Run refused = run(null, "pane", "open", "--print-id");
        assertEquals(1, refused.code);
        assertEquals("{\"ok\":false,\"error\":\"pane_open_failed\"}\n", refused.out);
    }

    /** The launcher weighs who asks (ADR 0083); a pane that has gone is its to deal with, in one request. */
    @Test
    public void openSaysWhichPaneOrProgramAsks() throws Exception {
        server.answer(200, "text/plain; charset=utf-8", "new-1\n");
        Run opened = run("p7", "pane", "open", "--print-id");
        assertEquals(opened.err, 0, opened.code);
        String fromPane = server.requests.poll().body;
        assertTrue(fromPane, fromPane.contains("\"caller\":\"p7\""));
        assertFalse("the launcher decides whether to go there", fromPane.contains("\"focus\""));

        caller = "assistant-7";
        server.answer(200, "application/json", "{\"ok\":true}");
        run(null, "window", "open", "--workspace", "my notes", "--", "htop");
        String fromProgram = server.requests.poll().body;
        assertTrue(fromProgram, fromProgram.contains("\"caller\":\"assistant-7\""));
        assertFalse(fromProgram, fromProgram.contains("\"focus\""));
        assertTrue(fromProgram, fromProgram.contains("\"workspace\":\"my notes\""));

        server.answer(200, "application/json", "{\"ok\":true}");
        run(null, "window", "open", "--focus");
        assertTrue("asked to", server.requests.poll().body.contains("\"focus\":true"));
        caller = null;
        server.answer(200, "application/json", "{\"ok\":true}");
        assertEquals("no command: a shell", 0, run(null, "window", "open").code);
        assertFalse(server.requests.poll().body.contains("\"caller\""));
    }

    /** What a command prints of its own options must not become the pane's (and the other way round). */
    @Test
    public void whatFollowsTheCommandIsTheCommands() throws Exception {
        server.answer(200, "application/json", "{\"ok\":true}");
        run(null, "pane", "open", "--direction", "down", "--size=0.3", "htop", "-d", "5", "--title", "x");
        String body = server.requests.poll().body;
        assertTrue(body, body.contains("\"command\":[\"htop\",\"-d\",\"5\",\"--title\",\"x\"]"));
        assertTrue(body, body.contains("\"size\":\"0.3\"") || body.contains("\"size\":0.3"));
        assertFalse(body, body.contains("\"title\""));
    }

    /** What is to be typed, copied or shown arrives as it was written, dashes and all. */
    @Test
    public void aTextKeepsItsOwnDashes() throws Exception {
        String[][] calls = {
            {"df -h", "pane", "write", "p1", "--enter", "df", "-h"},
            {"git checkout -- f", "pane", "write", "p1", "git", "checkout", "--", "f"},
            {"git --help", "pane", "write", "p1", "git", "--help", "--enter"},
            {"--version -n", "pane", "write", "p1", "--", "--version", "-n"},
            {"- milk", "pane", "write", "p1", "- milk"},
            {"- milk", "clipboard", "copy", "- milk"},
            {"-rf -- x", "clipboard", "copy", "-rf", "--", "x"},
            {"-n", "clipboard", "copy", "--", "-n"},
            {"a -- b -h", "toast", "--short", "a", "--", "b", "-h"},
            {"built in -v mode", "notify", "--title", "T", "built", "in", "-v", "mode"},
            {"built", "notify", "built", "--title", "T"},
            {"maps -x", "launch", "maps", "-x"},
        };
        for (String[] call : calls) {
            server.answer(200, "application/json", "{\"ok\":true}");
            Run run = run(null, Arrays.copyOfRange(call, 1, call.length));
            assertEquals(Arrays.toString(call) + run.err, 0, run.code);
            Request request = server.requests.poll();
            assertNotNull(Arrays.toString(call), request);
            assertTrue(Arrays.toString(call) + " " + request.body, request.body.contains("\"" + call[0] + "\""));
            assertEquals(Arrays.toString(call), Arrays.asList(call).contains("--enter"), request.body.contains("\"enter\":true"));
            assertEquals(Arrays.toString(call), Arrays.asList(call).contains("--title"), request.body.contains("\"title\":\"T\""));
        }
    }

    @Test
    public void workspacesAndAppsPrintLinesAndGoByName() throws Exception {
        server.answer(200, "text/plain; charset=utf-8", "1\tnotes\t1\t2\tcurrent\n");
        Run listed = run(null, "workspace", "list");
        assertEquals(listed.err, 0, listed.code);
        assertEquals("1\tnotes\t1\t2\tcurrent\n", listed.out);
        assertEquals("GET /v1/workspaces?format=text", server.requests.poll().line);

        server.answer(200, "application/json", "{\"ok\":true}");
        run(null, "workspace", "go", "my notes");
        assertEquals("POST /v1/workspaces/my notes/focus", decoded(server.requests.poll().line));

        server.answer(200, "application/json", "{\"ok\":true}");
        run(null, "workspace", "rename", "2", "");
        Request rename = server.requests.poll();
        assertEquals("POST /v1/workspaces/2/name", decoded(rename.line));
        assertEquals("{\"name\":\"\"}", rename.body);

        server.answer(200, "text/plain; charset=utf-8", "YouTube\tcom.google.android.youtube\n");
        Run apps = run(null, "apps", "you", "tube");
        assertEquals(apps.err, 0, apps.code);
        assertEquals("YouTube\tcom.google.android.youtube\n", apps.out);
        String asked = server.requests.poll().line;
        assertTrue(asked, asked.startsWith("GET /v1/apps?") && asked.contains("format=text") && decoded(asked).contains("query=you tube"));
    }

    @Test
    public void paneReadPrintsJustTheTextWhenAsked() throws Exception {
        server.answer(200, "text/plain; charset=utf-8", "ok\n12 passed\n");
        Run read = run(null, "pane", "read", "12", "--lines", "5", "--text");
        assertEquals(read.err, 0, read.code);
        assertEquals("ok\n12 passed\n", read.out);
        String asked = server.requests.poll().line;
        assertTrue(asked, asked.startsWith("GET /v1/panes/12/text?") && asked.contains("lines=5") && asked.contains("format=text"));
    }

    @Test
    public void paneWaitSendsOneRequestWithTheMatchAndTimeout() throws Exception {
        server.answer(200, "application/json", "{\"ok\":true,\"matched\":true,\"text\":\"done\"}");
        Run matched = run(null, "pane", "wait", "p1", "--regex", "do\"ne$", "--timeout", "0120000",
            "--lines", "200");
        assertEquals(matched.err, 0, matched.code);
        Request request = server.requests.poll();
        assertEquals("POST /v1/panes/p1/wait", request.line);
        assertTrue(request.body, request.body.contains("\"regex\":\"do\\\"ne$\""));
        assertTrue(request.body, request.body.contains("\"timeout_ms\":120000"));
        assertTrue(request.body, request.body.contains("\"lines\":\"200\""));

        server.answer(408, "application/json", "{\"ok\":false,\"error\":\"timeout\"}");
        Run timedOut = run(null, "pane", "wait", "p1", "--match", "done");
        assertEquals(1, timedOut.code);
        assertTrue(server.requests.poll().body.contains("\"timeout_ms\":" + PaneWait.DEFAULT_TIMEOUT_MS));
    }

    @Test
    public void configGetSetAndListEachSendOneRequest() throws Exception {
        server.answer(200, "application/json", "{\"ok\":true,\"id\":\"cutout.inset\",\"value\":\"100\"}");
        Run got = run(null, "config", "get", "cutout.inset");
        assertEquals(got.err, 0, got.code);
        Request get = server.requests.poll();
        assertEquals("POST /v1/config", get.line);
        assertEquals("{\"op\":\"get\",\"id\":\"cutout.inset\"}", get.body);

        server.answer(200, "application/json", "{\"ok\":true}");
        assertEquals(0, run(null, "config", "set", "terminal.contrast", "har\"der").code);
        assertEquals("{\"op\":\"set\",\"id\":\"terminal.contrast\",\"value\":\"har\\\"der\"}",
            server.requests.poll().body);

        server.answer(200, "text/plain; charset=utf-8", "cutout.inset = 100");
        Run listed = run(null, "config", "list");
        assertEquals(listed.err, 0, listed.code);
        assertEquals("cutout.inset = 100\n", listed.out);
        assertEquals("{\"op\":\"list\",\"format\":\"text\"}", server.requests.poll().body);

        server.answer(200, "application/json", "{\"ok\":true,\"settings\":[]}");
        assertEquals(0, run(null, "config", "list", "--json").code);
        assertEquals("{\"op\":\"list\"}", server.requests.poll().body);
    }

    @Test
    public void aCommandRunInANamedTerminalGivesItsOutputItsCodeAndHowItEnded() throws Exception {
        server.answer(200, "text/plain; charset=utf-8", "one\n\ntwo\n2 exit 2 after 14 s\n");
        Run result = run("p7", "run", "tests", "--timeout", "5m", "--", "make", "a b", "--json");
        assertEquals("one\n\ntwo\n", result.out);
        assertEquals("exit 2 after 14 s\n", result.err);
        assertEquals(2, result.code);
        Request sent = server.requests.poll();
        assertEquals("POST /v1/terminals/tests/run", decoded(sent.line));
        assertEquals("{\"timeout_ms\":300000,\"cwd\":\"" + work.getCanonicalPath() + "\",\"command\":[\"make\",\"a b\",\"--json\"],"
            + "\"caller\":\"p7\",\"format\":\"text\"}", sent.body);

        // Nothing printed: the one line is how it ended.
        server.answer(200, "text/plain; charset=utf-8", "0 exit 0 after 0.2 s\n");
        Run quiet = run(null, "start", "web", "--cwd=/", "--", "true && true");
        assertEquals("", quiet.out);
        assertEquals("exit 0 after 0.2 s\n", quiet.err);
        assertEquals(0, quiet.code);
        assertEquals("{\"cwd\":\"/\",\"command\":[\"true && true\"],\"format\":\"text\"}", server.requests.poll().body);
    }

    @Test
    public void anAgentIsStartedWithWordsAndNotWithACommand() throws Exception {
        server.answer(200, "text/plain; charset=utf-8", "0 tests (Codex) is at work: launcherctl wait tests waits for it\n");
        Run result = run("p7", "start", "tests", "--agent", "codex", "--model=gpt x", "--cwd", "/", "--", "Don't \"stop\",\nfix $it", "--now");
        assertEquals(0, result.code);
        assertEquals("tests (Codex) is at work: launcherctl wait tests waits for it\n", result.err);
        Request sent = server.requests.poll();
        assertEquals("POST /v1/terminals/tests/start", decoded(sent.line));
        assertEquals("{\"agent\":\"codex\",\"model\":\"gpt x\",\"cwd\":\"/\",\"command\":[\"Don't \\\"stop\\\",\\nfix $it\",\"--now\"],"
            + "\"caller\":\"p7\",\"format\":\"text\"}", sent.body);
        for (String[] mistake : new String[][] {{"start", "tests", "--agent", "codex"}, {"start", "tests", "--agent"}, {"start", "tests", "--agent", "codex", "--", ""},
                {"start", "tests", "--model", "x", "--", "make"}, {"run", "tests", "--agent", "codex", "--", "fix it"}}) {
            Run wrong = run(null, mistake);
            assertEquals(Arrays.toString(mistake) + wrong.err, 125, wrong.code);
        }
        assertTrue(server.requests.toString(), server.requests.isEmpty());
    }

    @Test
    public void whatLauncherctlCouldNotDoIsToldApartFromWhatTheCommandDid() throws Exception {
        String[][] mistakes = {{"run"}, {"run", "tests"}, {"run", "make", "test"}, {"run", "tests", "--"}, {"run", "--", "make"},
            {"run", "tests", "--bogus", "--", "make"}, {"run", "tests", "--timeout", "120000", "--", "make"},
            {"run", "tests", "--timeout", "soon", "--", "make"}, {"run", "tests", "--cwd", "/no/such/folder", "--", "make"},
            {"start", "web", "--timeout", "5", "--", "make"}, {"wait"}, {"wait", "web", "ready"}, {"wait", "web", "--timeout", "11m"}};
        for (String[] mistake : mistakes) {
            Run result = run(null, mistake);
            assertEquals(Arrays.toString(mistake) + result.err, 125, result.code);
            assertTrue(Arrays.toString(mistake) + result.err, result.err.contains("launcherctl"));
        }
        for (String[] mistake : new String[][] {{"read"}, {"send", "web"}, {"send", "web", "y", "--key", "enter"}, {"stop", "a", "b"},
                {"show"}, {"status", "web"}, {"read", "web", "--lines", "few"}, {"settings", "find"}, {"settings", "drop", "x"}}) {
            Run result = run(null, mistake);
            assertEquals(Arrays.toString(mistake) + result.err, 2, result.code);
        }
        assertTrue(server.requests.toString(), server.requests.isEmpty());

        server.answer(200, "text/plain; charset=utf-8", "125 web is busy\n");
        Run busy = run(null, "run", "web", "--", "ls");
        assertEquals(125, busy.code);
        assertEquals("web is busy\n", busy.err);
        server.answer(200, "text/plain; charset=utf-8", "125 You have no terminal called web\n");
        assertEquals(1, run(null, "read", "web").code);
        server.answer(403, "application/json", "{\"message\":\"It is \\\"off\\\"\",\"code\":\"x\"}");
        assertEquals("launcherctl: It is \"off\"\n", run(null, "run", "web", "--", "ls").err);
        server.answer(403, "application/json", "{\"ok\":false,\"error\":\"disabled\"}");
        Run off = run(null, "run", "web", "--", "ls");
        assertEquals(125, off.code);
        assertEquals("", off.out);
        assertTrue(off.err, off.err.contains("disabled"));
        server.close();
        assertEquals(125, run(null, "run", "web", "--", "ls").code);
    }

    @Test
    public void theOtherVerbsSendTheNameAndWhatWasSaid() throws Exception {
        caller = "assistant-4";
        String[][] said = {
            {"send web - yes please", "send", "{\"text\":\"- yes please\",", },
            {"send web --key ctrl+c", "send", "{\"key\":\"ctrl+c\","},
            {"read web --lines 200", "read", "{\"lines\":\"200\","},
            {"wait web --for ready", "wait", "{\"for\":\"ready\",\"timeout_ms\":60000,"},
            {"stop web", "stop", "{"},
            {"show web", "show", "{"},
        };
        for (String[] each : said) {
            server.answer(200, "text/plain; charset=utf-8", "0 fine\n");
            Run result = run(null, each[0].split(" "));
            assertEquals(each[0] + result.err, 0, result.code);
            Request sent = server.requests.poll();
            assertEquals("POST /v1/terminals/web/" + each[1], decoded(sent.line));
            assertEquals(each[2] + "\"caller\":\"assistant-4\",\"format\":\"text\"}", sent.body);
        }
        server.answer(200, "text/plain; charset=utf-8", "In front: Home 1\nweb  running 12 min  npm run dev\n0 \n");
        Run status = run(null, "status");
        assertEquals("In front: Home 1\nweb  running 12 min  npm run dev\n", status.out);
        assertEquals("GET /v1/terminals?caller=assistant-4&format=text", decoded(server.requests.poll().line));

        server.answer(200, "text/plain; charset=utf-8", "theme.mode | Theme");
        assertEquals("theme.mode | Theme\n", run(null, "settings", "find", "dark", "theme").out);
        assertEquals("{\"op\":\"find\",\"query\":\"dark theme\"}", server.requests.poll().body);
        server.answer(200, "application/json", "{\"ok\":true}");
        assertEquals(0, run(null, "settings", "set", "theme.mode", "dark").code);
        assertEquals("{\"op\":\"set\",\"id\":\"theme.mode\",\"value\":\"dark\"}", server.requests.poll().body);
        server.answer(400, "application/json", "{\"ok\":false,\"code\":\"invalid_value\",\"message\":\"theme.mode is one of system, light\",\"allowed\":\"system, light\"}");
        Run refused = run(null, "settings", "set", "theme.mode", "blue");
        assertEquals("said in words, on stderr", "launcherctl: theme.mode is one of system, light\n", refused.err);
        assertEquals("1 ", refused.code + " " + refused.out);
        assertEquals(2, run(null, "settings", "set", "theme.mode").code);
    }

    @Test
    public void aStepOnAWebPageIsSentAsTheAssistantsOwnToolHasIt() throws Exception {
        caller = "assistant-4";
        Files.write(new File(work, "page.html").toPath(), new byte[0]);
        String[][] said = {
            {"open example.com", "\"action\":\"open\",\"url\":\"example.com\",\"mine\":false"},
            {"open https://a.example/?b=c --mine", "\"action\":\"open\",\"url\":\"https://a.example/?b=c\",\"mine\":true"},
            {"open page.html", "\"action\":\"open\",\"url\":\"" + work.getCanonicalPath() + "/page.html\",\"mine\":false"},
            {"look", "\"action\":\"look\""},
            {"look blue mug --part 2", "\"action\":\"look\",\"find\":\"blue mug\",\"part\":2"},
            {"click e12 --does buy --what the=mug", "\"element\":\"e12\",\"action\":\"click\",\"what\":\"the=mug\",\"does\":\"buy\""},
            {"type e3 -- --does it", "\"element\":\"e3\",\"action\":\"type\",\"text\":\"--does it\""},
            {"type e3 - \"milk\"", "\"element\":\"e3\",\"action\":\"type\",\"text\":\"- \\\"milk\\\"\""},
            {"choose e3 Dark red --does set", "\"element\":\"e3\",\"action\":\"choose\",\"option\":\"Dark red\",\"does\":\"set\""},
            {"enter", "\"action\":\"enter\""},
            {"scroll", "\"action\":\"scroll\",\"to\":\"down\""},
            {"back", "\"action\":\"back\""},
            {"click e4 --does nothing", "\"element\":\"e4\",\"action\":\"click\",\"does\":\"nothing\""},
            {"wait 5", "\"action\":\"wait\",\"seconds\":5"},
            {"picture", "\"action\":\"picture\""},
            {"answer yes", "\"yes\":true,\"action\":\"answer\""},
            {"answer no my name", "\"yes\":false,\"action\":\"answer\",\"text\":\"my name\""},
            {"use add {\"n\":2} --does buy", "\"action\":\"use\",\"name\":\"add\",\"args\":\"{\\\"n\\\":2}\",\"does\":\"buy\""},
            {"show Sign in, please", "\"action\":\"show\",\"why\":\"Sign in, please\""},
            {"close", "\"action\":\"close\""},
        };
        for (String[] each : said) {
            server.answer(200, "text/plain; charset=utf-8", "On the page now.\n- button [e1]\n0 \n");
            Run result = run(null, ("browser " + each[0]).split(" "));
            assertEquals(each[0] + result.err, 0, result.code);
            assertEquals("On the page now.\n- button [e1]\n", result.out);
            Request sent = server.requests.poll();
            assertEquals("POST /v1/browser", sent.line);
            assertEquals("{" + each[1] + ",\"chat\":\"proof-of-4\",\"caller\":\"assistant-4\",\"format\":\"text\"}", sent.body);
        }
        assertTrue("the launcher asks where it knows the page", server.asked.isEmpty());

        server.answer(200, "text/plain; charset=utf-8", "The person said no\n1 \n");
        Run refused = run(null, "browser", "click", "e3");
        assertEquals("1 The person said no\n", refused.code + " " + refused.out);
        server.answer(200, "text/plain; charset=utf-8", "125 Not switched on\n");
        Run off = run(null, "browser", "back");
        assertEquals("1 Not switched on\n", off.code + " " + off.err);
        server.requests.clear();
        for (String wrong : new String[] {"open", "click", "click --does buy", "click e1 --does steal", "type e1", "choose e1", "answer maybe", "scroll left", "wait long", "use", "show", "print", "back 2"}) {
            Run mistake = run(null, ("browser " + wrong).split(" "));
            assertEquals(wrong, 2, mistake.code);
            assertTrue(mistake.err, mistake.err.contains("usage: launcherctl browser "));
        }
        assertTrue(server.requests.isEmpty());
    }

    @Test
    public void aScreenshotIsPutWhereItWasAskedFor() throws Exception {
        File taken = folder.newFile("taken.png");
        Files.write(taken.toPath(), new byte[] {1, 2, 3});
        server.answer(200, "text/plain; charset=utf-8", taken.getPath() + "\n720 x 1600 pixels\n");
        Run result = run("p7", "screenshot", "workspace:2", "a b.png");
        assertEquals(result.err, 0, result.code);
        assertEquals("a b.png: 720 x 1600 pixels\n", result.out);
        Request sent = server.requests.poll();
        assertEquals("POST /v1/screenshot", sent.line);
        assertEquals("{\"place\":\"workspace:2\",\"caller\":\"p7\",\"format\":\"text\"}", sent.body);
        assertEquals(3, new File(work, "a b.png").length());
        assertFalse("the launcher's own goes", taken.exists());

        server.answer(409, "application/json", "{\"ok\":false,\"error\":\"no_picture\",\"message\":\"There is no such place now.\"}");
        Run none = run("p7", "screenshot", "b.png");
        assertEquals("1 launcherctl: There is no such place now.\n", none.code + " " + none.err);
        assertEquals("{\"caller\":\"p7\",\"format\":\"text\"}", server.requests.poll().body);
        for (String wrong : new String[] {"", "home", "home notes.txt", "home 2 a.png"}) {
            Run mistake = run("p7", ("screenshot " + wrong).trim().split(" "));
            assertEquals(wrong, 2, mistake.code);
            assertTrue(mistake.err, mistake.err.contains("usage: launcherctl screenshot "));
        }
        assertTrue(server.requests.isEmpty());
    }

    @Test
    public void homeIsSentAsItStandsInTheFile() throws Exception {
        Files.write(new File(work, "h.json").toPath(), "{\"pinned\":[\"com.a\"]}".getBytes(StandardCharsets.UTF_8));
        server.answer(200, "application/json", "{\"ok\":true,\"added\":[],\"removed\":[],\"changed\":[]}");
        Run result = run("p7", "home", "set", "h.json");
        assertEquals(result.err, 0, result.code);
        Request sent = server.requests.poll();
        assertEquals("POST /v1/home", sent.line);
        org.json.JSONObject body = new org.json.JSONObject(sent.body);
        assertEquals("set", body.getString("op"));
        assertEquals("{\"pinned\":[\"com.a\"]}", body.getJSONObject("home").toString());
        for (String read : new String[] {"get", "widgets"}) {
            server.answer(200, "application/json", "{\"ok\":true}");
            assertEquals(0, run("p7", "home", read).code);
            assertEquals(read, new org.json.JSONObject(server.requests.poll().body).getString("op"));
        }
        for (String wrong : new String[] {"set", "set none.json", "set h.json more", "put h.json"}) {
            Run mistake = run("p7", ("home " + wrong).split(" "));
            assertEquals(wrong, 2, mistake.code);
        }
        assertTrue(server.requests.isEmpty());
    }

    @Test
    public void aLayoutIsDrawnFromItsFiles() throws Exception {
        Files.write(new File(work, "rows.conf").toPath(), "bar.home.row.1 = \"a\" search\n".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(work, "home.json").toPath(), "{\"version\":1}".getBytes(StandardCharsets.UTF_8));
        File taken = folder.newFile("drawn.png");
        Files.write(taken.toPath(), new byte[] {1, 2, 3});
        server.answer(200, "text/plain; charset=utf-8", taken.getPath() + "\n720 x 1600 pixels\n");
        Run result = run("p7", "layout", "picture", "home", "rows.conf", "home.json", "out.png");
        assertEquals(result.err, 0, result.code);
        assertEquals("out.png: 720 x 1600 pixels\n", result.out);
        Request sent = server.requests.poll();
        assertEquals("POST /v1/layout", sent.line);
        org.json.JSONObject body = new org.json.JSONObject(sent.body);
        assertEquals("picture", body.getString("op"));
        assertEquals("home", body.getString("place"));
        assertEquals("bar.home.row.1 = \"a\" search", body.getJSONArray("files").getString(0).trim());
        assertEquals("{\"version\":1}", body.getJSONArray("files").getString(1));
        assertEquals(3, new File(work, "out.png").length());
        for (String wrong : new String[] {"", "home", "home rows.conf", "home none.conf out.png", "home rows.conf out.txt"}) {
            Run mistake = run("p7", ("layout picture " + wrong).trim().split(" "));
            assertEquals(wrong, 2, mistake.code);
            assertTrue(mistake.err, mistake.err.contains("usage: launcherctl layout "));
        }
        assertTrue(server.requests.isEmpty());
    }

    @Test
    public void aStateIsSavedListedAndPutBack() throws Exception {
        server.answer(200, "application/json", "{\"ok\":true}");
        assertEquals(0, run("p7", "state", "save", "before", "the \"blue\" theme").code);
        Request sent = server.requests.poll();
        assertEquals("POST /v1/state {\"name\":\"before the \\\"blue\\\" theme\"}", sent.toString());
        assertEquals("p7", sent.caller);
        caller = "assistant-4";
        server.answer(200, "application/json", "{\"ok\":true}");
        assertEquals(0, run(null, "state", "restore", "before the blue theme").code);
        sent = server.requests.poll();
        assertEquals("POST /v1/state/restore {\"state\":\"before the blue theme\"}", sent.toString());
        assertEquals("the launcher is told whose change it is", "assistant-4", sent.caller);
        caller = null;
        server.answer(200, "text/plain; charset=utf-8", "ab12\t2027-01-02 04:00\tbefore\n");
        Run list = run(null, "state", "list");
        assertEquals("0 ab12\t2027-01-02 04:00\tbefore\n", list.code + " " + list.out);
        sent = server.requests.poll();
        assertEquals("GET /v1/state", sent.line);
        assertEquals("", String.valueOf(sent.caller).replace("null", ""));
        server.answer(200, "application/json", "{\"ok\":true,\"states\":[]}");
        assertEquals("{\"ok\":true,\"states\":[]}\n", run(null, "state", "list", "--json").out);
        assertEquals("GET /v1/state?format=json", server.requests.poll().line);
        for (String wrong : new String[] {"save", "restore", "list now", "forget x"}) {
            Run mistake = run(null, ("state " + wrong).split(" "));
            assertEquals(wrong, 2, mistake.code);
            assertTrue(mistake.err, mistake.err.contains("usage: launcherctl state "));
        }
        assertTrue(server.requests.isEmpty());
    }

    @Test
    public void aChatsCommandSaysFirstWhatItIsAboutToDo() throws Exception {
        server.answer(200, "text/plain; charset=utf-8", "0 fine\n");
        run("p7", "run", "tests", "--", "rm -rf x");
        assertTrue("a program in a pane is not asked", server.asked.isEmpty());

        caller = "assistant-4";
        server.answer(200, "text/plain; charset=utf-8", "0 fine\n");
        assertEquals(0, run(null, "run", "tests", "--", "rm -rf 'a b'\nls").code);
        Request asked = server.asked.poll();
        assertEquals("POST /v1/ask?caller=assistant-4&cwd=" + work.getCanonicalPath(), decoded(asked.line));
        assertEquals("run\0tests\0--\0rm -rf 'a b'\nls\0", asked.body);
        server.requests.clear();

        // Settings from a pipe are asked about with what came, and that is what is set.
        File piped = folder.newFile("piped.conf");
        Files.write(piped.toPath(), "look = prism\nbar.home.row.1 = \"a\" search\n".getBytes(StandardCharsets.UTF_8));
        server.answer(200, "application/json", "{\"ok\":true}");
        assertEquals(0, runReading(piped, null, "config", "apply", "-").code);
        assertEquals("config\0apply\0-\0look = prism\nbar.home.row.1 = \"a\" search\0", server.asked.poll().body);
        assertEquals("look = prism\nbar.home.row.1 = \"a\" search", new org.json.JSONObject(server.requests.poll().body).getString("text").trim());
        server.answer(200, "application/json", "{\"ok\":true}");
        runReading(piped, null, "config", "apply", "--json", "-");
        assertTrue(server.asked.poll().body.endsWith("search\0"));
        server.requests.clear();

        server.answer(200, "text/plain; charset=utf-8", "In front: Home 1\n0 \n");
        assertEquals(0, run(null, "status").code);
        assertTrue("what only looks needs no asking", server.asked.isEmpty());
        server.requests.clear();

        server.mayGo = new String[] {"403", "application/json", "{\"ok\":false,\"error\":\"not_allowed\",\"message\":\"The person said no\"}"};
        Run no = run(null, "run", "tests", "--", "rm -rf x");
        assertEquals(125, no.code);
        assertEquals("launcherctl: The person said no\n", no.err);
        assertEquals(1, run(null, "notify", "hi").code);
        assertTrue("and nothing was done", server.requests.isEmpty());
    }

    @Test
    public void configExportAndApplyEachSendOneRequest() throws Exception {
        server.answer(200, "text/plain; charset=utf-8", "# header\ncutout.inset = 100");
        Run exported = run(null, "config", "export");
        assertEquals(exported.err, 0, exported.code);
        assertEquals("# header\ncutout.inset = 100\n", exported.out);
        Request export = server.requests.poll();
        assertEquals("POST /v1/config", export.line);
        assertEquals("{\"op\":\"export\"}", export.body);

        File file = new File(work, "setup.conf");
        java.nio.file.Files.write(file.toPath(),
            "# mine\ncutout.inset = \"120\"\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        server.answer(200, "application/json", "{\"ok\":true,\"lines\":1,\"changed\":1}");
        Run applied = run(null, "config", "apply", file.getAbsolutePath());
        assertEquals(applied.err, 0, applied.code);
        Request apply = server.requests.poll();
        assertEquals("POST /v1/config", apply.line);
        assertEquals("{\"op\":\"apply\",\"text\":\"# mine\\ncutout.inset = \\\"120\\\"\\n\"}", apply.body);
    }

    @Test
    public void configApplyPrintsTheBadLinesAndExitsOne() throws Exception {
        String refusal = "{\"ok\":false,\"error\":\"invalid_file\",\"message\":\"line 2: cutout.inset is 0-24\"}";
        server.answer(400, "application/json", refusal);
        File file = new File(work, "bad.conf");
        java.nio.file.Files.write(file.toPath(), "x\ncutout.inset = 400\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Run refused = run(null, "config", "apply", file.getAbsolutePath());
        assertEquals(1, refused.code);
        assertEquals(refusal + "\n", refused.out);
    }

    @Test
    public void configSetsRefusalIsPrintedWithTheRangeAndExitsOne() throws Exception {
        String refusal = "{\"ok\":false,\"error\":\"invalid_value\",\"message\":\"cutout.inset is 0-24\","
            + "\"allowed\":\"80-150\"}";
        server.answer(400, "application/json", refusal);
        Run refused = run(null, "config", "set", "cutout.inset", "400");
        assertEquals(1, refused.code);
        assertEquals(refusal + "\n", refused.out);
    }

    /** One argument to a program holds 128 KB on Linux, so a long text cannot travel as one. */
    @Test
    public void aTextLongerThanOneArgumentReachesTheLauncherWhole() throws Exception {
        StringBuilder text = new StringBuilder();
        for (int i = 0; text.length() < 300_000; i++) text.append("line ").append(i).append(" é\n");
        File input = new File(work, "long.txt");
        Files.write(input.toPath(), text.toString().getBytes(StandardCharsets.UTF_8));
        server.answer(200, "application/json", "{\"ok\":true}");
        Run result = runReading(input, null, "clipboard", "copy");
        assertEquals(result.err, 0, result.code);
        Request request = server.requests.poll();
        assertEquals("POST /v1/clipboard", request.line);
        assertEquals("{\"text\":\"" + text.toString().replace("\n", "\\n") + "\"}", request.body);
    }

    @Test
    public void agentSessionsHelpPostsNothing() throws Exception {
        Run help = run("p1", "agent", "session", "--help", "--agent", "claude", "--id", "s1");
        assertEquals(0, help.code);
        assertTrue(help.out, help.out.startsWith("launcherctl agent - "));
        assertTrue(server.requests.isEmpty());
    }

    /** A newline typed into a pane is Enter: only --enter presses that at the end. */
    @Test
    public void aLineFromStdinIsTypedWithoutItsEnd() throws Exception {
        File input = new File(work, "line.txt");
        Files.write(input.toPath(), "cd x\nmake test\n".getBytes(StandardCharsets.UTF_8));
        server.answer(200, "application/json", "{\"ok\":true}");
        Run result = runReading(input, null, "pane", "write", "p1");
        assertEquals(result.err, 0, result.code);
        assertEquals("{\"text\":\"cd x\\nmake test\"}", server.requests.poll().body);
    }

    @Test
    public void theScriptsWaitCeilingIsTheServers() throws IOException {
        String text = scriptText();
        assertTrue(text.contains("WAIT_MAX_MS=" + PaneWait.MAX_TIMEOUT_MS + "\n"));
        assertTrue(text.contains("WAIT_DEFAULT_MS=" + PaneWait.DEFAULT_TIMEOUT_MS + "\n"));
        assertTrue(text.startsWith("#!/bin/sh\n"));
    }

    /** The script as it is installed, for the host's own sh. */
    @NonNull
    private static String scriptText() throws IOException {
        File source = new File("src/main/assets/launcherctl/launcherctl.sh");
        return LauncherCtlApiServer.launcherctlCliScript(
            new String(Files.readAllBytes(source.toPath()), StandardCharsets.UTF_8), "/bin");
    }

    private Run run(@Nullable String pane, String... args) throws Exception {
        return runReading(new File("/dev/null"), pane, args);
    }

    private Run runReading(@NonNull File input, @Nullable String pane, String... args) throws Exception {
        List<String> command = new ArrayList<>();
        command.add("sh");
        command.add(script.getAbsolutePath());
        Collections.addAll(command, args);
        ProcessBuilder builder = new ProcessBuilder(command).directory(work);
        Map<String, String> env = builder.environment();
        String path = env.get("PATH");
        env.clear();
        env.put("PATH", path == null ? "/usr/bin:/bin" : path);
        env.put("HOME", home.getAbsolutePath());
        if (pane != null) env.put("TERMUX_LAUNCHER_PANE", pane);
        if (caller != null) env.put("LAUNCHERCTL_CALLER", caller);
        if (caller != null) env.put("LAUNCHERCTL_CHAT", "proof-of-4");
        builder.redirectInput(ProcessBuilder.Redirect.from(input));
        Process process = builder.start();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        Thread errReader = new Thread(() -> copy(process.getErrorStream(), err));
        errReader.start();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        copy(process.getInputStream(), out);
        assertTrue("launcherctl hung: " + Arrays.toString(args), process.waitFor(30, TimeUnit.SECONDS));
        errReader.join();
        return new Run(process.exitValue(), out.toString("UTF-8"), err.toString("UTF-8"));
    }

    private static void copy(InputStream in, ByteArrayOutputStream out) {
        byte[] buffer = new byte[4096];
        try {
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        } catch (IOException ignored) {
        }
    }

    /** A request line with its percent escapes read, as the server reads them. */
    private static String decoded(String line) throws IOException {
        return java.net.URLDecoder.decode(line, "UTF-8");
    }

    private static boolean onPath(@NonNull String program) {
        String path = System.getenv("PATH");
        if (path == null) return false;
        for (String dir : path.split(File.pathSeparator)) {
            if (new File(dir, program).canExecute()) return true;
        }
        return false;
    }

    private static final class Run {
        final int code;
        final String out;
        final String err;

        Run(int code, String out, String err) {
            this.code = code;
            this.out = out;
            this.err = err;
        }
    }

    private static final class Request {
        final String line;
        final String body;
        /** Who it says runs launcherctl. */
        final String caller;

        Request(String line, String body, String caller) {
            this.line = line;
            this.body = body;
            this.caller = caller;
        }

        @Override public String toString() {
            return line + " " + body;
        }
    }

    /**
     * Just enough HTTP/1.1 for curl: one request per connection, each answered with the next
     * queued answer (500 when none is queued), every request recorded.
     */
    private static final class FakeServer {
        final ConcurrentLinkedQueue<Request> requests = new ConcurrentLinkedQueue<>();
        /** What a chat's launcherctl said it was about to do, and the answer to that. */
        final ConcurrentLinkedQueue<Request> asked = new ConcurrentLinkedQueue<>();
        volatile String[] mayGo = {"200", "application/json", "{\"ok\":true}"};
        private final ConcurrentLinkedQueue<String[]> answers = new ConcurrentLinkedQueue<>();
        private final ServerSocket socket;
        private final Thread thread;

        FakeServer() throws IOException {
            socket = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
            thread = new Thread(this::serve, "fake-launcherctl-server");
            thread.setDaemon(true);
            thread.start();
        }

        int port() {
            return socket.getLocalPort();
        }

        void answer(int status, String contentType, String body) {
            answers.add(new String[]{String.valueOf(status), contentType, body});
        }

        void close() throws IOException {
            socket.close();
        }

        private void serve() {
            while (!socket.isClosed()) {
                try (Socket client = socket.accept()) {
                    InputStream in = client.getInputStream();
                    String requestLine = readLine(in);
                    int length = 0;
                    String from = null;
                    for (String header; !(header = readLine(in)).isEmpty(); ) {
                        if (header.toLowerCase(Locale.ROOT).startsWith("content-length:")) {
                            length = Integer.parseInt(header.substring(15).trim());
                        } else if (header.toLowerCase(Locale.ROOT).startsWith("x-launcherctl-caller:")) {
                            from = header.substring(21).trim();
                        }
                    }
                    byte[] body = new byte[length];
                    for (int read = 0; read < length; ) {
                        int n = in.read(body, read, length - read);
                        if (n < 0) break;
                        read += n;
                    }
                    String[] parts = requestLine.split(" ");
                    Request request = new Request(parts[0] + " " + parts[1], new String(body, StandardCharsets.UTF_8), from);
                    boolean ask = parts[1].startsWith("/v1/ask");
                    (ask ? asked : requests).add(request);
                    String[] answer = ask ? mayGo : answers.poll();
                    if (answer == null) answer = new String[]{"500", "application/json", "{\"ok\":false}"};
                    byte[] payload = answer[2].getBytes(StandardCharsets.UTF_8);
                    OutputStream out = client.getOutputStream();
                    out.write(("HTTP/1.1 " + answer[0] + " X\r\nContent-Type: " + answer[1]
                        + "\r\nContent-Length: " + payload.length + "\r\nConnection: close\r\n\r\n")
                        .getBytes(StandardCharsets.UTF_8));
                    out.write(payload);
                    out.flush();
                } catch (IOException | RuntimeException e) {
                    if (socket.isClosed()) return;
                }
            }
        }

        private static String readLine(InputStream in) throws IOException {
            ByteArrayOutputStream line = new ByteArrayOutputStream();
            for (int c; (c = in.read()) >= 0 && c != '\n'; ) {
                if (c != '\r') line.write(c);
            }
            return line.toString("UTF-8");
        }
    }
}
