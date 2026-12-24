package com.termux.app.x11;

import static org.junit.Assert.assertEquals;

import com.termux.app.page.PageKind;
import com.termux.app.page.Rest;
import com.termux.app.place.PlaceKeyboard;

import org.junit.Test;

public class DisplayRestTest {

    @Test
    public void everyInputCombinationMatchesToday() {
        for (int bits = 0; bits < 32; bits++) {
            boolean remembered = (bits & 1) != 0;
            boolean inApp = (bits & 2) != 0;
            boolean android = (bits & 4) != 0;
            boolean running = (bits & 8) != 0;
            boolean mouse = (bits & 16) != 0;
            Rest.Inputs in = new Rest.Inputs.Builder().keyboardRemembered(remembered)
                .inAppKeyboard(inApp)
                .androidKeyboard(android).displayRunning(running).mouseMode(mouse).build();
            Rest rest = DisplayRest.of(in);
            String at = in.toString();
            boolean systemIme = DisplayKeyboardRoute.decide(android, true, running, inApp)
                == DisplayKeyboardRoute.Target.SYSTEM_IME;
            assertEquals(at, systemIme, rest.systemIme);
            boolean today = PlaceKeyboard.keyboardOnEnter(PageKind.DISPLAY, remembered, false)
                && !(systemIme && !(mouse && running && inApp));
            assertEquals(at, today, rest.keyboardUp);
            assertEquals(at, PageKind.DISPLAY, rest.keys);
            assertEquals(at, PageKind.TERMINAL, rest.look);
        }
    }

}
