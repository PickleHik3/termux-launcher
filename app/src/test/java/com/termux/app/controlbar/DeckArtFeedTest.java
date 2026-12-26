package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.icon.AppDeckArt;
import com.termux.app.launcher.icon.AppDeckBead;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The deck's art feed holds no more rendered pixels than the art cache's budget (AGENTS.md, memory discipline). */
@RunWith(RobolectricTestRunner.class)
public class DeckArtFeedTest {

    /** The art cache as the feed sees it: renders counted by density, held art kept per entry and density. */
    private static final class FakeRenders implements DeckArtFeed.Renders {
        final Map<String, AppDeckArt> held = new HashMap<>();
        final List<Float> artAt = new ArrayList<>();
        final List<Float> shadowAt = new ArrayList<>();
        final List<Float> beadAt = new ArrayList<>();
        final Map<Float, Bitmap> shadows = new HashMap<>();
        final int budget;
        final int perApp;
        /** The app whose icon does not load; the shadow does not render either while there is one. */
        @Nullable String broken;
        /** How many times {@link #perApp} the art rendered next takes. */
        int artBytesTimes = 1;

        FakeRenders(int budget, int perApp) {
            this.budget = budget;
            this.perApp = perApp;
        }

        private static String key(LauncherAppEntry entry, float density) {
            return entry.appRef.packageName + "@" + density;
        }

        @Nullable @Override public AppDeckArt peek(@NonNull LauncherAppEntry entry, float density) {
            return held.get(key(entry, density));
        }

        @Nullable @Override public AppDeckArt art(@NonNull LauncherAppEntry entry, float density, float share) {
            artAt.add(density);
            if (entry.appRef.packageName.equals(broken)) throw new android.content.res.Resources.NotFoundException(broken);
            AppDeckArt art = newArt(shrinks ? Math.round(10 * share * share) : 10 * artBytesTimes);
            held.put(key(entry, density), art);
            return art;
        }

        @Nullable @Override public Bitmap shadow(float density) {
            shadowAt.add(density);
            if (broken != null) throw new IllegalStateException("shadow");
            Bitmap shadow = Bitmap.createBitmap(2, 2, Bitmap.Config.ALPHA_8);
            shadows.put(density, shadow);
            return shadow;
        }

        @Nullable @Override public AppDeckBead bead(int accent, float density) {
            beadAt.add(density);
            return AppDeckBead.render(accent, density, density);
        }

        @Override public int budgetBytes() { return budget; }
        /** Whether art takes less room at a share of its size, as real art does. */
        boolean shrinks;
        @Override public int bytesPerApp(float density, float share) {
            return shrinks ? perApp / 10 * Math.round(10 * share * share) : perApp;
        }
        @Override public void invalidateAll(float density) { held.clear(); }
        boolean packChanged;
        @Override public boolean iconPackChanged() { boolean was = packChanged; packChanged = false; return was; }
    }

    /** One app's art: two 10x10 bitmaps, 800 bytes. */
    private static AppDeckArt newArt() {
        return newArt(10);
    }

    private static AppDeckArt newArt(int height) {
        try {
            java.lang.reflect.Constructor<AppDeckArt> make =
                AppDeckArt.class.getDeclaredConstructor(Bitmap.class, Bitmap.class, Bitmap.class);
            make.setAccessible(true);
            return make.newInstance(Bitmap.createBitmap(10, height, Bitmap.Config.ARGB_8888),
                Bitmap.createBitmap(10, height, Bitmap.Config.ARGB_8888), null);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static List<ControlBarView.PinnedApp> apps(int count) {
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            LauncherAppEntry entry = new LauncherAppEntry(new AppRef("com.example.app" + i, "Main"), "App " + i, null);
            apps.add(new ControlBarView.PinnedApp(null, "App " + i, entry.appRef.packageName, entry));
        }
        return apps;
    }

    private static void runAll(List<Runnable> queue) {
        while (!queue.isEmpty()) queue.remove(0).run();
    }

    /** Nothing else catches what the art thread throws, and Home would go down with it. */
    @Test
    public void anIconThatDoesNotLoadCostsOnlyItsAppTheArt() {
        FakeRenders renders = new FakeRenders(10000, newArt().bytes());
        renders.broken = "com.example.app1";
        List<Runnable> work = new ArrayList<>();
        List<Runnable> main = new ArrayList<>();
        DeckArtFeed feed = new DeckArtFeed(1f, () -> { }, renders, work::add, main::add);
        feed.setApps(apps(3));

        runAll(work);
        runAll(main);

        assertTrue(feed.art(0) != null);
        assertNull(feed.art(1));
        assertTrue("the apps after it still get theirs", feed.art(2) != null);
        assertNull(feed.shadow());
    }

    @Test
    public void fullWarmFeedDoesNotRenderOverflow() {
        int perApp = newArt().bytes();
        FakeRenders renders = new FakeRenders(3 * perApp, perApp);
        List<Runnable> work = new ArrayList<>();
        List<Runnable> main = new ArrayList<>();
        DeckArtFeed feed = new DeckArtFeed(1f, () -> { }, renders, work::add, main::add);
        List<ControlBarView.PinnedApp> pins = apps(6);
        feed.setApps(pins);
        runAll(work);
        runAll(main);
        assertEquals("only what the budget holds is rendered", 3, renders.artAt.size());
        // A second bind: the cache holds the first three, which fill the feed, so nothing renders.
        feed.setApps(pins);
        assertTrue("a warm full feed schedules nothing", work.isEmpty());
        assertEquals(3, renders.artAt.size());
        for (int i = 0; i < 3; i++) assertTrue("pin " + i + " keeps its art", feed.art(i) != null);
        for (int i = 3; i < 6; i++) assertNull("pin " + i + " draws its plain icon", feed.art(i));
    }

    @Test
    public void resizeRejectsOldJobsAndCallbacks() {
        int perApp = newArt().bytes();
        FakeRenders renders = new FakeRenders(10 * perApp, perApp);
        List<Runnable> work = new ArrayList<>();
        List<Runnable> main = new ArrayList<>();
        int[] arrived = new int[1];
        DeckArtFeed feed = new DeckArtFeed(1f, () -> arrived[0]++, renders, work::add, main::add);
        feed.setApps(apps(3));
        feed.askBead(0xFF00FF00);
        // Queued at size 1: the shadow, the art, the bead. The shadow renders and waits to publish.
        assertEquals(3, work.size());
        work.remove(0).run();
        assertEquals(1, main.size());
        List<Runnable> oldWork = new ArrayList<>(work);
        List<Runnable> oldMain = new ArrayList<>(main);
        work.clear();
        main.clear();
        feed.setDensity(2f);
        // What was asked at the old size neither renders nor publishes.
        runAll(oldWork);
        runAll(oldMain);
        assertEquals("no art rendered at the old size", 0, renders.artAt.size());
        assertEquals("no bead rendered at the old size", 0, renders.beadAt.size());
        assertNull("the old shadow is not published", feed.shadow());
        assertNull(feed.bead());
        assertNull(feed.art(0));
        assertEquals(0, arrived[0]);
        // What was asked at the new size renders and publishes at that size only.
        runAll(work);
        runAll(main);
        for (float density : renders.artAt) assertEquals(2f, density, 0f);
        assertEquals(3, renders.artAt.size());
        assertEquals(java.util.Collections.singletonList(2f), renders.beadAt);
        assertTrue(feed.shadow() == renders.shadows.get(2f));
        assertTrue(feed.bead() != null);
        for (int i = 0; i < 3; i++) assertTrue(feed.art(i) != null);
    }

    /** Dragging the Icon size: an app keeps its art, at the size before, until its own at the new size is there. */
    @Test
    public void aNewSizeKeepsTheArtUntilItsOwnArrivesAndNoLonger() {
        int perApp = newArt().bytes();
        FakeRenders renders = new FakeRenders(3 * perApp, perApp);
        List<Runnable> work = new ArrayList<>();
        List<Runnable> main = new ArrayList<>();
        DeckArtFeed feed = new DeckArtFeed(1f, () -> { }, renders, work::add, main::add);
        feed.setApps(apps(3));
        feed.askBead(0xFF00FF00);
        runAll(work);
        runAll(main);
        AppDeckBead bead = feed.bead();
        assertTrue(bead != null);
        AppDeckArt[] first = {feed.art(0), feed.art(1), feed.art(2)};
        Bitmap shadow = feed.shadow();
        feed.setDensity(2f);
        feed.setDensity(3f);
        for (int i = 0; i < 3; i++) assertTrue("app " + i + " keeps its art", feed.art(i) == first[i]);
        assertTrue(feed.shadow() == shadow);
        assertTrue("the bead stays", feed.bead() == bead);
        // Bigger art than the budget holds for every app: the rest let go of theirs.
        renders.artBytesTimes = 2;
        runAll(work);
        runAll(main);
        assertTrue(feed.art(0) != null && feed.art(0) != first[0]);
        assertNull("none is kept past its size", feed.art(1));
        assertNull(feed.art(2));
        assertTrue(feed.shadow() == renders.shadows.get(3f));
        assertTrue(feed.bead() != null && feed.bead() != bead);
    }

    /** More apps than the budget holds at full size: each a little smaller, none left without its shadow and reflection. */
    @Test
    public void appsPastTheBudgetShareItAndAllKeepArt() {
        int perApp = newArt().bytes();
        FakeRenders renders = new FakeRenders(10 * perApp, perApp);
        renders.shrinks = true;
        List<Runnable> work = new ArrayList<>();
        List<Runnable> main = new ArrayList<>();
        DeckArtFeed feed = new DeckArtFeed(4f, () -> { }, renders, work::add, main::add);
        feed.setApps(apps(10));
        runAll(work);
        runAll(main);
        assertEquals("ten fit at full size", 4f, renders.artAt.get(0), 0f);
        renders.artAt.clear();
        feed.setApps(apps(15));
        runAll(work);
        runAll(main);
        for (int i = 0; i < 15; i++) assertTrue("app " + i + " has its art", feed.art(i) != null);
        assertEquals("the largest size all fifteen fit at", 3f, renders.artAt.get(0), 0f);
    }

    /** An app let go on the Dock changes the apps and the size at once: those that stay show their art throughout. */
    @Test
    public void aDropKeepsTheArtOfTheAppsThatStay() {
        int perApp = newArt().bytes();
        FakeRenders renders = new FakeRenders(10 * perApp, perApp);
        List<Runnable> work = new ArrayList<>();
        List<Runnable> main = new ArrayList<>();
        DeckArtFeed feed = new DeckArtFeed(1f, () -> { }, renders, work::add, main::add);
        List<ControlBarView.PinnedApp> three = apps(3);
        feed.setApps(three.subList(1, 3));
        runAll(work);
        runAll(main);
        AppDeckArt first = feed.art(0);
        feed.setDensity(2f);
        feed.setApps(three);
        assertNull("the app let go has none yet", feed.art(0));
        assertTrue("one moved along keeps its own", feed.art(1) == first);
    }

    /** Art stand-ins charged by their length, as the feed charges art by its bitmaps' bytes. */
    private static DeckArtFeed.Held<String> held() {
        return new DeckArtFeed.Held<>(String::length);
    }

    @Test
    public void moreTallDeckArtThanFitsStaysWithinTheBudget() {
        DeckArtFeed.Held<String> art = held();
        int apps = 40;
        int budget = 100;
        art.reset(apps, budget);
        int kept = 0;
        for (int i = 0; i < apps; i++) {
            // Grown art: each holds 4x the pixels of a one-line deck's.
            if (art.put(i, "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx".substring(0, 16))) kept++;
            assertTrue("held " + art.bytes(), art.bytes() <= budget);
        }
        assertEquals(6, kept);
        assertEquals("the first apps keep their art", "xxxxxxxxxxxxxxxx", art.get(0));
        assertNull("past the budget an app draws its plain icon", art.get(apps - 1));
    }

    @Test
    public void replacingAnAppsArtChargesOnlyTheNewOne() {
        DeckArtFeed.Held<String> art = held();
        art.reset(2, 10);
        assertTrue(art.put(0, "aaaaaaaa"));
        assertTrue(art.put(0, "bbbbbbbbbb"));
        assertEquals(10, art.bytes());
        assertFalse(art.put(1, "c"));
        assertFalse("out of range", art.put(2, "d"));
        art.reset(2, 10);
        assertEquals(0, art.bytes());
        assertNull(art.get(0));
    }

    @Test
    public void newIconPackRejectsOldShadowAndBeadJobs() {
        int perApp = newArt().bytes();
        FakeRenders renders = new FakeRenders(10 * perApp, perApp);
        List<Runnable> work = new ArrayList<>();
        List<Runnable> main = new ArrayList<>();
        DeckArtFeed feed = new DeckArtFeed(1f, () -> { }, renders, work::add, main::add);
        List<ControlBarView.PinnedApp> pins = new ArrayList<>(apps(2));
        // Entries are needed for apps to count: apps() builds them.
        feed.setApps(pins);
        feed.askBead(0xFF00FF00);
        List<Runnable> oldWork = new ArrayList<>(work);
        work.clear();
        renders.packChanged = true;
        feed.setApps(pins);
        List<Runnable> newWork = new ArrayList<>(work);
        work.clear();
        int shadowsBefore = renders.shadowAt.size();
        int beadsBefore = renders.beadAt.size();
        runAll(oldWork);
        runAll(main);
        assertEquals("old-pack shadow job did not render", shadowsBefore, renders.shadowAt.size());
        assertEquals("old-pack bead job did not render", beadsBefore, renders.beadAt.size());
        assertNull("the old pack's shadow is not published", feed.shadow());
        assertFalse(newWork.isEmpty());
    }
}
