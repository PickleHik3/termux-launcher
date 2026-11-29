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
    public void maskClipsValuesOutsideZeroToOne() throws Exception {
        float[] probability = {-3f, 5f, 5f, -3f};
        Grey mask = readGrey(SubjectMath.maskPng(probability, 2, 2, 2, 2));
        assertArrayEquals(new byte[] {0, (byte) 255, (byte) 255, 0}, mask.pixels);
    }
}
