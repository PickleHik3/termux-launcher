package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;

import com.termux.app.page.PageKind;
import com.termux.app.page.Rest;
import com.termux.app.place.PlaceKeyboard;

import org.junit.Test;

public class TerminalPageRestTest {

    @Test
    public void everyInputCombinationMatchesToday() {
        for (int bits = 0; bits < 32; bits++) {
            boolean remembered = (bits & 1) != 0;
            boolean minimal = (bits & 2) != 0;
            boolean alwaysOn = (bits & 4) != 0;
            boolean previewing = (bits & 8) != 0;
            boolean inApp = (bits & 16) != 0;
            Rest.Inputs in = new Rest.Inputs.Builder().keyboardRemembered(remembered)
                .minimal(minimal).homeAlwaysOn(alwaysOn).overviewPreviewing(previewing)
                .inAppKeyboard(inApp).build();
            Rest rest = TerminalRest.of(in);
            String at = in.toString();
            assertEquals(at, !previewing && PlaceKeyboard.keyboardOnEnter(
                PageKind.TERMINAL, remembered, minimal, alwaysOn), rest.keyboardUp);
            assertEquals(at, PageKind.TERMINAL, rest.keys);
            assertEquals(at, !inApp, rest.systemIme);
            assertEquals(at, PageKind.TERMINAL, rest.look);
        }
    }
}
