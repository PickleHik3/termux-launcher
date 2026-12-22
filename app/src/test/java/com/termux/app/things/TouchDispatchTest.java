package com.termux.app.things;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** How the touch owner reads a gesture: tap, hold, move, size, pinch, and what is not its own. */
public class TouchDispatchTest {

    private FakeProvider widgets;
    private ThingRegistry registry;
    private Selection selection;
    private final List<String> said = new ArrayList<>();
    private int taps;
    private TouchDispatch touch;

    @Before public void setUp() {
        widgets = new FakeProvider()
            .add("widget:1", "home", "Clock", new Thing.Box(0, 0, 100, 100))
            .add("widget:2", "home", "Note", new Thing.Box(200, 0, 300, 100))
            .handle("widget:1", "RIGHT", new Thing.Box(95, 40, 115, 60));
        registry = new ThingRegistry();
        registry.register(widgets);
        selection = new Selection();
        touch = new TouchDispatch(new TouchDispatch.Target() {
            @Nullable @Override public ThingRegistry.Hit hit(float x, float y) {
                return registry.hitTest(x, y, selection);
            }
            @Override public boolean isSelected(@NonNull String id) { return selection.contains(id); }
            @Override public boolean hasSelection() { return !selection.isEmpty(); }
            @Override public void select(@NonNull ThingRegistry.Hit hit) {
                selection.select(hit.thing.id);
                said.add("select " + hit.thing.id);
            }
            @Override public void tap(@NonNull ThingRegistry.Hit hit) {
                taps++;
                select(hit);
            }
            @Override public void add(@NonNull ThingRegistry.Hit hit) {
                selection.add(hit.thing.id);
                said.add("add " + hit.thing.id);
            }
            @Override public boolean beginMove(@NonNull ThingRegistry.Hit hit, float x, float y) {
                return hit.provider.beginMove(hit.thing, x, y);
            }
            @Override public void move(@NonNull ThingRegistry.Hit hit, float x, float y) { hit.provider.move(x, y); }
            @Override public void endMove(@NonNull ThingRegistry.Hit hit, boolean canceled) { hit.provider.endMove(canceled); }
            @Override public boolean beginSize(@NonNull ThingRegistry.Hit hit, float x, float y) {
                return hit.provider.beginSize(hit.handle, x, y);
            }
            @Override public void size(@NonNull ThingRegistry.Hit hit, float x, float y) { hit.provider.size(x, y); }
            @Override public void endSize(@NonNull ThingRegistry.Hit hit, boolean canceled) { hit.provider.endSize(canceled); }
            @Override public void pinchIn() { said.add("pinch"); }
        }, 10f);
    }

    /** Only a press let go where it began is a tap: travel and a hold select without one (the Dock opens Layout on a tap alone). */
    @Test public void onlyAStillShortPressIsATap() {
        touch.down(50, 50);
        touch.up();
        assertEquals(1, taps);
        // Pressed, then travelled, on a thing not selected: selected and moved, no tap.
        touch.down(250, 50);
        touch.move(280, 50);
        touch.up();
        assertEquals("[select widget:1, select widget:2]", said.toString());
        // A still hold with nothing selected selects, no tap.
        selection.clear();
        touch.down(50, 50);
        touch.hold();
        touch.up();
        assertEquals("[select widget:1, select widget:2, select widget:1]", said.toString());
        assertEquals("travel and a hold are no taps", 1, taps);
    }

    @Test public void aPressOnNoThingIsNotClaimed() {
        assertFalse(touch.down(150, 500));
        touch.up();
        assertTrue(said.isEmpty());
        assertTrue(widgets.calls.isEmpty());
    }

    @Test public void aShortStillPressSelectsTheThingAlone() {
        selection.select("widget:2");
        assertTrue(touch.down(50, 50));
        assertTrue(touch.waitsForHold());
        touch.move(53, 52);
        touch.up();
        assertEquals("[select widget:1]", said.toString());
        assertEquals("[widget:1]", selection.ids().toString());
    }

    @Test public void aHoldOnASecondThingAddsIt() {
        selection.select("widget:2");
        touch.down(50, 50);
        touch.hold();
        touch.up();
        assertEquals("[add widget:1]", said.toString());
        assertEquals("[widget:2, widget:1]", selection.ids().toString());
    }

    @Test public void aHoldWithNothingSelectedSelects() {
        touch.down(50, 50);
        touch.hold();
        touch.up();
        assertEquals("[select widget:1]", said.toString());
    }

    @Test public void travelOnAnUnselectedThingSelectsAndMovesIt() {
        touch.down(50, 50);
        touch.move(80, 50);
        touch.move(90, 60);
        touch.up();
        assertEquals("[select widget:1]", said.toString());
        assertEquals("[beginMove widget:1, move 80,50, move 90,60, endMove false]", widgets.calls.toString());
    }

    @Test public void aMoveLetGoTellsTheProviderWhereTheFingerLifted() {
        touch.down(50, 50);
        touch.move(80, 50);
        touch.up(120, 60);
        assertEquals("[beginMove widget:1, move 80,50, releasedAt 120,60, endMove false]", widgets.calls.toString());
    }

    @Test public void releaseUsesBoardTransform() {
        // A target that maps screen to desktop (a shifted board) maps the lift as it maps a move.
        TouchDispatch shifted = new TouchDispatch(new TouchDispatch.Target() {
            @Nullable @Override public ThingRegistry.Hit hit(float x, float y) {
                return registry.hitTest(x - 100f, y, selection);
            }
            @Override public boolean isSelected(@NonNull String id) { return false; }
            @Override public boolean hasSelection() { return false; }
            @Override public void select(@NonNull ThingRegistry.Hit hit) { }
            @Override public void add(@NonNull ThingRegistry.Hit hit) { }
            @Override public boolean beginMove(@NonNull ThingRegistry.Hit hit, float x, float y) {
                return hit.provider.beginMove(hit.thing, x - 100f, y);
            }
            @Override public void move(@NonNull ThingRegistry.Hit hit, float x, float y) { hit.provider.move(x - 100f, y); }
            @Override public void endMove(@NonNull ThingRegistry.Hit hit, boolean canceled) { hit.provider.endMove(canceled); }
            @Override public boolean beginSize(@NonNull ThingRegistry.Hit hit, float x, float y) { return false; }
            @Override public void size(@NonNull ThingRegistry.Hit hit, float x, float y) { }
            @Override public void endSize(@NonNull ThingRegistry.Hit hit, boolean canceled) { }
            @Override public void pinchIn() { }
            @Override public void releasedAt(@NonNull ThingRegistry.Hit hit, float x, float y) {
                hit.provider.releasedAt(x - 100f, y);
            }
        }, 10f);
        shifted.down(150, 50);
        shifted.move(180, 50);
        shifted.up(220, 60);
        assertEquals("[beginMove widget:1, move 80,50, releasedAt 120,60, endMove false]", widgets.calls.toString());
    }

    @Test public void sidewaysTravelAProviderSwipesSelectsAndMovesNothing() {
        widgets.swipesSideways = true;
        touch.down(50, 50);
        touch.move(80, 52);
        touch.move(95, 52);
        touch.up();
        assertTrue("a swipe selects nothing", said.isEmpty());
        assertEquals("[beginSwipe widget:1, swipe 95,52, endSwipe false]", widgets.calls.toString());
    }

    @Test public void aSwipingProviderStillMovesASelectedOrHeldThing() {
        widgets.swipesSideways = true;
        selection.select("widget:1");
        touch.down(50, 50);
        touch.move(80, 50);
        touch.up();
        assertEquals("[beginMove widget:1, move 80,50, endMove false]", widgets.calls.toString());
        widgets.calls.clear();
        selection.clear();
        touch.down(50, 50);
        touch.hold();
        touch.move(80, 50);
        touch.up();
        assertEquals("[beginMove widget:1, move 80,50, endMove false]", widgets.calls.toString());
        // Upward travel is not the provider's swipe: the thing moves.
        widgets.calls.clear();
        selection.clear();
        touch.down(50, 50);
        touch.move(52, 20);
        touch.cancel();
        assertEquals("[beginMove widget:1, move 52,20, endMove true]", widgets.calls.toString());
    }

    @Test public void aThingCarriedOnHoldDoesNotMoveFromAPressOnASelectedOne() {
        widgets.carriesOnHold = true;
        selection.select("widget:1");
        touch.down(50, 50);
        assertEquals(TouchDispatch.State.PRESSED, touch.state());
        touch.move(80, 50);
        touch.move(90, 60);
        touch.up();
        assertEquals(TouchDispatch.State.IDLE, touch.state());
        assertTrue("a slip moves and selects nothing", widgets.calls.isEmpty() && said.isEmpty());
    }

    @Test public void aThingCarriedOnHoldDoesNotSelectOrMoveWhenTravelBeatsTheHold() {
        widgets.carriesOnHold = true;
        touch.down(50, 50);
        touch.move(80, 50);
        assertEquals(TouchDispatch.State.SPENT, touch.state());
        // Even once the timer fires afterwards, the touch stays spent.
        touch.hold();
        touch.move(120, 50);
        touch.up();
        assertTrue(widgets.calls.isEmpty() && said.isEmpty() && widgets.holds.isEmpty());
    }

    @Test public void aThingCarriedOnHoldStillLetsTheProviderSwipe() {
        widgets.carriesOnHold = true;
        widgets.swipesSideways = true;
        selection.select("widget:1");
        touch.down(50, 50);
        touch.move(80, 52);
        touch.up();
        assertEquals("[beginSwipe widget:1, endSwipe false]", widgets.calls.toString());
    }

    @Test public void holdThenTravelCarriesAThingCarriedOnHoldAndTicksOnce() {
        widgets.carriesOnHold = true;
        touch.down(50, 50);
        touch.hold();
        assertEquals("[widget:1]", widgets.holds.toString());
        touch.hold();
        assertEquals("the tick is once", 1, widgets.holds.size());
        touch.move(80, 50);
        touch.move(90, 60);
        touch.up();
        assertEquals("[select widget:1]", said.toString());
        assertEquals("[beginMove widget:1, move 80,50, move 90,60, endMove false]", widgets.calls.toString());
    }

    @Test public void aHeldThingAlreadySelectedKeepsTheSelectionItIsPartOf() {
        widgets.carriesOnHold = true;
        selection.select("widget:1");
        selection.add("widget:2");
        touch.down(50, 50);
        touch.hold();
        touch.move(80, 50);
        touch.up();
        assertTrue("no reselection", said.isEmpty());
        assertEquals("[widget:1, widget:2]", selection.ids().toString());
        assertEquals("[beginMove widget:1, move 80,50, endMove false]", widgets.calls.toString());
    }

    @Test public void aHoldReleasedWithNoTravelStillAddsAThingCarriedOnHold() {
        widgets.carriesOnHold = true;
        selection.select("widget:2");
        touch.down(50, 50);
        touch.hold();
        touch.up();
        assertEquals("[add widget:1]", said.toString());
        assertTrue(widgets.calls.isEmpty());
    }

    @Test public void aTapStillSelectsAThingCarriedOnHold() {
        widgets.carriesOnHold = true;
        selection.select("widget:1");
        touch.down(50, 50);
        touch.up();
        assertEquals("[select widget:1]", said.toString());
    }

    /** Edit Dock: the finger's travel carries at once, selects nothing and is no swipe; a long press let go is a tap. */
    @Test public void aThingCarriedOnTravelGoesWithTheFingerAndIsNotSelected() {
        widgets.carriesOnTravel = true;
        widgets.swipesSideways = true;
        touch.down(50, 50);
        assertFalse("no hold is timed", touch.waitsForHold());
        touch.move(80, 52);
        touch.up();
        assertEquals("[beginMove widget:1, move 80,52, endMove false]", widgets.calls.toString());
        assertTrue(said.isEmpty());

        widgets.calls.clear();
        selection.select("widget:1");
        touch.down(50, 50);
        touch.hold();
        assertTrue("a press alone lifts nothing, picked or not", widgets.calls.isEmpty() && widgets.holds.isEmpty());
        touch.up();
        assertEquals("[select widget:1]", said.toString());
    }

    @Test public void aSelectedThingMovesFromThePress() {
        selection.select("widget:1");
        touch.down(50, 50);
        assertEquals(TouchDispatch.State.MOVING, touch.state());
        touch.move(51, 50);
        touch.cancel();
        assertEquals("[beginMove widget:1, move 51,50, endMove true]", widgets.calls.toString());
        assertTrue("moving selects nothing new", said.isEmpty());
    }

    @Test public void aHandleOfTheSelectedThingSizesIt() {
        selection.select("widget:1");
        touch.down(100, 50);
        touch.move(140, 50);
        touch.up();
        assertEquals("[beginSize widget:1 RIGHT, size 140,50, endSize false]", widgets.calls.toString());
    }

    @Test public void aRefusedMoveLeavesTheFingerToTap() {
        widgets.refuseMove = true;
        selection.select("widget:1");
        touch.down(50, 50);
        assertEquals(TouchDispatch.State.PRESSED, touch.state());
        touch.up();
        assertEquals("[select widget:1]", said.toString());
    }

    @Test public void twoFingersClosingArePinchIn() {
        touch.down(50, 50);
        touch.secondDown(400f);
        touch.span(250f);
        touch.up();
        assertEquals("[pinch]", said.toString());
        assertTrue("a pinch selects nothing", selection.isEmpty());
    }

    @Test public void twoFingersThatBarelyCloseAreNothing() {
        touch.down(50, 50);
        touch.secondDown(400f);
        touch.span(380f);
        touch.up();
        assertTrue(said.isEmpty());
    }

    @Test public void aCanceledPressDoesNothing() {
        touch.down(250, 50);
        touch.cancel();
        assertTrue(said.isEmpty());
        assertEquals(TouchDispatch.State.IDLE, touch.state());
    }

    @Test public void holdingSelectedCarryItemKeepsMultiSelection() {
        widgets.carriesOnHold = true;
        selection.select("widget:1");
        selection.add("widget:2");
        touch.down(50, 50);
        touch.hold();
        touch.up(50, 50);
        assertTrue("both stay selected", selection.contains("widget:1") && selection.contains("widget:2"));
        assertTrue(said.isEmpty());
    }

    @Test public void aHandleSettlesWhereTheFingerLifts() {
        selection.select("widget:1");
        touch.down(105, 50);
        touch.move(140, 50);
        touch.up(180, 50);
        assertEquals("[beginSize widget:1 RIGHT, size 140,50, size 180,50, endSize false]",
            widgets.calls.toString().replaceAll("selection \\[[^]]*\\], ", ""));
    }

    // ---- Two fingers that scale a thing ----

    /** A provider whose one thing scales; it says what it was asked. */
    private static final class Scaler extends FakeProvider {
        final List<String> told = new ArrayList<>();
        boolean scales = true;

        @Override public boolean beginScale(@NonNull Thing thing) {
            told.add("begin " + thing.id);
            return scales;
        }

        @Override public void scale(float factor) {
            told.add("scale " + factor);
        }

        @Override public void endScale(boolean canceled) {
            told.add(canceled ? "cancel" : "end");
        }
    }

    private Scaler scaler() {
        Scaler scaler = new Scaler();
        scaler.add("clock", "home", "Clock", new Thing.Box(400, 400, 600, 500));
        registry.register(scaler);
        return scaler;
    }

    @Test public void twoFingersOnAThingThatScalesScaleIt() {
        Scaler scaler = scaler();
        touch.down(500, 450);
        touch.secondDown(100f);
        assertEquals(TouchDispatch.State.SCALING, touch.state());
        touch.span(150f);
        touch.span(50f);
        touch.up(500, 450);
        assertEquals("[begin clock, scale 1.5, scale 0.5, end]", scaler.told.toString());
        assertFalse("a scale is no pinch in", said.contains("pinch"));
    }

    @Test public void aMoveUnderWayHandsOverToTheScale() {
        Scaler scaler = scaler();
        selection.select("clock");
        touch.down(500, 450);
        assertEquals(TouchDispatch.State.MOVING, touch.state());
        touch.move(520, 450);
        touch.secondDown(100f);
        assertEquals(TouchDispatch.State.SCALING, touch.state());
        touch.span(120f);
        touch.cancel();
        assertEquals("[begin clock, scale 1.2, cancel]", scaler.told.toString());
    }

    @Test public void aThingThatDoesNotScaleLeavesTwoFingersToThePinch() {
        Scaler scaler = scaler();
        scaler.scales = false;
        touch.down(500, 450);
        touch.secondDown(100f);
        assertEquals(TouchDispatch.State.PINCHING, touch.state());
        touch.span(60f);
        touch.up();
        assertTrue(said.contains("pinch"));
        // A moving thing that does not scale keeps moving.
        selection.select("clock");
        touch.down(500, 450);
        touch.secondDown(100f);
        assertEquals(TouchDispatch.State.MOVING, touch.state());
        touch.up();
    }
}
