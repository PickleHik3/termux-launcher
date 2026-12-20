package com.termux.app.terminal.extrakeys;

import static org.junit.Assert.assertEquals;

import com.termux.app.page.PageKind;
import com.termux.shared.termux.extrakeys.SpecialButton;

import org.junit.Test;

public class DockKeyTargetTest {

    private final ExtraKeyModifiers modifiers = new ExtraKeyModifiers();
    private final DockKeyTarget target = new DockKeyTarget();

    private ExtraKeyModifiers.State ctrl() {
        return modifiers.state(SpecialButton.CTRL);
    }

    @Test public void anArmedCtrlIsDroppedWhenTheKeysGoToAnotherPlace() {
        target.sync(PageKind.TERMINAL, false, modifiers);
        modifiers.tap(SpecialButton.CTRL);

        target.sync(PageKind.ASSISTANT, false, modifiers);

        assertEquals(ExtraKeyModifiers.State.OFF, ctrl());
    }

    @Test public void anArmedCtrlStaysWhileTheKeysStayWhereTheyAre() {
        target.sync(PageKind.TERMINAL, false, modifiers);
        modifiers.tap(SpecialButton.CTRL);

        target.sync(PageKind.TERMINAL, false, modifiers);
        target.sync(null, false, modifiers);

        assertEquals(ExtraKeyModifiers.State.ARMED, ctrl());
    }

    @Test public void aHomeTerminalTakingTheFocusTakesTheKeys() {
        target.sync(PageKind.HOME, false, modifiers);
        modifiers.tap(SpecialButton.CTRL);

        target.sync(PageKind.HOME, true, modifiers);

        assertEquals(ExtraKeyModifiers.State.OFF, ctrl());
    }

    @Test public void aLinuxPageTypesIntoTheTerminalsKeys() {
        target.sync(PageKind.TERMINAL, false, modifiers);
        modifiers.tap(SpecialButton.CTRL);

        target.sync(PageKind.LINUX, false, modifiers);

        assertEquals(ExtraKeyModifiers.State.ARMED, ctrl());
    }
}
