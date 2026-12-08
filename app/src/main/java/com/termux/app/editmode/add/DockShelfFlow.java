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
 * Arrange's shelf as prototype 4 draws it ({@code .shelf}, {@code .shelftile}): tiles that flow in
 * rows and wrap ({@link DockShelf#flow}), each the kind drawn at its default size on a dotted
 * rounded ground with its glyph in the middle, its name under it, then its size range in the
 * monospace face. Views only apply the flow's answer.
 */
@SuppressLint("ViewConstructor")
final class DockShelfFlow extends ViewGroup {

    /** One cell of a footprint (prototype 4's 26 x 30 px), dp. */
    static final int CELL_WIDTH_DP = 29;
    static final int CELL_HEIGHT_DP = 33;
    /** The air between tiles across and between rows (the prototype's 12 and 10 px), dp. */
    static final int GAP_ACROSS_DP = 13;
    static final int GAP_DOWN_DP = 11;
    /** The footprint's corner radius (9 px) and its glyph (17 px), dp. */
    static final int FOOT_RADIUS_DP = 10;
    static final int GLYPH_DP = 19;
    /** The name's and the size line's text (9 and 8 px), sp. */
    static final int NAME_SP = 11;
    static final int SIZE_SP = 10;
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
        int unbounded = MeasureSpec.makeMeasureSpec(Math.max(0, width), MeasureSpec.AT_MOST);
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

    /** A tile: the footprint, the name and the size line, in a column; the caller wires its touch. */
    @NonNull
    static LinearLayout tile(@NonNull Context context, @Nullable Drawable glyph, @NonNull CharSequence name,
                             @Nullable CharSequence size, int columns, int rows) {
        LinearLayout tile = new LinearLayout(context);
        tile.setOrientation(LinearLayout.VERTICAL);
        float density = context.getResources().getDisplayMetrics().density;
        int gap = Math.round(3 * density);
        tile.addView(new Footprint(context, glyph, columns, rows), new LinearLayout.LayoutParams(
            Math.round(columns * CELL_WIDTH_DP * density), Math.round(rows * CELL_HEIGHT_DP * density)));
        int ink = EditSurfaceLook.ink(context);
        TextView label = new TextView(context);
        label.setText(name);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, NAME_SP);
        label.setTextColor(ink);
        label.setSingleLine(true);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = gap;
        tile.addView(label, labelParams);
        if (size != null) {
            TextView words = new TextView(context);
            words.setText(size);
            words.setTextSize(TypedValue.COMPLEX_UNIT_SP, SIZE_SP);
            words.setTypeface(Typeface.MONOSPACE);
            words.setTextColor(muted(ink));
            words.setSingleLine(true);
            tile.addView(words, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        }
        tile.setClickable(true);
        tile.setFocusable(true);
        return tile;
    }

    /** A heading inside the shelf (a group of Extra keys), across its whole width. */
    @NonNull
    static TextView heading(@NonNull Context context, @NonNull CharSequence words) {
        TextView heading = new TextView(context);
        heading.setText(words);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, NAME_SP);
        heading.setTextColor(muted(EditSurfaceLook.ink(context)));
        heading.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return heading;
    }

    /** The muted ink: the size line, the dots, a heading. */
    static int muted(int ink) {
        return (ink & 0x00FFFFFF) | 0x99000000;
    }

    /** The kind at its default size: a rounded ground with a dot in each cell and the glyph in the middle. */
    @SuppressLint("ViewConstructor")
    static final class Footprint extends View {
        @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        @NonNull private final Paint mRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        @NonNull private final Paint mDot = new Paint(Paint.ANTI_ALIAS_FLAG);
        @NonNull private final RectF mRect = new RectF();
        @Nullable private final Drawable mGlyph;
        private final int mColumns;
        private final int mRows;

        Footprint(@NonNull Context context, @Nullable Drawable glyph, int columns, int rows) {
            super(context);
            int ink = EditSurfaceLook.ink(context);
            float density = context.getResources().getDisplayMetrics().density;
            mFill.setColor((ink & 0x00FFFFFF) | (EditSurfaceLook.TRACK_ALPHA << 24));
            mRim.setColor((ink & 0x00FFFFFF) | (EditSurfaceLook.HAIRLINE_ALPHA << 24));
            mRim.setStyle(Paint.Style.STROKE);
            mRim.setStrokeWidth(Math.max(1f, density));
            mDot.setColor(muted(ink));
            mGlyph = glyph == null ? null : glyph.mutate();
            mColumns = Math.max(1, columns);
            mRows = Math.max(1, rows);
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
            float cellW = getWidth() / (float) mColumns;
            float cellH = getHeight() / (float) mRows;
            float glyph = GLYPH_DP * density;
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float dot = Math.max(1f, density);
            for (int r = 0; r < mRows; r++) {
                for (int c = 0; c < mColumns; c++) {
                    float x = (c + 0.5f) * cellW;
                    float y = (r + 0.5f) * cellH;
                    // No dot under the glyph.
                    if (mGlyph != null && Math.abs(x - cx) < glyph / 2f && Math.abs(y - cy) < glyph / 2f) continue;
                    canvas.drawCircle(x, y, dot, mDot);
                }
            }
            if (mGlyph != null) {
                int size = Math.round(glyph);
                int left = Math.round(cx - size / 2f);
                int top = Math.round(cy - size / 2f);
                mGlyph.setBounds(left, top, left + size, top + size);
                mGlyph.draw(canvas);
            }
        }
    }
}
