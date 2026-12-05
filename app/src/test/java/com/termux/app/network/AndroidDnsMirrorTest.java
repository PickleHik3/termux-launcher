package com.termux.app.network;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class AndroidDnsMirrorTest {

    private static final String HEADER =
        "# Kept by Termux Launcher from Android's active network (wlan0). Refresh: launcherctl dns sync\n";

    private static AndroidDnsMirror.Decision decide(java.util.List<String> servers, String domains,
                                                   String privateHost) {
        return AndroidDnsMirror.decide(servers, domains, "wlan0", privateHost, "Termux Launcher");
    }

    @Test
    public void serversAndDomainsFormTheFile() {
        AndroidDnsMirror.Decision d = decide(Arrays.asList("192.168.0.1", "1.1.1.1"), "lan, corp.example", null);
        assertTrue(d.write());
        assertEquals(HEADER + "search lan corp.example\nnameserver 192.168.0.1\nnameserver 1.1.1.1\n", d.text);
    }

    @Test
    public void noDomainsMeansNoSearchLine() {
        assertEquals(HEADER + "nameserver 9.9.9.9\n", decide(Collections.singletonList("9.9.9.9"), null, null).text);
        assertEquals(HEADER + "nameserver 9.9.9.9\n", decide(Collections.singletonList("9.9.9.9"), " ,  ", null).text);
    }

    @Test
    public void atMostThreeServersInOrderWithoutDuplicates() {
        AndroidDnsMirror.Decision d = decide(Arrays.asList("1.1.1.1", "1.1.1.1", "2.2.2.2", "3.3.3.3", "4.4.4.4"), null, null);
        assertEquals(HEADER + "nameserver 1.1.1.1\nnameserver 2.2.2.2\nnameserver 3.3.3.3\n", d.text);
    }

    @Test
    public void domainsSplitOnCommasAndSpacesDedupAndCapAtSix() {
        assertEquals(Arrays.asList("a", "b", "c", "d", "e", "f"),
            AndroidDnsMirror.domains("a,b  c\td,a e f g"));
    }

    @Test
    public void scopedIpv6KeepsItsInterfaceAndASlashIsStripped() {
        AndroidDnsMirror.Decision d = decide(Arrays.asList("fe80::1%wlan0", "/10.0.0.1"), null, null);
        assertEquals(HEADER + "nameserver fe80::1%wlan0\nnameserver 10.0.0.1\n", d.text);
    }

    @Test
    public void noServersKeepsTheCurrentFile() {
        for (java.util.List<String> none : Arrays.asList(null, Collections.<String>emptyList(),
                Collections.singletonList((String) null))) {
            AndroidDnsMirror.Decision d = decide(none, "lan", null);
            assertFalse(d.write());
            assertNull(d.text);
            assertNotNull(d.reason);
        }
    }

    @Test
    public void strictPrivateDnsKeepsTheCurrentFileAndSaysWhy() {
        AndroidDnsMirror.Decision d = decide(Collections.singletonList("1.1.1.1"), null, "dns.example.net");
        assertFalse(d.write());
        assertTrue(d.reason, d.reason.contains("dns.example.net"));
    }

    @Test
    public void opportunisticPrivateDnsMirrorsAsUsual() {
        assertTrue(decide(Collections.singletonList("1.1.1.1"), null, null).write());
        assertTrue(decide(Collections.singletonList("1.1.1.1"), null, "").write());
    }

    @Test
    public void statusTextNamesTheNetworkServersDomainsAndFile() {
        AndroidDnsMirror.State s = new AndroidDnsMirror.State();
        s.network = "Wi-Fi (wlan0)";
        s.servers = Collections.singletonList("192.168.0.1");
        s.domains = Collections.singletonList("lan");
        s.synced = true;
        assertEquals("Following Wi-Fi (wlan0): 192.168.0.1\nSearch domains: lan\nFile: /f",
            AndroidDnsMirror.statusText(s, "/f"));
        s.kept = "why.";
        assertEquals("Servers kept: why.\nFile: /f", AndroidDnsMirror.statusText(s, "/f"));
        assertEquals("Not following a network yet.\nFile: /f",
            AndroidDnsMirror.statusText(new AndroidDnsMirror.State(), "/f"));
    }
}
