package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.CompoundButton;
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
 * The Layered photo making screen's views: the preview, as large as the room allows
 * ({@link LayeredPreviewRoom}: the controls scroll under it, or beside it when the screen is wider
 * than tall), and in the controls the step with its progress and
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
    /** Tap-to-choose: one line saying what a tap does, then undo and back-to-the-subject glyphs. */
    @NonNull public final LinearLayout tapBox;
    @NonNull public final TextView tapHint;
    @NonNull public final android.widget.ImageView undo;
    @NonNull public final android.widget.ImageView reset;
    /** Room for the controls: the wallpaper clock's now, tilt later. */
    @NonNull public final LinearLayout extras;
    @NonNull public final TextView start;
    @NonNull public final TextView end;

    /** Wallpaper tilt's switch and its sentence; gone on a phone without the sensor. */
    @NonNull public final LinearLayout tiltBox;
    @NonNull public final CompoundButton tiltSwitch;
    /** Parallax's strength, under its switch while it is on. */
    @NonNull public final SeekBar strength;
    @NonNull private final View strengthRow;
    /** The lock screen option's switch and its sentence. */
    @NonNull public final CompoundButton lockSwitch;

    // ---- The wallpaper clock's controls ----
    @NonNull public final CompoundButton clockSwitch;
    /** Everything under the switch; shown while the clock is on. */
    @NonNull public final LinearLayout clockControls;
    /** One chip per face ({@link WallpaperClockArt#FACES}), each tagged with its face's key. */
    @NonNull public final LinearLayout faces;
    @NonNull public final SeekBar clockSize;
    @NonNull public final SeekBar clockHeight;
    /** "From the photo" (tagged 0), then a swatch per colour, each tagged with its colour. */
    @NonNull public final LinearLayout colours;
    @NonNull public final TextView fromPhoto;
    @NonNull public final CompoundButton dateSwitch;
    /** The size and height sliders' steps. */
    public static final int CLOCK_SLIDER_MAX = 1000;

    /** The colours offered beside the one from the photo, and their names for the screen reader. */
    static final int[] COLOURS = {0xFFFFFFFF, 0xFF111111, 0xFFFFE082, 0xFFF8BBD0, 0xFFB3E5FC,
        0xFFC5E1A5};
    private static final int[] COLOUR_NAMES = {R.string.layered_photo_clock_colour_white,
        R.string.layered_photo_clock_colour_black, R.string.layered_photo_clock_colour_yellow,
        R.string.layered_photo_clock_colour_pink, R.string.layered_photo_clock_colour_blue,
        R.string.layered_photo_clock_colour_green};
    private static final int SWATCH_DP = 30;
    private final int mFaceInk;
    private final int mFaceChosenInk;
    private final int mRingColor;
    private final int mStrokePx;
    /** The colour from the photo its chip shows now; 1 (never an opaque colour) before the first. */
    private int mShownMeasured = 1;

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
        preview.setPadding(pad / 2, pad / 2, pad / 2, 0);
        // The preview takes the room the controls leave it; the controls scroll.
        android.widget.ScrollView scroll = new android.widget.ScrollView(context);
        scroll.setFillViewport(false);
        Body body = new Body(context, preview, scroll);
        root.addView(body, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(pad, pad / 2, pad, 0);
        scroll.addView(column, new android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));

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

        tapBox = new LinearLayout(context);
        tapBox.setOrientation(LinearLayout.HORIZONTAL);
        tapBox.setGravity(Gravity.CENTER_VERTICAL);
        tapBox.setVisibility(View.GONE);
        column.addView(tapBox, wrapRow());
        tapHint = text(context, dress.textColor, 14, false);
        tapHint.setId(R.id.layered_photo_tap_hint);
        tapHint.setText(R.string.layered_photo_tap_hint);
        tapBox.addView(tapHint, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        undo = glyph(context, R.drawable.ic_rl_undo, R.string.layered_photo_tap_undo, dress.textColor, target);
        undo.setId(R.id.layered_photo_tap_undo);
        tapBox.addView(undo, new LinearLayout.LayoutParams(target, target));
        reset = glyph(context, R.drawable.ic_rl_reset, R.string.layered_photo_tap_reset, dress.textColor, target);
        reset.setId(R.id.layered_photo_tap_reset);
        tapBox.addView(reset, new LinearLayout.LayoutParams(target, target));

        extras = new LinearLayout(context);
        extras.setOrientation(LinearLayout.VERTICAL);
        extras.setVisibility(View.GONE);
        column.addView(extras, wrapRow());

        // The wallpaper clock: on or off, then its face, size, height, colour and date line.
        clockSwitch = toggle(context, R.string.layered_photo_clock, dress.textColor, accent, target);
        clockSwitch.setId(R.id.layered_photo_clock);
        extras.addView(clockSwitch, wrapRow());
        clockControls = new LinearLayout(context);
        clockControls.setOrientation(LinearLayout.VERTICAL);
        extras.addView(clockControls, wrapRow());

        faces = new LinearLayout(context);
        faces.setOrientation(LinearLayout.HORIZONTAL);
        faces.setGravity(Gravity.CENTER_VERTICAL);
        faces.setContentDescription(context.getString(R.string.layered_photo_clock_face));
        android.widget.HorizontalScrollView faceScroll = new android.widget.HorizontalScrollView(context);
        faceScroll.setHorizontalScrollBarEnabled(false);
        faceScroll.addView(faces, new android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, target));
        clockControls.addView(faceScroll, wrapRow());
        for (int i = 0; i < WallpaperClockArt.FACES.length; i++) {
            TextView chip = label(context, dress.subTextColor, target);
            chip.setText(WallpaperClockArt.FACES[i].label);
            chip.setTag(WallpaperClockArt.FACES[i].key);
            faces.addView(chip, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        mFaceInk = dress.subTextColor;
        mFaceChosenInk = accent;

        clockSize = slider(context, accent, target, R.string.layered_photo_clock_size);
        clockSize.setId(R.id.layered_photo_clock_size);
        clockControls.addView(labelled(context, dress.textColor, R.string.layered_photo_clock_size, clockSize),
            wrapRow());
        clockHeight = slider(context, accent, target, R.string.layered_photo_clock_height);
        clockHeight.setId(R.id.layered_photo_clock_height);
        clockControls.addView(labelled(context, dress.textColor, R.string.layered_photo_clock_height,
            clockHeight), wrapRow());

        colours = new LinearLayout(context);
        colours.setOrientation(LinearLayout.HORIZONTAL);
        colours.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.HorizontalScrollView colourScroll = new android.widget.HorizontalScrollView(context);
        colourScroll.setHorizontalScrollBarEnabled(false);
        colourScroll.addView(colours, new android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, target));
        clockControls.addView(colourScroll, wrapRow());
        fromPhoto = label(context, dress.subTextColor, target);
        fromPhoto.setText(R.string.layered_photo_clock_colour_photo);
        colours.addView(fromPhoto, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT));
        int swatch = Math.round(SWATCH_DP * density);
        for (int i = 0; i < COLOURS.length; i++) {
            View dot = new View(context);
            dot.setTag(COLOURS[i]);
            dot.setContentDescription(context.getString(COLOUR_NAMES[i]));
            dot.setClickable(true);
            dot.setFocusable(true);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(swatch, swatch);
            params.leftMargin = (target - swatch) / 2;
            params.rightMargin = (target - swatch) / 2;
            colours.addView(dot, params);
        }
        mRingColor = dress.textColor;
        mStrokePx = Math.max(1, Math.round(2 * density));

        dateSwitch = toggle(context, R.string.layered_photo_clock_date, dress.textColor, accent, target);
        dateSwitch.setId(R.id.layered_photo_clock_date);
        clockControls.addView(dateSwitch, wrapRow());

        // Wallpaper tilt: one switch and a sentence, not there on a phone without the sensor.
        tiltBox = new LinearLayout(context);
        tiltBox.setOrientation(LinearLayout.VERTICAL);
        tiltBox.setVisibility(WallpaperTilt.isAvailable(context) ? View.VISIBLE : View.GONE);
        extras.addView(tiltBox, wrapRow());
        tiltSwitch = toggle(context, R.string.layered_photo_tilt, dress.textColor, accent, target);
        tiltSwitch.setId(R.id.layered_photo_tilt);
        tiltBox.addView(tiltSwitch, wrapRow());
        TextView tiltHint = text(context, dress.subTextColor, 12, false);
        tiltHint.setText(R.string.layered_photo_tilt_hint);
        tiltBox.addView(tiltHint, wrapRow());
        strength = slider(context, accent, target, R.string.layered_photo_parallax_strength);
        strengthRow = labelled(context, dress.textColor, R.string.layered_photo_parallax_strength, strength);
        strengthRow.setVisibility(View.GONE);
        tiltBox.addView(strengthRow, wrapRow());

        // The lock screen option: the same flat photo on the lock screen, on by default.
        LinearLayout lockBox = new LinearLayout(context);
        lockBox.setOrientation(LinearLayout.VERTICAL);
        extras.addView(lockBox, wrapRow());
        lockSwitch = toggle(context, R.string.layered_photo_lock, dress.textColor, accent, target);
        lockSwitch.setId(R.id.layered_photo_lock);
        lockBox.addView(lockSwitch, wrapRow());
        TextView lockHint = text(context, dress.subTextColor, 12, false);
        lockHint.setText(R.string.layered_photo_lock_hint);
        lockBox.addView(lockHint, wrapRow());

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

    /** Shows the lock screen option on its switch. Sets only what changed. */
    public void showLock(boolean on) {
        if (lockSwitch.isChecked() != on) lockSwitch.setChecked(on);
    }

    /** Shows Parallax's choice on its switch, and its strength under it while it is on. Sets only what changed. */
    public void showTilt(boolean on, float value) {
        if (tiltSwitch.isChecked() != on) tiltSwitch.setChecked(on);
        int visibility = on ? View.VISIBLE : View.GONE;
        if (strengthRow.getVisibility() != visibility) strengthRow.setVisibility(visibility);
        int progress = Math.round(DepthCards.shareOf(value) * CLOCK_SLIDER_MAX);
        if (!strength.isPressed() && strength.getProgress() != progress) strength.setProgress(progress);
    }

    /**
     * Shows the clock's choice on its controls: the switch, the face chosen, the sliders, the
     * colour (a ring on the chosen swatch, the accent on "From the photo") and the date switch.
     * {@code measured} is the colour from the photo, shown on its chip. Sets only what changed.
     */
    public void showClock(@NonNull com.termux.ai.LayeredStore.Clock clock, int measured) {
        if (clockSwitch.isChecked() != clock.on) clockSwitch.setChecked(clock.on);
        int shown = clock.on ? View.VISIBLE : View.GONE;
        if (clockControls.getVisibility() != shown) clockControls.setVisibility(shown);
        String face = WallpaperClockArt.faceOf(clock.face).key;
        for (int i = 0; i < faces.getChildCount(); i++) {
            TextView chip = (TextView) faces.getChildAt(i);
            boolean chosen = face.equals(chip.getTag());
            int ink = chosen ? mFaceChosenInk : mFaceInk;
            if (chip.getCurrentTextColor() != ink) chip.setTextColor(ink);
            if (chip.isSelected() != chosen) chip.setSelected(chosen);
        }
        int size = Math.round(clock.size * CLOCK_SLIDER_MAX);
        if (clockSize.getProgress() != size) clockSize.setProgress(size);
        int height = Math.round(clock.height * CLOCK_SLIDER_MAX);
        if (clockHeight.getProgress() != height) clockHeight.setProgress(height);
        int photoInk = clock.fromPhoto() ? mFaceChosenInk : mFaceInk;
        if (fromPhoto.getCurrentTextColor() != photoInk) fromPhoto.setTextColor(photoInk);
        if (fromPhoto.isSelected() != clock.fromPhoto()) fromPhoto.setSelected(clock.fromPhoto());
        for (int i = 1; i < colours.getChildCount(); i++) {
            View dot = colours.getChildAt(i);
            int colour = (Integer) dot.getTag();
            boolean chosen = !clock.fromPhoto() && colour == clock.colour;
            if (dot.getBackground() == null || dot.isSelected() != chosen) {
                android.graphics.drawable.GradientDrawable round = new android.graphics.drawable.GradientDrawable();
                round.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                round.setColor(colour);
                round.setStroke(chosen ? mStrokePx * 2 : mStrokePx / 2 + 1,
                    chosen ? mRingColor : ColorUtils.setAlphaComponent(mRingColor, 90));
                dot.setBackground(round);
                dot.setSelected(chosen);
            }
        }
        if (mShownMeasured != measured) {
            mShownMeasured = measured;
            android.graphics.drawable.GradientDrawable mark = new android.graphics.drawable.GradientDrawable();
            mark.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            mark.setColor(measured == 0 ? com.termux.app.wall.WallpaperClockPolicy.FALLBACK_INK : measured);
            mark.setStroke(mStrokePx / 2 + 1, ColorUtils.setAlphaComponent(mRingColor, 90));
            int side = Math.round(fromPhoto.getTextSize() * 0.8f);
            mark.setSize(side, side);
            fromPhoto.setCompoundDrawablesRelativeWithIntrinsicBounds(mark, null, null, null);
            fromPhoto.setCompoundDrawablePadding(mStrokePx * 3);
        }
        if (dateSwitch.isChecked() != clock.date) dateSwitch.setChecked(clock.date);
    }

    /** The bar, for tests. */
    @NonNull
    View bar() {
        return (View) start.getParent();
    }

    /** Shows whether undo and reset can act: dimmed and refusing taps when not. Sets only what changed. */
    public void showTapButtons(boolean canUndo, boolean canReset) {
        enable(undo, canUndo);
        enable(reset, canReset);
    }

    private static void enable(@NonNull View view, boolean enabled) {
        if (view.isEnabled() == enabled) return;
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.38f);
    }

    /** A glyph button: a touch target square, the glyph tinted, its action named for the screen reader. */
    @NonNull
    private static android.widget.ImageView glyph(@NonNull Context context, int drawable, int description,
                                                  int tint, int target) {
        android.widget.ImageView view = new android.widget.ImageView(context);
        view.setImageResource(drawable);
        view.setImageTintList(ColorStateList.valueOf(tint));
        view.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        view.setContentDescription(context.getString(description));
        view.setMinimumWidth(target);
        view.setMinimumHeight(target);
        TypedArray a = context.obtainStyledAttributes(new int[] {android.R.attr.selectableItemBackgroundBorderless});
        try {
            view.setBackground(a.getDrawable(0));
        } finally {
            a.recycle();
        }
        view.setClickable(true);
        view.setFocusable(true);
        return view;
    }

    /** A switch row: its title single-line, at least a touch target tall, tinted by the accent. */
    @NonNull
    private static CompoundButton toggle(@NonNull Context context, int title, int textColor, int accent,
                                         int minHeight) {
        android.widget.Switch toggle = new android.widget.Switch(context);
        toggle.setText(title);
        toggle.setTextColor(textColor);
        toggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        toggle.setMinHeight(minHeight);
        toggle.setMinWidth(0);
        toggle.setMaxLines(1);
        toggle.setEllipsize(TextUtils.TruncateAt.END);
        com.termux.app.surfaces.EditSurfaceLook.tintSwitch(toggle, ColorUtils.setAlphaComponent(textColor, 255), accent);
        return toggle;
    }

    @NonNull
    private static SeekBar slider(@NonNull Context context, int accent, int minHeight, int description) {
        SeekBar bar = new SeekBar(context);
        bar.setMax(CLOCK_SLIDER_MAX);
        bar.setContentDescription(context.getString(description));
        bar.setProgressTintList(ColorStateList.valueOf(accent));
        bar.setThumbTintList(ColorStateList.valueOf(accent));
        bar.setMinimumHeight(minHeight);
        return bar;
    }

    /** A slider with its name before it: the name a third of the row, single-line. */
    @NonNull
    private static LinearLayout labelled(@NonNull Context context, int textColor, int name,
                                         @NonNull SeekBar bar) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = text(context, textColor, 16, false);
        label.setText(name);
        label.setMaxLines(1);
        label.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(bar, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f));
        return row;
    }

    /**
     * The preview and the controls' scroll, measured by {@link LayeredPreviewRoom}: under the
     * preview the controls take what they need up to their cap and the preview the rest; wider than
     * tall, the controls take a column on the end side and the preview the full height.
     */
    static final class Body extends android.view.ViewGroup {
        private final View mPreview;
        private final View mControls;

        Body(@NonNull Context context, @NonNull View preview, @NonNull View controls) {
            super(context);
            mPreview = preview;
            mControls = controls;
            addView(preview);
            addView(controls);
        }

        boolean beside() {
            return LayeredPreviewRoom.beside(getWidth(), getHeight());
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int h = MeasureSpec.getSize(heightMeasureSpec);
            float density = getResources().getDisplayMetrics().density;
            if (LayeredPreviewRoom.beside(w, h)) {
                int side = LayeredPreviewRoom.sideWidth(w, density);
                mControls.measure(MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
                mPreview.measure(MeasureSpec.makeMeasureSpec(w - side, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
            } else {
                mControls.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(LayeredPreviewRoom.controlsCap(h, density), MeasureSpec.AT_MOST));
                mPreview.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(Math.max(0, h - mControls.getMeasuredHeight()), MeasureSpec.EXACTLY));
            }
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l;
            int h = b - t;
            if (LayeredPreviewRoom.beside(w, h)) {
                int pw = mPreview.getMeasuredWidth();
                boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
                int previewLeft = rtl ? w - pw : 0;
                int controlsLeft = rtl ? 0 : pw;
                mPreview.layout(previewLeft, 0, previewLeft + pw, h);
                mControls.layout(controlsLeft, 0, controlsLeft + mControls.getMeasuredWidth(), h);
            } else {
                int ph = mPreview.getMeasuredHeight();
                mPreview.layout(0, 0, w, ph);
                mControls.layout(0, ph, w, ph + mControls.getMeasuredHeight());
            }
        }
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
        // Centred in its row, so a label sits on the line of the swatches and chips beside it.
        view.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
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
