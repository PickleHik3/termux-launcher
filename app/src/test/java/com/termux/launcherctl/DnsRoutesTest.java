package com.termux.launcherctl;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DnsRoutesTest {

    @Test
    public void onlyTheTwoDnsRoutesAreHandled() {
        assertTrue(DnsRoutes.handles("GET", "/v1/dns"));
        assertTrue(DnsRoutes.handles("POST", "/v1/dns/sync"));
        assertFalse(DnsRoutes.handles("POST", "/v1/dns"));
        assertFalse(DnsRoutes.handles("GET", "/v1/dns/sync"));
        assertFalse(DnsRoutes.handles("GET", "/v1/dns/x"));
    }
}
