package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.terminal.TerminalFocus.Cause;
import com.termux.app.terminal.TerminalFocus.Change;
import com.termux.app.terminal.TerminalFocus.Keyboard;
import com.termux.app.terminal.TerminalFocus.Target;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class TerminalFocusTest {

    private static final Target PANE_1 = Target.hosted(HostedOwner.workspacePane(1));
    private static final Target WIDGET_1 = Target.hosted(HostedOwner.terminalWidget(-1));

    private final TerminalFocus focus = new TerminalFocus();
    private final List<Change> heard = new ArrayList<>();

    private void listen() { focus.addListener(heard::add); }

    @Test public void nothingHasFocusAtFirst() {
        assertNull(focus.focused());
    }

    @Test public void aWorkspacePaneAndAWidgetOfTheSameNumberAreTwoTargets() {
        assertNotEquals(Target.hosted(HostedOwner.workspacePane(1)),
            Target.hosted(HostedOwner.terminalWidget(1)));
        assertEquals(PANE_1, Target.hosted(HostedOwner.workspacePane(1)));
    }

    @Test public void aFreeFloatIsKnownByItsTokenAlone() {
        Object a = new Object();
        Object b = new Object();
        assertEquals(Target.freeFloat(a), Target.freeFloat(a));
        assertNotEquals(Target.freeFloat(a), Target.freeFloat(b));
        assertNotEquals(Target.freeFloat(a), PANE_1);
    }

    @Test public void focusingMovesTheRecordAndSaysWhyOnce() {
        listen();
        assertTrue(focus.focus(PANE_1, Cause.TAP));
        assertEquals(PANE_1, focus.focused());
        assertEquals(1, heard.size());
        assertNull(heard.get(0).before);
        assertEquals(PANE_1, heard.get(0).after);
        assertSame(Cause.TAP, heard.get(0).cause);
        assertFalse(heard.get(0).isRelease());
    }

    @Test public void askingForWhatItHasSaysNothing() {
        focus.focus(PANE_1, Cause.TAP);
        listen();
        assertFalse(focus.focus(PANE_1, Cause.WORKSPACE));
        assertTrue(heard.isEmpty());
    }

    @Test public void focusMovesFromOneTerminalToAnotherInOneChange() {
        focus.focus(PANE_1, Cause.WORKSPACE);
        listen();
        focus.focus(WIDGET_1, Cause.TAP);
        assertEquals(1, heard.size());
        assertEquals(PANE_1, heard.get(0).before);
        assertEquals(WIDGET_1, heard.get(0).after);
    }

    @Test public void releasingWithNoFocusSaysNothing() {
        listen();
        assertFalse(focus.release(Cause.HOME_LEFT));
        assertTrue(heard.isEmpty());
    }

    @Test public void releasingClearsTheRecordAndCarriesItsCause() {
        focus.focus(WIDGET_1, Cause.TAP);
        listen();
        assertTrue(focus.release(Cause.TAPPED_BESIDE));
        assertNull(focus.focused());
        assertEquals(1, heard.size());
        assertTrue(heard.get(0).isRelease());
        assertEquals(WIDGET_1, heard.get(0).before);
        assertSame(Cause.TAPPED_BESIDE, heard.get(0).cause);
    }

    @Test public void theRecordIsSetBeforeAnyoneHearsIt() {
        Target[] seen = new Target[1];
        focus.addListener(change -> seen[0] = focus.focused());
        focus.focus(PANE_1, Cause.TAP);
        assertEquals(PANE_1, seen[0]);
    }

    @Test public void listenersHearInTheOrderTheyJoined() {
        List<String> order = new ArrayList<>();
        focus.addListener(c -> order.add("first"));
        focus.addListener(c -> order.add("second"));
        focus.focus(PANE_1, Cause.TAP);
        assertEquals(List.of("first", "second"), order);
    }

    @Test public void aListenerThatLeftHearsNoMore() {
        TerminalFocus.Listener listener = heard::add;
        focus.addListener(listener);
        focus.removeListener(listener);
        focus.focus(PANE_1, Cause.TAP);
        assertTrue(heard.isEmpty());
    }

    /** The keyboard rule each release callback used to carry, as one table. */
    @Test public void everyCauseSaysWhatTheKeyboardDoes() {
        Object[][] table = {
            {Cause.TAPPED_BESIDE, Keyboard.LOWERS, true},
            {Cause.HOME_LEFT, Keyboard.LOWERS, true},
            {Cause.HOME_EDIT, Keyboard.LOWERS, true},
            {Cause.MINIMISED, Keyboard.LOWERS, true},
            {Cause.LEFT_SLOT, Keyboard.LOWERS, true},
            {Cause.WORKSPACE_RELEASED, Keyboard.LOWERS, true},
            {Cause.PAGE_TURNED, Keyboard.RIDES_WITH_PAGE, true},
            {Cause.WORKSPACE_HANDOVER, Keyboard.STAYS, true},
            {Cause.CLOSED, Keyboard.STAYS, true},
            {Cause.WINDOW_TAKEN, Keyboard.STAYS, false},
            {Cause.DOCKED, Keyboard.STAYS, false},
        };
        for (Object[] row : table) {
            Cause cause = (Cause) row[0];
            assertEquals(cause.name(), row[1], cause.keyboard());
            assertEquals(cause.name(), row[2], cause.tellsHost());
        }
    }

    @Test public void aCauseThatTakesFocusNeverTouchesTheKeyboard() {
        for (Cause cause : new Cause[] {Cause.TAP, Cause.OPENED, Cause.PAGE_RETURNED,
            Cause.WORKSPACE, Cause.HEIR}) {
            assertEquals(cause.name(), Keyboard.STAYS, cause.keyboard());
            assertFalse(cause.name(), cause.tellsHost());
        }
    }
}
