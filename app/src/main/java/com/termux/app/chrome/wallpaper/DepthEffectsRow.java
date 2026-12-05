package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.surfaces.EditSurfaceLook;

/**
 * The Wallpaper card's Depth effects row: the switch, and under it one line ({@link DepthRow}):
 * the one-time download with "Download and make", the step running ("3 of 6 · Finding the
 * subject"), or a failure with Try again. It draws only what {@link #show} hands it, and only when
 * that changed: a step change, never a percent.
 */
public final class DepthEffectsRow extends LinearLayout {

    /** What the row's controls ask for. */
    public interface Actions {
        /** The switch was turned by the person. */
        void onSwitch(boolean on);

        /** "Download and make". */
        void onDownload();

        /** "Try again" after a failure. */
        void onRetry();
    }

    /** The switch's alpha while there is no photo to make it from. */
    static final float DISABLED_ALPHA = 0.38f;

    @NonNull private final CompoundButton mSwitch;
    @NonNull private final LinearLayout mLine;
    @NonNull private final TextView mText;
    @NonNull private final Button mAction;
    @Nullable private Actions mActions;
    @Nullable private DepthRow mShown;
    /** Set while the switch is turned from {@link #show}, so the listener ignores it. */
    private boolean mSetting;

    public DepthEffectsRow(@NonNull Context context) {
        super(context);
        setOrientation(VERTICAL);
        int ink = EditSurfaceLook.ink(context);
        int accent = EditSurfaceLook.accent(context);
        int minHeight = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 48,
            context.getResources().getDisplayMetrics()));

        android.widget.Switch toggle = new android.widget.Switch(context);
        toggle.setText(R.string.depth_effects);
        toggle.setTextColor(ink);
        toggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        toggle.setMinHeight(minHeight);
        toggle.setMinWidth(0);
        toggle.setMaxLines(1);
        toggle.setEllipsize(TextUtils.TruncateAt.END);
        // The layers glyph leads the label, at the label's own size.
        android.graphics.drawable.Drawable layers = androidx.core.content.ContextCompat
            .getDrawable(context, R.drawable.ic_ms_layers);
        if (layers != null) {
            layers = layers.mutate();
            int glyph = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 20,
                context.getResources().getDisplayMetrics()));
            layers.setBounds(0, 0, glyph, glyph);
            toggle.setCompoundDrawablesRelative(layers, null, null, null);
            toggle.setCompoundDrawablePadding(Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 12, context.getResources().getDisplayMetrics())));
            toggle.setCompoundDrawableTintList(ColorStateList.valueOf(ink));
        }
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new ColorStateList(states, new int[] {accent, ink}));
        toggle.setTrackTintList(new ColorStateList(states, new int[] {
            ColorUtils.setAlphaComponent(accent, 120), ColorUtils.setAlphaComponent(ink, 70)}));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (mSetting || mActions == null) return;
            mActions.onSwitch(checked);
        });
        mSwitch = toggle;
        addView(toggle, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        mLine = new LinearLayout(context);
        mLine.setOrientation(HORIZONTAL);
        mLine.setGravity(Gravity.CENTER_VERTICAL);
        mText = new TextView(context);
        mText.setTextColor(ColorUtils.setAlphaComponent(ink, 0xB3));
        mText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        mText.setMaxLines(2);
        mText.setEllipsize(TextUtils.TruncateAt.END);
        mLine.addView(mText, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        mAction = new Button(context, null, android.R.attr.borderlessButtonStyle);
        mAction.setTextColor(accent);
        mAction.setAllCaps(false);
        mAction.setMinWidth(0);
        mAction.setMaxLines(1);
        mAction.setEllipsize(TextUtils.TruncateAt.END);
        mAction.setOnClickListener(v -> {
            DepthRow shown = mShown;
            if (shown == null || mActions == null) return;
            if (shown.line == DepthRow.Line.ASK) mActions.onDownload();
            else if (shown.line == DepthRow.Line.FAILED) mActions.onRetry();
        });
        mLine.addView(mAction, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        mLine.setVisibility(GONE);
        addView(mLine, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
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
        // The disabled switch reads as unavailable: dimmed, with the reason under it.
        boolean needsPhoto = !row.enabled && row.line == DepthRow.Line.NONE;
        float alpha = row.enabled ? 1f : DISABLED_ALPHA;
        if (mSwitch.getAlpha() != alpha) mSwitch.setAlpha(alpha);
        Context context = getContext();
        switch (row.line) {
            case ASK:
                mText.setText(context.getString(R.string.depth_effects_download_text,
                    Formatter.formatShortFileSize(context, row.downloadBytes)));
                mAction.setText(R.string.layered_photo_download);
                mAction.setVisibility(VISIBLE);
                break;
            case STEP:
                mText.setText(context.getString(R.string.depth_effects_step, row.stepNumber, DepthRow.STEPS)
                    + " · " + context.getString(stepText(row.step)));
                mAction.setVisibility(GONE);
                break;
            case FAILED:
                mText.setText(LayeredPhotoActivity.reasonText(
                    row.reason == null ? LayeredMaking.Reason.OTHER : row.reason));
                mAction.setText(R.string.layered_photo_retry);
                mAction.setVisibility(VISIBLE);
                break;
            default:
                if (needsPhoto) {
                    mText.setText(R.string.depth_effects_needs_photo);
                    mAction.setVisibility(GONE);
                }
                break;
        }
        int visibility = row.line == DepthRow.Line.NONE && !needsPhoto ? GONE : VISIBLE;
        if (mLine.getVisibility() != visibility) mLine.setVisibility(visibility);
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
        return mText.getText();
    }
}
