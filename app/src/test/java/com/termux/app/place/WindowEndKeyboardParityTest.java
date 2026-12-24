package com.termux.app.place;

import static org.junit.Assert.assertEquals;

import com.termux.app.assistant.AssistantRest;
import com.termux.app.page.PageKind;
import com.termux.app.page.Rest;
import com.termux.app.place.ChromeShape.Box;
import com.termux.app.terminal.TerminalRest;
import com.termux.app.wall.PageRef;
import com.termux.app.x11.DisplayRest;

import org.junit.Test;

import java.util.Arrays;

/**
 * A crossing from Home to a window page ends where its landing puts the keyboard (one owner per
 * two-phase number): the travel's reveal ({@link PlaceChromeTravel}) and the window end
 * ({@link PlaceKeyboard#windowEndKeyboard}) both end on the arriving page's rest, which is what the
 * landing applies ({@link RestAnswers#keyboardOnEnter}). Pong, 12-06: Home to the Assistant rode
 * the Terminal's keyboard in, and the landing, reading the Assistant's, never raised it.
 */
public class WindowEndKeyboardParityTest {

    private static final int WIDTH = 1080;

    private static Rest restOf(PageKind kind, Rest.Inputs in) {
        switch (kind) {
            case TERMINAL: return TerminalRest.of(in);
            case DISPLAY: return DisplayRest.of(in);
            case LINUX: return TerminalRest.of(in);
            default: return AssistantRest.of(in);
        }
    }

    /** What the landing applies on {@code kind} (TermuxActivity#applyPlaceKeyboard's want). */
    private static boolean landing(PageKind kind, Rest.Inputs in) {
        return RestAnswers.keyboardOnEnter(kind, in, restOf(kind, in));
    }

    private static boolean bit(int bits, int i) {
        return (bits & (1 << i)) != 0;
    }

    @Test
    public void theCrossingFromHomeEndsWhereTheLandingPutsTheKeyboard() {
        PageKind[] windows = {PageKind.TERMINAL, PageKind.ASSISTANT, PageKind.DISPLAY,
            PageKind.LINUX};
        for (PageKind kind : windows) {
            // Facts: the Terminal's memory (its parked cards), the arriving page's memory, minimal
            // mode, the overview, the launcher's keyboard on, Home's always on, Home's keyboard up.
            for (int bits = 0; bits < 1 << 7; bits++) {
                boolean terminalRemembered = bit(bits, 0);
                boolean homeUp = bit(bits, 6);
                Rest.Inputs common = new Rest.Inputs.Builder().minimal(bit(bits, 2))
                    .overviewPreviewing(bit(bits, 3)).inAppKeyboard(bit(bits, 4))
                    .homeAlwaysOn(bit(bits, 5)).keyboardRemembered(terminalRemembered).build();
                Rest.Inputs arriving = new Rest.Inputs.Builder().minimal(bit(bits, 2))
                    .overviewPreviewing(bit(bits, 3)).inAppKeyboard(bit(bits, 4))
                    .homeAlwaysOn(bit(bits, 5))
                    .keyboardRemembered(kind == PageKind.TERMINAL ? terminalRemembered
                        : bit(bits, 1)).build();
                boolean lands = landing(kind, arriving);
                String what = kind + " bits=" + Integer.toBinaryString(bits);

                // The travel: Home in front answers from its live keyboard, the arriving page from
                // its rest.
                PlaceChromeTravel.States states = place -> new PlaceChromeTravel.Rest(
                    place == PageKind.HOME ? homeUp : lands, false);
                PlaceChromeTravel.Frame end = PlaceChromeTravel.at(
                    Arrays.asList(PageKind.HOME, kind), PageKind.HOME, -WIDTH, WIDTH, states);
                assertEquals(what + " travel's end reveal", lands ? 1f : 0f, end.keyboardReveal,
                    0f);

                // The window end as the renderer reads it: the Terminal's own rest, with the
                // arriving page's keyboard where it differs.
                boolean rest = landing(PageKind.TERMINAL, common);
                int page = PlaceKeyboard.windowEndKeyboard(true, false, rest,
                    end.keyboardReveal > 0f);
                boolean windowUp = page == PlaceKeyboard.PAGE_REST ? rest
                    : page == PlaceKeyboard.PAGE_UP;
                assertEquals(what + " window end's keyboard", lands, windowUp);
                // So the keyboard rides in only where the landing raises it, and out only where
                // it puts it down.
                assertEquals(what + " ride", homeUp != lands, KeyboardRide.rides(homeUp, windowUp));
            }
        }
    }

    @Test
    public void everyOtherCrossingReadsItsCards() {
        for (int bits = 0; bits < 1 << 2; bits++) {
            assertEquals(PlaceKeyboard.PAGE_REST,
                PlaceKeyboard.windowEndKeyboard(false, true, bit(bits, 0), bit(bits, 1)));
            assertEquals(PlaceKeyboard.PAGE_REST,
                PlaceKeyboard.windowEndKeyboard(false, false, bit(bits, 0), bit(bits, 1)));
            assertEquals(PlaceKeyboard.PAGE_REST,
                PlaceKeyboard.windowEndKeyboard(true, true, bit(bits, 0), bit(bits, 1)));
        }
    }
}
