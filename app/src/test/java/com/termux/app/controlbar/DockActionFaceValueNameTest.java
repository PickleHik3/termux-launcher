package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import androidx.test.core.app.ApplicationProvider;

import com.termux.R;
import com.termux.app.controlbar.dock.DockCatalogue;
import com.termux.app.terminal.inappkeyboard.LauncherKeyboardLayouts;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** How a Dock button names the value it carries. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DockActionFaceValueNameTest {

    /**
     * Switch keyboard layout's one choice read "Launcher layout (layout.xml, else QWERTY)", a file
     * name in user copy that touched its chip's outline (pong 2026-12-11): the Dock says the short name.
     */
    @Test public void theLaunchersOwnLayoutIsNamedShort() {
        Context context = ApplicationProvider.getApplicationContext();
        DockCatalogue.Button layout = DockCatalogue.ofAction("keyboard.select_layout");
        assertEquals(context.getString(R.string.settings_keyboard_layout_main_short),
            DockActionFace.valueName(context, layout, LauncherKeyboardLayouts.LAYOUT_MAIN));
        assertEquals("another layout keeps its own name",
            LauncherKeyboardLayouts.labelFor(context.getResources(), "qwerty"),
            DockActionFace.valueName(context, layout, "qwerty"));
    }
}
