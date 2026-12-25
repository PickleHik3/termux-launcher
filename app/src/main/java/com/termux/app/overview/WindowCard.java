package com.termux.app.overview;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.tiling.PaneKind;

/**
 * One pane's card, the only one (Trmx spec B): Overview's pane tiles and the Switcher's chips
 * both build their cards here. A face of the ink, then the pane's picture when the store has one
 * ({@link CardView#setPicture}), else the schematic card: its icon and name, with its place in the
 * layout marked in the corner. A compact card (the Switcher's) shows only the icon or the picture.
 * Its border runs all round, over the picture: the accent when lit (the focused pane, or the one under the
 * finger), otherwise a hairline.
 */
public final class WindowCard extends FrameLayout {

    /** The hairline's alpha over the ink. */
    private static final int HAIRLINE_ALPHA = 0x33;
    /** The title bar's tint of the ink. */
    private static final int TITLE_BAR_ALPHA = 0x1F;

    @NonNull private final GradientDrawable mFace = new GradientDrawable();
    /** The border, drawn over the picture and the title bar: under them only its top edge showed. */
    @NonNull private final GradientDrawable mBorder = new GradientDrawable();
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
    /** A window of several panes: its panes drawn as its split stands, in place of the glyph; null until one is shown. */
    @Nullable private WindowShapeView mShape;
    /** A window's title bar along the card's top (Overview's windows); null for a card without one. */
    @Nullable private TextView mTitleBar;
    /** The sign of the pane that holds the wake lock, on a card with no title bar; null until one shows. */
    @Nullable private ImageView mAwake;
    /** The title bar's height, in px: {@link #TITLE_BAR_DP}, or its text's line where a large font needs more. */
    private int mTitleHeight;

    public WindowCard(@NonNull Context context, int ink, int accent, boolean compact) {
        super(context);
        Resources r = context.getResources();
        mInk = ink;
        mAccent = accent;
        mRing = r.getDimensionPixelSize(R.dimen.overview_ring);
        mHairline = Math.max(1, Math.round(r.getDisplayMetrics().density * 0.5f));
        mTitleHeight = Math.round(TITLE_BAR_DP * r.getDisplayMetrics().density);
        mFace.setCornerRadius(r.getDimension(compact ? R.dimen.overview_pane_corner : R.dimen.overview_card_corner));
        mFace.setColor(OverviewLook.cardFace(ink));
        mBorder.setCornerRadius(mFace.getCornerRadius());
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
        // The tile: the pane's icon and its name, its place in the layout marked in the corner.
        mMark = new CardView(context, ink, accent);
        mMark.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Its outlines stand half outside their boxes.
        mMark.setPad(r.getDimension(R.dimen.overview_pane_stroke) / 2f);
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
     * Dresses the card for a pane of {@code kind}: its own icon {@code ownIcon} (a Linux app's)
     * or its kind's glyph, its name, its Workspace's layout with its tile lit ({@code facts}), and
     * whether it is lit now.
     */
    public void bind(@NonNull PaneKind kind, @Nullable Drawable ownIcon, @Nullable String name,
                     @Nullable CardFacts.Workspace facts, boolean lit) {
        if (ownIcon != null) mIcon.setImageDrawable(ownIcon);
        else mIcon.setImageResource(kindIcon(kind));
        if (mLabel != null) mLabel.setText(name);
        // Alone in its layout it has no place to tell.
        if (mMark != null) mMark.setFacts(facts != null && facts.paneCount() > 1 ? facts : null);
        // A terminal's picture shows its top, where its text starts (#515: a new one's centre is
        // empty, so its card read as a blank tile).
        mPicture.setPictureFromTop(kind == PaneKind.SHELL);
        setLit(lit);
    }

    /** The card's corner, px: its face and its picture; set before {@link #setTitleBar}. */
    public void setCornerRadius(float radiusPx) {
        float radius = Math.max(0f, radiusPx);
        if (mFace.getCornerRadius() == radius) return;
        mFace.setCornerRadius(radius);
        mBorder.setCornerRadius(radius);
        mPicture.setCornerRadius(radius);
    }

    @Override
    protected void dispatchDraw(@NonNull android.graphics.Canvas canvas) {
        super.dispatchDraw(canvas);
        mBorder.setBounds(0, 0, getWidth(), getHeight());
        mBorder.draw(canvas);
    }

    /** The title bar's height: thin, like a pane's titlebar. */
    static final float TITLE_BAR_DP = 18f;

    /**
     * Gives the card a title bar along its top reading {@code title} (Overview's windows): it is the
     * handle a drag takes the whole window by. The picture and glyph stand below it. Returns the bar.
     */
    @NonNull
    public View setTitleBar(@Nullable String title) {
        if (mTitleBar == null) {
            Resources r = getResources();
            TextView bar = new TextView(getContext());
            bar.setTextSize(TypedValue.COMPLEX_UNIT_PX, r.getDimension(R.dimen.overview_label_text) * 0.8f);
            bar.setSingleLine(true);
            bar.setEllipsize(android.text.TextUtils.TruncateAt.END);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setMinWidth(0);
            int side = r.getDimensionPixelSize(R.dimen.overview_caption_gap) * 2;
            bar.setPadding(side, 0, side, 0);
            bar.setCompoundDrawablePadding(side / 4);
            float corner = mFace.getCornerRadius();
            GradientDrawable strip = new GradientDrawable();
            strip.setCornerRadii(new float[] {corner, corner, corner, corner, 0f, 0f, 0f, 0f});
            strip.setColor((mInk & 0x00FFFFFF) | (TITLE_BAR_ALPHA << 24));
            bar.setBackground(strip);
            bar.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            mTitleHeight = Math.max(mTitleHeight, bar.getLineHeight() + Math.round(2f * r.getDisplayMetrics().density));
            addView(bar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, mTitleHeight, Gravity.TOP));
            mTitleBar = bar;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child == bar || !(child.getLayoutParams() instanceof LayoutParams)) continue;
                LayoutParams params = (LayoutParams) child.getLayoutParams();
                params.topMargin += mTitleHeight;
                child.setLayoutParams(params);
            }
        }
        mTitleBar.setText(title);
        mTitleBar.setTextColor(mLit ? mAccent : mInk);
        // The bar carries the name: the body below is the picture alone.
        if (mLabel != null) mLabel.setVisibility(GONE);
        return mTitleBar;
    }

    /**
     * Shows a window of several panes by its own split ({@code shape}, pane {@code lit} in front) in
     * place of the glyph, with no corner mark; past three panes, its pane count.
     */
    public void setShape(@NonNull com.termux.app.tiling.Windows.Shape shape, long lit) {
        if (mBody == null) return;
        if (mShape == null) {
            mShape = new WindowShapeView(getContext(), mInk, mAccent);
            mBody.addView(mShape, 0, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }
        mShape.setShape(shape, lit);
        mShape.setVisibility(VISIBLE);
        mIcon.setVisibility(GONE);
        if (mMark != null) mMark.setVisibility(GONE);
    }

    /**
     * The pane drawn at screen point ({@code rawX}, {@code rawY}), for a card showing a window's split;
     * {@link com.termux.app.tiling.TilingStack#NO_PANE} off its panes, past three panes, or with no split.
     */
    public long paneAt(float rawX, float rawY) {
        WindowShapeView shape = mShape;
        if (shape == null || shape.getVisibility() != VISIBLE || !shape.isShown()) {
            return com.termux.app.tiling.TilingStack.NO_PANE;
        }
        int[] at = new int[2];
        shape.getLocationOnScreen(at);
        return shape.paneAt(rawX - at[0], rawY - at[1]);
    }

    /**
     * Marks pane {@code pane} of the card as the one holding the wake lock: in its own place where
     * the card draws a split, else in the title bar, else in the corner. NO_PANE takes the mark away.
     */
    void setAwake(long pane) {
        boolean on = pane != com.termux.app.tiling.TilingStack.NO_PANE;
        if (mShape != null && mShape.setAwake(pane)) on = false;
        if (mTitleBar != null) {
            Drawable cup = null;
            if (on) {
                int size = Math.round(mTitleBar.getTextSize() * 1.2f);
                cup = androidx.core.content.ContextCompat.getDrawable(getContext(), R.drawable.ic_ms_local_cafe).mutate();
                cup.setBounds(0, 0, size, size);
                cup.setTint(mLit ? mAccent : mInk);
            }
            mTitleBar.setCompoundDrawablesRelative(null, null, cup, null);
            return;
        }
        if (on && mAwake == null) {
            Resources r = getResources();
            mAwake = new ImageView(getContext());
            mAwake.setImageResource(R.drawable.ic_ms_local_cafe);
            mAwake.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            // On a ground of its own: a pane's picture under it may be of any colour, its ink's too.
            GradientDrawable ground = new GradientDrawable();
            ground.setShape(GradientDrawable.OVAL);
            ground.setColor(androidx.core.graphics.ColorUtils.calculateLuminance(mInk) > 0.4 ? 0xE6000000 : 0xE6FFFFFF);
            mAwake.setBackground(ground);
            // As tall as the layout mark in the other corner, and as far in.
            int size = r.getDimensionPixelSize(R.dimen.overview_stack_mark_height);
            int inset = size / 6;
            mAwake.setPadding(inset, inset, inset, inset);
            LayoutParams params = new LayoutParams(size, size, Gravity.TOP | Gravity.START);
            int gap = r.getDimensionPixelSize(R.dimen.overview_caption_gap);
            params.topMargin = gap;
            params.setMarginStart(gap);
            addView(mAwake, params);
        }
        if (mAwake == null) return;
        mAwake.setColorFilter(mLit ? mAccent : mInk);
        mAwake.setVisibility(on ? VISIBLE : GONE);
    }

    /** The title bar ({@link #setTitleBar}); null for a card without one. */
    @Nullable
    View titleBar() {
        return mTitleBar;
    }

    /** Whether the card shows a window's split pane by pane. */
    public boolean showsSplit() {
        return mShape != null && mShape.getVisibility() == VISIBLE;
    }

    /** Whether the corner mark of its place in the layout shows; a window's own card needs none. */
    public void setMarkShown(boolean shown) {
        if (mMark != null) mMark.setVisibility(shown ? VISIBLE : GONE);
    }

    /** The pane's picture, or null for the schematic card; a picture never blocks the card. */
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
        if (lit) mBorder.setStroke(mRing, mAccent);
        else mBorder.setStroke(mHairline, (mInk & 0x00FFFFFF) | (HAIRLINE_ALPHA << 24));
        invalidate();
        int tint = lit ? mAccent : mInk;
        mIcon.setColorFilter(tint);
        if (mLabel != null) mLabel.setTextColor(tint);
        if (mTitleBar != null) {
            mTitleBar.setTextColor(tint);
            Drawable cup = mTitleBar.getCompoundDrawablesRelative()[2];
            if (cup != null) cup.setTint(tint);
        }
        if (mAwake != null) mAwake.setColorFilter(tint);
    }

    /** A pane kind's glyph. */
    public static int kindIcon(@NonNull PaneKind kind) {
        switch (kind) {
            case LINUX_APP: return R.drawable.ic_distro_linux;
            case DISPLAY: return R.drawable.ic_ms_desktop_windows;
            case ASSISTANT: return R.drawable.ic_ms_auto_awesome;
            case SHELL:
            default: return R.drawable.ic_ms_terminal;
        }
    }
}
