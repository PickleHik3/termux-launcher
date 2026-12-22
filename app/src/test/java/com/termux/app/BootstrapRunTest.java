package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.util.Arrays;

@RunWith(RobolectricTestRunner.class)
public class BootstrapRunTest {

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void anActivityMadeAgainMidInstallJoinsItAndBothHearTheEnd() {
        BootstrapRun<String> run = new BootstrapRun<>();
        assertTrue(run.join("first"));
        assertFalse(run.join("recreated"));
        assertEquals(Arrays.asList("first", "recreated"), run.finish());
        assertTrue("a retry after the end starts a new install", run.join("retry"));
        assertEquals(Arrays.asList("retry"), run.finish());
    }

    @Test
    public void theDisplaySocketPutBackDuringTheDownloadDoesNotStopTheMove() throws Exception {
        File staging = folder.newFolder("usr-staging");
        assertTrue(new File(staging, "bin").mkdir());
        assertTrue(new File(staging, "bin/login").createNewFile());
        File prefix = folder.newFolder("usr");
        assertTrue(new File(prefix, "tmp").mkdir());
        assertTrue(new File(prefix, "tmp/wayland-0").createNewFile());

        assertNull(BootstrapRun.moveIntoPlace(staging, prefix));

        assertTrue(new File(prefix, "bin/login").isFile());
        assertFalse(new File(prefix, "tmp/wayland-0").exists());
        assertFalse(staging.exists());
    }

    @Test
    public void onlyADownloadThatReachedNoServerAsksForAConnection() {
        String unreachable = "java.net.UnknownHostException: Unable to resolve host";
        assertTrue(BootstrapRecovery.Failure.at(BootstrapRecovery.Step.DOWNLOAD, unreachable).offline());
        assertFalse(BootstrapRecovery.Failure.at(BootstrapRecovery.Step.DOWNLOAD, "HTTP 404").offline());
        assertFalse(BootstrapRecovery.Failure.at(BootstrapRecovery.Step.INSTALL, unreachable).offline());
    }
}
