package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

/**
 * A button or a block, placed in a row: its first cell (0-based), its width in cells (at least 1),
 * its line inside the row (0-based; a row is a band of {@link DockRow#lines()}), its height in
 * lines (at least 1) and its pill number. Items that share a pill number are drawn over one pill, and a pill is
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
    private final int mLine;
    private final int mHeight;
    /** A Status block's pieces ({@link StatusPieces}); {@link StatusPieces#ALL} for every other item. */
    private final int mPieces;
    /**
     * A Status block's own piece widths (chip, marks, readings), {@link #CELL_BITS} bits each; 0 when
     * it has none, so its width splits by the default rule. Kept only when they add up to the width.
     */
    private final int mCells;

    private static final int CELL_BITS = 10;
    private static final int CELL_MASK = (1 << CELL_BITS) - 1;

    private DockItem(@Nullable DockButton button, @Nullable DockBlock block, int first, int width,
                     int pill, int line, int height) {
        this(button, block, first, width, pill, line, height, StatusPieces.ALL, 0);
    }

    private DockItem(@Nullable DockButton button, @Nullable DockBlock block, int first, int width,
                     int pill, int line, int height, int pieces, int cells) {
        mButton = button;
        mBlock = block;
        mFirst = first;
        mWidth = width;
        mPill = pill;
        mLine = line;
        mHeight = height;
        mPieces = block == DockBlock.STATUS ? StatusPieces.valid(pieces) : StatusPieces.ALL;
        mCells = block == DockBlock.STATUS && cellsFit(mPieces, cells, width) ? cells : 0;
    }

    /** Whether {@code cells} gives every shown piece a width and nothing else one, summing to {@code width}. */
    private static boolean cellsFit(int pieces, int cells, int width) {
        if (cells == 0) return false;
        int sum = 0;
        for (int i = 0; i < 3; i++) {
            int each = (cells >> (i * CELL_BITS)) & CELL_MASK;
            if ((each > 0) != StatusPieces.has(pieces, 1 << i)) return false;
            sum += each;
        }
        return sum == width;
    }

    /** A new button, one line tall on its row's first line; {@link #withButton} changes a placed one. */
    @NonNull
    public static DockItem button(@NonNull DockButton button, int first, int width, int pill) {
        return new DockItem(button, null, first, width, pill, 0, 1);
    }

    /** A button one cell wide under no pill. */
    @NonNull
    public static DockItem button(@NonNull DockButton button, int first) {
        return button(button, first, 1, NO_PILL);
    }

    @NonNull
    public static DockItem block(@NonNull DockBlock block, int first, int width, int pill) {
        return new DockItem(null, block, first, width, pill, 0, 1);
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

    /** The line inside its row the item starts on, 0-based. */
    public int line() {
        return mLine;
    }

    /** The height in lines; 1 for an item one row tall. */
    public int height() {
        return mHeight;
    }

    /** The line after the item's last: {@code line() + height()}, capped like {@link #end()}. */
    public int lineEnd() {
        return (int) Math.min(Integer.MAX_VALUE, (long) mLine + mHeight);
    }

    /** Whether the item covers {@code cell} on {@code line}. */
    public boolean covers(int line, int cell) {
        return line >= mLine && line < lineEnd() && cell >= mFirst && cell < end();
    }

    /** Whether the item and {@code other} share a cell on some line. */
    public boolean overlaps(@NonNull DockItem other) {
        return mFirst < other.end() && other.mFirst < end() && mLine < other.lineEnd() && other.mLine < lineEnd();
    }

    /** This button doing what {@code button} does, in the same cells, lines and pill. */
    @NonNull
    public DockItem withButton(@NonNull DockButton button) {
        return new DockItem(button, null, mFirst, mWidth, mPill, mLine, mHeight);
    }

    @NonNull
    public DockItem withFirst(int first) {
        return new DockItem(mButton, mBlock, first, mWidth, mPill, mLine, mHeight, mPieces, mCells);
    }

    @NonNull
    public DockItem withWidth(int width) {
        return new DockItem(mButton, mBlock, mFirst, width, mPill, mLine, mHeight, mPieces, mCells);
    }

    @NonNull
    public DockItem withPill(int pill) {
        return new DockItem(mButton, mBlock, mFirst, mWidth, pill, mLine, mHeight, mPieces, mCells);
    }

    /** This item starting on {@code line} of its row. */
    @NonNull
    public DockItem withLine(int line) {
        return new DockItem(mButton, mBlock, mFirst, mWidth, mPill, line, mHeight, mPieces, mCells);
    }

    /** This item {@code height} lines tall. */
    @NonNull
    public DockItem withHeight(int height) {
        return new DockItem(mButton, mBlock, mFirst, mWidth, mPill, mLine, height, mPieces, mCells);
    }

    /** A Status block's pieces ({@link StatusPieces} bits); {@link StatusPieces#ALL} for any other item. */
    public int pieces() {
        return mPieces;
    }

    /** This Status block showing {@code pieces} (never none); any other item comes back as it is. */
    @NonNull
    public DockItem withPieces(int pieces) {
        if (mBlock != DockBlock.STATUS) return this;
        return new DockItem(mButton, mBlock, mFirst, mWidth, mPill, mLine, mHeight, pieces, 0);
    }

    /** Whether this Status carries its own piece widths. */
    public boolean hasPieceCells() {
        return mCells != 0;
    }

    /** The width of piece {@code index} (0 chip, 1 marks, 2 readings), or 0 when it is not carried. */
    public int pieceCells(int index) {
        return (mCells >> (index * CELL_BITS)) & CELL_MASK;
    }

    /**
     * This Status with {@code chip}, {@code marks} and {@code readings} as its piece widths (0 for a
     * piece it does not show); dropped again unless they add up to its width.
     */
    @NonNull
    public DockItem withPieceCells(int chip, int marks, int readings) {
        if (mBlock != DockBlock.STATUS) return this;
        int cells = Math.min(chip, CELL_MASK) | Math.min(marks, CELL_MASK) << CELL_BITS
            | Math.min(readings, CELL_MASK) << (2 * CELL_BITS);
        return new DockItem(mButton, mBlock, mFirst, mWidth, mPill, mLine, mHeight, mPieces, cells);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof DockItem)) return false;
        DockItem that = (DockItem) other;
        return mFirst == that.mFirst && mWidth == that.mWidth && mPill == that.mPill
            && mLine == that.mLine && mHeight == that.mHeight && mPieces == that.mPieces && mCells == that.mCells
            && mBlock == that.mBlock && Objects.equals(mButton, that.mButton);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mButton, mBlock, mFirst, mWidth, mPill, mLine, mHeight, mPieces, mCells);
    }

    @Override
    public String toString() {
        return "DockItem{" + (mBlock != null ? mBlock : mButton)
            + (mPieces == StatusPieces.ALL ? "" : " pieces " + mPieces) + " at " + mFirst + "*" + mWidth
            + (mLine == 0 && mHeight == 1 ? "" : " line " + mLine + "x" + mHeight)
            + (mPill == NO_PILL ? "" : " pill " + mPill) + "}";
    }
}
