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
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.ai.LayeredStore;
import com.termux.app.launcher.widget.builtin.ClockFace;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingCard;
import com.termux.app.wall.WallpaperClockPolicy;

/**
 * The cards of Depth effects ({@link Depth}: In front, Clock behind the subject, Move with the
 * phone, Also on the lock screen, the reset arrow) and of the wallpaper clock ({@link Clock}:
 * Face, Size, Colour, Date under the time). Each control is one change of {@link DepthEffects}'
 * draft; a slider previews while it moves and is one step when it is let go. Edit mode dresses
 * the card; it only fills itself.
 */
final class DepthCards {

    private DepthCards() {}

    /** The sliders' resolution. */
    static final int SLIDER_MAX = LayeredPhotoScreen.SLIDER_MAX;

    /** Depth effects' card. */
    static final class Depth implements ThingCard {
        @NonNull private final DepthEffects mOwner;
        @Nullable private TextView mHint;
        @Nullable private View mFrontRow;
        @Nullable private SeekBar mFront;
        @Nullable private CompoundButton mClock;
        @Nullable private CompoundButton mTilt;
        @Nullable private CompoundButton mLock;
        private boolean mSetting;

        Depth(@NonNull DepthEffects owner) {
            mOwner = owner;
        }

        @NonNull
        @Override
        public View build(@NonNull Context context, @NonNull Thing thing) {
            LinearLayout root = column(context);
            LinearLayout head = new LinearLayout(context);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(title(context, R.string.depth_effects),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            ImageButton reset = new ImageButton(context, null, android.R.attr.borderlessButtonStyle);
            reset.setImageResource(R.drawable.ic_rl_reset);
            reset.setImageTintList(ColorStateList.valueOf(EditSurfaceLook.ink(context)));
            reset.setContentDescription(context.getString(R.string.layered_photo_tap_reset));
            reset.setOnClickListener(v -> mOwner.reset());
            head.addView(reset, new LinearLayout.LayoutParams(dp(context, 48), dp(context, 48)));
            root.addView(head, matchWrap());

            mHint = hint(context);
            root.addView(mHint, matchWrap());

            LinearLayout front = new LinearLayout(context);
            front.setOrientation(LinearLayout.HORIZONTAL);
            front.setGravity(Gravity.CENTER_VERTICAL);
            front.addView(label(context, R.string.depth_effects_in_front), wrap());
            mFront = slider(context, R.string.depth_effects_in_front);
            mFront.setOnSeekBarChangeListener(new Slide() {
                @Override void moved(float share) {
                    DepthDraft.Values now = mOwner.values();
                    if (now != null) mOwner.preview(now.withLevel(LayeredMaking.levelOf(share)));
                }

                @Override void let() {
                    mOwner.settle();
                }
            });
            front.addView(mFront, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            mFrontRow = front;
            root.addView(front, matchWrap());

            mClock = toggle(context, R.string.layered_photo_clock, (b, on) -> {
                DepthDraft.Values now = mOwner.values();
                if (mSetting || now == null) return;
                LayeredStore.Clock c = now.clock;
                mOwner.change(now.withClock(new LayeredStore.Clock(on, c.face, c.size, c.height, c.colour,
                    c.measured, c.date)));
            });
            root.addView(mClock, matchWrap());
            mTilt = toggle(context, R.string.layered_photo_tilt, (b, on) -> {
                DepthDraft.Values now = mOwner.values();
                if (!mSetting && now != null) mOwner.change(now.withTilt(on));
            });
            root.addView(mTilt, matchWrap());
            mLock = toggle(context, R.string.layered_photo_lock, (b, on) -> {
                DepthDraft.Values now = mOwner.values();
                if (!mSetting && now != null) mOwner.change(now.withLock(on));
            });
            root.addView(mLock, matchWrap());
            refresh();
            return root;
        }

        @Override
        public void shown(@NonNull Thing thing) {
            refresh();
        }

        @Override
        public void released() {
            mHint = null;
            mFrontRow = null;
            mFront = null;
            mClock = null;
            mTilt = null;
            mLock = null;
        }

        /** Shows the draft as it is now; touches only what differs. */
        @Override
        public void refresh() {
            DepthDraft.Values now = mOwner.values();
            if (now == null || mHint == null) return;
            mSetting = true;
            int hint = mOwner.tapRunning() ? R.string.layered_photo_tap_finding
                : mOwner.tapFailure() != 0 ? mOwner.tapFailure()
                : mOwner.tappable() ? R.string.depth_effects_tap_hint : 0;
            setText(mHint, hint);
            boolean depthCut = mOwner.depthCut();
            setShown(mFrontRow, depthCut);
            if (mFront != null && depthCut && !mFront.isPressed()) {
                int progress = Math.round(LayeredMaking.sliderOf(mOwner.shownLevel()) * SLIDER_MAX);
                if (mFront.getProgress() != progress) mFront.setProgress(progress);
            }
            check(mClock, now.clock.on);
            check(mTilt, now.tilt);
            check(mLock, now.lock);
            mSetting = false;
        }
    }

    /** The "from the photo" swatch's colours: a sky blue, a deep blue, a warm gold, round to the first. */
    private static final int[] PHOTO_SWEEP = {0xFFE7F4FF, 0xFF1D63B8, 0xFFE9B25A, 0xFFE7F4FF};

    /** The wallpaper clock's card. */
    static final class Clock implements ThingCard {
        @NonNull private final DepthEffects mOwner;
        @Nullable private LinearLayout mFaces;
        @Nullable private LinearLayout mColours;
        @Nullable private SeekBar mSize;
        @Nullable private CompoundButton mDate;
        private boolean mSetting;

        Clock(@NonNull DepthEffects owner) {
            mOwner = owner;
        }

        @NonNull
        @Override
        public View build(@NonNull Context context, @NonNull Thing thing) {
            LinearLayout root = column(context);
            root.addView(title(context, R.string.wallpaper_clock), matchWrap());

            root.addView(label(context, R.string.wallpaper_clock_face), matchWrap());
            mFaces = new LinearLayout(context);
            mFaces.setOrientation(LinearLayout.HORIZONTAL);
            for (ClockFace face : WallpaperClockArt.CARD_FACES) {
                Button chip = new Button(context, null, android.R.attr.borderlessButtonStyle);
                chip.setText(face.label);
                chip.setAllCaps(false);
                chip.setMinWidth(0);
                chip.setMaxLines(1);
                chip.setEllipsize(TextUtils.TruncateAt.END);
                chip.setTag(face.key);
                chip.setOnClickListener(v -> changeClock(c -> new LayeredStore.Clock(c.on, (String) v.getTag(),
                    c.size, c.height, c.colour, c.measured, c.date)));
                mFaces.addView(chip, wrap());
            }
            root.addView(scroll(context, mFaces), matchWrap());

            LinearLayout size = new LinearLayout(context);
            size.setOrientation(LinearLayout.HORIZONTAL);
            size.setGravity(Gravity.CENTER_VERTICAL);
            size.addView(label(context, R.string.layered_photo_clock_size), wrap());
            mSize = slider(context, R.string.layered_photo_clock_size);
            mSize.setOnSeekBarChangeListener(new Slide() {
                @Override void moved(float share) {
                    DepthDraft.Values now = mOwner.values();
                    if (now == null) return;
                    LayeredStore.Clock c = now.clock;
                    float value = WallpaperClockPolicy.SIZE_MIN
                        + share * (WallpaperClockPolicy.SIZE_MAX - WallpaperClockPolicy.SIZE_MIN);
                    mOwner.preview(now.withClock(new LayeredStore.Clock(c.on, c.face, value, c.height, c.colour,
                        c.measured, c.date)));
                }

                @Override void let() {
                    mOwner.settle();
                }
            });
            size.addView(mSize, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            root.addView(size, matchWrap());

            root.addView(label(context, R.string.wallpaper_clock_colour), matchWrap());
            mColours = new LinearLayout(context);
            mColours.setOrientation(LinearLayout.HORIZONTAL);
            mColours.setGravity(Gravity.CENTER_VERTICAL);
            int swatch = dp(context, 28);
            int gap = dp(context, 8);
            // From the photo (0), then the colours the making screen offers: seven swatches.
            int[] colours = new int[LayeredPhotoScreen.COLOURS.length + 1];
            System.arraycopy(LayeredPhotoScreen.COLOURS, 0, colours, 1, LayeredPhotoScreen.COLOURS.length);
            for (int colour : colours) {
                View chip = new View(context);
                chip.setTag(colour);
                chip.setContentDescription(context.getString(colour == 0
                    ? R.string.layered_photo_clock_colour_photo : R.string.wallpaper_clock_colour));
                chip.setOnClickListener(v -> changeClock(c -> new LayeredStore.Clock(c.on, c.face, c.size,
                    c.height, (Integer) v.getTag(), 0, c.date)));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(swatch, swatch);
                lp.setMarginEnd(gap);
                mColours.addView(chip, lp);
            }
            root.addView(scroll(context, mColours), matchWrap());

            mDate = toggle(context, R.string.layered_photo_clock_date, (b, on) -> {
                if (!mSetting) changeClock(c -> new LayeredStore.Clock(c.on, c.face, c.size, c.height, c.colour,
                    c.measured, on));
            });
            root.addView(mDate, matchWrap());
            refresh();
            return root;
        }

        private interface Edit {
            @NonNull LayeredStore.Clock apply(@NonNull LayeredStore.Clock clock);
        }

        private void changeClock(@NonNull Edit edit) {
            DepthDraft.Values now = mOwner.values();
            if (now != null) mOwner.change(now.withClock(edit.apply(now.clock)));
        }

        @Override
        public void shown(@NonNull Thing thing) {
            refresh();
        }

        @Override
        public void released() {
            mFaces = null;
            mColours = null;
            mSize = null;
            mDate = null;
        }

        @Override
        public void refresh() {
            DepthDraft.Values now = mOwner.values();
            if (now == null || mFaces == null || mColours == null) return;
            mSetting = true;
            Context context = mFaces.getContext();
            LayeredStore.Clock c = now.clock;
            String face = WallpaperClockArt.faceOf(c.face).key;
            int ink = EditSurfaceLook.ink(context);
            int accent = EditSurfaceLook.accent(context);
            for (int i = 0; i < mFaces.getChildCount(); i++) {
                View chip = mFaces.getChildAt(i);
                boolean lit = face.equals(chip.getTag());
                if (chip.isSelected() != lit) {
                    chip.setSelected(lit);
                    ((Button) chip).setTextColor(lit ? accent : ink);
                }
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
            if (mSize != null && !mSize.isPressed()) {
                float share = (c.size - WallpaperClockPolicy.SIZE_MIN)
                    / (WallpaperClockPolicy.SIZE_MAX - WallpaperClockPolicy.SIZE_MIN);
                int progress = Math.round(Math.max(0f, Math.min(1f, share)) * SLIDER_MAX);
                if (mSize.getProgress() != progress) mSize.setProgress(progress);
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
    private static TextView hint(@NonNull Context context) {
        TextView view = new TextView(context);
        view.setTextColor(ColorUtils.setAlphaComponent(EditSurfaceLook.ink(context), 0xB3));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        view.setMaxLines(2);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setVisibility(View.GONE);
        return view;
    }

    @NonNull
    private static SeekBar slider(@NonNull Context context, int description) {
        SeekBar bar = new SeekBar(context);
        bar.setMax(SLIDER_MAX);
        bar.setContentDescription(context.getString(description));
        int accent = EditSurfaceLook.accent(context);
        bar.setProgressTintList(ColorStateList.valueOf(accent));
        bar.setThumbTintList(ColorStateList.valueOf(accent));
        bar.setMinimumHeight(dp(context, 40));
        return bar;
    }

    @NonNull
    private static CompoundButton toggle(@NonNull Context context, int text,
                                         @NonNull CompoundButton.OnCheckedChangeListener listener) {
        android.widget.Switch toggle = new android.widget.Switch(context);
        int ink = EditSurfaceLook.ink(context);
        int accent = EditSurfaceLook.accent(context);
        toggle.setText(text);
        toggle.setTextColor(ink);
        toggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        toggle.setMinHeight(dp(context, 48));
        toggle.setMinWidth(0);
        toggle.setMaxLines(1);
        toggle.setEllipsize(TextUtils.TruncateAt.END);
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new ColorStateList(states, new int[] {accent, ink}));
        toggle.setTrackTintList(new ColorStateList(states, new int[] {
            ColorUtils.setAlphaComponent(accent, 120), ColorUtils.setAlphaComponent(ink, 70)}));
        toggle.setOnCheckedChangeListener(listener);
        return toggle;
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
