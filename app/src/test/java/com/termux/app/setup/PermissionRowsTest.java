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
            PermissionRows.chosen(UseAs.TERMINAL, false, false, false));
        assertEquals(Collections.emptyList(), PermissionRows.chosen(UseAs.TERMINAL_HOME, false, false, false));
        assertEquals(Arrays.asList(WALLPAPER, NOTIFICATIONS, ACCESSIBILITY),
            PermissionRows.chosen(UseAs.HOME, true, true, true));
        assertEquals("there is no Home to double tap", Collections.singletonList(NOTIFICATIONS),
            PermissionRows.chosen(UseAs.TERMINAL, false, true, true));
    }

    @Test
    public void notificationDotsAndTheWeatherAreOnlyForAHome() {
        assertEquals(Arrays.asList(NOTIFICATION_ACCESS, LOCATION), PermissionRows.home(UseAs.HOME, true));
        assertEquals(Collections.singletonList(NOTIFICATION_ACCESS), PermissionRows.home(UseAs.HOME, false));
        assertEquals(Collections.emptyList(), PermissionRows.home(UseAs.TERMINAL, true));
    }
}
