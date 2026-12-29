package com.termux.app.terminal.inappkeyboard.voice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.ai.TaiDeviceTier;
import com.termux.ai.TaiEvidence;
import com.termux.ai.TaiFeaturePlan;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiFunctionModels;
import com.termux.ai.TaiModelRegistry;
import com.termux.ai.TaiModelSpec;
import com.termux.ai.TaiPlatformCaps;
import com.termux.ai.TaiResidency;
import com.termux.ai.TaiTierPolicy;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import org.json.JSONObject;
import org.junit.Test;

/** How a dictation session reads cleanup's feature load plan, and the request it sends. */
public class LocalTaiVoiceTextPolisherPlanTest {
    private static final long GIB = 1024L * 1024L * 1024L;
    private static final String E2B = TaiModelRegistry.MODEL_GEMMA_4_E2B_IT;

    private final Map<String, String> prefs = new HashMap<>();
    private final Map<String, TaiFunctionModels.ModelInfo> installed = new LinkedHashMap<>();
    private boolean remoteConfigured;
    private boolean remotePrefers;
    private TaiPlatformCaps.GpuPath gpuPath = TaiPlatformCaps.GpuPath.YES;

    private LocalTaiVoiceTextPolisher.Plan plan(int gb) {
        TaiTierPolicy.Env env = new TaiTierPolicy.Env(TaiDeviceTier.from(gb * GIB), gb * GIB, 34, true, true,
            gpuPath, false);
        TaiFunctionModels.Store store = new TaiFunctionModels.Store() {
            @Override public String get(String key) {
                String value = prefs.get(key);
                return value == null ? "" : value;
            }

            @Override public void put(String key, String value) {
                prefs.put(key, value);
            }
        };
        TaiFunctionModels.Remote remote = new TaiFunctionModels.Remote() {
            @Override public boolean configured() { return remoteConfigured; }
            @Override public String modelId() { return remoteConfigured ? "tidy-1" : ""; }
            @Override public boolean understandsImages() { return false; }
            @Override public boolean prefersRemote() { return remotePrefers; }
        };
        TaiFeaturePlan feature = TaiFeaturePlan.of(TaiFunction.TIDY_DICTATION,
            new TaiFunctionModels(env, store, () -> installed, remote), TaiEvidence.NONE,
            Collections.<TaiResidency.Entry>emptyList(), 0L, false);
        return LocalTaiVoiceTextPolisher.plan(feature);
    }

    private void installE2b() {
        installed.put(E2B, new TaiFunctionModels.ModelInfo(E2B, GIB,
            Collections.singleton(TaiModelSpec.CAPABILITY_TEXT_CHAT), TaiModelSpec.BACKEND_LITERT_LM));
    }

    @Test
    public void aLocalModelIsAskedWithNoRemoteWhenNoneIsSetUp() {
        installE2b();
        LocalTaiVoiceTextPolisher.Plan plan = plan(12);
        assertEquals(E2B, plan.model);
        assertFalse(plan.remote);
        assertNull(plan.skipReason);
        assertNull(plan.remoteFallback);
    }

    @Test
    public void aRemotePickIsAskedRemotelyWithNoLoad() {
        installE2b();
        remoteConfigured = true;
        prefs.put(TaiFunction.TIDY_DICTATION.modelKey, "remote/tidy-1");
        LocalTaiVoiceTextPolisher.Plan plan = plan(12);
        assertEquals("remote/tidy-1", plan.model);
        assertTrue(plan.remote);
        assertNull(plan.skipReason);
    }

    @Test
    public void partsAreCleanedWhileListeningOnlyOnTheGpuOrRemotely() {
        installE2b();
        assertTrue(plan(12).onGpu);
        assertTrue(plan(12).cleansWhileListening());
        gpuPath = TaiPlatformCaps.GpuPath.NO;
        assertFalse(plan(12).onGpu);
        assertFalse(plan(12).cleansWhileListening());
        remoteConfigured = true;
        prefs.put(TaiFunction.TIDY_DICTATION.modelKey, "remote/tidy-1");
        assertTrue(plan(12).cleansWhileListening());
        installed.clear();
        prefs.clear();
        remoteConfigured = false;
        assertFalse(plan(12).cleansWhileListening());
    }

    @Test
    public void aPartAfterContextIsSentWithItInTheUserTurn() throws Exception {
        JSONObject request = LocalTaiVoiceTextPolisher.request(E2B, VoicePolishRules.LEVEL_LIGHT,
            "and then it opens", "The drawer is closed.");
        String user = request.getJSONArray("messages").getJSONObject(1).getString("content");
        assertEquals("<earlier>\nThe drawer is closed.\n</earlier>\n<transcript>\nand then it opens\n</transcript>", user);
        assertEquals(LocalTaiVoiceTextPolisher.request(E2B, null, "please fix the build").toString(),
            LocalTaiVoiceTextPolisher.request(E2B, null, "please fix the build", "").toString());
    }

    @Test
    public void onlyTheUsersPickSendsTheTextOnline() {
        installE2b();
        remoteConfigured = true;
        // Online goes first, or stands in for a missing local model, for other features: not for this text.
        for (boolean onlineFirst : new boolean[] {true, false}) {
            remotePrefers = onlineFirst;
            LocalTaiVoiceTextPolisher.Plan local = plan(12);
            assertFalse(local.remote);
            assertNull(local.remoteFallback);
        }
        // Tier 1 has no local cleanup model: the text stays as heard.
        installed.clear();
        LocalTaiVoiceTextPolisher.Plan tier1 = plan(6);
        assertFalse(tier1.remote);
        assertEquals("raw_text", tier1.skipReason);
        // Picked, it goes there.
        prefs.put(TaiFunction.TIDY_DICTATION.modelKey, "remote/tidy-1");
        LocalTaiVoiceTextPolisher.Plan picked = plan(6);
        assertTrue(picked.remote);
        assertEquals("remote/tidy-1", picked.model);
    }

    @Test
    public void anInstallThatHadTheOnlineStandInKeepsItUntilTheNextChoice() {
        installE2b();
        remoteConfigured = true;
        remotePrefers = false;
        prefs.put(TaiFunctionModels.KEY_TIDY_ONLINE_STAND_IN, TaiFunctionModels.STAND_IN_KEPT);
        LocalTaiVoiceTextPolisher.Plan kept = plan(12);
        assertFalse("the phone's model still tidies", kept.remote);
        assertEquals("and the online one stands in when it has no room", "remote/tidy-1", kept.remoteFallback);
        // Asking for online first does not take the stand-in away.
        remotePrefers = true;
        LocalTaiVoiceTextPolisher.Plan onlineFirst = plan(12);
        assertFalse(onlineFirst.remote);
        assertEquals("remote/tidy-1", onlineFirst.remoteFallback);
        remotePrefers = false;
        // Standing in is not taking over: with the model gone, the text stays as heard.
        installed.clear();
        LocalTaiVoiceTextPolisher.Plan gone = plan(12);
        assertFalse(gone.remote);
        assertNull(gone.remoteFallback);
        // Without the mark there is none.
        installE2b();
        prefs.remove(TaiFunctionModels.KEY_TIDY_ONLINE_STAND_IN);
        assertNull(plan(12).remoteFallback);
    }

    @Test
    public void anOffPickStaysRawTextWhateverTheProvider() {
        installE2b();
        remoteConfigured = true;
        prefs.put(TaiFunction.TIDY_DICTATION.modelKey, TaiFunctionModels.VALUE_OFF);
        LocalTaiVoiceTextPolisher.Plan plan = plan(12);
        assertEquals("raw_text", plan.skipReason);
        assertFalse(plan.remote);
    }

    @Test
    public void rawTextSkipsPolishing() {
        LocalTaiVoiceTextPolisher.Plan plan = plan(6);
        assertEquals("raw_text", plan.skipReason);
        assertEquals("", plan.model);
    }

    @Test
    public void theRequestNamesTheFeatureAndLeavesTheLoadToThePlan() throws Exception {
        JSONObject body = LocalTaiVoiceTextPolisher.request(E2B, "polished", "hello there");
        assertEquals("tidy_dictation", body.getString("function"));
        assertFalse(body.getBoolean("thinking"));
        assertFalse(body.has("speculative_decoding"));
        assertFalse(body.has("accelerator"));
        assertFalse(body.has("context_window"));
        assertEquals(E2B, body.getString("model"));
    }

    @Test
    public void aRemoteRequestCarriesNoneOfTaisOwnFields() throws Exception {
        JSONObject body = LocalTaiVoiceTextPolisher.request("remote/tidy-1", "polished", "hello there");
        assertFalse(body.has("function"));
        assertFalse(body.has("thinking"));
        assertFalse(body.has("speculative_decoding"));
        assertFalse(body.getBoolean("stream"));
        assertEquals("remote/tidy-1", body.getString("model"));
    }
}
