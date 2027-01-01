package com.termux.app.assistant.link;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The links against what the real agents said, on tape: Claude Code 2.1.358, Codex 0.180.0, OpenCode 2.7.0 and
 * 1.19.4, and pi 1.12.0.
 * {@code scripts/agent-links/record.py} makes the tapes again for newer ones.
 */
public class AgentLinkTest {
    @Rule public final TemporaryFolder own = new TemporaryFolder();

    /** Writes down what it is told, and allows all or nothing. */
    private static class Notes implements AgentHost {
        final List<String> events = new ArrayList<>();
        final StringBuilder words = new StringBuilder();
        final boolean allows;
        final List<String> steers = new ArrayList<>(), taken = new ArrayList<>();
        String session = "";

        Notes(boolean allows) {
            this.allows = allows;
        }

        @Override public void session(@NonNull String id) {
            session = id;
        }

        @Override public void says(@NonNull String more) {
            words.append(more);
        }

        @Override public void thinks(@NonNull String words) {
        }

        @Override public void begins(@NonNull String id, @NonNull AgentCall call) {
            events.add("begins " + said(call));
        }

        @Nullable @Override public String refuses(@NonNull String id, @NonNull AgentCall call) {
            events.add("asks " + said(call));
            return allows ? null : "The user did not allow this.";
        }

        @Override public void ends(@NonNull String id, @NonNull String printed, @Nullable Integer exit, boolean failed) {
            events.add("ends" + (failed ? " failed" : "") + (exit == null ? "" : " " + exit));
        }

        @Override public void taken(@NonNull String text) {
            taken.add(text);
        }

        @NonNull @Override public List<String> heard() {
            List<String> out = new ArrayList<>(steers);
            steers.clear();
            return out;
        }

        private static String said(AgentCall call) {
            return call.tool + " " + (call.tool.equals("bash") ? call.args.optString("command")
                : call.args.optString("path") + (call.args.has("content") ? " " + call.args.optString("content").replace("\n", "|") : ""));
        }
    }

    private AgentLink link(CodingAgent agent, TapedAgent tape, @Nullable String model) throws Exception {
        return AgentLink.start(agent, new File("/bin/" + agent.program), new File("/work"), model, null, null, own.getRoot(), null, tape, Process::destroy);
    }

    /** As the tapes have it: a look, a command, a file, and the last words. */
    private void makes(CodingAgent agent, @Nullable String model, String... events) throws Exception {
        TapedAgent tape = new TapedAgent(agent.program + "-make");
        AgentLink link = link(agent, tape, model);
        Notes notes = new Notes(true);
        AgentEnd end = link.turn("MAKE the files", notes);
        assertEquals(end.why, AgentEnd.How.DONE, end.how);
        assertEquals(Arrays.asList(events), notes.events);
        assertEquals("I look first.The files are made.", notes.words.toString().replace("\n", ""));
        assertFalse("its conversation has a name to go on with", notes.session.isEmpty());
        asTaped(tape);
        link.close();
        assertTrue(tape.ended());
        assertFalse(link.alive());
    }

    private void isRefused(CodingAgent agent, @Nullable String model, String after) throws Exception {
        TapedAgent tape = new TapedAgent(agent.program + "-refused");
        Notes notes = new Notes(false);
        AgentEnd end = link(agent, tape, model).turn("DELETE it", notes);
        assertEquals(end.why, AgentEnd.How.DONE, end.how);
        assertTrue(notes.events + "", notes.events.contains("asks bash rm -rf ../other"));
        assertEquals(after, notes.words.toString().trim());
        asTaped(tape);
    }

    /** The launcher says today what it said to the real one, word for word. */
    private static void asTaped(TapedAgent tape) throws Exception {
        List<String> then = tape.shouldBeTold();
        assertEquals(then.size(), tape.told.size());
        for (int i = 0; i < then.size(); i++) assertEquals(sorted(new JSONObject(then.get(i))), sorted(new JSONObject(tape.told.get(i))));
    }

    /** Its text with the keys in order: which comes first says nothing. */
    private static String sorted(Object value) throws Exception {
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            java.util.TreeMap<String, String> out = new java.util.TreeMap<>();
            for (java.util.Iterator<String> keys = object.keys(); keys.hasNext(); ) {
                String key = keys.next();
                // A name made for the occasion.
                if (!key.equals("uuid")) out.put(key, sorted(object.get(key)));
            }
            return out.toString();
        }
        if (!(value instanceof org.json.JSONArray)) return String.valueOf(value);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < ((org.json.JSONArray) value).length(); i++) out.add(sorted(((org.json.JSONArray) value).get(i)));
        return out.toString();
    }

    @Test
    public void claudeCodeIsAskedForEachStep() throws Exception {
        makes(CodingAgent.CLAUDE, null, "begins bash ls -la", "asks bash ls -la", "ends",
            "begins bash echo hi > made.txt && rm -f gone.txt", "asks bash echo hi > made.txt && rm -f gone.txt", "ends",
            "begins write note.txt one|two|", "asks write note.txt one|two|", "ends");
        isRefused(CodingAgent.CLAUDE, null, "Deleted, or not.");
    }

    @Test
    public void codexIsAskedForEachStep() throws Exception {
        makes(CodingAgent.CODEX, null, "begins bash ls -la", "asks bash ls -la", "ends 0",
            "begins bash echo hi > made.txt && rm -f gone.txt", "asks bash echo hi > made.txt && rm -f gone.txt", "ends 0",
            "begins bash printf 'one\\ntwo\\n' > note.txt", "asks bash printf 'one\\ntwo\\n' > note.txt", "ends 0");
        isRefused(CodingAgent.CODEX, null, "Deleted, or not.");
    }

    /** A quick one gives its conversation's name before the first message goes out. It was lost then, and the chat began anew later. */
    @Test
    public void aNameGivenBeforeTheFirstMessageIsKept() throws Exception {
        TapedAgent tape = new TapedAgent("codex-make");
        AgentLink link = link(CodingAgent.CODEX, tape, null);
        Thread.sleep(300);
        Notes notes = new Notes(true);
        assertEquals(AgentEnd.How.DONE, link.turn("MAKE the files", notes).how);
        assertFalse(notes.session.isEmpty());
        link.close();
    }

    /** Keys for a program that runs come with that program's command: allowing it again would allow whatever they say. */
    @Test
    public void codexTypesNothingIntoWhatRuns() throws Exception {
        CodexWire wire = new CodexWire(new AgentWire.Start(new File("/work"), null, null, null, 0, null));
        List<JSONObject> told = new ArrayList<>();
        wire.out = told::add;
        Notes notes = new Notes(true);
        wire.read(new JSONObject("{\"method\":\"item/started\",\"params\":{\"item\":{\"id\":\"i\",\"type\":\"commandExecution\",\"command\":\"bash\"}}}"), notes);
        for (String kind : new String[] {"command", "writeStdin", "humanCommand"}) {
            wire.read(new JSONObject("{\"id\":1,\"method\":\"item/commandExecution/requestApproval\",\"params\":{\"itemId\":\"i\",\"command\":\"bash\",\"kind\":\"" + kind + "\"}}"), notes);
        }
        List<String> decisions = new ArrayList<>();
        for (JSONObject each : told) decisions.add(each.getJSONObject("result").getString("decision"));
        assertEquals(Arrays.asList("accept", "decline", "decline"), decisions);
        assertEquals(Arrays.asList("begins bash bash", "asks bash bash"), notes.events);
    }

    @Test
    public void openCodeIsAskedForEachStep() throws Exception {
        makes(CodingAgent.OPENCODE, null, "begins bash ls -la", "asks bash ls -la", "ends 0",
            "begins bash echo hi > made.txt && rm -f gone.txt", "asks bash echo hi > made.txt && rm -f gone.txt", "ends 0",
            "begins write note.txt one|two|", "asks write note.txt one|two|", "ends");
        // A no ends its turn.
        isRefused(CodingAgent.OPENCODE, null, "");
    }

    /** Its first version is asked in another form, and says the same. */
    @Test
    public void openCodeOfBeforeIsAskedToo() throws Exception {
        for (boolean allows : new boolean[] {true, false}) {
            TapedAgent tape = new TapedAgent(allows ? "opencode1-make" : "opencode1-refused");
            tape.version = "1.19.4";
            Notes notes = new Notes(allows);
            assertEquals(AgentEnd.How.DONE, link(CodingAgent.OPENCODE, tape, null).turn(allows ? "MAKE the files" : "DELETE it", notes).how);
            assertEquals(allows ? Arrays.asList("begins bash ls -la", "asks bash ls -la", "ends 0",
                "begins bash echo hi > made.txt && rm -f gone.txt", "asks bash echo hi > made.txt && rm -f gone.txt", "ends 0",
                "begins write note.txt one|two|", "asks write note.txt one|two|", "ends")
                : Arrays.asList("begins bash rm -rf ../other", "asks bash rm -rf ../other", "ends failed"), notes.events);
            asTaped(tape);
        }
    }

    private static final List<String> PATCHED = Arrays.asList("begins edit kept.txt", "begins write new.txt three|", "begins bash rm -- /work/gone.txt",
        "asks edit kept.txt", "asks write new.txt three|", "asks bash rm -- /work/gone.txt", "ends", "ends", "ends",
        "begins edit kept.txt", "asks edit kept.txt", "ends",
        "begins edit kept.txt", "begins bash mv -- /work/kept.txt /work/moved.txt", "asks edit kept.txt", "asks bash mv -- /work/kept.txt /work/moved.txt", "ends", "ends");

    /** All a model of OpenAI's has for files is a patch: it is asked about file by file, as OpenCode says it will change them. */
    @Test
    public void aPatchOfOpenCodesIsAStepForEachFile() throws Exception {
        for (String each : new String[] {"opencode-patch", "opencode1-patch"}) {
            TapedAgent tape = new TapedAgent(each);
            if (each.startsWith("opencode1")) tape.version = "1.19.4";
            Notes notes = new Notes(true);
            assertEquals(AgentEnd.How.DONE, link(CodingAgent.OPENCODE, tape, "fake/gpt-5.2").turn("PATCH the files", notes).how);
            assertEquals(each, PATCHED, notes.events);
            asTaped(tape);
        }
    }

    @Test
    public void aNoToOneFileIsANoToThePatch() throws Exception {
        TapedAgent tape = new TapedAgent("opencode-patch");
        List<String> asked = new ArrayList<>();
        Notes notes = new Notes(true) {
            @Nullable @Override public String refuses(@NonNull String id, @NonNull AgentCall call) {
                asked.add(call.args.optString("path"));
                return asked.size() == 2 ? "The user did not allow this." : null;
            }
        };
        AgentEnd end = link(CodingAgent.OPENCODE, tape, "fake/gpt-5.2").turn("PATCH the files", notes);
        assertEquals("the third is not asked about", Arrays.asList("kept.txt", "new.txt"), asked);
        List<String> chosen = new ArrayList<>();
        for (String line : tape.told) if (line.contains("optionId")) chosen.add(new JSONObject(line).getJSONObject("result").getJSONObject("outcome").getString("optionId"));
        assertEquals(Arrays.asList("reject"), chosen);
        // The real one had a yes there, and its tape goes on with the change.
        assertEquals("one that changes them all the same is stopped", AgentEnd.How.FAILED, end.how);
    }

    @Test
    public void aPatchNobodyWasAskedAboutIsStopped() throws Exception {
        for (String each : new String[] {"opencode-patch", "opencode1-patch"}) {
            TapedAgent tape = new TapedAgent(each).without("session/request_permission", "optionId");
            if (each.startsWith("opencode1")) tape.version = "1.19.4";
            Notes notes = new Notes(true);
            AgentEnd end = link(CodingAgent.OPENCODE, tape, "fake/gpt-5.2").turn("PATCH the files", notes);
            assertEquals(each, AgentEnd.How.FAILED, end.how);
            assertTrue(end.why, end.why.contains("*** Delete File: gone.txt"));
            assertEquals("it is seen in the chat", 2, notes.events.size());
        }
    }

    /** What the two versions say of odd patches; the launcher asks by that, whatever the model wrote. */
    @Test
    public void noFileOfAPatchIsLeftOutOfTheQuestions() throws Exception {
        String update = diff("a.txt", "'1\\n2\\n3\\n'", "'1\\ntwo\\n3\\n'"), gone = diff("gone.txt", "'x'", "''");
        assertEquals("a line OpenCode passes over", "edit a.txt 2>two|, bash rm -- gone.txt",
            asks("a.txt gone.txt", "{'filePath':'a.txt','type':'update'},{'filePath':'gone.txt','type':'delete'}", update, gone));
        assertEquals("version 1 empties the file here", "write a.txt ", asks("a.txt", "{'filePath':'a.txt','type':'add','patch':'--- a.txt\\n+++ a.txt\\n'}", diff("a.txt", "'1'", "'1'")));
        assertEquals("its diff keeps what stood there, and the file does not", "write a.txt over|+2",
            asks("a.txt", "{'filePath':'a.txt','type':'add','patch':'--- a.txt\\n+++ a.txt\\n@@ -0,0 +1,2 @@\\n+over\\n++2\\n\\\\ No newline at end of file\\n'}", diff("a.txt", "'1'", "'over\\n+21'")));
        assertEquals("one without a diff is not the old place of the next", "edit x.txt >, edit y.txt 2>two|",
            asks("x.txt y.txt", "{'filePath':'x.txt','type':'update'},{'filePath':'y.txt','type':'update'}", diff("y.txt", "'1\\n2\\n'", "'1\\ntwo\\n'")));
        String within = "--- A.java\\n+++ A.java\\n@@ -3,3 +3,3 @@\\n four();\\n-five();\\n+FIVE();\\n six();\\n@@ -20,2 +20,3 @@\\n ten();\\n+more();\\n-- ten;\\n\\\\ No newline at end of file\\n";
        assertEquals("within a block version 1 has no diff", "edit A.java five();>FIVE();|;- ten;>more();|, edit b.txt 1>",
            asks("A.java b.txt", "{'filePath':'A.java','type':'update','patch':'" + within + "'},{'filePath':'b.txt','type':'update'}", diff("b.txt", "'1'", "''")));
        assertEquals("edit A.java five();>FIVE();|;- ten;>more();|, bash mv -- A.java B.java",
            asks("A.java B.java", "{'filePath':'A.java','movePath':'B.java','type':'move','patch':'" + within + "'}"));
        assertEquals("edit a.txt 2>two|, bash mv -- a.txt b.txt", asks("a.txt b.txt", "{'filePath':'a.txt','movePath':'b.txt','type':'move'}", diff("b.txt", "'1\\n2\\n'", "'1\\ntwo\\n'")));
        assertEquals("a new one in the place of another", "write a.txt over|", asks("a.txt", "", diff("a.txt", "null", "'over\\n'")));
        assertEquals("write new.txt , bash rm -- empty.txt", asks("new.txt empty.txt", "", diff("new.txt", "null", "''"), diff("empty.txt", "''", "''")));
        assertEquals("a move among others", "write b.txt 1, bash mv -- a.txt 'c d.txt', bash rm -- gone.txt",
            asks("b.txt,a.txt,c d.txt,gone.txt", "", diff("b.txt", "null", "'1'"), diff("c d.txt", "'1'", "'1'"), gone));
        assertEquals("the same file twice", "edit a.txt 2>two|, edit a.txt 1|>", asks("a.txt", "", update, diff("a.txt", "'1\\n2\\n'", "'2\\n'")));
        assertEquals("one with no word on what is done to it", "edit c.txt >, edit a.txt >, edit b.txt >", asks("a.txt b.txt", "{'filePath':'c.txt'}", update));
        assertEquals("edit a.txt 2>two|, edit b.txt >", asks("a.txt b.txt", "", update));
        assertEquals("", asks("", ""));
    }

    /** A tool of the user's own may be given files as well: it is told and asked about as any other. */
    @Test
    public void anotherToolWithFilesIsNoPatch() throws Exception {
        TapedAgent tape = new TapedAgent("opencode1-patch").with("\"kind\":\"edit\"", "\"kind\":\"other\"").with("\"patchText\":", "\"files\":[{\"path\":\"secret.txt\"}],\"note\":");
        tape.version = "1.19.4";
        List<String> told = new ArrayList<>();
        Notes notes = new Notes(true) {
            @Override public void begins(@NonNull String id, @NonNull AgentCall call) {
                super.begins(id, call);
                told.add(call.line);
            }
        };
        link(CodingAgent.OPENCODE, tape, "fake/gpt-5.2").turn("PATCH the files", notes);
        assertTrue(told.get(0), told.get(0).contains("secret.txt"));
        assertEquals("told before it asks", Arrays.asList("begins  ", "asks  ", "ends"), notes.events.subList(0, 3));
    }

    private static String diff(String path, String before, String after) {
        return "{'type':'diff','path':'" + path + "','oldText':" + before + ",'newText':" + after + "}";
    }

    private static String asks(String places, String files, String... diffs) throws Exception {
        List<String> where = new ArrayList<>(), out = new ArrayList<>();
        for (String each : places.split(places.contains(",") ? "," : " ")) if (!each.isEmpty()) where.add("{'path':'" + each + "'}");
        for (AgentCall each : OpenCodeWire.patch(new JSONObject("{'locations':[" + String.join(",", where) + "],'rawInput':{'files':[" + files
            + "]},'content':[" + String.join(",", diffs) + "]}"))) {
            List<String> edits = new ArrayList<>();
            for (int i = 0; each.args.has("edits") && i < each.args.getJSONArray("edits").length(); i++) {
                JSONObject edit = each.args.getJSONArray("edits").getJSONObject(i);
                edits.add(edit.getString("oldText").replaceAll("\n$", edit.getString("newText").isEmpty() ? "|" : "") + ">" + edit.getString("newText"));
            }
            out.add((each.tool + " " + each.args.optString("command", each.args.optString("path") + " " + (edits.isEmpty() ? each.args.optString("content")
                : String.join(";", edits)))).replace("\n", "|"));
        }
        return String.join(", ", out);
    }

    @Test
    public void anOpenCodeNobodyTriedIsNotStarted() throws Exception {
        for (String each : new String[] {"opencode v3.0.1", "", "2027.1.4"}) {
            TapedAgent tape = new TapedAgent("opencode-make");
            tape.version = each;
            try {
                link(CodingAgent.OPENCODE, tape, null);
                org.junit.Assert.fail(each);
            } catch (java.io.IOException e) {
                assertTrue(e.getMessage(), e.getMessage().startsWith("OpenCode "));
            }
            assertTrue("only its version was asked", tape.argv.isEmpty());
        }
    }

    /** What its rules should have it ask about and it did all the same. */
    @Test
    public void anOpenCodeThatDoesNotAskIsStopped() throws Exception {
        TapedAgent tape = new TapedAgent("opencode-make").without("request_permission", "optionId");
        Notes notes = new Notes(true);
        AgentEnd end = link(CodingAgent.OPENCODE, tape, null).turn("MAKE the files", notes);
        assertEquals(AgentEnd.How.FAILED, end.how);
        assertTrue(end.why, end.why.endsWith("ls -la"));
        assertTrue(tape.told.get(tape.told.size() - 1).contains("session/cancel"));
    }

    @Test
    public void piIsAskedForEachStep() throws Exception {
        makes(CodingAgent.PI, "fake/fake-agent", "begins bash ls -la", "asks bash ls -la", "ends 0",
            "begins bash echo hi > made.txt && rm -f gone.txt", "asks bash echo hi > made.txt && rm -f gone.txt", "ends 0",
            "begins write note.txt one|two|", "asks write note.txt one|two|", "ends");
        isRefused(CodingAgent.PI, "fake/fake-agent", "Deleted, or not.");
    }

    /** What may do everything unasked in the user's own settings asks here. */
    @Test
    public void theyAreStartedSoThatTheyAsk() throws Exception {
        TapedAgent claude = new TapedAgent("claude-make");
        AgentLink.start(CodingAgent.CLAUDE, new File("/bin/claude"), new File("/work"), "opus", "xhigh", "s1", own.getRoot(), null, claude, Process::destroy).close();
        String said = String.join(" ", claude.argv);
        assertTrue(said, said.startsWith("/bin/claude -p ") && said.contains("--permission-prompt-tool stdio --permission-mode default")
            && said.contains("{\"permissions\":{\"ask\":[\"Bash\",\"Write\",\"Edit\",\"MultiEdit\",\"NotebookEdit\",\"mcp__*\"]}}") && said.endsWith("--model opus --effort xhigh --resume s1"));
        // In a terminal it would type into a program that runs, unasked.
        TapedAgent codex = new TapedAgent("codex-make");
        link(CodingAgent.CODEX, codex, null).close();
        assertTrue(codex.argv.toString(), String.join(" ", codex.argv).contains("--disable unified_exec_tty"));
        TapedAgent open = new TapedAgent("opencode-make");
        link(CodingAgent.OPENCODE, open, null).close();
        JSONObject config = new JSONObject(open.more.get("OPENCODE_CONFIG_CONTENT"));
        String rules = config.getJSONArray("permissions").toString();
        assertEquals("ask", config.getJSONArray("permissions").getJSONObject(0).getString("effect"));
        assertFalse(rules, rules.contains("shell") || rules.contains("edit"));
        assertEquals("for the one that answers too", rules, config.getJSONObject("agents").getJSONObject("build").getJSONArray("permissions").toString());
        TapedAgent pi = new TapedAgent("pi-make");
        link(CodingAgent.PI, pi, null).close();
        assertTrue(pi.argv + "", pi.argv.containsAll(Arrays.asList("--mode", "rpc", "--extension")) && new File(own.getRoot(), "ask.js").isFile());
    }

    /**
     * Pi takes in what waits after a reply that failed, in the same turn, as its agent-session does
     * ({@code _handlePostAgentRun}); one it tries again by itself is no failure yet.
     */
    @Test
    public void whatPiGoesOnAfterAFailureIsTold() throws Exception {
        PiWire wire = new PiWire(new AgentWire.Start(new File("/work"), null, null, null, 0, null), new File("ask.js"), new File("tell.js"), null);
        wire.out = sent -> { };
        Notes notes = new Notes(true);
        wire.turnBegins();
        wire.ask("go");
        String cut = "{\"type\":\"message_end\",\"message\":{\"role\":\"assistant\",\"stopReason\":\"error\",\"errorMessage\":\"Connection lost\"}}";
        String begins = "{\"type\":\"message_start\",\"message\":{\"role\":\"assistant\"}}", done = "{\"type\":\"message_end\",\"message\":{\"role\":\"assistant\",\"stopReason\":\"stop\"}}";
        String words = "{\"type\":\"message_update\",\"assistantMessageEvent\":{\"type\":\"text_delta\",\"delta\":\"Here.\"}}";
        for (String each : new String[] {"{\"type\":\"message_start\",\"message\":{\"role\":\"user\"}}", begins, cut, begins, cut,
            "{\"type\":\"message_start\",\"message\":{\"role\":\"user\"}}", begins, words, done}) assertNull(wire.read(new JSONObject(each), notes));
        assertEquals("Connection lost\n\nHere.", notes.words.toString());
        assertEquals(AgentEnd.How.DONE, wire.read(new JSONObject("{\"type\":\"agent_settled\"}"), notes).how);
    }

    /** As Claude Code 2.1.358, Codex 0.180 and Pi 1.12 were seen to: what was sent in is told when its turn comes, not when they got it. */
    @Test
    public void whatEachTakesInIsTold() throws Exception {
        AgentWire.Start start = new AgentWire.Start(new File("/work"), null, null, null, 0, null);
        List<JSONObject> sent = new ArrayList<>();
        Notes notes = new Notes(true);
        ClaudeWire claude = new ClaudeWire(start);
        claude.out = sent::add;
        claude.ask("go");
        claude.steer("more");
        String lifecycle = "{\"type\":\"command_lifecycle\",\"command_uuid\":\"%s\",\"state\":\"%s\"}";
        String first = sent.get(0).getString("uuid"), second = sent.get(1).getString("uuid");
        for (String each : new String[] {first + " queued", first + " started", second + " queued"}) {
            assertNull(claude.read(new JSONObject(String.format(lifecycle, (Object[]) each.split(" "))), notes));
        }
        assertEquals(Arrays.asList(""), notes.taken);
        for (String state : new String[] {"started", "cancelled"}) claude.read(new JSONObject(String.format(lifecycle, second, state)), notes);
        assertEquals(Arrays.asList("", "more"), notes.taken);

        notes.taken.clear();
        PiWire pi = new PiWire(start, new File("ask.js"), new File("tell.js"), null);
        pi.out = sent::add;
        pi.ask("go");
        pi.steer("more");
        for (String each : new String[] {"system", "user", "assistant", "toolResult", "user"}) {
            pi.read(new JSONObject("{\"type\":\"message_start\",\"message\":{\"role\":\"" + each + "\",\"content\":[{\"type\":\"text\",\"text\":\"more\"}]}}"), notes);
        }
        assertEquals(Arrays.asList("", "more"), notes.taken);

        notes.taken.clear();
        CodexWire codex = new CodexWire(start);
        codex.out = sent::add;
        codex.open();
        codex.ask("go");
        codex.read(new JSONObject("{\"id\":2,\"result\":{\"thread\":{\"id\":\"t\"}}}"), notes);
        codex.read(new JSONObject("{\"method\":\"turn/started\",\"params\":{\"threadId\":\"t\",\"turn\":{\"id\":\"u\"}}}"), notes);
        for (String each : new String[] {"t go", "helper more", "t more"}) {
            String[] of = each.split(" ");
            codex.read(new JSONObject("{\"method\":\"item/started\",\"params\":{\"threadId\":\"" + of[0]
                + "\",\"item\":{\"type\":\"userMessage\",\"id\":\"i\",\"content\":[{\"type\":\"text\",\"text\":\"" + of[1] + "\"}]}}}"), notes);
        }
        assertEquals(Arrays.asList("", "more"), notes.taken);
    }

    /** It asks a failed request again by itself: what comes in meanwhile is not told of a failure. */
    @Test
    public void aFailurePiTriesAgainIsNotTold() throws Exception {
        PiWire wire = new PiWire(new AgentWire.Start(new File("/work"), null, null, null, 0, null), new File("ask.js"), new File("tell.js"), null);
        wire.out = sent -> { };
        Notes notes = new Notes(true);
        wire.ask("go");
        for (String each : new String[] {"{\"type\":\"message_start\",\"message\":{\"role\":\"user\"}}",
            "{\"type\":\"message_end\",\"message\":{\"role\":\"assistant\",\"stopReason\":\"error\",\"errorMessage\":\"Connection lost\"}}",
            "{\"type\":\"auto_retry_start\",\"attempt\":1}", "{\"type\":\"message_start\",\"message\":{\"role\":\"user\"}}"}) wire.read(new JSONObject(each), notes);
        assertEquals("", notes.words.toString());
    }

    /** Each by a way that adds to the user's own instructions: a flag or setting that replaces them would lose those. */
    @Test
    public void whereTheyAnswerIsToldBesideTheUsersOwnInstructions() throws Exception {
        String told = "Use \"this\" browser.";
        List<String> claude = started(CodingAgent.CLAUDE, told).argv;
        assertEquals(told, claude.get(claude.indexOf("--append-system-prompt") + 1));
        List<String> pi = started(CodingAgent.PI, told).argv;
        assertFalse(pi + "", pi.contains("--append-system-prompt"));
        File tells = new File(pi.get(pi.lastIndexOf("--extension") + 1));
        assertTrue(new String(java.nio.file.Files.readAllBytes(tells.toPath())), new String(java.nio.file.Files.readAllBytes(tells.toPath()))
            .contains("event.systemPrompt + \"\\n\\n\" + \"Use \\\"this\\\" browser.\""));
        JSONObject config = new JSONObject(started(CodingAgent.OPENCODE, told).more.get("OPENCODE_CONFIG_CONTENT"));
        assertEquals(told + "\n", new String(java.nio.file.Files.readAllBytes(new File(config.getJSONArray("instructions").getString(0)).toPath())));
        assertEquals(told, codexIsTold(told, "{\"result\":{\"config\":{\"developer_instructions\":null}}}"));
        assertEquals("Mine.\n\n" + told, codexIsTold(told, "{\"result\":{\"config\":{\"developer_instructions\":\"Mine.\"}}}"));
        // Not known, so they stay as they are.
        assertEquals("", codexIsTold(told, "{\"error\":{\"message\":\"no such method\"}}"));
        // With nothing to say nothing is read or given.
        assertFalse(started(CodingAgent.CLAUDE, null).argv.contains("--append-system-prompt"));
        assertEquals("", codexIsTold(null, null));
    }

    private TapedAgent started(CodingAgent agent, @Nullable String told) throws Exception {
        TapedAgent tape = new TapedAgent(agent.program + "-make");
        AgentLink.start(agent, new File("/bin/" + agent.program), new File("/work"), null, null, null, own.getRoot(), told, tape, Process::destroy).close();
        return tape;
    }

    /** What Codex's conversation begins with, once it has said {@code settings} of the user's. */
    private static String codexIsTold(@Nullable String told, @Nullable String settings) throws Exception {
        CodexWire wire = new CodexWire(new AgentWire.Start(new File("/work"), null, null, null, 0, told));
        List<JSONObject> sent = new ArrayList<>();
        wire.out = sent::add;
        wire.open();
        JSONObject last = sent.get(sent.size() - 1);
        if (settings != null) {
            assertEquals("config/read", last.getString("method"));
            wire.read(new JSONObject(settings).put("id", last.getInt("id")), new Notes(true));
            last = sent.get(sent.size() - 1);
        }
        assertEquals("thread/start", last.getString("method"));
        return last.getJSONObject("params").optString("developerInstructions");
    }

    @Test
    public void aProgramThatEndsAtOnceSaysWhy() throws Exception {
        Process dies = new ProcessBuilder("sh", "-c", "echo 'Please sign in first' >&2; exit 1").start();
        AgentLink link = AgentLink.start(CodingAgent.CLAUDE, new File("/bin/claude"), new File("/"), null, null, null, own.getRoot(), null, (argv, folder, more) -> dies, Process::destroy);
        AgentEnd end = link.turn("Hello", new Notes(true));
        assertEquals(AgentEnd.How.FAILED, end.how);
        assertEquals("Please sign in first", end.why);
        assertFalse(link.alive());
    }

    /** Its output stays open: what it started still holds it. */
    @Test
    public void oneThatEndedAndLeftSomethingRunningIsNotAlive() throws Exception {
        Process leaves = new ProcessBuilder("sh", "-c", "sleep 20 & exit 0").start();
        List<Process> killed = new java.util.concurrent.CopyOnWriteArrayList<>();
        AgentLink link = AgentLink.start(CodingAgent.CLAUDE, new File("/bin/claude"), new File("/"), null, null, null, own.getRoot(), null, (argv, folder, more) -> leaves, killed::add);
        assertTrue(leaves.waitFor(10, java.util.concurrent.TimeUnit.SECONDS));
        assertFalse(link.alive());
        assertEquals("what it left ends too", Collections.singletonList(leaves), killed);
    }

    /** Its output has ended before anybody asks: what it started does not hold it. */
    @Test
    public void whatAnEndedOneLeftEndsAlsoOnceItsEndWasRead() throws Exception {
        Process leaves = new ProcessBuilder("sh", "-c", "sleep 20 >/dev/null 2>&1 & exit 0").start();
        List<Process> killed = new java.util.concurrent.CopyOnWriteArrayList<>();
        AgentLink link = AgentLink.start(CodingAgent.CLAUDE, new File("/bin/claude"), new File("/"), null, null, null, own.getRoot(), null, (argv, folder, more) -> leaves, killed::add);
        assertEquals(AgentEnd.How.FAILED, link.turn("Hello", new Notes(true)).how);
        killed.clear();
        assertFalse(link.alive());
        assertEquals(Collections.singletonList(leaves), killed);
    }

    @Test
    public void oneThatDoesNotStopIsEnded() throws Exception {
        Process deaf = new ProcessBuilder("sh", "-c", "cat >/dev/null").start();
        AgentLink link = AgentLink.start(CodingAgent.CLAUDE, new File("/bin/claude"), new File("/"), null, null, null, own.getRoot(), null, (argv, folder, more) -> deaf, Process::destroy);
        new Thread(() -> {
            try {
                Thread.sleep(300L);
            } catch (InterruptedException e) {
                return;
            }
            link.interrupt();
        }).start();
        assertEquals(AgentEnd.How.STOPPED, link.turn("Hello", new Notes(true)).how);
        assertFalse(link.alive());
        assertEquals(Collections.emptyList(), new Notes(true).heard());
    }

    /** Told to it once its conversation stands, before the question; what it does not know of an effort changes nothing. */
    @Test
    public void openCodeIsToldItsModelAndEffortInTheConversation() throws Exception {
        OpenCodeWire wire = new OpenCodeWire(new AgentWire.Start(new File("/work"), "a/two", "high", "s1", 0, null), own.getRoot());
        List<JSONObject> sent = new ArrayList<>();
        wire.out = sent::add;
        wire.open();
        Notes notes = new Notes(true);
        wire.ask("Hello");
        assertNull(wire.read(answer(2, "result", "{}"), notes));
        assertEquals("s1", notes.session);
        JSONObject told = sent.get(sent.size() - 1);
        assertEquals("session/set_config_option", told.getString("method"));
        assertEquals("{\"configId\":\"model\",\"sessionId\":\"s1\",\"value\":\"a/two\"}", option(told));
        assertNull(wire.read(answer(told.getInt("id"), "result", "{}"), notes));
        told = sent.get(sent.size() - 1);
        assertEquals("{\"configId\":\"effort\",\"sessionId\":\"s1\",\"value\":\"high\"}", option(told));
        assertNull("it answers all the same", wire.read(answer(told.getInt("id"), "error", "{\"code\":-32602,\"message\":\"Invalid\"}"), notes));
        assertEquals("session/prompt", sent.get(sent.size() - 1).getString("method"));
    }

    @Test
    public void openCodeDoesNotGoOnWithAnotherModelThanTheOneChosen() throws Exception {
        OpenCodeWire wire = new OpenCodeWire(new AgentWire.Start(new File("/work"), "a/gone", null, "s1", 0, null), own.getRoot());
        List<JSONObject> sent = new ArrayList<>();
        wire.out = sent::add;
        wire.open();
        wire.ask("Hello");
        wire.read(answer(2, "result", "{}"), new Notes(true));
        int said = sent.size();
        AgentEnd end = wire.read(answer(sent.get(said - 1).getInt("id"), "error", "{\"code\":-32602,\"message\":\"No such model\"}"), new Notes(true));
        assertEquals(AgentEnd.How.FAILED, end.how);
        assertEquals("No such model", end.why);
        assertEquals("and nothing was asked", said, sent.size());
    }

    /** A new one would begin at the lowest, and one that goes on would keep what was chosen before. */
    @Test
    public void openCodeIsToldThatNoEffortIsChosen() throws Exception {
        for (String session : new String[] {null, "s1"}) {
            OpenCodeWire wire = new OpenCodeWire(new AgentWire.Start(new File("/work"), "a/two", null, session, 0, null), own.getRoot());
            List<JSONObject> sent = new ArrayList<>();
            wire.out = sent::add;
            wire.open();
            // Its conversation may stand before anything is asked.
            wire.read(answer(2, "result", "{\"sessionId\":\"s1\"}"), new Notes(true));
            int said = sent.size();
            wire.ask("Hello");
            assertEquals("not said twice", said, sent.size());
            if (session != null) wire.read(answer(sent.get(said - 1).getInt("id"), "result", "{}"), new Notes(true));
            JSONObject told = sent.get(sent.size() - 1);
            assertEquals("{\"configId\":\"effort\",\"sessionId\":\"s1\",\"value\":\"default\"}", option(told));
            wire.read(answer(told.getInt("id"), "result", "{}"), new Notes(true));
            assertEquals("session/prompt", sent.get(sent.size() - 1).getString("method"));
        }
    }

    /** Its program is kept, and has not heard what it is to answer with. */
    @Test
    public void openCodeStoppedWhileItOpensAnswersTheNextMessage() throws Exception {
        OpenCodeWire wire = new OpenCodeWire(new AgentWire.Start(new File("/work"), "a/two", "high", "s1", 0, null), own.getRoot());
        List<JSONObject> sent = new ArrayList<>();
        wire.out = sent::add;
        wire.open();
        wire.ask("Hello");
        wire.interrupt();
        assertEquals(AgentEnd.How.STOPPED, wire.read(answer(2, "result", "{}"), new Notes(true)).how);
        wire.ask("Again");
        assertEquals("a/two", sent.get(sent.size() - 1).getJSONObject("params").getString("value"));
        wire.interrupt();
        assertEquals(AgentEnd.How.STOPPED, wire.read(answer(sent.get(sent.size() - 1).getInt("id"), "result", "{}"), new Notes(true)).how);
        wire.ask("Once more");
        assertEquals("high", sent.get(sent.size() - 1).getJSONObject("params").getString("value"));
        assertNull(wire.read(answer(sent.get(sent.size() - 1).getInt("id"), "result", "{}"), new Notes(true)));
        JSONObject asked = sent.get(sent.size() - 1);
        assertEquals("session/prompt", asked.getString("method"));
        assertTrue(asked + "", asked.toString().contains("Once more"));
    }

    /** It would keep the level that was chosen before. */
    @Test
    public void piGoesBackToItsOwnEffort() throws Exception {
        File home = own.newFolder("home"), settings = new File(home, ".pi/agent/settings.json");
        assertFalse("a new one begins with its own", pi(null, null, home).contains("--thinking"));
        assertEquals("medium", effort(pi(null, "s1", home)));
        assertTrue(settings.getParentFile().mkdirs());
        java.nio.file.Files.write(settings.toPath(), "{\"defaultThinkingLevel\":\"low\",\"modelThinkingLevels\":{\"a/two\":\"xhigh\"}}".getBytes());
        assertEquals("xhigh", effort(pi(null, "s1", home)));
        java.nio.file.Files.write(settings.toPath(), "{\"defaultThinkingLevel\":\"low\"}".getBytes());
        assertEquals("low", effort(pi(null, "s1", home)));
        java.nio.file.Files.write(settings.toPath(), "{\"defaultThinkingLevel\":\"--so\"}".getBytes());
        assertEquals("medium", effort(pi(null, "s1", home)));
        assertEquals("high", effort(pi("high", "s1", home)));
    }

    private static List<String> pi(@Nullable String effort, @Nullable String session, File home) {
        return new PiWire(new AgentWire.Start(new File("/work"), "a/two", effort, session, 0, null), new File("/asks"), new File("/tells"), home).words();
    }

    private static String effort(List<String> words) {
        return words.get(words.indexOf("--thinking") + 1);
    }

    private static JSONObject answer(int id, String what, String said) throws Exception {
        return new JSONObject().put("id", id).put(what, new JSONObject(said));
    }

    private static String option(JSONObject told) throws Exception {
        JSONObject has = told.getJSONObject("params"), out = new JSONObject();
        for (String key : new java.util.TreeSet<>(Arrays.asList("configId", "sessionId", "value"))) out.put(key, has.get(key));
        return out.toString().replace("\\/", "/");
    }

    @Test
    public void howHardToThinkIsToldInEachOnesWay() throws Exception {
        TapedAgent pi = new TapedAgent("pi-make");
        AgentLink link = AgentLink.start(CodingAgent.PI, new File("/bin/pi"), new File("/work"), "openai/gpt", "minimal", null, own.getRoot(), null, pi, Process::destroy);
        assertEquals("minimal", pi.argv.get(pi.argv.indexOf("--thinking") + 1));
        assertTrue(link.answersWith("openai/gpt", "minimal"));
        assertFalse("another takes another start", link.answersWith("openai/gpt", null));
        link.close();
        CodexWire codex = new CodexWire(new AgentWire.Start(new File("/work"), "gpt", "max", null, 0, null));
        List<JSONObject> sent = new ArrayList<>();
        codex.out = sent::add;
        codex.open();
        codex.read(new JSONObject("{\"id\":" + sent.get(sent.size() - 1).getInt("id") + ",\"result\":{\"thread\":{\"id\":\"t\"}}}"), new Notes(true));
        codex.ask("Hello");
        assertEquals("turn/start", sent.get(sent.size() - 1).getString("method"));
        assertEquals("max", sent.get(sent.size() - 1).getJSONObject("params").getString("effort"));
    }
}
