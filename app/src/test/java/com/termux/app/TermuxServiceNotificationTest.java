package com.termux.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import com.termux.app.install.InstallRun;
import com.termux.app.settings.UseAsSetting;
import com.termux.app.wall.UseAs;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowService;

import java.util.Collections;

/** As the Home screen the terminal's service stands in the shade only when something needs it to. */
@RunWith(RobolectricTestRunner.class)
public class TermuxServiceNotificationTest {

    private final Context mContext = RuntimeEnvironment.getApplication();

    private static TermuxService service() {
        return Robolectric.buildService(TermuxService.class).create().get();
    }

    private static boolean shown(TermuxService service) {
        ShadowService shadow = Shadows.shadowOf(service);
        return shadow.getLastForegroundNotification() != null && !shadow.isForegroundStopped();
    }

    @Test public void onlyTerminalOnlyShowsItAndTheChoiceIsHeardAtOnce() {
        TermuxService service = service();
        service.onBind(new Intent());
        assertNull(Shadows.shadowOf(service).getLastForegroundNotification());
        UseAsSetting.write(mContext, UseAs.TERMINAL);
        service.refreshNotification();
        assertTrue(shown(service));
        UseAsSetting.write(mContext, UseAs.TERMINAL_HOME);
        service.refreshNotification();
        assertFalse(shown(service));
    }

    @Test public void aWakeLockShowsIt() {
        TermuxService service = service();
        service.onBind(new Intent());
        service.onStartCommand(new Intent(TERMUX_SERVICE.ACTION_WAKE_LOCK), 0, 1);
        assertTrue(shown(service));
    }

    /** After setup the installs wait for the terminal, and start by themselves when it is ready. */
    @Test public void anInstallThatStartsOutOfSightShowsIt() {
        TermuxService service = service();
        ShadowLooper.idleMainLooper();
        assertFalse(shown(service));
        InstallRun run = InstallRun.get(mContext);
        run.showForTest(InstallRun.State.RUNNING, null, "", null, Collections.emptyList());
        ShadowLooper.idleMainLooper();
        assertTrue(shown(service));
        run.showForTest(InstallRun.State.DONE, null, "", null, Collections.emptyList());
        ShadowLooper.idleMainLooper();
        assertFalse(shown(service));
    }

    /** Android ends an app that promised a notification and shows none. */
    @Test public void aCommandShowsItFirstAndKeepsItOnlyOutOfSight() {
        Intent command = new Intent(TERMUX_SERVICE.ACTION_SERVICE_STOP);
        ActivityController<Activity> screen = Robolectric.buildActivity(Activity.class).setup();
        TermuxService service = service();
        service.onStartCommand(command, 0, 1);
        assertTrue("it was up, and went", Shadows.shadowOf(service).isForegroundStopped());
        screen.pause().stop();
        service.onStartCommand(command, 0, 2);
        assertTrue(shown(service));
        screen.restart().start();
        assertFalse(shown(service));
    }
}
