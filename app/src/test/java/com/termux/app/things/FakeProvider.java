package com.termux.app.things;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/** A provider over fixed things, for the pure tests. Things with a box are hit-testable. */
class FakeProvider implements ThingProvider {

    final List<Thing> things = new ArrayList<>();
    /** A handle area: {thingId, handle, box}; answered only while its thing is selected. */
    final List<Object[]> handles = new ArrayList<>();
    final List<String> calls = new ArrayList<>();
    boolean refuseMove;
    /** Reads sideways travel as its own swipe. */
    boolean swipesSideways;
    /** Carries a thing only after a hold (the Dock). */
    boolean carriesOnHold;
    boolean carriesOnTravel;
    /** The things a hold fired on. */
    final List<String> holds = new ArrayList<>();

    FakeProvider add(@NonNull String id, @Nullable String parent, @NonNull String label,
                     @Nullable Thing.Box box) {
        things.add(new Thing(id, id, parent, label, () -> box));
        return this;
    }

    FakeProvider handle(@NonNull String thingId, @NonNull String handle, @NonNull Thing.Box box) {
        handles.add(new Object[] {thingId, handle, box});
        return this;
    }

    @Nullable @Override public Thing hitTest(float x, float y) {
        Thing best = null;
        for (Thing thing : things) {
            Thing.Box box = thing.onScreen();
            if (box == null || !box.contains(x, y)) continue;
            if (best == null || box.area() < best.onScreen().area()) best = thing;
        }
        return best;
    }

    @Nullable @Override public Handle handleAt(float x, float y, @NonNull Selection selection) {
        for (Object[] handle : handles) {
            if (selection.contains((String) handle[0]) && ((Thing.Box) handle[2]).contains(x, y)) {
                return new Handle((String) handle[0], (String) handle[1]);
            }
        }
        return null;
    }

    @Override public void things(@NonNull List<Thing> out) {
        out.addAll(things);
    }

    @Override public void selectionChanged(@NonNull Selection selection) {
        calls.add("selection " + selection.ids());
    }

    @Override public boolean carriesOnTravel(@NonNull Thing thing) {
        return carriesOnTravel;
    }

    @Override public boolean carriesOnHold(@NonNull Thing thing) {
        return carriesOnHold;
    }

    @Override public void held(@NonNull Thing thing) {
        holds.add(thing.id);
    }

    @Override public boolean beginSwipe(@NonNull Thing thing, float downX, float downY, float x, float y) {
        if (!swipesSideways || Math.abs(x - downX) <= Math.abs(y - downY)) return false;
        calls.add("beginSwipe " + thing.id);
        return true;
    }

    @Override public void swipe(float x, float y) {
        calls.add("swipe " + (int) x + "," + (int) y);
    }

    @Override public void endSwipe(boolean canceled) {
        calls.add("endSwipe " + canceled);
    }

    @Override public boolean beginMove(@NonNull Thing thing, float x, float y) {
        calls.add("beginMove " + thing.id);
        return !refuseMove;
    }

    @Override public void move(float x, float y) {
        calls.add("move " + (int) x + "," + (int) y);
    }

    @Override public void releasedAt(float x, float y) {
        calls.add("releasedAt " + (int) x + "," + (int) y);
    }

    @Override public void endMove(boolean canceled) {
        calls.add("endMove " + canceled);
    }

    @Override public boolean beginSize(@NonNull Handle handle, float x, float y) {
        calls.add("beginSize " + handle.thingId + " " + handle.handle);
        return true;
    }

    @Override public void size(float x, float y) {
        calls.add("size " + (int) x + "," + (int) y);
    }

    @Override public void endSize(boolean canceled) {
        calls.add("endSize " + canceled);
    }
}
