package com.termux.app.launcher.paging;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.GlassInk;
import com.termux.app.chrome.OnGlass;
import com.termux.app.chrome.PageMarkInk;
import com.termux.app.place.EdgeStackView;

/**
 * The page indicator a pinned-apps row carries off the dock: a short strip of capsules that rides with
 * the row, lying down under it on the top edge and standing beside it on a rail.
 *
 * <p>On the dock itself the ticks are drawn by {@code LauncherAzGestureFxView}, which paints them
 * over the dock's glass while a gesture owns the row. Off the dock there is no such layer — which
 * is why a top row paged by swipe and showed nothing at all — so the strip is a band of the row's
 * own host instead, and it is drawn whenever there is more than one page rather than only under a
 * finger: a rail's pages are otherwise invisible.
 *
 * <p>The shape and the sizes are {@link PageTickStrip}'s, so the indicator is the same object on
 * every edge; only the axis changes, and it is taken from the strip's own proportions.
 */
public class PageTickStripView extends View implements EdgeStackView.Air {

    @NonNull private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF tick = new RectF();
    private int pageCount = 1;
    private float pagePosition;
    private boolean verticalForm;
    private int accentColor = 0xFFFFFFFF;
    /**
     * What the ticks stand on, as the chrome measured it under the dock, or
     * {@link Color#TRANSPARENT} before the wallpaper has been sampled. The strip is not a band of {@code GlassBackdropCache}'s own.
     */
    private int glassBackdrop = Color.TRANSPARENT;
    /** The ink the chrome settled on for that band; the ticks take their side from it. */
    private int glassInkColor = Color.TRANSPARENT;
    private int activeInk;
    private int restingInk;
    private boolean dimmed;

    public PageTickStripView(@NonNull Context context) {
        this(context, null);
    }

    public PageTickStripView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        tickPaint.setStyle(Paint.Style.FILL);
    }

    public boolean isVerticalForm() {
        return verticalForm;
    }

    public int getAccentColor() {
        return accentColor;
    }

    /** See {@link #setGlassInk}. */
    public int glassBackdrop() {
        return glassBackdrop;
    }

    /** The colour one capsule is drawn in at this fractional page position, alpha included. */
    public int tickColorAt(int page) {
        float proximity = PageTickStrip.proximity(page, pagePosition);
        if (Color.alpha(glassBackdrop) == 0) {
            // Nothing measured yet: the chrome's ink (white before it has one) at rest, the
            // accent at the page being shown.
            int neutral = Color.alpha(glassInkColor) == 0 ? 0xFFFFFFFF : glassInkColor;
            int rest = (neutral & 0x00FFFFFF)
                | (Math.round(255f * PageTickStrip.INACTIVE_ALPHA) << 24);
            return blend(rest, accentColor | 0xFF000000, proximity);
        }
        return blend(restingInk, activeInk, proximity);
    }

    public boolean isDimmed() {
        return dimmed;
    }

    private static int blend(int from, int to, float amount) {
        float t = Math.max(0f, Math.min(1f, amount));
        return Color.argb(
            Math.round(Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t),
            Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * t),
            Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * t),
            Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t));
    }

    public int getPageCount() {
        return pageCount;
    }

    public float getPagePosition() {
        return pagePosition;
    }

    /**
     * The ticks are the only thing the strip draws, so this is their thickness across the band —
     * and nothing at all while there is one page and no strip to draw. The hairline that splits
     * the gap the strip stands in keeps clear of it.
     */
    @Override
    public int airMarkThicknessPx() {
        if (pageCount <= 1) return 0;
        return Math.round(PageTickStrip.THICKNESS_DP
            * getResources().getDisplayMetrics().density);
    }

    private int airBelowPx;

    /**
     * The empty air at the band's foot, under the ticks: they are centred in the band less it.
     *
     * @return whether it moved
     */
    public boolean setAirBelowPx(int px) {
        int wanted = Math.max(0, px);
        if (airBelowPx == wanted) return false;
        airBelowPx = wanted;
        invalidate();
        return true;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (pageCount <= 1 || getWidth() <= 0 || getHeight() <= 0) return;
        float density = getResources().getDisplayMetrics().density;
        float stripLengthPx = verticalForm ? getHeight() : getWidth();
        float[] lengths = PageTickStrip.lengthsPx(pageCount, pagePosition, density);
        float gap = PageTickStrip.gapPx(lengths, stripLengthPx, density);
        float[] centers = PageTickStrip.centersPx(lengths, gap, stripLengthPx);
        float thickness = PageTickStrip.THICKNESS_DP * density;
        float radius = PageTickStrip.CORNER_RADIUS_DP * density;
        float across = (verticalForm ? getWidth() : getHeight() - airBelowPx) * 0.5f;
        for (int page = 0; page < centers.length; page++) {
            int color = tickColorAt(page);
            if (dimmed) {
                float factor = PageTickStrip.dimFactor(PageTickStrip.proximity(page, pagePosition));
                color = (color & 0x00FFFFFF)
                    | (Math.round(Color.alpha(color) * factor) << 24);
            }
            tickPaint.setColor(color);
            float half = lengths[page] * 0.5f;
            if (verticalForm) {
                tick.set(across - radius, centers[page] - half, across + radius, centers[page] + half);
            } else {
                tick.set(centers[page] - half, across - radius, centers[page] + half, across + radius);
            }
            canvas.drawRoundRect(tick, radius, radius, tickPaint);
        }
    }

}
