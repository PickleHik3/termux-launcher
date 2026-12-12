package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** The search pill cuts a long query from its start, once: a redraw that changed nothing measures nothing. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AppDrawerSearchPillRedrawTest {

    @Test public void aRedrawThatChangedNothingMeasuresNothing() {
        AppDrawerSearchPillView pill = new AppDrawerSearchPillView(ApplicationProvider.getApplicationContext());
        String query = "a query typed long enough to run past the pill's room on any phone";
        pill.setQuery(query, query.length());
        pill.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(140, View.MeasureSpec.EXACTLY));
        pill.layout(0, 0, 600, 140);
        Canvas canvas = new Canvas(Bitmap.createBitmap(600, 140, Bitmap.Config.ARGB_8888));
        pill.draw(canvas);
        int first = pill.measuresForTest();
        assertTrue(first > 0);
        // A per-character cut measured once per character dropped: dozens for this query.
        assertTrue("cut with a handful of measures, not one per character: " + first, first < 12);
        pill.draw(canvas);
        pill.draw(canvas);
        assertEquals(first, pill.measuresForTest());
    }
}
