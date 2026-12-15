package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.content.Context;
import android.widget.TextView;

import androidx.core.widget.TextViewCompat;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** A chip's word shrinks to its room: no ellipsis, no horizontal scrolling, one line, autosized. */
@RunWith(RobolectricTestRunner.class)
public class ChipFitTest {

    @Test
    public void aFittedChipCanShrinkAndNeverEllipsizesOrScrolls() {
        Context context = ApplicationProvider.getApplicationContext();
        TextView chip = new TextView(context);
        chip.setSingleLine(true);
        chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        ChipFit.apply(chip, 9, 14);
        assertNull(chip.getEllipsize());
        assertNull(chip.getTransformationMethod());
        assertEquals(1, chip.getMaxLines());
        assertEquals(TextViewCompat.AUTO_SIZE_TEXT_TYPE_UNIFORM, TextViewCompat.getAutoSizeTextType(chip));
    }
}
