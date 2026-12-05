package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
}
