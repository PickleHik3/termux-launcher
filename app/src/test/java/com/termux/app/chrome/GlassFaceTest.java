package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Rect;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The part of a slab its small face shader draws: only what the whole program leaves flat. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
public class GlassFaceTest {

    private static final float DENSITY = 2.625f;
    private static final GlassRefraction.Look LOOK = GlassRefraction.Look.DEFAULT;

    private final Rect mFace = new Rect();

    private static GlassRefraction.Program pane(float radiusPx) {
        GlassRefraction.Program program =
            GlassRefraction.Program.recording(DENSITY, new RecordingUniforms());
        program.setLook(LOOK);
        program.setRect(0f, 0f, 1000f, 1800f, radiusPx);
        return program;
    }

    /** How deep the px at (x, y) is in the pane's rounded rect: the program's own distance field. */
    private static float depth(float x, float y, float radiusPx) {
        float qx = Math.abs(x - 500f) - 500f + radiusPx;
        float qy = Math.abs(y - 900f) - 900f + radiusPx;
        return -(Math.min(Math.max(qx, qy), 0f)
            + (float) Math.hypot(Math.max(qx, 0f), Math.max(qy, 0f)) - radiusPx);
    }

    @Test
    public void theFaceStandsClearOfTheLensAndTheRimAtAnyCorner() {
        float reach = GlassRefraction.slabReachPx(LOOK, DENSITY);
        for (float radius : new float[] {0f, 20f, 80f, 200f}) {
            assertTrue(pane(radius).faceRect(mFace));
            String at = "corner " + radius + " face " + mFace;
            assertTrue(at, depth(mFace.left + 0.5f, mFace.top + 0.5f, radius) >= reach);
            assertTrue(at, depth(mFace.right - 0.5f, mFace.centerY(), radius) >= reach);
            assertTrue(at + " is most of the pane",
                mFace.width() * (long) mFace.height() > 0.6f * 1000 * 1800);
        }
    }

    @Test
    public void aSlabTouchedOrTurnedIsDrawnWhole() {
        GlassRefraction.Program touched = pane(20f);
        touched.setTouch(10f, 10f, 100f, 0.5f);
        assertFalse(touched.faceRect(mFace));
        touched.clearTouch();
        assertTrue(touched.faceRect(mFace));

        GlassRefraction.Program turned = pane(20f);
        turned.setPose(0.2f, 0f, 1f);
        assertFalse(turned.faceRect(mFace));
        turned.setPose(0f, 0f, 0.9f);
        assertFalse(turned.faceRect(mFace));
        turned.clearPose();
        assertTrue(turned.faceRect(mFace));
    }

    /** A pane not in front is dimmed by a filter on its paint: the face takes it and loses it with the pane. */
    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void aFaceLosesThePanesDimWithThePane() {
        android.graphics.Bitmap px =
            android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(px);
        android.graphics.Paint pane = new android.graphics.Paint();
        pane.setColor(android.graphics.Color.WHITE);
        android.graphics.Paint face = new android.graphics.Paint(pane);
        android.graphics.ColorFilter dim = new android.graphics.PorterDuffColorFilter(
            android.graphics.Color.RED, android.graphics.PorterDuff.Mode.SRC);
        for (int turn = 0; turn < 2; turn++) {
            pane.setColorFilter(dim);
            for (int draw = 0; draw < 2; draw++) {
                GlassPrograms.likePaint(face, pane);
                canvas.drawRect(0f, 0f, 1f, 1f, face);
                assertEquals("dimmed", android.graphics.Color.RED, px.getPixel(0, 0));
                // The band round the face is drawn with the pane's own paint on some frames.
                if (draw == 1) canvas.drawRect(0f, 0f, 1f, 1f, pane);
            }
            pane.setColorFilter(null);
            for (int draw = 0; draw < 2; draw++) {
                GlassPrograms.likePaint(face, pane);
                canvas.drawRect(0f, 0f, 1f, 1f, face);
                assertEquals("in front, draw " + draw, android.graphics.Color.WHITE, px.getPixel(0, 0));
            }
        }
    }

    @Test
    public void aStripTheLensCoversHasNoFace() {
        GlassRefraction.Program strip = pane(20f);
        strip.setRect(0f, 0f, 1000f, 60f, 20f);
        assertFalse(strip.faceRect(mFace));
    }

    /** A write the face shader does not declare throws on a phone, and one it misses goes stale. */
    @Test
    public void theFaceTakesExactlyTheUniformsItDeclares() {
        Set<String> declared = new HashSet<>();
        Matcher uniform = Pattern.compile("uniform \\w+ (\\w+);").matcher(GlassRefraction.FACE_AGSL);
        while (uniform.find()) declared.add(uniform.group(1));
        assertEquals(declared, GlassRefraction.FACE_UNIFORMS);
    }

    /** The rest program is the whole one with uniforms fixed: one still open is a branch it pays for. */
    @Test
    public void theRestProgramLeavesNothingOfWhatIsOffToTheUniforms() {
        String rest = GlassRefraction.restAgsl(GlassRefraction.AGSL);
        for (String off : new String[] {"uTouchActive", "uPose", "uPoseLight", "uConcave", "uUnder",
            "uFaceClarity", "uDim", "uSizeLens"}) {
            assertTrue(off, Pattern.compile("const \\w+ " + off + " = ").matcher(rest).find());
            assertFalse(off, Pattern.compile("uniform \\w+ " + off + ";").matcher(rest).find());
        }
        assertTrue("the picture is still told", rest.contains("uniform float2 uFrameOffset;"));
    }

    /**
     * A constant 0 has no direction: Android 13's compiler folds {@code normalize} of one to a
     * division by zero and refuses the whole program, and the glass is drawn plain.
     */
    @Test
    public void theRestProgramTakesNoDirectionOfAConstantZero() {
        String rest = GlassRefraction.restAgsl(GlassRefraction.AGSL);
        java.util.regex.Matcher zero = Pattern
            .compile("const float\\d (\\w+) = float\\d\\(0\\.0(?:, 0\\.0|\\))").matcher(rest);
        int seen = 0;
        while (zero.find()) {
            seen++;
            assertFalse(zero.group(1), rest.contains("normalize(" + zero.group(1)));
        }
        assertTrue("the constants are still written this way", seen > 0);
    }

    @Test
    public void onlyASlabWithNothingOnItIsAtRest() {
        assertTrue(pane(20f).atRest());
        GlassRefraction.Program lit = pane(20f);
        lit.setUnderLight(1f, 0f, 0f, 0.5f);
        assertFalse(lit.atRest());
        assertTrue("its face takes no light", lit.faceRect(mFace));
        GlassRefraction.Program touched = pane(20f);
        touched.setTouch(10f, 10f, 100f, 0.5f);
        assertFalse(touched.atRest());
        GlassRefraction.Program turned = pane(20f);
        turned.setPose(0.2f, 0f, 1f);
        assertFalse(turned.atRest());
    }
}
