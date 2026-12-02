package com.termux.app.launcher.items;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where an item is: a container and its position in it. Four cases, and only these:
 * {@link HomePage} (a cell rect on a Home page named by id), {@link Dock} (a rank in the dock's
 * one order; the dock's page and slot are worked out from the rank for the shape in front),
 * {@link Folder} (a rank among a folder's members) and {@link DrawerOnly} (a folder of the app
 * drawer's own set, placed in the drawer by its {@code drawerAnchor}).
 */
public abstract class Place {

    private Place() {}

    /** The container this place is in. */
    @NonNull
    public abstract Container container();

    /** A cell rect on the Home page {@link #pageId}. */
    public static final class HomePage extends Place {
        public final int pageId;
        public final int cellX;
        public final int cellY;
        public final int spanX;
        public final int spanY;

        public HomePage(int pageId, int cellX, int cellY, int spanX, int spanY) {
            this.pageId = pageId;
            this.cellX = cellX;
            this.cellY = cellY;
            this.spanX = spanX;
            this.spanY = spanY;
        }

        @NonNull @Override public Container container() { return Container.homePage(pageId); }

        /** Whether this rect and {@code other} share a cell (on any page; callers compare pages). */
        public boolean overlaps(@NonNull HomePage other) {
            return cellX < other.cellX + other.spanX && other.cellX < cellX + spanX
                && cellY < other.cellY + other.spanY && other.cellY < cellY + spanY;
        }

        @Override
        public boolean equals(@Nullable Object o) {
            if (!(o instanceof HomePage)) return false;
            HomePage p = (HomePage) o;
            return pageId == p.pageId && cellX == p.cellX && cellY == p.cellY
                && spanX == p.spanX && spanY == p.spanY;
        }

        @Override
        public int hashCode() {
            return (((pageId * 31 + cellX) * 31 + cellY) * 31 + spanX) * 31 + spanY;
        }

        @NonNull @Override
        public String toString() {
            return "HomePage(" + pageId + " @" + cellX + "," + cellY + " " + spanX + "x" + spanY + ")";
        }
    }

    /** A rank in the dock's one order, 0 first. */
    public static final class Dock extends Place {
        public final int rank;

        public Dock(int rank) {
            this.rank = rank;
        }

        @NonNull @Override public Container container() { return Container.DOCK; }

        @Override public boolean equals(@Nullable Object o) {
            return o instanceof Dock && ((Dock) o).rank == rank;
        }

        @Override public int hashCode() { return 7 * 31 + rank; }

        @NonNull @Override public String toString() { return "Dock(" + rank + ")"; }
    }

    /** A rank among the members of the folder item {@link #folderId}. */
    public static final class Folder extends Place {
        public final int folderId;
        public final int rank;

        public Folder(int folderId, int rank) {
            this.folderId = folderId;
            this.rank = rank;
        }

        @NonNull @Override public Container container() { return Container.folder(folderId); }

        @Override public boolean equals(@Nullable Object o) {
            return o instanceof Folder && ((Folder) o).folderId == folderId
                && ((Folder) o).rank == rank;
        }

        @Override public int hashCode() { return (11 * 31 + folderId) * 31 + rank; }

        @NonNull @Override public String toString() { return "Folder(" + folderId + "#" + rank + ")"; }
    }

    /** One of the app drawer's own folders; it never moves to Home or the dock. */
    public static final class DrawerOnly extends Place {
        public static final DrawerOnly INSTANCE = new DrawerOnly();

        private DrawerOnly() {}

        @NonNull @Override public Container container() { return Container.DRAWER; }

        @Override public boolean equals(@Nullable Object o) { return o instanceof DrawerOnly; }

        @Override public int hashCode() { return 13; }

        @NonNull @Override public String toString() { return "DrawerOnly"; }
    }
}
