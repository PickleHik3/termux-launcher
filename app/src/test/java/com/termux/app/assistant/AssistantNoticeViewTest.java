package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.View;
import android.widget.TextView;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** What the Assistant says over its text field, laid out with real letters. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application.class)
public class AssistantNoticeViewTest {

    /** A title on two lines (German) reads as one title: its lines stand closer than the text under it. */
    @Test public void aTitleOnTwoLinesStaysTogether() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        AssistantNoticeView card = new AssistantNoticeView(activity, new AssistantUi.Palette());
        card.show(new AssistantNoticeView.Content("Antworten brauchen ein Modell auf diesem Handy.",
            "Gemma E2B ist das schnellere. WLAN empfohlen.", -1, false, null, null, null, null, false));
        int width = Math.round(250 * activity.getResources().getDisplayMetrics().density);
        card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        card.layout(0, 0, width, card.getMeasuredHeight());

        TextView title = (TextView) ((android.view.ViewGroup) card.getChildAt(0)).getChildAt(1);
        TextView body = (TextView) card.getChildAt(1);
        assertEquals(2, title.getLineCount());
        int inTitle = title.getLayout().getLineBaseline(1) - title.getLayout().getLineBaseline(0);
        int toBody = body.getTop() + body.getBaseline() - card.getChildAt(0).getTop() - title.getTop() - title.getTotalPaddingTop() - title.getLayout().getLineBaseline(1);
        assertTrue(inTitle + " between the title's lines, " + toBody + " to the text", inTitle < toBody);
    }

    /** Two long names in large text take a line each, neither parted inside a word. */
    @org.robolectric.annotation.Config(fontScale = 1.3f)
    @Test public void aButtonKeepsItsNameOnOneLineInLargeText() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        AssistantNoticeView card = new AssistantNoticeView(activity, new AssistantUi.Palette());
        card.show(new AssistantNoticeView.Content("Antworten brauchen ein Modell auf diesem Handy.",
            "Gemma E2B ist das schnellere. WLAN empfohlen.", -1, false, "Modell wählen", () -> { },
            "Herunterladen", () -> { }, true));
        int width = Math.round(320 * activity.getResources().getDisplayMetrics().density);
        card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        card.layout(0, 0, width, card.getMeasuredHeight());

        android.view.ViewGroup buttons = (android.view.ViewGroup) card.getChildAt(card.getChildCount() - 1);
        for (int i = 0; i < buttons.getChildCount(); i++) {
            TextView button = (TextView) buttons.getChildAt(i);
            assertEquals(button.getText().toString(), 1, button.getLineCount());
            assertTrue(button.getLeft() >= 0 && button.getRight() <= buttons.getWidth());
        }
    }
}
