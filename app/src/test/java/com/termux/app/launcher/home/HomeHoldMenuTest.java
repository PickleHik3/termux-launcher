package com.termux.app.launcher.home;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.chrome.surface.PhysicalSurface;
import com.termux.app.chrome.surface.PhysicalSurfaceDrawable;
import com.termux.app.window.WindowLayer;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A hold on empty Home under Terl opens a small menu, not edit mode (decided 2026-11-28): Edit,
 * Add widget, Wallpaper, a divider, Float terminal and Settings (2026-12-11), on a solid
 * physical surface in the sheets layer, anchored at the press and kept on screen.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp")
public class HomeHoldMenuTest {

    @Test public void theRowsAreHomeActionsThenADividerThenTheRest() {
        assertEquals(Arrays.asList(HomeHoldMenu.Row.EDIT, HomeHoldMenu.Row.ADD_WIDGET,
            HomeHoldMenu.Row.WALLPAPER, HomeHoldMenu.Row.FLOAT_TERMINAL, HomeHoldMenu.Row.SETTINGS),
            HomeHoldMenu.rows());
        List<HomeHoldMenu.Row> starts = new ArrayList<>();
        for (HomeHoldMenu.Row row : HomeHoldMenu.rows()) if (HomeHoldMenu.startsGroup(row)) starts.add(row);
        assertEquals("one divider, above Float terminal", Arrays.asList(HomeHoldMenu.Row.FLOAT_TERMINAL), starts);
    }

    @Test public void eachRowRunsItsOwnAction() {
        List<String> ran = new ArrayList<>();
        HomeHoldMenu.Actions actions = new HomeHoldMenu.Actions() {
            @Override public void edit() { ran.add("edit"); }
            @Override public void addWidget() { ran.add("addWidget"); }
            @Override public void wallpaper() { ran.add("wallpaper"); }
            @Override public void floatTerminal() { ran.add("floatTerminal"); }
            @Override public void settings() { ran.add("settings"); }
        };
        for (HomeHoldMenu.Row row : HomeHoldMenu.rows()) HomeHoldMenu.run(row, actions);
        assertEquals(Arrays.asList("edit", "addWidget", "wallpaper", "floatTerminal", "settings"), ran);
    }

    @Test public void theCardStandsAtThePressAndFlipsAtTheEdges() {
        assertArrayEquals("its corner at the press", new int[] {100, 200},
            HomeHoldMenu.place(100, 200, 300, 400, 1080, 2340, 16));
        assertArrayEquals("near the right edge it opens to the press's left", new int[] {700, 200},
            HomeHoldMenu.place(1000, 200, 300, 400, 1080, 2340, 16));
        assertArrayEquals("near the bottom it opens above the press", new int[] {100, 1800},
            HomeHoldMenu.place(100, 2200, 300, 400, 1080, 2340, 16));
        assertArrayEquals("never off the screen", new int[] {16, 16},
            HomeHoldMenu.place(5, 5, 300, 400, 1080, 2340, 16));
        int[] tight = HomeHoldMenu.place(200, 300, 300, 400, 320, 420, 16);
        assertTrue("a room smaller than the card keeps it at the gap", tight[0] >= 0 && tight[1] >= 0);
    }

    @Test public void theCardOpensInTheSheetsLayerAtThePressOnASolidSurface() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight);
        FrameLayout root = new FrameLayout(activity);
        FrameLayout sheets = new FrameLayout(activity);
        sheets.setId(WindowLayer.SHEETS.hostId());
        root.addView(sheets, new FrameLayout.LayoutParams(-1, -1));
        activity.setContentView(root);
        lay(root);
        List<HomeHoldMenu.Row> chosen = new ArrayList<>();
        HomeHoldMenuView menu = new HomeHoldMenuView(activity, () -> 40f, chosen::add);

        int[] at = new int[2];
        sheets.getLocationOnScreen(at);
        assertTrue(menu.show(root, at[0] + 120f, at[1] + 300f));
        lay(root);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("in the sheets layer", sheets, menu.getParent());
        assertArrayEquals("the surface's corner at the press", new int[] {120, 300}, menu.surfaceCorner());
        assertTrue("the card wears the physical surface",
            menu.surface() instanceof PhysicalSurfaceDrawable);
        PhysicalSurface.Spec spec = ((PhysicalSurfaceDrawable) menu.surface()).spec();
        assertEquals("never see-through", 0xFF, spec.fill >>> 24);
        assertEquals(Arrays.asList(activity.getString(R.string.home_hold_menu_edit),
            activity.getString(R.string.home_hold_menu_add_widget),
            activity.getString(R.string.home_hold_menu_wallpaper),
            activity.getString(R.string.home_hold_menu_float_terminal),
            activity.getString(R.string.home_hold_menu_settings)), menu.rowLabels());

        // Five 48 dp rows with a divider between Wallpaper and Float terminal.
        List<View> children = menu.cardChildren();
        assertEquals(6, children.size());
        for (int i = 0; i < children.size(); i++) {
            View child = children.get(i);
            if (i == 3) {
                assertFalse("the divider", child instanceof TextView);
                assertEquals(1, child.getHeight());
            } else {
                assertTrue(child instanceof TextView);
                assertEquals("48 dp", 48, child.getHeight());
            }
        }

        // A pressed row shows the accent state layer; at rest it is clear.
        View row = children.get(0);
        assertNull("clear at rest", row.getBackground().getCurrent());
        row.setPressed(true);
        Drawable pressed = row.getBackground().getCurrent();
        assertTrue(pressed instanceof GradientDrawable);
        assertEquals(spec.pressed, ((GradientDrawable) pressed).getColor().getDefaultColor());
        row.setPressed(false);

        menu.clickRow(1);
        assertEquals("Add widget is chosen", Arrays.asList(HomeHoldMenu.Row.ADD_WIDGET), chosen);
        assertFalse("a row closes the card", menu.isOpen());

        // A touch outside the card closes it, and does nothing else.
        assertTrue(menu.show(root, at[0] + 120f, at[1] + 300f));
        lay(root);
        long now = android.os.SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 900f, 2000f, 0);
        menu.dispatchTouchEvent(down);
        assertFalse(menu.isOpen());
        assertEquals(1, chosen.size());
        assertNotNull(menu.getContentDescription());

        // A screen reader's click on the scrim closes it too.
        assertTrue(menu.show(root, at[0] + 120f, at[1] + 300f));
        assertTrue(menu.performClick());
        assertFalse(menu.isOpen());
    }

    @Test public void nearTheBottomRightTheSurfaceStillStandsInsideTheRoom() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight);
        FrameLayout root = new FrameLayout(activity);
        FrameLayout sheets = new FrameLayout(activity);
        sheets.setId(WindowLayer.SHEETS.hostId());
        root.addView(sheets, new FrameLayout.LayoutParams(-1, -1));
        activity.setContentView(root);
        lay(root);
        HomeHoldMenuView menu = new HomeHoldMenuView(activity, () -> 40f, row -> { });
        int[] at = new int[2];
        sheets.getLocationOnScreen(at);
        assertTrue(menu.show(root, at[0] + 1070f, at[1] + 2330f));
        lay(root);
        int[] corner = menu.surfaceCorner();
        assertEquals("opens to the press's left", 1070 - 240, corner[0]);
        assertTrue("opens above the press", corner[1] < 2330 && corner[1] >= 8);
    }

    private static void lay(@NonNull View root) {
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1080, 2340);
    }
}
