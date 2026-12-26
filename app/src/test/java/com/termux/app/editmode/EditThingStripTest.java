package com.termux.app.editmode;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** The strip under the miniature stands whole across a phone in every language ("Клавиатура" ran off its edge). */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class EditThingStripTest {

    /** A 411 dp phone less the strip's 8 dp from each edge. */
    private static final int WIDTH_DP = 395;

    @Test @Config(qualifiers = "ru-w411dp-h914dp-420dpi")
    public void sixThingsStandWholeInRussian() {
        ViewGroup row = row();
        assertEquals("nothing to scroll", 0, Math.max(0, row.getWidth() - ((View) row.getParent()).getWidth()));
        for (int i = 0; i < row.getChildCount(); i++) {
            TextView chip = (TextView) row.getChildAt(i);
            assertEquals(chip.getText() + " is whole", 0, chip.getLayout().getEllipsisCount(0));
            assertTrue(chip.getText() + " is a finger wide", chip.getWidth()
                >= Math.round(48 * chip.getResources().getDisplayMetrics().density));
        }
    }

    @Test public void namesThatFitKeepTheirFullWidthsAndOnesThatCannotScroll() {
        assertArrayEquals(new int[] {60, 60, 60}, EditThingStrip.widths(180, new int[] {48, 50, 48}, 60));
        assertArrayEquals("a long name takes what the short ones spare",
            new int[] {54, 80, 54}, EditThingStrip.widths(188, new int[] {48, 80, 48}, 60));
        assertArrayEquals("too much even then: full widths, and the row scrolls",
            new int[] {60, 80, 60}, EditThingStrip.widths(170, new int[] {48, 80, 48}, 60));
    }

    private static ViewGroup row() {
        Context context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
            R.style.Theme_TermuxApp_DayNight_NoActionBar);
        EditThingStrip strip = new EditThingStrip(context, thing -> { });
        strip.setLit(EditThingStrip.THINGS[0]);
        int width = Math.round(WIDTH_DP * context.getResources().getDisplayMetrics().density);
        strip.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        strip.layout(0, 0, width, strip.getMeasuredHeight());
        return (ViewGroup) strip.getChildAt(0);
    }
}
