package com.termux.app.controlbar.dock.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

/**
 * A group: a rectangle of cells on one page of a {@link DockRow}, drawn as one plate under whatever
 * stands in it. It holds nothing itself: an item belongs to the group whose cells it stands in, so
 * moving an item off the plate takes it out, and moving the plate carries all that stands on it.
 * The plate wraps what stands on it and no more ({@link #wrapping}): it follows its items.
 * Lines and cells are 0-based. Immutable; whether it fits the row is {@code DockLimits}'s to say.
 */
public final class DockGroup {

    private final int mLine;
    private final int mFirst;
    private final int mLines;
    private final int mWidth;

    public DockGroup(int line, int first, int lines, int width) {
        mLine = line;
        mFirst = first;
        mLines = lines;
        mWidth = width;
    }

    /** The smallest group that holds the cells of both corners, given in any order. */
    @NonNull
    public static DockGroup between(int lineA, int cellA, int lineB, int cellB) {
        int line = Math.min(lineA, lineB);
        int first = Math.min(cellA, cellB);
        return new DockGroup(line, first, Math.abs(lineA - lineB) + 1, Math.abs(cellA - cellB) + 1);
    }

    /** The smallest group that covers this one and {@code other}. */
    @NonNull
    public DockGroup spanning(@NonNull DockGroup other) {
        return between(Math.min(mLine, other.mLine), Math.min(mFirst, other.mFirst),
            Math.max(bottom(), other.bottom()) - 1, Math.max(end(), other.end()) - 1);
    }

    /** The first line of the row it covers. */
    public int line() {
        return mLine;
    }

    /** The first cell it covers. */
    public int first() {
        return mFirst;
    }

    /** How many lines tall it is. */
    public int lines() {
        return mLines;
    }

    /** How many cells wide it is. */
    public int width() {
        return mWidth;
    }

    /** The cell after its last. */
    public int end() {
        return mFirst + mWidth;
    }

    /** The line after its last. */
    public int bottom() {
        return mLine + mLines;
    }

    public boolean contains(int line, int cell) {
        return line >= mLine && line < bottom() && cell >= mFirst && cell < end();
    }

    /** Whether {@code item} stands wholly on the plate. */
    public boolean holds(@NonNull DockItem item) {
        return item.line() >= mLine && item.line() + item.height() <= bottom()
            && item.first() >= mFirst && item.end() <= end();
    }

    /** Whether {@code item} covers a cell of the plate. */
    public boolean touches(@NonNull DockItem item) {
        return item.line() < bottom() && item.line() + item.height() > mLine
            && item.first() < end() && item.end() > mFirst;
    }

    /** Whether {@code item} stands against the plate's edge, side by side or one over the other, sharing no cell. */
    public boolean borders(@NonNull DockItem item) {
        boolean linesMeet = item.line() < bottom() && item.line() + item.height() > mLine;
        boolean cellsMeet = item.first() < end() && item.end() > mFirst;
        return (linesMeet && (item.end() == mFirst || item.first() == end()))
            || (cellsMeet && (item.line() + item.height() == mLine || item.line() == bottom()));
    }

    /** Whether the two share a cell. */
    public boolean overlaps(@NonNull DockGroup other) {
        return mLine < other.bottom() && other.mLine < bottom() && mFirst < other.end() && other.mFirst < end();
    }

    /** Whether {@code other} lies wholly inside this one. */
    public boolean covers(@NonNull DockGroup other) {
        return other.mLine >= mLine && other.bottom() <= bottom() && other.mFirst >= mFirst && other.end() <= end();
    }

    /** The smallest group holding this one and {@code item}. */
    @NonNull
    public DockGroup grownOver(@NonNull DockItem item) {
        int line = Math.min(mLine, item.line());
        int first = Math.min(mFirst, item.first());
        return new DockGroup(line, first, Math.max(bottom(), item.line() + item.height()) - line,
            Math.max(end(), item.end()) - first);
    }

    /**
     * The plate as tight as what stands wholly on it in {@code items}: the smallest group holding
     * them, or null when nothing does. Free cells between them stay inside; none past them do.
     */
    @Nullable
    public DockGroup wrapping(@NonNull java.util.List<DockItem> items) {
        DockGroup wrapped = null;
        for (DockItem item : items) {
            if (!holds(item)) continue;
            wrapped = wrapped == null ? new DockGroup(item.line(), item.first(), item.height(), item.width())
                : wrapped.grownOver(item);
        }
        return wrapped;
    }

    /** This group moved to {@code line} and {@code first}. */
    @NonNull
    public DockGroup at(int line, int first) {
        return new DockGroup(line, first, mLines, mWidth);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof DockGroup)) return false;
        DockGroup that = (DockGroup) other;
        return mLine == that.mLine && mFirst == that.mFirst && mLines == that.mLines && mWidth == that.mWidth;
    }

    @Override
    public int hashCode() {
        return Objects.hash(mLine, mFirst, mLines, mWidth);
    }

    @Override
    public String toString() {
        return "DockGroup{" + mFirst + "*" + mWidth + (mLines == 1 && mLine == 0 ? "" : " line " + mLine + "x" + mLines) + "}";
    }
}
