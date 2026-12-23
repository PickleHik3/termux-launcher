package com.termux.app.editmode;

import android.content.Context;
import android.content.res.ColorStateList;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.google.android.material.color.MaterialColors;
import com.termux.R;
import com.termux.app.look.TrmxBlurStops;

/**
 * The slider row every Opacity and Blur of edit mode is: the label and its value on one line, the
 * slider under them, and, for a value that may follow Global, the marker that ends the slider's
 * line (a broken link while the row holds its own value, which a tap joins again; a link while it
 * follows). A Blur row moves in Blur's eight stops, a tick at each. Built here for
 * edit mode's own cards and a widget's card alike, so neither draws its own.
 *
 * <p>The row only draws and words; what a change writes is the caller's.
 */
public final class EditSliderRow {

    /** The marker's dot, dp. */
    private static final int MARKER_DP = 20;

    /** The whole row, to add to a card. */
    @NonNull public final FrameLayout view;
    /** The label and value line, for a long-press door. */
    @NonNull public final LinearLayout head;
    @NonNull public final SeekBar slider;
    @NonNull public final TextView value;
    /** The dot, and the box that takes its tap; null for a row that has nothing to follow. */
    @Nullable public final View marker;
    @Nullable public final FrameLayout markerTarget;
    /** A Blur row: its track runs over Blur's stops and its value reads "n of 8". */
    public final boolean stops;

    private EditSliderRow(@NonNull FrameLayout view, @NonNull LinearLayout head, @NonNull SeekBar slider,
                          @NonNull TextView value, @Nullable View marker,
                          @Nullable FrameLayout markerTarget, boolean stops) {
        this.view = view;
        this.head = head;
        this.slider = slider;
        this.value = value;
        this.marker = marker;
        this.markerTarget = markerTarget;
        this.stops = stops;
    }

    /**
     * A row labelled {@code labelRes}; {@code stops} for a Blur row, {@code follows} for one with a
     * marker. The slider's range is the caller's ({@link #max}).
     */
    @NonNull
    public static EditSliderRow build(@NonNull Context context, @StringRes int labelRes,
                                      boolean stops, boolean follows) {
        float density = context.getResources().getDisplayMetrics().density;
        LinearLayout head = new LinearLayout(context);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setMinimumHeight(EditRows.dp(context, EditRows.SLIDER_HEAD_DP));

        TextView label = new TextView(context);
        label.setText(labelRes);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        label.setTextColor(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF));
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView value = new TextView(context);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        value.setTextColor(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFFB0B0B0));
        value.setSingleLine(true);
        SeekBar slider = stops
            ? new StopSeekBar(context, TrmxBlurStops.tickFractions(),
                MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutline,
                    0xFF6B7A8A), density)
            : new SeekBar(context);
        head.addView(value);

        FrameLayout target = null;
        View marker = null;
        if (follows) {
            target = new FrameLayout(context);
            marker = new android.widget.ImageView(context);
            target.addView(marker, new FrameLayout.LayoutParams(EditRows.dp(context, MARKER_DP),
                EditRows.dp(context, MARKER_DP), Gravity.CENTER));
            target.setBackgroundResource(EditModeController.selectableBorderless(context));
            // The value ends where the slider does: the marker's box is on the slider's line.
            head.setPadding(0, 0, EditRows.dp(context, EditModeController.TOUCH_DP), 0);
        }
        // The row: the head over the slider's line (the slider, then the marker's box). The
        // slider's box starts SLIDER_OVERLAP_DP up into the head, where it is only air above the
        // thumb, and stands over it, so it keeps every touch.
        FrameLayout box = new FrameLayout(context);
        box.setPadding(0, EditRows.dp(context, EditRows.SLIDER_TOP_DP), 0, 0);
        box.addView(head, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.HORIZONTAL);
        int touch = EditRows.dp(context, EditModeController.TOUCH_DP);
        line.addView(slider, new LinearLayout.LayoutParams(0, touch, 1f));
        if (target != null) line.addView(target, new LinearLayout.LayoutParams(touch, touch));
        FrameLayout.LayoutParams lineParams = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lineParams.topMargin = EditRows.dp(context, EditRows.SLIDER_HEAD_DP - EditRows.SLIDER_OVERLAP_DP);
        box.addView(line, lineParams);

        int accent = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0xFF8AB4F8);
        slider.setProgressTintList(ColorStateList.valueOf(accent));
        slider.setThumbTintList(ColorStateList.valueOf(accent));
        slider.setContentDescription(context.getString(labelRes));
        return new EditSliderRow(box, head, slider, value, marker, target, stops);
    }

    /** The slider's largest progress for a row over {@code min}..{@code max} in {@code step}s. */
    public int max(int min, int max, int step) {
        return stops ? TrmxBlurStops.TRACK_MAX : (max - min) / step;
    }

    /** The words a row shows for {@code value}: "n of 8" for a Blur row, else {@code valueText}. */
    @NonNull
    static String words(@NonNull Context context, boolean stops, @StringRes int valueText, int value) {
        if (stops) return context.getString(R.string.edit_mode_stop_of, TrmxBlurStops.number(value),
            TrmxBlurStops.COUNT);
        if (valueText == R.string.edit_mode_grain_stop) {
            // Grain reads as Blur does: the stop counted from 1.
            return context.getString(R.string.edit_mode_stop_of, value + 1, TrmxBlurStops.COUNT);
        }
        return context.getString(valueText, value);
    }

    /**
     * Shows {@code value} on the row: the slider's progress (not while a drag holds it) and the
     * words, set only where they changed.
     */
    public void show(@NonNull Context context, int value, int min, int step, @StringRes int valueText,
                     boolean dragging) {
        showRow(context, slider, this.value, stops, min, step, valueText, value, dragging);
    }

    /** {@link #show} for a row's views held apart from it. */
    static void showRow(@NonNull Context context, @NonNull SeekBar slider, @NonNull TextView words,
                        boolean stops, int min, int step, @StringRes int valueText, int value,
                        boolean dragging) {
        int progress = stops ? TrmxBlurStops.progressOf(value) : (value - min) / step;
        if (!dragging && slider.getProgress() != progress) slider.setProgress(progress);
        String says = words(context, stops, valueText, value);
        if (!says.contentEquals(words.getText())) words.setText(says);
        if (stops && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R
            && !says.contentEquals(String.valueOf(slider.getStateDescription()))) {
            slider.setStateDescription(says);
        }
    }

    /**
     * Shows the marker as own (a broken link a tap joins again) or following Global (a link);
     * nothing for a row without one.
     */
    public void showOwn(@NonNull Context context, boolean own) {
        showMarker(context, marker, markerTarget, own);
    }

    /** {@link #showOwn} for a marker and its box held apart from the row. */
    static void showMarker(@NonNull Context context, @Nullable View marker,
                           @Nullable View markerTarget, boolean own) {
        if (marker == null || markerTarget == null) return;
        android.widget.ImageView glyph = (android.widget.ImageView) marker;
        // A value of its own stands out; one that follows is quiet.
        glyph.setImageResource(own ? R.drawable.ic_ms_link_off : R.drawable.ic_ms_link);
        glyph.setImageTintList(ColorStateList.valueOf(MaterialColors.getColor(context, own
            ? androidx.appcompat.R.attr.colorPrimary : com.google.android.material.R.attr.colorOnSurfaceVariant,
            0xFF8AB4F8)));
        markerTarget.setClickable(own);
        String says = context.getString(own ? R.string.edit_mode_follow_global
            : R.string.edit_mode_follows_global);
        markerTarget.setContentDescription(says);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(markerTarget, says);
    }
}
