package com.termux.app.launcher.widget;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.widget.builtin.BuiltinWidgetRows;
import com.termux.app.launcher.widget.builtin.WidgetOwnGlass;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * All that stands on Home's pages at one moment, as the phone is held upright: read off Home, put on it in one save, and
 * written as a text that is the same for the same Home. What Android tells a widget about its size is not of it, nor what a
 * widget keeps for itself.
 */
public final class HomeArrangement {

    /** One page of Home and what is on it. */
    public static final class Page {
        /** Its id on the wall; 0 for one that is to be made. */
        public final int id;
        /** What the user calls it, or null. */
        @Nullable public final String name;
        /** Whether Home opens on it. */
        public final boolean opens;
        @NonNull public final List<LauncherWidgetRecord> items;

        public Page(int id, @Nullable String name, boolean opens, @NonNull List<LauncherWidgetRecord> items) {
            this.id = id;
            this.name = name;
            this.opens = opens;
            List<LauncherWidgetRecord> sorted = new ArrayList<>(items);
            sorted.sort(Comparator.comparingInt((LauncherWidgetRecord item) -> item.cell.top).thenComparingInt(item -> item.cell.left));
            this.items = java.util.Collections.unmodifiableList(sorted);
        }
    }

    @NonNull public final WidgetGridDefinition grid;
    @NonNull public final List<Page> pages;

    public HomeArrangement(@NonNull WidgetGridDefinition grid, @NonNull List<Page> pages) {
        this.grid = grid;
        this.pages = java.util.Collections.unmodifiableList(new ArrayList<>(pages));
    }

    /** {@code home} as it stands. */
    @NonNull
    public static HomeArrangement of(@NonNull LauncherWidgetRepository home) {
        WidgetGridDefinition aside = home.gridKeptAside();
        if (aside == null) return standing(home, home, home.gridDefinition());
        HomeArrangement[] read = new HomeArrangement[1];
        // A copy, as turning it upright writes.
        LauncherWidgetRepository copy = home.copy();
        if (!copy.inKept(() -> (read[0] = standing(copy, home, aside)) != null)) return standing(home, home, home.gridDefinition());
        return read[0];
    }

    /** What is on {@code home}, whose pages {@code known} knows by name. */
    @NonNull
    private static HomeArrangement standing(@NonNull LauncherWidgetRepository home, @NonNull LauncherWidgetRepository known, @NonNull WidgetGridDefinition grid) {
        List<Page> pages = new ArrayList<>();
        List<Integer> ids = home.pageIds();
        for (int i = 0; i < ids.size(); i++) pages.add(new Page(ids.get(i), known.pageName(ids.get(i)), known.opensOn(ids.get(i)), home.recordsOnPage(i)));
        return new HomeArrangement(grid, pages);
    }

    /** What is on it, by key. */
    @NonNull
    public Map<Integer, LauncherWidgetRecord> items() {
        Map<Integer, LauncherWidgetRecord> items = new LinkedHashMap<>();
        for (int i = 0; i < pages.size(); i++) for (LauncherWidgetRecord item : pages.get(i).items) items.put(item.appWidgetId, item.withPage(i));
        return items;
    }

    /**
     * Has {@code home} hold this and nothing else, in one save of its items. An item under a key that something else took since gets
     * another one, and a widget of an app that Android no longer knows here is left out. False, with Home as it was, where
     * the store refuses or a widget is being added.
     */
    boolean putOn(@NonNull LauncherWidgetRepository home) {
        return home.pending() == null && home.inKept(() -> put(home));
    }

    private boolean put(@NonNull LauncherWidgetRepository home) {
        // A page that is gone is the same one again, with the look it had.
        List<Integer> again = new ArrayList<>();
        for (Page page : pages) if (page.id > 0 && !home.pageIds().contains(page.id) && home.remakePage(page.id)) again.add(page.id);
        if (!putItems(home)) {
            home.dropPages(again);
            return false;
        }
        return true;
    }

    private boolean putItems(@NonNull LauncherWidgetRepository home) {
        Map<Integer, LauncherWidgetRecord> put = new LinkedHashMap<>();
        Set<Integer> waiting = home.releasing();
        int fresh = Math.min(home.allocateBuiltinId(), lowest() - 1);
        for (LauncherWidgetRecord item : items().values()) {
            LauncherWidgetRecord now = home.get(item.appWidgetId);
            if (now != null && isSame(now, item)) item = onto(now, item);
            else if (item.hasPlatformId() && (now != null || !waiting.contains(item.appWidgetId))) continue;
            else if (now != null) item = item.withId(fresh--);
            put.put(item.appWidgetId, item);
        }
        // Its own grid first, so nothing is squeezed for one that a setting is about to change.
        if (!home.setGridDefinition(grid)) return false;
        List<Integer> standing = home.pageIds(), order = new ArrayList<>();
        Set<Integer> own = new HashSet<>();
        int made = -1;
        for (Page page : pages) {
            boolean stands = standing.contains(page.id) && !order.contains(page.id);
            if (page.items.isEmpty() && pages.size() > 1) own.add(order.size());
            order.add(stands ? page.id : made--);
        }
        for (int id : standing) if (!order.contains(id)) order.add(id);
        List<Integer> gone = new ArrayList<>();
        for (LauncherWidgetRecord now : home.records()) if (!put.containsKey(now.appWidgetId)) gone.add(now.appWidgetId);
        if (!home.restoreLayout(gone, put.values(), order, own)) return false;
        List<Integer> stand = home.pageIds();
        home.trimEmptyPageIds();
        for (int i = 0; i < pages.size(); i++) {
            if (home.pageIds().contains(stand.get(i))) home.dressPage(stand.get(i), pages.get(i).name, pages.get(i).opens);
        }
        return true;
    }

    /** Whether {@code item}, under the key of {@code now}, is that very thing, wherever it stands. */
    static boolean isSame(@NonNull LauncherWidgetRecord now, @NonNull LauncherWidgetRecord item) {
        return now.kind == item.kind && now.provider.equals(item.provider) && now.profileSerial == item.profileSerial;
    }

    /** {@code now}, which is the same thing, where and how {@code item} is. */
    @NonNull
    private static LauncherWidgetRecord onto(@NonNull LauncherWidgetRecord now, @NonNull LauncherWidgetRecord item) {
        if (now.hasPlatformId()) return now.withCell(item.cell).withPage(item.page);
        if (now.isBuiltin()) return now.withCell(item.cell).withPage(item.page).withSizeOptions(settings(now.sizeOptions(), item.sizeOptions()));
        return item;
    }

    /** {@code now}'s settings with what the widget's card changes as {@code said} has it; the widget's own stay. */
    @NonNull
    static Bundle settings(@NonNull Bundle now, @NonNull Bundle said) {
        return BuiltinWidgetRows.restored(WidgetOwnGlass.withOpacity(now, WidgetOwnGlass.opacityOf(said)), said);
    }

    private int lowest() {
        int lowest = 0;
        for (int key : items().keySet()) lowest = Math.min(lowest, key);
        return lowest;
    }

    // ---- as text ----

    @NonNull
    public String text() {
        try {
            JSONArray on = new JSONArray();
            for (Page page : pages) {
                JSONArray items = new JSONArray();
                for (LauncherWidgetRecord item : page.items) items.put(LauncherWidgetRepository.encodeRecord(plain(item), true));
                JSONObject each = new JSONObject().put("id", page.id);
                if (page.name != null) each.put("name", page.name);
                if (page.opens) each.put("opens", true);
                on.put(each.put("items", items));
            }
            return new JSONObject().put("columns", grid.columns).put("rows", grid.rows).put("pages", on).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** {@code item} without what changes by itself. */
    @NonNull
    private static LauncherWidgetRecord plain(@NonNull LauncherWidgetRecord item) {
        LauncherWidgetRecord plain = item.withPage(0).withRenderFailure(null).withState(LauncherWidgetRecord.State.ACTIVE);
        if (item.hasPlatformId()) return plain.withSizeOptions(new Bundle());
        return item.isBuiltin() ? plain.withSizeOptions(settings(new Bundle(), item.sizeOptions())) : plain;
    }

    /** What {@link #text} wrote. */
    @NonNull
    public static HomeArrangement read(@NonNull String text) throws JSONException {
        JSONObject said = new JSONObject(text);
        JSONArray on = said.getJSONArray("pages");
        List<Page> pages = new ArrayList<>();
        try {
            for (int i = 0; i < on.length(); i++) {
                JSONObject page = on.getJSONObject(i);
                JSONArray each = page.getJSONArray("items");
                List<LauncherWidgetRecord> items = new ArrayList<>();
                for (int j = 0; j < each.length(); j++) {
                    LauncherWidgetRecord item = LauncherWidgetRepository.decodeRecord(each.getJSONObject(j), true, 0, 0);
                    if (item != null) items.add(item);
                }
                pages.add(new Page(page.getInt("id"), page.has("name") ? page.getString("name") : null, page.optBoolean("opens"), items));
            }
            if (pages.isEmpty()) throw new JSONException("Home has a page at least");
            return new HomeArrangement(new WidgetGridDefinition(said.getInt("rows"), said.getInt("columns")), pages);
        } catch (IllegalArgumentException e) {
            throw new JSONException(String.valueOf(e.getMessage()));
        }
    }

    /** The widgets of other apps that {@code texts} name. */
    @NonNull
    public static Collection<Integer> widgetsIn(@NonNull Collection<String> texts) {
        Collection<Integer> ids = new TreeSet<>();
        for (String text : texts) {
            try {
                for (LauncherWidgetRecord item : read(text).items().values()) if (item.hasPlatformId()) ids.add(item.appWidgetId);
            } catch (JSONException e) {
                // It puts nothing back either.
            }
        }
        return ids;
    }

    /** What is otherwise in {@code after}: keys that came, that went, and that stand elsewhere or hold something else. */
    public void to(@NonNull HomeArrangement after, @NonNull Collection<Integer> came, @NonNull Collection<Integer> went, @NonNull Collection<Integer> changed) {
        Map<Integer, LauncherWidgetRecord> before = items(), now = after.items();
        for (int key : now.keySet()) {
            LauncherWidgetRecord was = before.get(key), is = now.get(key);
            if (was == null) came.add(key);
            else if (pages.get(was.page).id != after.pages.get(is.page).id || !text(was).equals(text(is))) changed.add(key);
        }
        for (int key : before.keySet()) if (!now.containsKey(key)) went.add(key);
    }

    @Nullable
    private static String text(@NonNull LauncherWidgetRecord item) {
        try {
            return LauncherWidgetRepository.encodeRecord(plain(item), true).toString();
        } catch (JSONException e) {
            return null;
        }
    }
}
