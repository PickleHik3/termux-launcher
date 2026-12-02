package com.termux.app.launcher.items;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * {@link ItemWriter}'s store until the one store exists (spec section 9, step 3): the dock's pin
 * list in {@link LauncherConfigRepository}, read as items on the dock and in dock folders and
 * written back as pins. Home's records join in step 3b.
 *
 * <p>The pin store has no item ids, so this keeps them: a pin keeps the id it was first read
 * under for as long as the process lives, by its key (an app's stable id, a folder's id, a member's
 * folder and app), and every write re-keys the ids from what it wrote, so an item keeps its id when
 * it moves between the dock and a folder. A pin some other path wrote (v1's dock, the pinned-apps
 * editor) takes a fresh id when it is first read.
 *
 * <p>A folder this backend brought into the store (moved in from Home, or made by a merge) is
 * marked {@link PinnedFolderItem#dockOnly} there; when it later leaves the dock it leaves the store
 * too, as the Undo of a move from Home did before, after a restart as before one. A folder the
 * store already held keeps its drawer entity when it leaves the dock, as today.
 */
public final class LegacyItemBackend implements ItemWriter.Backend {

    /** The pin store, as this backend uses it. */
    public interface PinStore {
        @NonNull List<PinnedItem> load();

        /** Writes the dock's pins; false when the store refused. */
        boolean save(@NonNull List<PinnedItem> pins);

        /** Whether the store holds folder {@code folderId} (on the dock or only in the drawer). */
        boolean holdsFolder(@NonNull String folderId);

        /** Takes folder {@code folderId} out of the store altogether. */
        void dropFolder(@NonNull String folderId);
    }

    /** The extra a dock folder item carries its pin-store id under. */
    public static final String FOLDER_ID = "legacy.pinFolderId";
    /** The extra a dock folder item carries its drawer anchor under (absent: automatic). */
    public static final String DRAWER_ANCHOR = "legacy.pinDrawerAnchor";

    /** Far below Home's ids, so the two never meet before the one store assigns them all. */
    private static final int FIRST_ID = -1_000_000_000;

    @Nullable private static LegacyItemBackend sDock;

    /** The app's one backend over the dock's pin store. */
    @NonNull
    public static synchronized LegacyItemBackend dock(@NonNull Context context) {
        if (sDock == null) sDock = new LegacyItemBackend(repositoryStore(
            LauncherConfigRepository.getInstance(context.getApplicationContext())));
        return sDock;
    }

    @NonNull
    static PinStore repositoryStore(@NonNull LauncherConfigRepository repository) {
        return new PinStore() {
            @NonNull @Override public List<PinnedItem> load() {
                return repository.loadPinnedItems();
            }

            @Override public boolean save(@NonNull List<PinnedItem> pins) {
                repository.savePinnedItems(pins);
                return true;
            }

            @Override public boolean holdsFolder(@NonNull String folderId) {
                return repository.loadSnapshot().folders.containsKey(folderId);
            }

            @Override public void dropFolder(@NonNull String folderId) {
                repository.dissolveFolder(repository.loadSnapshot().revision, folderId);
            }
        };
    }

    @NonNull private final PinStore store;
    @NonNull private final Map<String, Integer> idsByKey = new HashMap<>();
    @NonNull private final ItemVersions versions = new ItemVersions();
    private int nextId = FIRST_ID;

    public LegacyItemBackend(@NonNull PinStore store) {
        this.store = store;
    }

    @Override
    public int newId() {
        return nextId--;
    }

    /** The id the pin keyed {@code key} ({@code DeckPins.key}) goes by, or 0 when it is not read yet. */
    public int idOf(@NonNull String key) {
        Integer id = idsByKey.get(key);
        return id == null ? 0 : id;
    }

    /** The key of top-level dock item {@code item}, as {@code DeckPins.key} names its pin. */
    @Nullable
    public static String keyOf(@NonNull LauncherItem item) {
        if (item.kind == ItemKind.APP) return item.appKey();
        String folderId = item.extras.get(FOLDER_ID);
        return item.kind == ItemKind.FOLDER && folderId != null ? folderKey(folderId) : null;
    }

    @NonNull
    @Override
    public ItemSnapshot read() {
        List<PinnedItem> pins = store.load();
        List<LauncherItem> items = new ArrayList<>();
        Set<Integer> used = new HashSet<>();
        for (int i = 0; i < pins.size(); i++) {
            PinnedItem pin = pins.get(i);
            if (pin instanceof PinnedAppItem) {
                PinnedAppItem app = (PinnedAppItem) pin;
                int id = idFor(app.appRef.stableId(), used);
                items.add(appItem(id, app, new Place.Dock(i)));
            } else if (pin instanceof PinnedFolderItem) {
                PinnedFolderItem folder = (PinnedFolderItem) pin;
                String key = folderKey(folder.id);
                int id = idFor(key, used);
                items.add(folderItem(id, folder, new Place.Dock(i)));
                for (int j = 0; j < folder.apps.size(); j++) {
                    PinnedAppItem member = folder.apps.get(j);
                    if (member == null) continue;
                    int memberId = idFor(key + "/" + member.appRef.stableId(), used);
                    items.add(appItem(memberId, member, new Place.Folder(id, j)));
                }
            }
        }
        for (int i = 0; i < items.size(); i++) items.set(i, versions.stamp(items.get(i)));
        return ItemSnapshot.of(items, Collections.<Integer>emptyList());
    }

    @Override
    public boolean write(@NonNull ItemSnapshot before, @NonNull ItemSnapshot after) {
        // The dock's own folders, as the store marks them; one that leaves the dock leaves the store.
        Set<String> dockOnly = new HashSet<>();
        for (PinnedItem pin : store.load()) {
            if (pin instanceof PinnedFolderItem && ((PinnedFolderItem) pin).dockOnly) {
                dockOnly.add(((PinnedFolderItem) pin).id);
            }
        }
        List<PinnedItem> pins = new ArrayList<>();
        Map<String, Integer> keys = new HashMap<>();
        Set<String> folders = new HashSet<>();
        for (LauncherItem item : after.children(Container.DOCK)) {
            if (item.kind == ItemKind.APP) {
                pins.add(pinOf(item));
                keys.put(item.appKey(), item.id);
            } else if (item.kind == ItemKind.FOLDER) {
                PinnedFolderItem folder = folderOf(item, after.members(item.id));
                folder.dockOnly = dockOnly.contains(folder.id) || !store.holdsFolder(folder.id);
                folders.add(folder.id);
                pins.add(folder);
                String key = folderKey(folder.id);
                keys.put(key, item.id);
                List<LauncherItem> members = after.members(item.id);
                for (LauncherItem member : members) keys.put(key + "/" + member.appKey(), member.id);
            }
        }
        if (!store.save(pins)) return false;
        for (String folderId : dockOnly) {
            if (!folders.contains(folderId)) store.dropFolder(folderId);
        }
        idsByKey.clear();
        idsByKey.putAll(keys);
        versions.wrote(after);
        return true;
    }

    // ---- pins as items, items as pins ---------------------------------------------------------------

    /** {@code folder} as the items an {@link ItemCommand.Add} puts on the dock at {@code rank}. */
    @NonNull
    public static ItemCommand.Add addFolder(@NonNull PinnedFolderItem folder, int rank) {
        List<LauncherItem> members = new ArrayList<>(folder.apps.size());
        for (PinnedAppItem app : folder.apps) {
            if (app != null) members.add(appItem(0, app, new Place.Folder(0, members.size())));
        }
        return new ItemCommand.Add(folderItem(0, folder, new Place.Dock(rank)), members);
    }

    /** {@code app} as an item at {@code place} (its id taken when it is added). */
    @NonNull
    public static LauncherItem appItem(int id, @NonNull PinnedAppItem app, @NonNull Place place) {
        return LauncherItem.builder(id, ItemKind.APP, place).app(app.appRef)
            .look(new LauncherItem.Look(app.iconOverride, null, null, null, null)).build();
    }

    @NonNull
    private static LauncherItem folderItem(int id, @NonNull PinnedFolderItem folder,
                                           @NonNull Place place) {
        return LauncherItem.builder(id, ItemKind.FOLDER, place).title(folder.title)
            .look(new LauncherItem.Look(null, folder.rows, folder.cols, folder.tintOverrideEnabled,
                folder.tintColor))
            .extra(FOLDER_ID, folder.id)
            .extra(DRAWER_ANCHOR, folder.drawerAnchor)
            .build();
    }

    /** Item {@code item} (an app) as a pin. */
    @NonNull
    public static PinnedAppItem pinOf(@NonNull LauncherItem item) {
        return new PinnedAppItem(item.app(), item.look.iconOverride);
    }

    /** Folder item {@code item} with {@code members} as a pin-store folder. */
    @NonNull
    public static PinnedFolderItem folderOf(@NonNull LauncherItem item,
                                            @NonNull List<LauncherItem> members) {
        String id = item.extras.get(FOLDER_ID);
        PinnedFolderItem folder = new PinnedFolderItem(
            id == null || id.isEmpty() ? UUID.randomUUID().toString() : id,
            item.title == null ? "" : item.title);
        LauncherItem.Look look = item.look;
        if (look.rows != null) folder.rows = look.rows;
        if (look.cols != null) folder.cols = look.cols;
        if (look.tintOverrideEnabled != null) folder.tintOverrideEnabled = look.tintOverrideEnabled;
        if (look.tintColor != null) folder.tintColor = look.tintColor;
        folder.drawerAnchor = item.extras.get(DRAWER_ANCHOR);
        for (LauncherItem member : members) {
            if (member.kind == ItemKind.APP) folder.apps.add(pinOf(member));
        }
        return folder;
    }

    @NonNull
    private static String folderKey(@NonNull String folderId) {
        return "folder:" + folderId;
    }

    private int idFor(@NonNull String key, @NonNull Set<Integer> used) {
        Integer id = idsByKey.get(key);
        if (id == null || !used.add(id)) {
            id = newId();
            used.add(id);
            idsByKey.put(key, id);
        }
        return id;
    }
}
