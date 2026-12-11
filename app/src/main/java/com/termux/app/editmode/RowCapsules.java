package com.termux.app.editmode;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.google.android.material.color.MaterialColors;
import com.termux.R;

import java.util.ArrayList;
import java.util.List;

/**
 * One tab's rows on an edit card, each row its own rounded capsule with a small gap between them:
 * the corners large at a run's two ends and small where two capsules meet, as the grouped lists
 * of Android's Settings and of this app's Settings pages have them, in their fill
 * ({@code colorSurfaceContainerHigh}). The group's background; it draws the capsules under the rows
 * from where the rows stand, so a row coming or going takes its capsule with it.
 *
 * <p>A row is a child of the group, or of a plain vertical {@link LinearLayout} in it (a run of
 * rows kept together: Custom look's sliders, the keyboard's Floating rows), unless that layout is
 * marked {@link #single} (one row of several lines). A child marked {@link #header} is a heading
 * between runs and wears none. The air between two rows is a divider that draws nothing, given to
 * the group and to each run in it.
 */
public final class RowCapsules extends Drawable {

    /** A run's outer corners and the small ones where two capsules meet, dp. */
    static final float OUTER_RADIUS_DP = 20f;
    static final float INNER_RADIUS_DP = 5f;
    /** The air between two rows, dp; a capsule fills all of it but {@link #GAP_DP}. */
    static final int ROW_AIR_DP = 12;
    static final float GAP_DP = 3f;
    /** The rows' content inset from a capsule's sides, dp. */
    static final int SIDE_DP = 16;
    /** The air between two tabs' groups and above the first, dp. */
    static final int GROUP_AIR_DP = 6;

    @NonNull private final LinearLayout mGroup;
    private final float mOuter;
    private final float mInner;
    private final float mGap;
    /** How far a capsule reaches past its row, above and below: half the air less half the gap. */
    private final float mReach;
    @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Path mPath = new Path();
    @NonNull private final RectF mRect = new RectF();
    @NonNull private final float[] mRadii = new float[8];
    /** Each row's {top, bottom, header?1:0} in the group, filled at each draw; kept so a draw makes none. */
    @NonNull private final List<float[]> mRows = new ArrayList<>();
    @NonNull private final List<float[]> mSpare = new ArrayList<>();

    private RowCapsules(@NonNull LinearLayout group) {
        mGroup = group;
        float density = group.getResources().getDisplayMetrics().density;
        mOuter = OUTER_RADIUS_DP * density;
        mInner = INNER_RADIUS_DP * density;
        mGap = GAP_DP * density;
        mReach = (ROW_AIR_DP - GAP_DP) / 2f * density;
        mFill.setColor(fill(group.getContext()));
    }

    /** The capsules' fill: the Settings pages' group fill, from the theme. */
    @ColorInt
    public static int fill(@NonNull Context context) {
        return MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorSurfaceContainerHigh, 0xFF2B2B2B);
    }

    /**
     * Dresses {@code group}, one tab's rows, as capsules: its background, its side and end padding,
     * the air between its rows (and between the rows of each run in it, also one added later), and
     * the redraw that follows its rows as they move.
     */
    public static void dress(@NonNull LinearLayout group) {
        float density = group.getResources().getDisplayMetrics().density;
        RowCapsules capsules = new RowCapsules(group);
        group.setTag(R.id.edit_row_capsules, capsules);
        group.setBackground(capsules);
        int side = Math.round(SIDE_DP * density);
        int end = Math.round(capsules.mReach);
        group.setPadding(side, end, side, end);
        divide(group);
        group.setWillNotDraw(false);
        // A row that moves inside a run leaves the group's own frame as it was: the capsules follow
        // at the next draw after any layout (an invalidate, never a layout).
        ViewTreeObserver.OnGlobalLayoutListener follow = group::invalidate;
        group.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View view) {
                view.getViewTreeObserver().addOnGlobalLayoutListener(follow);
            }

            @Override public void onViewDetachedFromWindow(@NonNull View view) {
                view.getViewTreeObserver().removeOnGlobalLayoutListener(follow);
            }
        });
        if (group.isAttachedToWindow()) group.getViewTreeObserver().addOnGlobalLayoutListener(follow);
    }

    /** Whether {@code view} wears capsules. */
    public static boolean dressed(@NonNull View view) {
        return view.getBackground() instanceof RowCapsules;
    }

    /** Marks {@code view} as a heading between runs of rows: it wears no capsule. */
    public static void header(@NonNull View view) {
        view.setTag(R.id.edit_row_header, Boolean.TRUE);
    }

    /** Marks {@code group}, a vertical layout of several lines, as one row: one capsule round all of it. */
    public static void single(@NonNull View group) {
        group.setTag(R.id.edit_row_single, Boolean.TRUE);
    }

    /** Whether {@code view} is a run of rows: a plain vertical layout not marked {@link #single}. */
    static boolean isRun(@NonNull View view) {
        return view.getClass() == LinearLayout.class
            && ((LinearLayout) view).getOrientation() == LinearLayout.VERTICAL
            && !Boolean.TRUE.equals(view.getTag(R.id.edit_row_single));
    }

    /** Gives {@code layout} the air between its rows, and each run in it as it is added. */
    private static void divide(@NonNull LinearLayout layout) {
        float density = layout.getResources().getDisplayMetrics().density;
        layout.setDividerDrawable(new Air(Math.round(ROW_AIR_DP * density)));
        layout.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        for (int i = 0; i < layout.getChildCount(); i++) {
            View child = layout.getChildAt(i);
            if (isRun(child)) divide((LinearLayout) child);
        }
        layout.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override public void onChildViewAdded(View parent, View child) {
                if (isRun(child)) divide((LinearLayout) child);
            }

            @Override public void onChildViewRemoved(View parent, View child) { }
        });
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        collectRows();
        int count = mRows.size();
        float width = mGroup.getWidth();
        for (int i = 0; i < count; i++) {
            float[] row = mRows.get(i);
            if (row[2] != 0f) continue;
            boolean opens = i == 0 || mRows.get(i - 1)[2] != 0f;
            boolean closes = i + 1 == count || mRows.get(i + 1)[2] != 0f;
            float top = row[0] - mReach;
            float bottom = row[1] + mReach;
            if (bottom <= top) continue;
            float topRadius = opens ? mOuter : mInner;
            float bottomRadius = closes ? mOuter : mInner;
            mRadii[0] = mRadii[1] = mRadii[2] = mRadii[3] = topRadius;
            mRadii[4] = mRadii[5] = mRadii[6] = mRadii[7] = bottomRadius;
            mRect.set(0f, top, width, bottom);
            mPath.reset();
            mPath.addRoundRect(mRect, mRadii, Path.Direction.CW);
            canvas.drawPath(mPath, mFill);
        }
    }

    /** The visible rows' tops and bottoms in the group, and whether each is a heading, in order. */
    private void collectRows() {
        mSpare.addAll(mRows);
        mRows.clear();
        collect(mGroup, 0f);
    }

    private void collect(@NonNull ViewGroup layout, float offsetY) {
        for (int i = 0; i < layout.getChildCount(); i++) {
            View child = layout.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE || child.getHeight() == 0) continue;
            float top = offsetY + child.getTop() + child.getTranslationY();
            if (isRun(child)) {
                collect((ViewGroup) child, top);
                continue;
            }
            float[] row = mSpare.isEmpty() ? new float[3] : mSpare.remove(mSpare.size() - 1);
            row[0] = top;
            row[1] = top + child.getHeight();
            row[2] = Boolean.TRUE.equals(child.getTag(R.id.edit_row_header)) ? 1f : 0f;
            mRows.add(row);
        }
    }

    /** The rows as they stand, each {top, bottom, header?1:0} in the group, for a test. */
    @VisibleForTesting
    @NonNull
    List<float[]> rows() {
        collectRows();
        return new ArrayList<>(mRows);
    }

    @Override public void setAlpha(int alpha) {
        mFill.setAlpha(alpha);
    }

    @Override public void setColorFilter(@Nullable ColorFilter filter) {
        mFill.setColorFilter(filter);
    }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    /** The air between two rows: a divider that draws nothing. */
    private static final class Air extends ColorDrawable {
        private final int mHeight;

        Air(int height) {
            super(0);
            mHeight = height;
        }

        @Override public int getIntrinsicHeight() {
            return mHeight;
        }

        @Override public int getIntrinsicWidth() {
            return 1;
        }
    }
}
