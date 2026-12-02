package com.termux.app.launcher.items;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where an item stands, without its position in it: one Home page, the dock, one folder, or the
 * app drawer's own folder set. Equal containers hold the same children, so a store can say which
 * containers a change touched and a surface redraws only those.
 */
public final class Container {

    /** Which kind of container. */
    public enum Type {
        /** One Home page, named by the wall's page id. */
        HOME_PAGE,
        /** The dock's one order. */
        DOCK,
        /** A folder, named by the folder item's id. */
        FOLDER,
        /** The app drawer's own folders, which never share with Home or the dock. */
        DRAWER
    }

    public static final Container DOCK = new Container(Type.DOCK, 0);
    public static final Container DRAWER = new Container(Type.DRAWER, 0);

    @NonNull public final Type type;
    /** The Home page id or the folder's item id; 0 for the dock and the drawer. */
    public final int id;

    private Container(@NonNull Type type, int id) {
        this.type = type;
        this.id = id;
    }

    @NonNull
    public static Container homePage(int pageId) {
        return new Container(Type.HOME_PAGE, pageId);
    }

    @NonNull
    public static Container folder(int folderId) {
        return new Container(Type.FOLDER, folderId);
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) return true;
        if (!(other instanceof Container)) return false;
        Container that = (Container) other;
        return type == that.type && id == that.id;
    }

    @Override
    public int hashCode() {
        return type.hashCode() * 31 + id;
    }

    @NonNull
    @Override
    public String toString() {
        return type + (type == Type.HOME_PAGE || type == Type.FOLDER ? "(" + id + ")" : "");
    }
}
