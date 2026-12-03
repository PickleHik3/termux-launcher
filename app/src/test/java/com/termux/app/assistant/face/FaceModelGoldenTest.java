package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * The Java face must reproduce the Python generator's numbers. {@code face/golden.txt} holds
 * instantaneous coverage (RAW records: timeline plus raster) and LED-filtered chains (LED records:
 * a clip's raw frames run through persistence from frame zero, hue-clamped, no destination join)
 * written by {@code gen/dotface.py}. Every cell must be within 0.01 per channel.
 */
public class FaceModelGoldenTest {
    private static final float TOLERANCE = .01f;

    private final FaceTimeline timeline = new FaceTimeline();
    private double maxError;

    private static int ticksOf(String clip) {
        switch (clip) {
            case "listening_to_thinking": return 52;
            case "wake": return 61;
            case "ready_to_listening": return 43;
            case "thinking_to_answering": return 48;
            case "ready_to_pleased_to_ready": return 100;
            case "ready_to_unsure_to_ready": return 111;
            default: throw new IllegalArgumentException(clip);
        }
    }

    private void fill(String kind, String[] args, double t, int width, FaceParams out) {
        switch (kind) {
            case "state":
                timeline.stateAt(FaceState.valueOf(args[0].toUpperCase()), t, 0., width, out);
                break;
            case "gesture":
                timeline.gesture(FaceGesture.valueOf(args[0].toUpperCase()), t, width, out);
                break;
            case "reaction": {
                FaceState peak = args[0].contains("pleased") ? FaceState.PLEASED : FaceState.UNSURE;
                timeline.reaction(peak, t, ticksOf(args[0]) / 60., width, out);
                break;
            }
            case "change":
                timeline.change(FaceState.valueOf(args[0].toUpperCase()),
                        FaceState.valueOf(args[1].toUpperCase()), t, ticksOf(args[2]) / 60., width, out);
                break;
            default:
                throw new IllegalArgumentException(kind);
        }
    }

    private static float[] parse(String line, int n) {
        String[] parts = line.trim().split(" ");
        assertEquals(n, parts.length);
        float[] v = new float[n];
        for (int i = 0; i < n; i++) v[i] = Float.parseFloat(parts[i]);
        return v;
    }

    private void compare(String label, float[] expected, float[] actual) {
        for (int i = 0; i < expected.length; i++) {
            double e = Math.abs(expected[i] - actual[i]);
            if (e > maxError) maxError = e;
            assertTrue(label + " cell " + i + ": expected " + expected[i] + " got " + actual[i], e <= TOLERANCE);
        }
    }

    @Test
    public void javaMatchesTheGenerator() throws Exception {
        int records = 0;
        try (InputStream in = FaceModelGoldenTest.class.getResourceAsStream("/face/golden.txt");
             BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] h = line.split(" ");
                if (!h[0].equals("RAW") && !h[0].equals("LED")) continue;
                int width = Integer.parseInt(h[2]);
                String kind = h[3];
                String[] args = h[4].split(",");
                FaceRaster raster = new FaceRaster(width);
                float[] ea = parse(r.readLine(), raster.cells);
                float[] ew = parse(r.readLine(), raster.cells);
                FaceParams p = new FaceParams();
                float[] a = new float[raster.cells];
                float[] w = new float[raster.cells];
                String label = line;
                if (h[0].equals("RAW")) {
                    double t = Double.parseDouble(h[5]);
                    fill(kind, args, t, width, p);
                    raster.render(p, t, a, w);
                } else {
                    int idx = Integer.parseInt(h[5]);
                    float[] ta = new float[raster.cells];
                    float[] tw = new float[raster.cells];
                    fill(kind, args, 0., width, p);
                    raster.render(p, 0., a, w);
                    for (int k = 1; k <= idx; k++) {
                        double t = k / 60.;
                        fill(kind, args, t, width, p);
                        raster.render(p, t, ta, tw);
                        FaceLeds.respond(a, w, ta, tw, 1 / 60.);
                    }
                    FaceLeds.clamp(a, w);
                }
                compare(label + " accent", ea, a);
                compare(label + " white", ew, w);
                records++;
            }
        }
        assertTrue("records " + records, records >= 39);
        System.out.println("GOLDEN records=" + records + " maxError=" + maxError);
    }
}
