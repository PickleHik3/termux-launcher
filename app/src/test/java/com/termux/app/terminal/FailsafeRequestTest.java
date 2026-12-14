package com.termux.app.terminal;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FailsafeRequestTest {

    @Test public void aRequestIsSpentOnTheNextShellOnly() {
        FailsafeRequest request = new FailsafeRequest();
        request.note(true);
        assertTrue(request.take());
        assertFalse("the shell after it is an ordinary one", request.take());
    }

    @Test public void anOrdinaryLaunchAsksForNothing() {
        FailsafeRequest request = new FailsafeRequest();
        request.note(false);
        assertFalse(request.take());
    }

    @Test public void anOrdinaryLaunchDoesNotCancelARequestStillWaiting() {
        FailsafeRequest request = new FailsafeRequest();
        request.note(true);
        request.note(false);
        assertTrue(request.take());
    }
}
