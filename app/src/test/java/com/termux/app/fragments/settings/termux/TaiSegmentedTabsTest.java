package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Looper;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.FrameLayout;

import com.google.android.material.button.MaterialButton;
import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** The segments' words are whole: how long to keep notifications read "7 Ta…, 30 T…" in German. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h914dp-420dpi")
public class TaiSegmentedTabsTest {

    @Test public void fourChoicesInACardAreWhole() {
        TaiSegmentedTabs tabs = laidOut(328, "7 Tage", "30 Tage", "90 Tage", "1 Jahr");
        assertWhole(tabs);
        assertEquals("they share the row", tabs.getChildAt(0).getWidth(), tabs.getChildAt(3).getWidth(), 2f);
    }

    @Test public void aLongChoiceTakesRoomTheShortOnesSpare() {
        assertWhole(laidOut(328, "Installiert", "Chat", "Spracherkennung"));
    }

    @Test public void onlyTheChosenOneCarriesTheCheckAndOnlyWhereItFits() {
        TaiSegmentedTabs roomy = laidOut(328, "1", "2", "3");
        assertNotNull(button(roomy, 0).getIcon());
        assertNull(button(roomy, 1).getIcon());
        roomy.select(1, false);
        assertNull(button(roomy, 0).getIcon());
        assertNotNull(button(roomy, 1).getIcon());
        assertNull("no room beside the word", button(laidOut(328, "7 Tage", "30 Tage", "90 Tage", "1 Jahr"), 0).getIcon());
    }

    private static void assertWhole(TaiSegmentedTabs tabs) {
        for (int i = 0; i < tabs.getChildCount(); i++) {
            assertEquals(button(tabs, i).getText() + " is whole", 0, button(tabs, i).getLayout().getEllipsisCount(0));
        }
    }

    private static MaterialButton button(TaiSegmentedTabs tabs, int index) {
        return (MaterialButton) tabs.getChildAt(index);
    }

    private static TaiSegmentedTabs laidOut(int widthDp, String... labels) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        Context context = new ContextThemeWrapper(activity, R.style.Theme_TermuxApp_DayNight_NoActionBar);
        TaiSegmentedTabs tabs = new TaiSegmentedTabs(context);
        tabs.setLabels(labels);
        tabs.select(0, false);
        float density = context.getResources().getDisplayMetrics().density;
        int width = Math.round(widthDp * density);
        FrameLayout window = new FrameLayout(activity);
        activity.setContentView(window);
        window.addView(tabs, new FrameLayout.LayoutParams(width, Math.round(42 * density)));
        for (int pass = 0; pass < 3; pass++) {
            window.measure(View.MeasureSpec.makeMeasureSpec(Math.round(411 * density), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(Math.round(914 * density), View.MeasureSpec.EXACTLY));
            window.layout(0, 0, window.getMeasuredWidth(), window.getMeasuredHeight());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
        return tabs;
    }
}
