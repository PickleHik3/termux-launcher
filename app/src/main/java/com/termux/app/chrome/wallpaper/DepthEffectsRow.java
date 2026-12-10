package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.surfaces.EditSurfaceLook;

/**
 * The Wallpaper card's Depth effects row: a door to the Depth card. It ends in what can be done
 * next ({@link DepthRow#trail}): ✦ to make the layers, the step while they are made ("3 of 6", still:
 * nothing on the row repaints while the make runs), or › and the
 * switch that shows or hides what is made. Without a photo it is dimmed with the reason under
 * it. It draws only what {@link #show} hands it, and only when that changed.
 */
public final class DepthEffectsRow extends LinearLayout {

    /** What the row's controls ask for. */
    public interface Actions {
        /** The row was tapped: the Depth card opens. */
        void onOpen();

        /** The switch was turned by the person. */
        void onSwitch(boolean on);
    }

    /** The row's alpha while there is no photo to make it from. */
    static final float DISABLED_ALPHA = 0.38f;

    @NonNull private final LinearLayout mDoor;
    @NonNull private final TextView mLabel;
    @NonNull private final ImageView mMake;
    @NonNull private final TextView mStep;
    @NonNull private final ImageView mChevron;
    @NonNull private final CompoundButton mSwitch;
    @NonNull private final TextView mText;
    @Nullable private Actions mActions;
    @Nullable private DepthRow mShown;
    /** Set while the switch is turned from {@link #show}, so the listener ignores it. */
    private boolean mSetting;

    public DepthEffectsRow(@NonNull Context context) {
        super(context);
        setOrientation(VERTICAL);
        int ink = EditSurfaceLook.ink(context);
        int accent = EditSurfaceLook.accent(context);
        int minHeight = dp(context, 48);
        int glyph = dp(context, 20);

        mDoor = new LinearLayout(context);
        mDoor.setOrientation(HORIZONTAL);
        mDoor.setGravity(Gravity.CENTER_VERTICAL);
        mDoor.setMinimumHeight(minHeight);
        mDoor.setClickable(true);
        mDoor.setFocusable(true);
        mDoor.setOnClickListener(v -> {
            if (mActions != null) mActions.onOpen();
        });

        mLabel = new TextView(context);
        mLabel.setText(R.string.depth_effects);
        mLabel.setTextColor(ink);
        mLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        mLabel.setMaxLines(1);
        mLabel.setEllipsize(TextUtils.TruncateAt.END);
        mLabel.setGravity(Gravity.CENTER_VERTICAL);
        // The layers glyph leads the label, at the label's own size.
        Drawable layers = ContextCompat.getDrawable(context, R.drawable.ic_ms_layers);
        if (layers != null) {
            layers = layers.mutate();
            layers.setBounds(0, 0, glyph, glyph);
            mLabel.setCompoundDrawablesRelative(layers, null, null, null);
            mLabel.setCompoundDrawablePadding(dp(context, 12));
            mLabel.setCompoundDrawableTintList(ColorStateList.valueOf(ink));
        }
        mDoor.addView(mLabel, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        mMake = glyph(context, R.drawable.ic_ms_auto_awesome, accent, glyph);
        mDoor.addView(mMake, new LayoutParams(glyph, glyph));
        mStep = new TextView(context);
        mStep.setTextColor(accent);
        mStep.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        mStep.setMaxLines(1);
        mStep.setVisibility(GONE);
        mDoor.addView(mStep, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        mChevron = glyph(context, R.drawable.ic_editor_chevron_right, ink, dp(context, 24));
        mChevron.setVisibility(GONE);
        mDoor.addView(mChevron, new LayoutParams(dp(context, 24), dp(context, 24)));

        android.widget.Switch toggle = new android.widget.Switch(context);
        toggle.setContentDescription(context.getString(R.string.depth_effects));
        toggle.setMinHeight(minHeight);
        toggle.setMinWidth(0);
        toggle.setPaddingRelative(dp(context, 8), 0, 0, 0);
        com.termux.app.surfaces.EditSurfaceLook.tintSwitch(toggle, ink, accent);
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (mSetting || mActions == null) return;
            mActions.onSwitch(checked);
        });
        toggle.setVisibility(GONE);
        mSwitch = toggle;
        mDoor.addView(toggle, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        addView(mDoor, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        mText = new TextView(context);
        mText.setTextColor(ColorUtils.setAlphaComponent(ink, 0xB3));
        mText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        mText.setMaxLines(2);
        mText.setEllipsize(TextUtils.TruncateAt.END);
        mText.setText(R.string.depth_effects_needs_photo);
        mText.setVisibility(GONE);
        addView(mText, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    public void setActions(@Nullable Actions actions) {
        mActions = actions;
    }

    /** Shows {@code row}; nothing is touched when it equals what is shown. */
    public void show(@NonNull DepthRow row) {
        if (row.equals(mShown)) return;
        mShown = row;
        if (mSwitch.isChecked() != row.on) {
            mSetting = true;
            mSwitch.setChecked(row.on);
            mSetting = false;
        }
        if (mSwitch.isEnabled() != row.enabled) mSwitch.setEnabled(row.enabled);
        DepthRow.Trail trail = row.trail();
        boolean enabled = trail != DepthRow.Trail.NEEDS_PHOTO;
        if (mDoor.isEnabled() != enabled) mDoor.setEnabled(enabled);
        // Without a photo the row reads as unavailable: dimmed, with the reason under it.
        float alpha = enabled ? 1f : DISABLED_ALPHA;
        if (mDoor.getAlpha() != alpha) mDoor.setAlpha(alpha);
        setShown(mMake, trail == DepthRow.Trail.MAKE);
        if (trail == DepthRow.Trail.MAKING) {
            String step = getContext().getString(R.string.depth_effects_step, row.stepNumber, DepthRow.STEPS);
            if (!step.contentEquals(mStep.getText())) mStep.setText(step);
        }
        setShown(mStep, trail == DepthRow.Trail.MAKING);
        setShown(mChevron, trail == DepthRow.Trail.MADE);
        setShown(mSwitch, trail == DepthRow.Trail.MADE);
        setShown(mText, !enabled);
    }

    @NonNull
    private static ImageView glyph(@NonNull Context context, int drawable, int tint, int size) {
        ImageView view = new ImageView(context);
        view.setImageResource(drawable);
        view.setImageTintList(ColorStateList.valueOf(tint));
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setMinimumWidth(size);
        view.setMinimumHeight(size);
        view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    private static void setShown(@NonNull View view, boolean shown) {
        int visibility = shown ? VISIBLE : GONE;
        if (view.getVisibility() != visibility) view.setVisibility(visibility);
    }

    private static int dp(@NonNull Context context, int dp) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp,
            context.getResources().getDisplayMetrics()));
    }

    @StringRes
    static int stepText(@NonNull LayeredMaking.Step step) {
        switch (step) {
            case DOWNLOAD: return R.string.layered_photo_step_download;
            case DEPTH: return R.string.layered_photo_step_depth;
            case SUBJECT: return R.string.layered_photo_step_subject;
            case OBJECTS: return R.string.layered_photo_step_objects;
            case FILL: return R.string.layered_photo_step_fill;
            case SAVE: return R.string.layered_photo_step_save;
            default: return R.string.layered_photo_step_starting;
        }
    }

    @VisibleForTesting
    @Nullable
    DepthRow shown() {
        return mShown;
    }

    @VisibleForTesting
    @NonNull
    CharSequence lineText() {
        return mText.getVisibility() == VISIBLE ? mText.getText() : "";
    }

    /** The door: what a tap on the row lands on. For tests. */
    @VisibleForTesting
    @NonNull
    View door() {
        return mDoor;
    }
}
