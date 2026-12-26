package com.termux.app.activities;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.google.android.material.appbar.MaterialToolbar;
import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** "Permissions & servic…" (issue 546): a page's whole name shows in Settings' heading. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ToolbarTitleFitTest {

    private final Context context = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(),
        com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);

    @Test public void aLongNameShowsWholeAndAShortOneKeepsItsSize() {
        MaterialToolbar toolbar = new MaterialToolbar(context);
        toolbar.setTitleTextAppearance(context, com.google.android.material.R.style.TextAppearance_Material3_HeadlineMedium);
        float full = context.getResources().getDimension(R.dimen.settings_heading_text);
        float density = context.getResources().getDisplayMetrics().density;

        TextView title = titled(toolbar, "Permissions & services and more");
        assertTrue(title.getTextSize() < full);
        assertTrue("it fits between the bar's two buttons",
            title.getPaint().measureText(title.getText().toString()) <= (411 - 60 - 48) * density);

        assertEquals(full, titled(toolbar, "System").getTextSize(), 0.5f);
    }

    private static TextView titled(MaterialToolbar toolbar, String name) {
        toolbar.setTitle(name);
        ToolbarTitleFit.apply(toolbar);
        for (int i = 0; i < toolbar.getChildCount(); i++) {
            View child = toolbar.getChildAt(i);
            if (child instanceof TextView) return (TextView) child;
        }
        throw new AssertionError("no title");
    }
}
