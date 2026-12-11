package com.termux.app.editmode;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;

/**
 * One of the edit bar's three actions (#483): a glyph in a 40 dp circle, named for TalkBack, with
 * an optional count badge on its corner. The look is carried by state: {@link #dim} (disabled),
 * {@link #ring} (an empty ring) or {@link #fill} (accent filled); the glyph is the action.
 */
final class EditGlyphButton extends FrameLayout {

    /** The circle's diameter and the touch gap around it, in dp. */
    static final int CIRCLE_DP = 40;
    static final int GAP_DP = 4;
    private static final int BADGE_FILL = 0xFFFFD972;
    private static final int BADGE_INK = 0xFF3A2A00;

    private final float mDensity;
    @NonNull private final ImageView mGlyph;
    @NonNull private final TextView mBadge;
    @NonNull private final GradientDrawable mDisc = new GradientDrawable();
    private int mInk;
    private int mAccent;
    private int mOnAccent;
    private int mFace;
    @DrawableRes private int mGlyphRes;
    /** The colour the disc is filled with now (0: none, a ring), for tests. */
    private int mShownFill;

    EditGlyphButton(@NonNull Context context, @DrawableRes int glyph, int ink, int accent, int onAccent) {
        super(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        mInk = ink;
        mAccent = accent;
        mOnAccent = onAccent;
        mFace = (ink & 0x00FFFFFF) | (0x24 << 24);
        int gap = px(GAP_DP);
        setClipChildren(false);
        setClipToPadding(false);
        setPadding(gap, gap, gap, gap);
        mGlyph = new ImageView(context);
        mGlyph.setImageResource(glyph);
        mGlyphRes = glyph;
        mGlyph.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int pad = px(8);
        mGlyph.setPadding(pad, pad, pad, pad);
        mDisc.setShape(GradientDrawable.OVAL);
        mGlyph.setBackground(new RippleDrawable(ColorStateList.valueOf((ink & 0x00FFFFFF) | (0x33 << 24)),
            mDisc, null));
        addView(mGlyph, new LayoutParams(px(CIRCLE_DP), px(CIRCLE_DP)));
        mBadge = new TextView(context);
        mBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        mBadge.setTypeface(mBadge.getTypeface(), android.graphics.Typeface.BOLD);
        mBadge.setTextColor(BADGE_INK);
        mBadge.setGravity(Gravity.CENTER);
        mBadge.setMinWidth(px(18));
        mBadge.setMinHeight(px(18));
        mBadge.setPadding(px(4), 0, px(4), 0);
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(px(9));
        pill.setColor(BADGE_FILL);
        mBadge.setBackground(pill);
        mBadge.setVisibility(GONE);
        mBadge.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams badge = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
            Gravity.TOP | Gravity.END);
        addView(mBadge, badge);
        setClickable(true);
        ring(false);
    }

    private int px(int dp) {
        return Math.round(dp * mDensity);
    }

    /** The share of the button's side a rounded square's corner takes (the preview buttons'). */
    static final float SQUARE_CORNER_SHARE = 11f / 34f;

    /** A rounded square instead of a circle: the preview buttons beside the miniature. */
    /** Shows {@code glyph}, for a button whose glyph says its state; the same glyph again changes nothing. */
    void glyph(@DrawableRes int glyph) {
        if (glyph == mGlyphRes) return;
        mGlyphRes = glyph;
        mGlyph.setImageResource(glyph);
    }

    /** The glyph shown now, for tests. */
    @DrawableRes
    int glyphRes() {
        return mGlyphRes;
    }

    void square() {
        mDisc.setShape(GradientDrawable.RECTANGLE);
        mDisc.setCornerRadius(px(CIRCLE_DP) * SQUARE_CORNER_SHARE);
    }

    /** The disc's fill now: 0 for a ring, the accent when filled, the ink's faint fill at rest. */
    int shownFill() {
        return mShownFill;
    }

    /** The accent this button fills with. */
    int accentColor() {
        return mAccent;
    }

    /** The ink's faint fill the plain look wears. */
    int faceColor() {
        return mFace;
    }

    /** Whether the face is the rounded square, not the circle. */
    boolean isSquare() {
        return mDisc.getShape() == GradientDrawable.RECTANGLE;
    }

    /**
     * Re-dresses the face: its colours and, {@code square} or not, its shape. The state it shows
     * (dim, ring, fill) is the caller's to set again.
     */
    void dress(int ink, int accent, int onAccent, boolean square) {
        mInk = ink;
        mAccent = accent;
        mOnAccent = onAccent;
        mFace = (ink & 0x00FFFFFF) | (0x24 << 24);
        if (square) {
            square();
        } else {
            mDisc.setShape(GradientDrawable.OVAL);
        }
    }

    /** The plain look: the ink's faint fill; {@code enabled} false dims it. */
    void dim(boolean enabled) {
        mDisc.setColor(mFace);
        mShownFill = mFace;
        mDisc.setStroke(0, 0);
        mGlyph.setColorFilter(mInk);
        setEnabled(enabled);
        setAlpha(enabled ? 1f : 0.38f);
    }

    /** An empty ring: nothing to do yet. */
    void ring(boolean unused) {
        mDisc.setColor(0);
        mShownFill = 0;
        mDisc.setStroke(px(2), (mInk & 0x00FFFFFF) | (0x99 << 24));
        mGlyph.setColorFilter(mInk);
        setEnabled(true);
        setAlpha(1f);
    }

    /** The accent filled circle: there is something to keep. */
    void fill() {
        mDisc.setColor(mAccent);
        mShownFill = mAccent;
        mDisc.setStroke(0, 0);
        mGlyph.setColorFilter(mOnAccent);
        setEnabled(true);
        setAlpha(1f);
    }

    /** The badge's count; 0 or less hides it. */
    void badge(int count) {
        String text = count > 0 ? String.valueOf(count) : "";
        if (count > 0) {
            if (!text.contentEquals(mBadge.getText())) mBadge.setText(text);
            if (mBadge.getVisibility() != VISIBLE) mBadge.setVisibility(VISIBLE);
        } else if (mBadge.getVisibility() != GONE) {
            mBadge.setVisibility(GONE);
        }
    }

    /** The badge's text, "" while hidden. */
    @NonNull
    CharSequence badgeText() {
        return mBadge.getVisibility() == VISIBLE ? mBadge.getText() : "";
    }

    /** Sets what TalkBack says, and the tooltip. */
    void say(@NonNull CharSequence label) {
        if (!label.toString().contentEquals(String.valueOf(getContentDescription()))) {
            setContentDescription(label);
            androidx.appcompat.widget.TooltipCompat.setTooltipText(this, label);
        }
    }
}
