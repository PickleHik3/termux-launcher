package com.termux.app.controlbar.dock;

import com.termux.app.controlbar.dock.model.DockDivider;
import com.termux.app.controlbar.dock.model.DockGroup;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.DockTrim;

import java.util.Arrays;
import java.util.Collections;

/** Gives a test row its groups, as a saved line's parentheses would. */
public final class TestGroups {

    private TestGroups() {}

    /** {@code row} with {@code groups} added to page {@code page}'s trim. */
    public static DockRow grouped(DockRow row, int page, DockGroup... groups) {
        return row.withTrim(page, row.trim(page).plus(
            DockTrim.of(Arrays.asList(groups), Collections.<DockDivider>emptyList())));
    }

    /** A group one line tall on {@code line}, {@code width} cells from {@code first}. */
    public static DockGroup group(int line, int first, int width) {
        return new DockGroup(line, first, 1, width);
    }
}
