package com.termux.app.install;

import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Intent;
import android.os.Build;
import android.os.Looper;

import androidx.fragment.app.Fragment;

import com.github.takahirom.roborazzi.RoborazziKt;
import com.github.takahirom.roborazzi.RoborazziOptions;
import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.termux.InstallRunFragment;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;

import java.util.Collections;

/** Pictures of the install screen in each state, for a person to look at (-Preports.renders). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class InstallScreenRenderTest {

    private static final String DIR = "build/reports/install-screen/";

    private static final String RUNNING_LOG = String.join("\n",
        "Reading package lists...",
        "0 upgraded, 12 newly installed, 0 to remove and 3 not upgraded.",
        "Get:1 https://packages-cf.termux.dev/apt/termux-x11 x11/main aarch64 libxfce4ui aarch64 4.20.1 [180 kB]",
        "Get:2 https://packages-cf.termux.dev/apt/termux-main stable/main aarch64 pulseaudio aarch64 17.0-4 [1.2 MB]",
        "Get:3 https://packages-cf.termux.dev/apt/termux-x11 x11/main aarch64 fcitx5 aarch64 5.1.14 [2.1 MB]",
        "Get:4 https://packages-cf.termux.dev/apt/termux-x11 x11/main aarch64 openbox aarch64 3.6.1-9 [300 kB]",
        "Get:5 https://packages-cf.termux.dev/apt/termux-x11 x11/main aarch64 xwayland aarch64 24.1.8 [1.0 MB]",
        "Fetched 186 MB in 1min 12s (2.6 MB/s)",
        "Unpacking xfce4-panel (4.20.4) ...",
        "Setting up libgtk3 (3.24.49) ...",
        "W: dpkg: warning: diverting /data/data/com.termux/files/usr/bin/xterm to a very long path that wraps",
        "Unpacking thunar (4.20.2) ...",
        "Setting up xfce4-panel (4.20.4) ...",
        "Unpacking firefox (146.0) ...",
        "");

    private ActivityController<SettingsActivity> controller;

    @Before
    public void onlyWhenReportsAreRequested() {
        com.termux.app.testing.ReportRenders.assumeRequested();
        InstallRun.forgetForTest();
    }

    @After
    public void close() {
        if (controller != null) controller.pause().stop().destroy();
        InstallRun.forgetForTest();
    }

    private void shoot(String qualifiers, String name, InstallRun.State state, InstallJob job, String log,
                       InstallRun.Summary summary, boolean meters) {
        RuntimeEnvironment.setQualifiers(qualifiers);
        Application app = RuntimeEnvironment.getApplication();
        InstallRun run = InstallRun.get(app);
        run.showForTest(state, job, log, summary,
            state == InstallRun.State.RUNNING ? Collections.singletonList(
                InstallJob.of(InstallJob.Kind.DESKTOP_INSTALL, "true").named("XFCE", "xfce")) : Collections.emptyList());
        Intent intent = SettingsActivity.createFragmentIntent(app, InstallRunFragment.class, R.string.install_screen_title);
        controller = Robolectric.buildActivity(SettingsActivity.class, intent).create().start().resume().visible();
        SettingsActivity activity = controller.get();
        activity.getSupportFragmentManager().executePendingTransactions();
        shadowOf(Looper.getMainLooper()).idle();
        Fragment shown = activity.getSupportFragmentManager().findFragmentById(R.id.settings);
        if (meters && shown instanceof InstallRunFragment) {
            InstallMeters.History down = new InstallMeters.History();
            InstallMeters.History cpu = new InstallMeters.History();
            InstallMeters.History free = new InstallMeters.History();
            for (int i = 0; i < 40; i++) {
                down.add((float) (1_500_000 + 1_000_000 * Math.sin(i / 2.0)));
                cpu.add(20 + (i * 7) % 30);
                free.add(4_600_000_000f + (i % 5) * 50_000_000f);
            }
            ((InstallRunFragment) shown).onMeters(new InstallUi.MeterValues(2_400_000, 38, 4_600_000_000L,
                11_500_000_000L, down, cpu, free));
        }
        shadowOf(Looper.getMainLooper()).idle();
        RoborazziKt.captureRoboImage(activity.getWindow().getDecorView(), DIR + name + ".png", new RoborazziOptions());
    }

    private static final String PHONE = "w411dp-h891dp-%s-xxhdpi";

    @Test public void running() {
        InstallJob job = InstallJob.of(InstallJob.Kind.LINUX_APPS, "true");
        shoot(String.format(PHONE, "night"), "running-dark", InstallRun.State.RUNNING, job, RUNNING_LOG, null, true);
    }

    @Test public void runningLight() {
        InstallJob job = InstallJob.of(InstallJob.Kind.LINUX_APPS, "true");
        shoot(String.format(PHONE, "notnight"), "running-light", InstallRun.State.RUNNING, job, RUNNING_LOG, null, true);
    }

    @Test public void done() {
        InstallJob job = InstallJob.of(InstallJob.Kind.LINUX_APPS, "true");
        shoot(String.format(PHONE, "night"), "done-dark", InstallRun.State.DONE, job,
            RUNNING_LOG + "Setting up firefox (146.0) ...\n", new InstallRun.Summary(412_000_000L, 1_300_000_000L, 372_000, 12), true);
    }

    @Test public void failed() {
        InstallJob job = InstallJob.of(InstallJob.Kind.GRAPHICS, "true");
        shoot(String.format(PHONE, "night"), "failed-dark", InstallRun.State.FAILED, job,
            "Reading package lists...\n0 upgraded, 2 newly installed, 0 to remove and 0 not upgraded.\n"
                + "Setting up mesa (26.3.1) ...\ntlstore: mesa-wayland-egl downloading\n"
                + "curl: (6) Could not resolve host: github.com\n", null, false);
    }

    @Test public void stoppedLargeFont() {
        RuntimeEnvironment.setFontScale(1.3f);
        InstallJob job = InstallJob.of(InstallJob.Kind.DESKTOP_INSTALL, "true").named("XFCE desktop", "xfce");
        shoot(String.format(PHONE, "night"), "stopped-font130", InstallRun.State.STOPPED, job, RUNNING_LOG, null, false);
    }

    @Test public void runningWithNotificationsOff() {
        Application app = RuntimeEnvironment.getApplication();
        shadowOf(app.getSystemService(android.app.NotificationManager.class)).setNotificationsEnabled(false);
        InstallJob job = InstallJob.of(InstallJob.Kind.LINUX_APPS, "true");
        shoot(String.format(PHONE, "night"), "running-notifications-off", InstallRun.State.RUNNING, job,
            RUNNING_LOG, null, true);
    }

    @Test public void idle() {
        shoot(String.format(PHONE, "night"), "idle-dark", InstallRun.State.IDLE, null, "", null, false);
    }
}
