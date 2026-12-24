package com.termux.app.place;

import androidx.annotation.NonNull;

import com.termux.app.page.PageKind;
import com.termux.app.place.PlaceLayout.Edge;
import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.app.place.PlaceLayout.KeyboardMode;
import com.termux.app.place.PlaceLayout.RowPlacement;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Real screens the geometry policies are run through, so a number two phases work out (one predicts
 * or pre-sizes it, a later one settles it) is checked on every one of them.
 *
 * <p>Each fixture builds both sides the way the activity builds them: {@link Fixture#pass} fills a
 * {@link KeyboardRoom.Input} as {@code applyKeyboardGeometry} does for the page on screen, and
 * {@link Fixture#rest} a {@link KeyboardRoom.RestInput} as {@code travelRestInput} does for a page a
 * crossing reads.
 */
public final class LayoutFixtures {

    private LayoutFixtures() {}

    /** Pong's density, 420 dpi. */
    public static final float DENSITY = 2.625f;
    /** Pong's in-app keyboard, as the pass measures it. */
    public static final int KEYBOARD_PX = 670;

    /** Home: its pinned apps alone along the bottom, no status bar of its own. */
    public static final PlaceLayout HOME = layout(KeyboardMode.RESIZE, KeyboardForm.DOCKED);

    private static PlaceLayout layout(@NonNull KeyboardMode mode, @NonNull KeyboardForm form) {
        return new PlaceLayout(Edge.TOP, RowPlacement.BOTTOM, false, Edge.BOTTOM, mode, form, 4, 5);
    }

    /** One real layout and the screen it stands on. */
    public static final class Fixture {
        @NonNull public final String name;
        public final int widthPx;
        public final int heightPx;
        /** The window's layout. */
        @NonNull public final PlaceLayout window;
        /** Home's layout. */
        @NonNull public final PlaceLayout home = HOME;

        Fixture(@NonNull String name, int widthPx, int heightPx, @NonNull PlaceLayout window) {
            this.name = name;
            this.widthPx = widthPx;
            this.heightPx = heightPx;
            this.window = window;
        }

        /** The keyboard's height as its container lays it out: 0 for one in its own frame. */
        public int keyboardLaidOutPx() {
            return window.keyboardForm == KeyboardForm.FLOATING ? 0 : KEYBOARD_PX;
        }

        private boolean overlays(@NonNull PageKind page) {
            return KeyboardOverlayPolicy.overlays(page, page == PageKind.HOME ? home : window);
        }

        /** The geometry pass on {@code page}, on screen with its keyboard up or down. */
        @NonNull
        public KeyboardRoom.Input pass(@NonNull PageKind page, boolean keyboardUp, boolean floating) {
            KeyboardRoom.Input in =
                new KeyboardRoom.Input(KeyboardRoom.edgeGapPx(floating, DENSITY), page);
            in.keyboardShown = keyboardUp;
            in.keyboardHeightPx = keyboardUp ? keyboardLaidOutPx() : 0;
            in.keyboardOverlays = overlays(page);
            in.overHome = page == PageKind.HOME;
            return in;
        }

        /** {@link #pass} laid out. */
        @NonNull
        public KeyboardRoom.Result settle(@NonNull PageKind page, boolean keyboardUp,
                                          boolean floating) {
            return KeyboardRoom.layout(pass(page, keyboardUp, floating));
        }

        /** {@code page}'s rest as a crossing reads it, its keyboard up or down. */
        @NonNull
        public KeyboardRoom.RestInput rest(@NonNull PageKind page, boolean keyboardUp,
                                           boolean floating) {
            KeyboardRoom.RestInput in =
                new KeyboardRoom.RestInput(KeyboardRoom.edgeGapPx(floating, DENSITY), page);
            in.keyboardShown = keyboardUp;
            in.keyboardHeightPx = keyboardLaidOutPx();
            in.keyboardOverlays = overlays(page);
            return in;
        }

        public int restReservationPx(@NonNull PageKind page, boolean keyboardUp, boolean floating) {
            return KeyboardRoom.restReservationPx(rest(page, keyboardUp, floating));
        }

        @NonNull @Override public String toString() {
            return name;
        }
    }

    public static final Fixture PONG = new Fixture("pong", 1080, 2412,
        layout(KeyboardMode.RESIZE, KeyboardForm.DOCKED));
    /** A 1080x2400 phone whose keyboard floats over a Display page instead of resizing it. */
    public static final Fixture OVERLAY = new Fixture("overlay keyboard", 1080, 2400,
        layout(KeyboardMode.OVERLAY, KeyboardForm.DOCKED));
    /** Pong with a floating keyboard. */
    public static final Fixture FLOATING_KEYBOARD = new Fixture("floating keyboard", 1080, 2412,
        layout(KeyboardMode.RESIZE, KeyboardForm.FLOATING));

    public static final List<Fixture> ALL = Collections.unmodifiableList(Arrays.asList(
        PONG, OVERLAY, FLOATING_KEYBOARD));

    /** {@link #ALL} as JUnit's {@code Parameterized} wants them, named by {@link Fixture#name}. */
    @NonNull
    public static List<Object[]> parameters() {
        List<Object[]> out = new ArrayList<>();
        for (Fixture fixture : ALL) out.add(new Object[] {fixture});
        return out;
    }
}
