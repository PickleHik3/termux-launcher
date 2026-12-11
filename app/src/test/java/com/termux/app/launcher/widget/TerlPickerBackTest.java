package com.termux.app.launcher.widget;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Home's widget picker under Terl in the Back order: only while Home is in front (review 2026-12-11). */
public class TerlPickerBackTest {

    @Test public void underTerlTheOpenPickerTakesBackOnHome() {
        assertTrue(WidgetPaneController.terlPickerHoldsBack(true, true, true));
    }

    @Test public void aWorkspaceInFrontKeepsItsBackFromTheHiddenPicker() {
        assertFalse(WidgetPaneController.terlPickerHoldsBack(true, true, false));
    }

    @Test public void classicAndAClosedPickerTakeNothing() {
        // Classic reaches the picker through Home's own Back (WidgetPaneBackOrderTest).
        assertFalse(WidgetPaneController.terlPickerHoldsBack(false, true, true));
        assertFalse(WidgetPaneController.terlPickerHoldsBack(true, false, true));
    }

    @Test public void aWorkspaceCommittedInFrontPutsThePickerAway() {
        assertTrue(WidgetPaneController.closesOnFrontCommitted(false, true));
    }

    @Test public void homeCommittedAgainLeavesThePickerUp() {
        assertFalse(WidgetPaneController.closesOnFrontCommitted(true, true));
        assertFalse(WidgetPaneController.closesOnFrontCommitted(false, false));
    }
}
