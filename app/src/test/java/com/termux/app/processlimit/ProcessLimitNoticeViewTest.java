package com.termux.app.processlimit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** The process-limit card's three buttons, with real letters. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ProcessLimitNoticeViewTest {

    private static final int[] BUTTONS = {
        R.id.process_limit_action_1, R.id.process_limit_action_2, R.id.process_limit_action_primary};

    /** The card as wide as a screen, with the buttons it shows while the limit stands. */
    @NonNull
    private ProcessLimitNoticeView card() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ProcessLimitNoticeView view = new ProcessLimitNoticeView(new ContextThemeWrapper(activity,
            R.style.Theme_TermuxActivity_DayNight_NoActionBar), null);
        activity.setContentView(view);
        int[] names = {R.string.process_limit_action_dismiss, R.string.process_limit_action_diagnostics,
            R.string.process_limit_action_how_to_fix};
        for (int i = 0; i < BUTTONS.length; i++) {
            TextView button = view.findViewById(BUTTONS[i]);
            button.setText(names[i]);
            button.setVisibility(View.VISIBLE);
        }
        view.setVisibility(View.VISIBLE);
        int width = activity.getResources().getDisplayMetrics().widthPixels;
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        view.layout(0, 0, width, view.getMeasuredHeight());
        return view;
    }

    @NonNull
    private static Rect at(@NonNull ProcessLimitNoticeView card, int id) {
        View button = card.findViewById(id);
        Rect bounds = new Rect(0, 0, button.getWidth(), button.getHeight());
        ((ViewGroup) card).offsetDescendantRectToMyCoords(button, bounds);
        return bounds;
    }

    @Test
    @Config(qualifiers = "de-w411dp-h918dp-420dpi", fontScale = 1.3f)
    public void everyButtonIsWholeInLargeText() {
        ProcessLimitNoticeView card = card();
        for (int id : BUTTONS) {
            TextView button = card.findViewById(id);
            assertEquals(button.getText() + " is whole", 0, button.getLayout().getEllipsisCount(0));
            assertTrue(new Rect(0, 0, card.getWidth(), card.getHeight()).contains(at(card, id)));
            for (int other : BUTTONS) {
                if (other != id) assertFalse(Rect.intersects(at(card, id), at(card, other)));
            }
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h918dp-420dpi")
    public void shortNamesStandOnOneLineTheFirstApart() {
        ProcessLimitNoticeView card = card();
        Rect first = at(card, BUTTONS[0]);
        Rect second = at(card, BUTTONS[1]);
        Rect primary = at(card, BUTTONS[2]);
        assertEquals(first.centerY(), primary.centerY());
        assertEquals(second.centerY(), primary.centerY());
        assertTrue("the first at the start, the others at the end",
            second.left - first.left > primary.left - second.left);
        assertEquals("the same air at both ends", first.left, card.getWidth() - primary.right, 1);
    }
}
