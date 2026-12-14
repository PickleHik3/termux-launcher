package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Color;
import android.os.Build;

import com.termux.app.theme.SchemeTone;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The light-mode contrast bug, as arithmetic.
 *
 * <p>Every fixture here is a colour measured on the reporting device or read out of the app's own
 * palette, so a failure in this file is a statement about what the user is looking at: "the white
 * mode lacks contrast for right widgets on statusbar and alphabets row looks fuzzy and the sessions
 * chip has visibility issue".</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class OnGlassTest {

    /** {@code termux_primary} in {@code values/colors.xml} — an on-white ink. */
    private static final int LIGHT_INK = 0xFF345CA8;
    /** {@code termux_primary} in {@code values-night/colors.xml} — an on-black ink. */
    private static final int NIGHT_INK = 0xFFB8C7FF;
    /** {@code termux_surface_base}, light: what a light-mode veil moves toward. */
    private static final int LIGHT_SURFACE = 0xFFF4F6FB;
    /** {@code termux_surface_base}, night. */
    private static final int NIGHT_SURFACE = 0xFF0F141B;

    /** Measured behind the status bar in light mode: the glass over the user's wallpaper. */
    private static final int STATUS_GLASS_LIGHT = 0xFF6A5755;
    /** Measured behind the A&ndash;Z strip in light mode. */
    private static final int AZ_GLASS_LIGHT = 0xFF657271;
    /** The same wallpaper measured at night, where Android's own dark dimming does the work. */
    private static final int GLASS_NIGHT = 0xFF1B1A17;
    /** A pale wallpaper: bright enough that a dark ink reads on it unaided. */
    private static final int VERY_BRIGHT_GLASS = 0xFFE8E4DC;
    /** A mid-bright wallpaper: too light to flip the ink, too dark to carry it. */
    private static final int BRIGHT_GLASS = 0xFFCDC7BC;

    // ------------------------------------------------------------------ the bug

    @Test
    public void theReportedGlassIsWhereTheLightInkDies() {
        // 6.5:1 on the white card it was authored for (the round's brief said 7.5)...
        assertTrue(OnGlass.ratio(LIGHT_INK, Color.WHITE) > 6d);
        // ...and nothing at all on the glass the chrome actually draws on.
        assertTrue(OnGlass.ratio(LIGHT_INK, STATUS_GLASS_LIGHT) < 1.3d);
        assertTrue(OnGlass.ratio(LIGHT_INK, AZ_GLASS_LIGHT) < 1.6d);
        // Dark mode reads only because the wallpaper is dimmed for it.
        assertTrue(OnGlass.ratio(NIGHT_INK, GLASS_NIGHT) > 10d);
    }

    // ------------------------------------------------------------------ backdrop

    @Test
    public void theBackdropIsTheWallpaperUnderTheDimAndTheTint() {
        // No dim, no tint: the wallpaper itself, forced opaque.
        assertEquals(STATUS_GLASS_LIGHT,
            OnGlass.backdrop(STATUS_GLASS_LIGHT, Color.TRANSPARENT, Color.TRANSPARENT));
        // The launcher's dim is black at the slider's alpha and can only darken.
        int dimmed = OnGlass.backdrop(Color.WHITE, 0x80000000, Color.TRANSPARENT);
        assertEquals(0xFF, Color.alpha(dimmed));
        assertTrue(Color.red(dimmed) < 140 && Color.red(dimmed) > 120);
        assertTrue(OnGlass.ratio(dimmed, Color.WHITE) > OnGlass.ratio(Color.WHITE, Color.WHITE));
        // A glass tint lands on top of both.
        int tinted = OnGlass.backdrop(Color.BLACK, Color.TRANSPARENT, 0x80FFFFFF);
        assertTrue(Color.red(tinted) > 120 && Color.red(tinted) < 140);
    }

    @Test
    public void aBackdropIsAlwaysOpaqueHoweverTranslucentItsParts() {
        assertEquals(0xFF, Color.alpha(
            OnGlass.backdrop(0x40FF0000, 0x20000000, 0x10FFFFFF)));
    }

    // ------------------------------------------------------------------ dark backdrop

    @Test
    public void aDarkBackdropInLightModeFlipsTheInkRatherThanVeilingTheWallpaperAway() {
        OnGlass.Resolution resolution = OnGlass.resolve(
            GLASS_NIGHT, LIGHT_INK, NIGHT_INK, LIGHT_SURFACE, OnGlass.TARGET_BODY_TEXT);
        assertTrue("a dark band needs no veil, whatever mode the app is in", resolution.isBare());
        assertTrue(resolution.inkFlipped);
        assertEquals(NIGHT_INK, resolution.ink);
        assertEquals(GLASS_NIGHT, resolution.surface);
        assertTrue(SchemeTone.contrastRatio(resolution.ink, resolution.surface)
            >= OnGlass.TARGET_BODY_TEXT);
    }

    @Test
    public void aDarkBackdropInDarkModeIsAlreadyRightAndIsLeftAlone() {
        OnGlass.Resolution resolution = OnGlass.resolve(
            GLASS_NIGHT, NIGHT_INK, LIGHT_INK, NIGHT_SURFACE, OnGlass.TARGET_BODY_TEXT);
        assertTrue(resolution.isBare());
        assertFalse(resolution.inkFlipped);
        assertEquals(NIGHT_INK, resolution.ink);
    }

    @Test
    public void aDarkBackdropWithTheFlipForbiddenTonesTheInkInstead() {
        OnGlass.Resolution resolution = OnGlass.resolve(
            GLASS_NIGHT, LIGHT_INK, LIGHT_SURFACE, OnGlass.TARGET_BODY_TEXT);
        assertFalse(resolution.inkFlipped);
        assertNotEquals(LIGHT_INK, resolution.ink);
        assertTrue(SchemeTone.contrastRatio(resolution.ink, resolution.surface)
            >= OnGlass.TARGET_BODY_TEXT);
    }

    // ------------------------------------------------------------------ bright backdrop

    @Test
    public void aVeryBrightBackdropInLightModeNeedsNothingAtAll() {
        OnGlass.Resolution resolution = OnGlass.resolve(
            VERY_BRIGHT_GLASS, LIGHT_INK, NIGHT_INK, LIGHT_SURFACE, OnGlass.TARGET_BODY_TEXT);
        assertTrue(resolution.isBare());
        assertFalse(resolution.inkFlipped);
        assertEquals(LIGHT_INK, resolution.ink);
    }

    @Test
    public void aBrightBackdropInLightModeVeilsALittleAndKeepsTheModesInk() {
        OnGlass.Resolution resolution = OnGlass.resolve(
            BRIGHT_GLASS, LIGHT_INK, NIGHT_INK, LIGHT_SURFACE, OnGlass.TARGET_BODY_TEXT);
        assertFalse("the veil has to engage here", resolution.isBare());
        assertFalse("and it has to be nowhere near the cap", resolution.veilCapped);
        assertEquals("the mode's own ink survives a light veil", LIGHT_INK, resolution.ink);
        assertTrue(resolution.veilAlpha() < OnGlass.MAX_VEIL_ALPHA);
        assertTrue(SchemeTone.contrastRatio(resolution.ink, resolution.surface)
            >= OnGlass.TARGET_BODY_TEXT);
    }

    @Test
    public void theVeilIsTheSmallestOneThatWorks() {
        OnGlass.Resolution resolution = OnGlass.resolve(
            BRIGHT_GLASS, LIGHT_INK, NIGHT_INK, LIGHT_SURFACE, OnGlass.TARGET_BODY_TEXT);
        int alpha = Color.alpha(resolution.veil);
        assertTrue(alpha > 0);
        int oneStepLess = OnGlass.composite(
            OnGlass.withAlpha(LIGHT_SURFACE, alpha - 1), BRIGHT_GLASS);
        assertTrue("one alpha step less must fail, or the search is not minimal",
            SchemeTone.contrastRatio(LIGHT_INK, oneStepLess) < OnGlass.TARGET_BODY_TEXT);
    }

    // ------------------------------------------------------------------ the hard case

    @Test
    public void theUsersOwnStatusGlassTakesTheCappedVeilAndADarkerInk() {
        OnGlass.Resolution resolution = OnGlass.resolve(
            STATUS_GLASS_LIGHT, LIGHT_INK, NIGHT_INK, LIGHT_SURFACE, OnGlass.TARGET_BODY_TEXT);
        // Neither ink reads on 10.5% luminance glass, so the veil runs all the way to the cap...
        assertTrue(resolution.veilCapped);
        assertEquals(OnGlass.MAX_VEIL_ALPHA_255, Color.alpha(resolution.veil));
        // ...and the ink still has to move, staying a blue rather than becoming grey.
        assertNotEquals(LIGHT_INK, resolution.ink);
        assertTrue("the ink darkens to meet a lightened surface",
            SchemeTone.tone(resolution.ink) < SchemeTone.tone(LIGHT_INK));
        assertTrue(SchemeTone.hueDistance(resolution.ink, LIGHT_INK) < 15d);
        assertFalse(resolution.shortfall);
        assertTrue(SchemeTone.contrastRatio(resolution.ink, resolution.surface)
            >= OnGlass.TARGET_BODY_TEXT);
        // And 45% of the wallpaper is still visible through the band.
        assertTrue(resolution.veilAlpha() <= OnGlass.MAX_VEIL_ALPHA);
    }

    @Test
    public void theAzStripsOwnGlassIsFixedToo() {
        OnGlass.Resolution resolution = OnGlass.resolve(
            AZ_GLASS_LIGHT, LIGHT_INK, NIGHT_INK, LIGHT_SURFACE, OnGlass.TARGET_LARGE_TEXT);
        assertFalse(resolution.shortfall);
        assertTrue("the letters measured 1.21 and have to clear 3.0",
            SchemeTone.contrastRatio(resolution.ink, resolution.surface)
                >= OnGlass.TARGET_LARGE_TEXT);
        assertTrue(resolution.veilAlpha() <= OnGlass.MAX_VEIL_ALPHA);
    }

    @Test
    public void aBandThatOnlyNeedsLargeTextContrastGetsOffLighterThanOneThatNeedsBodyContrast() {
        OnGlass.Resolution body = OnGlass.resolve(
            STATUS_GLASS_LIGHT, LIGHT_INK, NIGHT_INK, LIGHT_SURFACE, OnGlass.TARGET_BODY_TEXT);
        OnGlass.Resolution large = OnGlass.resolve(
            STATUS_GLASS_LIGHT, LIGHT_INK, NIGHT_INK, LIGHT_SURFACE, OnGlass.TARGET_LARGE_TEXT);
        assertTrue(large.veilAlpha() <= body.veilAlpha());
    }

    // ------------------------------------------------------------------ the cap

    @Test
    public void noWallpaperCanVeilItselfAway() {
        for (int grey = 0; grey <= 255; grey += 1) {
            int backdrop = Color.rgb(grey, grey, grey);
            for (double target : new double[] {
                OnGlass.TARGET_DECORATION, OnGlass.TARGET_LARGE_TEXT, OnGlass.TARGET_BODY_TEXT}) {
                OnGlass.Resolution light = OnGlass.resolve(
                    backdrop, LIGHT_INK, NIGHT_INK, LIGHT_SURFACE, target);
                OnGlass.Resolution night = OnGlass.resolve(
                    backdrop, NIGHT_INK, LIGHT_INK, NIGHT_SURFACE, target);
                assertTrue("grey " + grey, light.veilAlpha() <= OnGlass.MAX_VEIL_ALPHA);
                assertTrue("grey " + grey, night.veilAlpha() <= OnGlass.MAX_VEIL_ALPHA);
            }
        }
    }

    @Test
    public void theWorstPossibleBackdropStillEndsUpLegible() {
        // A backdrop sitting exactly on the ink's own luminance is the pathological case: no veil
        // within the cap can save the preferred ink, so the ink is the thing that has to move.
        OnGlass.Resolution resolution = OnGlass.resolve(
            LIGHT_INK, LIGHT_INK, NIGHT_INK, LIGHT_SURFACE, OnGlass.TARGET_BODY_TEXT);
        assertEquals(1d, OnGlass.ratio(LIGHT_INK, LIGHT_INK), 0.0001d);
        assertTrue(resolution.veilCapped);
        assertFalse(resolution.shortfall);
        assertTrue(SchemeTone.contrastRatio(resolution.ink, resolution.surface)
            >= OnGlass.TARGET_BODY_TEXT);
    }

    // ------------------------------------------------------------------ targets

    @Test
    public void decorationKeepsItsOwnTierAndIsNotQuietlyPromoted() {
        assertTrue(OnGlass.TARGET_DECORATION < OnGlass.TARGET_LARGE_TEXT);
        assertTrue(OnGlass.TARGET_LARGE_TEXT < OnGlass.TARGET_BODY_TEXT);
        assertEquals(4.5d, OnGlass.TARGET_BODY_TEXT, 0d);
        assertEquals(3.0d, OnGlass.TARGET_LARGE_TEXT, 0d);
        // The separator dots measured 1.01 on the user's glass; at their own tier they become
        // visible without asking for as much veil as a label does.
        OnGlass.Resolution dots = OnGlass.resolve(
            STATUS_GLASS_LIGHT, LIGHT_INK, NIGHT_INK, LIGHT_SURFACE, OnGlass.TARGET_DECORATION);
        OnGlass.Resolution label = OnGlass.resolve(
            STATUS_GLASS_LIGHT, LIGHT_INK, NIGHT_INK, LIGHT_SURFACE, OnGlass.TARGET_BODY_TEXT);
        assertTrue(SchemeTone.contrastRatio(dots.ink, dots.surface) >= OnGlass.TARGET_DECORATION);
        assertTrue(dots.veilAlpha() < label.veilAlpha());
    }

    // ------------------------------------------------------------------ ink helpers

    @Test
    public void inkOnKeepsTheHueAndOnlyMovesTheTone() {
        int ink = OnGlass.inkOn(STATUS_GLASS_LIGHT, LIGHT_INK, OnGlass.TARGET_BODY_TEXT);
        assertTrue(SchemeTone.contrastRatio(ink, STATUS_GLASS_LIGHT) >= OnGlass.TARGET_BODY_TEXT);
        assertTrue(SchemeTone.hueDistance(ink, LIGHT_INK) < 15d);
    }

    @Test
    public void mostLegibleInkPicksWhicheverSideWins() {
        assertEquals(NIGHT_INK, OnGlass.mostLegibleInk(GLASS_NIGHT, LIGHT_INK, NIGHT_INK));
        assertEquals(LIGHT_INK, OnGlass.mostLegibleInk(Color.WHITE, LIGHT_INK, NIGHT_INK));
    }

    @Test
    public void oneBandHasOneVeilAndItsLooserTiersReadOnTheSameSurface() {
        // The status strip resolves once, at its strictest tier: body text.
        OnGlass.Resolution band = OnGlass.resolve(
            STATUS_GLASS_LIGHT, LIGHT_INK, NIGHT_INK, LIGHT_SURFACE, OnGlass.TARGET_BODY_TEXT);
        // Its glyphs and its separator dots then read on that same surface rather than each asking
        // for a veil of their own — a band can only have one.
        int glyph = OnGlass.inkOnBand(band, LIGHT_INK, NIGHT_INK, OnGlass.TARGET_LARGE_TEXT);
        int dot = OnGlass.inkOnBand(band, LIGHT_INK, NIGHT_INK, OnGlass.TARGET_DECORATION);
        assertTrue(SchemeTone.contrastRatio(glyph, band.surface) >= OnGlass.TARGET_LARGE_TEXT);
        assertTrue(SchemeTone.contrastRatio(dot, band.surface) >= OnGlass.TARGET_DECORATION);
        assertTrue("a looser tier must not out-shout the label beside it",
            SchemeTone.contrastRatio(dot, band.surface)
                <= SchemeTone.contrastRatio(band.ink, band.surface));
    }

    @Test
    public void aBandWithNoVeilStillAnswersForItsLooserTiers() {
        OnGlass.Resolution band = OnGlass.resolve(
            GLASS_NIGHT, NIGHT_INK, LIGHT_INK, NIGHT_SURFACE, OnGlass.TARGET_BODY_TEXT);
        assertTrue(band.isBare());
        assertEquals(NIGHT_INK,
            OnGlass.inkOnBand(band, NIGHT_INK, LIGHT_INK, OnGlass.TARGET_DECORATION));
    }

    // ------------------------------------------------------------------ the contract itself

    @Test
    public void everyResolutionClearsTheRatioItWasAskedFor() {
        int[] backdrops = new int[] {
            STATUS_GLASS_LIGHT, AZ_GLASS_LIGHT, GLASS_NIGHT, BRIGHT_GLASS, VERY_BRIGHT_GLASS,
            Color.BLACK, Color.WHITE, 0xFF808080, 0xFF7F6E5D, 0xFF2E4F8A, 0xFFA0C0FF, LIGHT_INK,
        };
        double[] targets = new double[] {
            OnGlass.TARGET_DECORATION, OnGlass.TARGET_LARGE_TEXT, OnGlass.TARGET_BODY_TEXT};
        for (int backdrop : backdrops) {
            for (double target : targets) {
                assertResolves(backdrop, LIGHT_INK, NIGHT_INK, LIGHT_SURFACE, target);
                assertResolves(backdrop, NIGHT_INK, LIGHT_INK, NIGHT_SURFACE, target);
                assertResolves(backdrop, LIGHT_INK, LIGHT_INK, LIGHT_SURFACE, target);
            }
        }
    }

    @Test
    public void everyGreyBackdropResolvesForBodyTextInBothModes() {
        for (int grey = 0; grey <= 255; grey += 5) {
            int backdrop = Color.rgb(grey, grey, grey);
            assertResolves(backdrop, LIGHT_INK, NIGHT_INK, LIGHT_SURFACE, OnGlass.TARGET_BODY_TEXT);
            assertResolves(backdrop, NIGHT_INK, LIGHT_INK, NIGHT_SURFACE, OnGlass.TARGET_BODY_TEXT);
        }
    }

    // ---------------------------------------------------------------- a band whose ink is fixed

    /** A terminal's pale foreground and its dim, over a light wallpaper under a thin dark tint. */
    private static final int TERMINAL_FG = 0xFFE6E1E5;
    private static final int TERMINAL_DIM = 0xFF999699;
    private static final int TERMINAL_BG = 0xFF1C1B1F;

    /** A thin 10% pane over a pale wallpaper never gets more veil than its ceiling. */
    @Test
    public void aFixedInkVeilNeverExceedsTheCeiling() {
        int backdrop = OnGlass.backdrop(0xFFE8E4DA, Color.TRANSPARENT,
            OnGlass.withAlpha(TERMINAL_BG, 26));
        OnGlass.Resolution r = OnGlass.resolveFixedInk(backdrop, Color.TRANSPARENT, TERMINAL_FG,
            OnGlass.TARGET_BODY_TEXT, TERMINAL_DIM, OnGlass.TARGET_LARGE_TEXT, TERMINAL_BG, 64);
        assertTrue(r.toString(), Color.alpha(r.veil) <= 64);
        assertTrue("the ceiling was reached before the target", r.veilCapped);
    }

    /** The ink never moves: only a veil is bought, and past the chrome's cap when it must be. */
    @Test
    public void aFixedInkIsReachedByVeilAloneEvenPastTheChromesCap() {
        int backdrop = OnGlass.backdrop(0xFFE8E4DA, Color.TRANSPARENT,
            OnGlass.withAlpha(TERMINAL_BG, 77));
        OnGlass.Resolution r = OnGlass.resolveFixedInk(backdrop, Color.TRANSPARENT, TERMINAL_FG,
            TERMINAL_DIM, TERMINAL_BG, OnGlass.TARGET_BODY_TEXT);

        assertFalse(r.toString(), r.shortfall);
        assertTrue("the dim foreground is the worse, so the promise is made for it",
            r.ink == TERMINAL_DIM);
        assertTrue("both clear the target on the veiled surface",
            OnGlass.ratio(TERMINAL_FG, r.surface) >= OnGlass.TARGET_BODY_TEXT
                && OnGlass.ratio(TERMINAL_DIM, r.surface) >= OnGlass.TARGET_BODY_TEXT);
        assertTrue("more than the chrome's cap was needed, and allowed", r.veilCapped
            && Color.alpha(r.veil) > OnGlass.MAX_VEIL_ALPHA_255);
        // The smallest such veil: one step less misses.
        int less = OnGlass.opaque(OnGlass.composite(
            OnGlass.withAlpha(TERMINAL_BG, Color.alpha(r.veil) - 1), backdrop));
        assertTrue(OnGlass.ratio(TERMINAL_DIM, less) < OnGlass.TARGET_BODY_TEXT);
    }

    /**
     * The terminal pane's own tiers: the foreground as body text, the dim foreground as large
     * text. The dim ink still decides the veil, but at its own tier the veil is 169/255, not the
     * 218 the single-tier search buys above.
     */
    @Test
    public void theDimForegroundIsHeldToTheLargeTextTier() {
        int backdrop = OnGlass.backdrop(0xFFE8E4DA, Color.TRANSPARENT,
            OnGlass.withAlpha(TERMINAL_BG, 77));
        OnGlass.Resolution split = OnGlass.resolveFixedInk(backdrop, Color.TRANSPARENT,
            TERMINAL_FG, OnGlass.TARGET_BODY_TEXT, TERMINAL_DIM, OnGlass.TARGET_LARGE_TEXT,
            TERMINAL_BG);
        OnGlass.Resolution single = OnGlass.resolveFixedInk(backdrop, Color.TRANSPARENT,
            TERMINAL_FG, TERMINAL_DIM, TERMINAL_BG, OnGlass.TARGET_BODY_TEXT);

        assertFalse(split.toString(), split.shortfall);
        assertTrue(OnGlass.ratio(TERMINAL_FG, split.surface) >= OnGlass.TARGET_BODY_TEXT);
        assertTrue(OnGlass.ratio(TERMINAL_DIM, split.surface) >= OnGlass.TARGET_LARGE_TEXT);
        assertEquals("the dim ink binds, and is reported at its own tier", TERMINAL_DIM, split.ink);
        assertEquals(OnGlass.TARGET_LARGE_TEXT, split.target, 0d);
        assertTrue("veil " + Color.alpha(split.veil),
            Math.abs(Color.alpha(split.veil) - 169) <= 2);
        assertTrue("a lighter veil than holding both to body text",
            Color.alpha(split.veil) < Color.alpha(single.veil));
        int less = OnGlass.opaque(OnGlass.composite(
            OnGlass.withAlpha(TERMINAL_BG, Color.alpha(split.veil) - 1), backdrop));
        assertTrue("and the smallest one", OnGlass.ratio(TERMINAL_DIM, less)
            < OnGlass.TARGET_LARGE_TEXT);
    }

    @Test
    public void aFixedInkThatAlreadyReadsIsLeftBare() {
        OnGlass.Resolution r = OnGlass.resolveFixedInk(TERMINAL_BG, Color.TRANSPARENT,
            TERMINAL_FG, TERMINAL_FG, TERMINAL_BG, OnGlass.TARGET_BODY_TEXT);
        assertTrue(r.isBare());
        assertEquals(TERMINAL_FG, r.ink);
    }

    /** The cap stands between the veil and the label: measured on it, and opaque it ends the search. */
    @Test
    public void aFixedInkIsMeasuredOnItsCap() {
        int cap = OnGlass.withAlpha(0xFF2B2930, 96);
        OnGlass.Resolution r = OnGlass.resolveFixedInk(0xFFE8E4DA, cap, TERMINAL_FG, TERMINAL_FG,
            TERMINAL_BG, OnGlass.TARGET_BODY_TEXT);
        assertTrue(Color.alpha(r.veil) > 0);
        int expected = OnGlass.opaque(OnGlass.composite(cap,
            OnGlass.opaque(OnGlass.composite(r.veil, 0xFFE8E4DA))));
        assertEquals("the surface is the cap over the veiled backdrop", expected, r.surface);

        OnGlass.Resolution opaqueCap = OnGlass.resolveFixedInk(0xFFE8E4DA, 0xFF808080,
            TERMINAL_FG, TERMINAL_FG, TERMINAL_BG, OnGlass.TARGET_BODY_TEXT);
        assertTrue("nothing under an opaque cap can help", opaqueCap.isBare());
        assertTrue(opaqueCap.shortfall);
    }

    /** A veil that only moves the surface the wrong way for the ink is not drawn. */
    @Test
    public void aVeilThatCannotHelpIsNotDrawn() {
        OnGlass.Resolution r = OnGlass.resolveFixedInk(0xFF303030, Color.TRANSPARENT,
            0xFF202020, 0xFF202020, Color.WHITE, OnGlass.TARGET_BODY_TEXT);
        // Veiling toward white helps a dark ink on a dark ground, so this one does veil...
        assertTrue(Color.alpha(r.veil) > 0);
        OnGlass.Resolution wrong = OnGlass.resolveFixedInk(0xFFE0E0E0, Color.TRANSPARENT,
            Color.WHITE, Color.WHITE, Color.WHITE, OnGlass.TARGET_BODY_TEXT);
        // ...while a white veil under a white ink only ever lowers the ratio, so nothing is spent.
        assertTrue(wrong.isBare());
        assertTrue(wrong.shortfall);
    }

    /** One resolution, checked against {@link SchemeTone#contrastRatio} rather than its own word. */
    private static void assertResolves(int backdrop, int preferred, int alternate, int veilColor,
                                       double target) {
        OnGlass.Resolution resolution =
            OnGlass.resolve(backdrop, preferred, alternate, veilColor, target);
        String where = "backdrop #" + Integer.toHexString(backdrop) + " ink #"
            + Integer.toHexString(preferred) + " target " + target + " -> " + resolution;
        // The surface it reports is the surface its own veil produces.
        assertEquals(where, OnGlass.opaque(OnGlass.composite(resolution.veil, OnGlass.opaque(backdrop))),
            resolution.surface);
        // The veil never erases the wallpaper.
        assertTrue(where, resolution.veilAlpha() <= OnGlass.MAX_VEIL_ALPHA);
        // The pair it hands back really does clear the ratio it was asked for.
        double measured = SchemeTone.contrastRatio(resolution.ink, resolution.surface);
        assertEquals(where, measured, resolution.ratio, 0.0001d);
        assertEquals(where, measured < target, resolution.shortfall);
        assertFalse("nothing in this sweep should be unsolvable: " + where, resolution.shortfall);
    }

    // ------------------------------------------------------------------ opacity-based ceiling

    // ------------------------------------------------------------------ the widget band

    /** A day scheme's widget card, its body-and-label ink and its accent. */
    private static final int LIGHT_CARD = 0xFFECEEF4;
    private static final int LIGHT_CARD_TEXT = 0xFF44474E;
    /** The same card on the dark side (a pale page by day, or night). */
    private static final int DARK_CARD = 0xFF1D2024;
    private static final int DARK_CARD_TEXT = 0xFFC4C6D0;
    /** The Look's day glass base at Global's opacity 30: the slab tint under a widget. */
    private static final int DAY_TINT_30 = 0x4DE1E7F2;
    /** A busy, mid-tone wallpaper: neither ink reads on it bare. */
    private static final int BUSY_GLASS = 0xFF7A6E66;

    /** What a glass widget lays over the wallpaper: the slab tint and the body's lift over it. */
    private static int glassBody(int card) {
        int lift = OnGlass.withAlpha(card, OnGlass.widgetLiftAlpha255(Color.alpha(DAY_TINT_30)));
        return OnGlass.composite(lift, DAY_TINT_30);
    }

    /**
     * Spec #101, seam 2: text at 4.5:1 and hero numerals and graphics at 3:1, on light, dark,
     * busy, glass and solid backdrops, on either side of the card. The inks are the card's own
     * roles, never moved: the veil carries it.
     */
    @Test
    public void aWidgetHoldsTextAndGraphicsContrastOnEveryBackdrop() {
        int[] backdrops = {VERY_BRIGHT_GLASS, GLASS_NIGHT, BUSY_GLASS, STATUS_GLASS_LIGHT,
            Color.WHITE, Color.BLACK};
        int[][] cards = {
            {LIGHT_CARD, LIGHT_CARD_TEXT, LIGHT_INK},
            {DARK_CARD, DARK_CARD_TEXT, NIGHT_INK},
        };
        for (int backdrop : backdrops) {
            for (int[] card : cards) {
                for (boolean glass : new boolean[] {true, false}) {
                    int body = glass ? glassBody(card[0]) : card[0];
                    OnGlass.Resolution answer = OnGlass.resolveWidget(backdrop, body, card[1],
                        OnGlass.TARGET_BODY_TEXT, card[2], OnGlass.TARGET_LARGE_TEXT, card[0]);
                    String where = String.format("#%08X %s card #%08X: %s", backdrop,
                        glass ? "glass" : "solid", card[0], answer);
                    assertFalse(where, answer.shortfall);
                    assertTrue(where, OnGlass.ratio(card[1], answer.surface)
                        >= OnGlass.TARGET_BODY_TEXT);
                    assertTrue(where, OnGlass.ratio(card[2], answer.surface)
                        >= OnGlass.TARGET_LARGE_TEXT);
                    if (!glass) assertTrue("the solid card needs no veil: " + where,
                        answer.isBare());
                }
            }
        }
    }

    /**
     * The device's defect: dark text on day glass over a dark wallpaper vanished (Scratchpad).
     * The light card's veil now lifts the glass until it reads, and is the smallest that does.
     */
    @Test
    public void darkInkOnDayGlassOverADarkWallpaperBuysTheSmallestVeil() {
        int body = glassBody(LIGHT_CARD);
        assertTrue("the bare glass is the defect", OnGlass.ratio(LIGHT_CARD_TEXT,
            OnGlass.backdrop(GLASS_NIGHT, Color.TRANSPARENT, body)) < OnGlass.TARGET_BODY_TEXT);
        OnGlass.Resolution answer = OnGlass.resolveWidget(GLASS_NIGHT, body, LIGHT_CARD_TEXT,
            OnGlass.TARGET_BODY_TEXT, LIGHT_INK, OnGlass.TARGET_LARGE_TEXT, LIGHT_CARD);

        int alpha = Color.alpha(answer.veil);
        assertTrue("veiled: " + answer, alpha > 0);
        assertEquals("in the card's own colour", LIGHT_CARD, OnGlass.opaque(answer.veil));
        int ground = OnGlass.backdrop(GLASS_NIGHT, Color.TRANSPARENT, body);
        int less = OnGlass.opaque(OnGlass.composite(OnGlass.withAlpha(LIGHT_CARD, alpha - 1),
            ground));
        assertTrue("one step less misses", OnGlass.ratio(LIGHT_CARD_TEXT, less)
            < OnGlass.TARGET_BODY_TEXT || OnGlass.ratio(LIGHT_INK, less) < OnGlass.TARGET_LARGE_TEXT);
    }

    /** The pale side on a dark wallpaper reads on the glass as it is: no veil is spent. */
    @Test
    public void paleInkOnGlassOverADarkWallpaperIsBare() {
        OnGlass.Resolution answer = OnGlass.resolveWidget(GLASS_NIGHT, glassBody(DARK_CARD),
            DARK_CARD_TEXT, OnGlass.TARGET_BODY_TEXT, NIGHT_INK, OnGlass.TARGET_LARGE_TEXT,
            DARK_CARD);
        assertTrue(answer.toString(), answer.isBare());
    }

    /** The body is Global's opacity plus the fixed lift, whatever Global is; an opaque Global is whole. */
    @Test
    public void theWidgetBodyIsGlobalOpacityPlusTheLift() {
        for (int base : new int[] {0, 26, 77, 128, 230}) {
            int lift = OnGlass.widgetLiftAlpha255(base);
            float combined = 1f - (1f - base / 255f) * (1f - lift / 255f);
            float wanted = Math.min(1f, base / 255f + OnGlass.WIDGET_BODY_LIFT);
            assertEquals("Global " + base, wanted, combined, 1.5f / 255f);
        }
        assertEquals(0, OnGlass.widgetLiftAlpha255(255));
    }

    /** The lift and the veil are one fill of the card's colour at their combined alpha. */
    @Test
    public void theLiftAndTheVeilStackAsOneLayer() {
        int lift = OnGlass.withAlpha(LIGHT_CARD, 77);
        int veil = OnGlass.withAlpha(LIGHT_CARD, 128);
        int one = OnGlass.stackAlpha(lift, veil);
        assertEquals(LIGHT_CARD, OnGlass.opaque(one));
        int twice = OnGlass.composite(veil, OnGlass.composite(lift, GLASS_NIGHT));
        int once = OnGlass.composite(one, GLASS_NIGHT);
        assertTrue(twice + " vs " + once, Math.abs(Color.red(twice) - Color.red(once)) <= 2
            && Math.abs(Color.blue(twice) - Color.blue(once)) <= 2);
        assertEquals(lift, OnGlass.stackAlpha(lift, Color.TRANSPARENT));
        assertEquals(veil, OnGlass.stackAlpha(Color.TRANSPARENT, veil));
    }

    /** The card's edge: under 1.5:1 against its wallpaper the rim is wanted. */
    @Test
    public void aCardThatWouldVanishIntoItsWallpaperShowsNoEdge() {
        assertFalse("a light card on a light wallpaper",
            OnGlass.cardShowsEdge(LIGHT_CARD, VERY_BRIGHT_GLASS));
        assertTrue("a light card on a dark one", OnGlass.cardShowsEdge(LIGHT_CARD, GLASS_NIGHT));
        assertFalse("a dark card on a dark one", OnGlass.cardShowsEdge(DARK_CARD, GLASS_NIGHT));
        assertTrue("a dark card on a light one",
            OnGlass.cardShowsEdge(DARK_CARD, VERY_BRIGHT_GLASS));
    }

    // ---- ink that crosses to the pale side takes the pole (the developer, 2026-12-11) ----------

    /** Light theme's dark ink on dark glass read as a grey at the floor; it goes to the pale pole, as dark theme's is. */
    @Test
    public void aDarkInkThatMustCrossToThePaleSideTakesWhite() {
        int darkGlass = Color.rgb(0x30, 0x34, 0x3a);
        int lightThemeInk = Color.rgb(0x1c, 0x1b, 0x1f);
        assertNeutralPole(OnGlass.resolveBare(darkGlass, lightThemeInk, 4.5d).ink);
        assertNeutralPole(OnGlass.resolveBare(darkGlass, lightThemeInk, 4.5d, true).ink);
    }

    @Test
    public void anInkThatReadsAsItIsKeepsItsColour() {
        int paleGlass = Color.rgb(0xe8, 0xe8, 0xec);
        int lightThemeInk = Color.rgb(0x1c, 0x1b, 0x1f);
        assertEquals(lightThemeInk, OnGlass.resolveBare(paleGlass, lightThemeInk, 4.5d).ink);
    }

    /** A pale ink toned paler on its own side keeps its hue: only a crossing takes the pole. */
    @Test
    public void aPaleInkTonedOnItsOwnSideKeepsItsHue() {
        int midGlass = Color.rgb(0x60, 0x60, 0x66);
        int paleBlue = Color.rgb(0xa0, 0xb8, 0xe0);
        int ink = OnGlass.resolveBare(midGlass, paleBlue, 4.5d).ink;
        assertNotEquals(Color.WHITE, ink);
        assertTrue(OnGlass.ratio(ink, midGlass) >= 4.5d);
    }

    /** Review: a dark ink on glass darker than itself still crosses: it is white, not a grey. */
    @Test
    public void aDarkInkOnGlassDarkerThanItselfTakesWhite() {
        int blackGlass = Color.rgb(0x0a, 0x0a, 0x0b);
        int onSurface = Color.rgb(0x17, 0x1c, 0x24);
        assertNeutralPole(OnGlass.resolveBare(blackGlass, onSurface, 4.5d).ink);
        int onSurfaceVariant = Color.rgb(0x58, 0x61, 0x71);
        // A grey with a little blue keeps that little: tone 93, still near white.
        assertPole(OnGlass.resolveBare(Color.rgb(0x30, 0x34, 0x3a), onSurfaceVariant, 4.5d).ink);
    }

    /** The veiled ladder's tone rung follows the same rule. */
    @Test
    public void theVeiledLadderTakesWhiteToo() {
        int darkGlass = Color.rgb(0x30, 0x34, 0x3a);
        int ink = Color.rgb(0x1c, 0x1b, 0x1f);
        assertNeutralPole(OnGlass.resolve(darkGlass, ink, ink, Color.WHITE, 4.5d, null, 0).ink);
    }

    /** Only the pale side was decided: a pale ink walked to the dark side stays a tone of itself. */
    @Test
    public void aPaleInkCrossingToTheDarkSideIsNotMadeBlack() {
        int paleGlass = Color.rgb(0xb0, 0xb0, 0xb4);
        int paleInk = Color.rgb(0xe6, 0xe1, 0xe5);
        int ink = OnGlass.resolveBare(paleGlass, paleInk, 4.5d).ink;
        assertNotEquals(Color.BLACK, ink);
        assertTrue(OnGlass.ratio(ink, paleGlass) >= 4.5d);
    }

    /** A hued dark ink crossing keeps its hue at the pole: tiers told apart by hue stay apart. */
    @Test
    public void aHuedInkCrossingKeepsItsHueAtThePole() {
        int darkGlass = Color.rgb(0x30, 0x34, 0x3a);
        int blue = OnGlass.resolveBare(darkGlass, Color.rgb(0x2a, 0x4a, 0x9a), 4.5d).ink;
        int red = OnGlass.resolveBare(darkGlass, Color.rgb(0x9a, 0x2a, 0x3a), 4.5d).ink;
        assertPole(blue);
        assertPole(red);
        assertNotEquals(blue, red);
    }

    /**
     * The status row's tiers (the scheme's primary, secondary and tertiary in light theme) crossing
     * onto dark glass keep a tint each can be told by: at tone 95 they read as one white (pong
     * 2026-12-12). Pale all the same, at tone 80 or above, and still clear the floor.
     */
    @Test
    public void tiersCrossingToThePaleSideKeepTheirColour() {
        int darkGlass = Color.rgb(0x30, 0x34, 0x3a);
        int[] tiers = {Color.rgb(0x41, 0x5f, 0x91), Color.rgb(0x56, 0x5f, 0x71), Color.rgb(0x70, 0x55, 0x75)};
        for (int seed : tiers) {
            int ink = OnGlass.resolveBare(darkGlass, seed, 4.5d).ink;
            double want = Math.min(SchemeTone.chroma(seed), OnGlass.POLE_CHROMA);
            assertTrue("keeps its colour: chroma " + SchemeTone.chroma(ink) + " of " + want,
                SchemeTone.chroma(ink) >= want - 0.6d);
            assertTrue("pale: tone " + SchemeTone.tone(ink), SchemeTone.tone(ink) >= 79.5d);
            assertTrue(OnGlass.ratio(ink, darkGlass) >= 4.5d);
            assertTrue("its own hue", SchemeTone.hueDistance(ink, seed) < 15d);
        }
    }

    /** A neutral ink crossing stays near white. */
    private static void assertNeutralPole(int ink) {
        assertTrue("near white, tone " + SchemeTone.tone(ink), SchemeTone.tone(ink) >= 94.5d);
    }

    private static void assertPole(int ink) {
        assertTrue("at the pale pole, tone " + SchemeTone.tone(ink), SchemeTone.tone(ink) >= 79.5d);
    }
}
