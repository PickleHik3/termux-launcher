package com.termux.app.editmode;

import android.util.TypedValue;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.widget.TextViewCompat;

/**
 * Makes a chip's word shrink to the room it has instead of cutting. One recipe for the Add sheet's
 * chips, edit mode's cards and the Dock editor's cards, at any density and font scale.
 *
 * <p>Two things defeat the autosizer: an ellipsis (it takes "Widg..." as fitting) and
 * {@code setSingleLine(true)}, which scrolls horizontally so the text is never measured against the
 * chip's width. A one-line limit through {@code maxLines} keeps the width in play.
 */
public final class ChipFit {

    private ChipFit() {}

    public static void apply(@NonNull TextView chip, int minSp, int maxSp) {
        chip.setSingleLine(false);
        chip.setHorizontallyScrolling(false);
        chip.setMaxLines(1);
        chip.setEllipsize(null);
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(chip, minSp, maxSp, 1,
            TypedValue.COMPLEX_UNIT_SP);
    }
}
