package com.termux.app.assistant.agent;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AgentWindowTest {
    private final AgentWindow windows = AgentWindow.parse(
        "{\"windows\":{\"glm-5.4\":1000000,\"gpt-5.5\":272000,\"gpt-5.5-pro\":1050000,\"claude-sonnet-5-5\":1000000,\"qwen3.8-27b\":131072}}");

    @Test
    public void aModelIsFoundHoweverItsServiceNamesIt() {
        assertEquals(1_000_000, windows.of("z-ai/glm-5.4"));
        assertEquals(1_000_000, windows.of("~z-ai/GLM-5.4:free"));
        assertEquals(131_072, windows.of("qwen/qwen3.8-27b-uncensored:thinking"));
        assertEquals(1_000_000, windows.of("claude-sonnet-5-5-20260101"));
        // The longer name is another model, not the shorter one with something after it.
        assertEquals(1_050_000, windows.of("openai/gpt-5.5-pro"));
        assertEquals(272_000, windows.of("gpt-5.5-2026-04-01"));
    }

    @Test
    public void aModelNobodyListedGetsWhatPiGivesOne() {
        assertEquals(AgentWindow.UNKNOWN, windows.of("my-own-llama"));
        assertEquals(AgentWindow.UNKNOWN, windows.of("gpt-5.50"));
        assertEquals(AgentWindow.UNKNOWN, AgentWindow.parse("not json").of("glm-5.4"));
    }
}
