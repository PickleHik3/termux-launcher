package com.termux.app.editmode.add;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.surfaces.EditSurfaceLook;

/**
 * The Layout tab's table: tiles in one fixed grid of {@link DockShelf#COLUMNS} columns
 * ({@link DockShelf#flow} wraps them), each a cap with its glyph and its name under it on at most
 * two lines, under headings that take a row of their own. Views only apply the flow's answer.
 */
@SuppressLint("ViewConstructor")
final class DockShelfFlow extends ViewGroup {

    /** A tile's cap, dp, and the air between a key's words and its cap's edge. */
    static final int CAP_WIDTH_DP = 44;
    static final int CELL_HEIGHT_DP = 33;
    static final int CAP_INSET_DP = 4;
    /** The least height of a tile (a key's has no name under it) and of a section's heading, dp. */
    static final int TOUCH_DP = 48;
    static final int HEADING_DP = 36;
    /** The air between tiles across and between rows (the prototype's 12 and 10 px), dp. */
    static final int GAP_ACROSS_DP = 13;
    static final int GAP_DOWN_DP = 11;
    /** The footprint's corner radius (9 px) and its glyph (17 px), dp. */
    static final int FOOT_RADIUS_DP = 10;
    static final int GLYPH_DP = 19;
    /** The name's text, sp. */
    static final int NAME_SP = 11;
    /** A placed-once kind that stands already: drawn at this alpha, neither adds nor carries. */
    static final float STANDS_ALPHA = 0.3f;

    @NonNull private int[] mWidths = new int[0];
    @NonNull private int[] mHeights = new int[0];
    @NonNull private int[] mAt = new int[0];

    DockShelfFlow(@NonNull Context context) {
        super(context);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        int count = getChildCount();
        if (mWidths.length < count) {
            mWidths = new int[count];
            mHeights = new int[count];
            mAt = new int[2 * count];
        }
        float scale = getResources().getDisplayMetrics().density;
        // One fixed grid: every tile is a column wide, whatever it says.
        int unbounded = MeasureSpec.makeMeasureSpec(
            DockShelf.columnWidth(Math.max(0, width), Math.round(GAP_ACROSS_DP * scale)), MeasureSpec.EXACTLY);
        for (int i = 0; i < count; i++) {
            View child = getChildAt(i);
            boolean whole = child.getLayoutParams().width == LayoutParams.MATCH_PARENT;
            child.measure(whole ? MeasureSpec.makeMeasureSpec(Math.max(0, width), MeasureSpec.EXACTLY) : unbounded,
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            mWidths[i] = child.getVisibility() == GONE ? 0 : whole ? -1 : child.getMeasuredWidth();
            mHeights[i] = child.getVisibility() == GONE ? 0 : child.getMeasuredHeight();
        }
        float density = getResources().getDisplayMetrics().density;
        int height = DockShelf.flow(mWidths, mHeights, count, Math.max(0, width),
            Math.round(GAP_ACROSS_DP * density), Math.round(GAP_DOWN_DP * density), mAt);
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), height + getPaddingTop() + getPaddingBottom());
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            int left = getPaddingLeft() + mAt[2 * i];
            int top = getPaddingTop() + mAt[2 * i + 1];
            child.layout(left, top, left + child.getMeasuredWidth(), top + child.getMeasuredHeight());
        }
    }

    /**
     * A tile, one column wide: the cap with its glyph, and the name under it on at most two lines.
     * A key has no glyph: its cap says the key and nothing stands under it. The caller wires its touch.
     */
    @NonNull
    static LinearLayout tile(@NonNull Context context, @Nullable Drawable glyph, @NonNull CharSequence name) {
        LinearLayout tile = new LinearLayout(context);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        float density = context.getResources().getDisplayMetrics().density;
        tile.setMinimumHeight(Math.round(TOUCH_DP * density));
        tile.addView(new Footprint(context, glyph, glyph == null ? name.toString() : null),
            new LinearLayout.LayoutParams(Math.round(CAP_WIDTH_DP * density), Math.round(CELL_HEIGHT_DP * density)));
        if (glyph != null) {
            TextView label = new TextView(context);
            label.setText(name);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, NAME_SP);
            label.setTextColor(EditSurfaceLook.ink(context));
            label.setMaxLines(2);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            // A word wider than the tile (Notifications at a large font) breaks with a hyphen, not at any letter.
            label.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NORMAL);
            label.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            labelParams.topMargin = Math.round(3 * density);
            tile.addView(label, labelParams);
        }
        tile.setClickable(true);
        tile.setFocusable(true);
        return tile;
    }

    /**
     * A section's heading, across the table's whole width: its name, and a chevron that points
     * down while the section is open and right while it is {@code folded}. A tap folds or opens.
     */
    @NonNull
    static TextView heading(@NonNull Context context, @NonNull CharSequence words, boolean folded) {
        TextView heading = new TextView(context);
        heading.setText(words);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, NAME_SP);
        int ink = muted(EditSurfaceLook.ink(context));
        heading.setTextColor(ink);
        heading.setAllCaps(true);
        heading.setGravity(android.view.Gravity.CENTER_VERTICAL);
        float density = context.getResources().getDisplayMetrics().density;
        heading.setMinHeight(Math.round(HEADING_DP * density));
        Drawable chevron = androidx.core.content.ContextCompat.getDrawable(context,
            com.termux.R.drawable.ic_editor_chevron_right);
        if (chevron != null) {
            chevron = chevron.mutate();
            chevron.setTint(ink);
            int size = Math.round(16 * density);
            chevron.setBounds(0, 0, size, size);
            if (!folded) chevron = new Turned(chevron, size);
            heading.setCompoundDrawablesRelative(null, null, chevron, null);
        }
        heading.setClickable(true);
        heading.setFocusable(true);
        heading.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return heading;
    }

    /** The muted ink: the size line, the dots, a heading. */
    static int muted(int ink) {
        return (ink & 0x00FFFFFF) | 0x99000000;
    }

    /** A chevron turned a quarter to point down: an open section's. */
    private static final class Turned extends android.graphics.drawable.DrawableWrapper {
        Turned(@NonNull Drawable drawable, int size) {
            super(drawable);
            setBounds(0, 0, size, size);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            int saved = canvas.save();
            canvas.rotate(90f, getBounds().exactCenterX(), getBounds().exactCenterY());
            super.draw(canvas);
            canvas.restoreToCount(saved);
        }
    }

    /** A tile's cap: a rounded ground with the glyph in the middle, or a key's own words. */
    @SuppressLint("ViewConstructor")
    static final class Footprint extends View {
        @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        @NonNull private final Paint mRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        @NonNull private final RectF mRect = new RectF();
        @Nullable private final Drawable mGlyph;
        @Nullable private final String mCap;
        @NonNull private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);

        Footprint(@NonNull Context context, @Nullable Drawable glyph, @Nullable String cap) {
            super(context);
            int ink = EditSurfaceLook.ink(context);
            float density = context.getResources().getDisplayMetrics().density;
            mFill.setColor((ink & 0x00FFFFFF) | (EditSurfaceLook.TRACK_ALPHA << 24));
            mRim.setColor((ink & 0x00FFFFFF) | (EditSurfaceLook.HAIRLINE_ALPHA << 24));
            mRim.setStyle(Paint.Style.STROKE);
            mRim.setStrokeWidth(Math.max(1f, density));
            mText.setColor(ink);
            mText.setTextAlign(Paint.Align.CENTER);
            mText.setTypeface(Typeface.MONOSPACE);
            mGlyph = glyph == null ? null : glyph.mutate();
            mCap = cap;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float density = getResources().getDisplayMetrics().density;
            float radius = FOOT_RADIUS_DP * density;
            float half = mRim.getStrokeWidth() / 2f;
            mRect.set(half, half, getWidth() - half, getHeight() - half);
            canvas.drawRoundRect(mRect, radius, radius, mFill);
            canvas.drawRoundRect(mRect, radius, radius, mRim);
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            if (mGlyph != null) {
                int size = Math.round(GLYPH_DP * density);
                int left = Math.round(cx - size / 2f);
                int top = Math.round(cy - size / 2f);
                mGlyph.setBounds(left, top, left + size, top + size);
                mGlyph.draw(canvas);
            } else if (mCap != null) {
                // A long key name shrinks to stay inside its cap.
                float size = NAME_SP * getResources().getDisplayMetrics().scaledDensity;
                mText.setTextSize(size);
                float room = getWidth() - 2 * CAP_INSET_DP * density;
                float wide = mText.measureText(mCap);
                if (wide > room && wide > 0f) mText.setTextSize(size * room / wide);
                canvas.drawText(mCap, cx, cy - (mText.descent() + mText.ascent()) / 2f, mText);
            }
        }
    }
}
