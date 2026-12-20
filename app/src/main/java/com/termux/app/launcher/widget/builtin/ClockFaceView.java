package com.termux.app.launcher.widget.builtin;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.terminal.ClockFaceRenderer;

import java.time.ZonedDateTime;

/**
 * One clock face drawn into its whole box by the shared {@link ClockFaceDrawer}, which the
 * Dock's clock draws through as well. This view only hosts it: the widget hands
 * it the time on the minute (and on the second while Seconds is on and it is seen) and the colours
 * it stands on, and it draws again while a digit change animates.
 */
final class ClockFaceView extends View {
    /** The red of the station clock's seconds hand, on a light card and on a dark one. */
    @ColorInt static final int SECONDS_RED_LIGHT = ClockFaceDrawer.SECONDS_RED_LIGHT;
    @ColorInt static final int SECONDS_RED_DARK = ClockFaceDrawer.SECONDS_RED_DARK;
    /** The numerals face's seconds and period, as a share of its time's size (never under 12 sp). */
    static final float NUMERALS_META_SHARE = ClockFaceDrawer.NUMERALS_META_SHARE;
    /** A kept meta run may cost the digits no more than this share of their size alone. */
    static final float META_KEEP = ClockFaceDrawer.META_KEEP;

    @NonNull private final ClockFaceDrawer drawer;

    ClockFaceView(@NonNull Context context, @NonNull BuiltinWidgetStyle style) {
        super(context);
        drawer = new ClockFaceDrawer(context, style);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** What the face is and how it reads; {@code oneByOne} sets the 1×1's dial and centring. */
    void configure(@NonNull ClockFace face, boolean medium, boolean seconds, boolean is24,
                   boolean oneByOne, boolean lazy, @NonNull ZonedDateTime now) {
        drawer.configure(face, medium, seconds, is24, oneByOne, lazy, now);
        invalidate();
    }

    /** The span the Flip's tiles are planned for; set before {@link #configure}. */
    void setSpan(@NonNull BuiltinWidgetSpan span) { drawer.setSpan(span); }

    /** How far the face may grow to fill its box; set before {@link #configure}. */
    void setFitCeiling(float ceiling) { drawer.setFitCeiling(ceiling); }

    /**
     * How the Flip's tiles stand: on the widget card cut to them, on their own (a gear chip), or
     * Bare; at the widget's scale and the Look's corner. Nothing on any other face.
     */
    void setTileHost(@NonNull ClockTiles.Dress dress, float scale, float lookRadiusPx) {
        drawer.setTileHost(dress, scale, lookRadiusPx);
        invalidate();
    }

    /** Whether the face shows seconds now: the Flip's tiles only at four columns. */
    boolean ticksSeconds() { return drawer.ticksSeconds(); }

    /** The Flip's tiles at this view's size, or null on any other face or before a layout. */
    @Nullable ClockTilesPlan tilePlan() { return drawer.tilePlan(getWidth(), getHeight()); }

    /** The opaque colour the face stands on, as the card measured it: its ink is toned on it. */
    void setGround(@ColorInt int surface) {
        if (drawer.setGround(surface)) invalidate();
    }

    /** The time moved: on the minute, or on the second while Seconds is on. */
    void setTime(@NonNull ZonedDateTime next) {
        drawer.setTime(next, SystemClock.uptimeMillis());
        invalidate();
    }

    /** How tall the face paints at the largest size that fits {@code widthPx}×{@code maxHeightPx}. */
    float heightPxFor(float widthPx, float maxHeightPx) {
        return drawer.heightPxFor(widthPx, maxHeightPx);
    }

    /** A new box: what it keeps of the seconds and the period is decided here, at layout. */
    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        drawer.sizeChanged(w, h);
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (drawer.draw(canvas, getWidth(), getHeight(), SystemClock.uptimeMillis())) {
            postInvalidateOnAnimation();
        }
    }

    // ----- for tests ------------------------------------------------------------------------

    @NonNull ClockFace face() { return drawer.face(); }
    boolean showsSeconds() { return drawer.showsSeconds(); }
    boolean is24Hour() { return drawer.is24Hour(); }

    /** The drawer this view hosts, for the parity test. */
    @VisibleForTesting @NonNull ClockFaceDrawer drawer() { return drawer; }

    /** The dial laid out now at this view's size. */
    @VisibleForTesting @NonNull StationDial.Geometry dialGeometry() {
        return drawer.dialGeometry(getWidth(), getHeight());
    }

    /** The numerals face's time and seconds sizes at this view's size, in px. */
    @VisibleForTesting float[] numeralsSizesPx() {
        return drawer.numeralsSizesPx(getWidth(), getHeight());
    }

    @VisibleForTesting @Nullable ClockFaceRenderer renderer() { return drawer.renderer(); }

    /** The face's main ink, for tests. */
    @VisibleForTesting @ColorInt int inkForTests() { return drawer.ink(); }

    /** The surface the face's ink is toned on, for tests. */
    @VisibleForTesting @ColorInt int groundForTests() { return drawer.ground(); }
}
