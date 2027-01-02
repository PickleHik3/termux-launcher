package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.RectF;
import android.text.Layout;
import android.text.TextPaint;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.ControlBarToolOrder;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.GraphicsMode;

/**
 * A name under a Dock icon keeps inside what it stands on: "Trackpad" stuck out of the round end of its group.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NameFitTest {

    // A group of three as pong's density places it: 40 dp cells, names on a line 14 px from the bottom.
    private static final float CELL = 106f, HEIGHT = 100f, BASELINE = 86f;

    @Test public void aNameAtAGroupsRoundEndMovesInAndStaysInside() {
        RectF group = new RectF(0f, 0f, 3 * CELL, HEIGHT);
        NameFit fit = new NameFit();
        fit.begin(new RectF(2 * CELL, 0f, 3 * CELL, HEIGHT));
        fit.keepIn(group, HEIGHT / 2f, BASELINE, 0f);
        fit.place(2.5f * CELL, 96f, fit.scaleOf(96f, 0.7f));
        float right = fit.centre + 96f * fit.scale / 2f;
        assertTrue("its last letter is inside the curve", inside(group, HEIGHT / 2f, right, BASELINE));
        assertTrue("and it is still in its own cell", fit.centre - 96f * fit.scale / 2f >= 2 * CELL - 0.01f);
        assertTrue("barely smaller", fit.scale > 0.9f);
        // A short name there has the room already.
        fit.place(2.5f * CELL, 60f, fit.scaleOf(60f, 0.7f));
        assertEquals(2.5f * CELL, fit.centre, 0f);
        assertEquals(1f, fit.scale, 0f);
    }

    @Test public void aShortNameTakesTheSizeOfTheLongOneBesideItAndStaysInItsMiddle() {
        NameFit fit = new NameFit();
        fit.begin(new RectF(0f, 0f, CELL, HEIGHT));
        float shared = fit.scaleOf(1.25f * CELL, 0.7f);
        fit.place(CELL / 2f, 60f, shared);
        assertEquals(0.8f, fit.scale, 0.001f);
        assertEquals(CELL / 2f, fit.centre, 0f);
    }

    @Test public void aNameIsCutOnlyWhereItsOwnPlaceIsTooNarrow() {
        RectF group = new RectF(0f, 0f, 3 * CELL, HEIGHT);
        float middle = widestIn(1, group), end = widestIn(2, group);
        assertTrue("the round end takes less", end < middle);
        assertEquals("the middle only keeps clear of its own corners",
            (CELL - 2f * NameFit.insetPx(30f, HEIGHT - BASELINE)) / 0.7f, middle, 0.01f);

        TextPaint paint = new TextPaint();
        paint.setTextSize(24f);
        NameLine name = new NameLine("Recherche", paint);
        float whole = Layout.getDesiredWidth("Recherche", paint);
        assertEquals(0, name.within(whole).getEllipsisCount(0));
        Layout cut = name.within(whole * 0.6f);
        assertTrue(cut.getEllipsisCount(0) > 0);
        assertTrue(cut.getLineWidth(0) <= whole * 0.6f);
        assertSame("made once for a place, not per frame", cut, name.within(whole * 0.6f));
    }

    /**
     * The words under the Workspace Dock's six tools are whole, and near their full size, in every
     * language: "Float pane" was cut in all of the translated ones, and "New terminal" shrank the rest.
     */
    @Test @org.robolectric.annotation.Config(qualifiers = "w411dp-h914dp-420dpi")
    public void theWorkspaceDocksWordsAreWholeInEveryLanguage() {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        float density = app.getResources().getDisplayMetrics().density;
        // A seventh of the bar each, less the curve and the air at a group's round end.
        float room = (411 - 2 * 8) / 7f * density - 2 * 3 * density;
        String[] tools = {ControlBarToolOrder.id(ControlBarTool.NEW_TERMINAL), "pane.float", "overview.toggle",
            ControlBarToolOrder.id(ControlBarTool.NAVIGATION), ControlBarToolOrder.id(ControlBarTool.SEARCH),
            ControlBarToolOrder.id(ControlBarTool.KEYBOARD), ControlBarToolOrder.id(ControlBarTool.MOUSE_MODE)};
        TextPaint paint = new TextPaint();
        paint.setTextSize(9f * density);
        for (String language : new String[] {"en", "de", "es", "fr", "pt", "ru"}) {
            android.content.res.Configuration spoken =
                new android.content.res.Configuration(app.getResources().getConfiguration());
            spoken.setLocale(java.util.Locale.forLanguageTag(language));
            for (String tool : tools) {
                String word = DockActionFace.caption(app.createConfigurationContext(spoken), tool);
                float scale = room / Layout.getDesiredWidth(word, paint);
                assertTrue(language + ": " + word + " fits at " + scale + " of its size", scale >= 0.75f);
            }
        }
    }

    /**
     * Search stands in a tenth of Home's Dock, the narrowest place a shipped word has: near its full
     * size in every language, so it is still whole with large text (French "Recherche" was cut).
     */
    @Test @org.robolectric.annotation.Config(qualifiers = "w411dp-h914dp-420dpi")
    public void homesSearchWordIsNearItsFullSizeInEveryLanguage() {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        float density = app.getResources().getDisplayMetrics().density;
        float room = (411 - 2 * 8) / 10f * density - 2 * 3 * density;
        TextPaint paint = new TextPaint();
        paint.setTextSize(9f * density);
        for (String language : new String[] {"en", "de", "es", "fr", "pt", "ru"}) {
            android.content.res.Configuration spoken =
                new android.content.res.Configuration(app.getResources().getConfiguration());
            spoken.setLocale(java.util.Locale.forLanguageTag(language));
            String word = DockActionFace.caption(app.createConfigurationContext(spoken),
                ControlBarToolOrder.id(ControlBarTool.SEARCH));
            float scale = room / Layout.getDesiredWidth(word, paint);
            // Large text is 1.3 of this, and a word is cut under 0.7 of its size.
            assertTrue(language + ": " + word + " fits at " + scale + " of its size", scale >= 0.7f * 1.3f);
        }
    }

    private static float widestIn(int column, RectF group) {
        RectF cell = new RectF(column * CELL, 0f, (column + 1) * CELL, HEIGHT);
        NameFit fit = new NameFit();
        fit.begin(cell);
        fit.keepIn(cell, 30f, BASELINE, 0f);
        fit.keepIn(group, HEIGHT / 2f, BASELINE, 0f);
        return fit.widest(0.7f);
    }

    /** Whether a point near the bottom right is inside the rounded rectangle. */
    private static boolean inside(RectF shape, float corner, float x, float y) {
        float dx = x - (shape.right - corner), dy = y - (shape.bottom - corner);
        return x <= shape.right && (dx <= 0f || dy <= 0f || Math.hypot(dx, dy) <= corner + 0.01);
    }
}
