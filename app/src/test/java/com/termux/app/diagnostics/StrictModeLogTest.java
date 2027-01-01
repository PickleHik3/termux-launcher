package com.termux.app.diagnostics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.app.Application;
import android.os.StrictMode;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The log is added to the policy Android gives the app, never put in its place, and unit tests run without it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
public class StrictModeLogTest {

    @Test
    public void theMainThreadStillThrowsForNetwork() {
        StrictMode.ThreadPolicy androids = new StrictMode.ThreadPolicy.Builder()
            .detectNetwork().penaltyDeathOnNetwork().build();
        int before = mask(androids);
        int after = mask(StrictModeLog.threadPolicy(androids));
        assertEquals("what Android set is still set", before, after & before);
        assertNotEquals("the log is added", before, after);
    }

    @Test
    public void aFileAddressForAnotherAppStillThrows() {
        StrictMode.VmPolicy androids = new StrictMode.VmPolicy.Builder()
            .detectFileUriExposure().penaltyDeathOnFileUriExposure().build();
        int before = mask(androids);
        int after = mask(StrictModeLog.vmPolicy(androids));
        assertEquals("what Android set is still set", before, after & before);
        assertNotEquals("the log is added", before, after);
    }

    @Test
    public void unitTestsRunWithoutIt() {
        String thread = StrictMode.getThreadPolicy().toString();
        String vm = StrictMode.getVmPolicy().toString();
        StrictModeLog.install();
        assertEquals(thread, StrictMode.getThreadPolicy().toString());
        assertEquals(vm, StrictMode.getVmPolicy().toString());
    }

    /** The bits of a policy, which it gives only in its text: {@code [StrictMode.ThreadPolicy; mask=1234]}. */
    private static int mask(Object policy) {
        String text = policy.toString();
        return Integer.parseInt(text.substring(text.indexOf("mask=") + 5, text.length() - 1));
    }
}
