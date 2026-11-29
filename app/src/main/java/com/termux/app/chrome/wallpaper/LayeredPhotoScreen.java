package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.notice.TerminalDress;
import com.termux.app.page.PageKind;
import com.termux.app.statusbar.StatusBarLensView;

/**
 * The Layered photo making screen's views: the preview, under it the step with its progress and
 * one line of text, the "more / less in front" slider, a column left empty for the wallpaper
 * clock and other controls to come, and a bar with a start button and an end button whose
 * labels follow the state. Dressed like the framing step ({@link TerminalDress} and the Home
 * accent), so every theme and the launcher's scheme arrive through the dress. The bar's labels are
 * single-line halves of its width; text above the bar wraps.
 */
public final class LayeredPhotoScreen {

    private static final int PAD_DP = 16;
    private static final int TARGET_DP = 48;
    /** The slider's steps from least to most in front. */
    public static final int SLIDER_MAX = 1000;

    @NonNull public final LinearLayout root;
    @NonNull public final LayeredPhotoPreviewView preview;
    @NonNull public final TextView step;
    @NonNull public final ProgressBar progress;
    @NonNull public final TextView message;
    @NonNull public final LinearLayout sliderBox;
    @NonNull public final SeekBar slider;
    /** Room for the controls later tickets add (the wallpaper clock, tap to choose, tilt). */
    @NonNull public final LinearLayout extras;
    @NonNull public final TextView start;
    @NonNull public final TextView end;

    public LayeredPhotoScreen(@NonNull Context context) {
        TerminalDress dress = TerminalDress.stored(context);
        int fill = ColorUtils.setAlphaComponent(dress.fillColor, 255);
        int accent = StatusBarLensView.accentFor(context, PageKind.HOME);
        float density = context.getResources().getDisplayMetrics().density;
        int pad = Math.round(PAD_DP * density);
        int target = Math.round(TARGET_DP * density);

        root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(fill);
        root.setFitsSystemWindows(true);

        preview = new LayeredPhotoPreviewView(context);
        preview.setId(R.id.layered_photo_preview);
        preview.setContentDescription(context.getString(R.string.layered_photo_preview));
        preview.setColors(dress.textColor, accent);
        preview.setPadding(pad, pad, pad, 0);
        root.addView(preview, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(pad, pad / 2, pad, 0);
        root.addView(column, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT));

        step = text(context, dress.textColor, 16, true);
        step.setId(R.id.layered_photo_step);
        column.addView(step, wrapRow());

        progress = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        progress.setId(R.id.layered_photo_progress);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(accent));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(dress.subTextColor));
        LinearLayout.LayoutParams barParams = wrapRow();
        barParams.topMargin = pad / 4;
        column.addView(progress, barParams);

        message = text(context, dress.subTextColor, 14, false);
        message.setId(R.id.layered_photo_message);
        LinearLayout.LayoutParams messageParams = wrapRow();
        messageParams.topMargin = pad / 4;
        column.addView(message, messageParams);

        sliderBox = new LinearLayout(context);
        sliderBox.setOrientation(LinearLayout.VERTICAL);
        sliderBox.setVisibility(View.GONE);
        column.addView(sliderBox, wrapRow());
        slider = new SeekBar(context);
        slider.setId(R.id.layered_photo_slider);
        slider.setMax(SLIDER_MAX);
        slider.setContentDescription(context.getString(R.string.layered_photo_front_amount));
        slider.setProgressTintList(ColorStateList.valueOf(accent));
        slider.setThumbTintList(ColorStateList.valueOf(accent));
        slider.setMinimumHeight(target);
        sliderBox.addView(slider, wrapRow());
        LinearLayout ends = new LinearLayout(context);
        ends.setOrientation(LinearLayout.HORIZONTAL);
        sliderBox.addView(ends, wrapRow());
        TextView less = text(context, dress.subTextColor, 12, false);
        less.setText(R.string.layered_photo_less_in_front);
        less.setGravity(Gravity.START);
        ends.addView(less, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView more = text(context, dress.subTextColor, 12, false);
        more.setText(R.string.layered_photo_more_in_front);
        more.setGravity(Gravity.END);
        ends.addView(more, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        extras = new LinearLayout(context);
        extras.setOrientation(LinearLayout.VERTICAL);
        extras.setVisibility(View.GONE);
        column.addView(extras, wrapRow());

        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(pad / 2, pad / 2, pad / 2, pad / 2);
        root.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT));
        start = label(context, dress.textColor, target);
        start.setId(R.id.layered_photo_start);
        start.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        bar.addView(start, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        end = label(context, accent, target);
        end.setId(R.id.layered_photo_end);
        end.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        bar.addView(end, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    }

    /** A bar button's label, or gone for 0. */
    public static void setButton(@NonNull TextView button, int text) {
        if (text == 0) {
            if (button.getVisibility() != View.INVISIBLE) button.setVisibility(View.INVISIBLE);
            return;
        }
        if (button.getVisibility() != View.VISIBLE) button.setVisibility(View.VISIBLE);
        setText(button, button.getContext().getString(text));
    }

    /** Sets {@code text} only when it changed, so an unchanged state lays nothing out again. */
    public static void setText(@NonNull TextView view, @Nullable CharSequence text) {
        CharSequence now = view.getText();
        String next = text == null ? "" : text.toString();
        if (now != null && now.toString().equals(next)) return;
        view.setText(next);
    }

    /** The bar, for tests. */
    @NonNull
    View bar() {
        return (View) start.getParent();
    }

    @NonNull
    private static LinearLayout.LayoutParams wrapRow() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    @NonNull
    private static TextView text(@NonNull Context context, int color, int sp, boolean medium) {
        TextView view = new TextView(context);
        view.setTextColor(color);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (medium) view.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        view.setMinWidth(0);
        return view;
    }

    @NonNull
    private static TextView label(@NonNull Context context, int color, int minHeight) {
        TextView view = text(context, color, 16, true);
        view.setMaxLines(1);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setMinHeight(minHeight);
        int side = Math.round(12 * context.getResources().getDisplayMetrics().density);
        view.setPadding(side, 0, side, 0);
        TypedArray a = context.obtainStyledAttributes(new int[] {android.R.attr.selectableItemBackground});
        try {
            view.setBackground(a.getDrawable(0));
        } finally {
            a.recycle();
        }
        view.setClickable(true);
        view.setFocusable(true);
        return view;
    }
}
