package com.termux.app.assistant;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.AssistantPageRide;

/**
 * Applies {@link AssistantPageRide} to the AI page: reads the bar, writes the wall's room for the
 * page and the page's cut. Call {@link #apply} wherever the bar moved or a rest changed, and take
 * the page's room from {@link #wallInsetPx}. The room is written at a ride's start and landing
 * only, never asked for from inside a layout pass; the cut every frame moves an outline and a
 * translation, so a ride's middle frames lay nothing out.
 */
public final class AssistantRideAdapter {

    /** What the bar and the window say. */
    public interface Bar {
        /** The AI page is in front on a row-form bar (false: a rail, another page). */
        boolean standsOnRowBar();
        boolean crossing();
        /** The bar's edge carries the page: over the keyboard, or on the bar's way to another height. */
        boolean ridingKeyboard();
        int rideFloorPx();
        float drawnOutlineTopAbovePx();
        /** The page's wall inset at its own rest. */
        int restWallInsetPx();
        /** The wall exists and no crossing runs: a room may be written. */
        boolean canWriteRoom();
    }

    /** The wall's room for the page and the page's cut. */
    public interface Seat {
        /** The page exists; false before the wall has built it. */
        boolean present();
        /** The inset the page is laid out at ({@code PageKeyboardRide.NOT_LAID_OUT} before its first layout). */
        int laidOutInsetPx();
        /** Writes the room; the wall compares and lays out only on a change. */
        void setRoomPx(int px);
        boolean inLayout();
        void post(@NonNull Runnable work);
        void setCutPx(int px);
        /** Calls {@code relaid} after each of the page's layouts (once registered, however often asked). */
        void watchLayout(@NonNull Runnable relaid);
    }

    private final AssistantPageRide ride = new AssistantPageRide();
    private final Bar bar;
    private final Seat seat;
    private final Runnable relaid = this::apply;
    private final Runnable roomWrite = this::writeRoom;

    public AssistantRideAdapter(@NonNull Bar bar, @NonNull Seat seat) {
        this.bar = bar;
        this.seat = seat;
    }

    /** The page's wall inset: its rest, or while the bar rides the keyboard the ride's laid-out room. */
    public int wallInsetPx(int restInsetPx) {
        boolean stands = bar.standsOnRowBar();
        return ride.wallInsetPx(restInsetPx, stands, stands ? bar.rideFloorPx() : 0);
    }

    /** Reads the bar again: writes the room on a ride's start or landing, cuts the page to the bar's top. */
    public void apply() {
        if (!seat.present()) return;
        seat.watchLayout(relaid);
        boolean stands = bar.standsOnRowBar();
        boolean crossing = bar.crossing();
        boolean rides = stands && !crossing;
        ride.step(stands, crossing, rides && bar.ridingKeyboard(), seat.laidOutInsetPx(),
            stands ? bar.drawnOutlineTopAbovePx() : Float.NaN);
        if (ride.writeRoom()) {
            // Never a layout asked for from inside one (a landing's listener runs in its pass).
            if (seat.inLayout()) seat.post(roomWrite);
            else writeRoom();
        }
        seat.setCutPx(ride.cutPx());
    }

    private void writeRoom() {
        if (!bar.canWriteRoom()) return;
        seat.setRoomPx(wallInsetPx(bar.restWallInsetPx()));
    }
}
