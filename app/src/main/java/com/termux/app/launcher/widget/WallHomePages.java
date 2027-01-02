package com.termux.app.launcher.widget;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.WallPages;
import com.termux.app.wall.WallPagesStore;

import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;

/**
 * The widget repository's Home pages are the wall's Home pages: it keys what stands on a page by the page's id and asks this
 * owner to add, remove or reorder them. The store tells it back when the pages change by another route.
 */
public class WallHomePages implements LauncherWidgetRepository.HomePageOwner {
    @NonNull private final Supplier<WallPagesStore> store;

    public WallHomePages(@NonNull Supplier<WallPagesStore> store) {
        this.store = store;
    }

    private WallPages pages() {
        return store.get().current();
    }

    @NonNull @Override
    public List<Integer> homePageIds() {
        return pages().homePageIdsForRepository();
    }

    @NonNull @Override
    public List<Integer> addHomePages(int count) {
        List<Integer> before = homePageIds();
        store.get().transform(pages -> pages.withHomeCount(before.size() + count));
        List<Integer> added = homePageIds();
        added.removeAll(before);
        return added;
    }

    @Override
    public void removeHomePages(@NonNull Collection<Integer> ids) {
        List<Integer> held = homePageIds();
        int[] mapping = new int[held.size()];
        int next = 0;
        for (int i = 0; i < mapping.length; i++) mapping[i] = ids.contains(held.get(i)) ? -1 : next++;
        store.get().transform(pages -> pages.withHomeMapping(mapping));
    }

    @Override
    public void reorderHomePages(@NonNull List<Integer> order) {
        List<Integer> held = homePageIds();
        if (held.size() != order.size() || !held.containsAll(order)) return;
        int[] mapping = new int[held.size()];
        for (int i = 0; i < mapping.length; i++) mapping[i] = order.indexOf(held.get(i));
        store.get().transform(pages -> pages.withHomeMapping(mapping));
    }

    @Override
    public boolean remakeHomePage(int id) {
        store.get().transform(pages -> pages.withHomePageAgain(id));
        return homePageIds().contains(id);
    }

    @Nullable @Override
    public String nameOf(int id) {
        WallPages.Page page = pages().homePage(id);
        return page == null ? null : page.name;
    }

    @Override
    public boolean opensOn(int id) {
        return pages().homeId() == id;
    }

    @Override
    public void dressHomePage(int id, @Nullable String name, boolean opens) {
        if (!java.util.Objects.equals(name, nameOf(id))) store.get().edit(pages -> pages.rename(id, name));
        if (opens && !opensOn(id)) store.get().edit(pages -> pages.setHome(id));
    }
}
