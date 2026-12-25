package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.PageKeyboardRide;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * The AI page's ride as a two-phase number: a fake bar travels from its rest to another and back,
 * a fake wall lays the written room out one frame late, and on every frame the page's laid-out
 * inset and its cut end on the bar's drawn top.
 */
public class AssistantRideAdapterTest {

    private static final int STEPS = 24;

    /** A bar and a wall in one: the bar's numbers, the room written, the room laid out. */
    private static final class Scene implements AssistantRideAdapter.Bar, AssistantRideAdapter.Seat {
        boolean stands = true;
        boolean crossing;
        boolean riding;
        int floor;
        float top;
        int rest;
        int laidOut = PageKeyboardRide.NOT_LAID_OUT;
        int written = PageKeyboardRide.NOT_LAID_OUT;
        int writes;
        int cut;
        boolean inLayout;
        int layoutRequests;
        boolean watching;
        final List<Runnable> posted = new ArrayList<>();
        Runnable relaid;

        @Override public boolean standsOnRowBar() { return stands; }
        @Override public boolean crossing() { return crossing; }
        @Override public boolean ridingKeyboard() { return riding; }
        @Override public int rideFloorPx() { return floor; }
        @Override public float drawnOutlineTopAbovePx() { return top; }
        @Override public int restWallInsetPx() { return rest; }
        @Override public boolean canWriteRoom() { return !crossing; }
        @Override public boolean present() { return true; }
        @Override public int laidOutInsetPx() { return laidOut; }
        @Override public void setRoomPx(int px) {
            if (px == written) return;
            written = px;
            writes++;
            layoutRequests++;
        }
        @Override public boolean inLayout() { return inLayout; }
        @Override public void post(@NonNull Runnable work) { posted.add(work); }
        @Override public void setCutPx(int px) { cut = px; }
        @Override public void watchLayout(@NonNull Runnable r) { relaid = r; watching = true; }

        /** The wall's layout pass, when a room is waiting: lays it out, then the page's listener. */
        void layout() {
            if (written == laidOut) return;
            inLayout = true;
            laidOut = written;
            if (relaid != null) relaid.run();
            inLayout = false;
            List<Runnable> work = new ArrayList<>(posted);
            posted.clear();
            for (Runnable r : work) r.run();
        }
    }

    private static void check(Scene s, String when) {
        assertEquals(when, Math.round(s.top), s.laidOut + s.cut, 1);
    }

    /** One ride between two rests: {@code from} to {@code to} above the wall's bottom. */
    private static Scene ride(int floor, int from, int to, boolean raise) {
        Scene s = new Scene();
        AssistantRideAdapter adapter = new AssistantRideAdapter(s, s);
        s.floor = floor;
        s.rest = from;
        s.top = from;
        // At rest: the rooms are written and laid out, nothing rides.
        s.setRoomPx(adapter.wallInsetPx(s.rest));
        s.layout();
        adapter.apply();
        assertEquals(0, s.cut);
        int writesAtRest = s.writes;
        int layoutsAtRest = s.layoutRequests;
        for (int i = 1; i < STEPS; i++) {
            s.top = from + (to - from) * (i / (float) STEPS);
            s.riding = true;
            adapter.apply();
            if (!(i == 1 && !raise)) check(s, "ride frame " + i + " before layout");
            s.layout();
            check(s, "ride frame " + i + " after layout");
            if (i > 1) {
                assertEquals("middle frames request no layout", layoutsAtRest + 1,
                    s.layoutRequests);
            }
        }
        // Landing: the bar is at its new rest, the rest's room is written once.
        s.top = to;
        s.rest = to;
        s.riding = false;
        adapter.apply();
        check(s, "landing before layout");
        s.layout();
        check(s, "landing after layout");
        assertEquals("the rest is the landing, no cut", 0, s.cut);
        assertEquals(to, s.laidOut);
        assertEquals("start and landing write the room once each", writesAtRest + 2, s.writes);
        assertTrue(s.watching);
        return s;
    }

    @Test public void raiseDockedAndFloating() {
        for (int gap : new int[] {0, 18}) {
            ride(250 + gap, 300 + gap, 1100 + gap, true);
        }
    }

    @Test public void lowerDockedAndFloating() {
        for (int gap : new int[] {0, 18}) {
            ride(250 + gap, 1100 + gap, 300 + gap, false);
        }
    }

    /** The wall is laid out for all of Android's keyboard from the first frame, the bar still below its bottom. */
    @Test public void androidsKeyboardShortensTheWallAndThePageStillEndsOnTheBar() {
        Scene s = new Scene();
        AssistantRideAdapter adapter = new AssistantRideAdapter(s, s);
        s.floor = 284;
        s.rest = 399;
        s.top = 399;
        s.setRoomPx(adapter.wallInsetPx(s.rest));
        s.layout();
        s.floor -= 820;
        s.rest = 336;
        s.riding = true;
        for (s.top = 399 - 820; s.top < 336; s.top += 37) {
            adapter.apply();
            s.layout();
            check(s, "the bar's top at " + s.top);
        }
        s.top = 336;
        s.riding = false;
        adapter.apply();
        s.layout();
        assertEquals(336, s.laidOut);
        assertEquals(0, s.cut);
    }

    @Test public void railNeverRides() {
        Scene s = new Scene();
        s.stands = false;
        s.rest = 90;
        s.top = 900;
        s.riding = true;
        AssistantRideAdapter adapter = new AssistantRideAdapter(s, s);
        assertEquals(90, adapter.wallInsetPx(90));
        adapter.apply();
        assertEquals(0, s.cut);
        assertEquals(0, s.writes);
    }

    @Test public void crossingForcesTheRideOffAndWritesNothing() {
        Scene s = new Scene();
        s.floor = 250;
        s.rest = 300;
        s.top = 300;
        AssistantRideAdapter adapter = new AssistantRideAdapter(s, s);
        s.setRoomPx(adapter.wallInsetPx(300));
        s.layout();
        s.riding = true;
        s.top = 600;
        adapter.apply();
        s.layout();
        assertTrue(s.cut > 0);
        int writes = s.writes;
        s.crossing = true;
        s.top = 700;
        adapter.apply();
        assertEquals(0, s.cut);
        assertEquals("a crossing writes no room", writes, s.writes);
        assertFalse(s.inLayout);
    }

    /** Swiped away while Android's keyboard was still coming up: the message box kept its layout, below the wall. */
    @Test public void aCrossingBegunMidRideKeepsThePageOnTheBarUntilItLands() {
        Scene s = new Scene();
        AssistantRideAdapter adapter = new AssistantRideAdapter(s, s);
        s.floor = 284 - 820;
        s.rest = 336;
        s.top = 399 - 820;
        s.riding = true;
        adapter.apply();
        s.layout();
        s.crossing = true;
        for (s.top = -200; s.top <= 336; s.top += 67) {
            adapter.apply();
            check(s, "the bar's top at " + s.top);
        }
        s.crossing = false;
        s.riding = false;
        s.top = 336;
        s.setRoomPx(adapter.wallInsetPx(s.rest));
        s.layout();
        adapter.apply();
        assertEquals(336, s.laidOut);
        assertEquals(0, s.cut);
    }

    @Test public void aRoomFlippedInsideALayoutIsPostedNotWritten() {
        Scene s = new Scene();
        s.floor = 250;
        s.rest = 300;
        s.top = 300;
        AssistantRideAdapter adapter = new AssistantRideAdapter(s, s);
        s.setRoomPx(adapter.wallInsetPx(300));
        s.layout();
        s.riding = true;
        s.top = 400;
        s.inLayout = true;
        int before = s.layoutRequests;
        adapter.apply();
        assertEquals(before, s.layoutRequests);
        assertEquals(1, s.posted.size());
    }
}
