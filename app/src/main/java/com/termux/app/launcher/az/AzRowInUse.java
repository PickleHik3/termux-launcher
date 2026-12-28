package com.termux.app.launcher.az;

/**
 * Which of the A&#8211;Z letters' rows a finger scrubs: the Dock's own row or Home's column on a
 * side. Home's stays installed while a Workspace is in front, so the Dock in front is asked first.
 *
 * <pre>
 *   switch (AzRowInUse.of(joinsBar, layout.azColumnShown())) { ... }
 * </pre>
 */
public enum AzRowInUse {
    DOCK, SIDE_COLUMN, NONE;

    /**
     * @param inDockInFront the Dock layout in front (Home's or a Workspace's) holds the letters
     * @param homeColumn    Home's letters are a column on a side
     */
    public static AzRowInUse of(boolean inDockInFront, boolean homeColumn) {
        if (inDockInFront) return DOCK;
        return homeColumn ? SIDE_COLUMN : NONE;
    }
}
