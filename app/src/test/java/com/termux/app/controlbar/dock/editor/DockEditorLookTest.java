package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import android.content.Context;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.TextViewCompat;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** The Dock card's chips shrink to their room at a large font scale, never cut or ellipsized. */
@RunWith(RobolectricTestRunner.class)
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
}
