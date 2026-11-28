package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Color;
import android.os.Build;

import com.termux.app.chrome.GlassInk;
import com.termux.app.glass.LegibilityBand;
import com.termux.app.glass.LegibilityStore;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The bar's per-page legibility correction (ADR 0029 section 9): kept in the dock band's store per
 * page, measured at rest once, never in a crossing, and the bar's ink chosen on it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ControlBarLegibilityTest {

    private static final int PALE = 0xFFEEEEEE;
    private static final int DARK = 0xFF111111;
    private static final int THEME = 0xFF888888;

    private final LegibilityStore store = new LegibilityStore();
    private int measured;

    private int face(long page, int faceNow) {
        return ControlBarLegibility.face(store, page, 0, 2000, 1080, 2250, 7, () -> {
            measured++;
            return faceNow;
        });
    }

    @Test
    public void eachPageKeepsItsOwnFaceMeasuredOnceAtRest() {
        long home1 = LegibilityStore.pageKey(0, 1);
        long home2 = LegibilityStore.pageKey(0, 2);
        assertEquals(PALE, face(home1, PALE));
        assertEquals(DARK, face(home2, DARK));
        assertEquals(2, measured);
        assertEquals("kept: not measured again", PALE, face(home1, DARK));
        assertEquals(2, measured);
        assertEquals(PALE, store.peek(home1, LegibilityBand.DOCK).face(0));
    }

    @Test
    public void aCrossingMeasuresNothingAndReadsWhatEachPageKept() {
        long home1 = LegibilityStore.pageKey(0, 1);
        face(home1, PALE);
        store.beginCrossing();
        assertEquals(PALE, face(home1, DARK));
        assertEquals("an unvisited page has nothing yet", 0, face(LegibilityStore.pageKey(0, 3), DARK));
        assertEquals(1, measured);
        store.endCrossing();
    }

    @Test
    public void aNewWallpaperMeasuresTheFaceAgain() {
        long home1 = LegibilityStore.pageKey(0, 1);
        face(home1, PALE);
        store.onWallpaperChanged();
        assertEquals(DARK, face(home1, DARK));
        assertEquals(2, measured);
    }

    @Test
    public void unreadWallpaperKeepsNothingAndTheThemesInk() {
        long home1 = LegibilityStore.pageKey(0, 1);
        assertEquals(0, face(home1, Color.TRANSPARENT));
        assertEquals(THEME, ControlBarLegibility.ink(0, THEME, 4.5));
        assertEquals("asked again next time", 0, face(home1, Color.TRANSPARENT));
        assertEquals(2, measured);
    }

    @Test
    public void theInkIsChosenOnThePagesFaceAsTheDockBandsIs() {
        int onPale = ControlBarLegibility.ink(PALE, THEME, 4.5);
        int onDark = ControlBarLegibility.ink(DARK, THEME, 4.5);
        assertEquals(GlassInk.faceInk(PALE, THEME, 4.5), onPale);
        assertEquals(GlassInk.faceInk(DARK, THEME, 4.5), onDark);
        assertNotEquals("each page's face moves the ink", onPale, onDark);
        assertTrue("dark on a pale face", luminance(onPale) < luminance(onDark));
    }

    /**
     * Review P2 (ADR 0029 sections 8 and 9): a page never visited is measured at rest before its
     * first crossing, and the crossing blends the two kept inks on its curve instead of flipping
     * at the landing; it measures nothing.
     */
    @Test
    public void aCrossingBlendsTheTwoKeptInksAndAnUnvisitedPageIsMeasuredFirst() {
        long home1 = LegibilityStore.pageKey(0, 1);
        long home2 = LegibilityStore.pageKey(0, 2);
        face(home1, PALE);
        assertEquals("Home 2 never visited: nothing to blend", null,
            ControlBarLegibility.crossingInks(store, home1, home2, THEME, 4.5));
        assertTrue("measured at rest, before the crossing",
            ControlBarLegibility.prepare(store, home2, 0, 2000, 1080, 2250, 7, () -> DARK));
        assertEquals("kept: not measured again", false,
            ControlBarLegibility.prepare(store, home2, 0, 2000, 1080, 2250, 7, () -> DARK));

        store.beginCrossing();
        int[] inks = ControlBarLegibility.crossingInks(store, home1, home2, THEME, 4.5);
        assertEquals(ControlBarLegibility.ink(PALE, THEME, 4.5), inks[0]);
        assertEquals(ControlBarLegibility.ink(DARK, THEME, 4.5), inks[1]);
        assertEquals(inks[0], ControlBarLegibility.blend(inks[0], inks[1], 0f));
        assertEquals(inks[1], ControlBarLegibility.blend(inks[0], inks[1], 1f));
        int middle = ControlBarLegibility.blend(inks[0], inks[1], 0.5f);
        assertTrue("between the two, not one or the other",
            luminance(middle) > Math.min(luminance(inks[0]), luminance(inks[1]))
                && luminance(middle) < Math.max(luminance(inks[0]), luminance(inks[1])));
        assertEquals("a crossing measures nothing", false,
            ControlBarLegibility.prepare(store, LegibilityStore.pageKey(0, 3), 0, 2000, 1080, 2250, 7,
                () -> DARK));
        store.endCrossing();
    }

    /**
     * Review P2, 11-28 (pong 01e-land): on a panning wallpaper each Home page stands at its own
     * place on the frame, and the bar's face is measured, and kept, there: Home 2 does not take
     * the face under Home 1 (the page in front) measured for every page.
     */
    @Test
    public void eachHomePageIsMeasuredAtItsOwnPlaceOnAPanningWallpaper() {
        long home1 = LegibilityStore.pageKey(0, 1);
        long home2 = LegibilityStore.pageKey(0, 2);
        // A wallpaper pale on its left screen, dark further in.
        ControlBarLegibility.RectMeasure wallpaper = (l, t, r, b) -> l >= 540 ? DARK : PALE;
        float home1Pan = 0f;
        float home2Pan = 540f;
        assertEquals(PALE, ControlBarLegibility.face(store, home1, 0, 2000, 1080, 2250, 7,
            home1Pan, wallpaper));
        assertTrue(ControlBarLegibility.prepare(store, home2, 0, 2000, 1080, 2250, 7, home2Pan,
            wallpaper));
        assertEquals("Home 2 keeps its own face", DARK, store.peek(home2, LegibilityBand.DOCK).face(0));
        assertEquals("kept at its place: not measured again", false,
            ControlBarLegibility.prepare(store, home2, 0, 2000, 1080, 2250, 7, home2Pan, wallpaper));
        assertEquals("Home 2 in front reads what it kept", DARK,
            ControlBarLegibility.face(store, home2, 0, 2000, 1080, 2250, 7, home2Pan,
                (l, t, r, b) -> PALE));
    }

    /**
     * Pong round 4 (a10-home2, a10-bar-zoom): on Home 2 the "Home" pill stood on pale beige at the
     * bar's left end while the rest of the bar stood on blue. The bar's ink, chosen on the whole
     * bar's mean, read 1.45:1 there. The wallpaper here is pong's, as Home 2's pan places it: the
     * pill's label is solved on the face under the pill and holds the body-text floor (ADR 0014).
     */
    @Test
    public void homeTwosPlacePillLabelHoldsTheFloorOnTheFaceUnderThePill() {
        long home1 = LegibilityStore.pageKey(0, 1);
        long home2 = LegibilityStore.pageKey(0, 2);
        // pong, a10-bar-zoom: the face under the pill and the ink; the rest of the bar's face dark
        // enough that the bar kept that pale ink, as it did on pong.
        int beige = 0xFFD5B7A5;
        int blue = 0xFF08304A;
        int theme = 0xFFF8DDD1;
        int accent = 0xFFFFB590;
        float home2Pan = 1080f;
        // Home 2's screen on the wallpaper: its left third pale beige, the rest deep blue; Home 1's dark.
        ControlBarLegibility.RectMeasure wallpaper = (l, t, r, b) -> meanOver(l, r, x ->
            x < 1080 ? DARK : x < 1080 + 360 ? beige : blue);
        int barLeft = 16;
        int barRight = 1064;
        int[] badge = {barLeft + 16, 2010, barLeft + 270, 2080};
        int[] faces = new int[2];
        ControlBarLegibility.faces(store, home1, barLeft, 2000, barRight, 2250, 7, 0f,
            badge[0], badge[1], badge[2], badge[3], wallpaper, faces);
        assertTrue("Home 2 measured once at rest at its own place",
            ControlBarLegibility.prepare(store, home2, barLeft, 2000, barRight, 2250, 7, home2Pan,
                badge[0], badge[1], badge[2], badge[3], wallpaper));
        ControlBarLegibility.faces(store, home2, barLeft, 2000, barRight, 2250, 7, home2Pan,
            badge[0], badge[1], badge[2], badge[3], (l, t, r, b) -> PALE, faces);
        assertEquals("kept, not measured again", beige, faces[1]);

        int body = ControlBarLegibility.placeBody(beige, accent);
        int barInk = ControlBarLegibility.ink(faces[0], theme, 4.5);
        int placeInk = ControlBarLegibility.placeInk(faces[1], accent, theme, 4.5);
        assertTrue("the bar's ink was faint on the pill: " + contrast(barInk, body),
            contrast(barInk, body) < 4.5);
        assertTrue("the pill's label reads on what it stands on: " + contrast(placeInk, body),
            contrast(placeInk, body) >= 4.5);

        store.beginCrossing();
        int[] crossing = ControlBarLegibility.crossingPlaceInks(store, home1, home2, accent, theme, 4.5);
        store.endCrossing();
        assertEquals("a crossing lands on the ink Home 2 keeps", placeInk, crossing[1]);
    }

    private static int meanOver(int left, int right, java.util.function.IntUnaryOperator wallpaper) {
        long red = 0, green = 0, blue = 0;
        int n = Math.max(1, right - left);
        for (int x = left; x < left + n; x++) {
            int c = wallpaper.applyAsInt(x);
            red += Color.red(c);
            green += Color.green(c);
            blue += Color.blue(c);
        }
        return Color.rgb((int) (red / n), (int) (green / n), (int) (blue / n));
    }

    private static double contrast(int ink, int ground) {
        return androidx.core.graphics.ColorUtils.calculateContrast(ink | 0xFF000000, ground | 0xFF000000);
    }

    private static double luminance(int color) {
        return 0.2126 * Color.red(color) + 0.7152 * Color.green(color) + 0.0722 * Color.blue(color);
    }
}
