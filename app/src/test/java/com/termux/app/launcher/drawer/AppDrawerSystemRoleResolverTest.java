package com.termux.app.launcher.drawer;

import android.app.Application;
import android.content.ComponentName;
import android.content.IntentFilter;
import android.os.Build;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPackageManager;

import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class AppDrawerSystemRoleResolverTest {

    @Before
    public void setUp() {
        AppDrawerSystemRoleResolver.invalidate();
    }

    /** An app is what it declares, whatever its name; a package change asks again. */
    @Test
    public void anAppThatDeclaresAVpnIsAToolOnceThePackageChangeIsRead() throws Exception {
        assertNull(offMain().get("com.example.tailnet"));
        declareVpn("com.example.tailnet");

        // Held between passes: a drawer opens on the answer it has.
        assertNull(offMain().get("com.example.tailnet"));
        AppDrawerSystemRoleResolver.invalidate();

        assertEquals(AppDrawerCategory.UTILITIES, offMain().get("com.example.tailnet"));
    }

    @Test
    public void aKeyboardIsPersonalisation() throws Exception {
        ComponentName keyboard = new ComponentName("com.example.keys", "com.example.keys.Ime");
        ShadowPackageManager packages = shadowOf(RuntimeEnvironment.getApplication().getPackageManager());
        packages.addServiceIfNotPresent(keyboard);
        packages.addIntentFilterForService(keyboard, new IntentFilter("android.view.InputMethod"));

        assertEquals(AppDrawerCategory.PERSONALISATION, offMain().get("com.example.keys"));
    }

    /** The same answer keeps its map, or every drawer open would sort the apps again. */
    @Test
    public void anUnchangedAnswerIsTheSameMap() throws Exception {
        Map<String, AppDrawerCategory> first = offMain();
        AppDrawerSystemRoleResolver.invalidate();

        assertSame(first, offMain());
    }

    /** The drawer opens on the main thread: it gets the answer it had, and the new one behind it. */
    @Test
    public void theDrawerIsNotKeptWaitingForAPackageChange() throws Exception {
        Map<String, AppDrawerCategory> before = offMain();
        declareVpn("com.example.other");

        AppDrawerSystemRoleResolver.prepare(RuntimeEnvironment.getApplication());

        long end = System.currentTimeMillis() + 20_000L;
        Map<String, AppDrawerCategory> now = AppDrawerSystemRoleResolver.resolve(RuntimeEnvironment.getApplication());
        while (!now.containsKey("com.example.other") && System.currentTimeMillis() < end) {
            assertSame(before, now);
            Thread.sleep(10L);
            now = AppDrawerSystemRoleResolver.resolve(RuntimeEnvironment.getApplication());
        }
        assertEquals(AppDrawerCategory.UTILITIES, now.get("com.example.other"));
    }

    private static void declareVpn(String packageName) throws Exception {
        ComponentName service = new ComponentName(packageName, "Tunnel");
        ShadowPackageManager packages = shadowOf(RuntimeEnvironment.getApplication().getPackageManager());
        packages.addServiceIfNotPresent(service);
        packages.addIntentFilterForService(service, new IntentFilter("android.net.VpnService"));
    }

    private static Map<String, AppDrawerCategory> offMain() throws Exception {
        FutureTask<Map<String, AppDrawerCategory>> task = new FutureTask<>(
            () -> AppDrawerSystemRoleResolver.resolve(RuntimeEnvironment.getApplication()));
        new Thread(task).start();
        return task.get(20, TimeUnit.SECONDS);
    }
}
