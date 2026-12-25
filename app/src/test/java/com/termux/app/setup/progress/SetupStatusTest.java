package com.termux.app.setup.progress;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.setup.progress.SetupStatus.About;
import com.termux.app.setup.progress.SetupStatus.Kind;

import org.junit.Test;

/** What the setup status says, and what sending it away hides. */
public class SetupStatusTest {

    private final SetupStatus.Parts parts = new SetupStatus.Parts();
    private final SetupStatus.Dismissed dismissed = new SetupStatus.Dismissed();

    private SetupStatus shown() {
        return dismissed.first(SetupStatus.of(parts));
    }

    private void install(InstallRun.State state, long startedAt) {
        parts.install = state;
        parts.startedAtMs = startedAt;
    }

    @Test public void whatNeedsTheUserComesBeforeWhatGoesOnAndNothingIsSaidOnceAllIsDone() {
        assertNull(shown());
        install(InstallRun.State.RUNNING, 1L);
        parts.modelsLive = true;
        assertEquals(About.INSTALL, shown().about);
        install(InstallRun.State.DONE, 1L);
        assertEquals(About.MODELS, shown().about);
        parts.terminalFailed = true;
        assertEquals(About.TERMINAL, shown().about);
        parts.terminalFailed = false;
        parts.modelsLive = false;
        assertNull(shown());
    }

    /** Linux apps ran after the tools had failed: Try again starts with the tools. */
    @Test public void whatStoppedIsOfferedInTheOrderItWasStarted() {
        InstallJob tools = InstallJob.of(InstallJob.Kind.FIRST_SETUP, "tools");
        InstallJob linux = InstallJob.of(InstallJob.Kind.LINUX_APPS, "linux");
        parts.job = linux;
        install(InstallRun.State.INTERRUPTED, 2L);
        parts.unfinished.add(new InstallRun.Unfinished(tools, 1L, InstallRun.State.FAILED));
        assertEquals(tools, shown().job);

        parts.job = tools;
        install(InstallRun.State.INTERRUPTED, 1L);
        parts.unfinished.clear();
        parts.unfinished.add(new InstallRun.Unfinished(linux, 2L, InstallRun.State.INTERRUPTED));
        assertEquals(tools, shown().job);
    }

    @Test public void workSentAwayStaysAwayThroughTheNextJobButAFailureComesUp() {
        install(InstallRun.State.RUNNING, 1L);
        dismissed.add(shown());
        assertNull(shown());
        // The runner says the first one is done before the next one starts.
        parts.next = InstallJob.of(InstallJob.Kind.GRAPHICS, "true");
        install(InstallRun.State.DONE, 1L);
        assertNull(shown());
        parts.next = null;
        install(InstallRun.State.RUNNING, 2L);
        assertNull("the next job in line is the same setup", shown());

        install(InstallRun.State.FAILED, 2L);
        assertEquals(Kind.ATTENTION, shown().kind);
        dismissed.add(shown());
        assertNull(shown());
        install(InstallRun.State.FAILED, 3L);
        assertNotNull("another failure is news", shown());

        install(InstallRun.State.DONE, 4L);
        assertNull(shown());
        install(InstallRun.State.RUNNING, 5L);
        assertNotNull("work started after all had ended is new", shown());
    }

    @Test public void anInstallThatWaitsForTheTerminalIsNotCalledRunning() {
        parts.terminalPreparing = true;
        parts.next = InstallJob.of(InstallJob.Kind.FIRST_SETUP, "tools");
        parts.nextWaits = true;
        assertEquals(About.TERMINAL, SetupStatus.of(parts).get(0).about);
        assertEquals(Kind.WORKING, SetupStatus.of(parts).get(0).kind);
        assertEquals(Kind.WAITING, SetupStatus.of(parts).get(1).kind);
        parts.terminalFailed = true;
        assertEquals("a failure is not under way too", Kind.ATTENTION, SetupStatus.of(parts).get(0).kind);
        assertEquals(2, SetupStatus.of(parts).size());
    }

    @Test public void fishBeingReadyIsSaidOverOtherWorkUntilItIsSentAway() {
        parts.shellReady = true;
        dismissed.add(shown());
        assertNull(shown());
        parts.modelsLive = true;
        assertEquals("sending the news away hides no work", About.MODELS, shown().about);
        parts.shellReady = false;
        assertEquals(About.MODELS, shown().about);
        dismissed.add(shown());
        parts.shellReady = true;
        assertEquals("nor does work sent away hide the news", About.SHELL, shown().about);
    }

    @Test public void anInstallTheUserStoppedIsNotAProblem() {
        install(InstallRun.State.STOPPED, 1L);
        assertNull(shown());
    }

    @Test public void aFailedTestOrRemovalIsNoSetupToFinish() {
        install(InstallRun.State.FAILED, 1L);
        parts.job = InstallJob.of(InstallJob.Kind.LINUX_APPS, "x");
        assertEquals(true, shown().isStoppedSetup());
        for (InstallJob.Kind kind : new InstallJob.Kind[] {InstallJob.Kind.GRAPHICS_TEST,
            InstallJob.Kind.GRAPHICS, InstallJob.Kind.DESKTOP_REMOVE}) {
            parts.job = InstallJob.of(kind, "x");
            assertEquals(kind.name(), false, shown().isStoppedSetup());
        }
    }
}
