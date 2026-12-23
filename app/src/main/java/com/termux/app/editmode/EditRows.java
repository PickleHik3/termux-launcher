package com.termux.app.editmode;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.google.android.material.color.MaterialColors;
import com.termux.R;

/**
 * Edit mode's rows for a card that a slice registers from outside this package (Depth effects'
 * cards, the Wallpaper card): the same capsules, labels, end column, chips, switches, doors and
 * slider rows edit mode's own cards build, so a registered card reads as one of them.
 */
public final class EditRows implements com.termux.app.chrome.wallpaper.CardRows {

    /** The one kit the wallpaper's cards are handed through their hosts. */
    public static final EditRows KIT = new EditRows();

    private EditRows() {}

    /** A row's least height: a touch target and its air. */
    static final int ROW_DP = EditModeController.TOUCH_DP + 8;
    /** The end column every row's control stands in, so switches and glyphs line up down a card. */
    static final int END_COLUMN_DP = 56;
    /** A slider row's head (label and value), and how far the slider's box stands up into it. */
    static final int SLIDER_HEAD_DP = 24;
    static final int SLIDER_OVERLAP_DP = 8;
    /** The air above a slider row's head inside its capsule. */
    static final int SLIDER_TOP_DP = 10;
    /** A row label's size, sp. */
    static final int LABEL_SP = 15;
    /** A card title's size, sp. */
    public static final int TITLE_SP = 18;
    /** The chevron that ends a door, dp. */
    static final int CHEVRON_DP = 24;

    /** A row's least height, dp. */
    @Override public int rowHeightDp() {
        return ROW_DP;
    }

    /** Dresses {@code group}'s rows as edit mode's tabs have them: each its own capsule, air around. */
    @Override public void dress(@NonNull LinearLayout group) {
        EditCardTabs.dressPanel(group, group.getResources().getDisplayMetrics().density);
    }

    @Override public void single(@NonNull View group) {
        RowCapsules.single(group);
    }

    /** A row's label: the card's ink at row size, a second line before "…". */
    @NonNull
    @Override
    public TextView label(@NonNull Context context, @NonNull CharSequence words) {
        TextView label = new TextView(context);
        label.setText(words);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, LABEL_SP);
        label.setTextColor(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF));
        label.setMaxLines(2);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return label;
    }

    /** A line under a row's label that says more: smaller, in the variant ink. */
    @NonNull
    @Override
    public TextView note(@NonNull Context context) {
        TextView note = new TextView(context);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        note.setTextColor(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFFB0B0B0));
        note.setMaxLines(3);
        note.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return note;
    }

    /** The end column {@code control} stands in. */
    @NonNull
    @Override
    public FrameLayout endColumn(@NonNull Context context, @NonNull View control) {
        FrameLayout column = new FrameLayout(context);
        column.setMinimumWidth(dp(context, END_COLUMN_DP));
        column.addView(control, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.END));
        return column;
    }

    /** A row that is a label and its switch in the end column; returns the switch. */
    @NonNull
    @Override
    public com.google.android.material.materialswitch.MaterialSwitch switchRow(@NonNull Context context, @NonNull LinearLayout group,
                                                  @StringRes int labelRes) {
        return switchRow(context, group, context.getString(labelRes));
    }

    /** As above, for a label already in words. */
    @NonNull
    @Override
    public com.google.android.material.materialswitch.MaterialSwitch switchRow(@NonNull Context context,
            @NonNull LinearLayout group, @NonNull CharSequence words) {
        LinearLayout row = line(context);
        row.addView(label(context, words),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        com.google.android.material.materialswitch.MaterialSwitch toggle = com.termux.app.surfaces.EditSurfaceLook.newSwitch(context);
        toggle.setContentDescription(words);
        row.addView(endColumn(context, toggle));
        group.addView(row);
        return toggle;
    }

    /**
     * A door that shows what it opens: its label, the value muted at the end, then ›. The label
     * keeps its width and a long value is cut. Returns the value ({@link #showValue}).
     */
    @NonNull
    @Override
    public TextView valueDoor(@NonNull Context context, @NonNull LinearLayout group, @NonNull CharSequence words,
                              @NonNull View.OnClickListener open) {
        LinearLayout row = line(context);
        TextView label = label(context, words);
        label.setMaxLines(1);
        row.addView(label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView value = label(context, "");
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        value.setTextColor(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFFB0B0B0));
        value.setMaxLines(1);
        value.setGravity(Gravity.END);
        LinearLayout.LayoutParams rest = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rest.setMarginStart(dp(context, 12));
        row.addView(value, rest);
        row.addView(chevron(context), new LinearLayout.LayoutParams(dp(context, CHEVRON_DP),
            dp(context, CHEVRON_DP)));
        row.setTag(words);
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(words);
        row.setBackgroundResource(EditModeController.selectableBorderless(context));
        row.setOnClickListener(open);
        group.addView(row);
        return value;
    }

    /** What a {@link #valueDoor} shows, and says after its label. */
    @Override
    public void showValue(@NonNull TextView value, @NonNull CharSequence words) {
        if (words.toString().contentEquals(value.getText())) return;
        value.setText(words);
        View row = (View) value.getParent();
        row.setContentDescription(row.getTag() + ", " + words);
    }

    /** Edit mode's switch, tinted as its cards' are. */
    @NonNull
    @Override
    public com.google.android.material.materialswitch.MaterialSwitch toggle(@NonNull Context context, @StringRes int nameRes) {
        com.google.android.material.materialswitch.MaterialSwitch toggle = com.termux.app.surfaces.EditSurfaceLook.newSwitch(context);
        toggle.setContentDescription(context.getString(nameRes));
        return toggle;
    }

    /**
     * A door: a row that opens something, its label and › after it. Returns the row, which takes
     * the tap; a switch for the same thing may stand after it ({@link #doorWithSwitch}).
     */
    @NonNull
    @Override
    public LinearLayout door(@NonNull Context context, @NonNull LinearLayout group,
                                    @StringRes int labelRes) {
        LinearLayout row = doorLine(context, labelRes);
        group.addView(row);
        return row;
    }

    /**
     * A door whose thing also turns on and off: the label and › open it, the switch in the end
     * column turns it. Returns the switch; the door is its row's first child.
     */
    @NonNull
    @Override
    public com.google.android.material.materialswitch.MaterialSwitch doorWithSwitch(@NonNull Context context, @NonNull LinearLayout group,
                                                       @StringRes int labelRes,
                                                       @NonNull View.OnClickListener open) {
        LinearLayout row = line(context);
        LinearLayout door = doorLine(context, labelRes);
        door.setOnClickListener(open);
        row.addView(door, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        com.google.android.material.materialswitch.MaterialSwitch toggle = toggle(context, labelRes);
        row.addView(endColumn(context, toggle));
        group.addView(row);
        return toggle;
    }

    /** The door's own line: label, then ›, the whole line one touch. */
    @NonNull
    private LinearLayout doorLine(@NonNull Context context, @StringRes int labelRes) {
        LinearLayout row = line(context);
        TextView label = label(context, context.getString(labelRes));
        label.setMaxLines(1);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(chevron(context), new LinearLayout.LayoutParams(dp(context, CHEVRON_DP),
            dp(context, CHEVRON_DP)));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(context.getString(labelRes));
        row.setBackgroundResource(EditModeController.selectableBorderless(context));
        return row;
    }

    /** › in the card's ink. */
    @NonNull
    public View chevron(@NonNull Context context) {
        android.widget.ImageView chevron = new android.widget.ImageView(context);
        Drawable icon = ContextCompat.getDrawable(context, R.drawable.ic_editor_chevron_right);
        if (icon != null) chevron.setImageDrawable(icon.mutate());
        chevron.setImageTintList(ColorStateList.valueOf(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF)));
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return chevron;
    }

    /**
     * A row of choices on its label's line: at the row's end where they fit, folded into a menu
     * showing the choice in force where they do not ({@link ChoiceMenu}). {@code controls} holds
     * {@link #chip}s, or a scroll of them.
     */
    @NonNull
    @Override
    public LabelRow choiceRow(@NonNull Context context, @NonNull LinearLayout group,
                                     @StringRes int labelRes, @NonNull View controls) {
        return choiceRow(context, group, context.getString(labelRes), controls);
    }

    /** As above, for a label already in words. */
    @NonNull
    @Override
    public LabelRow choiceRow(@NonNull Context context, @NonNull LinearLayout group,
                              @NonNull CharSequence words, @NonNull View controls) {
        LabelRow row = new LabelRow(context, label(context, words), controls,
            dp(context, 12), dp(context, ROW_DP), dp(context, com.termux.app.surfaces.EditSurfaceLook.ROW_GAP_DP),
            dp(context, 4));
        ChoiceMenu.offer(row, controls);
        group.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    /** A chip: ringed, the accent while chosen ({@link #showChip}). */
    @NonNull
    @Override
    public TextView chip(@NonNull Context context, @NonNull LinearLayout controls,
                                @NonNull CharSequence words, @NonNull View.OnClickListener click) {
        TextView chip = new TextView(context);
        chip.setText(words);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        chip.setTextColor(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF));
        chip.setSingleLine(true);
        chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chip.setGravity(Gravity.CENTER);
        int touch = dp(context, EditModeController.TOUCH_DP);
        chip.setMinHeight(touch);
        chip.setMinWidth(0);
        chip.setPadding(dp(context, 14), 0, dp(context, 14), 0);
        chip.setContentDescription(words);
        chip.setOnClickListener(click);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, touch);
        params.setMarginEnd(dp(context, 8));
        controls.addView(chip, params);
        showChip(chip, false);
        return chip;
    }

    /** Shows {@code chip} chosen or not; redrawn only when that changes. */
    @Override
    public void showChip(@NonNull TextView chip, boolean chosen) {
        if (chip.getBackground() != null && chip.isSelected() == chosen) return;
        chip.setSelected(chosen);
        chip.setBackground(com.termux.app.surfaces.EditSurfaceLook.ring(chip.getContext(), chosen,
            dp(chip.getContext(), EditModeController.TOUCH_DP) / 2f));
        ChoiceMenu.chipShown(chip);
    }

    @Override
    public void nameChip(@NonNull TextView chip, @NonNull CharSequence words) {
        if (words.toString().contentEquals(chip.getText())) return;
        chip.setText(words);
        ChoiceMenu.chipShown(chip);
    }

    /**
     * A slider row as edit mode's: its label and {@code value} on one line, the slider under them.
     * Returns the slider; the caller sets its range, listener and the value's words.
     */
    @NonNull
    @Override
    public SeekBar sliderRow(@NonNull Context context, @NonNull LinearLayout group,
                                    @StringRes int labelRes, @NonNull TextView value) {
        LinearLayout head = new LinearLayout(context);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setMinimumHeight(dp(context, SLIDER_HEAD_DP));
        TextView label = label(context, context.getString(labelRes));
        label.setMaxLines(1);
        head.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        value.setTextColor(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFFB0B0B0));
        value.setSingleLine(true);
        head.addView(value);
        SeekBar slider = slider(context, labelRes);
        // The head over the slider's line; the slider's box starts SLIDER_OVERLAP_DP up into the
        // head, where it is only air above the thumb, and keeps every touch.
        FrameLayout box = new FrameLayout(context);
        box.setPadding(0, dp(context, SLIDER_TOP_DP), 0, 0);
        box.addView(head, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams line = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            dp(context, EditModeController.TOUCH_DP));
        line.topMargin = dp(context, SLIDER_HEAD_DP - SLIDER_OVERLAP_DP);
        box.addView(slider, line);
        group.addView(box);
        return slider;
    }

    @NonNull
    @Override
    public Tabs tabs(@NonNull Context context, @NonNull int[] labels,
                     @NonNull java.util.function.IntConsumer chosen) {
        EditCardTabs tabs = EditCardTabs.buildAlone(context, labels, chosen::accept);
        return new Tabs() {
            @NonNull @Override public View row() {
                return tabs.row();
            }

            @Override public void select(int index) {
                tabs.select(index);
            }
        };
    }

    /** Edit mode's slider: the accent's track and thumb. */
    @NonNull
    @Override
    public SeekBar slider(@NonNull Context context, @StringRes int nameRes) {
        SeekBar slider = new SeekBar(context);
        int accent = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0xFF8AB4F8);
        slider.setProgressTintList(ColorStateList.valueOf(accent));
        slider.setThumbTintList(ColorStateList.valueOf(accent));
        slider.setContentDescription(context.getString(nameRes));
        return slider;
    }

    /** A text action in the accent, as edit mode's (Change, Cancel). */
    @NonNull
    public TextView action(@NonNull Context context, @NonNull View.OnClickListener click) {
        TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        view.setTextColor(MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0xFF8AB4F8));
        view.setSingleLine(true);
        view.setEllipsize(android.text.TextUtils.TruncateAt.END);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(context, ROW_DP));
        view.setMinWidth(0);
        view.setPadding(dp(context, 12), 0, dp(context, 12), 0);
        view.setBackgroundResource(EditModeController.selectableBorderless(context));
        view.setOnClickListener(click);
        return view;
    }

    /** One row's horizontal line, centred, at least a row tall. */
    @NonNull
    private static LinearLayout line(@NonNull Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, ROW_DP));
        return row;
    }

    static int dp(@NonNull Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
