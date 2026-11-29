package com.termux.ai;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TaiSubjectModelsTest {
    @Test
    public void everyRamClassChoosesBiRefNetLite() {
        assertEquals(TaiModelCatalog.BIREFNET_LITE_ID, TaiSubjectModels.choose(0L));
        assertEquals(TaiModelCatalog.BIREFNET_LITE_ID, TaiSubjectModels.choose(12L << 30));
    }

    @Test
    public void onlyTheSubjectModelIsASubjectModel() {
        assertTrue(TaiSubjectModels.isSubjectModel(TaiModelCatalog.BIREFNET_LITE_ID));
        assertFalse(TaiSubjectModels.isSubjectModel(TaiModelCatalog.DEPTH_ANYTHING_3_SMALL_ID));
        assertTrue(TaiSubjectModels.isSubjectModel(TaiModelCatalog.SAM2_TINY_ENCODER_ID));
        assertFalse(TaiSubjectModels.isSubjectModel(TaiModelCatalog.SAM2_TINY_DECODER_ID));
        assertFalse(TaiSubjectModels.isSubjectModel(null));
    }

    @Test
    public void modelParsesShortNamesAndCatalogueIdsAndBlankIsBiRefNetLite() {
        assertEquals(TaiModelCatalog.BIREFNET_LITE_ID, TaiSubjectModels.model(null));
        assertEquals(TaiModelCatalog.BIREFNET_LITE_ID, TaiSubjectModels.model("  "));
        assertEquals(TaiModelCatalog.BIREFNET_LITE_ID, TaiSubjectModels.model("birefnet-lite"));
        assertEquals(TaiModelCatalog.U2NET_SUBJECT_ID, TaiSubjectModels.model("U2NET"));
        assertEquals(TaiModelCatalog.SAM2_TINY_ENCODER_ID, TaiSubjectModels.model("sam2-encoder"));
        assertEquals(TaiModelCatalog.U2NET_SUBJECT_ID, TaiSubjectModels.model(TaiModelCatalog.U2NET_SUBJECT_ID));
        assertEquals(TaiModelCatalog.ORMBG_ID, TaiSubjectModels.model("ormbg"));
        assertEquals(TaiModelCatalog.DIS_ISNET_ID, TaiSubjectModels.model("DIS-ISNet"));
        assertTrue(TaiSubjectModels.writesMask(TaiModelCatalog.ORMBG_ID));
        assertTrue(TaiSubjectModels.writesMask(TaiModelCatalog.DIS_ISNET_ID));
        assertNull(TaiSubjectModels.model("segformer"));
        assertNull(TaiSubjectModels.model(TaiModelCatalog.SAM2_TINY_DECODER_ID));
        assertTrue(TaiSubjectModels.writesMask(TaiModelCatalog.U2NET_SUBJECT_ID));
        assertFalse(TaiSubjectModels.writesMask(TaiModelCatalog.SAM2_TINY_ENCODER_ID));
    }

    @Test
    public void autoIsAnAccelerator() {
        assertEquals("auto", TaiSubjectModels.accelerator(" AUTO "));
    }

    @Test
    public void aTimingOnlyResultSaysNoMaskWasWritten() throws Exception {
        SubjectMaker.Result timed = new SubjectMaker.Result(true, false, "ok", "", "sam2.1-tiny-image-encoder", "auto",
            "gpu+cpu", 900L, 2500L, 3500L, 120L << 20, 1500L << 20, 2500L << 20, false, 1536L << 20, 1024L << 20);
        String lines = TaiCliFormatter.subjectResultLines(new JSONObject(timed.toJson().toString()), "");
        assertTrue(lines.startsWith("timed no mask written\n"));
        assertTrue(lines.contains("measure accelerator: asked auto, used gpu+cpu\n"));
    }

    @Test
    public void acceleratorIsCpuOrGpuAndBlankMeansCpu() {
        assertEquals("cpu", TaiSubjectModels.accelerator(null));
        assertEquals("cpu", TaiSubjectModels.accelerator("  "));
        assertEquals("gpu", TaiSubjectModels.accelerator("GPU"));
        assertEquals("cpu", TaiSubjectModels.accelerator(" cpu "));
        assertNull(TaiSubjectModels.accelerator("npu"));
    }

    @Test
    public void theCliLinesCarryTheResultAndEveryFigureOnSuccessAndFailure() throws Exception {
        SubjectMaker.Result ok = new SubjectMaker.Result(true, false, "ok", "", "birefnet-lite", "cpu", "cpu",
            1200L, 3400L, 4700L, 120L << 20, 2100L << 20, 1700L << 20, true, 1536L << 20, 1024L << 20);
        String lines = TaiCliFormatter.subjectResultLines(ok.toJson(), "/sdcard/mask.png");
        assertTrue(lines.startsWith("done /sdcard/mask.png\n"));
        assertTrue(lines.contains("measure accelerator: asked cpu, used cpu\n"));
        assertTrue(lines.contains("measure load: 1200 ms\n"));
        assertTrue(lines.contains("measure inference: 3400 ms\n"));
        assertTrue(lines.contains("measure total: 4700 ms\n"));
        assertTrue(lines.contains("measure memory before the load: 120 MB\n"));
        assertTrue(lines.contains("measure memory high-water mark: 2100 MB\n"));
        assertTrue(lines.contains("measure lowest free memory: 1700 MB\n"));

        SubjectMaker.Result failed = SubjectMaker.Result.refused("gpu_unavailable", "OpenCL not available",
            "birefnet-lite", "gpu");
        String failure = TaiCliFormatter.subjectResultLines(new JSONObject(failed.toJson().toString()), "/x.png");
        assertTrue(failure.startsWith("error gpu_unavailable: OpenCL not available\n"));
        assertTrue(failure.contains("measure accelerator: asked gpu, used none\n"));
        assertTrue(failure.contains("measure total: not measured\n"));
        assertEquals("download 100\n", TaiCliFormatter.subjectDownloadLine(140));
        assertEquals("stage running 25\n", TaiCliFormatter.subjectStageLine("running", 25));
    }
}
