package com.termux.app.x11;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Collections;
import java.util.Set;

/** When the graphics test is worth offering, and what counts as one that ran. */
public class GraphicsTestLeftTest {

    private static X11GpuProbe.Result phone(String renderer) {
        X11GpuProbe.Inputs in = new X11GpuProbe.Inputs();
        in.eglVendor = "mali";
        in.glRenderer = renderer;
        return X11GpuProbe.evaluate(in);
    }

    private static boolean worth(String renderer, String results, boolean inWindows, Set<String> froze) {
        return GraphicsTestLeft.worthTesting(phone(renderer), new GraphicsEvidence(
            results == null ? null : X11GpuProfileStore.Results.parse(results, 1L), inWindows, null, 0L, froze, 0L));
    }

    @Test public void itIsOfferedUntilATestRanWhereLinuxAppsOpen() {
        String x11Only = "software\tok\t15\tx\nvirgl\tok\t80\tx\n";
        String windows = "software\tok\t15\tx\tok\t9\tx\nvirgl\tok\t80\tx\tok\t60\tx\n";
        assertTrue(worth("Mali-G78", null, false, Collections.emptySet()));
        assertFalse("settings' row goes after any test", worth("Mali-G78", x11Only, false, Collections.emptySet()));
        assertTrue("a switch to Wayland asks for its windows", worth("Mali-G78", x11Only, true, Collections.emptySet()));
        assertFalse(worth("Mali-G78", windows, true, Collections.emptySet()));
        assertFalse("nothing draws here, so no window can open", worth("Mali-G78", "software\tcrashed\t0\t\n", true, Collections.emptySet()));
    }

    @Test public void aPhoneADriverFrozeIsNotAskedToTryMore() {
        assertFalse("known to freeze", worth("Mali-G52 MC2", null, true, Collections.emptySet()));
        assertFalse("it froze here", worth("Mali-G78", null, true, Collections.singleton("virgl")));
    }
}
