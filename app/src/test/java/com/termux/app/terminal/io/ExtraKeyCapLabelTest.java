package com.termux.app.terminal.io;

import android.app.Application;
import android.os.Build;

import com.termux.shared.termux.extrakeys.ExtraKeyButton;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;
import com.termux.shared.termux.extrakeys.ExtraKeysInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ExtraKeyCapLabelTest {

    /**
     * The editor and the live toolbar have to arrive at the same cap text. They did not: the editor
     * fell back to the raw key name, so a cap that the row draws as {@code ⌨} read {@code KEYBOARD},
     * clipped over two lines inside a 56dp cap.
     */
    @Test
    public void theCapLabelResolvesThroughTheSameMapTheLiveRowUses() {
        ExtraKeysConstants.ExtraKeyDisplayMap map =
            ExtraKeysInfo.getCharDisplayMapForStyle("default");

        String keyboard = com.termux.shared.termux.extrakeys.ExtraKeyIcons.string(
            com.termux.shared.termux.extrakeys.ExtraKeyIcons.KEYBOARD);
        // The Roundline keyboard icon, a registered code point.
        assertEquals(keyboard, ExtraKeyButton.resolveDisplay("KEYBOARD", null, map));
        assertEquals(com.termux.shared.termux.extrakeys.ExtraKeyIcons.string(
            com.termux.shared.termux.extrakeys.ExtraKeyIcons.ARROW_LEFT),
            ExtraKeyButton.resolveDisplay("LEFT", null, map));
        // An explicit display always wins, exactly as in the live row.
        assertEquals("exit", ExtraKeyButton.resolveDisplay("KEYBOARD", "exit", map));
        // Macros resolve token by token and stay joined by spaces.
        assertEquals("CTRL " + keyboard, ExtraKeyButton.resolveDisplay("CTRL KEYBOARD", null, map));
        // Nothing in the map: the spec itself, which is what the edit panel is for.
        assertEquals("tool:workspace.picker",
            ExtraKeyButton.resolveDisplay("tool:workspace.picker", null, map));
    }
}
