package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AssistantMessageErrorTest {
    @Test
    public void runtimeCodesMapToPageCodes() {
        assertEquals(AssistantMessage.ERROR_RUNTIME_DIED, AssistantMessage.errorFor("tai_runtime_crashed"));
        assertEquals(AssistantMessage.ERROR_MODEL_NOT_DOWNLOADED, AssistantMessage.errorFor("model_not_installed"));
        assertEquals(AssistantMessage.ERROR_NOT_ENOUGH_MEMORY, AssistantMessage.errorFor("insufficient_memory"));
        assertEquals(AssistantMessage.ERROR_TIMEOUT, AssistantMessage.errorFor("tai_runtime_timeout"));
        assertEquals(AssistantMessage.ERROR_MODEL_NOT_LOADED, AssistantMessage.errorFor("model_not_loaded"));
    }

    @Test
    public void unknownCodesFallBackByKeyword() {
        assertEquals(AssistantMessage.ERROR_NOT_ENOUGH_MEMORY, AssistantMessage.errorFor("gpu_memory_exhausted"));
        assertEquals(AssistantMessage.ERROR_OTHER, AssistantMessage.errorFor("weird"));
        assertEquals(AssistantMessage.ERROR_OTHER, AssistantMessage.errorFor(null));
    }

    @Test
    public void aServersErrorsMapByStatusAndCode() {
        assertEquals(AssistantMessage.ERROR_SERVER_BUSY, AssistantMessage.remoteErrorFor("remote_http_503", 503, 0L, ""));
        assertEquals(AssistantMessage.ERROR_SERVER_BUSY, AssistantMessage.remoteErrorFor("503", 502, 0L, ""));
        assertEquals(AssistantMessage.ERROR_SERVER_BUSY, AssistantMessage.remoteErrorFor("Overloaded", 502, 0L, ""));
        assertEquals(AssistantMessage.ERROR_FREE_LIMIT, AssistantMessage.remoteErrorFor("rate_limit_exceeded", 429, 0L, ""));
        assertEquals("free_limit@42", AssistantMessage.remoteErrorFor("rate_limit_exceeded", 429, 42L, ""));
        assertEquals(AssistantMessage.ERROR_MODEL_GONE, AssistantMessage.remoteErrorFor("remote_http_410", 410, 0L, ""));
        assertEquals(AssistantMessage.ERROR_MODEL_GONE, AssistantMessage.remoteErrorFor("model_decommissioned", 400, 0L, ""));
        assertEquals(AssistantMessage.ERROR_MODEL_GONE, AssistantMessage.remoteErrorFor("model_not_found", 404, 0L, ""));
        assertEquals(AssistantMessage.ERROR_KEY_REFUSED, AssistantMessage.remoteErrorFor("invalid_api_key", 401, 0L, ""));
        assertEquals(AssistantMessage.ERROR_OFFLINE, AssistantMessage.remoteErrorFor("remote_unreachable", 502, 0L, ""));
        assertEquals(AssistantMessage.ERROR_TIMEOUT, AssistantMessage.remoteErrorFor("remote_timeout", 504, 0L, ""));
        assertEquals(AssistantMessage.ERROR_OTHER, AssistantMessage.remoteErrorFor("weird", 500, 0L, ""));
        assertEquals(AssistantMessage.ERROR_OTHER, AssistantMessage.remoteErrorFor("remote_not_configured", 503, 0L, ""));
        assertEquals(AssistantMessage.ERROR_OTHER, AssistantMessage.remoteErrorFor("rate_limit_exceeded", 413, 0L, ""));
    }

    /** Seen from NanoGPT: a model outside the plan read "It comes back on its own". */
    @Test
    public void aRefusalThatWaitingDoesNotLiftKeepsTheServersWords() {
        String plan = "This API key is set to subscription-only billing and cannot spend from your balance.";
        assertEquals(plan, AssistantMessage.serverWords(AssistantMessage.remoteErrorFor("api_key_subscription_only", 429, 0L, plan)));
        assertEquals("Insufficient credits", AssistantMessage.serverWords(AssistantMessage.remoteErrorFor("402", 402, 0L, "Insufficient credits")));
        assertEquals("max_tokens is too large", AssistantMessage.serverWords(AssistantMessage.remoteErrorFor("invalid_request", 400, 0L, "max_tokens is too large")));
        assertEquals("a coding agent's are its own", "Please sign in", AssistantMessage.serverWords(AssistantMessage.ERROR_AGENT + "@Please sign in"));
        assertEquals(AssistantRows.ErrorKind.AGENT, AssistantRows.errorKind(AssistantMessage.ERROR_AGENT + "@Please sign in"));
        // Gemini's free limit speaks of quota too, and names when it lifts.
        assertEquals("free_limit@42", AssistantMessage.remoteErrorFor("RESOURCE_EXHAUSTED", 429, 42L, "You exceeded your current quota"));
        assertEquals(AssistantMessage.ERROR_OTHER, AssistantMessage.remoteErrorFor("remote_http_500", 500, 0L, "<html><body>Bad gateway"));
    }

    @Test
    public void aFreeLimitsLiftTimeIsReadBackFromItsCode() {
        assertEquals(42L, AssistantMessage.freeLimitLiftsAt("free_limit@42"));
        assertEquals(0L, AssistantMessage.freeLimitLiftsAt(AssistantMessage.ERROR_FREE_LIMIT));
        assertEquals(0L, AssistantMessage.freeLimitLiftsAt("free_limit@soon"));
        assertEquals(0L, AssistantMessage.freeLimitLiftsAt(null));
    }
}
