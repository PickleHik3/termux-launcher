package com.termux.app.chrome;

import android.graphics.Rect;

import androidx.annotation.NonNull;

import java.util.EnumMap;

/**
 * The chrome's "what is already painted where" bookkeeping: whether the keyboard's crop of the
 * blurred wallpaper went stale, and the rect and blur radius each wallpaper frost was last cut for,
 * so a re-render neither cuts one again for nothing nor keeps showing the wrong region.
 *
 * <p>The frosts all come from the one pre-blurred frame, with a rect per surface and a radius per
 * tuning group: the sheet plane rides the palette's radius with a rect of its own.
 */
public final class SurfaceDirtyLedger {

    /** Wallpaper-frost crop targets. */
    public enum FrostRect {
        COMMAND_PALETTE,
        TERMINAL_SHEET,
        APP_DRAWER
    }

    /** Radius groups for the frost crops: surfaces tuned by the same slider share an entry. */
    public enum FrostRadius {
        COMMAND_PALETTE,
        APP_DRAWER
    }

    private boolean mKeyboardStale = true;
    @NonNull private final EnumMap<FrostRect, Rect> mFrostRects = new EnumMap<>(FrostRect.class);
    @NonNull private final EnumMap<FrostRadius, Integer> mFrostRadii = new EnumMap<>(FrostRadius.class);
    private long mDirtyGeneration;

    public SurfaceDirtyLedger() {
        for (FrostRect rect : FrostRect.values())
            mFrostRects.put(rect, new Rect());
    }

    /** Whether the keyboard's crop is not the one its place and wallpaper ask for. */
    public boolean isKeyboardStale() {
        return mKeyboardStale;
    }

    public void markKeyboardStale() {
        mKeyboardStale = true;
        mDirtyGeneration++;
    }

    /** The keyboard shows a crop cut for where it stands. */
    public void keyboardCut() {
        mKeyboardStale = false;
    }

    /** The frosts' frames went stale: counted, so a running render pass books its successor. */
    public void markFrostDirty() {
        mDirtyGeneration++;
    }

    public boolean matchesFrostRect(@NonNull FrostRect key, @NonNull Rect rect) {
        return mFrostRects.get(key).equals(rect);
    }

    public void recordFrostRect(@NonNull FrostRect key, @NonNull Rect rect) {
        mFrostRects.get(key).set(rect);
    }

    public void clearFrostRect(@NonNull FrostRect key) {
        mFrostRects.get(key).setEmpty();
    }

    public int frostRadiusDp(@NonNull FrostRadius key) {
        Integer radius = mFrostRadii.get(key);
        return radius == null ? -1 : radius;
    }

    public void setFrostRadiusDp(@NonNull FrostRadius key, int radiusDp) {
        mFrostRadii.put(key, radiusDp);
    }

    /**
     * How many times a surface has been told its crop went stale, ever. Only the difference
     * across a span of work means anything: the render pass reads it either side of its own run,
     * because a pass that invalidated nothing has nothing left to re-cut, and a bare re-render
     * request made from inside it asks for a frame that would paint exactly the same pixels.
     */
    public long dirtyGeneration() {
        return mDirtyGeneration;
    }
}
