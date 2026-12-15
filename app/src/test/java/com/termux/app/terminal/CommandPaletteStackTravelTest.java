package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Night 2026-12-04 (L555): only keys riding the stack take its keyboard travel off. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class CommandPaletteStackTravelTest {

    @Test
    public void aFloatingKeyboardOutsideTheStackIsReadWhereItIsDrawn() {
        FrameLayout stack = new FrameLayout(RuntimeEnvironment.getApplication());
        View docked = new View(RuntimeEnvironment.getApplication());
        stack.addView(docked);
        FrameLayout other = new FrameLayout(RuntimeEnvironment.getApplication());
        View floating = new View(RuntimeEnvironment.getApplication());
        other.addView(floating);
        assertTrue(TerminalCommandPaletteController.isInside(docked, stack));
        assertFalse(TerminalCommandPaletteController.isInside(floating, stack));
        float drawn = 1700f;
        // The docked reveal lands at its settled top; the floating one keeps its measured top.
        assertEquals(1400f, CommandPaletteBarRoom.settledTopPx(drawn, 300f, true), 0f);
        float floatingTop = TerminalCommandPaletteController.isInside(floating, stack)
            ? CommandPaletteBarRoom.settledTopPx(drawn, 300f, true) : drawn;
        assertEquals(1700f, floatingTop, 0f);
    }
}
