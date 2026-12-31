package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.Drawable;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.surfaces.EditSurfaceLook;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.HashSet;
import java.util.Set;

/** The picker wears the sheets' glass only while it is open: a closed sheet holds no Live slot. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w411dp-h918dp-420dpi", application = Application.class)
public class WidgetPickerGlassTest {

    @Test
    public void closedPickerReleasesGlass() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ContextThemeWrapper themed = new ContextThemeWrapper(activity,
            R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        FrameLayout content = new FrameLayout(themed);
        activity.setContentView(content, new ViewGroup.LayoutParams(1080, 2412));
        WidgetPickerSheetView picker = new WidgetPickerSheetView(themed, item -> { });
        content.addView(picker, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Set<View> worn = new HashSet<>();
        picker.setSheetGlass(new EditSurfaceLook.Glass() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                worn.add(anchor);
                return null;
            }
            @Override public void release(@NonNull View anchor) { worn.remove(anchor); }
        });
        View card = picker.cardForTest();
        assertFalse("before open", worn.contains(card));
        picker.open();
        assertTrue("open", worn.contains(card));
        picker.closeImmediate();
        assertFalse("after close", worn.contains(card));
        picker.open();
        assertEquals("reopened", 1, worn.size());
        assertTrue(worn.contains(card));
    }

    /** Every word on the sheet, the rows' too, is written in what the glass says reads there; a closed picker asks nothing. */
    @Test
    public void everyWordOnTheSheetWearsTheInkThatReadsOnItsGlass() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ContextThemeWrapper themed = new ContextThemeWrapper(activity,
            R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        FrameLayout content = new FrameLayout(themed);
        activity.setContentView(content, new ViewGroup.LayoutParams(1080, 2412));
        WidgetPickerSheetView picker = new WidgetPickerSheetView(themed, item -> { });
        content.addView(picker, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        int[] red = {0x40};
        int[] asked = {0};
        picker.setSheetGlass(new EditSurfaceLook.Glass() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            // A see-through ink comes back opaque and marked, so a word that skipped the glass shows.
            @Override public int ink(@NonNull View anchor, int themeInk) {
                asked[0]++;
                assertSame("where the open sheet rests, not where it slides", picker, anchor);
                return 0xFF000000 | red[0] << 16 | (themeInk >>> 24);
            }
        });
        assertEquals("a closed picker asks nothing", 0, asked[0]);
        picker.adapter().submit(java.util.Collections.singletonList(new WidgetAppGroup(0, "calendar.pkg",
            "Calendar", new android.graphics.drawable.ColorDrawable(1), java.util.Collections.emptyList(), 2)));
        picker.open();
        picker.showNotice("Nothing here");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertWords(picker, 0xFF4000FF, 0xFF4000B3);
        red[0] = 0x80;
        picker.redress();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertWords(picker, 0xFF8000FF, 0xFF8000B3);
    }

    private static void assertWords(WidgetPickerSheetView picker, int names, int quieter) {
        android.widget.TextView notice = picker.findViewWithTag("notice");
        assertEquals("the notice", names, notice.getCurrentTextColor());
        picker.list().measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1500, View.MeasureSpec.EXACTLY));
        picker.list().layout(0, 0, 1080, 1500);
        View row = picker.list().getChildAt(0);
        String[] tags = {"label", "count", "chevron"};
        for (String tag : tags) {
            android.widget.TextView word = row.findViewWithTag(tag);
            assertEquals(tag, "label".equals(tag) ? names : quieter, word.getCurrentTextColor());
            assertEquals(tag + " is quiet by its colour alone", 1f, word.getAlpha(), 0f);
        }
    }
}
