package com.termux.ai;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The caller's seam when the runtime process dies under a subject run. */
public class TaiSubjectRunsTest {
    /** The event the runtime client sends when the process died, as TaiRuntimeServiceClient.emitRuntimeError builds it. */
    private static JSONObject crashEvent() throws Exception {
        JSONObject source = new JSONObject().put("ok", false).put("error", "tai_runtime_crashed")
            .put("message", "AI runtime process died while running the model; the request was not retried.");
        JSONObject error = new JSONObject().put("message", source.getString("message"))
            .put("type", "invalid_request_error").put("code", "tai_runtime_crashed");
        return new JSONObject().put("error", error).put("tai", source);
    }

    @Test
    public void aRuntimeThatDiedMidRunIsAMemoryFailureWithNoMeasurements() throws Exception {
        TaiSubjectRuns.StreamCollector collector = new TaiSubjectRuns.StreamCollector(null);
        collector.onEvent(new JSONObject().put("stage", "running").put("percent", 25));
        collector.onEvent(crashEvent());
        collector.onDone();
        assertTrue(collector.runtimeDied);
        SubjectMaker.Result result = TaiSubjectRuns.resultAfterStream(collector.result, collector.runtimeDied,
            "birefnet-lite", "gpu");
        assertFalse(result.ok);
        assertFalse(result.cancelled);
        assertEquals(SubjectMaker.CODE_INSUFFICIENT_MEMORY, result.code);
        assertTrue(result.message.toLowerCase().contains("memory"));
        assertEquals("birefnet-lite", result.model);
        assertEquals("gpu", result.acceleratorRequested);
        assertEquals(SubjectMaker.UNKNOWN, result.totalMs);
        assertEquals(SubjectMaker.UNKNOWN, result.hwmAfterBytes);
        assertEquals(SubjectMaker.UNKNOWN, result.lowestAvailableBytes);
    }

    @Test
    public void aResultThatArrivedBeforeTheDeathKeepsItsOwnCode() throws Exception {
        JSONObject json = new JSONObject().put("ok", true).put("code", "ok").put("totalMs", 900L);
        SubjectMaker.Result result = TaiSubjectRuns.resultAfterStream(json, true, "birefnet-lite", "cpu");
        assertTrue(result.ok);
        assertEquals(900L, result.totalMs);
    }

    @Test
    public void aStreamThatEndsWithNeitherResultNorDeathIsIncomplete() {
        SubjectMaker.Result result = TaiSubjectRuns.resultAfterStream(null, false, "birefnet-lite", "cpu");
        assertEquals(TaiSubjectRuns.CODE_INCOMPLETE, result.code);
    }

    @Test
    public void anotherRuntimeErrorIsNotTakenForMemory() throws Exception {
        TaiSubjectRuns.StreamCollector collector = new TaiSubjectRuns.StreamCollector(null);
        collector.onEvent(new JSONObject().put("error", new JSONObject().put("code", "tai_runtime_unavailable")));
        assertFalse(collector.runtimeDied);
    }
}
