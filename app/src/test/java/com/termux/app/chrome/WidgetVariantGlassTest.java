package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotSame;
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
 * A widget's own Opacity and Blur (ADR 0031, 2026-12-15) at the point the glass is drawn from: the
 * variant of the page's glass a widget wears resolves its own fill and radius, while a neighbour
 * that holds nothing gets the page's own glass, unchanged, and follows the Look as it moves.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class WidgetVariantGlassTest {

    private int opacity = 70;
    private int blur = 12;

    private LookGlassStyle page() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        return new LookGlassStyle(activity,
            new ChromeRenderer(new FakeChromeSurfaces(activity), null),
            new LookGlassStyle.Host() {
                @Override public TermuxAppSharedPreferences preferences() { return null; }
                @Override public View wallpaperFrame() { return null; }
                @Override public boolean wallpaperBlurs() { return false; }
                @Override public int glassBaseColor() { return 0xFF1C1B1F; }
                @Override public GlassRefraction.Look refraction() { return null; }
                @Override public WallpaperParallax parallax() { return null; }
                @Override public LookGlassSpec spec() {
                    return LookGlassSpec.of(true, blur, opacity, 0, 20, 24);
                }
            });
    }

    @Test public void aWidgetWithItsOwnOpacityFillsDifferentlyWhileItsNeighbourFollowsTheLook() {
        LookGlassStyle page = page();
        LookGlassStyle own = page.widgetVariant(20, -1);
        LookGlassStyle neighbour = page.widgetVariant(-1, -1);

        assertSame("a widget that holds nothing wears the page's glass itself", page, neighbour);
        int pageAlpha = Color.alpha(page.paneGlassTintColor());
        int ownAlpha = Color.alpha(own.paneGlassTintColor());
        assertNotEquals("its fill differs from the neighbour's", pageAlpha, ownAlpha);
        assertTrue("and is the thinner it asked for", ownAlpha < pageAlpha);
        assertEquals(Math.round(0.2f * 255f), ownAlpha);
        assertEquals("the Blur it did not set is the Look's", 12, own.spec().blurDp);

        // The Look moves: the neighbour follows at once, the widget keeps its own number.
        opacity = 90;
        assertEquals(90, page.spec().opacityPercent);
        assertEquals(Math.round(0.9f * 255f), Color.alpha(neighbour.paneGlassTintColor()));
        assertEquals(20, own.spec().opacityPercent);
        assertEquals("what the widget would follow is still readable", 90, own.followedSpec().opacityPercent);
    }

    @Test public void aWidgetWithItsOwnBlurWearsThatRadiusAndLeavesTheNeighbourAtTheLooks() {
        LookGlassStyle page = page();
        LookGlassStyle own = page.widgetVariant(-1, 0);
        assertEquals("own Blur 0 is worn as set, not the Look's", 0, own.spec().blurDp);
        assertEquals(12, page.spec().blurDp);
        assertEquals("its Opacity follows", 70, own.spec().opacityPercent);
    }

    @Test public void aVariantIsKeptWhileTheNumbersStandAndGivenBack() {
        LookGlassStyle page = page();
        LookGlassStyle own = page.widgetVariant(20, 8);
        assertTrue(own.isVariantOf(page, 20, 8));
        assertTrue(!own.isVariantOf(page, 21, 8));
        LookGlassStyle other = page.widgetVariant(20, 8);
        assertNotSame("a variant is the widget's own, so retiring one leaves the other", own, other);
        page.retire(own);
        // Retiring the page itself, or anything else, is nothing.
        page.retire(page);
        page.retire(null);
        assertTrue(!page.holds(null));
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
        android.os.Bundle thin = com.termux.app.launcher.widget.builtin.WidgetOwnGlass.with(
            new android.os.Bundle(), com.termux.app.look.TrmxProperty.OPACITY, 10);
        own.bind(thin);
        page.addView(neighbour, new android.widget.FrameLayout.LayoutParams(200, 100));
        page.addView(own, new android.widget.FrameLayout.LayoutParams(200, 100));
        activity.setContentView(page);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();

        assertTrue("both wear glass", neighbour.style().glass && own.style().glass);
        assertTrue("its card is the thinner: " + own.ground() + " against " + neighbour.ground(),
            own.ground() < neighbour.ground());

        int builds = own.builds;
        android.os.Bundle thinner = com.termux.app.launcher.widget.builtin.WidgetOwnGlass.with(
            thin, com.termux.app.look.TrmxProperty.OPACITY, 0);
        int before = own.ground();
        int neighbourBefore = neighbour.ground();
        own.bind(thinner);
        assertEquals("a moved Opacity rebuilds no content", builds, own.builds);
        assertTrue("and dresses it again: " + own.ground(), own.ground() <= before);
        assertEquals("the neighbour is where it was", neighbourBefore, neighbour.ground());
        assertEquals("it still reads the Look it would follow", 70, own.followedGlass().opacityPercent);
    }
}
