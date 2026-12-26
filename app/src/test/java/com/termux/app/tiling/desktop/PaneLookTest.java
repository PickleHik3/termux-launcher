package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PaneLookTest {

    @Test public void aSmallTileClampsTheGlobalRadius() {
        // 14dp at density 2 is 28px; a 60px-high tile may claim a third of its short side: 20px.
        assertEquals(20f, PaneLook.cornerPx(14, 2f, 400, 60), 0f);
        assertEquals(28f, PaneLook.cornerPx(14, 2f, 400, 600), 0f);
    }

    /** Halves of two fades laid over each other let the wallpaper through: the middle of the way was darker than its ends. */
    @Test public void aGroundComingInBehindWhatFadesCoversTheSameAllTheWay() {
        for (float opacity : new float[] {0f, 0.4f, 0.8f, 1f}) {
            for (float shown = 1f; shown > 0f; shown -= 0.125f) {
                float ground = opacity * PaneLook.groundBehind(shown, opacity);
                assertEquals("opacity " + opacity + " at " + shown, opacity,
                    1f - (1f - ground) * (1f - opacity * shown), 1e-4f);
            }
            assertEquals("none behind what shows whole", 0f, PaneLook.groundBehind(1f, opacity), 0f);
            assertEquals("whole once it is gone", 1f, PaneLook.groundBehind(0f, opacity), 0f);
        }
    }

    @Test public void aPaneWithNoSizeYetHasNoRadius() {
        assertEquals(0f, PaneLook.cornerPx(14, 2f, 0, 0), 0f);
    }

    @Test public void aSquareCornerStaysSquare() {
        assertEquals(0f, PaneLook.cornerPx(0, 3f, 500, 500), 0f);
    }

    @Test public void opacityStaysInItsRange() {
        assertEquals(20, PaneLook.clampOpacity(0));
        assertEquals(100, PaneLook.clampOpacity(250));
        assertEquals(0.5f, PaneLook.linuxAlpha(50), 0f);
        assertEquals(1f, PaneLook.linuxAlpha(100), 0f);
    }

    @Test public void onlyAnUnfocusedPaneIsDimmed() {
        assertEquals(0, PaneLook.dimAlpha(true, 40));
        assertEquals(0, PaneLook.dimAlpha(false, 0));
        assertEquals(102, PaneLook.dimAlpha(false, 40));
        assertEquals(153, PaneLook.dimAlpha(false, 99));
    }

    @Test public void theRimIsOnlyOnTheFocusedPaneWhenOn() {
        assertEquals(4, PaneLook.rimWidthPx(true, true, 2f, 2f));
        assertEquals(0, PaneLook.rimWidthPx(false, true, 2f, 2f));
        assertEquals(0, PaneLook.rimWidthPx(true, false, 2f, 2f));
        assertEquals(1, PaneLook.rimWidthPx(true, true, 0.1f, 1f));
    }

    @Test public void theRimFollowsTheAccentUnlessAColourIsNamed() {
        assertEquals(0xFF123456, PaneLook.rimColour("accent", 0xFF123456));
        assertEquals(0xFF123456, PaneLook.rimColour("nonsense", 0xFF123456));
        assertEquals(0xFF123456, PaneLook.rimColour(null, 0xFF123456));
        assertEquals(0xFFFFFFFF, PaneLook.rimColour("white", 0xFF123456));
    }

    @Test public void glassAlphaFollowsOpacity() {
        assertEquals(0, PaneLook.glassAlpha(0));
        assertEquals(255, PaneLook.glassAlpha(100));
        assertEquals(255, PaneLook.glassAlpha(300));
    }

    @Test public void theFingerprintChangesWithAnythingTheFramesWear() {
        String base = PaneLook.fingerprint(PaneLook.DEFAULT);
        assertEquals(base, PaneLook.fingerprint(PaneLook.DEFAULT));
        PaneLook.Source wider = new PaneLook.Source() {
            @Override public int gapDp() { return 16; }
            @Override public int cornerDp() { return 14; }
            @Override public int glassOpacity() { return 46; }
            @Override public boolean rimOn() { return true; }
            @androidx.annotation.NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@androidx.annotation.NonNull String appId) { return 100; }
            @androidx.annotation.NonNull @Override public String appIdOf(long linuxId) { return ""; }
        };
        org.junit.Assert.assertNotEquals(base, PaneLook.fingerprint(wider));
    }

    @Test public void aTintChangeChangesTheFingerprintAndNothingLeavesItAlone() {
        String base = PaneLook.fingerprint(tinted("auto/30"));
        assertEquals(base, PaneLook.fingerprint(tinted("auto/30")));
        org.junit.Assert.assertNotEquals(base, PaneLook.fingerprint(tinted("secondary/30")));
        org.junit.Assert.assertNotEquals(base, PaneLook.fingerprint(tinted("auto/50")));
    }

    @Test public void aMovedFloorGenerationChangesTheFingerprint() {
        com.termux.app.tiling.desktop.PaneLookSettings settings = new com.termux.app.tiling.desktop
            .PaneLookSettings(null, null, null, id -> "");
        int[] generation = {0};
        com.termux.app.glass.GlassService glass = new com.termux.app.glass.GlassService(null);
        glass.setInkEngine(new com.termux.app.glass.GlassService.InkEngine() {
            @Override public int ink(@androidx.annotation.NonNull android.graphics.Rect rect,
                                     float opacity, int tintRgb, boolean overGround, int themeInk) {
                return themeInk;
            }

            @Override public int face(@androidx.annotation.NonNull android.graphics.Rect rect,
                                      float opacity, int tintRgb) {
                return 0;
            }

            @Override public int generation() {
                return generation[0];
            }
        });
        settings.setGlassService(glass);
        // The fingerprint reads preferences, so ask the generation's own term.
        assertEquals(0, settings.floorGeneration());
        generation[0] = 3;
        assertEquals(3, settings.floorGeneration());
        org.junit.Assert.assertTrue(PaneLook.fingerprint(floored(0)).endsWith("/0"));
        org.junit.Assert.assertNotEquals(PaneLook.fingerprint(floored(0)), PaneLook.fingerprint(floored(1)));
    }

    private static PaneLook.Source floored(int generation) {
        return new PaneLook.Source() {
            @Override public int gapDp() { return 8; }
            @Override public int cornerDp() { return 14; }
            @Override public int glassOpacity() { return 46; }
            @Override public boolean rimOn() { return true; }
            @androidx.annotation.NonNull @Override public String rimColour() { return "accent"; }
            @androidx.annotation.NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@androidx.annotation.NonNull String appId) { return 100; }
            @Override public int floorGeneration() { return generation; }
        };
    }

    @Test public void aFlatGroundKeepsItsSurfaceUntilTheTintMixesIn() {
        assertEquals(0xFF123456, PaneLook.DEFAULT.groundColour(0xFF123456));
        com.termux.app.tiling.desktop.PaneLookSettings settings = new com.termux.app.tiling.desktop
            .PaneLookSettings(null, null, null, id -> "");
        assertEquals(0xFF123456, settings.groundColour(0xFF123456));
        settings.setGroundTint(tintedBy(0x100));
        assertEquals(0xFF123556, settings.groundColour(0xFF123456));
    }

    /** A collaborator under a named Tint whose mix adds {@code bits} to the ground (and 0 at amount 0). */
    private static PaneGroundTint tintedBy(int bits) {
        com.termux.app.look.TrmxLookStore store = new com.termux.app.look.StoredTrmxLookStore(
            new com.termux.app.look.MemoryLookStore());
        store.pick(com.termux.app.look.TrmxLooks.TINTED, true);
        store.setTint(com.termux.app.look.TrmxLookStore.TINT_PRIMARY);
        com.termux.app.look.TrmxGlass.Worn worn = store.wear(com.termux.app.look.Wearer.TILED_WINDOW);
        return new PaneGroundTint(() -> worn,
            (hue, amount, background) -> amount == 0 ? background : background + bits);
    }

    @Test public void aShellGroundTakesTheTintShiftAndKeepsItsAlphaAndAutoIsUntouched() {
        // No Tint: full equals zero, the palette background stays exactly as it was.
        assertEquals(0x80102030, PaneLook.withTintShift(0x80102030, 0xFF404040, 0xFF404040));
        // A Tint adds (full - zero) per channel to the palette's own colour.
        assertEquals(0x80203040, PaneLook.withTintShift(0x80102030, 0xFF404040, 0xFF505050));
        // Clamped at both ends.
        assertEquals(0xFFFF0020, PaneLook.withTintShift(0xFFF00010, 0xFF000010, 0xFF200020));
        com.termux.app.tiling.desktop.PaneLookSettings settings = new com.termux.app.tiling.desktop
            .PaneLookSettings(null, null, null, id -> "");
        assertEquals(0xFF111111, settings.shellGroundColour(0xFF111111));
        settings.setGroundTint(tintedBy(0x01));
        assertEquals(0xFF111112, settings.shellGroundColour(0xFF111111));
    }

    /**
     * Open panes restyle, and re-dress their shells' ground (the render attaches each hosted
     * shell again), when the fingerprint moves: the Tint colour and amount must move it.
     */
    @Test public void theLiveLooksFingerprintMovesWithTheTintColourAndAmount() {
        com.termux.app.look.TrmxLookStore store = new com.termux.app.look.StoredTrmxLookStore(
            new com.termux.app.look.MemoryLookStore());
        store.pick(com.termux.app.look.TrmxLooks.FROSTED, true);
        PaneLookSettings settings = new PaneLookSettings(null, store, null, id -> "");
        String before = settings.tintKey();
        store.setTint(com.termux.app.look.TrmxLookStore.TINT_SECONDARY);
        String coloured = settings.tintKey();
        org.junit.Assert.assertNotEquals(before, coloured);
        store.setTint(com.termux.app.look.TrmxLookStore.TINT_PRIMARY);
        org.junit.Assert.assertNotEquals(coloured, settings.tintKey());
        store.pick(com.termux.app.look.TrmxLooks.TINTED, true);
        String amount = settings.tintKey();
        store.setCustomTint(60);
        store.pick(com.termux.app.look.TrmxLookStore.CUSTOM, true);
        org.junit.Assert.assertNotEquals(amount, settings.tintKey());
    }

    private static PaneLook.Source tinted(String key) {
        return new PaneLook.Source() {
            @Override public int gapDp() { return 8; }
            @Override public int cornerDp() { return 14; }
            @Override public int glassOpacity() { return 46; }
            @Override public boolean rimOn() { return true; }
            @androidx.annotation.NonNull @Override public String rimColour() { return "accent"; }
            @Override public int unfocusedDimPercent() { return 0; }
            @Override public int linuxOpacity(@androidx.annotation.NonNull String appId) { return 100; }
            @androidx.annotation.NonNull @Override public String appIdOf(long linuxId) { return ""; }
            @androidx.annotation.NonNull @Override public String tintKey() { return key; }
        };
    }

    /** Round 3: navigation mode dims the panes (the prototype's brightness .82), not the screen. */
    @org.junit.Test public void navigationModeDimsEveryPaneTheFocusedOneToo() {
        // Review of round 3: the prototype darkens every pane, the focused one too.
        assertEquals(Math.round(0.18f * 255f), PaneLook.veilAlpha(true, 40, 1f));
        assertEquals(Math.round(0.18f * 255f), PaneLook.veilAlpha(false, 0, 1f));
        assertEquals("on top of the unfocused dim", Math.round((1f - (1f - 102 / 255f) * 0.82f) * 255f),
            PaneLook.veilAlpha(false, 40, 1f));
        assertEquals("off the mode, the dim alone", PaneLook.dimAlpha(false, 40), PaneLook.veilAlpha(false, 40, 0f));
    }

    /**
     * The cheap-tile parity (live pane residency): a tile over the ground and a pane over
     * moving content wear one material at the Windows Blur and Opacity, so the parity route and
     * the effect route draw at the same strength.
     */
    @Test public void bothRoutesWearOneMaterialAtThePanesBlurAndOpacity() {
        com.termux.app.chrome.GlassStack.Spec global =
            com.termux.app.chrome.GlassStack.Spec.of(12, 0.3f, 4, 28f, null).withRim(true);
        com.termux.app.chrome.GlassStack.Spec spec = PaneLook.groundSpec(global, 20, 3, 46);
        assertEquals(20, spec.blurRadiusDp);
        assertEquals(0.46f, spec.tintAlpha, 1e-6f);
        assertEquals(false, spec.rim);
        assertEquals(spec, PaneLook.groundSpec(global, 20, 3, 46));
        // A shell's ground leaves the tint to its pane: none here.
        assertEquals(0f, PaneLook.groundSpec(global, 20, 3, 0).tintAlpha, 0f);
        assertEquals(1f, PaneLook.groundSpec(global, 20, 3, 140).tintAlpha, 0f);
    }
}
