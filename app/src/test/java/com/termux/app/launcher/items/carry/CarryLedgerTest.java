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
}
