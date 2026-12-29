package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.ai.TaiDeviceTier;
import com.termux.ai.TaiEvidence;
import com.termux.ai.TaiFeaturePlan;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiFunctionModels;
import com.termux.ai.TaiFunctionModels.ModelInfo;
import com.termux.ai.TaiModelSpec;
import com.termux.ai.TaiResidency;
import com.termux.ai.TaiTierPolicy;
import com.termux.ai.TaiTierPolicy.Env;
import com.termux.ai.TaiPlatformCaps.GpuPath;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What a feature's page lists under "Runs on", and when its processor is a question. */
public class TaiRunsOnLinesTest {
    private static final long GIB = 1024L * 1024L * 1024L;
    private static final String E2B = com.termux.ai.TaiModelRegistry.MODEL_GEMMA_4_E2B_IT;
    private static final String WHISPER = TaiTierPolicy.WHISPER_SMALL;
    private static final TaiFunctionRows.Labels LABELS = TaiFunctionRowsTest.LABELS;

    private final Map<String, String> prefs = new HashMap<>();
    private final Map<String, ModelInfo> installed = new LinkedHashMap<>();
    private boolean remoteConfigured;

    private final TaiFunctionModels.Remote remote = new TaiFunctionModels.Remote() {
        @Override public boolean configured() { return remoteConfigured; }
        @Override public String modelId() { return remoteConfigured ? "gpt-x" : ""; }
        @Override public boolean understandsImages() { return false; }
        @Override public boolean prefersRemote() { return false; }
    };

    private static Env env(int gb, GpuPath gpu) {
        return new Env(TaiDeviceTier.from(gb * GIB), gb * GIB, 34, true, true, gpu, false);
    }

    private TaiFunctionModels models(Env env) {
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

    private void install(String id, long bytes, String... capabilities) {
        Set<String> caps = new HashSet<>(Arrays.asList(capabilities));
        installed.put(id, new ModelInfo(id, bytes, caps, TaiModelSpec.BACKEND_LITERT_LM));
    }

    private List<TaiRunsOnLines.Line> lines(TaiFunction function, Env env, String onlineTitle,
                                            TaiRunsOnLines.Android android, String inUse) {
        return TaiRunsOnLines.of(TaiFunctionPickerModel.build(function, models(env), remote, LABELS), LABELS,
            onlineTitle, android, inUse);
    }

    private static List<String> titles(List<TaiRunsOnLines.Line> lines) {
        List<String> out = new ArrayList<>();
        for (TaiRunsOnLines.Line line : lines) out.add(line.title);
        return out;
    }

    private static TaiRunsOnLines.Line picked(List<TaiRunsOnLines.Line> lines) {
        TaiRunsOnLines.Line found = null;
        for (TaiRunsOnLines.Line line : lines) {
            if (!line.picked) continue;
            assertEquals("one line is the one in use", null, found);
            found = line;
        }
        return found;
    }

    /** Tidy dictation on a small phone with an online model: every way to run it is a line, and none is pressed on the user. */
    @Test
    public void tidyDictationListsAutomaticTheOnlineModelAndRawText() {
        remoteConfigured = true;
        List<TaiRunsOnLines.Line> lines = lines(TaiFunction.TIDY_DICTATION, env(4, GpuPath.YES), "Groq · gpt-x", null, null);
        assertEquals(Arrays.asList("AUTOMATIC_BARE", "Groq · gpt-x", "RAW_TEXT"), titles(lines));
        assertEquals("the online model is named as Settings › AI names it, and says where it is", "ONLINE", lines.get(1).summary);
        assertEquals("remote/gpt-x", lines.get(1).value);
        assertEquals("RAW_TEXT_LINE", lines.get(2).summary);
        assertEquals("nothing was picked: Automatic stands", "", picked(lines).value);
        prefs.put(TaiFunction.TIDY_DICTATION.modelKey, "remote/gpt-x");
        assertEquals("remote/gpt-x", picked(lines(TaiFunction.TIDY_DICTATION, env(4, GpuPath.YES), "Groq · gpt-x", null, null)).value);
    }

    /** Automatic says under its name what it would use now; a model on the phone says where it is and how it fits. */
    @Test
    public void automaticNamesItsChoiceAndAModelSaysLocalAndItsFit() {
        install(E2B, 2L * GIB, TaiModelSpec.CAPABILITY_TEXT_CHAT);
        List<TaiRunsOnLines.Line> lines = lines(TaiFunction.ASSISTANT, env(12, GpuPath.YES), null, null, null);
        assertEquals(Arrays.asList("AUTOMATIC_BARE", E2B), titles(lines));
        assertEquals(E2B, lines.get(0).summary);
        assertTrue(lines.get(1).summary, lines.get(1).summary.startsWith("LOCAL · FIT_"));
        assertEquals(TaiRunsOnLines.Kind.PICK, lines.get(1).kind);
        assertEquals(E2B, lines.get(1).value);
    }

    /** A model big enough to close background apps carries that on a line of its own. */
    @Test
    public void aLargeModelWarnsAboutBackgroundApps() {
        install(E2B, 3L * GIB, TaiModelSpec.CAPABILITY_TEXT_CHAT);
        List<TaiRunsOnLines.Line> lines = lines(TaiFunction.ASSISTANT, env(8, GpuPath.YES), null, null, null);
        assertTrue(lines.get(1).summary, lines.get(1).summary.endsWith("\nBACKGROUND_WARNING"));
    }

    /** Dictation's list is its speech models and Android: no Automatic, and the tick is on what takes dictation. */
    @Test
    public void dictationIsAModelOrAndroid() {
        TaiRunsOnLines.Android inUse = new TaiRunsOnLines.Android("Android", "its own service", true);
        List<TaiRunsOnLines.Line> none = lines(TaiFunction.VOICE_TYPING, env(4, GpuPath.YES), null, inUse, null);
        assertEquals(Collections.singletonList("Android"), titles(none));
        assertEquals(TaiRunsOnLines.Kind.ANDROID, picked(none).kind);

        install(WHISPER, 300L << 20, TaiModelSpec.CAPABILITY_SPEECH_TO_TEXT);
        TaiRunsOnLines.Android offered = new TaiRunsOnLines.Android("Android", "its own service", false);
        List<TaiRunsOnLines.Line> model = lines(TaiFunction.VOICE_TYPING, env(4, GpuPath.YES), null, offered, WHISPER);
        assertEquals(Arrays.asList(WHISPER, "Android"), titles(model));
        assertEquals("the model a dictation loads, though nothing was picked", WHISPER, picked(model).value);
        assertEquals("with the model here, Android chosen still has the tick", TaiRunsOnLines.Kind.ANDROID,
            picked(lines(TaiFunction.VOICE_TYPING, env(4, GpuPath.YES), null, inUse, WHISPER)).kind);
    }

    /** App categories can be switched off there; Search by meaning has only models. */
    @Test
    public void theWithoutModelChoiceIsListedWhereAFeatureHasOne() {
        assertEquals(Arrays.asList("AUTOMATIC_BARE", "OFF"),
            titles(lines(TaiFunction.APP_CATEGORIES, env(12, GpuPath.YES), null, null, null)));
        assertEquals("off needs no explaining", "", lines(TaiFunction.APP_CATEGORIES, env(12, GpuPath.YES), null, null, null).get(1).summary);
        assertEquals(Collections.singletonList("AUTOMATIC_BARE"),
            titles(lines(TaiFunction.EMBEDDINGS, env(12, GpuPath.YES), null, null, null)));
    }

    /** Automatic with nothing to load says what is missing, as Settings › AI words it. */
    @Test
    public void automaticWithNothingToLoadSaysWhatIsMissing() {
        assertEquals("NEEDS_MODEL", lines(TaiFunction.EMBEDDINGS, env(12, GpuPath.YES), null, null, null).get(0).summary);
        assertEquals("NEEDS_MODEL", lines(TaiFunction.ASSISTANT, env(12, GpuPath.YES), null, null, null).get(0).summary);
        assertEquals("NEEDS_VOICE", lines(TaiFunction.READ_ALOUD, env(12, GpuPath.YES), null, null, null).get(0).summary);
        assertEquals("a feature that works without one says how", "RAW_TEXT",
            lines(TaiFunction.TIDY_DICTATION, env(4, GpuPath.YES), null, null, null).get(0).summary);
    }

    /** The processor is a question only for a chat feature that a model of this phone's runs, on a phone with a GPU path. */
    @Test
    public void theProcessorIsOfferedOnlyWhereItHasASay() {
        Env gpu = env(12, GpuPath.YES);
        assertTrue("nothing to run it: no processor", processors(TaiFunction.ASSISTANT, gpu).isEmpty());
        install(E2B, 2L * GIB, TaiModelSpec.CAPABILITY_TEXT_CHAT);
        assertEquals(Arrays.asList(TaiTierPolicy.ACCEL_CPU, TaiTierPolicy.ACCEL_GPU), processors(TaiFunction.ASSISTANT, gpu));
        assertTrue("the CPU would be the only choice", processors(TaiFunction.ASSISTANT, env(12, GpuPath.NO)).isEmpty());
        prefs.put(TaiFunction.ASSISTANT.modelKey, "remote/gpt-x");
        remoteConfigured = true;
        assertTrue("the service answers, not this phone", processors(TaiFunction.ASSISTANT, gpu).isEmpty());
        install(WHISPER, 300L << 20, TaiModelSpec.CAPABILITY_SPEECH_TO_TEXT);
        assertFalse("a speech model's processor is its own row's", !processors(TaiFunction.VOICE_TYPING, gpu).isEmpty());
    }

    private List<String> processors(TaiFunction function, Env env) {
        TaiFunctionModels models = models(env);
        TaiFeaturePlan plan = TaiFeaturePlan.of(function, models, TaiEvidence.NONE,
            Collections.<TaiResidency.Entry>emptyList(), 0L, false);
        return TaiRunsOnLines.processors(function, plan, env);
    }

    /** The processor shown as chosen is the plan's, else the tier's default. */
    @Test
    public void theShownProcessorIsThePlansElseTheTiersDefault() {
        assertEquals(TaiTierPolicy.ACCEL_CPU, TaiRunsOnLines.shownProcessor(TaiTierPolicy.ACCEL_CPU, env(12, GpuPath.YES)));
        assertEquals(TaiTierPolicy.ACCEL_GPU, TaiRunsOnLines.shownProcessor(null, env(12, GpuPath.YES)));
        assertEquals(TaiTierPolicy.ACCEL_CPU, TaiRunsOnLines.shownProcessor("", env(12, GpuPath.UNKNOWN)));
    }
}
