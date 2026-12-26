package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.TextViewCompat;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.editmode.LabelRow;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.GraphicsMode;

/** The Dock card's chips shrink to their room at a large font scale, never cut or ellipsized. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DockEditorLookTest {

    @Test
    public void everyCardChipShrinksInsteadOfCutting() {
        Context context = ApplicationProvider.getApplicationContext();
        for (boolean segment : new boolean[] {false, true}) {
            LinearLayout controls = new LinearLayout(context);
            controls.setTag(segment);
            TextView chip = DockEditorLook.chip(context, controls, "Copy as terl.config", false, v -> { });
            assertNull(chip.getEllipsize());
            assertNull(chip.getTransformationMethod());
            assertEquals(1, chip.getMaxLines());
            assertEquals(TextViewCompat.AUTO_SIZE_TEXT_TYPE_UNIFORM, TextViewCompat.getAutoSizeTextType(chip));
            // A shrunk word's baseline must not push its chip down out of the row.
            assertFalse(controls.isBaselineAligned());
        }
    }

    /** At Robolectric's density 1 a px is a dp. The Row card's Shows: four chips at full size, or under the label, never shrunk beside it (pong 12-10). */
    private static LabelRow showsRow(int widthPx) {
        Context context = ApplicationProvider.getApplicationContext();
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout controls = DockEditorLook.row(context, card, "Shows", true);
        for (String word : new String[] {"Always", "Keyboard down", "Typing", "On top"}) {
            DockEditorLook.chip(context, controls, word, false, v -> { });
        }
        LabelRow row = (LabelRow) card.getChildAt(0);
        card.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return row;
    }

    /** Beside the label a segment's chips stay equal, as wide as the widest. */
    @Test
    public void aSegmentBesideItsLabelKeepsItsChipsEqual() {
        LabelRow row = showsRow(4000);
        assertTrue(row.oneRow());
        LinearLayout controls = null;
        for (int i = 0; i < row.getChildCount(); i++) {
            if (row.getChildAt(i) instanceof LinearLayout) controls = (LinearLayout) row.getChildAt(i);
        }
        int first = controls.getChildAt(0).getMeasuredWidth();
        for (int i = 1; i < controls.getChildCount(); i++) {
            assertTrue(Math.abs(controls.getChildAt(i).getMeasuredWidth() - first) <= 1);
        }
    }

    /** Beside its label or under it, a segment ends where its row does, as the rows around it do. */
    @Test
    public void aSegmentsLastChipEndsWhereItsRowDoes() {
        for (int width : new int[] {4000, 340}) {
            LabelRow row = showsRow(width);
            row.layout(0, 0, row.getMeasuredWidth(), row.getMeasuredHeight());
            LinearLayout controls = (LinearLayout) row.getChildAt(1);
            assertEquals(width, controls.getLeft() + controls.getChildAt(3).getRight());
        }
    }

    @Test
    public void aSegmentTooWideBesideItsLabelStandsUnderIt() {
        assertFalse("a phone card's width: the chips go under the label", showsRow(340).oneRow());
        assertTrue("a wide card keeps them on the label's row", showsRow(4000).oneRow());
    }

    /** Pong 12-10: under the label, "Keyboard down" got a quarter of the row and shrank beside its neighbours. */
    @Test
    public void everyShowsChipHoldsItsWordAtFullSizeUnderTheLabel() {
        LabelRow row = showsRow(340);
        LinearLayout controls = null;
        for (int i = 0; i < row.getChildCount(); i++) {
            if (row.getChildAt(i) instanceof LinearLayout) controls = (LinearLayout) row.getChildAt(i);
        }
        assertTrue(controls != null && controls.getChildCount() == 4);
        for (int i = 0; i < controls.getChildCount(); i++) {
            TextView chip = (TextView) controls.getChildAt(i);
            // Measured at the chips' full 14 sp, so a chip autosize shrank still fails.
            android.graphics.Paint paint = new android.graphics.Paint(chip.getPaint());
            paint.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 14,
                chip.getResources().getDisplayMetrics()));
            float needs = paint.measureText(chip.getText().toString()) + chip.getPaddingLeft() + chip.getPaddingRight();
            assertTrue(chip.getText() + " needs " + needs + " has " + chip.getMeasuredWidth(),
                chip.getMeasuredWidth() + 0.5f >= needs);
        }
    }
}
