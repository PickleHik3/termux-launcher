package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

/**
 * A button or a block, placed in a row: its first cell (0-based), its width in cells (at least 1)
 * and its pill number. Items that share a pill number are drawn over one pill, and a pill is
 * visual only; 0 is no pill. Immutable; whether it lies inside the row is {@link DockLimits}'s
 * answer.
 */
public final class DockItem {

    /** The pill number of an item under no pill. */
    public static final int NO_PILL = 0;

    @Nullable private final DockButton mButton;
    @Nullable private final DockBlock mBlock;
    private final int mFirst;
    private final int mWidth;
    private final int mPill;

    private DockItem(@Nullable DockButton button, @Nullable DockBlock block, int first, int width,
                     int pill) {
        mButton = button;
        mBlock = block;
        mFirst = first;
        mWidth = width;
        mPill = pill;
    }

    @NonNull
    public static DockItem button(@NonNull DockButton button, int first, int width, int pill) {
        return new DockItem(button, null, first, width, pill);
    }

    /** A button one cell wide under no pill. */
    @NonNull
    public static DockItem button(@NonNull DockButton button, int first) {
        return button(button, first, 1, NO_PILL);
    }

    @NonNull
    public static DockItem block(@NonNull DockBlock block, int first, int width, int pill) {
        return new DockItem(null, block, first, width, pill);
    }

    /** A block under no pill. */
    @NonNull
    public static DockItem block(@NonNull DockBlock block, int first, int width) {
        return block(block, first, width, NO_PILL);
    }

    public boolean isBlock() {
        return mBlock != null;
    }

    /** The button, or null for a block. */
    @Nullable
    public DockButton button() {
        return mButton;
    }

    /** The block, or null for a button. */
    @Nullable
    public DockBlock block() {
        return mBlock;
    }

    /** The first cell, 0-based. */
    public int first() {
        return mFirst;
    }

    /** The width in cells. */
    public int width() {
        return mWidth;
    }

    /** The cell after the item's last: {@code first() + width()}, capped at {@link Integer#MAX_VALUE}. */
    public int end() {
        // Saturates instead of wrapping, so an absurd width still reads as past any row.
        return (int) Math.min(Integer.MAX_VALUE, (long) mFirst + mWidth);
    }

    /** The pill number, or {@link #NO_PILL}. */
    public int pill() {
        return mPill;
    }

    @NonNull
    public DockItem withFirst(int first) {
        return new DockItem(mButton, mBlock, first, mWidth, mPill);
    }

    @NonNull
    public DockItem withWidth(int width) {
        return new DockItem(mButton, mBlock, mFirst, width, mPill);
    }

    @NonNull
    public DockItem withPill(int pill) {
        return new DockItem(mButton, mBlock, mFirst, mWidth, pill);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof DockItem)) return false;
        DockItem that = (DockItem) other;
        return mFirst == that.mFirst && mWidth == that.mWidth && mPill == that.mPill
            && mBlock == that.mBlock && Objects.equals(mButton, that.mButton);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mButton, mBlock, mFirst, mWidth, mPill);
    }

    @Override
    public String toString() {
        return "DockItem{" + (mBlock != null ? mBlock : mButton) + " at " + mFirst + "*" + mWidth
            + (mPill == NO_PILL ? "" : " pill " + mPill) + "}";
    }
}
