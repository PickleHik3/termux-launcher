package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import com.termux.ai.TaiSubjectChoice.Outcome;

public class TaiLayeredPhotoTest {
    private static final String DA3 = TaiModelCatalog.DEPTH_ANYTHING_3_SMALL_ID;

    private static TaiDownloadHub.Snapshot snapshot(String status, String reason, String error) throws Exception {
        JSONObject record = new JSONObject().put("id", "download-m").put("modelId", "m").put("status", status)
            .put("pausedReason", reason).put("error", error).put("bytesRead", 10L).put("totalBytes", 100L);
        return new TaiDownloadHub.Snapshot(record, 0.0, -1L, 0);
    }

    @Test
    public void statusNamesTheSetItsSizesAndWhatIsOnThePhone() throws Exception {
        TaiLayeredSet set = TaiLayeredSet.of(DA3, Outcome.UNKNOWN);
        JSONObject json = TaiLayeredPhoto.statusJson(set, Arrays.asList(DA3), Outcome.UNKNOWN);
        assertTrue(json.getBoolean("ok"));
        assertFalse(json.getBoolean("ready"));
        assertEquals("unknown", json.getString("subject"));
        assertEquals(set.totalBytes, json.getLong("totalBytes"));
        assertEquals(set.totalBytes - 55_035_456L, json.getLong("missingBytes"));
        JSONArray models = json.getJSONArray("models");
        assertEquals(4, models.length());
        assertEquals(DA3, models.getJSONObject(0).getString("id"));
        assertEquals("depth", models.getJSONObject(0).getString("role"));
        assertTrue(models.getJSONObject(0).getBoolean("installed"));
        assertEquals("ormbg", models.getJSONObject(1).getString("id"));
        assertEquals("subject", models.getJSONObject(1).getString("role"));
        assertFalse(models.getJSONObject(1).getBoolean("installed"));
        assertEquals("tap_to_choose", models.getJSONObject(2).getString("role"));
    }

    @Test
    public void aCompleteSetIsReadyAndANoneOutcomeIsTheDepthModelAlone() throws Exception {
        TaiLayeredSet full = TaiLayeredSet.of(DA3, Outcome.U2NET);
        List<String> all = Arrays.asList(DA3, TaiModelCatalog.U2NET_SUBJECT_ID, TaiModelCatalog.SAM2_TINY_ENCODER_ID,
            TaiModelCatalog.SAM2_TINY_DECODER_ID);
        JSONObject ready = TaiLayeredPhoto.statusJson(full, all, Outcome.U2NET);
        assertTrue(ready.getBoolean("ready"));
        assertEquals("u2net", ready.getString("subject"));
        assertEquals(0L, ready.getLong("missingBytes"));

        JSONObject none = TaiLayeredPhoto.statusJson(TaiLayeredSet.of(DA3, Outcome.NONE), Collections.singletonList(DA3),
            Outcome.NONE);
        assertTrue(none.getBoolean("ready"));
        assertEquals("none", none.getString("subject"));
        assertEquals(1, none.getJSONArray("models").length());
    }

    @Test
    public void aDownloadResultCarriesTheCodeTheMessageAndTheFigures() throws Exception {
        TaiLayeredDownload.Result failed = new TaiLayeredDownload.Result(false, false, "hash_mismatch", "Check failed.",
            "ormbg", 5L, 10L);
        JSONObject json = TaiLayeredPhoto.resultJson(failed, 328_000_000L);
        assertFalse(json.getBoolean("ok"));
        assertEquals("hash_mismatch", json.getString("code"));
        assertEquals("Check failed.", json.getString("message"));
        assertEquals("ormbg", json.getString("modelId"));
        assertEquals(5L, json.getLong("doneBytes"));
        assertEquals(10L, json.getLong("bytesToFetch"));
        assertEquals(328_000_000L, json.getLong("setBytes"));
    }

    @Test
    public void whatADeleteRemovesNeverIncludesTheDepthModel() {
        List<String> installed = Arrays.asList(DA3, TaiModelCatalog.DEPTH_ANYTHING_V2_SMALL_ID, TaiModelCatalog.ORMBG_ID,
            TaiModelCatalog.SAM2_TINY_DECODER_ID);
        List<String> order = TaiLayeredPhoto.deleteOrder(TaiLayeredSet.LAYERED_ONLY_IDS, installed);
        assertEquals(Arrays.asList(TaiModelCatalog.ORMBG_ID, TaiModelCatalog.SAM2_TINY_DECODER_ID), order);
    }

    @Test
    public void deletionListsOnlyWhatIsInstalledInOrder() {
        assertEquals(Arrays.asList(TaiModelCatalog.ORMBG_ID, DA3),
            TaiLayeredPhoto.deleteOrder(Arrays.asList(TaiModelCatalog.ORMBG_ID, TaiModelCatalog.U2NET_SUBJECT_ID, DA3),
                Arrays.asList(DA3, TaiModelCatalog.ORMBG_ID, "gemma")));
        assertTrue(TaiLayeredPhoto.deleteOrder(Arrays.asList(DA3), Collections.<String>emptyList()).isEmpty());
    }

    @Test
    public void aHubSnapshotIsReadAsTheFlowNeedsIt() throws Exception {
        assertEquals(TaiLayeredDownload.State.INSTALLED, TaiLayeredPhoto.transferOf(snapshot("installed", "", "")).state);
        assertEquals(TaiLayeredDownload.State.RUNNING, TaiLayeredPhoto.transferOf(snapshot("downloading", "", "")).state);
        assertEquals(TaiLayeredDownload.State.QUEUED, TaiLayeredPhoto.transferOf(snapshot("queued", "", "")).state);
        assertEquals(TaiLayeredDownload.State.VERIFYING, TaiLayeredPhoto.transferOf(snapshot("verifying", "", "")).state);
        assertEquals(TaiLayeredDownload.State.FAILED, TaiLayeredPhoto.transferOf(snapshot("failed", "", "x")).state);
        assertEquals(TaiLayeredDownload.State.FAILED, TaiLayeredPhoto.transferOf(snapshot("cancelled", "", "")).state);
        assertEquals("x", TaiLayeredPhoto.transferOf(snapshot("failed", "", "x")).error);
        assertEquals(TaiLayeredDownload.State.PAUSED_AUTO, TaiLayeredPhoto.transferOf(snapshot("paused", "network", "")).state);
        assertEquals(TaiLayeredDownload.State.PAUSED_AUTO, TaiLayeredPhoto.transferOf(snapshot("paused", "app_closed", "")).state);
        assertEquals(TaiLayeredDownload.State.PAUSED_WAITING, TaiLayeredPhoto.transferOf(snapshot("paused", "user", "")).state);
        TaiLayeredDownload.Transfer full = TaiLayeredPhoto.transferOf(snapshot("paused", "no_space", ""));
        assertEquals(TaiLayeredDownload.State.PAUSED_WAITING, full.state);
        assertTrue(full.noSpace);
    }

    @Test
    public void theCliLinesStateTheSizeThenOneFigureThenTheEnd() throws Exception {
        assertEquals("size 328\n", TaiCliFormatter.layeredSizeLine(328_522_292L));
        assertEquals("size 240\n", TaiCliFormatter.layeredSizeLine(240_512_416L));
        assertEquals("download 0\n", TaiCliFormatter.layeredProgressLine(0L, 100L));
        assertEquals("download 50\n", TaiCliFormatter.layeredProgressLine(164_261_146L, 328_522_292L));
        assertEquals("download 100\n", TaiCliFormatter.layeredProgressLine(10L, 0L));
        assertEquals("done\n", TaiCliFormatter.layeredResultLines(new JSONObject().put("ok", true)));
        assertEquals("cancelled\n", TaiCliFormatter.layeredResultLines(new JSONObject().put("ok", false).put("cancelled", true)));
        assertEquals("error hash_mismatch: Check failed.\n", TaiCliFormatter.layeredResultLines(
            new JSONObject().put("ok", false).put("code", "hash_mismatch").put("message", "Check failed.")));
    }

    @Test
    public void theCliStatusIsReadableAndDeleteSaysHowMany() throws Exception {
        TaiLayeredSet set = TaiLayeredSet.of(DA3, Outcome.UNKNOWN);
        String text = TaiCliFormatter.format("layered-status",
            TaiLayeredPhoto.statusJson(set, Collections.<String>emptyList(), Outcome.UNKNOWN));
        assertTrue(text, text.contains("not on this phone yet"));
        assertTrue(text, text.contains("Size of the set: 328 MB"));
        assertTrue(text, text.contains("ormbg (subject, 176 MB): missing"));
        assertEquals("Deleted 2 models.\n", TaiCliFormatter.format("layered-delete",
            new JSONObject().put("ok", true).put("deleted", new JSONArray().put("a").put("b"))));
        assertEquals("No Layered photo models were on this phone.\n", TaiCliFormatter.format("layered-delete",
            new JSONObject().put("ok", true).put("deleted", new JSONArray())));
    }
}
