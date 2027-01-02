package com.termux.app.controlbar.dock.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

/**
 * A button or a block, placed in a row: its first unit (0-based, of {@link DockLayout#UNITS} across a
 * line), its width in units (at least 1; {@code DockLimits} holds each kind to its least width),
 * its line inside the row (0-based; a row is a band of {@link DockRow#lines()}) and its height in
 * lines (at least 1). Immutable; whether it lies inside the row is {@code DockLimits}'s answer.
 * Groups are the row's ({@link DockTrim}), not the item's.
 */
public final class DockItem {

    @Nullable private final DockButton mButton;
    @Nullable private final DockBlock mBlock;
    private final int mFirst;
    private final int mWidth;
    private final int mLine;
    private final int mHeight;
    /** How a Now playing item looks; {@link MediaLook#BUTTONS} for every other item. */
    @NonNull private final MediaLook mMedia;
    /** Whether an Apps item ends with a page of the frequent apps; false for every other item. */
    private final boolean mFrequentPage;

    private DockItem(@Nullable DockButton button, @Nullable DockBlock block, int first, int width, int line, int height,
                     @NonNull MediaLook media, boolean frequentPage) {
        mMedia = media;
        mFrequentPage = frequentPage;
        mButton = button;
        mBlock = block;
        mFirst = first;
        mWidth = width;
        mLine = line;
        mHeight = height;
    }

    /** A new button, one line tall on its row's first line; {@link #withButton} changes a placed one. */
    @NonNull
    public static DockItem button(@NonNull DockButton button, int first, int width) {
        return new DockItem(button, null, first, width, 0, 1, MediaLook.BUTTONS, false);
    }

    /** A button one unit wide: a template the edits that place it give its width. */
    @NonNull
    public static DockItem button(@NonNull DockButton button, int first) {
        return button(button, first, 1);
    }

    /** A block, one line tall on its row's first line. */
    @NonNull
    public static DockItem block(@NonNull DockBlock block, int first, int width) {
        return new DockItem(null, block, first, width, 0, 1, MediaLook.BUTTONS, false);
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

    /** {@link #block} as it is when it is put into a Dock: Now playing starts with its scrolling title. */
    @NonNull
    public static DockItem added(@NonNull DockBlock block, int first, int width) {
        DockItem item = block(block, first, width);
        return block == DockBlock.MEDIA ? item.withMedia(MediaLook.ADDED) : item;
    }

    /** How this Now playing item looks; {@link MediaLook#BUTTONS} for every other item. */
    @NonNull
    public MediaLook media() {
        return mMedia;
    }

    /** This Now playing item looking as {@code media}; any other item as it is. */
    @NonNull
    public DockItem withMedia(@NonNull MediaLook media) {
        return mBlock != DockBlock.MEDIA || media.equals(mMedia) ? this
            : new DockItem(null, mBlock, mFirst, mWidth, mLine, mHeight, media, false);
    }

    /** Whether this Apps item's pages end with one of the apps opened most; false for every other item. */
    public boolean frequentPage() {
        return mFrequentPage;
    }

    /** This Apps item with that last page, or without; any other item as it is. */
    @NonNull
    public DockItem withFrequentPage(boolean frequentPage) {
        return mBlock != DockBlock.PINNED_APPS || frequentPage == mFrequentPage ? this
            : new DockItem(null, mBlock, mFirst, mWidth, mLine, mHeight, mMedia, frequentPage);
    }

    /** The first unit, 0-based. */
    public int first() {
        return mFirst;
    }

    /** The width in units. */
    public int width() {
        return mWidth;
    }

    /** The unit after the item's last: {@code first() + width()}, capped at {@link Integer#MAX_VALUE}. */
    public int end() {
        // Saturates instead of wrapping, so an absurd width still reads as past any row.
        return (int) Math.min(Integer.MAX_VALUE, (long) mFirst + mWidth);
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

    /** Whether the item covers unit {@code cell} on {@code line}. */
    public boolean covers(int line, int cell) {
        return line >= mLine && line < lineEnd() && cell >= mFirst && cell < end();
    }

    /** Whether the item and {@code other} share a unit on some line. */
    public boolean overlaps(@NonNull DockItem other) {
        return mFirst < other.end() && other.mFirst < end() && mLine < other.lineEnd() && other.mLine < lineEnd();
    }

    /** This button doing what {@code button} does, in the same units and lines. */
    @NonNull
    public DockItem withButton(@NonNull DockButton button) {
        return new DockItem(button, null, mFirst, mWidth, mLine, mHeight, MediaLook.BUTTONS, false);
    }

    @NonNull
    public DockItem withFirst(int first) {
        return new DockItem(mButton, mBlock, first, mWidth, mLine, mHeight, mMedia, mFrequentPage);
    }

    @NonNull
    public DockItem withWidth(int width) {
        return new DockItem(mButton, mBlock, mFirst, width, mLine, mHeight, mMedia, mFrequentPage);
    }

    /** This item starting on {@code line} of its row. */
    @NonNull
    public DockItem withLine(int line) {
        return new DockItem(mButton, mBlock, mFirst, mWidth, line, mHeight, mMedia, mFrequentPage);
    }

    /** This item {@code height} lines tall. */
    @NonNull
    public DockItem withHeight(int height) {
        return new DockItem(mButton, mBlock, mFirst, mWidth, mLine, height, mMedia, mFrequentPage);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof DockItem)) return false;
        DockItem that = (DockItem) other;
        return mFirst == that.mFirst && mWidth == that.mWidth && mLine == that.mLine && mHeight == that.mHeight
            && mBlock == that.mBlock && Objects.equals(mButton, that.mButton) && mMedia.equals(that.mMedia)
            && mFrequentPage == that.mFrequentPage;
    }

    @Override
    public int hashCode() {
        return Objects.hash(mButton, mBlock, mFirst, mWidth, mLine, mHeight, mMedia, mFrequentPage);
    }

    @Override
    public String toString() {
        return "DockItem{" + (mBlock != null ? mBlock : mButton) + (mMedia.equals(MediaLook.BUTTONS) ? "" : ":" + mMedia)
            + (mFrequentPage ? ":frequent" : "") + " at " + mFirst + "*" + mWidth
            + (mLine == 0 && mHeight == 1 ? "" : " line " + mLine + "x" + mHeight) + "}";
    }
}
