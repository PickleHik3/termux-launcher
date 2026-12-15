package com.termux.app.launcher.widget;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Home's widget picker in the Back order: only while Home is in front (review 2026-12-11). */
public class TrmxPickerBackTest {

    @Test public void theOpenPickerTakesBackOnHome() {
        assertTrue(WidgetPaneController.trmxPickerHoldsBack(true, true));
    }

    @Test public void aWorkspaceInFrontKeepsItsBackFromTheHiddenPicker() {
        assertFalse(WidgetPaneController.trmxPickerHoldsBack(true, false));
    }

    @Test public void aClosedPickerTakesNothing() {
        assertFalse(WidgetPaneController.trmxPickerHoldsBack(false, true));
    }

    @Test public void aWorkspaceCommittedInFrontPutsThePickerAway() {
        assertTrue(WidgetPaneController.closesOnFrontCommitted(false, true));
    }

    @Test public void homeCommittedAgainLeavesThePickerUp() {
        assertFalse(WidgetPaneController.closesOnFrontCommitted(true, true));
        assertFalse(WidgetPaneController.closesOnFrontCommitted(false, false));
    }
}
