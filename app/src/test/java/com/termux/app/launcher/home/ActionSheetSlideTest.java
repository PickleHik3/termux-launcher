package com.termux.app.launcher.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.ContextThemeWrapper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;


import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.termux.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The sheet opens and closes by its slide, and a drag-dismissed sheet opens again. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w411dp-h918dp-420dpi", application = Application.class)
public class ActionSheetSlideTest {
    private final List<String> steps = new ArrayList<>();
    private ActionSheet sheet;
    private ContextThemeWrapper themed;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        themed = new ContextThemeWrapper(activity,
            R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        FrameLayout content = new FrameLayout(themed);
        activity.setContentView(content, new ViewGroup.LayoutParams(1080, 2412));
        sheet = new ActionSheet(themed, new ActionSheet.Listener() {
            @Override public void onSheetClosed() { steps.add("closed"); }
            @Override public void onSheetGone() { steps.add("gone"); }
        });
        content.addView(sheet, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void open() {
        sheet.open("Terminal", TerminalActionsSheet.rows(themed, false, true, 7),
            row -> steps.add("door " + row.token));
    }

    @Test public void aRowsCloseRunsItsActionAfterTheSheetIsHidden() {
        open();
        idle(1000);
        assertTrue(sheet.isOpen());
        View c = sheet.findViewById(R.id.action_sheet_card);
        assertEquals("the card stands on the bottom edge", sheet.getHeight(), c.getBottom());
        View row = sheet.rowFor(TerminalActionsSheet.Action.SET_WALLPAPER);
        assertNotNull(row);
        row.performClick();
        assertTrue("still sliding away: " + steps, steps.isEmpty());
        idle(1000);
        assertEquals(View.GONE, sheet.getVisibility());
        assertEquals(0f, sheet.cardTranslationYForTest(), 0f);
        assertEquals(Arrays.asList("closed", "door SET_WALLPAPER", "gone"), steps);
    }

    @Test public void aReopenAfterADragDismissEndsExpandedAtRest() {
        open();
        idle(1000);
        sheet.behaviorForTest().setState(BottomSheetBehavior.STATE_HIDDEN);
        idle(2000);
        assertEquals(View.GONE, sheet.getVisibility());
        assertEquals(BottomSheetBehavior.STATE_HIDDEN, sheet.behaviorForTest().getState());
        open();
        idle(1000);
        assertTrue(sheet.isOpen());
        assertEquals(View.VISIBLE, sheet.getVisibility());
        assertEquals(BottomSheetBehavior.STATE_EXPANDED, sheet.behaviorForTest().getState());
        assertEquals(0f, sheet.cardTranslationYForTest(), 0f);
    }

    @Test public void aFingerSlippingDownOnARowLeavesTheSheetUp() {
        open();
        idle(1000);
        dragDownFromARow(50);
        assertEquals("nothing ran and nothing closed", new ArrayList<String>(), steps);
        assertTrue(sheet.isOpen());
        assertEquals(View.VISIBLE, sheet.getVisibility());
    }

    @Test public void aQuickFlickDownOnARowPutsTheSheetAway() {
        open();
        idle(1000);
        dragDownFromARow(8);
        assertEquals("closed, and no row ran", Arrays.asList("closed", "gone"), steps);
        assertEquals(View.GONE, sheet.getVisibility());
    }

    /** The same 120 px down from a row's middle, a tenth of it every {@code stepMs}. */
    private void dragDownFromARow(long stepMs) {
        View row = sheet.rowFor(TerminalActionsSheet.Action.RESET);
        assertNotNull(row);
        Rect at = new Rect();
        assertTrue(row.getGlobalVisibleRect(at));
        long down = SystemClock.uptimeMillis();
        touch(MotionEvent.ACTION_DOWN, down, at.centerX(), at.centerY());
        for (int step = 1; step <= 10; step++) {
            idle(stepMs);
            touch(MotionEvent.ACTION_MOVE, down, at.centerX(), at.centerY() + step * 12);
        }
        touch(MotionEvent.ACTION_UP, down, at.centerX(), at.centerY() + 120);
        idle(1000);
    }

    private void touch(int action, long down, float x, float y) {
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        sheet.dispatchTouchEvent(event);
        event.recycle();
    }

    private static void idle(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }
}
