package com.termux.app.terminal;

import org.junit.Test;

import static com.termux.app.terminal.PaneTextFieldPolicy.Action.LOWER;
import static com.termux.app.terminal.PaneTextFieldPolicy.Action.LOWER_SOON;
import static com.termux.app.terminal.PaneTextFieldPolicy.Action.NONE;
import static com.termux.app.terminal.PaneTextFieldPolicy.Action.RAISE;
import static org.junit.Assert.assertEquals;

public class PaneTextFieldPolicyTest {

    private final PaneTextFieldPolicy policy = new PaneTextFieldPolicy();

    @Test
    public void focusInTheFrontPaneRaises_andBlurLowersOneTurnLater() {
        assertEquals(RAISE, policy.focused("a", true, false, true));
        assertEquals(LOWER_SOON, policy.blurred("a", true));
        assertEquals(LOWER, policy.lowerDue(true));
        assertEquals(NONE, policy.lowerDue(true));
    }

    @Test
    public void blurThenFocusInOneTurnKeepsTheKeyboard() {
        policy.focused("a", true, false, true);
        assertEquals(LOWER_SOON, policy.blurred("a", true));
        assertEquals(NONE, policy.focused("a", true, true, true));
        assertEquals(NONE, policy.lowerDue(true));
        // The kept keyboard is still the field's: the next real blur lowers it.
        assertEquals(LOWER_SOON, policy.blurred("a", true));
        assertEquals(LOWER, policy.lowerDue(true));
    }

    @Test
    public void aKeyboardAlreadyUpIsNotRaisedNorLowered() {
        assertEquals(NONE, policy.focused("a", true, true, true));
        assertEquals(NONE, policy.blurred("a", true));
        assertEquals(NONE, policy.lowerDue(true));
    }

    @Test
    public void settingOffRaisesNothingAndLowersNothing() {
        assertEquals(NONE, policy.focused("a", true, false, false));
        assertEquals(NONE, policy.blurred("a", true));
    }

    @Test
    public void aPaneNotInFrontRaisesNothing() {
        assertEquals(NONE, policy.focused("a", false, false, true));
        assertEquals(NONE, policy.blurred("a", false));
    }

    @Test
    public void aFieldsEndReachesTheOwnerWhileTheKeyboardIsDown() {
        // Review 8c37 (as #4 for Linux fields): the keyboard's owner decides; one the user closed
        // has no owner, so nothing is lowered, and a park for the field is forgotten.
        policy.focused("a", true, false, true);
        policy.blurred("a", true);
        assertEquals(LOWER, policy.lowerDue(false));
        assertEquals(NONE, policy.lowerDue(false));
    }

    @Test
    public void leavingWhileNotInFrontForgetsWithoutLowering() {
        policy.focused("a", true, false, true);
        assertEquals(NONE, policy.blurred("a", false));
        assertEquals(NONE, policy.lowerDue(true));
    }

    @Test
    public void forgetDropsTheFieldWithoutLowering() {
        policy.focused("a", true, false, true);
        policy.forget("a");
        assertEquals(NONE, policy.blurred("a", true));
        assertEquals(NONE, policy.lowerDue(true));
    }

    @Test
    public void forgettingAnotherPaneChangesNothing() {
        policy.focused("a", true, false, true);
        policy.forget("b");
        assertEquals(LOWER_SOON, policy.blurred("a", true));
    }

    @Test
    public void aFieldInAnotherPaneTakesOver_withoutInheritingTheOldRaise() {
        policy.focused("a", true, false, true);
        // Pane b's field arrives while the keyboard is up by now: a's raise is forgotten.
        assertEquals(NONE, policy.focused("b", true, true, true));
        assertEquals(NONE, policy.blurred("a", true));
        assertEquals(NONE, policy.blurred("b", true));
        assertEquals(NONE, policy.lowerDue(true));
    }

    @Test
    public void aBlurFromAPaneThatNeverFocusedDoesNothing() {
        assertEquals(NONE, policy.blurred("a", true));
        assertEquals(NONE, policy.focused(null, true, false, true));
    }
}
