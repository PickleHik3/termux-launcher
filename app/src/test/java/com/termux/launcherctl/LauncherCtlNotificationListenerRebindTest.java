package com.termux.launcherctl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.app.Application;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.os.Build;
import android.os.Looper;
import android.provider.Settings;

import com.termux.app.launcher.notifications.LauncherNotificationAccess;
import com.termux.app.statusbar.TopPaneFeed;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * A listener the system unbinds stays off until it is asked back, so a disconnect asks for a
 * rebind; a listener being destroyed asks for nothing. One the user allowed that never connected
 * is asked for once Home has been on screen a while.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LauncherCtlNotificationListenerRebindTest {

    private final Consumer<ComponentName> original = LauncherCtlNotificationListener.sRebinder;

    private final Consumer<ComponentName> originalUnbinder = LauncherCtlNotificationListener.sUnbinder;

    @After
    public void tearDown() {
        LauncherCtlNotificationListener.sUnbinder = originalUnbinder;
        LauncherCtlNotificationListener.sRebinder = original;
        TopPaneFeed.setListenerConnected(false);
        LauncherCtlNotificationListener.forgetReconnects();
    }

    @Test
    public void aDisconnectAsksTheSystemToRebind() {
        AtomicReference<ComponentName> asked = new AtomicReference<>();
        LauncherCtlNotificationListener.sRebinder = asked::set;
        ServiceController<LauncherCtlNotificationListener> service =
            Robolectric.buildService(LauncherCtlNotificationListener.class).create();

        service.get().onListenerConnected();
        service.get().onListenerDisconnected();

        ComponentName name = asked.get();
        assertNotNull(name);
        assertEquals(LauncherCtlNotificationListener.class.getName(), name.getClassName());
    }

    @Test
    public void aDestroyedInstanceAsksForNothing() {
        AtomicReference<ComponentName> asked = new AtomicReference<>();
        LauncherCtlNotificationListener.sRebinder = asked::set;
        ServiceController<LauncherCtlNotificationListener> service =
            Robolectric.buildService(LauncherCtlNotificationListener.class).create();
        LauncherCtlNotificationListener listener = service.get();

        listener.onListenerConnected();
        service.destroy();
        listener.onListenerDisconnected();

        assertNull(asked.get());
    }

    @Test
    public void anAllowedListenerThatNeverConnectedIsLetGoOfAndAskedForAgain() {
        List<String> asked = recordAsks();
        allow(true);

        homeComesOnScreen();
        assertEquals(Arrays.asList("unbind", "rebind"), asked);

        homeComesOnScreen();
        assertEquals("not again within the minute", 2, asked.size());
    }

    @Test
    public void aListenerWithoutAccessIsNotAskedForWhateverTheSettingSays() {
        List<String> asked = recordAsks();
        Application app = RuntimeEnvironment.getApplication();
        Settings.Secure.putString(app.getContentResolver(), "enabled_notification_listeners",
            LauncherNotificationAccess.listenerComponent(app).flattenToString());
        allow(false);

        homeComesOnScreen();

        assertEquals(Collections.emptyList(), asked);
        assertFalse(LauncherNotificationAccess.isEnabled(app));
    }

    private static List<String> recordAsks() {
        List<String> asked = new ArrayList<>();
        LauncherCtlNotificationListener.sUnbinder = name -> asked.add("unbind");
        LauncherCtlNotificationListener.sRebinder = name -> asked.add("rebind");
        return asked;
    }

    private static void allow(boolean granted) {
        Application app = RuntimeEnvironment.getApplication();
        Shadows.shadowOf(app.getSystemService(NotificationManager.class))
            .setNotificationListenerAccessGranted(
                LauncherNotificationAccess.listenerComponent(app), granted);
    }

    private static void homeComesOnScreen() {
        LauncherCtlNotificationListener.ensureConnected(RuntimeEnvironment.getApplication());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(
            LauncherCtlNotificationListener.CONNECT_GRACE_MS + 1));
    }

    @Test
    public void aRebindThatThrowsDoesNotBreakTheDisconnect() {
        LauncherCtlNotificationListener.sRebinder = name -> {
            throw new SecurityException("not granted");
        };
        ServiceController<LauncherCtlNotificationListener> service =
            Robolectric.buildService(LauncherCtlNotificationListener.class).create();

        service.get().onListenerConnected();
        service.get().onListenerDisconnected();
    }
}
