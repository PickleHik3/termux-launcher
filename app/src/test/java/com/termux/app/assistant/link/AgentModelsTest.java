package com.termux.app.assistant.link;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Each agent's answer as the real one gave it on 2026-12-31 (Claude Code 2.1.358, Codex, OpenCode and pi of that day), shortened. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AgentModelsTest {
    private static String said(List<AgentModel> models) {
        List<String> out = new ArrayList<>();
        for (AgentModel each : models) out.add(each.id + "=" + each.name + each.efforts);
        return String.join("; ", out);
    }

    @Test public void claudeCodeSaysThemAsItBegins() {
        assertTrue(AgentModels.words(CodingAgent.CLAUDE).contains("{\"disableAllHooks\":true}"));
        String says = "{\"type\":\"control_response\",\"response\":{\"subtype\":\"success\",\"request_id\":\"models\",\"response\":{\"models\":["
            + "{\"value\":\"default\",\"displayName\":\"Default (recommended)\"},"
            + "{\"value\":\"opus\",\"displayName\":\"Opus 5.6\",\"supportedEffortLevels\":[\"low\",\"high\",\"max\"]},"
            + "{\"value\":\"haiku\",\"displayName\":\"Haiku 5.5\"}]}}}";
        // Through its envelope, as the program says it.
        assertFalse(AgentModels.answers(CodingAgent.CLAUDE, "{\"type\":\"system\",\"subtype\":\"init\"}"));
        assertTrue(AgentModels.answers(CodingAgent.CLAUDE, says));
        assertEquals("opus=Opus 5.6[low, high, max]; haiku=Haiku 5.5[]", said(AgentModels.read(CodingAgent.CLAUDE, Arrays.asList("A note.", says))));
    }

    @Test public void codexListsThemAndKeepsSomeToItself() {
        assertEquals(3, AgentModels.says(CodingAgent.CODEX).size());
        String says = "{\"id\":2,\"result\":{\"data\":[{\"model\":\"gpt-6.3-astra\",\"displayName\":\"GPT-6.3-Astra\",\"hidden\":false,"
            + "\"supportedReasoningEfforts\":[{\"reasoningEffort\":\"low\"},{\"reasoningEffort\":\"ultra\"}]},"
            + "{\"model\":\"inner\",\"displayName\":\"Inner\",\"hidden\":true}]}}";
        assertFalse("its hello", AgentModels.answers(CodingAgent.CODEX, "{\"id\":1,\"result\":{}}"));
        assertTrue(AgentModels.answers(CodingAgent.CODEX, says));
        assertEquals("gpt-6.3-astra=GPT-6.3-Astra[low, ultra]", said(AgentModels.read(CodingAgent.CODEX, Arrays.asList("{\"id\":1,\"result\":{}}", says))));
        assertNull("an error is no list", AgentModels.read(CodingAgent.CODEX, Collections.singletonList("{\"id\":2,\"error\":{\"message\":\"Not signed in\"}}")));
    }

    @Test public void openCodePrintsANameAndWhatItKnowsOfIt() {
        List<String> says = Arrays.asList("opencode/big-pickle", "{", "  \"name\": \"Big Pickle\",", "  \"api\": {", "    \"url\": \"https://opencode.ai/zen/v1\"", "  },",
            "  \"variants\": {}", "}", "anthropic/claude-opus-5-6", "{", "  \"name\": \"Claude Opus 5.6\",", "  \"variants\": {", "    \"low\": {", "      \"effort\": \"low\"", "    },",
            "    \"high\": {}", "  }", "}");
        assertFalse("it has said all when it ends", AgentModels.answers(CodingAgent.OPENCODE, says.get(0)));
        assertEquals("opencode/big-pickle=Big Pickle[]; anthropic/claude-opus-5-6=Claude Opus 5.6[low, high]", said(AgentModels.read(CodingAgent.OPENCODE, says)));
        assertEquals("names alone", "a/b=[]; c/d=[]", said(AgentModels.read(CodingAgent.OPENCODE, Arrays.asList("a/b", "c/d"))));
        assertNull(AgentModels.read(CodingAgent.OPENCODE, Collections.singletonList("Error: no network")));
    }

    @Test public void piLeavesOutLevelsThatAreNoneAndNamesTheHighest() {
        String says = "{\"id\":\"models\",\"type\":\"response\",\"success\":true,\"data\":{\"models\":["
            + "{\"id\":\"gpt\",\"name\":\"GPT\",\"provider\":\"openai\",\"reasoning\":true,\"thinkingLevelMap\":{\"off\":null,\"xhigh\":\"xhigh\"}},"
            + "{\"id\":\"plain\",\"name\":\"Plain\",\"provider\":\"local\",\"reasoning\":false}]}}";
        assertEquals("openai/gpt=GPT[minimal, low, medium, high, xhigh]; local/plain=Plain[]", said(AgentModels.read(CodingAgent.PI, Collections.singletonList(says))));
        assertEquals("one with no account", 0, AgentModels.read(CodingAgent.PI, Collections.singletonList(
            "{\"id\":\"models\",\"type\":\"response\",\"success\":true,\"data\":{\"models\":[]}}")).size());
    }
}
