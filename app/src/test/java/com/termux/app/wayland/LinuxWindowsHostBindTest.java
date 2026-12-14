package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.content.Context;

import org.junit.Test;

public class LinuxWindowsHostBindTest {

    /** The host follows the launcher's scheduling group (big cores while in front). */
    @Test
    public void theActivityBindsTheHostAsImportant() {
        assertNotEquals(0, LinuxWindowsController.HOST_BIND_FLAGS & Context.BIND_IMPORTANT);
    }

    /** The runner starts the host; the activity's binding never creates one. */
    @Test
    public void theActivityBindingNeverCreatesTheHost() {
        assertEquals(0, LinuxWindowsController.HOST_BIND_FLAGS & Context.BIND_AUTO_CREATE);
    }
}
