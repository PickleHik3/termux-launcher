package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.MakeFailure;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.ai.LayeredStore;
import com.termux.app.launcher.widget.builtin.ClockFace;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingCard;

/**
 * The cards of Depth effects ({@link Depth}: Choose front, Clock, Tilt and its strength, Set lock
 * screen) and of the wallpaper clock ({@link Clock}: Face, Colour, Date under the time; its size
 * and place are set on the clock itself, by its corner or a pinch). Every control of Depth effects
 * stands on its card: none opens a page of its own but the clock's look. Each control is one change
 * of {@link DepthEffects}' draft; a slider previews while it moves and is one step when it is let
 * go. Edit mode dresses the card; it only fills itself.
 */
final class DepthCards {

    private DepthCards() {}

    /** The sliders' resolution. */
    static final int SLIDER_MAX = 1000;

    /** The clock's own colours after "from the photo": white, near black, yellow, pink, blue, green. */
    static final int[] CLOCK_COLOURS = {0xFFFFFFFF, 0xFF111111, 0xFFFFE082, 0xFFF8BBD0, 0xFFB3E5FC,
        0xFFC5E1A5};

    /** Depth effects' card. */
    static final class Depth implements ThingCard {
        /** The making bar's resolution. */
        static final int BAR_MAX = 1000;

        @NonNull private final DepthEffects mOwner;
        @Nullable private View mFrontDoor;
        /** Says, in Choose front's place, that tapping cannot change this photo's front. */
        @Nullable private View mFrontNote;
        @Nullable private View mChoose;
        @Nullable private Button mUndo;
        @Nullable private Button mStartOver;
        @Nullable private View mStage;
        @Nullable private TextView mStageText;
        @Nullable private android.widget.ProgressBar mBar;
        @Nullable private TextView mNote;
        @Nullable private Button mStageButton;
        @Nullable private LinearLayout mControls;
        @Nullable private TextView mHint;
        @Nullable private CompoundButton mClock;
        @Nullable private CompoundButton mTilt;
        @Nullable private View mStrengthRow;
        @Nullable private SeekBar mStrength;
        @Nullable private CompoundButton mLock;
        private boolean mSetting;

        Depth(@NonNull DepthEffects owner) {
            mOwner = owner;
        }

        @NonNull
        @Override
        public View build(@NonNull Context context, @NonNull Thing thing) {
            LinearLayout root = column(context);
            root.addView(head(context, R.string.depth_effects, mOwner::up), matchWrap());

            // Edit mode's rows, each its own capsule: the stage while nothing is made, then the
            // controls, all on this card.
            LinearLayout rows = new LinearLayout(context);
            rows.setOrientation(LinearLayout.VERTICAL);
            rows.addView(stage(context), matchWrap());
            LinearLayout controls = new LinearLayout(context);
            controls.setOrientation(LinearLayout.VERTICAL);
            mControls = controls;
            rows.addView(controls, matchWrap());
            // "Choose what is in front ›" opens Choose front, which stands alone on the card while open.
            mFrontDoor = mOwner.rows().door(context, controls, R.string.depth_effects_choose_front);
            mFrontDoor.setOnClickListener(v -> mOwner.chooseFront());
            controls.addView(frontNote(context), matchWrap());
            controls.addView(chooseFront(context), matchWrap());
            // "Clock ›" opens the clock's look; its switch turns the clock on or off.
            mClock = mOwner.rows().doorWithSwitch(context, controls, R.string.layered_photo_clock,
                v -> mOwner.openClock());
            mClock.setOnCheckedChangeListener((b, on) -> {
                DepthDraft.Values now = mOwner.values();
                if (mSetting || now == null) return;
                mOwner.change(now.withClock(now.look.clock.withOn(on)));
            });
            mTilt = mOwner.rows().switchRow(context, controls, R.string.layered_photo_tilt);
            mTilt.setOnCheckedChangeListener((b, on) -> {
                DepthDraft.Values now = mOwner.values();
                if (!mSetting && now != null) mOwner.change(now.withTilt(on));
            });
            // Tilt's strength, under its switch while it is on.
            mStrength = mOwner.rows().sliderRow(context, controls, R.string.layered_photo_parallax_strength,
                new TextView(context));
            mStrengthRow = controls.getChildAt(controls.getChildCount() - 1);
            mStrength.setMax(SLIDER_MAX);
            mStrength.setOnSeekBarChangeListener(new Slide() {
                @Override void moved(float share) {
                    DepthDraft.Values now = mOwner.values();
                    if (now != null) mOwner.preview(now.withStrength(strengthOf(share)));
                }

                @Override void let() {
                    mOwner.settle();
                }
            });
            mLock = mOwner.rows().switchRow(context, controls, R.string.layered_photo_lock);
            mLock.setOnCheckedChangeListener((b, on) -> {
                DepthDraft.Values now = mOwner.values();
                if (!mSetting && now != null) mOwner.change(now.withLock(on));
            });
            mOwner.rows().dress(rows);
            root.addView(rows);
            refresh();
            return root;
        }

        /**
         * What stands above the controls while nothing is made: what Depth effects does and Make,
         * the one-time download, the make running (a bar, its step, Stop, and that the person can
         * leave), or a failure with Try again.
         */
        @NonNull
        private View stage(@NonNull Context context) {
            LinearLayout stage = new LinearLayout(context);
            stage.setOrientation(LinearLayout.VERTICAL);
            // What it says, its bar and its button are one row, in one capsule.
            mOwner.rows().single(stage);
            stage.setPadding(0, dp(context, 8), 0, 0);
            mStageText = mOwner.rows().label(context, "");
            mStageText.setMaxLines(3);
            stage.addView(mStageText, matchWrap());
            android.widget.ProgressBar bar = new android.widget.ProgressBar(context, null,
                android.R.attr.progressBarStyleHorizontal);
            bar.setMax(BAR_MAX);
            bar.setIndeterminate(false);
            int accent = EditSurfaceLook.accent(context);
            bar.setProgressTintList(ColorStateList.valueOf(accent));
            bar.setProgressBackgroundTintList(ColorStateList.valueOf(
                ColorUtils.setAlphaComponent(EditSurfaceLook.ink(context), 0x33)));
            LinearLayout.LayoutParams barParams = matchWrap();
            barParams.topMargin = dp(context, 8);
            stage.addView(bar, barParams);
            mBar = bar;
            mNote = hint(context, mOwner.rows());
            mNote.setText(R.string.depth_effects_can_leave);
            stage.addView(mNote, matchWrap());
            Button action = textButton(context, R.string.depth_effects_make, this::act);
            LinearLayout.LayoutParams actionParams = wrap();
            actionParams.gravity = Gravity.END;
            stage.addView(action, actionParams);
            mStageButton = action;
            mStage = stage;
            return stage;
        }

        /** Choose front's place on a photo taps cannot change: one plain line saying so. */
        @NonNull
        private View frontNote(@NonNull Context context) {
            TextView note = mOwner.rows().note(context);
            note.setText(R.string.depth_effects_taps_unavailable);
            // A row's height and the text centred in it, as the rows under it.
            note.setMinHeight(dp(context, mOwner.rows().rowHeightDp()));
            note.setGravity(Gravity.CENTER_VERTICAL);
            mOwner.rows().single(note);
            mFrontNote = note;
            return note;
        }

        /**
         * Choose front, one capsule that stands alone on the card while the person chooses: what a
         * tap does (or why it cannot), then Undo and Start over, and Done at the end. The picture
         * behind it dims what is not in front.
         */
        @NonNull
        private View chooseFront(@NonNull Context context) {
            LinearLayout choose = new LinearLayout(context);
            choose.setOrientation(LinearLayout.VERTICAL);
            mOwner.rows().single(choose);
            mHint = hint(context, mOwner.rows());
            choose.addView(mHint, matchWrap());
            LinearLayout actions = new LinearLayout(context);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.CENTER_VERTICAL);
            mUndo = textButton(context, R.string.depth_effects_undo, mOwner::undoTap);
            actions.addView(mUndo, wrap());
            mStartOver = textButton(context, R.string.depth_effects_start_over, mOwner::reset);
            actions.addView(mStartOver, wrap());
            actions.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1f));
            actions.addView(textButton(context, R.string.depth_effects_done, mOwner::stopPicking), wrap());
            choose.addView(actions, matchWrap());
            mChoose = choose;
            return choose;
        }

        /** The stage's one button: what it says is what it does. */
        private void act() {
            DepthRow row = mOwner.row();
            switch (row.line) {
                case ASK: mOwner.download(); break;
                case STEP: mOwner.stop(); break;
                case FAILED: mOwner.retryMake(); break;
                default: if (row.trail() == DepthRow.Trail.MAKE) mOwner.make(); break;
            }
        }

        /** The bar follows the make; nothing else is touched. */
        void refreshProgress() {
            android.widget.ProgressBar bar = mBar;
            if (bar == null || bar.getVisibility() != View.VISIBLE) return;
            int progress = Math.round(mOwner.makeShare() * BAR_MAX);
            if (bar.getProgress() != progress) bar.setProgress(progress);
        }

        private void refreshStage() {
            DepthRow row = mOwner.row();
            if (mStageText == null || mStageButton == null) return;
            Context context = mStageText.getContext();
            DepthRow.Trail trail = row.trail();
            boolean made = trail == DepthRow.Trail.MADE && row.line == DepthRow.Line.NONE;
            setShown(mStage, !made);
            setShown(mControls, made);
            CharSequence text;
            int button = 0;
            switch (row.line) {
                case ASK:
                    text = context.getString(R.string.depth_effects_download_text,
                        android.text.format.Formatter.formatShortFileSize(context, row.downloadBytes));
                    button = R.string.layered_photo_download;
                    break;
                case STEP:
                    text = context.getString(R.string.depth_effects_step, row.stepNumber, DepthRow.STEPS)
                        + " · " + context.getString(DepthEffectsRow.stepText(row.step));
                    button = R.string.layered_photo_stop;
                    break;
                case FAILED:
                    MakeFailure failure = row.failure == null ? MakeFailure.of(null) : row.failure;
                    text = context.getString(failure.text());
                    // Try again only where it can help: an unreadable photo fails the same way again.
                    button = failure.retryable() ? R.string.layered_photo_retry : 0;
                    break;
                default:
                    if (trail == DepthRow.Trail.NEEDS_PHOTO) {
                        text = context.getString(R.string.depth_effects_needs_photo);
                    } else {
                        text = context.getString(R.string.depth_effects_about);
                        button = R.string.depth_effects_make;
                    }
                    break;
            }
            if (!text.toString().contentEquals(mStageText.getText())) mStageText.setText(text);
            boolean making = row.line == DepthRow.Line.STEP;
            setShown(mBar, making);
            setShown(mNote, making);
            setText(mStageButton, button);
            refreshProgress();
        }

        @Override
        public void shown(@NonNull Thing thing) {
            refresh();
        }

        @Override
        public void released() {
            mFrontDoor = null;
            mFrontNote = null;
            mChoose = null;
            mUndo = null;
            mStartOver = null;
            mStage = null;
            mStageText = null;
            mBar = null;
            mNote = null;
            mStageButton = null;
            mControls = null;
            mHint = null;
            mClock = null;
            mTilt = null;
            mStrengthRow = null;
            mStrength = null;
            mLock = null;
        }

        /** Shows the draft as it is now; touches only what differs. */
        @Override
        public void refresh() {
            DepthDraft.Values now = mOwner.values();
            if (now == null || mHint == null) return;
            refreshStage();
            mSetting = true;
            refreshRows(now);
            // What a tap does, or what is in its way: the one line Choose front says.
            int hint = mOwner.tapRunning() ? R.string.layered_photo_tap_finding
                : mOwner.tapFailure() != 0 ? mOwner.tapFailure()
                : mOwner.tapsUnavailable() ? R.string.depth_effects_taps_unavailable
                : mOwner.tappable() ? R.string.layered_photo_tap_hint
                : R.string.layered_photo_tap_objects;
            setText(mHint, hint);
            enable(mUndo, !now.taps.isEmpty());
            enable(mStartOver, mOwner.canStartOver());
            check(mClock, now.look.clock.on);
            check(mTilt, now.look.tilt);
            if (mStrength != null && !mStrength.isPressed()) {
                int progress = Math.round(shareOf(now.look.strength) * SLIDER_MAX);
                if (mStrength.getProgress() != progress) mStrength.setProgress(progress);
            }
            check(mLock, now.look.lock);
            mSetting = false;
        }

        /**
         * Choose front stands alone while it is open; otherwise every row but it shows, the
         * strength only under Tilt, and the door where taps can change the front, else a line
         * saying they cannot.
         */
        private void refreshRows(@NonNull DepthDraft.Values now) {
            LinearLayout controls = mControls;
            if (controls == null) return;
            boolean choosing = mOwner.picking();
            for (int i = 0; i < controls.getChildCount(); i++) {
                View row = controls.getChildAt(i);
                boolean shown = row == mChoose ? choosing
                    : choosing ? false
                    : row == mStrengthRow ? now.look.tilt
                    : row == mFrontDoor ? !mOwner.tapsUnavailable()
                    : row == mFrontNote ? mOwner.tapsUnavailable()
                    : true;
                setShown(row, shown);
            }
        }
    }

    /**
     * The least tilt strength the slider gives: at its start the layers still move a little,
     * since Tilt's switch is what stills them.
     */
    static final float STRENGTH_MIN = 0.1f;

    /** The strength at slider position {@code share}, 0..1: {@link #STRENGTH_MIN} at the start, the full travel at the end. */
    static float strengthOf(float share) {
        float s = Float.isNaN(share) ? 0f : Math.max(0f, Math.min(1f, share));
        return STRENGTH_MIN + s * (1f - STRENGTH_MIN);
    }

    /** The slider position that shows {@code strength}. */
    static float shareOf(float strength) {
        float s = Float.isNaN(strength) ? DepthLook.DEFAULT_STRENGTH : strength;
        return Math.max(0f, Math.min(1f, (s - STRENGTH_MIN) / (1f - STRENGTH_MIN)));
    }

    /** The "from the photo" swatch's colours: a sky blue, a deep blue, a warm gold, round to the first. */
    private static final int[] PHOTO_SWEEP = {0xFFE7F4FF, 0xFF1D63B8, 0xFFE9B25A, 0xFFE7F4FF};

    /** The wallpaper clock's card. */
    static final class Clock implements ThingCard {
        @NonNull private final DepthEffects mOwner;
        @Nullable private LinearLayout mFaces;
        @Nullable private LinearLayout mColours;
        @Nullable private CompoundButton mDate;
        private boolean mSetting;

        Clock(@NonNull DepthEffects owner) {
            mOwner = owner;
        }

        @NonNull
        @Override
        public View build(@NonNull Context context, @NonNull Thing thing) {
            LinearLayout root = column(context);
            // ‹ goes up to the Depth card the clock belongs to, as Back does.
            root.addView(head(context, R.string.wallpaper_clock, mOwner::upFromClock), matchWrap());

            // Edit mode's rows, each its own capsule: Face, Colour, Date under the time. The size
            // and the place are the clock's own: its corner and a pinch, on the picture.
            LinearLayout rows = new LinearLayout(context);
            rows.setOrientation(LinearLayout.VERTICAL);
            mFaces = new LinearLayout(context);
            mFaces.setOrientation(LinearLayout.HORIZONTAL);
            for (ClockFace face : WallpaperClockArt.CARD_FACES) {
                TextView chip = mOwner.rows().chip(context, mFaces, context.getString(face.label), v -> changeClock(c ->
                    c.withFace((String) v.getTag())));
                chip.setTag(face.key);
            }
            // Eight faces never fit beside the label: they fold into a menu showing the face worn.
            mOwner.rows().choiceRow(context, rows, R.string.wallpaper_clock_face, scroll(context, mFaces));

            // Colour: its label over its swatches, one row.
            LinearLayout colourRow = new LinearLayout(context);
            colourRow.setOrientation(LinearLayout.VERTICAL);
            mOwner.rows().single(colourRow);
            TextView colourLabel = mOwner.rows().label(context, context.getString(R.string.wallpaper_clock_colour));
            colourLabel.setPadding(0, dp(context, 8), 0, dp(context, 8));
            colourRow.addView(colourLabel, matchWrap());
            mColours = new LinearLayout(context);
            mColours.setOrientation(LinearLayout.HORIZONTAL);
            mColours.setGravity(Gravity.CENTER_VERTICAL);
            int swatch = dp(context, 28);
            int gap = dp(context, 8);
            // From the photo (0), then the clock's own colours: seven swatches.
            int[] colours = new int[CLOCK_COLOURS.length + 1];
            System.arraycopy(CLOCK_COLOURS, 0, colours, 1, CLOCK_COLOURS.length);
            for (int colour : colours) {
                View chip = new View(context);
                chip.setTag(colour);
                chip.setContentDescription(context.getString(colour == 0
                    ? R.string.layered_photo_clock_colour_photo : R.string.wallpaper_clock_colour));
                chip.setOnClickListener(v -> changeClock(c -> c.withColour((Integer) v.getTag())));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(swatch, swatch);
                lp.setMarginEnd(gap);
                mColours.addView(chip, lp);
            }
            HorizontalScrollView colourScroll = scroll(context, mColours);
            colourScroll.setPadding(0, 0, 0, dp(context, 8));
            colourRow.addView(colourScroll, matchWrap());
            rows.addView(colourRow);

            mDate = mOwner.rows().switchRow(context, rows, R.string.layered_photo_clock_date);
            mDate.setOnCheckedChangeListener((b, on) -> {
                if (!mSetting) changeClock(c -> c.withDate(on));
            });
            mOwner.rows().dress(rows);
            root.addView(rows);
            refresh();
            return root;
        }

        private interface Edit {
            @NonNull WallpaperClock apply(@NonNull WallpaperClock clock);
        }

        private void changeClock(@NonNull Edit edit) {
            DepthDraft.Values now = mOwner.values();
            if (now != null) mOwner.change(now.withClock(edit.apply(now.look.clock)));
        }

        @Override
        public void shown(@NonNull Thing thing) {
            refresh();
        }

        @Override
        public void released() {
            mFaces = null;
            mColours = null;
            mDate = null;
        }

        @Override
        public void refresh() {
            DepthDraft.Values now = mOwner.values();
            if (now == null || mFaces == null || mColours == null) return;
            mSetting = true;
            Context context = mFaces.getContext();
            WallpaperClock c = now.look.clock;
            String face = WallpaperClockArt.faceOf(c.face).key;
            int ink = EditSurfaceLook.ink(context);
            int accent = EditSurfaceLook.accent(context);
            for (int i = 0; i < mFaces.getChildCount(); i++) {
                TextView chip = (TextView) mFaces.getChildAt(i);
                mOwner.rows().showChip(chip, face.equals(chip.getTag()));
            }
            for (int i = 0; i < mColours.getChildCount(); i++) {
                View chip = mColours.getChildAt(i);
                int colour = (Integer) chip.getTag();
                boolean lit = colour == c.colour;
                if (chip.getBackground() == null || chip.isSelected() != lit) {
                    chip.setSelected(lit);
                    chip.setBackground(swatch(context, colour, lit, ink, accent));
                }
            }
            check(mDate, c.date);
            mSetting = false;
        }

        @NonNull
        private static GradientDrawable swatch(@NonNull Context context, int colour, boolean lit, int ink,
                                               int accent) {
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            if (colour == 0) {
                // From the photo: the board's sweep of the colours a photo gives, a dot like the rest.
                d.setGradientType(GradientDrawable.SWEEP_GRADIENT);
                d.setColors(PHOTO_SWEEP);
            } else {
                d.setColor(colour);
            }
            d.setStroke(dp(context, EditSurfaceLook.ringStrokeDp(lit)), lit ? accent
                : EditSurfaceLook.withAlpha(ink, EditSurfaceLook.RING_REST_STROKE_ALPHA));
            return d;
        }
    }

    // ---- Small parts --------------------------------------------------------------------------

    /** A slider's move and let-go, from the person only. */
    private abstract static class Slide implements SeekBar.OnSeekBarChangeListener {
        abstract void moved(float share);

        abstract void let();

        @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
            if (fromUser) moved((float) progress / SLIDER_MAX);
        }

        @Override public void onStartTrackingTouch(SeekBar bar) {
        }

        @Override public void onStopTrackingTouch(SeekBar bar) {
            let();
        }
    }

    @NonNull
    private static LinearLayout column(@NonNull Context context) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 16);
        root.setPadding(pad, dp(context, 8), pad, dp(context, 8));
        return root;
    }

    @NonNull
    private static TextView title(@NonNull Context context, int text) {
        TextView view = label(context, text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        return view;
    }

    @NonNull
    private static TextView label(@NonNull Context context, int text) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextColor(EditSurfaceLook.ink(context));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        view.setMaxLines(1);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setMinHeight(dp(context, 40));
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    @NonNull
    private static TextView hint(@NonNull Context context, @NonNull CardRows rows) {
        TextView view = rows.note(context);
        view.setMaxLines(2);
        view.setPadding(0, dp(context, 8), 0, 0);
        view.setVisibility(View.GONE);
        return view;
    }

    /** A borderless text button in the accent, as the stage's own. */
    @NonNull
    private static Button textButton(@NonNull Context context, int text, @NonNull Runnable action) {
        Button button = new Button(context, null, android.R.attr.borderlessButtonStyle);
        button.setText(text);
        button.setTextColor(EditSurfaceLook.accent(context));
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinHeight(dp(context, 48));
        button.setMaxLines(1);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    /**
     * A card's head: ‹ (up one card, as Back does), then its title; the caller adds what ends it.
     */
    @NonNull
    static LinearLayout head(@NonNull Context context, int title, @NonNull Runnable up) {
        LinearLayout head = new LinearLayout(context);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton back = new ImageButton(context, null, android.R.attr.borderlessButtonStyle);
        back.setImageResource(R.drawable.ic_category_back_arrow);
        back.setImageTintList(ColorStateList.valueOf(EditSurfaceLook.ink(context)));
        back.setContentDescription(context.getString(R.string.edit_mode_back));
        back.setOnClickListener(v -> up.run());
        head.addView(back, new LinearLayout.LayoutParams(dp(context, 48), dp(context, 48)));
        head.addView(title(context, title),
            new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return head;
    }

    @NonNull
    private static HorizontalScrollView scroll(@NonNull Context context, @NonNull View row) {
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(row);
        return scroll;
    }

    private static void setText(@Nullable TextView view, int text) {
        if (view == null) return;
        int visibility = text == 0 ? View.GONE : View.VISIBLE;
        if (text != 0) {
            String value = view.getContext().getString(text);
            if (!value.contentEquals(view.getText())) view.setText(value);
        }
        if (view.getVisibility() != visibility) view.setVisibility(visibility);
    }

    /** Disabled reads as disabled: the button greys as Material's own do. */
    private static void enable(@Nullable View view, boolean on) {
        if (view == null || view.isEnabled() == on) return;
        view.setEnabled(on);
        view.setAlpha(on ? 1f : DISABLED_ALPHA);
    }

    /** Material's disabled content alpha. */
    private static final float DISABLED_ALPHA = 0.38f;

    private static void setShown(@Nullable View view, boolean shown) {
        if (view == null) return;
        int visibility = shown ? View.VISIBLE : View.GONE;
        if (view.getVisibility() != visibility) view.setVisibility(visibility);
    }

    private static void check(@Nullable CompoundButton button, boolean on) {
        if (button != null && button.isChecked() != on) button.setChecked(on);
    }

    @NonNull
    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    @NonNull
    private static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    static int dp(@NonNull Context context, int dp) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp,
            context.getResources().getDisplayMetrics()));
    }
}
