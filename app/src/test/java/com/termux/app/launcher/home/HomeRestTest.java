package com.termux.app.launcher.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.page.PageKind;
import com.termux.app.page.Rest;
import com.termux.app.place.PlaceKeyboard;

import org.junit.Test;

public class HomeRestTest {

    private static Rest.Inputs inputs(int bits) {
        return new Rest.Inputs.Builder()
            .keyboardRemembered((bits & 1) != 0)
            .homeAlwaysOn((bits & 2) != 0)
            .inAppKeyboard((bits & 4) != 0)
            .floatFocused((bits & 8) != 0)
            .build();
    }

    @Test
    public void everyInputCombinationMatchesToday() {
        for (int bits = 0; bits < 16; bits++) {
            Rest.Inputs in = inputs(bits);
            Rest rest = HomeRest.of(in);
            String at = in.toString();
            boolean today = PlaceKeyboard.keyboardOnEnter(PageKind.HOME, in.keyboardRemembered,
                in.homeAlwaysOn);
            assertEquals(at, today, rest.keyboardUp);
            assertEquals(at, in.floatFocused ? PageKind.TERMINAL : PageKind.HOME, rest.keys);
            assertTrue(at, rest.systemIme);
            assertEquals(at, PageKind.HOME, rest.look);
        }
    }

    @Test
    public void alwaysOnRaisesTheKeyboardWithAFloatFocusedOrNot() {
        for (boolean focused : new boolean[] {false, true}) {
            Rest on = HomeRest.of(new Rest.Inputs.Builder().homeAlwaysOn(true)
                .floatFocused(focused).build());
            Rest off = HomeRest.of(new Rest.Inputs.Builder().homeAlwaysOn(false)
                .floatFocused(focused).build());
            assertTrue(on.keyboardUp);
            assertFalse(off.keyboardUp);
            assertEquals(focused ? PageKind.TERMINAL : PageKind.HOME, on.keys);
        }
    }

}
