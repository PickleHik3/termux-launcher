package com.termux.app.launcher.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Application;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.glass.GlassKind;
import com.termux.app.glass.GlassService;
import com.termux.app.launcher.widget.WidgetPaneController;
import com.termux.app.page.PageHost;
import com.termux.app.page.PageKind;
import com.termux.app.page.Pages;
import com.termux.app.window.FramePipeline;

import com.termux.app.wall.WidgetPaneFrame;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** Home's glass: the widgets' and floats' entries live with the Home pages, not with the front. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class HomePageGlassTest {

    private static final class Host implements HomePageHost {
        @Nullable @Override public WidgetPaneController widgets() { return null; }
        @Nullable @Override public WidgetPaneFrame frame() { return null; }
        @Override public void batchBarRefresh(@NonNull Runnable work) { work.run(); }
        @Override public void releaseHomeFloatFocus() { }
        @Override public boolean homeFloatFocused() { return false; }
        @Override public boolean homeHoldsKeyboardUp() { return false; }
        @Override public boolean lowerKeyboard() { return false; }
        @Nullable @Override public PageKind committedKind() { return null; }
        @NonNull @Override public View view() { throw new UnsupportedOperationException(); }
    }

    private GlassService glass;
    private Pages pages;
    private HomeGlass home;

    @Before
    public void setUp() {
        glass = new GlassService(new FramePipeline());
        pages = new Pages(PageHost.NONE, () -> { });
        pages.setGlass(glass);
        home = new HomeGlass(glass, pages::declareGlass, () -> 8);
    }

    private static View slab() {
        return new View(RuntimeEnvironment.getApplication());
    }

    private static String element(View slab) {
        return "widget@" + Integer.toHexString(System.identityHashCode(slab));
    }

    private HomePage put(int id) {
        HomePage page = new HomePage(id, new Host(), home);
        pages.put(id, page);
        return page;
    }

    @Test
    public void oneEntryPerWornWidgetAndFloat() {
        put(1);
        home.wearWidget(slab(), 12, null);
        home.wearWidget(slab(), 12, null);
        home.wearFloat(slab(), null);
        assertEquals(3, glass.size());
    }

    @Test
    public void dropRemovesTheEntryOnceThePageDeclaresAgain() {
        put(1);
        View a = slab();
        home.wearWidget(a, 12, null);
        assertEquals(1, glass.size());
        home.drop(a);
        assertEquals(0, glass.size());
    }

    @Test
    public void theEntriesStayThroughAnOffFrontAndGoWithTheLastHomePage() {
        put(1);
        put(2);
        home.wearWidget(slab(), 12, null);
        pages.landed(1, PageKind.HOME);
        pages.applyFront();
        pages.committed(5, PageKind.TERMINAL);
        pages.landed(5, PageKind.TERMINAL);
        pages.applyFront();
        assertEquals(1, glass.size());
        pages.remove(1);
        assertEquals(1, glass.size());
        pages.remove(2);
        assertEquals(0, glass.size());
    }

    @Test
    public void aSwitchOfHomePageIdsThatPutsFirstKeepsTheEntryRegistered() {
        put(1);
        View a = slab();
        home.wearWidget(a, 12, null);
        GlassKind before = glass.granted(element(a));
        put(2);
        pages.remove(1);
        assertNotNull(glass.entry(element(a)));
        assertEquals(before, glass.granted(element(a)));
        assertEquals(1, glass.size());
    }

    @Test
    public void aSlabWornBeforeAnyHomePageGetsItsRedressOnceOneIsPut() {
        List<GlassKind> told = new ArrayList<>();
        home.wearWidget(slab(), 12, () -> told.add(GlassKind.LIVE));
        assertEquals(0, glass.size());
        put(1);
        assertEquals(1, glass.size());
        assertEquals(1, told.size());
    }

    @Test
    public void wearingTheSameSlabTwiceKeepsOneEntryAndTheFirstRedress() {
        List<String> told = new ArrayList<>();
        put(1);
        View a = slab();
        home.wearWidget(a, 12, () -> told.add("first"));
        home.wearWidget(a, 12, () -> told.add("second"));
        assertEquals(1, glass.size());
        glass.setLiveOn(true);
        Shadows.shadowOf(RuntimeEnvironment.getApplication().getMainLooper()).idle();
        glass.setLiveOn(false);
        Shadows.shadowOf(RuntimeEnvironment.getApplication().getMainLooper()).idle();
        assertEquals(java.util.Arrays.asList("first", "first"), told);
    }

    @Test
    public void theDeclaredKindsRedressRunsWhenLiveMoves() {
        List<String> told = new ArrayList<>();
        put(1);
        home.wearWidget(slab(), 12, () -> told.add("moved"));
        glass.setLiveOn(true);
        Shadows.shadowOf(RuntimeEnvironment.getApplication().getMainLooper()).idle();
        assertEquals(1, told.size());
    }

    /**
     * The developer, 2026-12-12: a Tasks widget drew the old stored blur with Live blur on. A turn
     * of Home page keeps the page left behind in the second layer with its glass entries, and
     * those, being older, held every Live slot: the page turned to got the stored frame. Slabs
     * held aside are told to the service as off screen, so the page in front is granted first.
     */
    @Test
    public void thePageInFrontTakesTheLiveSlotsBeforeTheOneHeldAside() {
        put(1);
        glass.setLiveOn(true);
        java.util.Set<View> aside = new java.util.HashSet<>();
        java.util.List<View> left = new java.util.ArrayList<>();
        for (int i = 0; i < com.termux.app.glass.GlassRegistry.LIVE_SLOTS; i++) {
            View slab = slab();
            left.add(slab);
            home.wearWidget(slab, 12, null);
        }
        View front = slab();
        home.wearWidget(front, 12, null);
        assertEquals("with nothing told aside the older slabs keep every slot",
            com.termux.app.glass.GlassKind.WALLPAPER, glass.granted(element(front)));

        home.setAside(aside::contains);
        aside.addAll(left);
        // The turn traded the cells: the page left is held aside now.
        home.reparented(left, front);
        assertEquals(com.termux.app.glass.GlassKind.LIVE, glass.granted(element(front)));
        int live = 0;
        for (View slab : left) if (glass.granted(element(slab)) == com.termux.app.glass.GlassKind.LIVE) live++;
        assertEquals("the page held aside takes what the front leaves",
            com.termux.app.glass.GlassRegistry.LIVE_SLOTS - 1, live);

        // Turned back: nothing is aside, and the older slabs are granted first again.
        aside.clear();
        home.reparented(left, front);
        assertEquals(com.termux.app.glass.GlassKind.WALLPAPER, glass.granted(element(front)));
    }

    /**
     * A turn's routes wait for the rest: the grants stand while the pages slide and move once
     * the turn has landed (ADR 0029 section 4).
     */
    @Test
    public void aTurnsRoutesAreToldOnlyOnceItRests() {
        put(1);
        glass.setLiveOn(true);
        java.util.Set<View> aside = new java.util.HashSet<>();
        java.util.List<Runnable> waiting = new java.util.ArrayList<>();
        home.setAside(aside::contains, waiting::add);
        java.util.List<View> left = new java.util.ArrayList<>();
        for (int i = 0; i < com.termux.app.glass.GlassRegistry.LIVE_SLOTS; i++) {
            View slab = slab();
            left.add(slab);
            home.wearWidget(slab, 12, null);
        }
        View front = slab();
        home.wearWidget(front, 12, null);
        aside.addAll(left);
        home.reparented(left, front);
        // Mid-slide a slab asks again (its page showed): nothing is routed yet.
        home.wearWidget(front, 12, null);
        assertEquals(com.termux.app.glass.GlassKind.WALLPAPER, glass.granted(element(front)));
        assertEquals(1, waiting.size());
        waiting.get(0).run();
        assertEquals(com.termux.app.glass.GlassKind.LIVE, glass.granted(element(front)));
    }
}
