package com.termux.app.launcher.items.carry;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CarryLedgerTest {

    @Test public void aCarryCountsFromItsBeginningToItsEnd() {
        CarryLedger ledger = new CarryLedger();
        assertFalse(ledger.active(0));
        ledger.begin(10);
        assertTrue(ledger.active(11));
        ledger.end();
        assertFalse(ledger.active(12));
    }

    @Test public void anEndWithNoBeginningCountsNothing() {
        CarryLedger ledger = new CarryLedger();
        ledger.end();
        ledger.begin(0);
        assertTrue(ledger.active(1));
    }

    @Test public void aCarryWhoseEndWasLostStopsCountingAtTheBackstop() {
        CarryLedger ledger = new CarryLedger();
        ledger.begin(0);
        assertTrue(ledger.active(CarryLedger.BACKSTOP_MS - 1));
        assertFalse(ledger.active(CarryLedger.BACKSTOP_MS));
    }

    @Test public void aCarryKeptAliveByMovesNeverExpires() {
        CarryLedger ledger = new CarryLedger();
        ledger.begin(0);
        for (long t = 5_000; t <= 40_000; t += 5_000) {
            assertTrue(ledger.active(t));
            ledger.touch(t);
        }
        assertTrue(ledger.active(40_000 + CarryLedger.BACKSTOP_MS - 1));
        assertFalse(ledger.active(40_000 + CarryLedger.BACKSTOP_MS));
    }

    @Test public void aTouchWithNoCarryCountsNothing() {
        CarryLedger ledger = new CarryLedger();
        ledger.touch(5);
        assertFalse(ledger.active(6));
    }

    @Test public void theBackstopIsTenSeconds() {
        assertTrue(CarryLedger.BACKSTOP_MS == 10_000L);
    }
}
