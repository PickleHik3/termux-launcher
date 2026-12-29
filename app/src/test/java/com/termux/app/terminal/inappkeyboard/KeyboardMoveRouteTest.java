package com.termux.app.terminal.inappkeyboard;

import static org.junit.Assert.assertEquals;

import com.termux.app.terminal.inappkeyboard.KeyboardMoveRoute.Way;
import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.HideReason;
import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.ShowReason;

import org.junit.Test;

import java.util.EnumMap;
import java.util.Map;

/** Every way of showing or hiding the launcher keyboard, and whether it runs as the one move (#490). */
public class KeyboardMoveRouteTest {

    @Test
    public void everyShowReasonHasItsWay() {
        Map<ShowReason, Way> table = new EnumMap<>(ShowReason.class);
        table.put(ShowReason.FIRST_ENABLE, Way.INSTANT);
        table.put(ShowReason.TERMINAL_TAP, Way.MOVE);
        table.put(ShowReason.KEYBOARD_ACTION, Way.MOVE);
        table.put(ShowReason.HEIGHT_ADJUSTMENT, Way.INSTANT);
        table.put(ShowReason.TOOL, Way.MOVE);
        table.put(ShowReason.FOCUS, Way.MOVE);
        table.put(ShowReason.TEXT_ENTRY, Way.MOVE);
        table.put(ShowReason.DRAWER_SEARCH, Way.MOVE);
        table.put(ShowReason.RETURN, Way.MOVE);
        assertEquals("a new reason needs a row here", ShowReason.values().length, table.size());
        for (ShowReason reason : ShowReason.values()) {
            assertEquals(reason.name(), table.get(reason), KeyboardMoveRoute.show(reason, false, false));
            assertEquals(Way.INSTANT, KeyboardMoveRoute.show(reason, true, false));
            assertEquals(Way.INSTANT, KeyboardMoveRoute.show(reason, false, true));
        }
    }

    @Test
    public void everyHideReasonHasItsWay() {
        Map<HideReason, Way> table = new EnumMap<>(HideReason.class);
        table.put(HideReason.KEYBOARD_ACTION, Way.MOVE);
        table.put(HideReason.USER_EVENT, Way.MOVE);
        table.put(HideReason.PREFERENCE_DISABLED, Way.INSTANT);
        table.put(HideReason.DESTROYED, Way.INSTANT);
        table.put(HideReason.WALL_PAGE, Way.INSTANT);
        table.put(HideReason.TOOL, Way.MOVE);
        table.put(HideReason.FOCUS, Way.MOVE);
        table.put(HideReason.HARDWARE_KEYBOARD, Way.INSTANT);
        table.put(HideReason.DRAWER_SEARCH, Way.INSTANT);
        table.put(HideReason.PARKED, Way.MOVE);
        assertEquals("a new reason needs a row here", HideReason.values().length, table.size());
        for (HideReason reason : HideReason.values()) {
            assertEquals(reason.name(), table.get(reason), KeyboardMoveRoute.hide(reason, false, false));
            assertEquals(Way.INSTANT, KeyboardMoveRoute.hide(reason, true, false));
            assertEquals(Way.INSTANT, KeyboardMoveRoute.hide(reason, false, true));
        }
    }
}
