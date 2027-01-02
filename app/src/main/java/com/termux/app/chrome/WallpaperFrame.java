package com.termux.app.chrome;

import android.graphics.Rect;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.WallCanvas;
import com.termux.app.wall.WallParallax;

import java.util.Arrays;

/**
 * The wallpaper's frame and pan as one value: the rect it is captured for, how far it reaches
 * past the screen on each side, the part of the stored picture it is cut from, and the reach the
 * pan travels (ADR 0047). Everything that cuts, aims at or pans the wallpaper reads this one
 * value instead of asking a method that also rewrote the activity's fields.
 *
 * <p>Pure: {@link #of} takes the screen rect, whether the wallpaper pans, the home view record as
 * Home shows it and its margin rule ({@link HomeViewPolicy}), and the stored picture's size for a wallpaper with no record. The holder computes a new value
 * only when {@link #isFor} says an input moved, so nothing here runs per frame.</p>
 */
public final class WallpaperFrame {

    // The inputs, kept so the holder can tell when they moved.
    private final int mLeft;
    private final int mTop;
    private final int mWidth;
    private final int mHeight;
    private final boolean mPanning;
    @Nullable private final WallCanvasRecord mRecord;
    @Nullable private final WallCanvas.MarginRule mRule;
    private final int mManagedWidth;
    private final int mManagedHeight;

    // The answer.
    private final int mCaptureRight;
    private final int mCaptureBottom;
    private final int mCaptureLeft;
    private final int mCaptureTop;
    private final int mSparePx;
    private final int mPanLeftPx;
    private final int mPanDownPx;
    @NonNull private final int[] mExtents;
    @NonNull private final float[] mSource;

    private WallpaperFrame(int left, int top, int width, int height, boolean panning,
                           @Nullable WallCanvasRecord record,
                           @Nullable WallCanvas.MarginRule rule, int managedWidth,
                           int managedHeight) {
        mLeft = left;
        mTop = top;
        mWidth = width;
        mHeight = height;
        mPanning = panning;
        mRecord = record;
        mRule = rule;
        mManagedWidth = managedWidth;
        mManagedHeight = managedHeight;
        mExtents = new int[4];
        mSource = new float[4];
        if (record != null) {
            // A wallpaper with a home view record: the frame is the home view with its reach and
            // margins around it while it pans, the home view alone while it does not.
            WallCanvas.Layout layout = new WallCanvas.Layout();
            WallCanvas.layout(record.pictureWidth, record.pictureHeight, record.home, width,
                height, rule, new float[4], layout);
            WallCanvas.frameExtentsInto(layout, panning, mExtents);
            WallCanvas.frameSourceInto(record.home, height, mExtents, mSource);
            mSparePx = panning ? layout.reach[WallCanvas.RIGHT] : 0;
            mPanLeftPx = panning ? layout.reach[WallCanvas.LEFT] : 0;
            mPanDownPx = panning ? layout.reach[WallCanvas.BOTTOM] : 0;
            mCaptureLeft = left - mExtents[WallCanvas.LEFT];
            mCaptureTop = top - mExtents[WallCanvas.TOP];
            mCaptureRight = left + width + mExtents[WallCanvas.RIGHT];
            mCaptureBottom = top + height + mExtents[WallCanvas.BOTTOM];
            return;
        }
        int spanPx = width;
        if (panning && managedWidth > 0 && managedHeight > 0) {
            spanPx = WallParallax.spanPx(managedWidth, managedHeight, width, height);
        }
        mSparePx = Math.max(0, spanPx - width);
        mPanLeftPx = 0;
        mPanDownPx = 0;
        // The old frame reaches past the screen only to the right, by the spare.
        mExtents[WallCanvas.RIGHT] = mSparePx;
        mCaptureLeft = left;
        mCaptureTop = top;
        mCaptureRight = left + spanPx;
        mCaptureBottom = top + height;
    }

    /**
     * The frame for a screen rect.
     *
     * @param left,top,width,height the decor's rect on screen
     * @param panning whether the wallpaper can pan at all
     * @param record the home view record in use, or null for a wallpaper stored without one
     * @param rule the Layered photo's margins, or null for anything else
     * @param managedWidth,managedHeight the stored picture's size, read only for a wallpaper with
     *        no record that pans; 0 otherwise
     */
    @NonNull
    public static WallpaperFrame of(int left, int top, int width, int height, boolean panning,
                                    @Nullable WallCanvasRecord record,
                                    @Nullable WallCanvas.MarginRule rule, int managedWidth,
                                    int managedHeight) {
        return new WallpaperFrame(left, top, width, height, panning, record, rule,
            managedWidth, managedHeight);
    }

    /** Whether this value answers exactly these inputs, so the holder need not compute again. */
    public boolean isFor(int left, int top, int width, int height, boolean panning,
                         @Nullable WallCanvasRecord record,
                         @Nullable WallCanvas.MarginRule rule, int managedWidth,
                         int managedHeight) {
        return mLeft == left && mTop == top && mWidth == width && mHeight == height
            && mPanning == panning && mRule == rule
            && mManagedWidth == managedWidth && mManagedHeight == managedHeight
            && (mRecord == record || (mRecord != null && mRecord.equals(record)));
    }

    /** The same inputs, so the same answer. */
    @Override
    public boolean equals(@Nullable Object o) {
        if (!(o instanceof WallpaperFrame)) return false;
        WallpaperFrame that = (WallpaperFrame) o;
        return isFor(that.mLeft, that.mTop, that.mWidth, that.mHeight, that.mPanning, that.mRecord, that.mRule,
            that.mManagedWidth, that.mManagedHeight);
    }

    @Override
    public int hashCode() {
        return 31 * Arrays.hashCode(new int[] {mLeft, mTop, mWidth, mHeight, mManagedWidth, mManagedHeight})
            + (mRecord == null ? 0 : mRecord.hashCode());
    }

    /** The rect the wallpaper frame is captured for, in screen coordinates; a new Rect. */
    @NonNull
    public Rect captureRect() {
        return new Rect(mCaptureLeft, mCaptureTop, mCaptureRight, mCaptureBottom);
    }

    public int captureLeft() {
        return mCaptureLeft;
    }

    public int captureTop() {
        return mCaptureTop;
    }

    public int captureWidth() {
        return mCaptureRight - mCaptureLeft;
    }

    public int captureHeight() {
        return mCaptureBottom - mCaptureTop;
    }

    /** How far the wallpaper can pan in all, in px: the frame's reach to the right. */
    public int sparePx() {
        return mSparePx;
    }

    /** The reach left of the home view the pan may travel; 0 for a wallpaper with no record. */
    public int panLeftPx() {
        return mPanLeftPx;
    }

    /** The reach below the home view the stack pans down into; 0 while nothing pans down. */
    public int panDownPx() {
        return mPanDownPx;
    }

    /**
     * How far the frame reaches past the screen on each side, indexed by {@link WallCanvas#LEFT}
     * to {@link WallCanvas#BOTTOM}. Shared, not copied, so the per-frame layer placement
     * allocates nothing: read only.
     */
    @NonNull
    public int[] extents() {
        return mExtents;
    }

    /** True when the frame is cut from a part of the stored picture ({@link #source}). */
    public boolean hasSource() {
        return mRecord != null;
    }

    /**
     * The part of the stored picture the frame is cut from (left, top, right, bottom), valid while
     * {@link #hasSource}. Shared, not copied: read only.
     */
    @NonNull
    public float[] source() {
        return mSource;
    }

    /** The record the frame is cut by, or null. */
    @Nullable
    public WallCanvasRecord record() {
        return mRecord;
    }

    @Override
    public String toString() {
        return "WallpaperFrame{capture=" + mCaptureLeft + "," + mCaptureTop + "," + mCaptureRight + ","
            + mCaptureBottom + ", spare=" + mSparePx
            + ", left=" + mPanLeftPx + ", down=" + mPanDownPx + ", extents="
            + Arrays.toString(mExtents) + "}";
    }
}
