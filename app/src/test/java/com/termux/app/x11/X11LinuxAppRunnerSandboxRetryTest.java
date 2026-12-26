package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.termux.app.notice.AppNotice;
import com.termux.shared.termux.TermuxConstants;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.shadows.ShadowToast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * D7: a container app that dies at once without {@code --no-sandbox} is retried once with it, and
 * the outcome is remembered by {@link LinuxAppCatalog.LinuxApp#id} so a later tap goes straight to
 * the flag. Drives {@link X11LinuxAppRunner#runAndWatch} and
 * {@link X11LinuxAppRunner#shouldStartWithNoSandbox} directly — the seams left for testing this
 * without the real {@code EXECUTOR} background hop that {@link X11LinuxAppRunnerTest} does not
 * exercise either, since {@code runAndWatch} itself never leaves the main thread.
 *
 * <p>The exit code is delivered here the same way {@link X11LinuxAppRunner.Host#runScript} promises
 * it for real — as a plain argument to {@link X11LinuxAppRunner.ScriptExitListener#onExit}, called
 * synchronously by the fake host, exactly as {@code TermuxService} calls it from inside its own
 * already-synchronized {@code onAppShellExited} post. Nothing here, or in production, ever reads
 * a shared exit-code field back off {@code AppShell}; the "success" path below is the one case
 * that legitimately needs the clock, since it is a timeout with nothing to be pushed.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class X11LinuxAppRunnerSandboxRetryTest {

    private static final String DISPLAY = ":1";
    private static final List<String> ENV = Collections.emptyList();

    private Context context;
    private FakeHost host;
    private X11LinuxAppRunner runner;

    private static LinuxAppCatalog.LinuxApp app(String id) {
        return new LinuxAppCatalog.LinuxApp(id, "Typora", "typora", "typora", "");
    }

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        SharedPreferences preferences = context.getSharedPreferences(
            TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE);
        preferences.edit().remove("x11_no_sandbox_apps_v1").commit();
        host = new FakeHost();
        runner = new X11LinuxAppRunner(context, host);
    }

    @Test public void aQuickUnsuccessfulExitRetriesOnceWithTheFlag() {
        LinuxAppCatalog.LinuxApp app = app("typora");
        runner.runAndWatch(app, "exec typora\n", false, DISPLAY, ENV);
        assertEquals(1, host.scripts.size());

        // The exit arrives as a plain pushed value, exactly as the real host promises — nothing is
        // read back from anywhere else to learn it.
        host.listeners.get(0).onExit(133); // SIGABRT-ish, what the sandbox crash looks like

        assertEquals("the plain command, then the flagged retry", 2, host.scripts.size());
        assertFalse(host.scripts.get(0).contains("--no-sandbox"));
        assertTrue(host.scripts.get(1).contains("--no-sandbox"));
    }

    @Test public void aSuccessfulLaunchIsNotRetriedAndTeachesNothing() {
        LinuxAppCatalog.LinuxApp app = app("typora");
        runner.runAndWatch(app, "exec typora\n", false, DISPLAY, ENV);
        // No exit callback ever fires — the app just keeps running — so only the timeout settles it.
        idle();

        assertEquals("no retry", 1, host.scripts.size());
        assertFalse("never asked to remember a plain success",
            runner.shouldStartWithNoSandbox(app));
        assertTrue(host.notices.isEmpty());
    }

    @Test public void anExitAfterTheWindowIsTooLateToChangeAnAlreadySettledSuccess() {
        // A crash minutes into a healthy-looking run is out of scope for D7 — only proves the
        // timeout and a late exit do not both act.
        LinuxAppCatalog.LinuxApp app = app("typora");
        runner.runAndWatch(app, "exec typora\n", false, DISPLAY, ENV);
        idle();
        assertEquals(1, host.scripts.size());

        host.listeners.get(0).onExit(1); // arrives after the window already closed
        assertEquals("no retry triggered by the late exit", 1, host.scripts.size());
    }

    @Test public void aRememberedAppStartsWithTheFlagOnTheVeryFirstAttempt() {
        LinuxAppCatalog.LinuxApp app = app("typora");
        runner.runAndWatch(app, "exec typora --no-sandbox\n", true, DISPLAY, ENV);
        idle();

        // A second runner stands in for the app being tapped again later (a fresh instance, same
        // on-disk store) — the decision must not depend on anything kept only in memory.
        X11LinuxAppRunner reloaded = new X11LinuxAppRunner(context, new FakeHost());
        assertTrue(reloaded.shouldStartWithNoSandbox(app));
    }

    @Test public void whenTheFlagStopsHelpingTheMemoryIsForgottenAndTheUserIsTold() {
        LinuxAppCatalog.LinuxApp app = app("typora");
        // Already remembered from an earlier, successful run.
        new X11ElectronSandboxStore(context).remember(app.id);
        assertTrue(runner.shouldStartWithNoSandbox(app));

        runner.runAndWatch(app, "exec typora --no-sandbox\n", true, DISPLAY, ENV);
        host.listeners.get(0).onExit(133); // now even the flagged command dies at once

        assertFalse("forgotten so the next tap gets a fresh plain attempt",
            runner.shouldStartWithNoSandbox(app));
        assertEquals(1, host.notices.size());
        assertEquals("no second retry attempted", 1, host.scripts.size());
    }

    /** Wayland Display with no Xwayland installed, so the app was given no X display. */
    @Test public void anAppThatNeedsX11UnderWaylandIsToldWhatIsMissingOnEveryOpen() {
        AppNotice.install(RuntimeEnvironment.getApplication()); // an earlier test's activity would take the notice
        for (int open = 1; open <= 2; open++) {
            runner.runAndWatch(app("xclock"), "exec xclock\n", true, "", ENV);
            host.listeners.get(open - 1).onExit(1);

            assertEquals(open, ShadowToast.shownToastCount());
            assertTrue(ShadowToast.getTextOfLatestToast().startsWith(
                context.getString(com.termux.R.string.linux_xwayland_missing_title)));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.SECONDS); // the notice is gone
        }
        assertTrue("not only that it did not open", host.notices.isEmpty());
    }

    @Test public void aMissingCommandIsNotRetriedAndNamesTheCommand() {
        LinuxAppCatalog.LinuxApp app = app("typora");
        new X11ElectronSandboxStore(context).remember(app.id);
        runner.runAndWatch(app, "exec typora\n", false, DISPLAY, ENV);

        host.listeners.get(0).onExit(127);

        assertEquals("no retry", 1, host.scripts.size());
        assertEquals(1, host.notices.size());
        assertTrue(host.notices.get(0).contains("typora"));
        assertTrue("the sandbox store is left as it was", runner.shouldStartWithNoSandbox(app));
    }

    @Test public void aTaskThatNeverStartsIsNotWatched() {
        LinuxAppCatalog.LinuxApp app = app("typora");
        host.startSucceeds = false;
        runner.runAndWatch(app, "exec typora\n", false, DISPLAY, ENV);
        idle();

        assertEquals("no retry from a task that never ran", 1, host.scripts.size());
        assertFalse("nothing to remember or forget from a task that never ran",
            runner.shouldStartWithNoSandbox(app));
    }

    @Test public void aTaskThatNeverStartsStillTellsTheUserOnce() {
        // The silent case: the host had no shell to run the app in, so no exit code was ever
        // coming and no watch was armed. A tap that opens no app must still say so, exactly once.
        LinuxAppCatalog.LinuxApp app = app("typora");
        host.startSucceeds = false;
        runner.runAndWatch(app, "exec typora\n", false, DISPLAY, ENV);
        idle();

        assertEquals(Collections.singletonList(
            context.getString(com.termux.R.string.termux_x11_app_launch_failed)), host.notices);
    }

    @Test public void aLateExitFromATaskThatNeverStartedDoesNotTellTheUserTwice() {
        LinuxAppCatalog.LinuxApp app = app("typora");
        host.startSucceeds = false;
        runner.runAndWatch(app, "exec typora\n", false, DISPLAY, ENV);
        host.listeners.get(0).onExit(1);
        idle();

        assertEquals("said once", 1, host.notices.size());
        assertEquals("no retry", 1, host.scripts.size());
    }

    private void idle() {
        Shadows.shadowOf(Looper.getMainLooper())
            .idleFor(X11LinuxAppRunner.QUICK_FAIL_MS, TimeUnit.MILLISECONDS);
    }

    /** A Host that records every script it was asked to run, and every listener it was handed. */
    private static final class FakeHost implements X11LinuxAppRunner.Host {
        final List<String> scripts = new ArrayList<>();
        final List<String> notices = new ArrayList<>();
        final List<X11LinuxAppRunner.ScriptExitListener> listeners = new ArrayList<>();
        boolean startSucceeds = true;

        @Override public boolean isDisplayRunning() { return true; }
        @Override public void startDisplay() { }
        @Override public void showDisplayWindow() { }
        boolean raise;
        int raiseAsked;
        @Override public boolean raiseWindowFor(@NonNull LinuxAppCatalog.LinuxApp app) {
            raiseAsked++;
            return raise;
        }
        @Override public void showNotice(@NonNull String message) { notices.add(message); }

        @Override public boolean runScript(@NonNull String script,
                                           @NonNull X11LinuxAppRunner.ScriptExitListener onExit) {
            scripts.add(script);
            listeners.add(onExit);
            return startSucceeds;
        }

        @Override public void askBeforeReplacingSession(@NonNull String message,
                                                        @NonNull Runnable onYes) {
            throw new AssertionError("an app never takes the display from anything");
        }
    }
}
