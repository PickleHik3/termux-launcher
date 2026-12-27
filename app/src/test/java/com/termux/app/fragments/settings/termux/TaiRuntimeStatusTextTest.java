package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.R;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

@RunWith(RobolectricTestRunner.class)
public class TaiRuntimeStatusTextTest {

    private static JSONObject status(JSONObject runtime) throws JSONException {
        return new JSONObject().put("runtime", runtime);
    }

    /** Loaded on the GPU: the processor comes from the resident table, as the runtime reports it. */
    private static JSONObject loadedOnGpu() throws JSONException {
        return status(new JSONObject()
            .put("state", "loaded").put("loaded", true).put("activeGeneration", false)
            .put("loadedModelId", "gemma-3n-e2b").put("backend", "litert-lm")
            .put("idleUnloadRemainingMs", 125_000L).put("status", "Model loaded."))
            .put("residents", new JSONArray()
                .put(new JSONObject().put("id", "embeddinggemma").put("kind", "embedding").put("accelerator", "cpu"))
                .put(new JSONObject().put("id", "gemma-3n-e2b").put("kind", "chat").put("accelerator", "gpu")));
    }

    private static JSONObject generating() throws JSONException {
        return status(new JSONObject()
            .put("state", "loaded").put("loaded", true).put("activeGeneration", true)
            .put("loadedModelId", "gemma-3n-e2b").put("backend", "litert-lm"));
    }

    private static JSONObject loading() throws JSONException {
        return status(new JSONObject().put("state", "loading").put("loaded", false));
    }

    private static JSONObject stopping() throws JSONException {
        return status(new JSONObject().put("state", "stopping").put("loaded", true));
    }

    private static JSONObject unloaded() throws JSONException {
        return status(new JSONObject().put("state", "unloaded").put("loaded", false)
            .put("loadedModelId", JSONObject.NULL));
    }

    private static TaiLoadedModel.Card card(JSONObject status) {
        return TaiRuntimeStatusText.card(RuntimeEnvironment.getApplication(), status, "asked-for");
    }

    @Test
    public void theCardSaysWhereTheModelRunsAndWhenItUnloads() throws JSONException {
        TaiLoadedModel.Card idle = card(loadedOnGpu());
        assertEquals("gemma-3n-e2b", idle.modelId);
        assertEquals("Model loaded · GPU · Unloads in 2m 5s", idle.line);
        assertFalse("an idle model is unloaded", idle.stop);
        assertTrue(idle.enabled);
        JSONObject warm = loadedOnGpu();
        warm.getJSONObject("runtime").put("keepWarmRemainingMs", 30_000L);
        assertEquals("Model loaded · GPU · Kept warm for 30s", card(warm).line);
    }

    @Test
    public void theCardStopsALoadOrAReplyAndWaitsForTheStop() throws JSONException {
        assertTrue(card(generating()).line.startsWith("Writing a reply"));
        assertTrue(card(generating()).stop);
        TaiLoadedModel.Card loading = card(loading());
        assertEquals("Loading model", loading.line);
        assertEquals("the one being loaded", "asked-for", loading.modelId);
        assertTrue(loading.stop);
        assertFalse(card(stopping()).enabled);
    }

    @Test
    public void thereIsNoCardWithNoModelInMemory() throws JSONException {
        assertNull(card(unloaded()));
        assertNull(card(null));
        assertNull(card(new JSONObject()));
    }

    @Test
    public void pollingContinuesOnlyWhileSomethingWillChange() throws JSONException {
        assertTrue(TaiRuntimeStatusText.keepPolling(loadedOnGpu()));
        assertTrue(TaiRuntimeStatusText.keepPolling(generating()));
        assertTrue(TaiRuntimeStatusText.keepPolling(loading()));
        assertFalse(TaiRuntimeStatusText.keepPolling(unloaded()));
        assertFalse(TaiRuntimeStatusText.keepPolling(null));
        JSONObject warm = unloaded();
        warm.getJSONObject("runtime").put("keepWarmRemainingMs", 1_000L);
        assertTrue(TaiRuntimeStatusText.keepPolling(warm));
    }

    @Test
    public void stopIsOfferedWhileARunOrALoadIsUnderWay() throws JSONException {
        assertTrue(TaiRuntimeStatusText.stopEnabled(generating()));
        assertTrue(TaiRuntimeStatusText.stopEnabled(loading()));
        assertFalse(TaiRuntimeStatusText.stopEnabled(loadedOnGpu()));
        assertFalse(TaiRuntimeStatusText.stopEnabled(unloaded()));
        assertFalse(TaiRuntimeStatusText.stopEnabled(null));
    }
}
