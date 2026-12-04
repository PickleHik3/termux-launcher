package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.surfaces.EditSurfaceLook;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** The Home widget edit bar wears the host's sheets' glass, and the solid sheet fill without one. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WidgetPaneFrameEditBarGlassTest {

    private static WidgetPaneFrame.Host host(@Nullable EditSurfaceLook.Glass glass) {
        return new WidgetPaneFrame.Host() {
            @Override public boolean editWidgets() { return true; }
            @Override public int widgetGridColumns() { return 4; }
            @Override public int widgetGridRows() { return 4; }
            @Override public void setWidgetGrid(int columns, int rows) { }
            @Nullable @Override public EditSurfaceLook.Glass sheetGlass() { return glass; }
        };
    }

    private static WidgetPaneFrame page(WidgetPaneFrame.Host host) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        WidgetPaneFrame page = (WidgetPaneFrame) LayoutInflater.from(activity)
            .inflate(R.layout.view_widget_pane, null);
        page.setHost(host);
        page.applyWidgetEditing(true);
        return page;
    }

    @Test
    public void widgetEditBarUsesHostSheetsGlass() {
        List<View> asked = new ArrayList<>();
        WidgetPaneFrame withGlass = page(host((radiusPx, anchor) -> {
            asked.add(anchor);
            return null;
        }));
        assertNotNull(withGlass.editBar());
        assertEquals("the host's glass is asked once, for the bar's strip", 1, asked.size());
        assertEquals(withGlass.editBar(), asked.get(0).getParent());

        // No glass from the host: the solid sheet fill, and no ask.
        WidgetPaneFrame solid = page(host(null));
        assertNotNull(solid.editBar());
        assertNotNull(((android.view.ViewGroup) solid.editBar()).getChildAt(0).getBackground());
    }

    @Test
    public void endingASessionReleasesTheGlassAndReopeningAsksAgain() {
        List<View> asked = new ArrayList<>();
        List<View> released = new ArrayList<>();
        WidgetPaneFrame page = page(host(new EditSurfaceLook.Glass() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                asked.add(anchor);
                return null;
            }

            @Override public void release(@NonNull View anchor) {
                released.add(anchor);
            }
        }));
        assertEquals(1, asked.size());
        assertEquals(0, released.size());

        page.applyWidgetEditing(false);
        assertEquals("Done or Back hides the bar: its glass goes", 1, released.size());
        assertEquals(asked.get(0), released.get(0));

        page.applyWidgetEditing(true);
        assertEquals("a new session asks again", 2, asked.size());
    }
}
