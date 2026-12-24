package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;

import com.termux.app.page.PageKind;
import com.termux.app.page.Rest;
import com.termux.app.place.PlaceKeyboard;

import org.junit.Test;

public class AssistantRestTest {

    @Test
    public void everyInputCombinationMatchesToday() {
        for (int bits = 0; bits < 8; bits++) {
            boolean remembered = (bits & 1) != 0;
            boolean alwaysOn = (bits & 2) != 0;
            boolean inApp = (bits & 4) != 0;
            Rest rest = AssistantRest.of(new Rest.Inputs.Builder().keyboardRemembered(remembered)
                .homeAlwaysOn(alwaysOn).inAppKeyboard(inApp).build());
            String at = "bits=" + bits;
            boolean today =
                PlaceKeyboard.keyboardOnEnter(PageKind.ASSISTANT, remembered, alwaysOn);
            assertEquals(at, today, rest.keyboardUp);
            assertEquals(at, !inApp, rest.systemIme);
            assertEquals(at, PageKind.ASSISTANT, rest.keys);
            assertEquals(at, PageKind.TERMINAL, rest.look);
        }
    }

}
