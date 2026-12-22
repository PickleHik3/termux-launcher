package com.termux.app.setup;

import static com.termux.app.setup.PermissionRows.Id.*;
import static org.junit.Assert.assertEquals;

import com.termux.app.wall.UseAs;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class PermissionRowsTest {

    @Test
    public void theLastPageAsksOnlyForWhatWasChosen() {
        assertEquals("nothing chosen, terminal only", Collections.emptyList(),
            PermissionRows.chosen(UseAs.TERMINAL, false, false, false, false));
        assertEquals(Collections.singletonList(HOME_APP),
            PermissionRows.chosen(UseAs.TERMINAL_HOME, false, false, false, false));
        assertEquals(Arrays.asList(HOME_APP, WALLPAPER, NOTIFICATIONS, MICROPHONE, ACCESSIBILITY),
            PermissionRows.chosen(UseAs.HOME, true, true, true, true));
        assertEquals("there is no Home to double tap", Arrays.asList(NOTIFICATIONS, MICROPHONE),
            PermissionRows.chosen(UseAs.TERMINAL, false, true, true, true));
    }

    @Test
    public void everyOtherAccessStandsOnceBesideWhatItServes() {
        assertEquals(Arrays.asList(NOTIFICATION_ACCESS, LOCATION), PermissionRows.home(UseAs.HOME, true));
        assertEquals(Arrays.asList(FILES, PRIVILEGED), PermissionRows.terminal(UseAs.HOME, true));
        assertEquals(Collections.emptyList(), PermissionRows.home(UseAs.TERMINAL, true));
        assertEquals("the top bar still shows the weather", Arrays.asList(FILES, LOCATION, PRIVILEGED),
            PermissionRows.terminal(UseAs.TERMINAL, true));
        assertEquals(Arrays.asList(FILES, PRIVILEGED), PermissionRows.terminal(UseAs.TERMINAL, false));
    }
}
