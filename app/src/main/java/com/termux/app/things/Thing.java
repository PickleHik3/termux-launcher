package com.termux.app.things;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * One thing edit mode can select: the wallpaper, a page, a widget, the Dock, a row or a button in
 * it, the keyboard, the Global look. Pure and immutable; a {@link ThingProvider} hands them out and
 * says where each stands now through {@link Bounds}.
 *
 * <p>{@link #id} is stable for as long as the thing exists (see {@link ThingIds}); the selection,
 * the bar's path, the list and the doors name things by it. {@link #parentId} makes the path the
 * bar shows ({@code Dock › Esc}); null for a thing at the top.
 */
public final class Thing {

    /** Where a thing stands on screen now, or null when it has no place on screen. */
    public interface Bounds {
        @Nullable
        Box onScreen();
    }

    /** A rectangle in screen pixels. */
    public static final class Box {
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;

        public Box(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public boolean contains(float x, float y) {
            return x >= left && x < right && y >= top && y < bottom;
        }

        /** The area in square pixels; 0 for an empty box. */
        public long area() {
            return Math.max(0L, (long) right - left) * Math.max(0L, (long) bottom - top);
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Box)) return false;
            Box box = (Box) other;
            return left == box.left && top == box.top && right == box.right && bottom == box.bottom;
        }

        @Override public int hashCode() {
            return ((left * 31 + top) * 31 + right) * 31 + bottom;
        }

        @NonNull @Override public String toString() {
            return "[" + left + "," + top + "," + right + "," + bottom + "]";
        }
    }

    private static final Bounds NOWHERE = () -> null;

    @NonNull public final String id;
    /** What sort of thing: one of {@link ThingIds}' kinds; cards and the Add sheet read it. */
    @NonNull public final String kind;
    @Nullable public final String parentId;
    /** Its name in the bar's path and the list. */
    @NonNull public final String label;
    @NonNull private final Bounds mBounds;

    public Thing(@NonNull String id, @NonNull String kind, @Nullable String parentId,
                 @NonNull String label, @Nullable Bounds bounds) {
        this.id = id;
        this.kind = kind;
        this.parentId = parentId;
        this.label = label;
        mBounds = bounds == null ? NOWHERE : bounds;
    }

    /** Where it stands on screen now; null when it has no place there (reached through the list). */
    @Nullable
    public Box onScreen() {
        return mBounds.onScreen();
    }

    @NonNull @Override public String toString() {
        return id;
    }
}
