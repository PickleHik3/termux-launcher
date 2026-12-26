package com.termux.app.launcher.az;

/**
 * Which of the A&#8211;Z letters' rows a finger scrubs: the Dock's own row, Home's column on a side,
 * or Home's pull tab. Home's stay installed while a Workspace is in front, so the Dock in front is
 * asked first.
 *
 * <pre>
 *   switch (AzRowInUse.of(joinsBar, layout.azTab, layout.azColumnShown())) { ... }
 * </pre>
 */
public enum AzRowInUse {
    DOCK, PULL_TAB, SIDE_COLUMN, NONE;

    /**
     * @param inDockInFront the Dock layout in front (Home's or a Workspace's) holds the letters
     * @param homeTab       Home's letters are its pull tab
     * @param homeColumn    Home's letters are a column on a side
     */
    public static AzRowInUse of(boolean inDockInFront, boolean homeTab, boolean homeColumn) {
        if (inDockInFront) return DOCK;
        return homeTab ? PULL_TAB : homeColumn ? SIDE_COLUMN : NONE;
    }
}
