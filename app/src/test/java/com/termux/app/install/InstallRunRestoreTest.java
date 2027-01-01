package com.termux.app.install;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** A run cut off by a restart comes back as the same job, so Try again behaves as the first did. */
@RunWith(RobolectricTestRunner.class)
public class InstallRunRestoreTest {

    /** Before too: the app makes one at its start, so an earlier class's, with its own store, may still stand. */
    @Before @After public void forget() {
        InstallRun.forgetForTest();
    }

    @Test public void anInterruptedGraphicsTestKeepsItsGentleStopLimitAndKey() {
        Context context = ApplicationProvider.getApplicationContext();
        SharedPreferences store = TermuxAppSharedPreferences.build(context, false).getSharedPreferences();
        store.edit()
            .putString(InstallRun.KEY_RUNNING_KIND, InstallJob.Kind.GRAPHICS_TEST.name())
            .putString(InstallRun.KEY_RUNNING_LABEL, "")
            .putString(InstallRun.KEY_RUNNING_COMMAND, "bash test.sh")
            .putString(InstallRun.KEY_RUNNING_KEY, "k")
            .putLong(InstallRun.KEY_RUNNING_LIMIT, 45_000L)
            .putBoolean(InstallRun.KEY_RUNNING_INTERRUPTS, true)
            .commit();
        InstallRun.forgetForTest();

        InstallRun run = InstallRun.get(context);

        assertEquals(InstallRun.State.INTERRUPTED, run.state());
        InstallJob job = run.job();
        assertNotNull(job);
        assertEquals("bash test.sh", job.command);
        assertEquals("k", job.key);
        assertEquals(45_000L, job.limitMs);
        assertTrue("Stop still interrupts it, so its script puts things back", job.interrupts);
        assertTrue(run.canRetry());
        assertFalse("read once: a second start finds nothing cut off",
            store.contains(InstallRun.KEY_RUNNING_INTERRUPTS) || store.contains(InstallRun.KEY_RUNNING_KIND));
    }

    @Test public void oneIsTakenOutOfTheLineAndTheOthersGoOn() {
        InstallRun run = InstallRun.get(ApplicationProvider.getApplicationContext());
        InstallJob first = InstallJob.of(InstallJob.Kind.FIRST_SETUP, "tools"), agent = InstallJob.of(InstallJob.Kind.AGENT, "agent").named("Codex", "codex"),
            last = InstallJob.of(InstallJob.Kind.LINUX_APPS, "apps").named("Apps", "k");
        for (InstallJob each : new InstallJob[] {first, agent, last}) run.start(each);

        run.cancel(agent);
        assertFalse(run.holds(agent));
        assertTrue(run.holds(first) && run.holds(last));
        assertTrue("what runs was not touched", first.sameAs(run.job()));

        run.start(agent);
        run.cancel(first);
        assertFalse(run.holds(first));
        assertTrue("both still come", run.holds(last) && run.holds(agent));
        run.start(first);
        assertTrue("and it may be asked for again at once", run.holds(first));
        run.cancel(first);
        assertFalse("and taken back, while its first run still ends", run.holds(first));
        assertTrue(run.holds(last) && run.holds(agent));
    }

    /** The launcher ended while the first of two ran: the second never started, and must not vanish. */
    @Test public void aJobThatWasOnlyWaitingIsOfferedAfterARestart() {
        Context context = ApplicationProvider.getApplicationContext();
        InstallRun run = InstallRun.get(context);
        run.start(InstallJob.of(InstallJob.Kind.FIRST_SETUP, "tools"));
        run.start(InstallJob.of(InstallJob.Kind.LINUX_APPS, "apps").named("Apps", "k").limit(5L));
        run.start(InstallJob.of(InstallJob.Kind.DESKTOP_INSTALL, "echo hunter2").secret("hunter2"));
        SharedPreferences store = TermuxAppSharedPreferences.build(context, false).getSharedPreferences();
        assertFalse("no password on disk", store.getAll().toString().contains("hunter2"));
        InstallRun.forgetForTest();

        run = InstallRun.get(context);

        assertEquals(InstallJob.Kind.FIRST_SETUP, run.job().kind);
        assertEquals(2, run.unfinished().size());
        run.recall(run.unfinished().get(0));
        assertEquals("apps", run.job().command);
        assertEquals("it did not fail: the launcher closed", InstallRun.State.INTERRUPTED, run.state());
        assertEquals("k", run.job().key);
        assertEquals(5L, run.job().limitMs);
        assertTrue(run.canRetry());
    }

    @Test public void oneTryAgainPicksUpEverythingTheClosingCutOff() {
        Context context = ApplicationProvider.getApplicationContext();
        InstallRun run = InstallRun.get(context);
        run.start(InstallJob.of(InstallJob.Kind.FIRST_SETUP, "tools"));
        run.start(InstallJob.of(InstallJob.Kind.LINUX_APPS, "apps"));
        InstallRun.forgetForTest();
        run = InstallRun.get(context);

        run.retry();

        assertEquals("tools", run.job().command);
        assertEquals("apps", run.next().command);
        assertTrue("nothing is left asking to be tried again", run.unfinished().isEmpty());
    }

    /** The first launch asks for its tools before there is a terminal to run them in. */
    @Test public void withoutATerminalJobsWaitInLineAndStartOnceItIsThere() {
        Context context = ApplicationProvider.getApplicationContext();
        InstallRun run = InstallRun.get(context);
        boolean[] terminal = {false};
        run.setTerminalReady(() -> terminal[0]);
        run.start(InstallJob.of(InstallJob.Kind.FIRST_SETUP, "tools"));
        run.start(InstallJob.of(InstallJob.Kind.LINUX_APPS, "apps"));
        assertFalse(run.isRunning());
        assertTrue(run.waitsForTerminal());
        run.onTerminalSettled();
        assertFalse("its setup failed", run.isRunning());

        terminal[0] = true;
        run.onTerminalSettled();
        assertEquals("tools", run.job().command);
        assertEquals("in the order asked", "apps", run.next().command);
        assertFalse(run.waitsForTerminal());
    }

    @Test public void stopKeepsTheLineForTheNextTryAgain() throws Exception {
        InstallRun run = InstallRun.get(ApplicationProvider.getApplicationContext());
        run.start(InstallJob.of(InstallJob.Kind.FIRST_SETUP, "tools"));
        run.start(InstallJob.of(InstallJob.Kind.LINUX_APPS, "apps"));

        run.stop();
        long until = System.currentTimeMillis() + 10_000L;
        while (run.isRunning() && System.currentTimeMillis() < until) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
            Thread.sleep(10L);
        }
        assertEquals(InstallRun.State.STOPPED, run.state());
        assertNull("Stop stops all of it", run.next());

        run.retry();

        assertEquals("tools", run.job().command);
        assertEquals("apps", run.next().command);
    }

    /** No shell exists here, so every run fails: what happens to a failed one when the next takes over. */
    @Test public void aJobThatFailedBeforeTheNextOneStaysToBeTriedAgain() throws Exception {
        InstallRun run = InstallRun.get(ApplicationProvider.getApplicationContext());
        InstallJob first = InstallJob.of(InstallJob.Kind.LINUX_APPS, "first");
        InstallJob second = InstallJob.of(InstallJob.Kind.GRAPHICS, "second");
        run.start(first);
        run.start(second);
        long until = System.currentTimeMillis() + 10_000L;
        while ((run.isRunning() || run.next() != null) && System.currentTimeMillis() < until) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
            Thread.sleep(10L);
        }
        assertEquals(InstallRun.State.FAILED, run.state());
        assertEquals(second, run.job());
        assertEquals(1, run.unfinished().size());

        run.recall(run.unfinished().get(0));

        assertEquals(first, run.job());
        assertTrue(run.canRetry());
        assertEquals("the one it replaced waits in turn", second, run.unfinished().get(0).job);
        run.start(second);
        assertEquals("asked for again, it is no longer unfinished", first, run.unfinished().get(0).job);
        assertEquals(1, run.unfinished().size());
    }
}
