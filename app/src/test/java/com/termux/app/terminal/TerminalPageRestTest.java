package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;

import com.termux.app.page.PageKind;
import com.termux.app.page.Rest;
import com.termux.app.place.PlaceKeyboard;

import org.junit.Test;

public class TerminalPageRestTest {

    @Test
    public void everyInputCombinationMatchesToday() {
        for (int bits = 0; bits < 8; bits++) {
            boolean remembered = (bits & 1) != 0;
            boolean alwaysOn = (bits & 2) != 0;
            boolean inApp = (bits & 4) != 0;
            Rest.Inputs in = new Rest.Inputs.Builder().keyboardRemembered(remembered)
                .homeAlwaysOn(alwaysOn).inAppKeyboard(inApp).build();
            Rest rest = TerminalRest.of(in);
            String at = in.toString();
            assertEquals(at, PlaceKeyboard.keyboardOnEnter(
                PageKind.TERMINAL, remembered, alwaysOn), rest.keyboardUp);
            assertEquals(at, PageKind.TERMINAL, rest.keys);
            assertEquals(at, !inApp, rest.systemIme);
            assertEquals(at, PageKind.TERMINAL, rest.look);
        }
    }
}
