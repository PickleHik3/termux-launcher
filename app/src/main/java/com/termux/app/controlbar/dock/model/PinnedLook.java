package com.termux.app.controlbar.dock.model;

/**
 * What a Dock layout's Pinned apps item draws round its icons: the mirrored reflection under each
 * icon (Reflection) and the border and tint plane they stand on (Background on screen, Outline here). Each layout holds its
 * own, both on by default; off for both is bare icons. Immutable, pure: the drawer asks it, the
 * layout text stores it ({@code bar.<layout>.reflection} and {@code .outline}, written only when
 * off).
 */
public final class PinnedLook {

    /** Both on: what the Dock drew before the switches. */
    public static final PinnedLook DEFAULT = new PinnedLook(true, true);

    private final boolean mReflection;
    private final boolean mOutline;

    private PinnedLook(boolean reflection, boolean outline) {
        mReflection = reflection;
        mOutline = outline;
    }

    public static PinnedLook of(boolean reflection, boolean outline) {
        return reflection && outline ? DEFAULT : new PinnedLook(reflection, outline);
    }

    /** Whether the icons' reflections are on (the system's own asks for less still win). */
    public boolean reflection() {
        return mReflection;
    }

    /** Whether the plane round the icons, its tint and border, is drawn. */
    public boolean outline() {
        return mOutline;
    }

    public PinnedLook withReflection(boolean on) {
        return of(on, mOutline);
    }

    public PinnedLook withOutline(boolean on) {
        return of(mReflection, on);
    }

    /** Whether reflections draw, given the system's own switch (battery saver, contrast asks). */
    public boolean drawsReflection(boolean systemAllows) {
        return mReflection && systemAllows;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PinnedLook && ((PinnedLook) other).mReflection == mReflection
            && ((PinnedLook) other).mOutline == mOutline;
    }

    @Override
    public int hashCode() {
        return (mReflection ? 1 : 0) * 2 + (mOutline ? 1 : 0);
    }

    @Override
    public String toString() {
        return "reflection " + (mReflection ? "on" : "off") + ", outline " + (mOutline ? "on" : "off");
    }
}
