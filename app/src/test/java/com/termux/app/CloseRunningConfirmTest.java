package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.terminal.TerminalSheetController;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/**
 * Closing a window that is still working asks on the terminal sheet plane, which wears the Look's
 * glass; under Prism the dialog it used to ask in was a solid card (pong 2026-12-11).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class CloseRunningConfirmTest {

    @Test
    public void closingARunningWindowAsksOnTheSheetAndCloseCloses() {
        TermuxActivity activity = Robolectric.buildActivity(TermuxActivity.class).get();
        activity.setContentView(R.layout.activity_termux);
        TerminalSheetController sheet = activity.getTerminalSheetController();
        int[] closed = {0};

        activity.confirmCloseRunning("Close top?", () -> closed[0]++);

        assertTrue("the question stands on the sheet plane", sheet.isOpen());
        View card = sheet.topCard();
        assertNotNull(card);
        assertNotNull(findByText(card, activity.getString(R.string.termux_window_close_running_message)));
        View close = findByText(card, activity.getString(R.string.session_browser_close));
        assertNotNull(close);
        assertEquals("nothing closes before the answer", 0, closed[0]);

        close.performClick();
        assertEquals(1, closed[0]);
        assertTrue("the sheet goes with the answer", !sheet.isOpen() || sheet.topCard() != card);
    }

    @Test
    public void cancelClosesNothing() {
        TermuxActivity activity = Robolectric.buildActivity(TermuxActivity.class).get();
        activity.setContentView(R.layout.activity_termux);
        TerminalSheetController sheet = activity.getTerminalSheetController();
        int[] closed = {0};
        activity.confirmCloseRunning("Close top?", () -> closed[0]++);
        View cancel = findByText(sheet.topCard(), activity.getString(android.R.string.cancel));
        assertNotNull(cancel);
        cancel.performClick();
        assertEquals(0, closed[0]);
    }

    /** With no sheet plane laid out the question still comes, in a dialog. */
    @Test
    public void withNoPlaneItAsksInADialog() {
        TermuxActivity activity = Robolectric.buildActivity(TermuxActivity.class).get();
        int[] closed = {0};
        activity.confirmCloseRunning("Close top?", () -> closed[0]++);
        android.app.Dialog dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        ((androidx.appcompat.app.AlertDialog) dialog).getButton(android.content.DialogInterface.BUTTON_POSITIVE)
            .performClick();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals(1, closed[0]);
    }

    /**
     * A Close from Overview's hold menu or edit mode's Close workspace would ask on a plane those
     * layers cover: there it asks in a dialog.
     */
    @Test
    public void aLayerOverThePlaneSendsTheQuestionToADialog() {
        assertTrue(TermuxActivity.askOnSheetPlane(false, false, false));
        assertFalse(TermuxActivity.askOnSheetPlane(true, false, false));
        assertFalse(TermuxActivity.askOnSheetPlane(false, true, false));
        assertFalse(TermuxActivity.askOnSheetPlane(false, false, true));
    }

    @Nullable
    private static View findByText(@NonNull View view, @NonNull String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = findByText(group.getChildAt(i), text);
            if (found != null) return found;
        }
        return null;
    }
}
