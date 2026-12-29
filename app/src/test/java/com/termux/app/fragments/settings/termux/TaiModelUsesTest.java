package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.ai.TaiDeviceTier;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiFunctionModels;
import com.termux.ai.TaiFunctionModels.ModelInfo;
import com.termux.ai.TaiModelSpec;
import com.termux.ai.TaiPlatformCaps.GpuPath;
import com.termux.ai.TaiTierPolicy;
import com.termux.ai.TaiTierPolicy.Env;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** "Used for" on a model's own page: which switches there are, which are on, and what a tap stores. */
public class TaiModelUsesTest {
    private static final long GIB = 1024L * 1024L * 1024L;
    private static final String E2B = com.termux.ai.TaiModelRegistry.MODEL_GEMMA_4_E2B_IT;
    private static final String E4B = com.termux.ai.TaiModelRegistry.MODEL_GEMMA_4_E4B_IT;
    private static final String WHISPER = TaiTierPolicy.WHISPER_SMALL;

    private final Map<String, String> prefs = new HashMap<>();
    private final Map<String, ModelInfo> installed = new LinkedHashMap<>();

    private final TaiFunctionModels.Remote remote = new TaiFunctionModels.Remote() {
        @Override public boolean configured() { return false; }
        @Override public String modelId() { return ""; }
        @Override public boolean understandsImages() { return false; }
        @Override public boolean prefersRemote() { return false; }
    };

    private TaiFunctionModels models() {
        Env env = new Env(TaiDeviceTier.from(12 * GIB), 12 * GIB, 34, true, true, GpuPath.YES, false);
        TaiFunctionModels.Store store = new TaiFunctionModels.Store() {
            @Override public String get(String key) {
                String value = prefs.get(key);
                return value == null ? "" : value;
            }
            @Override public void put(String key, String value) {
                if (value.isEmpty()) prefs.remove(key);
                else prefs.put(key, value);
            }
        };
        return new TaiFunctionModels(env, store, () -> installed, remote);
    }

    private ModelInfo install(String id, long bytes, String capability) {
        ModelInfo info = new ModelInfo(id, bytes, new HashSet<>(Arrays.asList(capability)), TaiModelSpec.BACKEND_LITERT_LM);
        installed.put(id, info);
        return info;
    }

    private static TaiModelUses.Use use(List<TaiModelUses.Use> uses, TaiFunction function) {
        for (TaiModelUses.Use use : uses) if (use.function == function) return use;
        throw new AssertionError("no switch for " + function);
    }

    private static List<TaiFunction> functions(List<TaiModelUses.Use> uses) {
        List<TaiFunction> out = new ArrayList<>();
        for (TaiModelUses.Use use : uses) out.add(use.function);
        return out;
    }

    /** A chat model has a switch per chat feature. One that runs on it because Automatic chose it is off, and says so. */
    @Test
    public void aSwitchIsOnOnlyForAFeatureTheUserGaveTheModel() {
        ModelInfo e2b = install(E2B, 2400L << 20, TaiModelSpec.CAPABILITY_TEXT_CHAT);
        TaiFunctionModels models = models();
        List<TaiModelUses.Use> uses = TaiModelUses.of(models, e2b, null);
        assertEquals(Arrays.asList(TaiFunction.ASSISTANT, TaiFunction.TIDY_DICTATION, TaiFunction.APP_CATEGORIES), functions(uses));
        TaiModelUses.Use assistant = use(uses, TaiFunction.ASSISTANT);
        assertFalse("nothing was chosen", assistant.on);
        assertTrue("yet Automatic loads it for the Assistant", assistant.automatic);

        // On: the model is the feature's choice.
        models.set(TaiFunction.ASSISTANT, TaiModelUses.pickAfterTap(assistant, E2B));
        assertEquals(E2B, models.pick(TaiFunction.ASSISTANT));
        assistant = use(TaiModelUses.of(models, e2b, null), TaiFunction.ASSISTANT);
        assertTrue(assistant.on);
        assertFalse(assistant.automatic);
        assertFalse("the others were not touched", use(TaiModelUses.of(models, e2b, null), TaiFunction.TIDY_DICTATION).on);

        // Off: the choice goes back to Automatic, which may well load the same model.
        models.set(TaiFunction.ASSISTANT, TaiModelUses.pickAfterTap(assistant, E2B));
        assertEquals("", models.pick(TaiFunction.ASSISTANT));
        assistant = use(TaiModelUses.of(models, e2b, null), TaiFunction.ASSISTANT);
        assertFalse(assistant.on);
        assertTrue(assistant.automatic);
    }

    /** A feature another model was chosen for is off here, and not "in use". */
    @Test
    public void aFeatureGivenToAnotherModelIsOffHere() {
        ModelInfo e2b = install(E2B, 2400L << 20, TaiModelSpec.CAPABILITY_TEXT_CHAT);
        install(E4B, 3400L << 20, TaiModelSpec.CAPABILITY_TEXT_CHAT);
        TaiFunctionModels models = models();
        models.set(TaiFunction.ASSISTANT, E4B);
        TaiModelUses.Use assistant = use(TaiModelUses.of(models, e2b, null), TaiFunction.ASSISTANT);
        assertFalse(assistant.on);
        assertFalse(assistant.automatic);
    }

    /** Dictation has no Automatic: its switch is on while this model takes dictation, and off while Android or another does. */
    @Test
    public void dictationIsOnWhileThisModelTakesIt() {
        ModelInfo whisper = install(WHISPER, 300L << 20, TaiModelSpec.CAPABILITY_SPEECH_TO_TEXT);
        TaiFunctionModels models = models();
        assertEquals(Arrays.asList(TaiFunction.VOICE_TYPING), functions(TaiModelUses.of(models, whisper, WHISPER)));
        assertTrue(use(TaiModelUses.of(models, whisper, WHISPER), TaiFunction.VOICE_TYPING).on);
        assertFalse("Android takes dictation", use(TaiModelUses.of(models, whisper, null), TaiFunction.VOICE_TYPING).on);
        assertFalse("another speech model does", use(TaiModelUses.of(models, whisper, "other"), TaiFunction.VOICE_TYPING).on);
        assertFalse(use(TaiModelUses.of(models, whisper, null), TaiFunction.VOICE_TYPING).automatic);
    }
}
