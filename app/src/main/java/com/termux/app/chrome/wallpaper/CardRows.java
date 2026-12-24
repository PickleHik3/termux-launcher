package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

/**
 * Edit mode's rows, as the wallpaper's cards (the Wallpaper card, Depth effects and its Clock)
 * build them: each row its own capsule, labels at row size, controls in the end column. Edit mode
 * provides it (its {@code EditRows}) through the cards' hosts, so this package never imports edit
 * mode's.
 */
public interface CardRows {

    /** A row's least height, dp. */
    int rowHeightDp();

    /** Dresses {@code group}'s rows as capsules, with air around the run. */
    void dress(@NonNull LinearLayout group);

    /** Marks {@code group}, a vertical layout of several lines, as one row: one capsule round it. */
    void single(@NonNull View group);

    /** A row's label. */
    @NonNull TextView label(@NonNull Context context, @NonNull CharSequence words);

    /** A line that says more under a row's label. */
    @NonNull TextView note(@NonNull Context context);

    /** The end column {@code control} stands in. */
    @NonNull FrameLayout endColumn(@NonNull Context context, @NonNull View control);

    /** Edit mode's switch, named {@code nameRes}. */
    @NonNull CompoundButton toggle(@NonNull Context context, @StringRes int nameRes);

    /** A label and its switch in the end column, added to {@code group}; returns the switch. */
    @NonNull CompoundButton switchRow(@NonNull Context context, @NonNull LinearLayout group, @StringRes int labelRes);

    /** As above, for a label already in words. */
    @NonNull CompoundButton switchRow(@NonNull Context context, @NonNull LinearLayout group, @NonNull CharSequence words);

    /**
     * A door that shows what it opens: its label, the value muted at the end, then ›. The label
     * keeps its width and a long value is cut. Returns the value ({@link #showValue}).
     */
    @NonNull TextView valueDoor(@NonNull Context context, @NonNull LinearLayout group, @NonNull CharSequence words,
                                @NonNull View.OnClickListener open);

    /** What a {@link #valueDoor} shows, and says after its label. */
    void showValue(@NonNull TextView value, @NonNull CharSequence words);

    /** A door (label, then ›) added to {@code group}; returns the row, which takes the tap. */
    @NonNull View door(@NonNull Context context, @NonNull LinearLayout group, @StringRes int labelRes);

    /** A door that also turns on and off: {@code open} on the label, the switch returned. */
    @NonNull CompoundButton doorWithSwitch(@NonNull Context context, @NonNull LinearLayout group,
                                           @StringRes int labelRes, @NonNull View.OnClickListener open);

    /** Choices on their label's line, folded into a menu where they do not fit. */
    @NonNull View choiceRow(@NonNull Context context, @NonNull LinearLayout group, @StringRes int labelRes,
                   @NonNull View controls);

    /** As above, for a label already in words. */
    @NonNull View choiceRow(@NonNull Context context, @NonNull LinearLayout group, @NonNull CharSequence words,
                   @NonNull View controls);

    /** A ringed chip added to {@code controls}. */
    @NonNull TextView chip(@NonNull Context context, @NonNull LinearLayout controls, @NonNull CharSequence words,
                           @NonNull View.OnClickListener click);

    /** Shows {@code chip} chosen or not. */
    void showChip(@NonNull TextView chip, boolean chosen);

    /** Gives {@code chip} other words, also in the menu its row folds into. */
    void nameChip(@NonNull TextView chip, @NonNull CharSequence words);

    /** A slider row (label and {@code value} over the slider) added to {@code group}. */
    @NonNull SeekBar sliderRow(@NonNull Context context, @NonNull LinearLayout group, @StringRes int labelRes,
                               @NonNull TextView value);

    /** Edit mode's tab row (one segment per label), not added anywhere yet; {@code chosen} hears a tap's index. */
    @NonNull Tabs tabs(@NonNull Context context, @NonNull int[] labels, @NonNull java.util.function.IntConsumer chosen);

    /** A {@link #tabs} row. */
    interface Tabs {
        @NonNull View row();

        /** Shows tab {@code index} without telling the listener. */
        void select(int index);
    }

    /** Edit mode's slider. */
    @NonNull SeekBar slider(@NonNull Context context, @StringRes int nameRes);
}
