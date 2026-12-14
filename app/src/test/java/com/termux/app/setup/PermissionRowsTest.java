package com.termux.app.setup;

import static com.termux.app.setup.PermissionRows.Id.FILES;
import static com.termux.app.setup.PermissionRows.Id.HOME_APP;
import static com.termux.app.setup.PermissionRows.Id.LOCATION;
import static com.termux.app.setup.PermissionRows.Id.MICROPHONE;
import static com.termux.app.setup.PermissionRows.Id.NOTIFICATIONS;
import static com.termux.app.setup.PermissionRows.Id.NOTIFICATION_ACCESS;
import static com.termux.app.setup.PermissionRows.Id.PRIVILEGED;
import static org.junit.Assert.assertEquals;

import com.termux.app.wall.UseAs;

import org.junit.Test;

import java.util.Arrays;

public class PermissionRowsTest {

    @Test
    public void homeScreenWithEverythingShowsAllRowsInOrder() {
        assertEquals(Arrays.asList(FILES, NOTIFICATIONS, NOTIFICATION_ACCESS, LOCATION, PRIVILEGED,
            HOME_APP, MICROPHONE), PermissionRows.rows(UseAs.HOME, true, true));
    }

    @Test
    public void terminalHomeScreenShowsTheSameRowsAsHomeScreen() {
        assertEquals(PermissionRows.rows(UseAs.HOME, true, true),
            PermissionRows.rows(UseAs.TERMINAL_HOME, true, true));
        assertEquals(PermissionRows.rows(UseAs.HOME, false, false),
            PermissionRows.rows(UseAs.TERMINAL_HOME, false, false));
    }

    @Test
    public void terminalOnlyDropsNotificationAccessAndHomeApp() {
        assertEquals(Arrays.asList(FILES, NOTIFICATIONS, LOCATION, PRIVILEGED),
            PermissionRows.rows(UseAs.TERMINAL, true, false));
    }

    @Test
    public void noWeatherDropsLocation() {
        assertEquals(Arrays.asList(FILES, NOTIFICATIONS, NOTIFICATION_ACCESS, PRIVILEGED, HOME_APP),
            PermissionRows.rows(UseAs.HOME, false, false));
    }

    @Test
    public void voiceDictateAddsMicrophoneLast() {
        assertEquals(Arrays.asList(FILES, NOTIFICATIONS, PRIVILEGED, MICROPHONE),
            PermissionRows.rows(UseAs.TERMINAL, false, true));
    }
}
