package com.termux.ai;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.zip.Inflater;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

public class SubjectMathTest {
    private static final float EPS = 1e-4f;

    private static int[] solid(int w, int h, int argb) {
        int[] pixels = new int[w * h];
        Arrays.fill(pixels, argb);
        return pixels;
    }

    @Test
    public void preprocessNormalisesWithTheImageNetMeanAndStd() {
        // A pure red photo: the red plane is (1 - mean) / std, the others (0 - mean) / std.
        float[] nchw = SubjectMath.preprocess(solid(5, 3, 0xFFFF0000), 5, 3, 8, 8);
        int plane = 8 * 8;
        assertEquals(3 * plane, nchw.length);
        float[] expected = {(1f - 0.485f) / 0.229f, (0f - 0.456f) / 0.224f, (0f - 0.406f) / 0.225f};
        for (int c = 0; c < 3; c++) {
            for (int i = 0; i < plane; i++) assertEquals("channel " + c, expected[c], nchw[c * plane + i], EPS);
        }
    }

    @Test
    public void preprocessKeepsTheChannelsPlanarAndTheRowsInOrder() {
        // 2x2 photo, top row white, bottom row black, resized to itself: rows stay top to bottom.
        int[] argb = {0xFFFFFFFF, 0xFFFFFFFF, 0xFF000000, 0xFF000000};
        float[] nchw = SubjectMath.preprocess(argb, 2, 2, 2, 2);
        float white = (1f - 0.485f) / 0.229f;
        float black = (0f - 0.485f) / 0.229f;
        assertEquals(white, nchw[0], EPS);
        assertEquals(white, nchw[1], EPS);
        assertEquals(black, nchw[2], EPS);
        assertEquals(black, nchw[3], EPS);
    }

    static final class Grey {
        int width;
        int height;
        byte[] pixels;
    }

    private static int int32(byte[] b, int at) {
        return ((b[at] & 0xFF) << 24) | ((b[at + 1] & 0xFF) << 16) | ((b[at + 2] & 0xFF) << 8) | (b[at + 3] & 0xFF);
    }

    static Grey readGrey(byte[] png) throws Exception {
        Grey grey = new Grey();
        ByteArrayOutputStream idat = new ByteArrayOutputStream();
        int at = 8;
        while (at < png.length) {
            int len = int32(png, at);
            String type = new String(png, at + 4, 4, "US-ASCII");
            int data = at + 8;
            if (type.equals("IHDR")) {
                grey.width = int32(png, data);
                grey.height = int32(png, data + 4);
                assertEquals(8, png[data + 8]);
                assertEquals(0, png[data + 9]);
            } else if (type.equals("IDAT")) {
                idat.write(png, data, len);
            }
            at = data + len + 4;
        }
        Inflater inflater = new Inflater();
        inflater.setInput(idat.toByteArray());
        byte[] raw = new byte[(grey.width + 1) * grey.height];
        int got = 0;
        while (got < raw.length && !inflater.finished()) got += inflater.inflate(raw, got, raw.length - got);
        assertEquals(raw.length, got);
        grey.pixels = new byte[grey.width * grey.height];
        for (int y = 0; y < grey.height; y++) {
            System.arraycopy(raw, y * (grey.width + 1) + 1, grey.pixels, y * grey.width, grey.width);
        }
        return grey;
    }

    @Test
    public void maskIsWhiteWhereTheSubjectIs() throws Exception {
        int w = 16;
        int h = 8;
        float[] probability = new float[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) probability[y * w + x] = x < w / 2 ? 1f : 0f;
        }
        Grey mask = readGrey(SubjectMath.maskPng(probability, w, h, 40, 20));
        assertEquals(40, mask.width);
        assertEquals(20, mask.height);
        assertEquals(255, mask.pixels[10 * 40 + 2] & 0xFF);
        assertEquals(0, mask.pixels[10 * 40 + 37] & 0xFF);
    }

    @Test
    public void maskFollowsThePhotosAspectAndNeverExceedsTheLongerSide() throws Exception {
        float[] probability = new float[16 * 16];
        Grey landscape = readGrey(SubjectMath.maskPng(probability, 16, 16, 4000, 3000));
        assertEquals(1024, landscape.width);
        assertEquals(768, landscape.height);
        Grey portrait = readGrey(SubjectMath.maskPng(probability, 16, 16, 600, 900));
        assertEquals(600, portrait.width);
        assertEquals(900, portrait.height);
    }

    @Test
    public void preprocessCanDivideByThePicturesOwnMaximumInsteadOf255() {
        // A dim picture whose largest channel value is 51: by its maximum that value is 1.0, by 255 it is 0.2.
        int[] argb = solid(4, 4, 0xFF330000);
        float[] byMax = SubjectMath.preprocess(argb, 4, 4, 4, 4, SubjectModelProfile.Scale.DIVIDE_MAX);
        float[] by255 = SubjectMath.preprocess(argb, 4, 4, 4, 4, SubjectModelProfile.Scale.DIVIDE_255);
        assertEquals((1f - 0.485f) / 0.229f, byMax[0], EPS);
        assertEquals((0.2f - 0.485f) / 0.229f, by255[0], EPS);
        assertEquals((0f - 0.456f) / 0.224f, byMax[16], EPS);
        assertArrayEquals(by255, SubjectMath.preprocess(argb, 4, 4, 4, 4), EPS);
    }

    @Test
    public void aBlackPictureIsNotDividedByZero() {
        float[] nchw = SubjectMath.preprocess(solid(2, 2, 0xFF000000), 2, 2, 2, 2, SubjectModelProfile.Scale.DIVIDE_MAX);
        assertEquals((0f - 0.485f) / 0.229f, nchw[0], EPS);
    }

    @Test
    public void eachModelsNormalisationIsApplied() {
        int[] argb = solid(2, 2, 0xFFFF0000);
        float[] ormbg = SubjectMath.preprocess(argb, 2, 2, 2, 2, SubjectModelProfile.ORMBG);
        assertEquals(1f, ormbg[0], EPS);
        assertEquals(0f, ormbg[4], EPS);
        float[] dis = SubjectMath.preprocess(argb, 2, 2, 2, 2, SubjectModelProfile.DIS_ISNET);
        assertEquals(0.5f, dis[0], EPS);
        assertEquals(-0.5f, dis[4], EPS);
        float[] birefnet = SubjectMath.preprocess(argb, 2, 2, 2, 2, SubjectModelProfile.BIREFNET_LITE);
        assertEquals((1f - 0.485f) / 0.229f, birefnet[0], EPS);
    }

    @Test
    public void minMaxOutputRuleStretchesToZeroOneAndAFlatMapIsZero() {
        float[] stretched = SubjectMath.applyOutput(new float[] {2f, 4f, 6f, 10f}, SubjectModelProfile.Output.MIN_MAX);
        assertArrayEquals(new float[] {0f, 0.25f, 0.5f, 1f}, stretched, EPS);
        float[] flat = SubjectMath.applyOutput(new float[] {3f, 3f, 3f}, SubjectModelProfile.Output.MIN_MAX);
        assertArrayEquals(new float[] {0f, 0f, 0f}, flat, EPS);
        float[] asIs = {-1f, 0.3f, 7f};
        assertArrayEquals(new float[] {-1f, 0.3f, 7f}, SubjectMath.applyOutput(asIs, SubjectModelProfile.Output.AS_IS), EPS);
        assertEquals(SubjectModelProfile.Output.MIN_MAX, SubjectModelProfile.ORMBG.output);
        assertEquals(SubjectModelProfile.Norm.NONE, SubjectModelProfile.ORMBG.norm);
        assertEquals(SubjectModelProfile.Norm.MINUS_HALF, SubjectModelProfile.DIS_ISNET.norm);
        assertEquals(SubjectModelProfile.Output.AS_IS, SubjectModelProfile.DIS_ISNET.output);
        assertEquals(1024, SubjectModelProfile.ORMBG.inputSide);
        assertEquals(1024, SubjectModelProfile.DIS_ISNET.inputSide);
    }

    @Test
    public void theProfilesDescribeEachModel() {
        SubjectModelProfile u2net = SubjectModelProfile.forId(TaiModelCatalog.U2NET_SUBJECT_ID);
        assertEquals(320, u2net.inputSide);
        assertEquals(SubjectModelProfile.Scale.DIVIDE_MAX, u2net.scale);
        assertEquals(true, u2net.producesMask);
        SubjectModelProfile birefnet = SubjectModelProfile.forId(TaiModelCatalog.BIREFNET_LITE_ID);
        assertEquals(1024, birefnet.inputSide);
        assertEquals(SubjectModelProfile.Scale.DIVIDE_255, birefnet.scale);
        SubjectModelProfile sam = SubjectModelProfile.forId(TaiModelCatalog.SAM2_TINY_ENCODER_ID);
        assertEquals(1024, sam.inputSide);
        assertEquals(SubjectModelProfile.Scale.DIVIDE_255, sam.scale);
        assertEquals(false, sam.producesMask);
        org.junit.Assert.assertNull(SubjectModelProfile.forId("u2net"));
    }

    @Test
    public void maskClipsValuesOutsideZeroToOne() throws Exception {
        float[] probability = {-3f, 5f, 5f, -3f};
        Grey mask = readGrey(SubjectMath.maskPng(probability, 2, 2, 2, 2));
        assertArrayEquals(new byte[] {0, (byte) 255, (byte) 255, 0}, mask.pixels);
    }
}
