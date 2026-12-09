package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.tiling.WindowKind;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Home's dock over the keyboard (calm bar, "Keyboard up"): the top row folds away and the app row
 * does not change at all; and the app row's divider and page dots stand where the design puts them.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarFoldViewTest {

    private static final int WIDTH = 360;
    private static final int TWO_ROWS = Math.round(ControlBarPlacement.HOME_HEIGHT_DP);
    private static final int APP_ROW = Math.round(StatusPlacement.homeDockThicknessDp(false));
    private final List<String> heard = new ArrayList<>();
    private ControlBarView view;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { heard.add("mark " + index); }
            @Override public void onTool(@NonNull ControlBarTool tool) { heard.add("tool " + tool); }
            @Override public void onPinnedApp(int index) { heard.add("app " + index); }
            @Override public void onPinnedAppHeld(int index, @NonNull android.graphics.Rect cell) {
                heard.add("held " + index);
            }
            @Override public void onBarHeld() { heard.add("bar held"); }
        });
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < 12; i++) apps.add(new ControlBarView.PinnedApp(null, "App " + i, "app" + i));
        view.setPinnedApps(apps);
        view.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.setForm(ControlBarForm.TWO_ROWS);
        lay(TWO_ROWS);
    }

    private void lay(int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, height);
    }

    /** The app row as the view stands: every cell's left and its height above the view's bottom. */
    private float[] appRow() {
        AppDeckLayout.Geometry g = view.deckGeometry();
        float top = view.contentTopPx();
        float bottom = view.getHeight();
        RectF nav = view.zoneBounds(ControlBarRows.Zone.NAVIGATION);
        RectF search = view.zoneBounds(ControlBarRows.Zone.SEARCH);
        return new float[] {g.deckLeft, g.deckRight, g.slotLeft(0), g.slotLeft(g.perPage - 1), g.targetPx,
            g.pillLeft, nav.left, search.left, bottom - (top + g.iconCentreY), bottom - (top + g.deckBottom),
            bottom - (top + nav.centerY()), g.perPage, g.pages};
    }

    @Test public void theAppRowDoesNotMoveAsTheKeyboardComesUpAndGoesDown() {
        float[] rest = appRow();
        // The keyboard is asked up: one row, the fold not begun. The bounds stay both rows'.
        view.setForm(ControlBarForm.ONE_ROW);
        assertEquals(TWO_ROWS, view.morphBoundsPx());
        assertTrue("the deck stays", view.deckShown());
        assertArrayEquals("asked up", rest, appRow());
        // Half way: still both rows' bounds, nothing laid out.
        view.setFold(0.5f);
        assertEquals(TWO_ROWS, view.morphBoundsPx());
        assertArrayEquals("half folded", rest, appRow());
        // Folded: the bounds become the app row's, laid out once.
        view.setFold(1f);
        assertEquals(APP_ROW, view.morphBoundsPx());
        lay(APP_ROW);
        assertArrayEquals("folded", rest, appRow());
        // Going down: both rows' bounds at once, as the fold opens.
        view.setForm(ControlBarForm.TWO_ROWS);
        assertEquals(TWO_ROWS, view.morphBoundsPx());
        lay(TWO_ROWS);
        view.setFold(0.3f);
        assertArrayEquals("opening", rest, appRow());
        view.setFold(0f);
        assertEquals(TWO_ROWS, view.morphBoundsPx());
        assertArrayEquals("open", rest, appRow());
    }

    @Test public void theFoldedTopRowTakesNoTouch() {
        RectF dot = view.zoneBounds(ControlBarRows.Zone.MARKS);
        assertFalse(dot.isEmpty());
        assertEquals(0, view.virtualViewAt(dot.centerX(), dot.centerY()));
        view.setForm(ControlBarForm.ONE_ROW);
        view.setFold(1f);
        lay(APP_ROW);
        RectF folded = view.zoneBounds(ControlBarRows.Zone.MARKS);
        assertNotEquals(0, view.virtualViewAt(folded.centerX(), folded.centerY()));
        // Mid-way back down the touches read the settled form: two rows, the page dots live.
        view.setForm(ControlBarForm.TWO_ROWS);
        view.setFold(0.6f);
        lay(TWO_ROWS);
        RectF open = view.zoneBounds(ControlBarRows.Zone.MARKS);
        assertEquals(0, view.virtualViewAt(open.centerX(), open.centerY()));
    }

    @Test public void aWorkspaceHasNoFold() {
        view.setRows(ControlBarRows.of(ControlBarFront.workspace(1, WindowKind.SHELL, Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL)), 1)));
        view.setForm(ControlBarForm.ONE_ROW);
        int bounds = view.morphBoundsPx();
        view.setFold(0.5f);
        assertEquals(bounds, view.morphBoundsPx());
        assertFalse(view.deckShown());
    }

    @Test public void withoutStatusInTheDockTheKeyboardChangesNothing() {
        view.setStatusInDock(false);
        lay(APP_ROW);
        assertEquals(APP_ROW, view.morphBoundsPx());
        assertTrue("the app row alone is the deck", view.deckShown());
        float[] rest = appRow();
        view.setForm(ControlBarForm.ONE_ROW);
        view.setFold(0.5f);
        assertEquals(APP_ROW, view.morphBoundsPx());
        assertArrayEquals("folding", rest, appRow());
    }

    /** The thin divider stands in the air between the apps and the four-arrow button, inside the deck's height. */
    @Test public void theDividerStandsBetweenTheAppsAndTheFourArrowButton() {
        AppDeckLayout.Geometry g = view.deckGeometry();
        float left = g.dividerLeft(1f);
        float right = left + AppDeckLayout.DIVIDER_DP;
        assertTrue("after the deck", left > g.deckRight);
        assertTrue("before the pill", right < g.pillLeft);
        assertEquals("centred in the air", left - g.deckRight, g.pillLeft - right, 1e-3f);
        assertTrue(g.dividerTop(1f) >= g.deckTop);
        assertTrue(g.dividerBottom(1f) <= g.deckBottom);
        assertTrue(g.dividerBottom(1f) - g.dividerTop(1f) > g.deckHeight() / 2f);
    }

    /** The page dots stand small under the icons, centred under the deck, inside its bottom band. */
    @Test public void thePageDotsStandUnderTheIcons() {
        AppDeckLayout.Geometry g = view.deckGeometry();
        assertTrue("twelve apps take more than one page", g.pages > 1);
        float railLeft = g.railLeft(1f);
        float railRight = railLeft + g.railWidth(1f);
        assertEquals((g.deckLeft + g.deckRight) / 2f, (railLeft + railRight) / 2f, 1e-3f);
        assertTrue(railLeft > g.deckLeft && railRight < g.deckRight);
        float h = AppDeckLayout.RAIL_SEGMENT_HEIGHT_DP;
        assertTrue("inside the deck", g.railCentreY + h / 2f <= g.deckBottom);
        assertTrue("in its bottom band", g.railCentreY - h / 2f >= g.deckBottom - AppDeckLayout.RAIL_BAND_DP);
        float iconBottom = g.iconCentreY + com.termux.app.launcher.icon.AppDeckGeometry.diameterPx(1f) / 2f;
        assertTrue("below the icons (" + iconBottom + ")", g.railCentreY - h / 2f >= iconBottom);
    }

    private static void assertArrayEquals(String label, float[] expected, float[] actual) {
        org.junit.Assert.assertArrayEquals(label, expected, actual, 1e-3f);
    }
}
