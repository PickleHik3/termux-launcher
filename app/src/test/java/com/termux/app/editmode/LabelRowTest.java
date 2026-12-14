package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class LabelRowTest {

    /** A view of a fixed natural size that fills whatever exact width it is given. */
    private static View box(int width, int height) {
        return new View(ApplicationProvider.getApplicationContext()) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                setMeasuredDimension(MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY
                    ? MeasureSpec.getSize(widthSpec) : width, height);
            }
        };
    }

    private static LabelRow row(View label, View controls, int width) {
        LabelRow row = new LabelRow(ApplicationProvider.getApplicationContext(), label, controls, 8, 52, 12, 4);
        row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        row.layout(0, 0, row.getMeasuredWidth(), row.getMeasuredHeight());
        return row;
    }

    @Test public void theFitRuleCountsTheGap() {
        assertTrue(LabelRow.fitsOneRow(100, 192, 8, 300));
        assertFalse(LabelRow.fitsOneRow(100, 193, 8, 300));
        assertFalse("no width yet", LabelRow.fitsOneRow(0, 0, 0, 0));
    }

    @Test public void controlsThatFitStandOnTheLabelsRowAtItsEnd() {
        View label = box(100, 20);
        View controls = box(150, 40);
        LabelRow row = row(label, controls, 300);
        assertTrue(row.oneRow());
        assertEquals("a touch target tall", 52, row.getMeasuredHeight());
        assertEquals(0, label.getLeft());
        assertEquals(300, controls.getRight());
        assertEquals(150, controls.getLeft());
        assertEquals("centred on the row", 16, label.getTop());
        assertEquals(6, controls.getTop());
    }

    @Test public void controlsThatDoNotFitStandUnderTheLabelAtFullWidth() {
        View label = box(100, 20);
        View controls = box(250, 40);
        LabelRow row = row(label, controls, 300);
        assertFalse(row.oneRow());
        assertEquals(12, label.getTop());
        assertEquals(12 + 20 + 4, controls.getTop());
        assertEquals(0, controls.getLeft());
        assertEquals(300, controls.getRight());
        assertEquals(12 + 20 + 4 + 40, row.getMeasuredHeight());
    }

    @Test public void aNaturalWidthDecidesTheFitAndIsGivenExactly() {
        View label = box(100, 20);
        View controls = box(40, 40);
        LabelRow row = new LabelRow(ApplicationProvider.getApplicationContext(), label, controls, 8, 52, 12, 4);
        row.setNatural(() -> 180);
        row.measure(View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        assertTrue(row.oneRow());
        assertEquals("the controls get the natural width", 180, controls.getMeasuredWidth());
        row.setNatural(() -> 200);
        row.measure(View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        assertFalse("the natural width, not the free one, decides", row.oneRow());
        assertEquals(300, controls.getMeasuredWidth());
    }

    @Test public void inRtlTheControlsStandAtTheLeft() {
        View label = box(100, 20);
        View controls = box(150, 40);
        LabelRow row = new LabelRow(ApplicationProvider.getApplicationContext(), label, controls, 8, 52, 12, 4);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.measure(View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        row.layout(0, 0, 300, row.getMeasuredHeight());
        assertEquals(0, controls.getLeft());
        assertEquals(300, label.getRight());
    }
}
