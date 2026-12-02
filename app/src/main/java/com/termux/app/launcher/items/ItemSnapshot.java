package com.termux.app.launcher.items;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One immutable view of every placed item: items by id, the wall's Home page order as last read,
 * and each container's children in order (a Home page by row then column, the dock and a folder
 * by rank, the drawer's folders as stored). Surfaces read it; nothing reads the stored keys.
 */
public final class ItemSnapshot {

    public static final ItemSnapshot EMPTY =
        new ItemSnapshot(Collections.<LauncherItem>emptyList(), Collections.<Integer>emptyList());

    private final LinkedHashMap<Integer, LauncherItem> byId = new LinkedHashMap<>();
    private final Map<Container, List<LauncherItem>> children = new HashMap<>();
    @NonNull private final List<Integer> pageOrder;

    private static final Comparator<LauncherItem> POSITION = new Comparator<LauncherItem>() {
        @Override
        public int compare(LauncherItem a, LauncherItem b) {
            int byPlace = Integer.compare(primary(a.place), primary(b.place));
            if (byPlace != 0) return byPlace;
            return Integer.compare(secondary(a.place), secondary(b.place));
        }
    };

    private ItemSnapshot(@NonNull List<LauncherItem> items, @NonNull List<Integer> pageOrder) {
        for (LauncherItem item : items) {
            if (byId.put(item.id, item) != null) {
                throw new IllegalArgumentException("duplicate item id " + item.id);
            }
            List<LauncherItem> list = children.get(item.container());
            if (list == null) children.put(item.container(), list = new ArrayList<>());
            list.add(item);
        }
        for (List<LauncherItem> list : children.values()) Collections.sort(list, POSITION);
        this.pageOrder = Collections.unmodifiableList(new ArrayList<>(pageOrder));
    }

    /** A snapshot of {@code items}; ids must be unique. */
    @NonNull
    public static ItemSnapshot of(@NonNull List<LauncherItem> items, @NonNull List<Integer> pageOrder) {
        return new ItemSnapshot(items, pageOrder);
    }

    @Nullable public LauncherItem get(int id) { return byId.get(id); }

    /** Every item, in the order it was given. */
    @NonNull public List<LauncherItem> items() { return new ArrayList<>(byId.values()); }

    /** The Home page ids in the wall's order. */
    @NonNull public List<Integer> pageOrder() { return pageOrder; }

    /** What stands in {@code container}, in its order; empty when nothing does. */
    @NonNull
    public List<LauncherItem> children(@NonNull Container container) {
        List<LauncherItem> list = children.get(container);
        return list == null ? Collections.<LauncherItem>emptyList() : Collections.unmodifiableList(list);
    }

    /** A folder's members in order. */
    @NonNull
    public List<LauncherItem> members(int folderId) {
        return children(Container.folder(folderId));
    }

    private static int primary(@NonNull Place place) {
        if (place instanceof Place.HomePage) return ((Place.HomePage) place).cellY;
        if (place instanceof Place.Dock) return ((Place.Dock) place).rank;
        if (place instanceof Place.Folder) return ((Place.Folder) place).rank;
        return 0;
    }

    private static int secondary(@NonNull Place place) {
        return place instanceof Place.HomePage ? ((Place.HomePage) place).cellX : 0;
    }
}
