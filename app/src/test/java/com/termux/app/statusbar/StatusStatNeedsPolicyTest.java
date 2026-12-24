package com.termux.app.statusbar;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.statusbar.StatusStatNeedsPolicy.Access;
import com.termux.privileged.PrivilegedChoice.Status;

import org.junit.Test;

public class StatusStatNeedsPolicyTest {

    /** The Layout tab greys the GPU only where a backend could read it and none is up. */
    @org.junit.Test public void theGpuTileGreysOnlyWhereABackendWouldReadIt() {
        org.junit.Assert.assertTrue(StatusStatNeedsPolicy.gpuNeedsBackend(StatusStatNeedsPolicy.Access.NEEDS_BACKEND,
            com.termux.privileged.PrivilegedChoice.Status.NOT_AVAILABLE));
        org.junit.Assert.assertFalse(StatusStatNeedsPolicy.gpuNeedsBackend(StatusStatNeedsPolicy.Access.NEEDS_BACKEND,
            com.termux.privileged.PrivilegedChoice.Status.USING_SHIZUKU));
        org.junit.Assert.assertFalse(StatusStatNeedsPolicy.gpuNeedsBackend(StatusStatNeedsPolicy.Access.NEEDS_BACKEND,
            com.termux.privileged.PrivilegedChoice.Status.USING_ROOT));
        org.junit.Assert.assertFalse(StatusStatNeedsPolicy.gpuNeedsBackend(StatusStatNeedsPolicy.Access.DIRECT,
            com.termux.privileged.PrivilegedChoice.Status.NOT_AVAILABLE));
        org.junit.Assert.assertFalse("not known yet", StatusStatNeedsPolicy.gpuNeedsBackend(
            StatusStatNeedsPolicy.Access.UNKNOWN, com.termux.privileged.PrivilegedChoice.Status.NOT_AVAILABLE));
    }
}
