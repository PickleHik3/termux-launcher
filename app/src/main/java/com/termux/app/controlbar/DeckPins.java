package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import androidx.annotation.Nullable;

import com.termux.app.dock.DockDropPolicy;
import com.termux.app.launcher.data.LauncherFolderMutator;
import com.termux.app.launcher.folder.FolderDragOrder;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;

import java.util.ArrayList;
import java.util.List;

/**
 * Writes the App deck's changes into the pin list the dock's store holds (v1's, the one store).
 * The deck shows only the pins it can draw (folders, and apps the catalogue knows), so an index on
 * the deck is not an index in the store: a change made at deck index {@code i} lands next to the
 * pin the deck shows there, and every pin the deck does not show keeps its place. Pure list work;
 * the caller loads the list and saves it back (the store's save dissolves a folder left with one
 * app into that app, in its place).
 *
 * <p>A pin is named by its key: an app's stable id, or {@link #folderKey} of a folder's id.
 */
public final class DeckPins {

    private DeckPins() {}

    private static final String FOLDER_PREFIX = "folder:";

    /** The key a folder's pin goes by: never an app's stable id. */
    @NonNull
    public static String folderKey(@NonNull String folderId) {
        return FOLDER_PREFIX + folderId;
    }

    /** {@code item}'s key: its app's stable id, or its folder's key; null for neither. */
    @Nullable
    public static String key(@Nullable PinnedItem item) {
        if (item instanceof PinnedAppItem) return ((PinnedAppItem) item).appRef.stableId();
        if (item instanceof PinnedFolderItem) return folderKey(((PinnedFolderItem) item).id);
        return null;
    }

    /** Where the top-level pin keyed {@code key} (an app's stable id, a folder's key) sits, or -1. */
    public static int indexOf(@NonNull List<PinnedItem> stored, @NonNull String key) {
        for (int i = 0; i < stored.size(); i++) {
            if (key.equals(key(stored.get(i)))) return i;
        }
        return -1;
    }

    /**
     * The store index a pin put at deck index {@code deckIndex} goes to: before the pin the deck
     * shows there, or just after the deck's last pin for an index past them (the end of the store
     * when the deck shows none).
     *
     * @param shown the keys of the pins the deck shows, in order
     */
    public static int storeIndex(@NonNull List<PinnedItem> stored, @NonNull List<String> shown,
                                 int deckIndex) {
        List<String> keys = new ArrayList<>(stored.size());
        for (PinnedItem item : stored) keys.add(key(item));
        return rankOf(keys, shown, deckIndex);
    }

    /**
     * {@link #storeIndex} over the keys of the stored pins in order ({@code stored}): the dock rank
     * a pin put at deck index {@code deckIndex} takes.
     */
    public static int rankOf(@NonNull List<String> stored, @NonNull List<String> shown,
                             int deckIndex) {
        if (deckIndex >= 0 && deckIndex < shown.size()) {
            int at = stored.indexOf(shown.get(deckIndex));
            if (at >= 0) return at;
        }
        for (int i = Math.min(deckIndex, shown.size()) - 1; i >= 0; i--) {
            int at = stored.indexOf(shown.get(i));
            if (at >= 0) return at + 1;
        }
        return stored.size();
    }

    /**
     * Pins {@code pin} (an app or a folder) at deck index {@code deckIndex}. False, and nothing
     * changes, when it is a top-level pin already (the same app, or a folder of the same id).
     */
    public static boolean insert(@NonNull List<PinnedItem> stored, @NonNull List<String> shown,
                                 int deckIndex, @NonNull PinnedItem pin) {
        String key = key(pin);
        if (key == null || indexOf(stored, key) >= 0) return false;
        stored.add(storeIndex(stored, shown, deckIndex), pin);
        return true;
    }

    /**
     * Moves the pin the deck shows at {@code from} so the deck shows it at {@code to}, counted in
     * the deck once it has left {@code from}. False when nothing moved.
     */
    public static boolean move(@NonNull List<PinnedItem> stored, @NonNull List<String> shown,
                               int from, int to) {
        if (from < 0 || from >= shown.size() || to < 0 || to >= shown.size() || from == to) return false;
        String id = shown.get(from);
        int at = indexOf(stored, id);
        if (at < 0) return false;
        PinnedItem pin = stored.remove(at);
        List<String> rest = new ArrayList<>(shown);
        rest.remove(from);
        stored.add(storeIndex(stored, rest, to), pin);
        return true;
    }

    /** Takes the top-level pin keyed {@code key} out; where it was, or -1 when it was not there. */
    public static int remove(@NonNull List<PinnedItem> stored, @NonNull String key) {
        int at = indexOf(stored, key);
        if (at >= 0) stored.remove(at);
        return at;
    }

    /** The Undo of {@link #remove}: back at {@code index}, unless it is back already. */
    public static boolean restore(@NonNull List<PinnedItem> stored, @NonNull PinnedItem pin,
                                  int index) {
        String key = key(pin);
        if (key == null || indexOf(stored, key) >= 0) return false;
        stored.add(DockDropPolicy.restoreIndex(index, stored.size()), pin);
        return true;
    }

    /**
     * Puts {@code app} into the pin keyed {@code targetKey}: onto an app, the two become one folder
     * in the target's place (the target first, as Home's folders and v1's dock row make them);
     * onto a folder, it joins at the end. A top-level pin of the same app (one lifted off the
     * deck) leaves its own place in the same change. Nothing changes unless the answer is
     * {@link LauncherFolderMutator.AppendResult#APPLIED}.
     *
     * @param newFolderId the id a new folder takes
     * @param title       the name a new folder takes
     */
    @NonNull
    public static LauncherFolderMutator.AppendResult merge(@NonNull List<PinnedItem> stored,
                                                           @NonNull String targetKey,
                                                           @NonNull PinnedAppItem app,
                                                           @NonNull String newFolderId,
                                                           @NonNull String title) {
        String appKey = app.appRef.stableId();
        if (appKey.equals(targetKey)) return LauncherFolderMutator.AppendResult.DUPLICATE;
        int at = indexOf(stored, targetKey);
        if (at < 0) return LauncherFolderMutator.AppendResult.MISSING;
        PinnedItem target = stored.get(at);
        if (target instanceof PinnedFolderItem) {
            PinnedFolderItem folder = (PinnedFolderItem) target;
            if (folder.containsApp(app.appRef)) return LauncherFolderMutator.AppendResult.DUPLICATE;
            if (folder.apps.size() >= PinnedFolderItem.MAX_APPS)
                return LauncherFolderMutator.AppendResult.CAPACITY;
            folder.apps.add(app);
        } else if (target instanceof PinnedAppItem) {
            PinnedFolderItem folder = new PinnedFolderItem(newFolderId, title);
            folder.apps.add((PinnedAppItem) target);
            folder.apps.add(app);
            stored.set(at, folder);
        } else {
            return LauncherFolderMutator.AppendResult.MISSING;
        }
        remove(stored, appKey);
        return LauncherFolderMutator.AppendResult.APPLIED;
    }

    /** Whether pin {@code target} can take {@code app} as a folder ({@link #merge}). */
    public static boolean canMerge(@Nullable PinnedItem target, @NonNull PinnedAppItem app) {
        if (target instanceof PinnedFolderItem) return ((PinnedFolderItem) target).canAdd(app.appRef);
        return target instanceof PinnedAppItem
            && !((PinnedAppItem) target).appRef.stableId().equals(app.appRef.stableId());
    }

    // ---- an app inside a dock folder ---------------------------------------------------------------

    /** The dock folder {@code folderId} as a top-level pin of {@code stored}, or null. */
    @Nullable
    public static PinnedFolderItem folder(@NonNull List<PinnedItem> stored, @NonNull String folderId) {
        int at = indexOf(stored, folderKey(folderId));
        return at < 0 ? null : (PinnedFolderItem) stored.get(at);
    }

    /** Where app {@code stableId} sits in {@code folder}, or -1. */
    public static int memberIndex(@NonNull PinnedFolderItem folder, @NonNull String stableId) {
        for (int i = 0; i < folder.apps.size(); i++) {
            PinnedAppItem app = folder.apps.get(i);
            if (app != null && stableId.equals(app.appRef.stableId())) return i;
        }
        return -1;
    }

    /**
     * Moves app {@code stableId} to slot {@code to} of folder {@code folderId}, the apps between
     * closing up ({@link FolderDragOrder#move}). False when nothing moved.
     */
    public static boolean moveInFolder(@NonNull List<PinnedItem> stored, @NonNull String folderId,
                                       @NonNull String stableId, int to) {
        PinnedFolderItem folder = folder(stored, folderId);
        if (folder == null) return false;
        return FolderDragOrder.move(folder.apps, memberIndex(folder, stableId), to);
    }

    /**
     * Takes app {@code stableId} out of folder {@code folderId}: the app, or null when the folder
     * does not hold it. The store's save dissolves a folder left with one app.
     */
    @Nullable
    public static PinnedAppItem takeFromFolder(@NonNull List<PinnedItem> stored,
                                               @NonNull String folderId, @NonNull String stableId) {
        PinnedFolderItem folder = folder(stored, folderId);
        int at = folder == null ? -1 : memberIndex(folder, stableId);
        return at < 0 ? null : folder.apps.remove(at);
    }

    /** A copy of {@code folder} to put back later: its shape and its apps as they are now. */
    @NonNull
    public static PinnedFolderItem snapshot(@NonNull PinnedFolderItem folder) {
        PinnedFolderItem copy = new PinnedFolderItem(folder.id, folder.title);
        copy.rows = folder.rows;
        copy.cols = folder.cols;
        copy.tintOverrideEnabled = folder.tintOverrideEnabled;
        copy.tintColor = folder.tintColor;
        copy.drawerAnchor = folder.drawerAnchor;
        copy.dockOnly = folder.dockOnly;
        copy.apps.addAll(folder.apps);
        return copy;
    }

    /**
     * Puts {@code member}, taken out of {@code before} (its {@link #snapshot}, standing at store
     * index {@code folderIndex}) from slot {@code memberIndex}, back into it: into the folder when
     * it is still there; into the folder made again, in the place of the one app it dissolved
     * into; else, the folder gone, back on the dock in the folder's place. False when the app is
     * on the dock or in that folder already.
     */
    public static boolean putBack(@NonNull List<PinnedItem> stored, @NonNull PinnedFolderItem before,
                                  int folderIndex, @NonNull PinnedAppItem member, int memberIndex) {
        String id = member.appRef.stableId();
        if (indexOf(stored, id) >= 0) return false;
        PinnedFolderItem folder = folder(stored, before.id);
        if (folder != null) {
            if (folder.containsApp(member.appRef)) return false;
            folder.apps.add(Math.max(0, Math.min(memberIndex, folder.apps.size())), member);
            return true;
        }
        for (int i = 0; i < stored.size(); i++) {
            PinnedItem item = stored.get(i);
            if (!(item instanceof PinnedAppItem)) continue;
            String survivor = ((PinnedAppItem) item).appRef.stableId();
            if (survivor.equals(id) || memberIndex(before, survivor) < 0) continue;
            PinnedFolderItem again = snapshot(before);
            again.apps.clear();
            for (PinnedAppItem app : before.apps) {
                String key = app.appRef.stableId();
                if (key.equals(id) || key.equals(survivor)) again.apps.add(app);
            }
            if (memberIndex(again, id) < 0) {
                again.apps.add(Math.max(0, Math.min(memberIndex, again.apps.size())), member);
            }
            stored.set(i, again);
            return true;
        }
        stored.add(DockDropPolicy.restoreIndex(folderIndex, stored.size()), member);
        return true;
    }
}
