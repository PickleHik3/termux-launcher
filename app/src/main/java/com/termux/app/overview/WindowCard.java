package com.termux.app.overview;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.tiling.WindowKind;

/**
 * One window's card, the only one (Terl spec B): Overview's window tiles and the Switcher's chips
 * both build their cards here. A face of the ink, then the window's picture when the store has one
 * ({@link CardView#setPicture}), else the schematic card: its icon and name, with its place in the
 * layout marked in the corner. A compact card (the Switcher's) shows only the icon or the picture.
 * Its border is the face's rim: the accent when lit (the focused window, or the one under the
 * finger), otherwise a hairline.
 */
public final class WindowCard extends FrameLayout {

    /** The hairline's alpha over the ink. */
    private static final int HAIRLINE_ALPHA = 0x33;

    @NonNull private final GradientDrawable mFace = new GradientDrawable();
    @NonNull private final CardView mPicture;
    @Nullable private final CardView mMark;
    @Nullable private final LinearLayout mBody;
    @NonNull private final ImageView mIcon;
    @Nullable private final TextView mLabel;
    private final int mInk;
    private final int mAccent;
    private final int mRing;
    private final int mHairline;
    private boolean mLit;
    private boolean mHasPicture;
    /** A window of several panes: its split drawn in place of the glyph; null until one is shown. */
    @Nullable private CardView mSplit;

    public WindowCard(@NonNull Context context, int ink, int accent, boolean compact) {
        super(context);
        Resources r = context.getResources();
        mInk = ink;
        mAccent = accent;
        mRing = r.getDimensionPixelSize(R.dimen.overview_ring);
        mHairline = Math.max(1, Math.round(r.getDisplayMetrics().density * 0.5f));
        mFace.setCornerRadius(r.getDimension(compact ? R.dimen.overview_pane_corner : R.dimen.overview_card_corner));
        mFace.setColor(OverviewLook.cardFace(ink));
        setBackground(mFace);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

        mPicture = new CardView(context, ink, accent);
        mPicture.setCornerRadius(mFace.getCornerRadius());
        mPicture.setVisibility(GONE);
        addView(mPicture, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));

        mIcon = new ImageView(context);
        mIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mIcon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (compact) {
            mMark = null;
            mBody = null;
            mLabel = null;
            int glyph = Math.round(14f * r.getDisplayMetrics().density);
            addView(mIcon, new LayoutParams(glyph, glyph, Gravity.CENTER));
            return;
        }
        // The tile: the window's icon and its name, its place in the layout marked in the corner.
        mMark = new CardView(context, ink, accent);
        mMark.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams markParams = new LayoutParams(
            r.getDimensionPixelSize(R.dimen.overview_stack_mark_width),
            r.getDimensionPixelSize(R.dimen.overview_stack_mark_height), Gravity.TOP | Gravity.END);
        int gap = r.getDimensionPixelSize(R.dimen.overview_caption_gap);
        markParams.topMargin = gap;
        markParams.setMarginEnd(gap);
        addView(mMark, markParams);

        mBody = new LinearLayout(context);
        mBody.setOrientation(LinearLayout.VERTICAL);
        mBody.setGravity(Gravity.CENTER);
        mBody.setPadding(gap, gap, gap, gap);
        int glyph = r.getDimensionPixelSize(R.dimen.overview_stack_tile_icon);
        mBody.addView(mIcon, new LinearLayout.LayoutParams(glyph, glyph));
        mLabel = new TextView(context);
        mLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, r.getDimension(R.dimen.overview_label_text) * 0.9f);
        mLabel.setSingleLine(true);
        mLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mLabel.setGravity(Gravity.CENTER_HORIZONTAL);
        mLabel.setMinWidth(0);
        mLabel.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = gap;
        mBody.addView(mLabel, nameParams);
        addView(mBody, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /**
     * Dresses the card for a window of {@code kind}: its own icon {@code ownIcon} (a Linux app's)
     * or its kind's glyph, its name, its Workspace's layout with its tile lit ({@code facts}), and
     * whether it is lit now.
     */
    public void bind(@NonNull WindowKind kind, @Nullable Drawable ownIcon, @Nullable String name,
                     @Nullable CardFacts.Workspace facts, boolean lit) {
        if (ownIcon != null) mIcon.setImageDrawable(ownIcon);
        else mIcon.setImageResource(kindIcon(kind));
        if (mLabel != null) mLabel.setText(name);
        if (mMark != null) mMark.setFacts(facts);
        setLit(lit);
    }

    /**
     * Shows a window of several panes by its split ({@code split}, its pane in front lit) in place of
     * the glyph, with no corner mark: the split is the card's picture. Null puts the glyph back.
     */
    public void setSplit(@Nullable CardFacts.Workspace split) {
        if (mBody == null) return;
        boolean on = split != null;
        if (on && mSplit == null) {
            mSplit = new CardView(getContext(), mInk, mAccent);
            mSplit.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            mBody.addView(mSplit, 0, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }
        if (mSplit != null) {
            mSplit.setFacts(split);
            mSplit.setVisibility(on ? VISIBLE : GONE);
        }
        mIcon.setVisibility(on ? GONE : VISIBLE);
        if (mMark != null) mMark.setVisibility(on ? GONE : VISIBLE);
    }

    /** Whether the corner mark of its place in the layout shows; a window's own card needs none. */
    public void setMarkShown(boolean shown) {
        if (mMark != null) mMark.setVisibility(shown ? VISIBLE : GONE);
    }

    /** The window's picture, or null for the schematic card; a picture never blocks the card. */
    public void setPicture(@Nullable Bitmap picture) {
        boolean has = picture != null && !picture.isRecycled();
        mPicture.setPicture(has ? picture : null);
        if (has == mHasPicture) return;
        mHasPicture = has;
        mPicture.setVisibility(has ? VISIBLE : GONE);
        if (mBody != null) mBody.setVisibility(has ? GONE : VISIBLE);
        else mIcon.setVisibility(has ? GONE : VISIBLE);
    }

    /** Lights the border in the accent ({@code lit}), else leaves the hairline. */
    public void setLit(boolean lit) {
        mLit = lit;
        if (lit) mFace.setStroke(mRing, mAccent);
        else mFace.setStroke(mHairline, (mInk & 0x00FFFFFF) | (HAIRLINE_ALPHA << 24));
        int tint = lit ? mAccent : mInk;
        mIcon.setColorFilter(tint);
        if (mLabel != null) mLabel.setTextColor(tint);
    }

    public boolean isLit() {
        return mLit;
    }

    /** A window kind's glyph. */
    public static int kindIcon(@NonNull WindowKind kind) {
        switch (kind) {
            case LINUX_APP: return R.drawable.ic_distro_linux;
            case DISPLAY: return R.drawable.ic_ms_desktop_windows;
            case ASSISTANT: return R.drawable.ic_ms_auto_awesome;
            case SHELL:
            default: return R.drawable.ic_ms_terminal;
        }
    }
}
