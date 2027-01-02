package com.termux.app.controlbar.dock.model;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * What one page of a {@link DockRow} wears beside its items: its groups and its dividers. Kept
 * sorted (by line, then cell) with no repeats, so two pages that look alike are equal. Immutable.
 */
public final class DockTrim {

    public static final DockTrim NONE = new DockTrim(Collections.<DockGroup>emptyList(),
        Collections.<DockDivider>emptyList());

    private static final Comparator<DockGroup> GROUPS = new Comparator<DockGroup>() {
        @Override
        public int compare(DockGroup a, DockGroup b) {
            int byLine = Integer.compare(a.line(), b.line());
            if (byLine != 0) return byLine;
            int byFirst = Integer.compare(a.first(), b.first());
            if (byFirst != 0) return byFirst;
            int byLines = Integer.compare(a.lines(), b.lines());
            return byLines != 0 ? byLines : Integer.compare(a.width(), b.width());
        }
    };

    private static final Comparator<DockDivider> DIVIDERS = new Comparator<DockDivider>() {
        @Override
        public int compare(DockDivider a, DockDivider b) {
            int byLine = Integer.compare(a.line(), b.line());
            return byLine != 0 ? byLine : Integer.compare(a.cell(), b.cell());
        }
    };

    private final List<DockGroup> mGroups;
    private final List<DockDivider> mDividers;

    private DockTrim(@NonNull List<DockGroup> groups, @NonNull List<DockDivider> dividers) {
        mGroups = groups;
        mDividers = dividers;
    }

    @NonNull
    public static DockTrim of(@NonNull List<DockGroup> groups, @NonNull List<DockDivider> dividers) {
        if (groups.isEmpty() && dividers.isEmpty()) return NONE;
        List<DockGroup> ownGroups = new ArrayList<>();
        for (DockGroup group : groups) if (group != null && !ownGroups.contains(group)) ownGroups.add(group);
        Collections.sort(ownGroups, GROUPS);
        List<DockDivider> ownDividers = new ArrayList<>();
        for (DockDivider divider : dividers) if (divider != null && !ownDividers.contains(divider)) ownDividers.add(divider);
        Collections.sort(ownDividers, DIVIDERS);
        return new DockTrim(Collections.unmodifiableList(ownGroups), Collections.unmodifiableList(ownDividers));
    }

    @NonNull
    public List<DockGroup> groups() {
        return mGroups;
    }

    @NonNull
    public List<DockDivider> dividers() {
        return mDividers;
    }

    public boolean isEmpty() {
        return mGroups.isEmpty() && mDividers.isEmpty();
    }

    /** The group covering {@code cell} on {@code line}, or null. */
    @androidx.annotation.Nullable
    public DockGroup groupAt(int line, int cell) {
        for (DockGroup group : mGroups) if (group.contains(line, cell)) return group;
        return null;
    }

    public boolean hasDivider(int line, int cell) {
        return mDividers.contains(new DockDivider(line, cell));
    }

    /** Whether a group covers both line {@code line - 1} and line {@code line}. */
    public boolean crosses(int line) {
        for (DockGroup group : mGroups) if (group.line() < line && group.bottom() > line) return true;
        return false;
    }

    @NonNull
    public DockTrim withGroups(@NonNull List<DockGroup> groups) {
        return of(groups, mDividers);
    }

    @NonNull
    public DockTrim withDividers(@NonNull List<DockDivider> dividers) {
        return of(mGroups, dividers);
    }

    /** This trim with {@code more}'s beside it. */
    @NonNull
    public DockTrim plus(@NonNull DockTrim more) {
        if (more.isEmpty()) return this;
        if (isEmpty()) return more;
        List<DockGroup> groups = new ArrayList<>(mGroups);
        groups.addAll(more.mGroups);
        List<DockDivider> dividers = new ArrayList<>(mDividers);
        dividers.addAll(more.mDividers);
        return of(groups, dividers);
    }

    /** Everything {@code by} lines lower. */
    @NonNull
    public DockTrim shifted(int by) {
        if (by == 0 || isEmpty()) return this;
        List<DockGroup> groups = new ArrayList<>(mGroups.size());
        for (DockGroup group : mGroups) groups.add(group.at(group.line() + by, group.first()));
        List<DockDivider> dividers = new ArrayList<>(mDividers.size());
        for (DockDivider divider : mDividers) dividers.add(new DockDivider(divider.line() + by, divider.cell()));
        return of(groups, dividers);
    }

    /** This trim at half its width, from unit {@code from} on: a row sharing its line with another. */
    @NonNull
    public DockTrim halved(int from) {
        if (isEmpty()) return this;
        List<DockGroup> groups = new ArrayList<>(mGroups.size());
        for (DockGroup group : mGroups) {
            int first = group.first() / 2;
            groups.add(new DockGroup(group.line(), from + first, group.lines(), Math.max(1, group.end() / 2 - first)));
        }
        List<DockDivider> dividers = new ArrayList<>(mDividers.size());
        for (DockDivider divider : mDividers) dividers.add(new DockDivider(divider.line(), from + divider.cell() / 2));
        return of(groups, dividers);
    }

    /**
     * What stands wholly on lines {@code from} (inclusive) to {@code to} (exclusive), counted from
     * {@code from}.
     */
    @NonNull
    public DockTrim slice(int from, int to) {
        if (isEmpty()) return this;
        List<DockGroup> groups = new ArrayList<>();
        for (DockGroup group : mGroups) {
            if (group.line() >= from && group.bottom() <= to) groups.add(group.at(group.line() - from, group.first()));
        }
        List<DockDivider> dividers = new ArrayList<>();
        for (DockDivider divider : mDividers) {
            if (divider.line() >= from && divider.line() < to) dividers.add(new DockDivider(divider.line() - from, divider.cell()));
        }
        return of(groups, dividers);
    }

    /** What still fits a row of {@code lines} lines and {@code cells} cells; a group that does not is taken apart. */
    @NonNull
    public DockTrim fitting(int lines, int cells) {
        if (isEmpty()) return this;
        List<DockGroup> groups = new ArrayList<>();
        for (DockGroup group : mGroups) {
            if (group.line() >= 0 && group.first() >= 0 && group.bottom() <= lines && group.end() <= cells) groups.add(group);
        }
        List<DockDivider> dividers = new ArrayList<>();
        for (DockDivider divider : mDividers) {
            if (divider.line() >= 0 && divider.line() < lines && divider.cell() >= 1 && divider.cell() < cells) dividers.add(divider);
        }
        return of(groups, dividers);
    }

    /**
     * This trim over {@code items} after some left the page: each group wraps what still stands on
     * it ({@link DockGroup#wrapping}) and goes when nothing does; a divider stays only with an item
     * on its line on either side of it.
     */
    @NonNull
    public DockTrim wrapping(@NonNull List<DockItem> items) {
        if (isEmpty()) return this;
        List<DockGroup> groups = new ArrayList<>();
        for (DockGroup group : mGroups) {
            DockGroup wrapped = group.wrapping(items);
            if (wrapped != null) groups.add(wrapped);
        }
        List<DockDivider> dividers = new ArrayList<>();
        for (DockDivider divider : mDividers) {
            boolean before = false;
            boolean after = false;
            for (DockItem item : items) {
                if (divider.line() < item.line() || divider.line() >= item.line() + item.height()) continue;
                if (item.end() <= divider.cell()) before = true;
                if (item.first() >= divider.cell()) after = true;
            }
            if (before && after) dividers.add(divider);
        }
        return groups.equals(mGroups) && dividers.equals(mDividers) ? this : of(groups, dividers);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof DockTrim)) return false;
        DockTrim that = (DockTrim) other;
        return mGroups.equals(that.mGroups) && mDividers.equals(that.mDividers);
    }

    @Override
    public int hashCode() {
        return 31 * mGroups.hashCode() + mDividers.hashCode();
    }

    @Override
    public String toString() {
        return "DockTrim{" + mGroups + " " + mDividers + "}";
    }
}
