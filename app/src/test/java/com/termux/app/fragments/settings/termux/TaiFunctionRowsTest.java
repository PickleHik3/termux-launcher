package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.ai.TaiDeviceTier;
import com.termux.ai.TaiEvidence;
import com.termux.ai.TaiFeaturePlan;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiFunctionModels;
import com.termux.ai.TaiFunctionModels.ModelInfo;
import com.termux.ai.TaiModelCatalog;
import com.termux.ai.TaiModelRegistry;
import com.termux.ai.TaiModelSpec;
import com.termux.ai.TaiPlatformCaps.GpuPath;
import com.termux.ai.TaiResidency;
import com.termux.ai.TaiTierPolicy;
import com.termux.ai.TaiTierPolicy.Env;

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

/**
 * The Model Centre's wording rules (tai-device-tiers spec §4.2): the device line, the text of a
 * function row for each kind of resolution, "Used by" and the delete fallback, the fit lines and the
 * Get models grouping. Pure: a fake store, a fake installed set and a fake Labels that prints the
 * message names, so the tests read the decision and not the English.
 */
public class TaiFunctionRowsTest {
    private static final long GIB = 1024L * 1024L * 1024L;
    private static final String E2B = TaiModelRegistry.MODEL_GEMMA_4_E2B_IT;
    private static final String E4B = TaiModelRegistry.MODEL_GEMMA_4_E4B_IT;
    private static final long E2B_BYTES = 2_588_147_712L;
    private static final long E4B_BYTES = 3_659_530_240L;

    /** Prints "MSG[args]"; function names are the enum names, a model's name is its id without {@code -vision}. */
    static final TaiFunctionRows.Labels LABELS = new TaiFunctionRows.Labels() {
        @Override public String text(TaiFunctionRows.Msg msg, Object... args) {
            return args.length == 0 ? msg.name() : msg.name() + Arrays.toString(args);
        }

        @Override public String functionName(TaiFunction function) {
            return function.name();
        }

        @Override public String modelName(String modelId) {
            return TaiFunctionRows.stripVision(modelId);
        }
    };

    /** The rows' plans with no measurements on this phone. */
    static final TaiFunctionRows.Planner PLANNER = (function, models) -> TaiFeaturePlan.of(function, models,
        TaiEvidence.NONE, Collections.<TaiResidency.Entry>emptyList(), 0L, false);

    private static TaiFeaturePlan plan(TaiFunctionModels models, TaiFunction function) {
        return PLANNER.plan(function, models);
    }

    private final Map<String, String> prefs = new HashMap<>();
    private final Map<String, ModelInfo> installed = new LinkedHashMap<>();
    private boolean remoteConfigured;
    private boolean remoteImages;

    private static Env env(int gb, int sdk, GpuPath gpu) {
        return new Env(TaiDeviceTier.from(gb * GIB), gb * GIB, sdk, true, true, gpu, false);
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
        TaiFunctionModels.Remote remote = new TaiFunctionModels.Remote() {
            @Override public boolean configured() { return remoteConfigured; }
            @Override public String modelId() { return remoteConfigured ? "gpt-x" : ""; }
            @Override public boolean understandsImages() { return remoteImages; }
            @Override public boolean prefersRemote() { return false; }
        };
        return new TaiFunctionModels(env, store, () -> installed, remote);
    }

    private static Set<String> caps(String... names) {
        return new HashSet<>(Arrays.asList(names));
    }

    private void install(String id, long bytes, String... capabilities) {
        installed.put(id, new ModelInfo(id, bytes, caps(capabilities), TaiModelSpec.BACKEND_LITERT_LM));
    }

    private void installGemma() {
        install(E2B, E2B_BYTES, TaiModelSpec.CAPABILITY_TEXT_CHAT, TaiModelSpec.CAPABILITY_IMAGE_INPUT);
        install(E4B, E4B_BYTES, TaiModelSpec.CAPABILITY_TEXT_CHAT, TaiModelSpec.CAPABILITY_IMAGE_INPUT);
    }

    private static TaiFunctionRows.CatalogItem item(String id, long bytes, String backend, String... capabilities) {
        return new TaiFunctionRows.CatalogItem(new ModelInfo(id, bytes, caps(capabilities), backend));
    }

    private static List<TaiFunctionRows.CatalogItem> catalogue() {
        String lite = TaiModelSpec.BACKEND_LITERT_LM;
        return Arrays.asList(
            item(E2B, E2B_BYTES, lite, TaiModelSpec.CAPABILITY_TEXT_CHAT, TaiModelSpec.CAPABILITY_IMAGE_INPUT),
            item(E4B, E4B_BYTES, lite, TaiModelSpec.CAPABILITY_TEXT_CHAT, TaiModelSpec.CAPABILITY_IMAGE_INPUT),
            item(TaiTierPolicy.WHISPER_SMALL, 300L << 20, lite, TaiModelSpec.CAPABILITY_SPEECH_TO_TEXT),
            item(TaiModelCatalog.KITTEN_TTS_NANO_ID, 90L << 20, lite, TaiModelSpec.CAPABILITY_TEXT_TO_SPEECH),
            item(TaiModelCatalog.EMBEDDING_GEMMA_300M_ID, 175L << 20, lite, TaiModelSpec.CAPABILITY_TEXT_EMBEDDINGS),
            // Retired vision tools: never shown anywhere in the Centre.
            item("depth-anything-3-small", 55L << 20, lite, TaiModelSpec.CAPABILITY_DEPTH_ESTIMATION),
            item("u2net", 170L << 20, lite, TaiModelSpec.CAPABILITY_SUBJECT_SEGMENTATION),
            // An image-generation entry: never shown anywhere in the Centre (spec §3.6).
            item("sd-turbo", 2L * GIB, TaiModelSpec.BACKEND_MNN_DIFFUSION, TaiModelSpec.CAPABILITY_IMAGE_GENERATION));
    }

    // ----------------------------------------------------------------------------------- header

    @Test
    public void theDeviceLineNamesTierRamSocAndAndroid() {
        assertEquals("Tier 2 · 12 GB · Snapdragon 8+ Gen 1 · Android 16",
            TaiFunctionRows.deviceLine("Tier 2", env(12, 36, GpuPath.YES), "Snapdragon 8+ Gen 1", "16"));
        // A part the phone does not know is left out, not printed empty.
        assertEquals("Tier 1 · 6 GB · Android 14", TaiFunctionRows.deviceLine("Tier 1", env(6, 34, GpuPath.YES), " ", "14"));
        assertEquals("Tier 3 · 16 GB", TaiFunctionRows.deviceLine("Tier 3", env(16, 34, GpuPath.YES), null, null));
    }

    // ------------------------------------------------------------------------------ row text

    @Test
    public void anAutomaticModelNamesItselfAndWhereItRuns() {
        installGemma();
        assertEquals("AUTOMATIC[" + E2B + "] · GPU",
            TaiFunctionRows.summary(plan(models(env(12, 34, GpuPath.YES)), TaiFunction.ASSISTANT), LABELS));
        // No GPU path at all: the CPU.
        assertEquals("AUTOMATIC[" + E2B + "] · CPU",
            TaiFunctionRows.summary(plan(models(env(12, 34, GpuPath.NO)), TaiFunction.ASSISTANT), LABELS));
    }

    @Test
    public void aPickShowsTheModelAndWhereItRunsWithoutTheAutomaticWord() {
        installGemma();
        TaiFunctionModels models = models(env(12, 34, GpuPath.YES));
        models.set(TaiFunction.ASSISTANT, E4B);
        models.setAcceleratorPick(TaiFunction.ASSISTANT, "cpu");
        assertEquals(E4B + " · CPU", TaiFunctionRows.summary(plan(models, TaiFunction.ASSISTANT), LABELS));
    }

    @Test
    public void aFunctionWithoutAModelSaysRawTextOrOff() {
        TaiFunctionModels tier1 = models(env(6, 34, GpuPath.YES));
        assertEquals("RAW_TEXT", TaiFunctionRows.summary(plan(tier1, TaiFunction.TIDY_DICTATION), LABELS));
        assertEquals("OFF", TaiFunctionRows.summary(plan(tier1, TaiFunction.APP_CATEGORIES), LABELS));
        // A pick of "off" reads the same way.
        TaiFunctionModels pong = models(env(12, 34, GpuPath.YES));
        installGemma();
        pong.set(TaiFunction.APP_CATEGORIES, TaiFunctionModels.VALUE_OFF);
        assertEquals("OFF", TaiFunctionRows.summary(plan(pong, TaiFunction.APP_CATEGORIES), LABELS));
    }

    @Test
    public void aFunctionWithNothingUsableSaysNotSet() {
        // Tier 1 has no assistant by default, and nothing is installed.
        assertEquals("NOT_SET", TaiFunctionRows.summary(plan(models(env(6, 34, GpuPath.YES)), TaiFunction.ASSISTANT), LABELS));
        // Tier 2 with no model installed: Automatic's model is missing, the chain too.
        assertEquals("NOT_SET", TaiFunctionRows.summary(plan(models(env(12, 34, GpuPath.YES)), TaiFunction.EMBEDDINGS), LABELS));
    }

    @Test
    public void aRemotePickNamesTheRemoteModel() {
        installGemma();
        remoteConfigured = true;
        TaiFunctionModels models = models(env(12, 34, GpuPath.YES));
        models.set(TaiFunction.ASSISTANT, "remote/gpt-x");
        assertEquals("REMOTE[gpt-x]", TaiFunctionRows.summary(plan(models, TaiFunction.ASSISTANT), LABELS));
    }

    // ------------------------------------------------------------------------- where a function runs

    @Test
    public void aRowSaysWhereItsFunctionRuns() {
        TaiFunctionModels models = models(env(12, 34, GpuPath.YES));
        assertEquals(TaiFunctionRows.RunsOn.NOT_SET, TaiFunctionRows.runsOn(plan(models, TaiFunction.ASSISTANT)));
        assertEquals("nothing to explain", "", TaiFunctionRows.reason(plan(models, TaiFunction.ASSISTANT), LABELS));
        assertEquals(TaiFunctionRows.RunsOn.OFF, TaiFunctionRows.runsOn(plan(models, TaiFunction.APP_CATEGORIES)));
        installGemma();
        assertEquals(TaiFunctionRows.RunsOn.LOCAL, TaiFunctionRows.runsOn(plan(models, TaiFunction.ASSISTANT)));
        remoteConfigured = true;
        models.set(TaiFunction.ASSISTANT, "remote/gpt-x");
        assertEquals(TaiFunctionRows.RunsOn.ONLINE, TaiFunctionRows.runsOn(plan(models, TaiFunction.ASSISTANT)));
        assertEquals("only what was picked", TaiFunctionRows.RunsOn.LOCAL,
            TaiFunctionRows.runsOn(plan(models, TaiFunction.APP_CATEGORIES)));
    }

    /** A model's line on Settings › AI: where it is, its size when known, what uses it when anything does. */
    @Test
    public void aModelsLineSaysWhereItIsItsSizeAndWhatUsesIt() {
        assertEquals("Local · 99 MB · Dictation",
            TaiFunctionRows.modelSummary("Local", "99 MB", Arrays.asList("Dictation")));
        assertEquals("Local · 2.4 GB", TaiFunctionRows.modelSummary("Local", "2.4 GB", Arrays.<String>asList()));
        assertEquals("Online · Assistant, Tidy dictation",
            TaiFunctionRows.modelSummary("Online", "", Arrays.asList("Assistant", "Tidy dictation")));
        assertEquals("Online", TaiFunctionRows.modelSummary("Online", "", Arrays.<String>asList()));
    }

    /** Settings › AI lists up to five models as they come; past that, the ones in use and no more than five. */
    @Test
    public void theHubListsFiveModelsAndPutsTheOnesInUseFirst() {
        List<TaiFunctionRows.ModelLine> all = new ArrayList<>();
        for (String key : Arrays.asList("a", "b", "c", "d", "e")) all.add(new TaiFunctionRows.ModelLine(key, key, "", false));
        assertEquals("five: as they come", all, TaiFunctionRows.hubModels(all));
        all.add(new TaiFunctionRows.ModelLine("f", "f", "", true));
        List<TaiFunctionRows.ModelLine> shown = TaiFunctionRows.hubModels(all);
        assertEquals(TaiFunctionRows.HUB_MODELS, shown.size());
        assertEquals("the one in use is not the one left out", "f", shown.get(0).key);
        assertEquals("a", shown.get(1).key);
    }

    /** The hub's word: Off is a choice; a feature that is on with nothing to run on says what it needs. */
    @Test
    public void aFeatureWithNothingToRunOnSaysWhatItNeeds() {
        TaiFunctionModels models = models(env(12, 34, GpuPath.YES));
        assertEquals(TaiFunctionRows.State.NEEDS_MODEL, TaiFunctionRows.state(models, plan(models, TaiFunction.ASSISTANT), false, false));
        assertEquals("the text goes in as it was said: dictation works, so nothing is asked for", TaiFunctionRows.State.RAW_TEXT,
            TaiFunctionRows.state(models, plan(models, TaiFunction.TIDY_DICTATION), false, false));
        assertEquals(TaiFunctionRows.State.NEEDS_VOICE, TaiFunctionRows.state(models, plan(models, TaiFunction.READ_ALOUD), false, false));
        assertEquals("stays off until there is a model", TaiFunctionRows.State.OFF,
            TaiFunctionRows.state(models, plan(models, TaiFunction.APP_CATEGORIES), false, false));
        assertEquals("its own switch", TaiFunctionRows.State.OFF,
            TaiFunctionRows.state(models, plan(models, TaiFunction.TIDY_DICTATION), true, false));
        assertEquals(TaiFunctionRows.State.ANDROID, TaiFunctionRows.state(models, plan(models, TaiFunction.VOICE_TYPING), false, true));
        installGemma();
        assertEquals(TaiFunctionRows.State.LOCAL, TaiFunctionRows.state(models, plan(models, TaiFunction.ASSISTANT), false, false));
        assertEquals("a switch that is off says so over any model", TaiFunctionRows.State.OFF,
            TaiFunctionRows.state(models, plan(models, TaiFunction.ASSISTANT), true, false));
    }

    /** Tidy dictation that passes the text on as said is Off, whoever chose that; it never asks for a model. */
    @Test
    public void tidyDictationNeverAsksForAModel() {
        TaiFunctionModels small = models(env(4, 34, GpuPath.YES));
        assertEquals("a small phone with nothing on it: text goes in as heard, and nothing is asked for",
            TaiFunctionRows.State.RAW_TEXT,
            TaiFunctionRows.state(small, plan(small, TaiFunction.TIDY_DICTATION), false, false));
        installGemma();
        assertEquals("its tier leaves the model at hand alone", TaiFunctionRows.State.RAW_TEXT,
            TaiFunctionRows.state(small, plan(small, TaiFunction.TIDY_DICTATION), false, false));
        TaiFunctionModels big = models(env(12, 34, GpuPath.YES));
        big.set(TaiFunction.TIDY_DICTATION, TaiFunctionModels.VALUE_OFF);
        assertEquals("the user's own pick", TaiFunctionRows.State.RAW_TEXT,
            TaiFunctionRows.state(big, plan(big, TaiFunction.TIDY_DICTATION), false, false));
        assertEquals("its own switch off is off", TaiFunctionRows.State.OFF,
            TaiFunctionRows.state(big, plan(big, TaiFunction.TIDY_DICTATION), true, false));
    }

    /** Use first is a question only while an online and a local model can both answer something. */
    @Test
    public void useFirstNeedsBothToAnswer() {
        TaiFunctionModels models = models(env(12, 34, GpuPath.YES));
        installGemma();
        assertFalse("no online model", TaiFunctionRows.bothCanAnswer(models));
        remoteConfigured = true;
        assertTrue(TaiFunctionRows.bothCanAnswer(models));
        installed.clear();
        assertFalse("nothing on the phone the online model's features could use",
            TaiFunctionRows.bothCanAnswer(models));
    }

    /**
     * The words follow what a load does: the plan's accelerator and its reason, so a measurement on
     * this phone shows, not the tier's default.
     */
    @Test
    public void theWordsReadTheFeatureLoadPlan() {
        installGemma();
        TaiFunctionModels models = models(env(12, 34, GpuPath.YES));
        TaiFeaturePlan sorting = plan(models, TaiFunction.APP_CATEGORIES);
        assertEquals("AUTOMATIC[" + E2B + "] · GPU", TaiFunctionRows.summary(sorting, LABELS));
        assertEquals("PLAN_REASON_DEFAULT", TaiFunctionRows.reason(sorting, LABELS));
        // Voice typing and the others run on the CPU and say only their model.
        install(TaiTierPolicy.WHISPER_SMALL, 300L << 20, TaiModelSpec.CAPABILITY_SPEECH_TO_TEXT);
        assertEquals("AUTOMATIC[" + TaiTierPolicy.WHISPER_SMALL + "]",
            TaiFunctionRows.summary(plan(models, TaiFunction.VOICE_TYPING), LABELS));

        // The GPU failed to load E2B on this phone: CPU, measured, as a load would run.
        TaiEvidence.InMemory failed = new TaiEvidence.InMemory().failure(E2B, TaiModelSpec.BACKEND_LITERT_LM, "gpu");
        sorting = TaiFeaturePlan.of(TaiFunction.APP_CATEGORIES, models, failed,
            Collections.<TaiResidency.Entry>emptyList(), 0L, false);
        assertEquals("AUTOMATIC[" + E2B + "] · CPU", TaiFunctionRows.summary(sorting, LABELS));
        assertEquals("PLAN_REASON_MEASURED", TaiFunctionRows.reason(sorting, LABELS));

        // A pick reads as the user's choice; a measured speed-up joins the line.
        models.set(TaiFunction.ASSISTANT, E2B);
        models.setAcceleratorPick(TaiFunction.ASSISTANT, "cpu");
        assertEquals("PLAN_REASON_PICK", TaiFunctionRows.reason(plan(models, TaiFunction.ASSISTANT), LABELS));
        models.setAcceleratorPick(TaiFunction.ASSISTANT, "");
        TaiEvidence.InMemory bench = new TaiEvidence.InMemory()
            .chat(new TaiEvidence.ChatResult(E2B, TaiModelSpec.BACKEND_LITERT_LM, "gpu", false, 20.0, true))
            .chat(new TaiEvidence.ChatResult(E2B, TaiModelSpec.BACKEND_LITERT_LM, "cpu", false, 10.0, true));
        assertEquals(E2B + " · GPU · PLAN_FASTER[2.0]", TaiFunctionRows.summary(TaiFeaturePlan.of(TaiFunction.ASSISTANT,
            models, bench, Collections.<TaiResidency.Entry>emptyList(), 0L, false), LABELS));
    }

    // ------------------------------------------------------------------------ used by, delete

    @Test
    public void usedByNamesEachFunctionOnceAndIsEmptyForAnUnusedModel() {
        assertEquals("USED_BY[ASSISTANT, TIDY_DICTATION]", TaiFunctionRows.usedByLine(
            Arrays.asList(TaiFunction.ASSISTANT, TaiFunction.TIDY_DICTATION), LABELS));
        assertEquals("", TaiFunctionRows.usedByLine(Collections.<TaiFunction>emptyList(), LABELS));
    }

    @Test
    public void aUsedModelsDeleteWarningNamesEachFunctionAndWhatItFallsBackTo() {
        installGemma();
        TaiFunctionModels models = models(env(12, 34, GpuPath.YES));
        models.set(TaiFunction.ASSISTANT, E4B);
        String warning = TaiFunctionRows.deleteWarning(models, PLANNER, E4B, LABELS);
        // E4B is the pick for the assistant only (categories use E2B on Tier 2).
        assertTrue(warning, warning.startsWith("DELETE_IN_USE["));
        assertTrue(warning, warning.contains("DELETE_LINE[ASSISTANT, AUTOMATIC[" + E2B + "] · GPU]"));
        assertFalse(warning, warning.contains("DELETE_LINE[APP_CATEGORIES"));
    }

    @Test
    public void aFunctionWithNoFallbackSaysNotSetInTheDeleteWarning() {
        install(E2B, E2B_BYTES, TaiModelSpec.CAPABILITY_TEXT_CHAT);
        TaiFunctionModels models = models(env(12, 34, GpuPath.YES));
        String warning = TaiFunctionRows.deleteWarning(models, PLANNER, E2B, LABELS);
        assertTrue(warning, warning.contains("DELETE_LINE[ASSISTANT, NOT_SET]"));
    }

    @Test
    public void anUnusedModelHasNoDeleteWarning() {
        install("imported", GIB, TaiModelSpec.CAPABILITY_TEXT_CHAT);
        installGemma();
        // Imported chat models serve the chat functions only when picked; nothing is picked here.
        assertEquals("", TaiFunctionRows.deleteWarning(models(env(12, 34, GpuPath.YES)), PLANNER, "imported", LABELS));
    }

    // ------------------------------------------------------------------------------------- fit

    @Test
    public void fitLinesFollowTheTiersOffer() {
        // 12 GB: E2B is ticked and fits; E4B is only suggested and, at 30 % of the RAM, wants room.
        Env pong = env(12, 34, GpuPath.YES);
        assertEquals(TaiFunctionRows.Fit.FITS, TaiFunctionRows.fit(pong, E2B, E2B_BYTES));
        assertEquals(TaiFunctionRows.Fit.ROOM, TaiFunctionRows.fit(pong, E4B, E4B_BYTES));
        // Tier 1 lists both as made for bigger phones.
        Env small = env(6, 34, GpuPath.YES);
        assertEquals(TaiFunctionRows.Fit.BIGGER, TaiFunctionRows.fit(small, E2B, E2B_BYTES));
        // A model the policy does not name has no line, and the -vision file is the same model.
        assertEquals(TaiFunctionRows.Fit.NONE, TaiFunctionRows.fit(pong, "imported", GIB));
        assertEquals(TaiFunctionRows.Fit.FITS, TaiFunctionRows.fit(pong, E2B + "-vision", E2B_BYTES));
    }

    @Test
    public void tierOneSuggestsNoChatModel() {
        Env small = env(6, 34, GpuPath.YES);
        assertFalse(TaiFunctionRows.suggested(small, E2B, true));
        assertFalse(TaiFunctionRows.suggested(small, E4B, true));
        // A speech model is still suggested there.
        assertTrue(TaiFunctionRows.suggested(small, com.termux.ai.TinyAsrPacks.MODEL_ID, false));
        assertTrue(TaiFunctionRows.suggested(env(12, 34, GpuPath.YES), E2B, true));
    }

    // ------------------------------------------------------------------------------ get models

    @Test
    public void getModelsGroupsTheCatalogueInOrderAndNeverShowsImageGeneration() {
        Map<TaiFunctionRows.Group, List<TaiFunctionRows.GetEntry>> groups =
            TaiFunctionRows.getModels(env(12, 34, GpuPath.YES), catalogue(), Collections.<String>emptySet());
        assertEquals(Arrays.asList(TaiFunctionRows.Group.ASSISTANTS, TaiFunctionRows.Group.SPEECH,
            TaiFunctionRows.Group.VOICE_OUTPUT, TaiFunctionRows.Group.SEARCH),
            new ArrayList<>(groups.keySet()));
        List<String> ids = new ArrayList<>();
        for (List<TaiFunctionRows.GetEntry> list : groups.values()) {
            for (TaiFunctionRows.GetEntry entry : list) ids.add(entry.item.info.id);
        }
        assertFalse(ids.contains("sd-turbo"));
        assertEquals(Arrays.asList(E2B, E4B), idsOf(groups.get(TaiFunctionRows.Group.ASSISTANTS)));
        // A leftover vision tool model is in the list but never shown.
        assertFalse(ids.contains("depth-anything-3-small"));
        assertFalse(ids.contains("u2net"));
    }

    @Test
    public void threeSpeechModelsAreOfferedOnEveryPhone() {
        List<TaiFunctionRows.CatalogItem> whole = new ArrayList<>();
        for (com.termux.ai.TaiModelCatalog.CatalogEntry entry : com.termux.ai.TaiModelCatalog.speechEntries().values()) {
            whole.add(new TaiFunctionRows.CatalogItem(new ModelInfo(entry.modelId, entry.sizeBytes, entry.capabilities, entry.backend)));
        }
        for (Env env : new Env[] {env(4, 34, GpuPath.YES), env(12, 34, GpuPath.YES)}) {
            assertEquals(new HashSet<>(Arrays.asList(com.termux.ai.TinyAsrPacks.MODEL_ID,
                com.termux.ai.TaiModelCatalog.PARAKEET_REDUX_ID, "whisper-acft-small")),
                new HashSet<>(idsOf(TaiFunctionRows.getModels(env, whole, Collections.<String>emptySet())
                    .get(TaiFunctionRows.Group.SPEECH))));
        }
    }

    /** The list obeys the policy: a phone whose processor can't run Phonon is offered KittenTTS alone. */
    @Test
    public void aVoiceThisPhoneCannotRunIsNotListed() {
        List<TaiFunctionRows.CatalogItem> voices = new ArrayList<>();
        for (String id : Arrays.asList(com.termux.ai.TaiModelCatalog.KITTEN_TTS_NANO_ID, com.termux.ai.TaiModelCatalog.PHONON_TTS_ID)) {
            com.termux.ai.TaiModelCatalog.CatalogEntry entry = com.termux.ai.TaiModelCatalog.get(id);
            voices.add(new TaiFunctionRows.CatalogItem(new ModelInfo(id, entry.sizeBytes, entry.capabilities, entry.backend)));
        }
        Env env = env(8, 34, GpuPath.YES);
        assertEquals(Arrays.asList(com.termux.ai.TaiModelCatalog.KITTEN_TTS_NANO_ID, com.termux.ai.TaiModelCatalog.PHONON_TTS_ID),
            idsOf(TaiFunctionRows.getModels(env.withPhonon(true), voices, Collections.<String>emptySet()).get(TaiFunctionRows.Group.VOICE_OUTPUT)));
        assertEquals(Collections.singletonList(com.termux.ai.TaiModelCatalog.KITTEN_TTS_NANO_ID),
            idsOf(TaiFunctionRows.getModels(env.withPhonon(false), voices, Collections.<String>emptySet()).get(TaiFunctionRows.Group.VOICE_OUTPUT)));
    }

    /** Add a model lists what the policy suggests on this phone first, then the rest, each in the groups' order. */
    @Test
    public void addAModelShelvesWhatIsSuggestedAheadOfTheRest() {
        Map<TaiFunctionRows.Shelf, List<TaiFunctionRows.GetEntry>> big = TaiFunctionRows.shelves(
            TaiFunctionRows.getModels(env(12, 34, GpuPath.YES), catalogue(), Collections.<String>emptySet()));
        List<String> suggested = idsOf(big.get(TaiFunctionRows.Shelf.SUGGESTED));
        List<String> also = idsOf(big.get(TaiFunctionRows.Shelf.ALSO));
        assertEquals("the tier's own chat model leads what is suggested", E2B, suggested.get(0));
        for (TaiFunctionRows.GetEntry entry : big.get(TaiFunctionRows.Shelf.SUGGESTED)) assertTrue(entry.suggested);
        for (TaiFunctionRows.GetEntry entry : big.get(TaiFunctionRows.Shelf.ALSO)) assertFalse(entry.suggested);
        Set<String> all = new HashSet<>(suggested);
        all.addAll(also);
        assertEquals("every model is on one shelf", suggested.size() + also.size(), all.size());
        // On a 4 GB phone no chat model is suggested: both wait under Also available.
        Map<TaiFunctionRows.Shelf, List<TaiFunctionRows.GetEntry>> small = TaiFunctionRows.shelves(
            TaiFunctionRows.getModels(env(4, 34, GpuPath.YES), catalogue(), Collections.<String>emptySet()));
        assertFalse(idsOf(small.get(TaiFunctionRows.Shelf.SUGGESTED)).contains(E2B));
        assertTrue(idsOf(small.get(TaiFunctionRows.Shelf.ALSO)).containsAll(Arrays.asList(E2B, E4B)));
        // With nothing left to get, both shelves are there and empty.
        assertTrue(TaiFunctionRows.shelves(new java.util.EnumMap<TaiFunctionRows.Group, List<TaiFunctionRows.GetEntry>>(
            TaiFunctionRows.Group.class)).get(TaiFunctionRows.Shelf.SUGGESTED).isEmpty());
    }

    @Test
    public void installedAndDownloadingModelsAreLeftOutAndEmptyGroupsAreAbsent() {
        Set<String> skip = new HashSet<>(Arrays.asList(E2B, E4B));
        Map<TaiFunctionRows.Group, List<TaiFunctionRows.GetEntry>> groups =
            TaiFunctionRows.getModels(env(12, 34, GpuPath.YES), catalogue(), skip);
        assertFalse(groups.containsKey(TaiFunctionRows.Group.ASSISTANTS));
    }

    @Test
    public void tierTwoMarksTheLlmItsTiersAutomaticAsSuggested() {
        Map<TaiFunctionRows.Group, List<TaiFunctionRows.GetEntry>> groups =
            TaiFunctionRows.getModels(env(12, 34, GpuPath.YES), catalogue(), Collections.<String>emptySet());
        List<TaiFunctionRows.GetEntry> assistants = groups.get(TaiFunctionRows.Group.ASSISTANTS);
        assertTrue(assistants.get(0).suggested);
        assertEquals(TaiFunctionRows.Fit.FITS, assistants.get(0).fit);
        assertEquals(TaiFunctionRows.Fit.ROOM, assistants.get(1).fit);
    }

    @Test
    public void noUsableBackendMeansNothingToGet() {
        Env none = new Env(TaiDeviceTier.TIER_2, 12 * GIB, 34, false, false, GpuPath.NO, false);
        assertTrue(TaiFunctionRows.getModels(none, catalogue(), Collections.<String>emptySet()).isEmpty());
    }

    @Test
    public void forLineListsWhatAModelCanServeAndAVisionToolServesNothing() {
        Env pong = env(12, 34, GpuPath.YES);
        ModelInfo gemma = new ModelInfo(E2B, E2B_BYTES, caps(TaiModelSpec.CAPABILITY_TEXT_CHAT, TaiModelSpec.CAPABILITY_IMAGE_INPUT),
            TaiModelSpec.BACKEND_LITERT_LM);
        assertEquals("TURNS_ON[ASSISTANT, TIDY_DICTATION, APP_CATEGORIES]", TaiFunctionRows.forLine(pong, gemma, LABELS));
        ModelInfo cutout = new ModelInfo("u2net", 1L, caps(TaiModelSpec.CAPABILITY_SUBJECT_SEGMENTATION),
            TaiModelSpec.BACKEND_LITERT_LM);
        assertEquals("", TaiFunctionRows.forLine(pong, cutout, LABELS));
        assertTrue(TaiFunctionRows.servedBy(pong, cutout).isEmpty());
    }

    @Test
    public void theChainReadsAsModelsThenAWithoutModelEnd() {
        TaiFunctionModels.Resolution resolution = models(env(12, 34, GpuPath.YES)).resolve(TaiFunction.TIDY_DICTATION);
        // The fake prints the message name; the real line lower-cases the without-model end ("raw text").
        assertEquals("CHAIN[" + E4B + " → raw_text]", TaiFunctionRows.chainLine(resolution.chain, LABELS, false));
        // Search falls back to the other EmbeddingGemma 2 file, then EmbeddingGemma 300M.
        assertEquals("CHAIN[" + TaiModelCatalog.EMBEDDING_GEMMA_2_TEXT_270M_ID + " → " + TaiModelCatalog.EMBEDDING_GEMMA_300M_ID + "]",
            TaiFunctionRows.chainLine(models(env(12, 34, GpuPath.YES)).resolve(TaiFunction.EMBEDDINGS).chain, LABELS, false));
        // Where Tidy dictation kept its online stand-in, the line names it first.
        assertEquals("CHAIN[online → " + E4B + " → raw_text]", TaiFunctionRows.chainLine(resolution.chain, LABELS, true));
        // An empty chain has no line.
        assertEquals("", TaiFunctionRows.chainLine(Collections.<TaiTierPolicy.Choice>emptyList(), LABELS, false));
    }

    private static List<String> idsOf(List<TaiFunctionRows.GetEntry> entries) {
        List<String> ids = new ArrayList<>();
        for (TaiFunctionRows.GetEntry entry : entries) ids.add(entry.item.info.id);
        return ids;
    }
}
