package com.termux.app.editmode;

import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.widget.TextViewCompat;

import com.termux.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Makes a chip's word shrink to the room it has instead of cutting. One recipe for the Add sheet's
 * chips, edit mode's cards and the Dock editor's cards, at any density and font scale. Chips that
 * stand in a row share one size ({@link #even}): a word that shrinks alone reads as another kind
 * of chip.
 *
 * <p>Two things defeat the autosizer: an ellipsis (it takes "Widg..." as fitting) and
 * {@code setSingleLine(true)}, which scrolls horizontally so the text is never measured against the
 * chip's width. A one-line limit through {@code maxLines} keeps the width in play.
 */
public final class ChipFit {

    /** What {@link #apply} was asked for, kept on the chip for its row. */
    private static final class Range {
        final int minSp;
        final int maxSp;

        Range(int minSp, int maxSp) {
            this.minSp = minSp;
            this.maxSp = maxSp;
        }
    }

    private ChipFit() {}

    public static void apply(@NonNull TextView chip, int minSp, int maxSp) {
        chip.setSingleLine(false);
        chip.setHorizontallyScrolling(false);
        chip.setMaxLines(1);
        chip.setEllipsize(null);
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(chip, minSp, maxSp, 1,
            TypedValue.COMPLEX_UNIT_SP);
        chip.setTag(R.id.chip_fit_range, new Range(minSp, maxSp));
    }

    /**
     * Stands {@code chip} last in {@code row}, {@code gapPx} after what is there. The gap goes before
     * a chip and never after one, so the row ends where its last chip does, in line with the
     * switches and sliders of the rows around it.
     */
    public static void add(@NonNull LinearLayout row, @NonNull View chip,
                           @NonNull LinearLayout.LayoutParams params, int gapPx) {
        if (row.getChildCount() > 0) params.setMarginStart(gapPx);
        row.addView(chip, params);
    }

    /**
     * Keeps every chip in {@code row} ({@link #apply}'d, at any depth) at the size the longest
     * word needs, whenever the row's width or its words change. Asking twice is asking once.
     * {@code bold}: the chosen one turns bold, so room is kept for that.
     */
    public static void even(@NonNull ViewGroup row, boolean bold) {
        if (row.getTag(R.id.chip_fit_row) != null) return;
        // The row as last evened, and its size: laid out again as it was, it only ever goes down,
        // so chips that share the row by their words can not send it back and forth.
        String[] last = {""};
        int[] size = {Integer.MAX_VALUE};
        row.setTag(R.id.chip_fit_row, last);
        row.addOnLayoutChangeListener((view, l, t, r, b, wasL, wasT, wasR, wasB) -> {
            List<TextView> chips = new ArrayList<>();
            collect(row, chips);
            StringBuilder now = new StringBuilder().append(r - l);
            for (TextView chip : chips) now.append('|').append(chip.getText());
            if (!now.toString().equals(last[0])) {
                last[0] = now.toString();
                size[0] = Integer.MAX_VALUE;
            }
            int sp = Math.min(size[0], sizeFor(chips, bold));
            if (sp == Integer.MAX_VALUE || sp == size[0]) return;
            size[0] = sp;
            // Not from inside the layout; before the frame it is for is drawn.
            OneShotPreDrawListener.add(row, () -> {
                for (TextView chip : chips) {
                    TextViewCompat.setAutoSizeTextTypeWithDefaults(chip, TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE);
                    chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
                    keepNaturalWidth(chip, bold);
                }
            });
        });
    }

    /**
     * A row that wraps its equal shares is as wide as its chips ask: they go on asking for the width
     * of their words at full size, or smaller words would make the row narrower and shrink again.
     */
    private static void keepNaturalWidth(@NonNull TextView chip, boolean bold) {
        ViewGroup.LayoutParams params = chip.getLayoutParams();
        Range range = (Range) chip.getTag(R.id.chip_fit_range);
        if (range == null || !(params instanceof LinearLayout.LayoutParams)
            || ((LinearLayout.LayoutParams) params).weight <= 0f) return;
        TextPaint paint = new TextPaint(chip.getPaint());
        if (bold) paint.setTypeface(Typeface.create(chip.getTypeface(), Typeface.BOLD));
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, range.maxSp,
            chip.getResources().getDisplayMetrics()));
        chip.setMinWidth((int) Math.ceil(paint.measureText(chip.getText().toString()))
            + chip.getPaddingLeft() + chip.getPaddingRight());
    }

    private static void collect(@NonNull ViewGroup group, @NonNull List<TextView> chips) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() == View.GONE) continue;
            if (child instanceof TextView && child.getTag(R.id.chip_fit_range) != null) chips.add((TextView) child);
            else if (child instanceof ViewGroup) collect((ViewGroup) child, chips);
        }
    }

    /** The size every one of {@code chips} fits at, sp; MAX_VALUE while one has no room yet. */
    static int sizeFor(@NonNull List<TextView> chips, boolean bold) {
        int sp = Integer.MAX_VALUE;
        TextPaint paint = new TextPaint();
        for (TextView chip : chips) {
            Range range = (Range) chip.getTag(R.id.chip_fit_range);
            int wide = chip.getWidth() - chip.getPaddingLeft() - chip.getPaddingRight();
            if (range == null || wide <= 0) return Integer.MAX_VALUE;
            // A chip as tall as its letters gives its height to them, not the other way round.
            boolean fixed = chip.getLayoutParams() != null && chip.getLayoutParams().height > 0;
            int tall = fixed ? chip.getHeight() - chip.getPaddingTop() - chip.getPaddingBottom() : Integer.MAX_VALUE;
            paint.set(chip.getPaint());
            if (bold) paint.setTypeface(Typeface.create(chip.getTypeface(), Typeface.BOLD));
            String words = chip.getText().toString();
            int fits = Math.min(sp, range.maxSp);
            while (fits > range.minSp) {
                paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, fits,
                    chip.getResources().getDisplayMetrics()));
                Paint.FontMetricsInt line = paint.getFontMetricsInt();
                if (Math.ceil(paint.measureText(words)) <= wide && line.descent - line.ascent <= tall) break;
                fits--;
            }
            sp = fits;
        }
        return sp;
    }
}
