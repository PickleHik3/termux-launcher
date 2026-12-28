package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Color;
import android.os.Build;
import android.view.View;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * A widget's own Opacity (ADR 0031, 2026-12-15) at the point the glass is drawn from: the variant
 * of the page's glass a widget wears resolves its own fill, asks for nothing the page does not, and
 * a neighbour that holds nothing gets the page's own glass, unchanged, and follows the Look as it moves.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class WidgetVariantGlassTest {

    private int opacity = 70;
    private int blur = 12;
    private int tint = 20;
    private ChromeRenderer chrome;

    private LookGlassStyle page() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        View wallpaper = new View(activity);
        // No worker: every blur-cache miss bakes at once, so what was asked for is resident.
        chrome = new ChromeRenderer(new FakeChromeSurfaces(activity), null);
        LookGlassStyle page = new LookGlassStyle(activity, chrome,
            new LookGlassStyle.Host() {
                @Override public TermuxAppSharedPreferences preferences() { return null; }
                @Override public View wallpaperFrame() { return wallpaper; }
                @Override public boolean wallpaperBlurs() { return true; }
                @Override public int glassBaseColor() { return 0xFF1C1B1F; }
                @Override public GlassRefraction.Look refraction() { return null; }
                @Override public WallpaperParallax parallax() { return null; }
                @Override public LookGlassSpec spec() {
                    return LookGlassSpec.of(true, blur, opacity, 0, tint, 24);
                }
            });
        page.setWorn(true);
        return page;
    }

    /** Every blur radius resident in the page's cache, 0 to 40 dp. */
    private java.util.Set<Integer> residentRadii() {
        java.util.Set<Integer> radii = new java.util.TreeSet<>();
        for (int dp = 0; dp <= 40; dp++) if (chrome.blurCache().hasRadius(dp)) radii.add(dp);
        return radii;
    }

    /** What a chrome pass and a widget's dress ask of a style: frames, readiness, the pass's key. */
    private static void asDressed(LookGlassStyle style) {
        style.paneGlassBlurFrame();
        style.paneGlassClearFrame();
        style.widgetFrameReady();
        style.paneGlassCrossfade();
    }

    @Test public void aWidgetWithItsOwnOpacityFillsDifferentlyWhileItsNeighbourFollowsTheLook() {
        LookGlassStyle page = page();
        LookGlassStyle own = page.widgetVariant(20);
        LookGlassStyle neighbour = page.widgetVariant(-1);

        assertSame("a widget that holds nothing wears the page's glass itself", page, neighbour);
        int pageAlpha = Color.alpha(page.paneGlassTintColor());
        int ownAlpha = Color.alpha(own.paneGlassTintColor());
        assertNotEquals("its fill differs from the neighbour's", pageAlpha, ownAlpha);
        assertTrue("and is the thinner it asked for", ownAlpha < pageAlpha);
        assertEquals(Math.round(0.2f * 255f), ownAlpha);
        assertEquals("the Blur is the Look's", 12, own.spec().blurDp);

        // The Look moves: the neighbour follows at once, the widget keeps its own number.
        opacity = 90;
        assertEquals(90, page.spec().opacityPercent);
        assertEquals(Math.round(0.9f * 255f), Color.alpha(neighbour.paneGlassTintColor()));
        assertEquals(20, own.spec().opacityPercent);
        assertEquals("what the widget would follow is still readable", 90, own.followedSpec().opacityPercent);
    }

    /** A terminal's own ground takes the hue the Look's Tint gives every widget's card. */
    @Test public void theTintReachesAGroundThatStandsInForTheCards() {
        LookGlassStyle page = page();
        int black = 0xFF101010;
        tint = 0;
        assertEquals("no Tint, no change", black, page.tinted(black));
        tint = 60;
        assertNotEquals(black, page.tinted(black));
        assertEquals("its strength is not the Tint's to move", 0xFF, Color.alpha(page.tinted(black)));
    }

    @Test public void aVariantIsKeptWhileTheNumberStands() {
        LookGlassStyle page = page();
        LookGlassStyle own = page.widgetVariant(20);
        assertTrue(own.isVariantOf(page, 20));
        assertFalse(own.isVariantOf(page, 21));
        assertFalse("the page is nobody's variant", page.isVariantOf(page, 20));
        assertSame("a variant of a variant is a variant of the page", page, own.widgetVariant(-1));
        assertTrue(own.widgetVariant(30).isVariantOf(page, 30));
    }

    @Test public void aWidgetWithItsOwnOpacityAsksForExactlyWhatAWidgetFollowingTheLookAsks() {
        // A page with no widget of its own.
        LookGlassStyle plain = page();
        asDressed(plain);
        Object plainKey = plain.key();
        java.util.Set<Integer> plainRadii = residentRadii();
        assertTrue("the Look's radius is what it asks for", plainRadii.contains(12));

        // A page with several widgets holding different own Opacity values, each dressed.
        LookGlassStyle crowded = page();
        asDressed(crowded);
        LookGlassStyle[] variants = {crowded.widgetVariant(0), crowded.widgetVariant(25),
            crowded.widgetVariant(55), crowded.widgetVariant(80), crowded.widgetVariant(100)};
        for (LookGlassStyle variant : variants) {
            asDressed(variant);
            assertSame("the page's own frame, not one of its own", crowded.paneGlassBlurFrame(),
                variant.paneGlassBlurFrame());
            assertSame(crowded.paneGlassClearFrame(), variant.paneGlassClearFrame());
            assertEquals(crowded.paneGlassCrossfade(), variant.paneGlassCrossfade());
            assertEquals(12, variant.spec().blurDp);
        }
        java.util.Set<Integer> crowdedRadii = residentRadii();

        assertEquals("the same set of radii requested, none more", plainRadii, crowdedRadii);
        assertEquals("the chrome pass's key is the page's, whatever the widgets hold",
            plainKey.getClass(), crowded.key().getClass());
        assertEquals(plain.key().toString().replaceAll("@[0-9a-f]+", ""),
            crowded.key().toString().replaceAll("@[0-9a-f]+", ""));
    }

    /** A page that hands out the Look's glass to the widgets standing on it. */
    private static final class Page extends android.widget.FrameLayout
            implements com.termux.app.launcher.widget.builtin.BuiltinWidgetView.GlassSource {
        final LookGlassStyle look;
        Page(android.content.Context context, LookGlassStyle look) { super(context); this.look = look; }
        @Override public com.termux.app.terminal.PaneSurfaceStyle widgetGlassStyle() { return look; }
        @Override public boolean widgetsOnGlass() { return true; }
        @Override public void addGlassWidget(com.termux.app.launcher.widget.builtin.BuiltinWidgetView widget) { }
        @Override public void removeGlassWidget(com.termux.app.launcher.widget.builtin.BuiltinWidgetView widget) { }
    }

    private static final class Probe extends com.termux.app.launcher.widget.builtin.BuiltinWidgetView {
        int builds;
        Probe(android.content.Context context,
              com.termux.app.launcher.widget.builtin.BuiltinWidgetServices services,
              com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle style) {
            super(context, com.termux.app.launcher.widget.builtin.BuiltinWidgetKind.DEVICE, services, style);
        }
        @Override protected void onBuild(android.widget.FrameLayout frame,
                com.termux.app.launcher.widget.builtin.BuiltinWidgetSpan span,
                com.termux.app.launcher.widget.builtin.BuiltinWidgetUi ui) { builds++; }
        int ground() { return cardAlpha(); }
    }

    /** The view wiring: an own Opacity dresses that widget's card thinner, and moving it rebuilds nothing. */
    @Test public void aWidgetViewWearsItsOwnOpacityWhileItsNeighbourFollowsTheLook() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        blur = 0;
        Page page = new Page(activity, page());
        com.termux.app.launcher.widget.builtin.BuiltinWidgetServices services =
            new com.termux.app.launcher.widget.builtin.BuiltinWidgetServices(activity,
                new com.termux.app.launcher.widget.builtin.BuiltinWidgetServices.Host() {
                    @Override public void requestCalendarPermission() { }
                    @Override public boolean openCommandWindow(java.util.List<String> command, String title) { return false; }
                    @Override public android.graphics.Typeface monoTypeface() { return null; }
                });
        com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle style =
            com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle.resolve(activity,
                com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle.Numerals.SANS, false, null);
        Probe neighbour = new Probe(activity, services, style);
        Probe own = new Probe(activity, services, style);
        neighbour.bind(null);
        android.os.Bundle thin = com.termux.app.launcher.widget.builtin.WidgetOwnGlass.withOpacity(
            new android.os.Bundle(), 10);
        own.bind(thin);
        page.addView(neighbour, new android.widget.FrameLayout.LayoutParams(200, 100));
        page.addView(own, new android.widget.FrameLayout.LayoutParams(200, 100));
        activity.setContentView(page);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertTrue("both wear glass", neighbour.style().glass && own.style().glass);
        assertTrue("its card is the thinner: " + own.ground() + " against " + neighbour.ground(),
            own.ground() < neighbour.ground());

        int builds = own.builds;
        android.os.Bundle thinner = com.termux.app.launcher.widget.builtin.WidgetOwnGlass.withOpacity(
            thin, 0);
        int before = own.ground();
        int neighbourBefore = neighbour.ground();
        own.bind(thinner);
        assertEquals("a moved Opacity rebuilds no content", builds, own.builds);
        assertTrue("and dresses it again: " + own.ground(), own.ground() <= before);
        assertEquals("the neighbour is where it was", neighbourBefore, neighbour.ground());
        assertEquals("it still reads the Look it would follow", 70, own.followedGlass().opacityPercent);
    }

    @Test public void aSizeChangeKeepsTheVariantAndADetachOrNoPageLetsItGo() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        blur = 0;
        Page page = new Page(activity, page());
        com.termux.app.launcher.widget.builtin.BuiltinWidgetServices services =
            new com.termux.app.launcher.widget.builtin.BuiltinWidgetServices(activity,
                new com.termux.app.launcher.widget.builtin.BuiltinWidgetServices.Host() {
                    @Override public void requestCalendarPermission() { }
                    @Override public boolean openCommandWindow(java.util.List<String> command, String title) { return false; }
                    @Override public android.graphics.Typeface monoTypeface() { return null; }
                });
        com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle style =
            com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle.resolve(activity,
                com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle.Numerals.SANS, false, null);
        Probe own = new Probe(activity, services, style);
        own.bind(com.termux.app.launcher.widget.builtin.WidgetOwnGlass.withOpacity(
            new android.os.Bundle(), 10));
        page.addView(own, new android.widget.FrameLayout.LayoutParams(200, 100));
        activity.setContentView(page);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        Object variant = own.ownGlassVariant();
        assertTrue("it wears a variant", variant instanceof LookGlassStyle);

        own.layout(0, 0, 240, 120);
        own.layout(0, 0, 260, 140);
        assertSame("a size change dresses with the page and keeps the variant", variant,
            own.ownGlassVariant());

        page.removeView(own);
        assertEquals("detached, it holds no variant", null, own.ownGlassVariant());
    }
}
