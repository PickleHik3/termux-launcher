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

import com.termux.R;
import com.termux.app.surfaces.EditSurfaceLook;

/**
 * The Layout tab's table: tiles in one fixed grid of {@link DockShelf#COLUMNS} columns
 * ({@link DockShelf#flow} wraps them), each a cap with its glyph and its whole name under it (a
 * widget's on at most two lines), under headings that take a row of their own. Views only apply the flow's answer.
 */
@SuppressLint("ViewConstructor")
final class DockShelfFlow extends ViewGroup {

    /** A tile's cap, dp, and the air between a key's words and its cap's edge. */
    static final int CAP_WIDTH_DP = 44;
    static final int CELL_HEIGHT_DP = 33;
    static final int CAP_INSET_DP = 4;
    /** The least height of a tile (a key's has no name under it) and of a section's heading, dp. */
    static final int TOUCH_DP = 48;
    static final int HEADING_DP = 28;
    /** The air between tiles across and between rows, dp. */
    static final int GAP_ACROSS_DP = 8;
    static final int GAP_DOWN_DP = 14;
    /** The footprint's corner radius (9 px) and its glyph (17 px), dp. */
    static final int FOOT_RADIUS_DP = 10;
    static final int GLYPH_DP = 19;
    /** The name's text, and a heading's among search results, sp. */
    static final int NAME_SP = 11;
    static final int HEADING_SP = 13;
    static final int NO_MATCHES_SP = 14;
    static final int NO_MATCHES_AIR_DP = 24;
    /** What cannot go in again, or not on this phone: drawn at this alpha, neither adds nor carries. */
    static final float STANDS_ALPHA = 0.3f;

    @NonNull private int[] mSpans = new int[0];
    @NonNull private boolean[] mGrows = new boolean[0];
    @NonNull private int[] mColumns = new int[0];
    @NonNull private int[] mRows = new int[0];
    @NonNull private int[] mLefts = new int[0];
    @NonNull private int[] mTops = new int[0];
    /** Told after a layout that gave a widget another width: its picture is drawn again at it. */
    @Nullable private Runnable mOnWidths;
    private boolean mWidthsTold;

    DockShelfFlow(@NonNull Context context) {
        super(context);
    }

    void setOnWidths(@Nullable Runnable told) {
        mOnWidths = told;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = Math.max(0, MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight());
        int count = getChildCount();
        if (mSpans.length < count) {
            mSpans = new int[count];
            mGrows = new boolean[count];
            mColumns = new int[count];
            mRows = new int[count];
            mLefts = new int[count];
            mTops = new int[count];
        }
        float density = getResources().getDisplayMetrics().density;
        for (int i = 0; i < count; i++) {
            View child = getChildAt(i);
            WidgetTile widget = child instanceof WidgetTile ? (WidgetTile) child : null;
            mSpans[i] = widget != null ? widget.span
                : child.getLayoutParams().width == LayoutParams.MATCH_PARENT ? 0 : DockShelf.BUTTON_SPAN;
            mGrows[i] = widget != null && widget.grows;
        }
        int columns = DockShelf.columns(width / density);
        DockShelf.fit(mSpans, mGrows, count, columns, mColumns, mRows);
        int across = Math.round(GAP_ACROSS_DP * density);
        int down = Math.round(GAP_DOWN_DP * density);
        int top = 0;
        for (int from = 0; from < count; ) {
            int to = from;
            // The widgets of a row stand as tall as its tallest, so their edges and their names line up.
            int face = 0;
            for (; to < count && mRows[to] == mRows[from]; to++) {
                View child = getChildAt(to);
                if (child instanceof WidgetTile) face = Math.max(face, ((WidgetTile) child).face.pictureHeight());
            }
            int tallest = 0;
            for (int i = from; i < to; i++) {
                View child = getChildAt(i);
                int span = mSpans[i] <= 0 ? columns : mSpans[i];
                int left = DockShelf.columnStart(width, across, columns, mColumns[i]);
                int right = DockShelf.columnStart(width, across, columns, mColumns[i] + span) - across;
                if (child instanceof WidgetTile) ((WidgetTile) child).face.standAt(left, face);
                child.measure(MeasureSpec.makeMeasureSpec(Math.max(0, right - left), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                mLefts[i] = left;
                mTops[i] = top;
                tallest = Math.max(tallest, child.getMeasuredHeight());
            }
            top += tallest;
            // A heading stands by what it heads.
            if (to < count && tallest > 0) top += mSpans[from] <= 0 ? across / 2 : down;
            from = to;
        }
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), top + getPaddingTop() + getPaddingBottom());
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        boolean asks = false;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            int left = getPaddingLeft() + mLefts[i];
            int top = getPaddingTop() + mTops[i];
            child.layout(left, top, left + child.getMeasuredWidth(), top + child.getMeasuredHeight());
            asks |= child instanceof WidgetTile && ((WidgetTile) child).face.wantsPicture();
        }
        if (!asks || mWidthsTold || mOnWidths == null) return;
        // Drawing one places the Dock's own cells: after this pass and never inside it, yet before the
        // frame is drawn, so a widget is not seen at one width and then at another.
        mWidthsTold = true;
        androidx.core.view.OneShotPreDrawListener.add(this, () -> {
            mWidthsTold = false;
            if (mOnWidths != null) mOnWidths.run();
        });
    }

    /** Ends a row: what follows starts under it. */
    @NonNull
    static View rowEnd(@NonNull Context context) {
        View end = new View(context);
        end.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, 0));
        end.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return end;
    }

    /**
     * A widget as the Dock draws it, on the Dock's own glass, with its name under its middle.
     */
    @SuppressLint("ViewConstructor")
    static final class WidgetTile extends LinearLayout {
        /** The ground's corner, dp: the Dock's own plates'. */
        static final int CORNER_DP = 18;
        static final int LIFT_DP = 8;
        @NonNull final WidgetFace face;
        /** How many columns it takes, and whether it takes what its row has left. */
        final int span;
        final boolean grows;

        WidgetTile(@NonNull Context context, @NonNull android.graphics.Picture picture, int dockInk,
                   @NonNull CharSequence name, int span, boolean grows) {
            super(context);
            this.span = span;
            this.grows = grows;
            setOrientation(VERTICAL);
            float density = context.getResources().getDisplayMetrics().density;
            setMinimumHeight(Math.round(TOUCH_DP * density));
            face = new WidgetFace(context, picture, dockInk);
            addView(face, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            TextView label = new TextView(context);
            label.setText(name);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, NAME_SP);
            label.setTextColor(nameInk(context));
            label.setMaxLines(2);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NORMAL);
            label.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            LayoutParams at = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            at.topMargin = Math.round(5 * density);
            addView(label, at);
            setClickable(true);
            setFocusable(true);
        }
    }

    /** The Dock's own drawing of a widget on its ground. */
    @SuppressLint("ViewConstructor")
    static final class WidgetFace extends View {
        @NonNull private final Paint mGround = new Paint(Paint.ANTI_ALIAS_FLAG);
        @NonNull private final Paint mRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        @NonNull private final RectF mRect = new RectF();
        @NonNull private final android.graphics.Path mClip = new android.graphics.Path();
        @NonNull private android.graphics.Picture mPicture;
        @Nullable private Drawable mGlass;
        private int mLeft;
        private int mTall;
        /** The width the picture was asked at; 0 while it is as wide as the widget is added. */
        private int mAskedAt;

        WidgetFace(@NonNull Context context, @NonNull android.graphics.Picture picture, int dockInk) {
            super(context);
            mPicture = picture;
            // Where the Dock's glass has no wallpaper to show: a step off the sheet, so the widget stands
            // out of it, or the ground its ink was made for where that ink would not read on the step.
            int ink = dockInk | 0xFF000000;
            int raised = EditSurfaceLook.raisedFill(context) | 0xFF000000;
            boolean lightInk = androidx.core.graphics.ColorUtils.calculateLuminance(ink) > 0.4;
            mGround.setColor(androidx.core.graphics.ColorUtils.calculateContrast(ink, raised) >= 4.5 ? raised
                : lightInk ? 0xFF131419 : 0xFFF3F2F9);
            mRim.setColor((dockInk & 0x00FFFFFF) | (EditSurfaceLook.HAIRLINE_ALPHA << 24));
            mRim.setStyle(Paint.Style.STROKE);
            mRim.setStrokeWidth(Math.max(1f, context.getResources().getDisplayMetrics().density));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @NonNull
        android.graphics.Picture picture() {
            return mPicture;
        }

        /** Held above the list: a shadow under its outline. */
        void lift() {
            setElevation(WidgetTile.LIFT_DP * getResources().getDisplayMetrics().density);
            setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), corner());
                }
            });
        }

        private float corner() {
            return Math.min(WidgetTile.CORNER_DP * getResources().getDisplayMetrics().density, getHeight() / 2f);
        }

        int pictureHeight() {
            return mPicture.getHeight();
        }

        /** How far the tile stands from the list's left edge: the wallpaper its glass shows is from there. */
        int leftPx() {
            return mLeft;
        }

        /** The Dock's glass for this tile; null stands it on the sheet's own step. */
        void setGlass(@Nullable Drawable glass) {
            mGlass = glass;
            invalidate();
        }

        /** The flow's answer while it measures: this tile's left edge and its row's height. */
        void standAt(int left, int tall) {
            mLeft = left;
            mTall = tall;
        }

        /** Whether the tile stands at another width than its picture was drawn for. */
        boolean wantsPicture() {
            return getWidth() > 0 && mAskedAt != getWidth();
        }

        void show(@NonNull android.graphics.Picture picture, int askedAt) {
            mAskedAt = askedAt;
            boolean resized = picture.getHeight() != mPicture.getHeight();
            mPicture = picture;
            if (resized) requestLayout();
            invalidate();
        }

        /** The scale the picture is drawn at: its own, less where even its least is wider than the tile. */
        private float scale() {
            return mPicture.getWidth() > getWidth() ? getWidth() / (float) Math.max(1, mPicture.getWidth()) : 1f;
        }

        /** Where the picture stands in the face, in the face's px. */
        void pictureBounds(@NonNull RectF out) {
            float scale = scale();
            float w = mPicture.getWidth() * scale;
            float h = mPicture.getHeight() * scale;
            out.set((getWidth() - w) / 2f, (getHeight() - h) / 2f, (getWidth() + w) / 2f, (getHeight() + h) / 2f);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            setMeasuredDimension(MeasureSpec.getSize(widthSpec), Math.max(mTall, mPicture.getHeight()));
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float corner = corner();
            if (mGlass != null) {
                mClip.rewind();
                mClip.addRoundRect(0, 0, getWidth(), getHeight(), corner, corner, android.graphics.Path.Direction.CW);
                int clipped = canvas.save();
                canvas.clipPath(mClip);
                mGlass.setBounds(0, 0, getWidth(), getHeight());
                mGlass.draw(canvas);
                canvas.restoreToCount(clipped);
            } else {
                float half = mRim.getStrokeWidth() / 2f;
                mRect.set(half, half, getWidth() - half, getHeight() - half);
                canvas.drawRoundRect(mRect, corner, corner, mGround);
                canvas.drawRoundRect(mRect, corner, corner, mRim);
            }
            pictureBounds(mRect);
            int saved = canvas.save();
            canvas.translate(mRect.left, mRect.top);
            float scale = scale();
            canvas.scale(scale, scale);
            canvas.drawPicture(mPicture);
            canvas.restoreToCount(saved);
        }
    }

    /**
     * A button's tile: the cap with its glyph, and its whole name under it.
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
            label.setTextColor(nameInk(context));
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
     * A section's heading among search results, across the table's whole width: its name in the
     * muted ink, so a match is seen to belong to it. Not a control: the chips choose the section.
     */
    @NonNull
    static TextView heading(@NonNull Context context, @NonNull CharSequence words) {
        TextView heading = new TextView(context);
        heading.setText(words);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, HEADING_SP);
        heading.setTextColor(muted(EditSurfaceLook.ink(context)));
        heading.setGravity(android.view.Gravity.BOTTOM);
        float density = context.getResources().getDisplayMetrics().density;
        heading.setMinHeight(Math.round(HEADING_DP * density));
        heading.setPadding(0, 0, 0, Math.round(4 * density));
        heading.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        androidx.core.view.ViewCompat.setAccessibilityHeading(heading, true);
        heading.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return heading;
    }

    /** What stands in the table when a search finds nothing: that it did, and what was looked for. */
    @NonNull
    static TextView noMatches(@NonNull Context context, @NonNull String query) {
        TextView says = new TextView(context);
        says.setText(context.getString(R.string.dock_shelf_no_matches, query));
        says.setTextSize(TypedValue.COMPLEX_UNIT_SP, NO_MATCHES_SP);
        says.setTextColor(muted(EditSurfaceLook.ink(context)));
        says.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        int air = Math.round(NO_MATCHES_AIR_DP * context.getResources().getDisplayMetrics().density);
        says.setPadding(air, air, air, air);
        says.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return says;
    }

    /** A tile's name: quieter than what the tile itself says, so "Battery" never competes with its 100%. */
    private static int nameInk(@NonNull Context context) {
        return androidx.core.graphics.ColorUtils.setAlphaComponent(EditSurfaceLook.ink(context), 0xB3);
    }

    /** The muted ink: the size line, the dots, a heading. */
    static int muted(int ink) {
        return (ink & 0x00FFFFFF) | 0x99000000;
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
