package com.termux.ai;

import com.termux.ai.TaiPlatformCaps.GpuPath;
import com.termux.ai.TaiTierPolicy.Choice;
import com.termux.ai.TaiTierPolicy.Env;
import com.termux.ai.TaiTierPolicy.Offer;
import com.termux.ai.TaiTierPolicy.WelcomeRow;
import com.termux.ai.TaiTierPolicy.WithoutModel;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The policy table of tai-device-tiers §3, the platform intersection of §2, §4.4 and §5.3. */
public class TaiTierPolicyTest {
    private static final long GIB = 1024L * 1024L * 1024L;
    private static final long E4B_BYTES = 3_659_530_240L;
    private static final long E2B_BYTES = 2_588_147_712L;

    private static final String E2B = TaiModelRegistry.MODEL_GEMMA_4_E2B_IT;
    private static final String E4B = TaiModelRegistry.MODEL_GEMMA_4_E4B_IT;
    private static final String TINY = TinyAsrPacks.MODEL_ID;

    private static Env env(int gb, GpuPath gpu) {
        return env(gb, 34, gpu, false);
    }

    private static Env env(int gb, int sdk, GpuPath gpu, boolean english) {
        return new Env(TaiDeviceTier.from(gb * GIB), gb * GIB, sdk, true, true, gpu, english);
    }

    private static void assertModel(String id, String accel, Choice choice) {
        assertEquals(id, choice.modelId);
        assertEquals(accel, choice.accelerator);
    }

    // ----------------------------------------------------------------------------------- tiers

    @Test
    public void tier1OffersNothingByDefault() {
        Env env = env(6, GpuPath.YES);
        assertNull(TaiTierPolicy.automatic(env, TaiFunction.ASSISTANT).modelId);
        assertEquals(WithoutModel.NONE, TaiTierPolicy.automatic(env, TaiFunction.ASSISTANT).without);
        assertEquals(WithoutModel.RAW_TEXT, TaiTierPolicy.automatic(env, TaiFunction.TIDY_DICTATION).without);
        assertEquals(WithoutModel.OFF, TaiTierPolicy.automatic(env, TaiFunction.APP_CATEGORIES).without);
        assertEquals(TINY, TaiTierPolicy.automatic(env, TaiFunction.VOICE_TYPING).modelId);
        // Voice, read aloud and search are offered, never preselected; LLMs are only listed.
        assertEquals(Offer.SUGGESTED, TaiTierPolicy.offer(env, TINY));
        assertEquals(Offer.SUGGESTED, TaiTierPolicy.offer(env, TaiModelCatalog.KITTEN_TTS_NANO_ID));
        assertEquals(Offer.SUGGESTED, TaiTierPolicy.offer(env, TaiModelCatalog.EMBEDDING_GEMMA_2_TEXT_270M_ID));
        assertEquals(Offer.LISTED, TaiTierPolicy.offer(env, TaiModelCatalog.EMBEDDING_GEMMA_2_TEXT_VISION_440M_ID));
        assertEquals(TaiModelCatalog.EMBEDDING_GEMMA_2_TEXT_270M_ID, TaiTierPolicy.automatic(env, TaiFunction.EMBEDDINGS).modelId);
        assertEquals(Offer.LISTED, TaiTierPolicy.offer(env, E2B));
        assertEquals(Offer.LISTED, TaiTierPolicy.offer(env, E4B));
        for (WelcomeRow row : TaiTierPolicy.welcomeRows(env)) assertFalse(row.id, row.preselected);
    }

    @Test
    public void phononIsOfferedWhereTheProcessorRunsItAndNeverReplacesKitten() {
        for (int gb : new int[] {6, 12, 16}) {
            Env runs = env(gb, GpuPath.YES), cannot = runs.withPhonon(false);
            assertEquals(Offer.SUGGESTED, TaiTierPolicy.offer(runs, TaiModelCatalog.PHONON_TTS_ID));
            assertEquals(Offer.HIDDEN, TaiTierPolicy.offer(cannot, TaiModelCatalog.PHONON_TTS_ID));
            assertEquals(TaiModelCatalog.KITTEN_TTS_NANO_ID, TaiTierPolicy.automatic(runs, TaiFunction.READ_ALOUD).modelId);
            assertEquals(TaiModelCatalog.PHONON_TTS_ID, TaiTierPolicy.fallbackChain(runs, TaiFunction.READ_ALOUD).get(0).modelId);
            for (Choice choice : TaiTierPolicy.fallbackChain(cannot, TaiFunction.READ_ALOUD)) assertNull(choice.modelId);
        }
        // What the other facts about the phone make of it does not lose this one.
        assertFalse(env(12, GpuPath.YES).withPhonon(false).withTinyAsr(false).phonon);
    }

    @Test
    public void tier2At12GbIsE2bAssistant() {
        Env env = env(12, GpuPath.YES);
        assertModel(E2B, "gpu", TaiTierPolicy.automatic(env, TaiFunction.ASSISTANT));
        assertModel(E2B, "gpu", TaiTierPolicy.automatic(env, TaiFunction.TIDY_DICTATION));
        // Categories moved to E2B on Tier 2 (pong benchmark 2026-10-05): same accuracy, half the time.
        assertModel(E2B, "gpu", TaiTierPolicy.automatic(env, TaiFunction.APP_CATEGORIES));
        assertEquals(TINY, TaiTierPolicy.automatic(env, TaiFunction.VOICE_TYPING).modelId);
        assertEquals(TaiModelCatalog.KITTEN_TTS_NANO_ID, TaiTierPolicy.automatic(env, TaiFunction.READ_ALOUD).modelId);
        assertEquals(TaiModelCatalog.EMBEDDING_GEMMA_2_TEXT_VISION_440M_ID, TaiTierPolicy.automatic(env, TaiFunction.EMBEDDINGS).modelId);
        assertEquals(Offer.PRESELECTED, TaiTierPolicy.offer(env, TaiModelCatalog.EMBEDDING_GEMMA_2_TEXT_VISION_440M_ID));
        assertEquals(Offer.LISTED, TaiTierPolicy.offer(env, TaiModelCatalog.EMBEDDING_GEMMA_300M_ID));

        List<Choice> categoriesChain = TaiTierPolicy.fallbackChain(env, TaiFunction.APP_CATEGORIES);
        assertEquals(1, categoriesChain.size());
        assertEquals(WithoutModel.OFF, categoriesChain.get(0).without);
        assertEquals(Offer.PRESELECTED, TaiTierPolicy.offer(env, E2B));
        assertEquals(Offer.SUGGESTED, TaiTierPolicy.offer(env, E4B));
    }

    @Test
    public void categoriesKeepE4bOnTierThreeWithE2bAsItsFallback() {
        Env env = env(16, GpuPath.YES);
        assertModel(E4B, "gpu", TaiTierPolicy.automatic(env, TaiFunction.APP_CATEGORIES));
        List<Choice> chain = TaiTierPolicy.fallbackChain(env, TaiFunction.APP_CATEGORIES);
        assertEquals(E2B, chain.get(0).modelId);
        assertEquals(WithoutModel.OFF, chain.get(1).without);
    }

    @Test
    public void tier2At8GbNeverGetsE4bByDefault() {
        Env env = env(8, GpuPath.YES);
        assertTrue(env.isEightGb());
        assertModel(E2B, "gpu", TaiTierPolicy.automatic(env, TaiFunction.ASSISTANT));
        assertModel(E2B, "gpu", TaiTierPolicy.automatic(env, TaiFunction.APP_CATEGORIES));
        assertEquals(Offer.LISTED, TaiTierPolicy.offer(env, E4B));
        // The 8 GB welcome card offers E4B nowhere.
        for (WelcomeRow row : TaiTierPolicy.welcomeRows(env)) assertFalse(row.modelIds.contains(E4B));
        assertFalse(env(10, GpuPath.YES).isEightGb());
    }

    @Test
    public void tier3IsE4bAssistantWithE2bFallback() {
        Env env = env(16, GpuPath.YES);
        assertModel(E4B, "gpu", TaiTierPolicy.automatic(env, TaiFunction.ASSISTANT));
        assertModel(E2B, "gpu", TaiTierPolicy.automatic(env, TaiFunction.TIDY_DICTATION));
        assertEquals(E2B, TaiTierPolicy.fallbackChain(env, TaiFunction.ASSISTANT).get(0).modelId);
        assertEquals(Offer.PRESELECTED, TaiTierPolicy.offer(env, E4B));
    }

    @Test
    public void threeSpeechModelsAreOfferedOnEveryPhone() {
        for (int gb : new int[] {4, 6, 8, 12, 16}) {
            Env env = env(gb, GpuPath.YES);
            boolean small = env.tier == TaiDeviceTier.TIER_1;
            assertEquals(small ? Offer.SUGGESTED : Offer.PRESELECTED, TaiTierPolicy.offer(env, TINY));
            assertEquals(small ? Offer.LISTED : Offer.SUGGESTED, TaiTierPolicy.offer(env, TaiModelCatalog.PARAKEET_REDUX_ID));
            assertEquals(Offer.LISTED, TaiTierPolicy.offer(env, TaiTierPolicy.WHISPER_SMALL));
            for (String id : TaiModelCatalog.speechEntries().keySet()) {
                boolean offered = id.equals(TINY) || id.equals(TaiModelCatalog.PARAKEET_REDUX_ID) || id.equals(TaiTierPolicy.WHISPER_SMALL);
                assertEquals(id, offered, TaiTierPolicy.offer(env, id) != Offer.HIDDEN);
            }
        }
    }

    @Test
    public void aPhoneInALanguageTinyAsrDoesNotHearDictatesWithWhisperSmall() {
        Env env = env(12, GpuPath.YES).withTinyAsr(false);
        assertEquals(TaiTierPolicy.WHISPER_SMALL, TaiTierPolicy.automatic(env, TaiFunction.VOICE_TYPING).modelId);
        assertEquals(Offer.PRESELECTED, TaiTierPolicy.offer(env, TaiTierPolicy.WHISPER_SMALL));
        assertEquals(Offer.LISTED, TaiTierPolicy.offer(env, TINY));
        assertEquals(TaiTierPolicy.WHISPER_SMALL, row(TaiTierPolicy.welcomeRows(env), "voice_typing").modelIds.get(0));
    }

    /** The models no longer offered go on serving a phone that has them. */
    @Test
    public void dictationFallsBackOnWhateverSpeechModelIsHere() {
        for (boolean english : new boolean[] {true, false}) {
            for (boolean tiny : new boolean[] {true, false}) {
                Env env = env(12, 34, GpuPath.YES, english).withTinyAsr(tiny);
                List<String> ids = new java.util.ArrayList<>();
                for (Choice choice : TaiTierPolicy.fallbackChain(env, TaiFunction.VOICE_TYPING)) if (choice.modelId != null) ids.add(choice.modelId);
                assertFalse(ids.contains(TaiTierPolicy.automatic(env, TaiFunction.VOICE_TYPING).modelId));
                assertEquals(ids.size(), new java.util.HashSet<>(ids).size());
                assertEquals(TaiModelCatalog.PARAKEET_REDUX_ID, ids.get(0));
                assertTrue(ids.contains(english ? "whisper-acft-small-en" : "whisper-acft-base"));
                assertTrue(ids.contains(TaiModelCatalog.PARAKEET_TDT_V3_ID));
            }
        }
    }

    // -------------------------------------------------------------------------------- platform

    @Test
    public void withNoUsableAbiThereAreNoLocalModels() {
        Env env = new Env(TaiDeviceTier.TIER_3, 16 * GIB, 34, false, false, GpuPath.YES, false);
        assertFalse(env.localModelsSupported());
        assertEquals(Offer.HIDDEN, TaiTierPolicy.offer(env, E4B));
        assertEquals(Offer.HIDDEN, TaiTierPolicy.offer(env, "whisper-acft-small"));
        assertTrue(TaiTierPolicy.welcomeRows(env).isEmpty());
        assertFalse(TaiTierPolicy.platformAllows(env, TaiFunction.ASSISTANT));
    }

    @Test
    public void withNoGpuPathTheAssistantIsE2bOnTheCpu() {
        for (int gb : new int[] {12, 16}) {
            Env env = env(gb, GpuPath.NO);
            assertModel(E2B, "cpu", TaiTierPolicy.automatic(env, TaiFunction.ASSISTANT));
            assertModel(E2B, "cpu", TaiTierPolicy.automatic(env, TaiFunction.TIDY_DICTATION));
            // Tier 3 keeps E4B for categories (its resident assistant); Tier 2 uses E2B.
            assertModel(gb == 16 ? E4B : E2B, "cpu", TaiTierPolicy.automatic(env, TaiFunction.APP_CATEGORIES));
            assertFalse(TaiTierPolicy.gpuOffered(env));
        }
        assertTrue(TaiTierPolicy.fallbackChain(env(16, GpuPath.NO), TaiFunction.ASSISTANT).isEmpty());
        // The E4B row is unticked on a phone with no GPU path.
        for (WelcomeRow row : TaiTierPolicy.welcomeRows(env(16, GpuPath.NO))) {
            if (row.id.equals("e4b_assistant")) assertFalse(row.preselected);
        }
    }

    @Test
    public void gpuPathChoosesTheAcceleratorAndTheNote() {
        assertEquals("gpu", TaiTierPolicy.defaultAccelerator(env(12, GpuPath.YES)));
        assertEquals("cpu", TaiTierPolicy.defaultAccelerator(env(12, GpuPath.UNKNOWN)));
        assertEquals("cpu", TaiTierPolicy.defaultAccelerator(env(12, GpuPath.CPU_FIRST)));
        assertEquals("cpu", TaiTierPolicy.defaultAccelerator(env(12, GpuPath.NO)));
        assertNull(TaiTierPolicy.gpuNote(env(12, GpuPath.YES)));
        assertEquals("Not confirmed on this GPU yet", TaiTierPolicy.gpuNote(env(12, GpuPath.UNKNOWN)));
        assertEquals("Often fails on this GPU", TaiTierPolicy.gpuNote(env(12, GpuPath.CPU_FIRST)));
        assertTrue(TaiTierPolicy.gpuOffered(env(12, GpuPath.CPU_FIRST)));
        assertModel(E2B, "cpu", TaiTierPolicy.automatic(env(12, GpuPath.CPU_FIRST), TaiFunction.ASSISTANT));
        assertModel(E2B, "cpu", TaiTierPolicy.automatic(env(12, GpuPath.UNKNOWN), TaiFunction.ASSISTANT));
    }

    // ------------------------------------------------------------------------- background rule

    @Test
    public void backgroundWarningIsAQuarterOfTheRamClass() {
        assertTrue(TaiTierPolicy.warnsBackground(env(12, GpuPath.YES), E4B_BYTES));
        assertFalse(TaiTierPolicy.warnsBackground(env(16, GpuPath.YES), E4B_BYTES));
        assertTrue(TaiTierPolicy.warnsBackground(env(8, GpuPath.YES), E2B_BYTES));
        assertFalse(TaiTierPolicy.warnsBackground(env(12, GpuPath.YES), E2B_BYTES));
        assertFalse(TaiTierPolicy.warnsBackground(env(12, GpuPath.YES), 0L));
        // Exactly a quarter warns.
        assertTrue(TaiTierPolicy.warnsBackground(env(8, GpuPath.YES), 2 * GIB));
    }

    // ---------------------------------------------------------------------------- welcome card

    private static List<String> rowIds(List<WelcomeRow> rows, boolean preselectedOnly) {
        List<String> ids = new ArrayList<>();
        for (WelcomeRow row : rows) if (!preselectedOnly || row.preselected) ids.add(row.id);
        return ids;
    }

    private static WelcomeRow row(List<WelcomeRow> rows, String id) {
        for (WelcomeRow row : rows) if (row.id.equals(id)) return row;
        return null;
    }

    @Test
    public void welcomeRowsFollowThePreselectionTable() {
        List<WelcomeRow> t1 = TaiTierPolicy.welcomeRows(env(4, GpuPath.YES));
        assertEquals(java.util.Arrays.asList("voice_typing", "read_aloud", "dawn_notes"), rowIds(t1, false));
        assertTrue(rowIds(t1, true).isEmpty());
        assertEquals(TINY, row(t1, "voice_typing").modelIds.get(0));

        List<WelcomeRow> t8 = TaiTierPolicy.welcomeRows(env(8, GpuPath.YES));
        assertEquals(java.util.Arrays.asList("voice_typing", "read_aloud", "assistant", "dawn_notes"),
            rowIds(t8, true));
        assertEquals(TINY, row(t8, "voice_typing").modelIds.get(0));

        List<WelcomeRow> t12 = TaiTierPolicy.welcomeRows(env(12, GpuPath.YES));
        assertNull(row(t12, "e4b_assistant"));
        // Tier 2 offers E4B nowhere on the welcome card; it is a Get models choice there.
        for (WelcomeRow row : t12) assertFalse(row.modelIds.contains(E4B));
        assertTrue(row(t12, "assistant").functions.contains(TaiFunction.ASSISTANT));
        assertTrue(row(t12, "assistant").functions.contains(TaiFunction.APP_CATEGORIES));

        List<WelcomeRow> t16 = TaiTierPolicy.welcomeRows(env(16, GpuPath.YES));
        WelcomeRow e4bRow = row(t16, "e4b_assistant");
        assertTrue(e4bRow.preselected);
        assertTrue(e4bRow.functions.contains(TaiFunction.ASSISTANT));
        assertTrue(e4bRow.functions.contains(TaiFunction.APP_CATEGORIES));
        assertFalse(row(t16, "assistant").functions.contains(TaiFunction.ASSISTANT));
        assertTrue(row(t16, "assistant").functions.contains(TaiFunction.TIDY_DICTATION));
    }

    // -------------------------------------------------------------------- image generation

    @Test
    public void imageGenerationNeverAppears() {
        List<String> ids = new ArrayList<>();
        for (int gb : new int[] {4, 8, 12, 16}) {
            for (GpuPath gpu : GpuPath.values()) {
                for (int sdk : new int[] {33, 34}) {
                    Env env = env(gb, sdk, gpu, false);
                    for (TaiFunction function : TaiFunction.values()) {
                        ids.add(String.valueOf(TaiTierPolicy.automatic(env, function)));
                        for (Choice choice : TaiTierPolicy.fallbackChain(env, function)) ids.add(String.valueOf(choice));
                    }
                    for (WelcomeRow row : TaiTierPolicy.welcomeRows(env)) {
                        ids.add(row.id);
                        ids.addAll(row.modelIds);
                    }
                }
            }
        }
        for (String text : ids) {
            String lower = text.toLowerCase(Locale.ROOT);
            assertFalse(text, lower.contains("diffusion") || lower.contains("image") || lower.contains("sd15")
                || lower.contains("sana") || lower.contains("taiyi"));
        }
        for (TaiFunction function : TaiFunction.values()) {
            assertFalse(function.name(), function.name().contains("IMAGE"));
        }
        Env env = env(16, GpuPath.YES);
        assertEquals(Offer.HIDDEN, TaiTierPolicy.offer(env, "stable-diffusion-1.5-mnn"));
        assertEquals(Offer.HIDDEN, TaiTierPolicy.offer(env, "segformer-b0-ade20k"));
    }
}
