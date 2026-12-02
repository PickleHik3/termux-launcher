package com.termux.app.launcher.widget;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.items.ItemKind;
import com.termux.app.launcher.items.ItemSnapshot;
import com.termux.app.launcher.items.ItemVersions;
import com.termux.app.launcher.items.ItemWriter;
import com.termux.app.launcher.items.LauncherItem;
import com.termux.app.launcher.items.Place;
import com.termux.app.launcher.model.AppRef;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@link ItemWriter}'s Home until the one store exists (spec section 9, step 3b): Home's records in
 * {@link LauncherWidgetRepository}, read as items on Home pages and in Home folders and written
 * back as records.
 *
 * <p>An item goes by its record's key; a member of a folder, which has no key of its own in the
 * store, goes by an id this keeps for its folder and app for as long as the process lives, and an
 * item the writer made (a folder from a merge, an app taken out of a folder) keeps the id the writer
 * gave it while its record takes a key from the store. A new item standing exactly where a record
 * the same write took away stood takes that record's key, as the store's own merge and dissolve
 * did (a folder keeps its first app's key, a dissolved folder's last app the folder's).
 *
 * <p>Page places name the page by its id. An item put back onto a page that went since, or onto
 * cells taken since, goes where {@link HomeItemUndo} sends it: its page back in its old place, the
 * nearest free cell, or where a new Home item would go.
 */
public final class HomeItemBackend implements ItemWriter.Backend {

    /** Below the dock's ids and far below the store's own keys, so none of them ever meet. */
    private static final int FIRST_ID = -1_500_000_000;

    @NonNull private final LauncherWidgetRepository repository;
    @NonNull private final ItemVersions versions = new ItemVersions();
    /** Folder members by their folder's key and app ({@link #memberKey}). */
    @NonNull private final Map<String, Integer> memberIds = new HashMap<>();
    /** The writer's own ids for records, by record key, and back. */
    @NonNull private final Map<Integer, Integer> itemOfKey = new HashMap<>();
    @NonNull private final Map<Integer, Integer> keyOfItem = new HashMap<>();
    /**
     * How many writes back a record this took off Home is kept for an Undo: the one held Undo
     * undoes one command, or a carry out of a folder (taken out, then put down) as one step.
     * Older records, and the keys they went by, are let go, so what is kept never outgrows what
     * those writes took.
     */
    static final int KEPT_WRITES = 2;

    /**
     * Every record on Home as last read, by its key, and the records {@link #left} keeps, so one
     * taken away can be put back whole. Rebuilt on every read.
     */
    @NonNull private final Map<Integer, LauncherWidgetRecord> seen = new HashMap<>();
    /** Where each page id stood when last read, so a page that went can come back there. */
    @NonNull private final Map<Integer, Integer> lastIndex = new HashMap<>();
    /**
     * Records this took off Home in the last {@link #KEPT_WRITES} writes, by the item id they went
     * by, so an Undo puts them back whole.
     */
    @NonNull private final Map<Integer, LauncherWidgetRecord> left = new HashMap<>();
    /** The write each of {@link #left} was taken off in. */
    @NonNull private final Map<Integer, Integer> leftAt = new HashMap<>();
    /**
     * Keys this took off Home in the last {@link #KEPT_WRITES} writes, with the write: the store
     * may give one to a new record, which then goes by a fresh id, so the Undo of the removal
     * never takes it for the item it put back.
     */
    @NonNull private final Map<Integer, Integer> released = new HashMap<>();
    /** The writes so far. */
    private int writes;
    private int nextId = FIRST_ID;

    public HomeItemBackend(@NonNull LauncherWidgetRepository repository) {
        this.repository = repository;
    }

    @Override
    public int newId() {
        return nextId--;
    }

    /** The item id the record keyed {@code key} goes by. */
    public int itemIdOf(int key) {
        Integer id = itemOfKey.get(key);
        return id == null ? key : id;
    }

    /** The record key item {@code id} is stored under (the id itself for a record read as is). */
    public int keyOf(int id) {
        Integer key = keyOfItem.get(id);
        return key == null ? id : key;
    }

    /** The id of the member {@code app} of the folder keyed {@code folderKey}, or 0 if unread. */
    public int memberIdOf(int folderKey, @NonNull String stableId) {
        Integer id = memberIds.get(memberKey(folderKey, stableId));
        return id == null ? 0 : id;
    }

    /** The place of a page cell, page {@code page} by index. */
    @NonNull
    public Place.HomePage place(int page, @NonNull WidgetCellRect cell) {
        return new Place.HomePage(repository.pageIdAt(page), cell.left, cell.top,
            cell.columnSpan(), cell.rowSpan());
    }

    // ---- reading -----------------------------------------------------------------------------------

    @NonNull
    @Override
    public ItemSnapshot read() {
        List<Integer> pageIds = repository.pageIds();
        for (int i = 0; i < pageIds.size(); i++) lastIndex.put(pageIds.get(i), i);
        seen.clear();
        List<LauncherItem> items = new ArrayList<>();
        Map<String, Integer> members = new HashMap<>();
        for (LauncherWidgetRecord record : repository.records()) {
            if (record.page < 0 || record.page >= pageIds.size()) continue;
            if (released.remove(record.appWidgetId) != null
                    && !itemOfKey.containsKey(record.appWidgetId)) {
                alias(newId(), record.appWidgetId);
            }
            seen.put(record.appWidgetId, record);
            int id = itemIdOf(record.appWidgetId);
            Place.HomePage place = new Place.HomePage(pageIds.get(record.page), record.cell.left,
                record.cell.top, record.cell.columnSpan(), record.cell.rowSpan());
            items.add(versions.stamp(itemOf(id, record, place)));
            if (!record.isFolder()) continue;
            List<LauncherWidgetRecord.FolderApp> apps = record.folderApps();
            for (int j = 0; j < apps.size(); j++) {
                LauncherWidgetRecord.FolderApp app = apps.get(j);
                String key = memberKey(record.appWidgetId, app.stableId());
                Integer member = memberIds.get(key);
                if (member == null || members.containsValue(member)) member = newId();
                members.put(key, member);
                items.add(versions.stamp(LauncherItem.builder(member, ItemKind.APP,
                    new Place.Folder(id, j)).app(app.app()).title(app.label).build()));
            }
        }
        memberIds.clear();
        memberIds.putAll(members);
        for (LauncherWidgetRecord record : left.values()) seen.putIfAbsent(record.appWidgetId, record);
        return ItemSnapshot.of(items, pageIds);
    }

    @NonNull
    private static LauncherItem itemOf(int id, @NonNull LauncherWidgetRecord record,
                                       @NonNull Place.HomePage place) {
        switch (record.kind) {
            case APP:
                return LauncherItem.builder(id, ItemKind.APP, place).app(record.appRef())
                    .title(record.appLabel()).build();
            case FOLDER:
                return LauncherItem.builder(id, ItemKind.FOLDER, place).title(record.folderName())
                    .build();
            case SHORTCUT: {
                String shortcut = record.shortcutId();
                return LauncherItem.builder(id, ItemKind.SHORTCUT, place)
                    .shortcut(new LauncherItem.Shortcut(record.provider.getPackageName(),
                        shortcut == null ? "" : shortcut))
                    .profileSerial(record.profileSerial).build();
            }
            default:
                return LauncherItem.builder(id, ItemKind.WIDGET, place)
                    .widget(new LauncherItem.Widget(record.appWidgetId,
                        record.provider.flattenToString(), record.builtinKind, record.state.name()))
                    .build();
        }
    }

    // ---- writing -----------------------------------------------------------------------------------

    @Override
    public boolean write(@NonNull ItemSnapshot before, @NonNull ItemSnapshot after) {
        Map<Integer, LauncherItem> was = topLevel(before);
        Map<Integer, LauncherItem> now = topLevel(after);
        List<Integer> pageIds = repository.pageIds();
        // What goes: records whose items left Home's pages (into a folder, or for good).
        Map<Integer, LauncherWidgetRecord> gone = new LinkedHashMap<>();
        for (LauncherItem item : was.values()) {
            if (now.containsKey(item.id)) continue;
            LauncherWidgetRecord record = seen.get(keyOf(item.id));
            if (record != null) {
                gone.put(record.appWidgetId, record);
            }
        }
        // What is put: every item on a page that changed, or whose folder's members did.
        List<LauncherItem> changed = new ArrayList<>();
        for (LauncherItem item : now.values()) {
            LauncherItem old = was.get(item.id);
            if (old != null && old.equals(item)
                    && members(before, item.id).equals(members(after, item.id))) continue;
            changed.add(item);
        }
        Map<Integer, Integer> keys = new HashMap<>();
        List<LauncherWidgetRecord> put = new ArrayList<>();
        List<HomeItemUndo.Snapshot> homeless = new ArrayList<>();
        Map<Integer, LauncherWidgetRecord> next = new LinkedHashMap<>();
        for (LauncherWidgetRecord record : repository.records()) next.put(record.appWidgetId, record);
        for (Integer key : gone.keySet()) next.remove(key);
        // Every changed item leaves its cells first, so items moved together may take each other's.
        for (LauncherItem item : changed) {
            int key = keyFor(item, (Place.HomePage) item.place, was, gone, keys);
            keys.put(item.id, key);
            next.remove(key);
        }
        for (LauncherItem item : changed) {
            Place.HomePage place = (Place.HomePage) item.place;
            int key = keys.get(item.id);
            int page = pageIds.indexOf(place.pageId);
            int stood = page >= 0 ? page : lastIndex.containsKey(place.pageId)
                ? lastIndex.get(place.pageId) : pageIds.size();
            LauncherWidgetRecord record = recordOf(item, key, cellOf(place), stood,
                members(after, item.id));
            if (record == null) return false;
            if (page < 0 || overlapsAny(next.values(), record)) {
                homeless.add(new HomeItemUndo.Snapshot(record, page < 0));
            } else {
                next.put(key, record);
                put.add(record);
            }
        }
        // Every homeless item is placed before anything is written, so one with nowhere to go
        // refuses the whole write and nothing changes.
        int pageCount = repository.pageCount();
        List<int[]> pageMoves = new ArrayList<>();
        if (!homeless.isEmpty()) {
            pageCount = placeHomeless(homeless, next, keys, put, pageCount, pageMoves);
            if (pageCount < 0) return false;
        }
        if (!gone.isEmpty() || !put.isEmpty()) {
            if (!repository.replaceRecords(gone.keySet(), put, pageCount)) return false;
        }
        // A page that came back with its item was added after the last; it goes where it stood.
        for (int[] move : pageMoves) repository.movePage(move[0], move[1]);
        writes++;
        for (LauncherItem item : was.values()) {
            if (now.containsKey(item.id)) continue;
            LauncherWidgetRecord record = gone.get(keyOf(item.id));
            if (record == null) continue;
            left.put(item.id, record);
            leftAt.put(item.id, writes);
        }
        for (Integer key : gone.keySet()) {
            Integer item = itemOfKey.remove(key);
            if (item != null) keyOfItem.remove(item);
            released.put(key, writes);
        }
        for (Map.Entry<Integer, Integer> entry : keys.entrySet()) {
            released.remove(entry.getValue());
            left.remove(entry.getKey());
            leftAt.remove(entry.getKey());
        }
        forgetOlderThan(writes - KEPT_WRITES);
        for (Map.Entry<Integer, Integer> entry : keys.entrySet()) alias(entry.getKey(), entry.getValue());
        rekeyMembers(after, keys);
        versions.wrote(after);
        return true;
    }

    /**
     * Places {@code homeless} as {@link HomeItemUndo#plan} would one by one, on Home as it will be
     * after this write ({@code next}): each record goes into {@code put} and {@code next}, its item
     * into {@code keys}, a page it brings back is added after the last and its move to where it
     * stood into {@code pageMoves}. The page count after, or -1, with nothing placed for good, when
     * one of them has nowhere to go.
     */
    private int placeHomeless(@NonNull List<HomeItemUndo.Snapshot> homeless,
                              @NonNull Map<Integer, LauncherWidgetRecord> next,
                              @NonNull Map<Integer, Integer> keys,
                              @NonNull List<LauncherWidgetRecord> put, int pageCount,
                              @NonNull List<int[]> pageMoves) {
        WidgetGridDefinition grid = repository.gridDefinition();
        List<LauncherWidgetRecord> placed = new ArrayList<>();
        Map<Integer, Integer> placedKeys = new HashMap<>();
        HomeItemPlacementPolicy.Pages pages = page -> {
            List<LauncherWidgetRecord> out = new ArrayList<>();
            for (LauncherWidgetRecord record : next.values()) if (record.page == page) out.add(record);
            for (LauncherWidgetRecord record : placed) if (record.page == page) out.add(record);
            return out;
        };
        int fresh = repository.allocateBuiltinId() - keys.size();
        int count = pageCount;
        for (HomeItemUndo.Snapshot snapshot : homeless) {
            HomeItemUndo.Plan plan = HomeItemUndo.plan(snapshot, grid, count, pages);
            if (plan == null) return -1;
            int own = snapshot.record.appWidgetId;
            boolean taken = next.containsKey(own) || placedKeys.containsValue(own);
            int key = taken ? fresh-- : own;
            int page = plan.page;
            if (plan.insertsPage || plan.appendsPage) {
                page = count++;
                if (plan.insertsPage) pageMoves.add(new int[] {page, plan.page});
            }
            placed.add(HomeItemUndo.rekeyed(snapshot.record, key).withCell(plan.cell)
                .withPage(page));
            placedKeys.put(itemFor(own, keys), key);
        }
        for (LauncherWidgetRecord record : placed) {
            next.put(record.appWidgetId, record);
            put.add(record);
        }
        keys.putAll(placedKeys);
        return count;
    }

    /** Lets go of what writes up to {@code write} took off Home. */
    private void forgetOlderThan(int write) {
        java.util.Iterator<Map.Entry<Integer, Integer>> taken = leftAt.entrySet().iterator();
        while (taken.hasNext()) {
            Map.Entry<Integer, Integer> entry = taken.next();
            if (entry.getValue() > write) continue;
            left.remove(entry.getKey());
            taken.remove();
        }
        released.values().removeIf(at -> at <= write);
    }

    /** The records and keys kept beyond Home as it stands: what {@link #KEPT_WRITES} bounds. */
    int keptForUndo() {
        return left.size() + released.size();
    }

    /** The key item {@code item} is written under. */
    private int keyFor(@NonNull LauncherItem item, @NonNull Place.HomePage place,
                       @NonNull Map<Integer, LauncherItem> read,
                       @NonNull Map<Integer, LauncherWidgetRecord> gone,
                       @NonNull Map<Integer, Integer> taken) {
        Integer known = keyOfItem.get(item.id);
        if (known != null) return known;
        if (seen.containsKey(item.id) && itemIdOf(item.id) == item.id
                && !taken.containsValue(item.id)
                && (read.containsKey(item.id) || repository.get(item.id) == null)) {
            // Its own key, as it was read, or as it was taken away and is now put back while
            // nothing else has taken that key since.
            return item.id;
        }
        WidgetCellRect cell = cellOf(place);
        for (LauncherWidgetRecord record : gone.values()) {
            if (record.cell.equals(cell) && lastIndex.containsKey(place.pageId)
                    && record.page == lastIndex.get(place.pageId)
                    && !taken.containsValue(record.appWidgetId)) {
                return record.appWidgetId;
            }
        }
        return repository.allocateBuiltinId() - taken.size();
    }

    private int itemFor(int key, @NonNull Map<Integer, Integer> keys) {
        for (Map.Entry<Integer, Integer> entry : keys.entrySet()) {
            if (entry.getValue() == key) return entry.getKey();
        }
        return key;
    }

    private void alias(int item, int key) {
        Integer oldKey = keyOfItem.remove(item);
        if (oldKey != null) itemOfKey.remove(oldKey);
        Integer oldItem = itemOfKey.remove(key);
        if (oldItem != null) keyOfItem.remove(oldItem);
        if (item == key) return;
        keyOfItem.put(item, key);
        itemOfKey.put(key, item);
    }

    /** Members keep their ids under their folder's (perhaps new) key. */
    private void rekeyMembers(@NonNull ItemSnapshot after, @NonNull Map<Integer, Integer> keys) {
        for (LauncherItem item : after.items()) {
            if (item.kind != ItemKind.FOLDER || !(item.place instanceof Place.HomePage)) continue;
            int key = keys.containsKey(item.id) ? keys.get(item.id) : keyOf(item.id);
            for (LauncherItem member : after.members(item.id)) {
                String app = member.appKey();
                if (app != null) memberIds.put(memberKey(key, app), member.id);
            }
        }
    }

    /** {@code item} as a record under {@code key}; null when it cannot be one. */
    @Nullable
    private LauncherWidgetRecord recordOf(@NonNull LauncherItem item, int key,
                                          @NonNull WidgetCellRect cell, int page,
                                          @NonNull List<LauncherItem> members) {
        LauncherWidgetRecord base = left.get(item.id);
        if (base == null) base = seen.get(key);
        // A record put back under a new key (its own was taken since) keeps everything but the key.
        if (base != null) base = HomeItemUndo.rekeyed(base, key);
        switch (item.kind) {
            case APP: {
                AppRef app = item.app();
                if (app == null) return null;
                if (base != null && base.isApp() && base.appRef() != null
                        && app.stableId().equals(base.appRef().stableId())) {
                    return base.withPage(page).withCell(cell);
                }
                Bundle options = new Bundle();
                options.putString(LauncherWidgetRecord.APP_LABEL, item.title == null ? "" : item.title);
                return LauncherWidgetRecord.app(key, app, cell, page, options);
            }
            case FOLDER: {
                List<LauncherWidgetRecord.FolderApp> apps = new ArrayList<>(members.size());
                for (LauncherItem member : members) {
                    AppRef app = member.app();
                    if (app != null) apps.add(new LauncherWidgetRecord.FolderApp(app, member.title));
                }
                String name = item.title == null ? "" : item.title;
                if (base != null && base.isFolder()) {
                    return base.withFolder(name, apps).withPage(page).withCell(cell);
                }
                return LauncherWidgetRecord.folder(key, name, apps, cell, page, null);
            }
            default:
                // A widget, shortcut or built-in keeps its own key or is not put back.
                return base == null || base.appWidgetId != key ? null
                    : base.withPage(page).withCell(cell);
        }
    }

    // ---- helpers -----------------------------------------------------------------------------------

    @NonNull
    private static Map<Integer, LauncherItem> topLevel(@NonNull ItemSnapshot snapshot) {
        Map<Integer, LauncherItem> out = new LinkedHashMap<>();
        for (LauncherItem item : snapshot.items()) {
            if (item.place instanceof Place.HomePage) out.put(item.id, item);
        }
        return out;
    }

    @NonNull
    private static List<LauncherItem> members(@NonNull ItemSnapshot snapshot, int folderId) {
        List<LauncherItem> out = new ArrayList<>();
        for (LauncherItem member : snapshot.members(folderId)) {
            out.add(member.toBuilder().version(0).build());
        }
        return out;
    }

    private static boolean overlapsAny(@NonNull Iterable<LauncherWidgetRecord> records,
                                       @NonNull LauncherWidgetRecord record) {
        for (LauncherWidgetRecord other : records) {
            if (other.appWidgetId != record.appWidgetId && other.page == record.page
                    && overlaps(other.cell, record.cell)) return true;
        }
        return false;
    }

    private static boolean overlaps(@NonNull WidgetCellRect a, @NonNull WidgetCellRect b) {
        return a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom;
    }

    @NonNull
    private static WidgetCellRect cellOf(@NonNull Place.HomePage place) {
        return new WidgetCellRect(place.cellX, place.cellY, place.cellX + place.spanX,
            place.cellY + place.spanY);
    }

    @NonNull
    private static String memberKey(int folderKey, @NonNull String stableId) {
        return folderKey + "/" + stableId;
    }
}
