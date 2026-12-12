package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The light beneath the slab (ADR 0033, amendment 2026-12-03): its uniform, how much of it a bent
 * ray sees, where the program adds it, and that a window's glass keeps it across a re-dress.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class UnderLightTest {

    private static final int ACCENT = 0xFF3366CC;

    @Test public void theUniformIsTheColourInLinearLightAndTheStrength() {
        float[] u = new float[4];
        UnderLight.uniform(ACCENT, 1f, u);
        assertEquals(UnderLight.toLinear(0x33), u[0], 1e-6f);
        assertEquals(UnderLight.toLinear(0x66), u[1], 1e-6f);
        assertEquals(UnderLight.toLinear(0xCC), u[2], 1e-6f);
        assertEquals(1f, u[3], 0f);
        UnderLight.uniform(0xFFFFFFFF, 0.5f, u);
        assertEquals(1f, u[0], 1e-6f);
        assertEquals(0.5f, u[3], 0f);
    }

    @Test public void aLampThatIsOutWritesNothing() {
        float[] u = {9f, 9f, 9f, 9f};
        UnderLight.uniform(ACCENT, 0f, u);
        for (float v : u) assertEquals(0f, v, 0f);
    }

    @Test public void linearLightFollowsTheSrgbCurve() {
        assertEquals(0f, UnderLight.toLinear(0), 0f);
        assertEquals(1f, UnderLight.toLinear(255), 1e-6f);
        // Mid grey is about a fifth of the light, not half.
        assertEquals(0.2159f, UnderLight.toLinear(128), 1e-3f);
    }

    @Test public void theFaceSeesNoneAndTheSteepestLeanSeesTheWholeLamp() {
        assertEquals(0f, UnderLight.seenShare(0f, 1f), 0f);
        assertEquals(1f, UnderLight.seenShare(1f, 1f), 1e-6f);
        assertEquals(0.5f, UnderLight.seenShare(1f, 0.5f), 1e-6f);
        // It rises with the lean's cube: only the steepest leans meet much of the flat lamp.
        float half = UnderLight.seenShare(0.5f, 1f);
        assertEquals(0.125f, half, 1e-6f);
        assertTrue(UnderLight.seenShare(0.8f, 1f) > half);
    }

    @Test public void theLightStaysInTheOutermostDpOrTwoAtEveryDepth() {
        // A large window's zone (32 dp) at a density of 2.625, slabs from thin to thick.
        float density = 2.625f;
        float zone = GlassSlab.LENS_DP * density;
        for (float depthDp : new float[] {6f, 12f, 18f, 24f}) {
            float t = depthDp * density;
            float atEdge = UnderLight.seenShare(UnderLight.leanAt(GlassSlab.DEFAULT, 0.5f, zone, t), 1f);
            float at2dp = UnderLight.seenShare(UnderLight.leanAt(GlassSlab.DEFAULT, 2f * density, zone, t), 1f);
            float at4dp = UnderLight.seenShare(UnderLight.leanAt(GlassSlab.DEFAULT, 4f * density, zone, t), 1f);
            float at8dp = UnderLight.seenShare(UnderLight.leanAt(GlassSlab.DEFAULT, 8f * density, zone, t), 1f);
            String at = "depth " + depthDp + " dp: " + atEdge + " " + at2dp + " " + at4dp + " " + at8dp;
            assertTrue(at + ": lit at the outline", atEdge > 0.15f);
            assertTrue(at + ": a trace by 2 dp", at2dp < 0.1f);
            assertTrue(at + ": barely anything by 4 dp", at4dp < 0.03f);
            assertTrue(at + ": nothing to see by 8 dp", at8dp < 0.005f);
            assertTrue(at + ": falls inward", atEdge > at2dp && at2dp > at4dp && at4dp >= at8dp);
        }
    }

    @Test public void theLampIsTheAccentsOwnColourWhereTheRayMeetsItWhole() {
        assertEquals(1f, UnderLight.LAMP_RADIANCE, 0f);
        assertEquals(0.5f, UnderLight.seenLevel(0.1f, 0.5f, 1f, 1f), 1e-6f);
        assertEquals("the face keeps its ground", 0.1f, UnderLight.seenLevel(0.1f, 0.5f, 0f, 1f), 1e-6f);
    }

    @Test public void theProgramSeesTheLampByTheLeanBeforeTheFresnelLetsItThrough() {
        String agsl = GlassRefraction.AGSL;
        assertTrue(agsl.contains("uniform float4 uUnder;"));
        assertTrue(agsl.contains("const float kUnderPow = " + UnderLight.LEAN_POWER + ";"));
        int lean = agsl.indexOf("lean = float3(shiftR, shiftG, shiftB)");
        assertTrue(agsl.contains("const float kUnderRadiance = " + UnderLight.LAMP_RADIANCE + ";"));
        int mixAt = agsl.indexOf("lin = mix(lin, uUnder.rgb * kUnderRadiance, seen);");
        int fresnel = agsl.indexOf("lin = lin * (1.0 - fres) + sky;");
        assertTrue("the lean is the bend's", lean > agsl.indexOf("shiftG = slabT * bendT;"));
        assertTrue("seen by the lean", mixAt > lean);
        assertTrue("let through by the Fresnel after", fresnel > mixAt);
        // No constant ring: the term reads no distance from the outline of its own.
        String term = agsl.substring(agsl.indexOf("if (uUnder.w > 0.0) {", lean + 1), mixAt);
        assertTrue(term, !term.contains("inside"));
    }

    @Test public void theStoredFrameKeepsItsLightAndAStackHandsItOn() {
        Bitmap frame = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888);
        SharedFrameDrawable backdrop = new SharedFrameDrawable(frame, new Rect(0, 0, 10, 10), null,
            out -> { out[0] = 0; out[1] = 0; });
        LayerDrawable stack = new LayerDrawable(new Drawable[] {backdrop, new ColorDrawable(0x40000000)});
        UnderLight.apply(stack, ACCENT, 1f);
        assertEquals(1f, backdrop.underLightStrength(), 0f);
        UnderLight.apply(stack, ACCENT, 0f);
        assertEquals(0f, backdrop.underLightStrength(), 0f);
    }

    @Test public void aWindowsGlassKeepsItsLightWhenItIsDressedAgain() {
        TrmxGlassWear.SwappingGlass worn = new TrmxGlassWear.SwappingGlass();
        Bitmap frame = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888);
        SharedFrameDrawable first = new SharedFrameDrawable(frame, new Rect(0, 0, 10, 10), null,
            out -> { out[0] = 0; out[1] = 0; });
        worn.show(first);
        worn.setUnderLight(ACCENT, 0.5f);
        assertEquals(0.5f, first.underLightStrength(), 0f);
        SharedFrameDrawable landed = new SharedFrameDrawable(frame, new Rect(0, 0, 10, 10), null,
            out -> { out[0] = 0; out[1] = 0; });
        worn.show(landed);
        assertEquals("a landed frame is lit as the one before", 0.5f, landed.underLightStrength(), 0f);
    }

    @Test public void applyAnswersWhetherAPartDrawsTheLight() {
        Bitmap frame = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888);
        SharedFrameDrawable plain = new SharedFrameDrawable(frame, new Rect(0, 0, 10, 10), null,
            out -> { out[0] = 0; out[1] = 0; });
        LayerDrawable stack = new LayerDrawable(new Drawable[] {plain, new ColorDrawable(0x40000000)});
        assertEquals("a part answers by whether its program runs", plain.refracts(), UnderLight.apply(stack, ACCENT, 1f));
        assertEquals(false, UnderLight.apply(new ColorDrawable(0x40000000), ACCENT, 1f));
        assertEquals(false, UnderLight.apply(null, ACCENT, 1f));
        TrmxGlassWear.SwappingGlass empty = new TrmxGlassWear.SwappingGlass();
        assertEquals("nothing worn yet", false, UnderLight.apply(empty, ACCENT, 1f));
    }

    /** A glass that answers that it draws the light. */
    private static final class LitStub extends ColorDrawable implements UnderLight.Lit {
        LitStub() { super(0x40000000); }
        @Override public boolean setUnderLight(int colour, float strength) { return true; }
    }

    @Test public void aSwapThatChangesWhetherTheGlassLightsTellsItsOwnerOnce() {
        TrmxGlassWear.SwappingGlass worn = new TrmxGlassWear.SwappingGlass();
        int[] calls = {0};
        UnderLight.watch(worn, () -> calls[0]++);
        worn.setUnderLight(ACCENT, 1f);
        assertEquals("the owner's own dress is not a swap", 0, calls[0]);
        worn.show(new LitStub());
        assertEquals("plain to lit", 1, calls[0]);
        worn.show(new LitStub());
        assertEquals("lit to lit: unchanged", 1, calls[0]);
        worn.show(new ColorDrawable(0x40000000));
        assertEquals("lit to plain", 2, calls[0]);
        worn.show(null);
        assertEquals("plain to none: unchanged", 2, calls[0]);
        UnderLight.watch(worn, null);
        worn.show(new LitStub());
        assertEquals("a cleared listener hears nothing", 2, calls[0]);
    }

    @Test public void zeroDepthCannotShowUnderLight() {
        Bitmap frame = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888);
        SharedFrameDrawable glass = new SharedFrameDrawable(frame, new Rect(0, 0, 10, 10), null,
            out -> { out[0] = 0; out[1] = 0; });
        glass.setRefraction(new GlassRefraction.Look(0, 3, 40), 1f, 8f, 0);
        assertEquals("no lens zone, no light", false, UnderLight.apply(glass, ACCENT, 1f));
        assertEquals(false, glass.canShowUnderLight());
    }

    @Test public void aLookThatGainsOrLosesItsLensZoneTellsTheOwnerThroughASwappingGlass() {
        Bitmap frame = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888);
        SharedFrameDrawable shared = new SharedFrameDrawable(frame, new Rect(0, 0, 10, 10), null,
            out -> { out[0] = 0; out[1] = 0; });
        shared.setRefraction(new GlassRefraction.Look(9, 3, 40), 1f, 8f, 0);
        TrmxGlassWear.SwappingGlass worn = new TrmxGlassWear.SwappingGlass();
        worn.show(shared);
        int[] calls = {0};
        UnderLight.watch(worn, () -> calls[0]++);
        shared.setRefraction(new GlassRefraction.Look(9, 3, 40), 1f, 8f, 0);
        assertEquals("the same look is nothing", 0, calls[0]);
        shared.setRefraction(new GlassRefraction.Look(0, 3, 40), 1f, 8f, 0);
        assertEquals("Depth to 0", 1, calls[0]);
        shared.setRefraction(new GlassRefraction.Look(12, 3, 40), 1f, 8f, 0);
        assertEquals("Depth back above 0", 2, calls[0]);
        shared.setRefraction(new GlassRefraction.Look(14, 3, 40), 1f, 8f, 0);
        assertEquals("Depth changed, lens zone unchanged", 2, calls[0]);
        UnderLight.watch(worn, null);
        shared.setRefraction(new GlassRefraction.Look(0, 3, 40), 1f, 8f, 0);
        assertEquals("a cleared listener hears nothing", 2, calls[0]);
    }

    @Test public void aGlassesCornerReachesItsProgramAndSurvivesASwap() {
        Bitmap frame = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888);
        SharedFrameDrawable first = new SharedFrameDrawable(frame, new Rect(0, 0, 10, 10), null,
            out -> { out[0] = 0; out[1] = 0; });
        first.setRefraction(new GlassRefraction.Look(9, 3, 40), 1f, 20f, 0);
        TrmxGlassWear.SwappingGlass worn = new TrmxGlassWear.SwappingGlass();
        worn.show(first);
        GlassCorner.apply(new LayerDrawable(new Drawable[] {worn}), 5f);
        assertEquals(5f, first.refractionRadiusPx(), 0f);
        SharedFrameDrawable landed = new SharedFrameDrawable(frame, new Rect(0, 0, 10, 10), null,
            out -> { out[0] = 0; out[1] = 0; });
        landed.setRefraction(new GlassRefraction.Look(9, 3, 40), 1f, 20f, 0);
        worn.show(landed);
        assertEquals("a landed frame takes the corner as it stands", 5f, landed.refractionRadiusPx(), 0f);
    }
}
