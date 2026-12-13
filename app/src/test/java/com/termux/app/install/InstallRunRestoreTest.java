package com.termux.app.install;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** A run cut off by a restart comes back as the same job, so Try again behaves as the first did. */
@RunWith(RobolectricTestRunner.class)
public class InstallRunRestoreTest {

    @After public void forget() {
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
}
