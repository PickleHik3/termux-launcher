package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;

import com.termux.app.glass.GlassEntry;
import com.termux.app.glass.GlassKind;
import com.termux.app.glass.GlassService;
import com.termux.app.window.FramePipeline;
import com.termux.app.window.WindowLayer;

import java.util.Collections;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * Trmx's glass in the glass service (ADR 0029, pong 11-28): the control bar joins as the Dock,
 * a sheet a panel that holds its entry while it is in the window, and a policy event or a landed
 * stored frame dresses the glass again in the drawable its view already wears.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class TrmxGlassWearTest {

    /** A name a caller gives the bar's glass, as v1's dock named its own. */
    private static final String BAR_ELEMENT = "dock";

    /** A name a caller gives its glass, as a window's is named: the bar's "dock", else its own. */
    private static String name(boolean bar, String surfaceKey, int anchorIdentity) {
        if (bar) return BAR_ELEMENT;
        return "terl-" + surfaceKey.toLowerCase(java.util.Locale.ROOT) + "-"
            + Integer.toHexString(anchorIdentity);
    }


    private FramePipeline frames;
    private GlassService glass;
    private TrmxGlassWear wear;
    private FrameLayout window;
    private final List<String> log = new ArrayList<>();
    /** The surfaces the fake recorder holds a picture for, and how many it can hold. */
    private final java.util.Set<View> held = new java.util.HashSet<>();
    private int capacity = Integer.MAX_VALUE;

    /** A builder that counts its builds and samples {@link #frame}. */
    private final class Counting implements TrmxGlassWear.Builder {
        int builds;
        int liveBuilds;
        @Nullable Object frame = new Object();

        @Nullable @Override public Drawable build(@Nullable LivePicture live) {
            builds++;
            if (live != null) liveBuilds++;
            return new ColorDrawable(0x80000000);
        }

        @Nullable @Override public Object frameNow() {
            return frame;
        }

        /** Whether the cache is blurring the frame {@link #frame} does not answer yet. */
        boolean coming;

        @Override public boolean frameComing() {
            return coming;
        }
    }

    @Before
    public void setUp() {
        frames = new FramePipeline();
        glass = new GlassService(frames);
        glass.setLiveSource(new GlassService.LiveSource() {
            @Override public Object attach(View surface, float radiusPx, int priority) {
                log.add("attach");
                // The recorder's own budget: full, it refuses a surface it does not hold.
                if (!held.contains(surface) && held.size() >= capacity) {
                    log.add("refused");
                    return null;
                }
                held.add(surface);
                log.add("held");
                return null;
            }
            @Override public void detach(View surface) {
                log.add("detach");
                held.remove(surface);
            }
        });
        wear = new TrmxGlassWear(() -> glass);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        window = new FrameLayout(activity);
        activity.setContentView(window);
    }

    private View attached() {
        View view = new View(window.getContext());
        window.addView(view);
        return view;
    }

    @Test
    public void theControlBarIsTheDocksEntryInTheChromeLayer() {
        View bar = attached();
        wear.wear(bar, name(true, "CONTROL_BAR", 1), WindowLayer.CHROME, 24f, true,
            new Counting());
        GlassEntry entry = glass.entry(BAR_ELEMENT);
        assertNotNull("the bar holds the dock's entry", entry);
        assertSame(bar, entry.view);
        assertEquals(WindowLayer.CHROME, entry.layer);
        assertEquals(GlassEntry.PRIORITY_DOCK, entry.priority);
        assertEquals(GlassKind.LIVE, entry.wants);
    }

    @Test
    public void aSheetHoldsItsEntryWhileInTheWindowAndLetsItGoWhenItLeaves() {
        View sheet = attached();
        String element = name(false, "SHEETS", System.identityHashCode(sheet));
        wear.wear(sheet, element, WindowLayer.SHEETS, 24f, true, new Counting());
        assertNotNull(glass.entry(element));
        assertEquals(WindowLayer.SHEETS, glass.entry(element).layer);
        window.removeView(sheet);
        assertNull("a closed sheet holds no entry", glass.entry(element));
        assertTrue("and its picture is let go", log.contains("detach"));
    }

    @Test
    public void anOpaqueGlassHoldsNoEntryAndSamplesNothing() {
        View bar = attached();
        Counting builder = new Counting();
        builder.frame = null;
        wear.wear(bar, BAR_ELEMENT, WindowLayer.CHROME, 0f, false, builder);
        assertNull(glass.entry(BAR_ELEMENT));
        assertEquals(1, builder.builds);
    }

    /** Where Live cannot be asked for, the stored frame stands and the element is still declared. */
    @Test
    @Config(sdk = Build.VERSION_CODES.R)
    public void aGlassOnTheStoredFrameIsDeclaredAsWallpaper() {
        View sheet = attached();
        wear.wear(sheet, "terl-sheets-1", WindowLayer.SHEETS, 24f, true, new Counting());
        GlassEntry entry = glass.entry("terl-sheets-1");
        assertNotNull("a sampling glass on the stored frame is in the registry", entry);
        assertEquals(GlassKind.WALLPAPER, entry.wants);
        assertEquals(GlassKind.WALLPAPER, glass.granted("terl-sheets-1"));
        wear.letGo(sheet);
        assertNull("and leaves it with the glass", glass.entry("terl-sheets-1"));
    }

    /** The chrome joins as its wearer: the service names and places it, and it goes with the glass. */
    @Test
    public void theChromeJoinsAsItsWearerAndLeavesWithItsGlass() {
        View sheet = attached();
        wear.wear(sheet, com.termux.app.look.Wearer.SHEET, 24f, true, true, new Counting());
        assertEquals(java.util.Collections.singletonList("SHEET"), wear.elements());
        assertEquals(1, glass.size());
        wear.letGo(sheet);
        assertEquals(0, glass.size());
    }

    /**
     * Review P3 (slice 2b): a keyboard that turns Floating is the same glass, worn another way. It
     * keeps its place and its Live picture, so it never pops to the stored frame and back.
     */
    @Test
    public void theKeyboardTurningFloatingKeepsItsLivePicture() {
        View keys = attached();
        glass.setLiveOn(true);
        wear.wear(keys, com.termux.app.look.Wearer.DOCKED_KEYBOARD, 24f, true, true, new Counting());
        frames.flush("test");
        assertTrue(held.contains(keys));
        log.clear();
        wear.wear(keys, com.termux.app.look.Wearer.FLOATING_KEYBOARD, 24f, true, true, new Counting());
        frames.flush("test");
        assertFalse("the picture was never let go: " + log, log.contains("detach"));
        assertTrue(held.contains(keys));
        assertEquals(1, glass.size());
    }

    @Test
    public void aPolicyEventDressesTheGlassAgainInTheDrawableTheViewWears() {
        View bar = attached();
        Counting builder = new Counting();
        Drawable worn = wear.wear(bar, BAR_ELEMENT, WindowLayer.CHROME, 24f, true, builder);
        bar.setBackground(worn);
        assertEquals("Live off: the stored frame", GlassKind.WALLPAPER,
            glass.granted(BAR_ELEMENT));
        assertFalse(log.contains("attach"));
        // The Live blur switch: the service grants Live and, at its commit (the frame's last
        // step), the glass asks the recorder for its layers.
        glass.setLiveOn(true);
        frames.flush("test");
        assertEquals(GlassKind.LIVE, glass.granted(BAR_ELEMENT));
        assertEquals("dressed again on the policy event", 2, builder.builds);
        assertTrue("the Live layers are asked for through the registry", log.contains("attach"));
        assertSame("in the drawable the bar already wears", worn, bar.getBackground());
    }

    @Test
    public void aTwinWearsTheStoredFrameWithoutTakingTheEntry() {
        View v1Dock = attached();
        // Another owner holds the bar's name (as the v1 dock did).
        glass.declare("v1", Collections.singletonList(new GlassEntry(BAR_ELEMENT, v1Dock,
            GlassKind.LIVE, GlassEntry.PRIORITY_DOCK, WindowLayer.CHROME, null)), false);
        View bar = attached();
        Counting builder = new Counting();
        wear.wear(bar, BAR_ELEMENT, WindowLayer.CHROME, 24f, true, builder);
        assertSame("the holder keeps it", v1Dock, glass.entry(BAR_ELEMENT).view);
        assertEquals(1, builder.builds);
        assertEquals(0, builder.liveBuilds);
    }

    @Test
    public void aStoredGlassIsDressedAgainOnlyWhenItsFrameMoves() {
        // Pong 11-28: dressed while the cache was empty, the bar kept a tint alone, content sharp
        // behind it, until a look change; the frame landing never reached it.
        View bar = attached();
        Counting builder = new Counting();
        builder.frame = null;
        wear.wear(bar, BAR_ELEMENT, WindowLayer.CHROME, 24f, true, builder);
        wear.refreshStored();
        assertEquals("nothing landed: nothing is built", 1, builder.builds);
        Object landed = new Object();
        builder.frame = landed;
        wear.refreshStored();
        assertEquals("the frame landed: dressed with it", 2, builder.builds);
        assertTrue(wear.holds(landed));
        wear.refreshStored();
        assertEquals(2, builder.builds);
    }

    /**
     * Review P2: after a cache clear the drawable still draws the old frame until it is dressed
     * again, so the bookkeeping keeps answering for it (the cache must not recycle it under the
     * bar); dressed again on what the cache has, it lets it go.
     */
    @Test
    public void aClearedCachesFrameIsHeldUntilTheGlassLetsItGo() {
        View bar = attached();
        Counting builder = new Counting();
        Object old = builder.frame;
        wear.wear(bar, BAR_ELEMENT, WindowLayer.CHROME, 24f, true, builder);
        assertTrue(wear.holds(old));
        builder.frame = null;
        assertTrue("still drawn: still held", wear.holds(old));
        wear.onCacheCleared();
        assertEquals("dressed again on what the cache has", 2, builder.builds);
        assertFalse("let go by the drawable, then by the bookkeeping", wear.holds(old));
        Object landed = new Object();
        builder.frame = landed;
        wear.refreshStored();
        assertTrue(wear.holds(landed));
    }

    /**
     * Emulator 12-05: every photo try cleared the cache and the sheets were dressed with no frame,
     * see-through until the new one landed. A sheet keeps its frame while the new one is blurred,
     * through the clear and every pass before it lands, and swaps to it once it does.
     */
    @Test
    public void aWallpaperChangeKeepsTheSheetsFrameUntilTheNewOneLands() {
        View sheet = attached();
        Counting builder = new Counting();
        Object old = builder.frame;
        wear.wear(sheet, name(false, "SHEETS", 1), WindowLayer.SHEETS, 24f, true,
            builder);
        assertEquals(1, builder.builds);
        // The wallpaper changed: the cache is empty and blurring the new picture.
        builder.frame = null;
        builder.coming = true;
        wear.refreshStored();
        wear.onCacheCleared();
        wear.refreshStored();
        assertEquals("never dressed with no frame", 1, builder.builds);
        assertTrue("the old frame still drawn", wear.holds(old));
        Object landed = new Object();
        builder.frame = landed;
        builder.coming = false;
        wear.refreshStored();
        assertEquals("dressed once with the new frame", 2, builder.builds);
        assertTrue(wear.holds(landed));
        assertFalse("the old frame let go at the swap", wear.holds(old));
        wear.refreshStored();
        assertEquals(2, builder.builds);
    }

    /** Nothing coming after a clear (no frame can be made): the glass lets the old frame go. */
    @Test
    public void aClearWithNoFrameComingDressesBare() {
        assertFalse(TrmxGlassWear.keepsHeld(false, new Object(), null, false));
        assertFalse("a Live glass holds no frame", TrmxGlassWear.keepsHeld(true, new Object(), null, true));
        assertFalse("a frame landed: swap", TrmxGlassWear.keepsHeld(false, new Object(), new Object(), true));
        assertTrue(TrmxGlassWear.keepsHeld(false, new Object(), null, true));
    }

    /** Review P1: a glass that loses its Live grant lets its recording go. */
    @Test
    public void aLostLiveGrantLetsTheRecordingGo() {
        View bar = attached();
        wear.wear(bar, BAR_ELEMENT, WindowLayer.CHROME, 24f, true, new Counting());
        glass.setLiveOn(true);
        frames.flush("test");
        assertTrue(held.contains(bar));
        glass.setLiveOn(false);
        frames.flush("test");
        assertFalse("its slot freed for the next surface", held.contains(bar));
    }

    /**
     * Review P1: a glass granted Live while the recorder is full (another surface's picture still
     * held) asks again once that picture goes, with no grant change to tell it.
     */
    @Test
    public void aGlassRefusedAPictureTakesTheSlotWhenItFrees() {
        capacity = 1;
        View stale = attached();
        held.add(stale);
        View bar = attached();
        glass.setLiveOn(true);
        wear.wear(bar, BAR_ELEMENT, WindowLayer.CHROME, 24f, true, new Counting());
        frames.flush("test");
        assertEquals(GlassKind.LIVE, glass.granted(BAR_ELEMENT));
        assertFalse("refused while full", held.contains(bar));
        held.remove(stale);
        wear.refreshStored();
        assertTrue("asked again and held", held.contains(bar));
    }

    @Test
    public void restoresOnlyAStoredGlassWhoseFrameMoved() {
        Object a = new Object();
        assertFalse(TrmxGlassWear.restores(false, a, a));
        assertTrue(TrmxGlassWear.restores(false, a, new Object()));
        assertTrue(TrmxGlassWear.restores(false, null, a));
        assertFalse("Live draws the recorder's layers", TrmxGlassWear.restores(true, null, a));
        assertNull("an opaque glass asks for nothing", TrmxGlassWear.wants(Build.VERSION_CODES.S, false));
        assertEquals(GlassKind.LIVE, TrmxGlassWear.wants(Build.VERSION_CODES.S, true));
        assertNull("below Android 12 the stored frame", TrmxGlassWear.wants(Build.VERSION_CODES.R, true));
    }

    /** Lays {@code view} out at {@code left, top} and {@code size} in the window, as a pass would. */
    private View placed(int left, int top, int width, int height) {
        View view = new View(window.getContext());
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height);
        params.leftMargin = left;
        params.topMargin = top;
        window.addView(view, params);
        window.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        window.layout(0, 0, 400, 800);
        return view;
    }

    /** ADR 0029 section 4: a Trmx sheet at rest covers a Live surface under it, as v1's drawer. */
    @Test
    public void aSheetAtRestFreesTheLiveSlotsOfWhatItHidesUntilItLeaves() {
        View widget = placed(40, 100, 100, 100);
        glass.declare("widget", Collections.singletonList(new GlassEntry("widget", widget,
            GlassKind.LIVE, GlassEntry.PRIORITY_WIDGET, WindowLayer.PAGES, null)), false);
        glass.setLiveOn(true);
        frames.flush("test");
        assertEquals(GlassKind.LIVE, glass.granted("widget"));

        View sheet = placed(0, 0, 400, 600);
        String element = name(false, "SHEETS", System.identityHashCode(sheet));
        wear.wear(sheet, element, WindowLayer.SHEETS, 24f, true, new Counting());
        frames.flush("test");
        assertEquals("covered while the sheet rests over it", GlassKind.WALLPAPER,
            glass.granted("widget"));
        assertEquals("the sheet itself is Live", GlassKind.LIVE, glass.granted(element));

        window.removeView(sheet);
        frames.flush("test");
        assertEquals("the sheet gone, the widget is Live again", GlassKind.LIVE,
            glass.granted("widget"));
    }

    /**
     * Review P2: a hint wears the sheets' look but stands in the chrome layer; it is registered in
     * the layer it stands in, so it covers nothing a sheet would.
     */
    @Test
    public void aGlassIsRegisteredInTheLayerItStandsIn() {
        View widget = placed(40, 100, 100, 100);
        glass.declare("widget", Collections.singletonList(new GlassEntry("widget", widget,
            GlassKind.LIVE, GlassEntry.PRIORITY_WIDGET, WindowLayer.PAGES, null)), false);
        glass.setLiveOn(true);
        FrameLayout chrome = new FrameLayout(window.getContext());
        chrome.setId(com.termux.R.id.window_layer_chrome);
        window.addView(chrome, new FrameLayout.LayoutParams(400, 800));
        View hint = new View(window.getContext());
        chrome.addView(hint, new FrameLayout.LayoutParams(400, 600));
        window.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        window.layout(0, 0, 400, 800);
        String element = name(false, "SHEETS", System.identityHashCode(hint));

        wear.wear(hint, element, WindowLayer.SHEETS, 24f, true, new Counting());
        frames.flush("test");

        assertEquals("the layer it stands in", WindowLayer.CHROME, glass.entry(element).layer);
        assertEquals("so it covers nothing", GlassKind.LIVE, glass.granted("widget"));
    }

    @Test
    public void theBarCoversNothing() {
        View widget = placed(40, 700, 100, 50);
        glass.declare("widget", Collections.singletonList(new GlassEntry("widget", widget,
            GlassKind.LIVE, GlassEntry.PRIORITY_WIDGET, WindowLayer.PAGES, null)), false);
        glass.setLiveOn(true);
        View bar = placed(0, 650, 400, 150);
        wear.wear(bar, BAR_ELEMENT, WindowLayer.CHROME, 24f, true, new Counting());
        frames.flush("test");
        assertEquals(GlassKind.LIVE, glass.granted("widget"));
        assertFalse(TrmxGlassWear.covers(WindowLayer.CHROME));
        assertTrue(TrmxGlassWear.covers(WindowLayer.SHEETS));
    }

    @Test
    public void aSheetSlidingOpenIsCoveredWhereItComesToRest() {
        View sheet = placed(10, 300, 200, 100);
        sheet.setTranslationY(500f);
        android.graphics.Rect rest = new android.graphics.Rect();
        TrmxGlassWear.restRectInWindow(sheet, rest);
        int[] window = new int[2];
        this.window.getLocationInWindow(window);
        assertEquals(new android.graphics.Rect(window[0] + 10, window[1] + 300, window[0] + 210,
            window[1] + 400), rest);
    }

    /** ADR 0033: the bar's Live picture through the program wears one rim, the shader's. */
    @Test
    public void aRefractedPictureLeavesTheRimToTheProgram() {
        ElementGlass global = ElementGlass.of(null, null, -1);
        GlassStack.Spec spec = SheetGlass.trmxSpec(global, 24f, null, 12, 60, true);
        GlassStack.Spec drawn = TrmxGlassWear.liveMaterialSpec(spec, true);
        assertFalse("the shader draws the rim: the material draws none", drawn.rim);
        GlassStack.Spec plain = TrmxGlassWear.liveMaterialSpec(spec, false);
        assertEquals("a plain picture keeps the material's rim, as v1's panels", spec.rim, plain.rim);
    }

    // ---- Windows (live window residency, 2026-11-28) --------------------------------------------

    private static java.util.Map<String, com.termux.app.glass.GlassRegistry.Routing> route(
            String element, com.termux.app.glass.GlassRoute route) {
        return java.util.Collections.singletonMap(element,
            new com.termux.app.glass.GlassRegistry.Routing(route, 1000L, true));
    }

    @Test
    public void aWindowIsAnEntryAtTheTilesOrTheFloatsPriority() {
        View tile = attached();
        View floating = attached();
        wear.wear(tile, TrmxGlassWear.paneElement(4), WindowLayer.PAGES, GlassEntry.PRIORITY_TILE, 20f,
            true, new Counting());
        wear.wear(floating, TrmxGlassWear.paneElement(5), WindowLayer.PAGES, GlassEntry.PRIORITY_FLOAT,
            20f, true, new Counting());
        assertEquals(GlassEntry.PRIORITY_TILE, glass.entry("terl-window-4").priority);
        assertEquals(GlassEntry.PRIORITY_FLOAT, glass.entry("terl-window-5").priority);
        assertEquals(GlassKind.LIVE, glass.entry("terl-window-4").wants);
    }

    @Test
    public void aParityTileIsLiveYetDrawsTheStoredFrameAndAsksNoPicture() {
        glass.setLiveOn(true);
        frames.flush("test");
        glass.setRoutes("terl-windows", route("terl-window-4", com.termux.app.glass.GlassRoute.PARITY));
        View tile = attached();
        Counting builder = new Counting();
        wear.wear(tile, TrmxGlassWear.paneElement(4), WindowLayer.PAGES, GlassEntry.PRIORITY_TILE, 20f,
            true, builder);
        assertEquals(GlassKind.LIVE, glass.granted("terl-window-4"));
        assertFalse("no recorder for a parity tile", log.contains("attach"));
        assertEquals(0, builder.liveBuilds);
        assertTrue(builder.builds > 0);
        // Its stored frame landing later dresses it again; it is not a refused Live picture.
        builder.frame = new Object();
        int before = builder.builds;
        wear.refreshStored();
        assertEquals(before + 1, builder.builds);
        assertFalse(log.contains("attach"));
    }

    @Test
    public void aRouteChangeAtRestRedressesTheWindowInPlace() {
        glass.setLiveOn(true);
        frames.flush("test");
        glass.setRoutes("terl-windows", route("terl-window-4", com.termux.app.glass.GlassRoute.PARITY));
        View tile = attached();
        Counting builder = new Counting();
        Drawable worn = wear.wear(tile, TrmxGlassWear.paneElement(4), WindowLayer.PAGES,
            GlassEntry.PRIORITY_TILE, 20f, true, builder);
        // A live scene came under it at rest: the effect route asks the recorder for its layers.
        glass.setRoutes("terl-windows", route("terl-window-4", com.termux.app.glass.GlassRoute.EFFECT));
        frames.flush("test");
        assertTrue(log.contains("attach"));
        // Back over the ground: the picture is let go.
        log.clear();
        glass.setRoutes("terl-windows", route("terl-window-4", com.termux.app.glass.GlassRoute.PARITY));
        frames.flush("test");
        assertTrue(log.contains("detach"));
        assertFalse(log.contains("attach"));
    }

    @Test
    public void letGoTakesTheWindowsEntryOut() {
        View tile = attached();
        wear.wear(tile, TrmxGlassWear.paneElement(4), WindowLayer.PAGES, GlassEntry.PRIORITY_TILE, 20f,
            true, new Counting());
        wear.letGo(tile);
        assertNull(glass.entry("terl-window-4"));
    }

    /**
     * Pong 11-28 (no frost under Trmx's terminal panes): a pane dressed before the stored frame
     * of its Windows Blur has baked (the cache answers null while its worker bakes) is dressed
     * again when the frame lands ({@link TrmxGlassWear#refreshStored}, run by the chrome's
     * frame-ready pass). Before, a shell's frame dressed then kept no glass at all.
     */
    @Test
    public void aWindowDressedBeforeItsFrameBakedWearsItWhenItLands() {
        glass.setLiveOn(true);
        frames.flush("test");
        glass.setRoutes("terl-windows", route("terl-window-4", com.termux.app.glass.GlassRoute.PARITY));
        View tile = attached();
        Counting builder = new Counting();
        builder.frame = null;
        Drawable worn = wear.wear(tile, TrmxGlassWear.paneElement(4), WindowLayer.PAGES,
            GlassEntry.PRIORITY_TILE, 20f, true, builder);
        assertNotNull("the window wears its glass drawable even before the frame", worn);
        int before = builder.builds;
        builder.frame = new Object();
        wear.refreshStored();
        assertEquals("dressed again with the frame that landed", before + 1, builder.builds);
    }

    /** A floored sheet asks no Live, never records, and redresses in place as its frame lands. */
    @Test
    public void wallpaperOnlySheetNeverAttachesLiveAndRefreshesWhenFrameLands() {
        glass.setLiveOn(true);
        frames.flush("test");
        View sheet = attached();
        Counting builder = new Counting();
        builder.frame = null;
        Drawable worn = wear.wear(sheet, "terl-sheets-9", WindowLayer.SHEETS, GlassEntry.PRIORITY_DOCK,
            24f, true, false, builder);
        final int[] redraws = {0};
        worn.setCallback(new Drawable.Callback() {
            @Override public void invalidateDrawable(Drawable who) { redraws[0]++; }
            @Override public void scheduleDrawable(Drawable who, Runnable what, long when) { }
            @Override public void unscheduleDrawable(Drawable who, Runnable what) { }
        });
        assertFalse("no recorder is attached before the frame", log.contains("attach"));
        assertEquals(GlassKind.WALLPAPER, glass.granted("terl-sheets-9"));
        int before = builder.builds;
        builder.frame = new Object();
        wear.refreshStored();
        assertEquals("dressed again when the frame lands", before + 1, builder.builds);
        assertTrue("and redrawn in place", redraws[0] > 0);
        assertFalse("no recorder is attached after it either", log.contains("attach"));
        assertEquals(0, builder.liveBuilds);
    }

    /**
     * The scene's published frame stands in for a still (the activity hands a marker as the frame
     * while one is out): a sheet with no still is dressed to draw it, and again when it goes.
     */
    @Test
    public void wallpaperOnlySheetDrawsSceneWithoutStill() {
        glass.setLiveOn(true);
        frames.flush("test");
        View sheet = attached();
        Counting builder = new Counting();
        builder.frame = null;
        wear.wear(sheet, "terl-sheets-8", WindowLayer.SHEETS, GlassEntry.PRIORITY_DOCK, 24f, true,
            false, builder);
        int before = builder.builds;
        builder.frame = new Object();
        wear.refreshStored();
        assertEquals("dressed to draw the scene's frame", before + 1, builder.builds);
        builder.frame = null;
        wear.refreshStored();
        assertEquals("and dressed bare again when it retires", before + 2, builder.builds);
        assertFalse(log.contains("attach"));
    }

    /** Real publish and retire events dress an open sheet again, through the chrome alone. */
    @Test
    public void openSheetFollowsScenePublicationAndRetirement() {
        glass.setLiveOn(true);
        frames.flush("test");
        View sheet = attached();
        final int[] builds = {0};
        TrmxGlassWear.Builder builder = new TrmxGlassWear.Builder() {
            @Nullable @Override public Drawable build(@Nullable LivePicture live) {
                builds[0]++;
                return new ColorDrawable(0x80000000);
            }

            @Nullable @Override public Object frameNow() {
                return com.termux.app.chrome.scene.LiveSceneFrame.current() == null ? null : "scene";
            }
        };
        wear.wear(sheet, "terl-sheets-7", WindowLayer.SHEETS, GlassEntry.PRIORITY_DOCK, 24f, true,
            false, builder);
        int before = builds[0];
        android.graphics.Bitmap bitmap =
            android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888);
        com.termux.app.chrome.scene.LiveSceneFrame.publish(bitmap,
            new android.graphics.BitmapShader(bitmap, android.graphics.Shader.TileMode.CLAMP,
                android.graphics.Shader.TileMode.CLAMP));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals("dressed when the first frame is published", before + 1, builds[0]);
        com.termux.app.chrome.scene.LiveSceneFrame.retire();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals("and again when it retires", before + 2, builds[0]);
        wear.letGo(sheet);
    }

    /** Review P3-2: the bar's and a sheet's glass count their effect layer in the Live area budget. */
    @Test
    public void theBarCountsItsEffectAreaAndLetsItGoWithItsEntry() {
        glass.setLiveOn(true);
        frames.flush("test");
        View bar = attached();
        bar.layout(0, 0, 1000, 300);
        wear.wear(bar, name(true, "CONTROL_BAR", 1), WindowLayer.CHROME, 20f, true,
            new Counting());
        com.termux.app.glass.GlassRegistry.Routing routing = wear.chromeRoutes().get(BAR_ELEMENT);
        assertNotNull(routing);
        assertEquals(com.termux.app.glass.GlassRoute.EFFECT, routing.route);
        assertTrue(routing.hot);
        assertEquals("its effect layer and its bend pass",
            LiveBackdrop.effectAreaPx(1000, 300, 20) + 500L * 150L, routing.areaPx);
        assertEquals(routing.areaPx, glass.effectAreaPx());
        wear.letGo(bar);
        assertTrue(wear.chromeRoutes().isEmpty());
        assertEquals(0L, glass.effectAreaPx());
    }
}
