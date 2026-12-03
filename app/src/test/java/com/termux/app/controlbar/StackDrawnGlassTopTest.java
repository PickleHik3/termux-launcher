package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The peek card rides on the keyboard's glass, not on anything else the column shows. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class StackDrawnGlassTopTest {

    private static void layout(View v, int w, int h) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
    }

    @Test
    public void aDockRowAloneLeavesThePeekAtRestAndTheGlassMovesIt() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LinearLayout stack = new LinearLayout(activity);
        stack.setOrientation(LinearLayout.VERTICAL);
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        View dockRow = new View(activity);
        FrameLayout glass = new FrameLayout(activity);
        column.addView(dockRow, new LinearLayout.LayoutParams(400, 40));
        column.addView(glass, new LinearLayout.LayoutParams(400, 300));
        stack.addView(column, new LinearLayout.LayoutParams(400, 340));

        glass.setVisibility(View.GONE);
        layout(stack, 400, 340);
        assertEquals("only the dock row shows", -1, StackDrawnTop.glassTopPx(glass, stack));
        assertEquals("the column's top is the dock row's", 0,
            StackDrawnTop.keyboardTopPx(column, false));

        glass.setVisibility(View.VISIBLE);
        layout(stack, 400, 340);
        assertEquals(40, StackDrawnTop.glassTopPx(glass, stack));
        glass.setTranslationY(120f);
        assertEquals(160, StackDrawnTop.glassTopPx(glass, stack));
        column.setTranslationY(10f);
        assertEquals(170, StackDrawnTop.glassTopPx(glass, stack));
        assertEquals(-1, StackDrawnTop.glassTopPx(glass, null));
        assertEquals(-1, StackDrawnTop.glassTopPx(new View(activity), stack));
    }

    @Test
    public void aHiddenGlassGivesTheCurrentDressedSideNotItsStaleLayout() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LinearLayout stack = new LinearLayout(activity);
        FrameLayout glass = new FrameLayout(activity);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(300, 100);
        params.leftMargin = 20;
        stack.addView(glass, params);
        layout(stack, 400, 100);
        assertEquals("shown: where it is laid out", 20, StackDrawnTop.glassLeftPx(glass, stack, 7));
        glass.setVisibility(View.GONE);
        assertEquals("hidden: the dressed gap", 7, StackDrawnTop.glassLeftPx(glass, stack, 7));
        assertEquals(7, StackDrawnTop.glassLeftPx(null, stack, 7));
    }

    @Test
    public void aGlassWhoseParentIsHiddenGivesTheCurrentDressedSide() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LinearLayout stack = new LinearLayout(activity);
        FrameLayout container = new FrameLayout(activity);
        FrameLayout glass = new FrameLayout(activity);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(300, 100);
        params.leftMargin = 20;
        container.addView(glass, params);
        stack.addView(container, new LinearLayout.LayoutParams(400, 100));
        layout(stack, 400, 100);
        assertEquals(20, StackDrawnTop.glassLeftPx(glass, stack, 7));
        container.setVisibility(View.GONE);
        assertEquals("the gap changed while hidden", 11, StackDrawnTop.glassLeftPx(glass, stack, 11));
    }
}
