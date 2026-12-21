package com.termux.app.launcher.data;

import androidx.annotation.NonNull;

import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pure folder membership and collapse rules shared by migration, dock and drawer mutations. */
public final class LauncherFolderMutator {
    public enum AppendResult { APPLIED, DUPLICATE, CAPACITY, MISSING }

    private LauncherFolderMutator() {}

    public static boolean append(@NonNull PinnedFolderItem folder,
                                 @NonNull PinnedAppItem app) {
        if (!folder.canAdd(app.appRef)) return false;
        folder.apps.add(app);
        return true;
    }

    /** Appends first, removing the top-level source only after the append succeeds. */
    @NonNull
    public static AppendResult moveTopLevelAppIntoFolder(@NonNull List<PinnedItem> dockItems,
                                                          int sourceIndex,
                                                          @NonNull PinnedFolderItem folder,
                                                          @NonNull PinnedAppItem app) {
        if (sourceIndex < 0 || sourceIndex >= dockItems.size()
            || !(dockItems.get(sourceIndex) instanceof PinnedAppItem)
            || !((PinnedAppItem) dockItems.get(sourceIndex)).appRef.stableId()
                .equals(app.appRef.stableId())) return AppendResult.MISSING;
        if (folder.containsApp(app.appRef)) return AppendResult.DUPLICATE;
        if (folder.apps.size() >= PinnedFolderItem.MAX_APPS) return AppendResult.CAPACITY;
        folder.apps.add(app);
        dockItems.remove(sourceIndex);
        return AppendResult.APPLIED;
    }

    /**
     * Drag-out: removes the identified member from the folder and inserts it as a top-level dock
     * item at {@code insertionIndex}. Callers persist through the repository afterwards, whose
     * {@link #normalize} pass collapses the folder if fewer than two members remain.
     */
    @NonNull
    public static AppendResult moveFolderAppToTopLevel(@NonNull List<PinnedItem> dockItems,
                                                        @NonNull PinnedFolderItem folder,
                                                        @NonNull String memberStableId,
                                                        int insertionIndex) {
        PinnedAppItem member = null;
        for (PinnedAppItem app : folder.apps) {
            if (app != null && memberStableId.equals(app.appRef.stableId())) {
                member = app;
                break;
            }
        }
        if (member == null) return AppendResult.MISSING;
        folder.apps.remove(member);
        int bounded = Math.max(0, Math.min(insertionIndex, dockItems.size()));
        dockItems.add(bounded, member);
        return AppendResult.APPLIED;
    }

    @NonNull
    public static PinnedFolderItem create(@NonNull String id,
                                          @NonNull String title,
                                          @NonNull PinnedAppItem target,
                                          @NonNull PinnedAppItem source) {
        PinnedFolderItem folder = new PinnedFolderItem(id, title);
        append(folder, target);
        append(folder, source);
        return folder;
    }

    /** De-duplicates/caps members, then applies the zero/one-member invariant to every reference. */
    public static void normalize(@NonNull List<PinnedItem> dockItems,
                                 @NonNull LinkedHashMap<String, PinnedFolderItem> folders) {
        for (PinnedFolderItem folder : folders.values()) {
            LinkedHashMap<String, PinnedAppItem> unique = new LinkedHashMap<>();
            for (PinnedAppItem app : folder.apps) {
                if (app == null || app.appRef == null || app.appRef.packageName.isEmpty()) continue;
                if (unique.size() >= PinnedFolderItem.MAX_APPS) break;
                unique.putIfAbsent(app.appRef.stableId(), app);
            }
            folder.apps.clear();
            folder.apps.addAll(unique.values());
        }

        Iterator<Map.Entry<String, PinnedFolderItem>> iterator = folders.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, PinnedFolderItem> entry = iterator.next();
            PinnedFolderItem folder = entry.getValue();
            if (folder.apps.size() >= 2) continue;
            for (int i = dockItems.size() - 1; i >= 0; i--) {
                PinnedItem item = dockItems.get(i);
                if (!(item instanceof PinnedFolderItem)
                    || !entry.getKey().equals(((PinnedFolderItem) item).id)) continue;
                if (folder.apps.isEmpty()) dockItems.remove(i);
                else dockItems.set(i, folder.apps.get(0));
            }
            iterator.remove();
        }
    }
}
