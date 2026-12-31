package com.termux.ai;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import android.app.Application;
import org.robolectric.annotation.Config;

/**
 * The speech model picker's state: plain names, which installed model is in use (a stale id
 * counts as unset), a download becoming the model in use only once it succeeds, and TinyASR's
 * languages: more are downloaded beside what is here, and what none needs goes only after.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class TaiSpeechModelsTest {
    private Context context;
    private TaiModelStore store;
    private TaiSettings settings;

    @Before
    public void setUp() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences(TaiSettings.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit();
        context.getSharedPreferences(TaiModelStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit();
        Field instance = TaiManager.class.getDeclaredField("instance");
        instance.setAccessible(true);
        instance.set(null, null);
        store = new TaiModelStore(context);
        settings = new TaiSettings(context);
        for (String id : Arrays.asList("whisper-acft-base", "whisper-acft-base-en", "whisper-acft-small-en", "parakeet-tdt", TinyAsrPacks.MODEL_ID)) {
            store.deleteUserModel(id);
        }
    }

    // ---- naming ----

    @Test
    public void plainName_isSizeAndLanguageForWhisperAndCatalogNameOtherwise() {
        assertEquals("Base · English", TaiSpeechModels.plainName("whisper-acft-base-en", "Whisper ACFT Base (English)",
            "/m/whisper-acft-base-en/acft_whisper_base.en_10s_drq.tflite"));
        assertEquals("Small · Many languages", TaiSpeechModels.plainName("whisper-acft-small", "Whisper ACFT Small",
            "/m/whisper-acft-small/acft_whisper_small_5s_drq.tflite"));
        // Parakeet reads like a Whisper size word: the engine's name, then the language kind.
        assertEquals("Parakeet v3 · Many languages", TaiSpeechModels.plainName("parakeet-tdt-0.6b-v3", "Parakeet TDT 0.6B v3",
            "/m/parakeet-tdt-0.6b-v3/parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite"));
        // Any other engine's model is just another speech_to_text entry: its own name, language kind appended.
        assertEquals("Other STT · Many languages", TaiSpeechModels.plainName("other-stt", "Other STT", null));
        assertEquals("other-stt · Many languages", TaiSpeechModels.plainName("other-stt", "", null));
    }

    @Test
    public void engineLabel_isParakeetByIdOrFileNameAndWhisperOtherwise() {
        assertEquals("Whisper", TaiSpeechModels.engineLabel("whisper-acft-base-en", "/m/x/acft_whisper_base.en_10s_drq.tflite"));
        assertEquals("Parakeet", TaiSpeechModels.engineLabel("parakeet-tdt-0.6b-v3", null));
        assertEquals("Parakeet", TaiSpeechModels.engineLabel("custom-import", "/m/x/parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite"));
        assertEquals("Whisper", TaiSpeechModels.engineLabel("custom-import", "/m/x/model.tflite"));
        assertEquals("TinyASR", TaiSpeechModels.engineLabel(TinyAsrPacks.MODEL_ID, null));
    }

    @Test
    public void windowSeconds_isReadOffTheFileNameAndAModelThatDoesNotSayTakesTen() {
        assertEquals(10, TaiSpeechModels.windowSeconds("/m/whisper-acft-base-en/acft_whisper_base.en_10s_drq.tflite"));
        assertEquals(5, TaiSpeechModels.windowSeconds("/m/whisper-acft-small/acft_whisper_small_5s_drq.tflite"));
        assertEquals(5, TaiSpeechModels.windowSeconds("/m/parakeet-tdt-0.6b-v3/parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite"));
        assertEquals(0, TaiSpeechModels.windowSeconds("/m/parakeet-tdt/model.tflite"));
        assertEquals(0, TaiSpeechModels.windowSeconds((String) null));
        assertEquals(10, TaiSpeechModels.windowSeconds(speechSpec("custom-import", "/m/x/model.tflite")));
        assertEquals(5, TaiSpeechModels.windowSeconds(speechSpec("parakeet-tdt-0.6b-v3", "/m/x/parakeet_tdt_0.6b_v3_5s_i8_stateful.tflite")));
    }

    @Test
    public void isEnglishOnly_followsTheIdSuffixOrTheFileName() {
        assertTrue(TaiSpeechModels.isEnglishOnly("whisper-acft-base-en", null));
        assertTrue(TaiSpeechModels.isEnglishOnly("custom-import", "/m/x/acft_whisper_base.en_10s_drq.tflite"));
        assertFalse(TaiSpeechModels.isEnglishOnly("whisper-acft-base", "/m/x/acft_whisper_base_10s_drq.tflite"));
    }

    // ---- which model is in use ----

    @Test
    public void chooseActive_takesTheStoredIdWhenInstalledElseTheFirstInstalledElseNothing() {
        TaiModelSpec base = speechSpec("whisper-acft-base", "/m/base/acft_whisper_base_10s_drq.tflite");
        TaiModelSpec small = speechSpec("whisper-acft-small-en", "/m/small/acft_whisper_small.en_10s_drq.tflite");
        List<TaiModelSpec> installed = Arrays.asList(base, small);

        assertEquals(small, TaiSpeechModels.chooseActive("whisper-acft-small-en", installed));
        // A stored id whose files are gone is unset: another installed model stands in.
        assertEquals(base, TaiSpeechModels.chooseActive("whisper-acft-base-en", installed));
        assertEquals(base, TaiSpeechModels.chooseActive("", installed));
        assertEquals(base, TaiSpeechModels.chooseActive(null, installed));
        assertNull(TaiSpeechModels.chooseActive("whisper-acft-base-en", Collections.<TaiModelSpec>emptyList()));
    }

    @Test
    public void resolveActive_listsByCapabilityAndIgnoresAStaleStoredId() throws Exception {
        install("whisper-acft-base", "acft_whisper_base_10s_drq.tflite");
        settings.setSttModelId("whisper-acft-small-en");

        TaiModelSpec active = TaiSpeechModels.resolveActive(settings, store);

        assertNotNull(active);
        assertEquals("whisper-acft-base", active.id);
        assertEquals("whisper-acft-base", TaiSpeechModels.activeModelId(settings, store));
        // The choice itself is left alone — a model that is briefly unreadable keeps it.
        assertEquals("whisper-acft-small-en", settings.getSttModelId());
        assertEquals(1, TaiSpeechModels.installed(store).size());
    }

    // ---- a download becomes the model in use only when it succeeds ----

    @Test
    public void startDownload_recordsThePendingChoiceWithoutChangingTheModelInUse() throws Exception {
        install("whisper-acft-base", "acft_whisper_base_10s_drq.tflite");
        settings.setSttModelId("whisper-acft-base");

        JSONObject result = TaiSpeechModels.startDownload(context, "whisper-acft-small-en");

        assertTrue(result.optBoolean("ok", false));
        assertEquals("whisper-acft-base", settings.getSttModelId());
        TaiSpeechModels.PendingDownload pending = TaiSpeechModels.PendingDownload.fromJson(settings.getSttPendingDownloadJson());
        assertNotNull(pending);
        assertEquals("whisper-acft-small-en", pending.modelId);
        assertNull(pending.previousPath);
        assertEquals(TaiSpeechModels.Outcome.IN_PROGRESS, TaiSpeechModels.settlePending(settings, store).outcome);
        assertEquals("whisper-acft-base", settings.getSttModelId());
    }

    @Test
    public void settlePending_activatesAFreshDownloadOnceInstalled() throws Exception {
        settings.setSttPendingDownloadJson(new TaiSpeechModels.PendingDownload("whisper-acft-base-en", null).toJson().toString());
        recordDownload("whisper-acft-base-en", TaiModelStore.STATE_DOWNLOADING, "/nowhere/acft_whisper_base.en_5s_drq.tflite", "");
        assertEquals(TaiSpeechModels.Outcome.IN_PROGRESS, TaiSpeechModels.settlePending(settings, store).outcome);
        assertEquals("", settings.getSttModelId());

        String path = install("whisper-acft-base-en", "acft_whisper_base.en_5s_drq.tflite");
        recordDownload("whisper-acft-base-en", TaiModelStore.STATE_INSTALLED, path, "");

        assertEquals(TaiSpeechModels.Outcome.ACTIVATED, TaiSpeechModels.settlePending(settings, store).outcome);
        assertEquals("whisper-acft-base-en", settings.getSttModelId());
        assertEquals("", settings.getSttPendingDownloadJson());
        // Settling again changes nothing.
        assertEquals(TaiSpeechModels.Outcome.NONE, TaiSpeechModels.settlePending(settings, store).outcome);
    }

    @Test
    public void settlePending_doesNotOverrideAModelTheUserPickedMeanwhile() throws Exception {
        String basePath = install("whisper-acft-base", "acft_whisper_base_10s_drq.tflite");
        settings.setSttPendingDownloadJson(new TaiSpeechModels.PendingDownload("whisper-acft-small-en", null).toJson().toString());
        recordDownload("whisper-acft-small-en", TaiModelStore.STATE_DOWNLOADING, "/nowhere/small.tflite", "");

        // The user taps Base while Small is still downloading.
        TaiSpeechModels.activate(settings, "whisper-acft-base");
        assertEquals("", settings.getSttPendingDownloadJson());

        String smallPath = install("whisper-acft-small-en", "acft_whisper_small.en_10s_drq.tflite");
        recordDownload("whisper-acft-small-en", TaiModelStore.STATE_INSTALLED, smallPath, "");

        assertEquals(TaiSpeechModels.Outcome.NONE, TaiSpeechModels.settlePending(settings, store).outcome);
        assertEquals("whisper-acft-base", settings.getSttModelId());
        assertTrue(new File(basePath).isFile());
        assertEquals(2, TaiSpeechModels.installed(store).size());
    }

    @Test
    public void settlePending_leavesTheChoiceAloneWhenAFreshDownloadFails() throws Exception {
        install("whisper-acft-base", "acft_whisper_base_10s_drq.tflite");
        settings.setSttModelId("whisper-acft-base");
        settings.setSttPendingDownloadJson(new TaiSpeechModels.PendingDownload("whisper-acft-small-en", null).toJson().toString());
        recordDownload("whisper-acft-small-en", TaiModelStore.STATE_FAILED, "/nowhere/small.tflite", "HTTP 503");

        TaiSpeechModels.Settlement settlement = TaiSpeechModels.settlePending(settings, store);

        assertEquals(TaiSpeechModels.Outcome.FAILED, settlement.outcome);
        assertEquals("HTTP 503", settlement.error);
        assertEquals("whisper-acft-base", settings.getSttModelId());
        assertEquals("", settings.getSttPendingDownloadJson());
        // The failed record stays so the screen can offer a retry.
        assertNotNull(TaiSpeechModels.findDownload(store, "whisper-acft-small-en"));
    }

    @Test
    public void settlePending_forgetsAPendingDownloadWhoseModelWasDeleted() throws Exception {
        settings.setSttPendingDownloadJson(new TaiSpeechModels.PendingDownload("whisper-acft-small-en", null).toJson().toString());

        assertEquals(TaiSpeechModels.Outcome.NONE, TaiSpeechModels.settlePending(settings, store).outcome);
        assertEquals("", settings.getSttPendingDownloadJson());
    }

    /** The app was updated while a Whisper's window was being changed: the old graph goes, the model stays. */
    @Test
    public void settlePending_finishesAWindowChangeLeftByAnOlderVersion() throws Exception {
        String oldPath = install("whisper-acft-base-en", "acft_whisper_base.en_10s_drq.tflite");
        settings.setSttModelId("whisper-acft-base-en");
        settings.setSttPendingDownloadJson(new JSONObject().put("modelId", "whisper-acft-base-en").put("windowSeconds", 5)
            .put("previousPath", oldPath).toString());
        String newPath = install("whisper-acft-base-en", "acft_whisper_base.en_5s_drq.tflite");
        recordDownload("whisper-acft-base-en", TaiModelStore.STATE_INSTALLED, newPath, "");

        assertEquals(TaiSpeechModels.Outcome.ACTIVATED, TaiSpeechModels.settlePending(settings, store).outcome);
        assertFalse(new File(oldPath).exists());
        assertEquals(newPath, TaiSpeechModels.resolveActive(settings, store).localPath);
    }

    // ---- TinyASR's languages ----

    @Test
    public void moreLanguagesDownloadBesideWhatIsHereAndWhatNoneNeedsGoesAfterwards() throws Exception {
        TaiModelSpec here = installPacks("en-ru-uk");
        TinyAsrLanguages.choose(context, Arrays.asList("en"));

        assertTrue(TaiSpeechModels.changeLanguages(context, here, Arrays.asList("de")).optBoolean("ok", false));

        TaiSpeechModels.PendingDownload pending = TaiSpeechModels.PendingDownload.fromJson(settings.getSttPendingDownloadJson());
        assertNotNull(pending);
        assertEquals(here.localPath, pending.previousPath);
        assertEquals(Arrays.asList("en-ru-uk"), packsHere());
        assertEquals(TaiSpeechModels.Outcome.IN_PROGRESS, TaiSpeechModels.settlePending(settings, store).outcome);

        TaiModelSpec both = installPacks("fr-de");
        recordDownload(TinyAsrPacks.MODEL_ID, TaiModelStore.STATE_INSTALLED, both.localPath, "");
        assertEquals(TaiSpeechModels.Outcome.LANGUAGES_ADDED, TaiSpeechModels.settlePending(settings, store).outcome);
        assertEquals(Arrays.asList("fr-de"), packsHere());
        TaiModelSpec left = store.getInstalledUserModels().get(TinyAsrPacks.MODEL_ID);
        assertNotNull(left);
        assertTrue(left.localPath, new File(left.localPath).isFile());
    }

    @Test
    public void aFailedDownloadOfLanguagesLeavesTheOnesThatAreHere() throws Exception {
        TaiModelSpec here = installPacks("en-ru-uk");
        TinyAsrLanguages.choose(context, Arrays.asList("en"));
        TaiSpeechModels.changeLanguages(context, here, Arrays.asList("en", "ja"));
        assertEquals(Arrays.asList("en", "ja"), TinyAsrLanguages.chosen(context));
        recordDownload(TinyAsrPacks.MODEL_ID, TaiModelStore.STATE_FAILED, here.localPath, "HTTP 503");

        assertEquals(TaiSpeechModels.Outcome.LANGUAGES_KEPT, TaiSpeechModels.settlePending(settings, store).outcome);
        assertEquals(Arrays.asList("en"), TinyAsrLanguages.chosen(context));
        assertEquals(Arrays.asList("en-ru-uk"), packsHere());
        assertNull(TaiSpeechModels.findDownload(store, TinyAsrPacks.MODEL_ID));
    }

    @Test
    public void aFailedSwapOfLanguagesGoesBackToWhatWasTicked() throws Exception {
        TaiModelSpec here = installPacks("en-ru-uk");
        TinyAsrLanguages.choose(context, Arrays.asList("en"));
        TaiSpeechModels.changeLanguages(context, here, Arrays.asList("ja"));
        recordDownload(TinyAsrPacks.MODEL_ID, TaiModelStore.STATE_CANCELLED, here.localPath, "cancelled");

        assertEquals(TaiSpeechModels.Outcome.LANGUAGES_KEPT, TaiSpeechModels.settlePending(settings, store).outcome);
        assertEquals(Arrays.asList("en"), TinyAsrLanguages.chosen(context));
    }

    @Test
    public void aLanguageTickedDuringADownloadIsFetchedAfterIt() throws Exception {
        TaiModelSpec here = installPacks("en-ru-uk");
        TinyAsrLanguages.choose(context, Arrays.asList("en"));
        TaiSpeechModels.changeLanguages(context, here, Arrays.asList("en", "de"));
        JSONObject german = TaiSpeechModels.findDownload(store, TinyAsrPacks.MODEL_ID);
        assertNotNull(german);
        assertEquals(Collections.singleton("fr-de"), TinyAsrLanguages.packsOf(german));
        TaiSpeechModels.changeLanguages(context, here, Arrays.asList("en", "de", "ja"));

        // The engine kept to the download that was running: only German has landed.
        installPacks("fr-de");
        store.upsertDownload(german.put("status", TaiModelStore.STATE_INSTALLED));
        assertEquals(TaiSpeechModels.Outcome.IN_PROGRESS, TaiSpeechModels.settlePending(settings, store).outcome);
        JSONObject next = TaiSpeechModels.findDownload(store, TinyAsrPacks.MODEL_ID);
        assertNotNull(next);
        assertEquals(TaiModelStore.STATE_QUEUED, next.getString("status"));
        java.util.Set<String> japanese = TinyAsrLanguages.packsOf(next);
        assertEquals(1, japanese.size());
        assertTrue(TinyAsrPacks.heardBy(japanese).contains("ja"));

        // It fails: German stays, for it did land.
        store.upsertDownload(next.put("status", TaiModelStore.STATE_FAILED));
        assertEquals(TaiSpeechModels.Outcome.LANGUAGES_KEPT, TaiSpeechModels.settlePending(settings, store).outcome);
        assertEquals(Arrays.asList("en", "de"), TinyAsrLanguages.chosen(context));
    }

    @Test
    public void aDownloadWhoseFilesAreNotThereIsNotAskedForAgain() throws Exception {
        TaiModelSpec here = installPacks("en-ru-uk");
        TinyAsrLanguages.choose(context, Arrays.asList("en"));
        TaiSpeechModels.changeLanguages(context, here, Arrays.asList("en", "de"));
        JSONObject german = TaiSpeechModels.findDownload(store, TinyAsrPacks.MODEL_ID);
        assertNotNull(german);
        store.upsertDownload(german.put("status", TaiModelStore.STATE_INSTALLED));

        assertEquals(TaiSpeechModels.Outcome.LANGUAGES_KEPT, TaiSpeechModels.settlePending(settings, store).outcome);
        assertEquals(Arrays.asList("en"), TinyAsrLanguages.chosen(context));
        assertNull(TaiSpeechModels.findDownload(store, TinyAsrPacks.MODEL_ID));
    }

    @Test
    public void takingALanguageBackWhileItDownloadsStopsTheDownload() throws Exception {
        TaiModelSpec here = installPacks("en-ru-uk");
        TinyAsrLanguages.choose(context, Arrays.asList("en"));
        TaiSpeechModels.changeLanguages(context, here, Arrays.asList("en", "de"));

        assertTrue(TaiSpeechModels.changeLanguages(context, here, Arrays.asList("ru")).optBoolean("ok", false));

        assertEquals(Arrays.asList("ru"), TinyAsrLanguages.chosen(context));
        assertNull(TaiSpeechModels.findDownload(store, TinyAsrPacks.MODEL_ID));
        assertEquals("", settings.getSttPendingDownloadJson());
        assertEquals(TaiSpeechModels.Outcome.NONE, TaiSpeechModels.settlePending(settings, store).outcome);
    }

    @Test
    public void theLanguagesOfADownloadAreTickedWhenItStarts() throws Exception {
        assertTrue(settings.getTinyAsrLanguages().isEmpty());
        TaiManager.getInstance(context).modelManagement().downloadCatalogModel(TinyAsrPacks.MODEL_ID);
        assertEquals(Arrays.asList("en"), new java.util.ArrayList<>(settings.getTinyAsrLanguages()));
    }

    @Test
    public void languagesThatAreHereAlreadyNeedNoDownload() throws Exception {
        TaiModelSpec here = installPacks("en-ru-uk", "fr-de");
        TinyAsrLanguages.choose(context, Arrays.asList("en", "de"));

        assertTrue(TaiSpeechModels.changeLanguages(context, here, Arrays.asList("ru")).optBoolean("ok", false));

        assertEquals("", settings.getSttPendingDownloadJson());
        assertEquals(Arrays.asList("en-ru-uk"), packsHere());
        assertEquals("ru", TaiSpeechModels.onlyLanguage(context, here));
    }

    // ---- helpers ----

    private List<String> packsHere() {
        return new java.util.ArrayList<>(TinyAsrLanguages.installed(context));
    }

    /** Files of the right names and sizes, without their contents taking any room. */
    private TaiModelSpec installPacks(String... ids) throws Exception {
        File dir = TinyAsrLanguages.directory(context);
        Files.createDirectories(dir.toPath());
        for (String id : ids) {
            TinyAsrPacks.Pack pack = TinyAsrPacks.pack(id);
            for (int i = 0; i < TinyAsrPacks.FILES.length; i++) {
                try (java.io.RandomAccessFile file = new java.io.RandomAccessFile(new File(dir, pack.localName(i)), "rw")) {
                    file.setLength(pack.bytes(i));
                }
            }
        }
        store.upsertUserModel(speechSpec(TinyAsrPacks.MODEL_ID, TinyAsrPacks.mainFile(dir).getAbsolutePath()));
        return store.getInstalledUserModels().get(TinyAsrPacks.MODEL_ID);
    }

    /** Registers a readable speech model under {@code tai/models/<id>/<fileName>} with a tokenizer sidecar. */
    private String install(String id, String fileName) throws Exception {
        File dir = new File(store.getModelsDirectory(), id);
        Files.createDirectories(dir.toPath());
        File file = new File(dir, fileName);
        Files.write(file.toPath(), "not-a-real-whisper-graph".getBytes(StandardCharsets.UTF_8));
        File tokenizer = new File(dir, "tokenizer.json");
        if (!tokenizer.isFile()) Files.write(tokenizer.toPath(), "{}".getBytes(StandardCharsets.UTF_8));
        store.upsertUserModel(speechSpec(id, file.getAbsolutePath()));
        return file.getAbsolutePath();
    }

    private void recordDownload(String modelId, String status, String path, String error) throws Exception {
        JSONObject transfer = new JSONObject()
            .put("id", "download-" + modelId)
            .put("modelId", modelId)
            .put("url", "https://example.invalid/" + new File(path).getName())
            .put("path", path)
            .put("status", status)
            .put("bytesRead", 0L)
            .put("totalBytes", 0L)
            .put("error", error)
            .put("capabilities", new JSONArray().put(TaiModelSpec.CAPABILITY_SPEECH_TO_TEXT));
        store.upsertDownload(transfer);
    }

    private static TaiModelSpec speechSpec(String id, String localPath) {
        return new TaiModelSpec(
            id, id, "Speech-to-text test model", "test", localPath, "test", 123L,
            new LinkedHashSet<>(Collections.singleton(TaiModelSpec.CAPABILITY_SPEECH_TO_TEXT)),
            false, null, TaiModelSpec.BACKEND_LITERT_LM, TaiModelSpec.FORMAT_LITERTLM,
            "whisper-acft", "int8_drq", 128, 0, null);
    }
}
