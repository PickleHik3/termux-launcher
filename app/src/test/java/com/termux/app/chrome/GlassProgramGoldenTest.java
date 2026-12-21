package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Shader;
import android.os.Build;

import androidx.annotation.NonNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;

/**
 * What the glass program is: its shader text, and the uniforms it is given for each Look and way
 * of drawing. Both are pinned, so a change to the paint module that should draw the same pixels
 * is seen to write the same program. A change that means to move them rewrites the golden: the
 * failure names the file holding what the program now writes.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
public class GlassProgramGoldenTest {

    private static final float DENSITY = 2.75f;

    @Test
    public void theShaderTextIsTheGoldenOne() throws IOException {
        assertGolden("glass-program.agsl",
            GlassRefraction.agsl(GlassRim.DEFAULT, GlassSlab.DEFAULT));
    }

    @Test
    public void eachLookAndWayOfDrawingWritesTheGoldenUniforms() throws IOException {
        Map<String, GlassRefraction.Look> looks = new java.util.LinkedHashMap<>();
        GlassRefraction.Look base = GlassRefraction.Look.DEFAULT;
        looks.put("default", base);
        looks.put("concave", base.withConcave(true));
        looks.put("edge 40", base.withEdgeShare(40));
        looks.put("clear face", base.withFaceTerms(60, 20, 30));
        looks.put("shine 150", base.withShine(150));
        looks.put("coloured", base.withColour(140, 0x3366AAFF));
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, GlassRefraction.Look> look : looks.entrySet()) {
            for (Way way : Way.values()) {
                out.append("## ").append(look.getKey()).append(" / ").append(way).append('\n');
                out.append(written(look.getValue(), way)).append('\n');
            }
        }
        assertGolden("glass-program-uniforms.txt", out.toString());
    }

    @Test
    public void everyUniformTheProgramDeclaresIsWritten() {
        // A program given everything a surface can give it writes every uniform it declares: one
        // left unwritten would read 0 on the phone, whatever the surface said.
        RecordingUniforms record = new RecordingUniforms();
        GlassRefraction.Program program = GlassRefraction.Program.recording(2f, record);
        program.setLook(GlassRefraction.Look.DEFAULT.withColour(140, 0x3366AAFF));
        program.setRect(0f, 0f, 300f, 120f, 24f);
        android.graphics.Shader frame = new android.graphics.BitmapShader(
            android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888),
            android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP);
        program.setInput(frame);
        program.setClarityInput(frame, 2f, 2f);
        program.setFrameSize(270f, 600f);
        program.setStarless(4f, 2f);
        program.setTouch(10f, 10f, 40f, 1f);
        program.setLens(50f, 50f, 20f, 10f, 10f, 1f);
        program.setPose(0.1f, 0.1f, 1.02f);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("uniform (\\w+) (\\w+);").matcher(GlassRefraction.AGSL);
        int seen = 0;
        java.util.Set<String> declared = new java.util.HashSet<>();
        while (m.find()) {
            seen++;
            declared.add(m.group(2));
            String type = m.group(1), name = m.group(2);
            org.junit.Assert.assertTrue(type + " is an AGSL type",
                type.matches("shader|float[234]?|half[234]?"));
            if (type.equals("shader")) {
                org.junit.Assert.assertTrue(name + " is bound as an input", record.bound(name));
            } else {
                // A count the shader does not declare throws on the phone, and every glass then
                // draws plain: the floats written are the ones declared.
                float[] written = record.get(name);
                org.junit.Assert.assertNotNull(name + " is written", written);
                char last = type.charAt(type.length() - 1);
                int count = Character.isDigit(last) ? last - '0' : 1;
                assertEquals(name + " is a " + type, count, written.length);
            }
        }
        org.junit.Assert.assertTrue(seen > 20);
        // A uniform the shader does not declare throws on the phone too: nothing is written that
        // is not declared.
        for (String name : record.names()) {
            org.junit.Assert.assertTrue(name + " is declared", declared.contains(name));
        }
    }

    /** How a surface draws through the program. */
    private enum Way {
        /** A stored frame bound as the picture (a drawable's paint). */
        PICTURE,
        /** A stored frame with a clearer one of its own. */
        PICTURE_CLEAR,
        /** A RenderEffect over a live picture, turned. */
        EFFECT_BACKDROP,
        /** A RenderEffect over a view's own icons and text. */
        EFFECT_OWN,
        /** A picture under a finger, turned, with the dock's shelf and a light beneath. */
        PICTURE_TOUCHED_TURNED
    }

    /** The program as a surface of 300×120 px at radius 24 leaves it, uniform by uniform. */
    @NonNull
    private static String written(@NonNull GlassRefraction.Look look, @NonNull Way way) {
        RecordingUniforms record = new RecordingUniforms();
        GlassRefraction.Program program = GlassRefraction.Program.recording(DENSITY, record);
        program.setLook(look);
        program.setRect(10f, 20f, 310f, 140f, 24f);
        switch (way) {
            case PICTURE:
            case PICTURE_TOUCHED_TURNED:
                program.setInput(frame());
                program.setAim(4f, 4f, -12f, -30f);
                program.setFrameSize(270f, 600f);
                break;
            case PICTURE_CLEAR:
                program.setInput(frame());
                program.setClarityInput(frame(), 2f, 2f);
                program.setAim(4f, 4f, -12f, -30f);
                program.setFrameSize(270f, 600f);
                break;
            case EFFECT_BACKDROP:
                program.setBackdropContent(true);
                // Turned: its shift is held to what the live picture holds past the outline.
                program.setShiftReach(18f);
                program.setPose(0.12f, -0.05f, 1.02f);
                break;
            case EFFECT_OWN:
            default:
                break;
        }
        if (way == Way.PICTURE_TOUCHED_TURNED) {
            program.setTouch(120f, 60f, 90f, 0.8f);
            program.setPose(0.12f, -0.05f, 1.02f);
            program.setDockSurface(6f, 0.5f);
            program.setUnderLight(0.2f, 0.3f, 0.9f, 0.4f);
        }
        return record.toString();
    }

    @NonNull
    private static Shader frame() {
        return new BitmapShader(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888),
            Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
    }

    /**
     * Compares {@code actual} to the golden resource {@code name}. On a mismatch, what was written
     * goes to {@code build/glass-golden/<name>}, to look at and copy over the golden if meant.
     */
    static void assertGolden(@NonNull String name, @NonNull String actual)
            throws IOException {
        String golden;
        try (InputStream in = GlassProgramGoldenTest.class.getResourceAsStream(name)) {
            golden = in == null ? null : new String(readAll(in), StandardCharsets.UTF_8);
        }
        if (actual.equals(golden)) return;
        File written = new File("build/glass-golden/" + name);
        written.getParentFile().mkdirs();
        Files.write(written.toPath(), actual.getBytes(StandardCharsets.UTF_8));
        assertEquals("the program moved from the golden " + name + "; what it writes now is in "
            + written.getAbsolutePath(), golden, actual);
    }

    @NonNull
    private static byte[] readAll(@NonNull InputStream in) throws IOException {
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) > 0) bytes.write(buffer, 0, n);
        return bytes.toByteArray();
    }
}
