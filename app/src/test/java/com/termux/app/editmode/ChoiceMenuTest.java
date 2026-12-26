package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** The choice a folded row shows, with real letters: smaller words first, dots only past the smallest. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 34}, application = Application.class, qualifiers = "w411dp-h918dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ChoiceMenuTest {

    /** The menu given {@code share} of the room its choice wants at full size. */
    @NonNull
    private static ChoiceMenu shown(float share) {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        LinearLayout chips = new LinearLayout(activity);
        TextView chip = new TextView(activity);
        chip.setText("Системные значки");
        chip.setClickable(true);
        chip.setSelected(true);
        chips.addView(chip);
        ChoiceMenu menu = new ChoiceMenu(activity, chips);
        int around = menu.getTotalPaddingLeft() + menu.getTotalPaddingRight();
        int width = around + Math.round(share * menu.getPaint().measureText(menu.getText().toString()));
        for (int i = 0; i < 2; i++) {
            menu.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            menu.layout(0, 0, menu.getMeasuredWidth(), menu.getMeasuredHeight());
        }
        return menu;
    }

    @Test
    public void aLongChoiceShrinksBeforeAnyOfItIsCut() {
        ChoiceMenu roomy = shown(1.2f);
        ChoiceMenu tight = shown(0.88f);
        assertEquals("Системные значки".length(), tight.getLayout().getLineEnd(0));
        assertEquals("nothing cut", 0, tight.getLayout().getEllipsisCount(0));
        assertTrue(tight.getTextSize() + " < " + roomy.getTextSize(), tight.getTextSize() < roomy.getTextSize());
    }

    @Test
    public void aChoiceTooLongAtTheSmallestSizeSaysSoWithDots() {
        assertTrue(shown(0.6f).getLayout().getEllipsisCount(0) > 0);
    }
}
