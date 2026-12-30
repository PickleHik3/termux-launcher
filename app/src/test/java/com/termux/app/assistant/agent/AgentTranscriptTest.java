package com.termux.app.assistant.agent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class AgentTranscriptTest {
    private static StreamReply.Call call(String id, String args) {
        StreamReply.Call call = new StreamReply.Call();
        call.id = id;
        call.name = "bash";
        call.arguments.append(args);
        return call;
    }

    private static String long_(char c) {
        return String.valueOf(c).repeat(6000);
    }

    /** Two turns: each a question, a call with a long result, an answer. */
    private static AgentTranscript twoTurns() {
        AgentTranscript t = new AgentTranscript();
        t.addUser("first");
        t.addAssistant("", List.of(call("a", "{\"command\":\"one\"}")), null);
        t.addResult("a", long_('x'));
        t.addAssistant("did one", List.of(), null);
        t.addUser("second");
        t.addAssistant("", List.of(call("b", "{\"command\":\"two\"}")), null);
        t.addResult("b", long_('y'));
        return t;
    }

    @Test
    public void anOldChatsLongResultsKeepTheirEndsAndNothingElseChanges() throws Exception {
        List<String> kept = new ArrayList<>();
        AgentTranscript t = new AgentTranscript();
        t.addUser("first");
        t.keepWith(message -> kept.add(message.toString()));
        t.addAssistant("", List.of(call("a", "{\"command\":\"" + long_('c') + "\"}")), null, 900);
        t.addResult("a", "first\n" + long_('x') + "\nlast");
        t.addAssistant("", List.of(call("b", "{}")), null);
        t.addResult("b", "short");
        t.addAssistant(long_('w'), List.of(), null, 9000);

        List<String> made = AgentTranscript.shortened(kept);
        String cut = new JSONObject(made.get(1)).getString("content");
        assertEquals("a", new JSONObject(made.get(1)).getString("tool_call_id"));
        assertTrue(cut, cut.startsWith("first\nxxx") && cut.endsWith("xxx\nlast") && cut.contains("characters are no longer kept"));
        assertTrue(cut.length() < 2200);
        assertNull(made.get(2));
        assertNull(made.get(3));
        // The calls and the words stay; how long the chat was then says nothing now.
        for (int i : new int[] {0, 4}) {
            JSONObject before = new JSONObject(kept.get(i));
            before.remove("_tai_tokens");
            assertEquals(before.toString(), made.get(i));
        }
        kept.set(1, made.get(1));
        assertNull(AgentTranscript.shortened(kept));
    }

    /** A character of two halves is never cut in two. */
    @Test
    public void aLongLineIsCutBetweenCharacters() throws Exception {
        String faces = "x" + "\uD83D\uDE00".repeat(4000);
        String cut = new JSONObject(AgentTranscript.shortened(List.of(new JSONObject().put("role", "tool").put("content", faces)
            .toString())).get(0)).getString("content");
        assertEquals(cut, new String(cut.getBytes("UTF-8"), "UTF-8"));
    }

    @Test
    public void whatFitsIsSentWhole() throws Exception {
        AgentTranscript.Fit fit = twoTurns().fit(100_000, 0, "m");
        assertEquals(7, fit.messages.length());
        assertFalse(fit.turnsLeftOut);
        assertEquals(6000, fit.messages.getJSONObject(2).getString("content").length());
    }

    @Test
    public void anOlderTurnsOutputGoesFirstAndItsCallStays() throws Exception {
        // Room for one long result, not two.
        AgentTranscript.Fit fit = twoTurns().fit(4000, 0, "m");
        assertEquals(7, fit.messages.length());
        assertEquals(AgentTranscript.OLD_OUTPUT, fit.messages.getJSONObject(2).getString("content"));
        assertEquals("a", fit.messages.getJSONObject(2).getString("tool_call_id"));
        assertEquals(6000, fit.messages.getJSONObject(6).getString("content").length());
    }

    @Test
    public void thenOlderTurnsGoWholeAndNoResultIsLeftWithoutItsCall() throws Exception {
        AgentTranscript t = twoTurns();
        t.addAssistant("did two", List.of(), null);
        t.addUser("third " + "z".repeat(3000));
        // Room for the newest question and little else.
        AgentTranscript.Fit fit = t.fit(1400, 0, "m");
        assertTrue(fit.turnsLeftOut);
        assertEquals("user", fit.messages.getJSONObject(0).getString("role"));
        for (int i = 0; i < fit.messages.length(); i++) {
            JSONObject message = fit.messages.getJSONObject(i);
            if (!"tool".equals(message.getString("role"))) continue;
            JSONArray calls = fit.messages.getJSONObject(i - 1).optJSONArray("tool_calls");
            assertTrue("a result stands after its call", calls != null);
        }
        assertTrue(fit.messages.getJSONObject(fit.messages.length() - 1).getString("content").startsWith("third"));
    }

    @Test
    public void aChatCutOffBetweenACallAndItsResultIsMendedWhenRead() throws Exception {
        AgentTranscript t = new AgentTranscript();
        t.addUser("go");
        t.addAssistant("", List.of(call("a", "{}"), call("b", "{}")), null);
        t.addResult("a", "done");
        // The process died here; the chat is put together again from what was kept.
        AgentTranscript read = new AgentTranscript();
        JSONArray kept = t.fit(100_000, 0, "m").messages;
        for (int i = 0; i < kept.length(); i++) read.addKept(kept.getJSONObject(i));
        read.keepWith(null);
        JSONArray sent = read.fit(100_000, 0, "m").messages;
        assertEquals(4, sent.length());
        assertEquals("done", sent.getJSONObject(2).getString("content"));
        assertEquals("b", sent.getJSONObject(3).getString("tool_call_id"));
        assertTrue(sent.getJSONObject(3).getString("content").startsWith("Interrupted"));
    }

    @Test
    public void theLengthIsTheLastCountAndAGuessOfWhatCameAfter() {
        AgentTranscript t = twoTurns();
        assertEquals(500 + t.tokens(), t.length(500));
        assertFalse(t.measured());
        t.addAssistant("did two", List.of(), null, 9000);
        assertEquals(9000, t.length(500));
        t.addUser("third");
        assertTrue(t.length(500) > 9000 && t.length(500) < 9050);
        // Counted with what the summary replaced, it says nothing any more.
        t.sumUp("SUM", 10);
        assertFalse(t.measured());
        assertTrue(t.length(500) < 1000);
    }

    @Test
    public void aSteeredQuestionIsPartOfItsTurnSoTheTurnIsNotDroppedFromUnderIt() throws Exception {
        AgentTranscript t = new AgentTranscript();
        t.addUser("first");
        t.addAssistant(long_('a'), List.of(), null);
        t.addUser("second");
        t.addAssistant(long_('b'), List.of(), null);
        t.addSteered("steered", "steered", List.of());

        AgentTranscript.Fit fit = t.fit(600, 0, "m");

        assertTrue(fit.turnsLeftOut);
        assertEquals("second", fit.messages.getJSONObject(0).getString("content"));
        assertEquals("steered", fit.messages.getJSONObject(2).getString("content"));
    }

    @Test
    public void oldPicturesAreLeftOutBeforeAnyOutputIs() throws Exception {
        AgentTranscript t = new AgentTranscript();
        List<AgentImage> picture = List.of(new AgentImage("/p.png", "image/png"));
        t.addUser("first", picture);
        t.addAssistant("", List.of(call("a", "{}")), null);
        t.addResult("a", long_('x'));
        t.addAssistant("did one", List.of(), null);
        t.addUser("second", picture);

        AgentTranscript.Fit fit = t.fit(5000, 0, "m");

        assertFalse(fit.messages.getJSONObject(0).has(AgentImage.IMAGES));
        assertTrue(fit.messages.getJSONObject(0).getString("content").endsWith(AgentTranscript.OLD_IMAGE));
        assertEquals(long_('x'), fit.messages.getJSONObject(2).getString("content"));
        assertTrue(fit.messages.getJSONObject(4).has(AgentImage.IMAGES));
    }

    private static JSONObject injected(String content) throws Exception {
        return new JSONObject().put("role", "user").put("content", content).put("_tai_custom", new JSONObject().put("type", "note"));
    }

    @Test
    public void aMessageAnExtensionAddsIsNeverTakenForTheQuestion() throws Exception {
        AgentTranscript t = new AgentTranscript();
        t.addUser("real question " + long_('q'));
        List<JSONObject> kept = new java.util.ArrayList<>();
        t.keepWith(kept::add);
        t.addAssistant("", List.of(call("a", "{}")), null);
        t.addResult("a", long_('x'));
        t.addInjected(injected("by the way " + long_('n')));
        // No room for it all: the question of this turn stays all the same.
        String sent = t.fit(3000, 0, "m").messages.toString();
        assertTrue(sent.contains("real question"));
        assertFalse(t.fit(3000, 0, "m").turnsLeftOut);
        assertTrue("kept as the extension's", kept.get(2).has("_tai_custom"));
        // Read again, it stands as it stood live.
        AgentTranscript read = new AgentTranscript();
        read.addUser("real question " + long_('q'));
        for (JSONObject each : kept) read.addKept(each);
        assertEquals(t.fit(3000, 0, "m").messages.toString(), read.fit(3000, 0, "m").messages.toString());
    }

    @Test
    public void aStepWithMoreResultsThanAreKeptStillLetsTheOlderPartBeSummedUp() throws Exception {
        AgentTranscript t = new AgentTranscript();
        t.addUser("read them all " + long_('q'));
        t.addAssistant("", List.of(call("a", "{}"), call("b", "{}"), call("c", "{}"), call("d", "{}")), null);
        for (String id : new String[] {"a", "b", "c", "d"}) t.addResult(id, long_('x'));
        assertNotNull(t.olderPart(100));
        t.sumUp("asked to read", 100);
        JSONArray sent = t.fit(100_000, 0, "m").messages;
        assertEquals(6, sent.length());
        assertEquals("a", sent.getJSONObject(2).getString("tool_call_id"));
    }
}
