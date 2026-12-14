package com.termux.app.launcher.popup;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;

/**
 * The App menu's window content: the groups in a scroll view, the shadow room around them, and the
 * arrow drawn on the edge facing the icon in the shade of the group it grows out of.
 *
 * <p>The arrow's path is set once per placement; drawing it allocates nothing.
 */
@SuppressLint("ViewConstructor")
public final class AppMenuCardView extends FrameLayout {

    @NonNull private final LinearLayout groups;
    @NonNull private final ScrollView scroller;
    private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    /** Under Trmx, the glass slab the groups stand on; null for the plain card. */
    @androidx.annotation.Nullable private View glass;

    /**
     * How much of a row's shade stays over the glass slab under Trmx, 0..255: enough to tell the
     * groups apart, little enough that the glass reads through.
     */
    static final int ROW_SHADE_ON_GLASS_ALPHA = 72;

    public AppMenuCardView(@NonNull Context context, @NonNull LinearLayout groups) {
        super(context);
        this.groups = groups;
        scroller = new ScrollView(context);
        scroller.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.addView(groups, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(scroller, new LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setClipChildren(false);
        setClipToPadding(false);
        setWillNotDraw(false);
    }

    @NonNull
    public LinearLayout groups() {
        return groups;
    }

    /**
     * Under Trmx the card stands on {@code slab}, one glass slab behind its groups
     * ({@link PopupGlass}): the rows' shades go faint over it and cast no shadow, and no arrow is
     * drawn (the slab is the surface). Once, before the card is placed.
     */
    public void wearGlass(@NonNull View slab) {
        if (glass != null) return;
        glass = slab;
        addView(slab, 0, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        fadeRows(groups, AppMenuGeometry.JOIN_RADIUS_DP * getResources().getDisplayMetrics().density + 1f);
    }

    /** Whether the card wears the glass slab. */
    public boolean wearsGlass() {
        return glass != null;
    }

    private static void fadeRows(@NonNull ViewGroup parent, float joinPx) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child.getBackground() instanceof AppMenuRowDrawable) {
                child.getBackground().setAlpha(ROW_SHADE_ON_GLASS_ALPHA);
                ((AppMenuRowDrawable) child.getBackground()).squareJoins(joinPx);
                child.setElevation(0f);
            }
            if (child instanceof ViewGroup) fadeRows((ViewGroup) child, joinPx);
        }
    }

    /** Stands the slab on the groups' box: inside the shadow room and clear of the arrow's room. */
    private void fitGlass(int left, int top, int right, int bottom) {
        View slab = glass;
        if (slab == null) return;
        LayoutParams params = (LayoutParams) slab.getLayoutParams();
        if (params.leftMargin == left && params.topMargin == top && params.rightMargin == right
            && params.bottomMargin == bottom) return;
        params.setMargins(left, top, right, bottom);
        slab.setLayoutParams(params);
    }

    /**
     * Lays the card out for {@code placement}: the scroll view inset by the shadow room and the
     * arrow, and the arrow pointing out of the edge that faces the icon.
     *
     * @param arrowShade the shade of the group the arrow grows out of
     */
    public void applyPlacement(@NonNull AppMenuGeometry.Placement placement, int shadowRoom,
                               int arrowWidth, int arrowHeight, int arrowShade) {
        int top = shadowRoom + (placement.arrowOnTop ? arrowHeight : 0);
        int bottom = shadowRoom + (placement.arrowOnTop ? 0 : arrowHeight);
        // The rows' shadows fall in the scroll view's padding; only a scrolling card clips to it,
        // so rows never slide under the arrow.
        scroller.setPadding(shadowRoom, top, shadowRoom, bottom);
        scroller.setClipToPadding(placement.scrolls);
        scroller.setVerticalFadingEdgeEnabled(placement.scrolls);
        scroller.setFadingEdgeLength(placement.scrolls ? shadowRoom * 4 : 0);
        fitGlass(shadowRoom, top, shadowRoom, bottom);
        if (glass != null) {
            arrow.reset();
            invalidate();
            return;
        }

        arrowPaint.setColor(arrowShade);
        float half = arrowWidth / 2f;
        float cx = placement.arrowCenterX;
        // One pixel into the group so no seam shows between the arrow and the row it belongs to.
        arrow.reset();
        if (placement.arrowOnTop) {
            float base = top + 1f;
            arrow.moveTo(cx - half, base);
            arrow.lineTo(cx, shadowRoom);
            arrow.lineTo(cx + half, base);
        } else {
            float base = placement.windowHeight - bottom - 1f;
            arrow.moveTo(cx - half, base);
            arrow.lineTo(cx, placement.windowHeight - shadowRoom);
            arrow.lineTo(cx + half, base);
        }
        arrow.close();
        invalidate();
    }

    /** Lays the card out as a side menu: shadow room all round, no arrow. */
    public void applySide(int shadowRoom, boolean scrolls) {
        scroller.setPadding(shadowRoom, shadowRoom, shadowRoom, shadowRoom);
        scroller.setClipToPadding(scrolls);
        scroller.setVerticalFadingEdgeEnabled(scrolls);
        scroller.setFadingEdgeLength(scrolls ? shadowRoom * 4 : 0);
        fitGlass(shadowRoom, shadowRoom, shadowRoom, shadowRoom);
        arrow.reset();
        invalidate();
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        canvas.drawPath(arrow, arrowPaint);
    }
}
