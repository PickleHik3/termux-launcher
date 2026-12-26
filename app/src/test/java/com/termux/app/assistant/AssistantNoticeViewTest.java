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

/** The Assistant's notice card, laid out with real letters. */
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

        TextView title = (TextView) card.getChildAt(0);
        TextView body = (TextView) card.getChildAt(1);
        assertEquals(2, title.getLineCount());
        int inTitle = title.getLayout().getLineBaseline(1) - title.getLayout().getLineBaseline(0);
        int toBody = body.getTop() + body.getBaseline() - title.getTop() - title.getLayout().getLineBaseline(1);
        assertTrue(inTitle + " between the title's lines, " + toBody + " to the text", inTitle < toBody);
    }
}
