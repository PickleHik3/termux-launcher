package com.termux.app.launcher.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedIconOverride;
import com.termux.app.launcher.model.PinnedItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One normalized, revisioned launcher-config read. Folder references share the table instances. */
public final class LauncherConfigSnapshot {
    public final long revision;
    @NonNull public final List<PinnedItem> dockItems;
    @NonNull public final Map<String, PinnedFolderItem> folders;
    @NonNull public final String appIconOverridesJson;
    /**
     * {@link #appIconOverridesJson} parsed, by {@code AppRef.stableId()}: the first entry for an
     * app wins, and maps to null when that entry's override is unusable. Built once per distinct
     * JSON; a catalogue build looks every app up here instead of re-parsing the array per app.
     */
    @NonNull final Map<String, PinnedIconOverride> appIconOverrides;

    LauncherConfigSnapshot(long revision, @NonNull List<PinnedItem> dockItems,
                           @NonNull Map<String, PinnedFolderItem> folders,
                           @NonNull String appIconOverridesJson) {
        this(revision, dockItems, folders, appIconOverridesJson,
            LauncherConfigRepository.parseAppIconOverrides(appIconOverridesJson));
    }

    /** With the overrides already parsed from {@code appIconOverridesJson}, to reuse them. */
    LauncherConfigSnapshot(long revision, @NonNull List<PinnedItem> dockItems,
                           @NonNull Map<String, PinnedFolderItem> folders,
                           @NonNull String appIconOverridesJson,
                           @NonNull Map<String, PinnedIconOverride> appIconOverrides) {
        this.revision = revision;
        this.dockItems = Collections.unmodifiableList(new ArrayList<>(dockItems));
        this.folders = Collections.unmodifiableMap(new LinkedHashMap<>(folders));
        this.appIconOverridesJson = appIconOverridesJson;
        this.appIconOverrides = appIconOverrides;
    }

    /**
     * Every icon this config chooses: the app-wide overrides and each pinned or foldered app's own.
     * Two snapshots with the same signature draw every icon alike, so a change that keeps it (a
     * pin, a folder, a rename) leaves the rendered icons as they are.
     */
    @NonNull
    public String iconSignature() {
        StringBuilder out = new StringBuilder(appIconOverridesJson);
        for (PinnedItem item : dockItems) appendIcons(out, item);
        for (PinnedFolderItem folder : folders.values()) appendIcons(out, folder);
        return out.toString();
    }

    /** The icon packs single apps' icons were chosen from, app-wide or on a pin, into {@code out}. */
    void addIconPacks(@NonNull java.util.Set<String> out) {
        for (PinnedIconOverride icon : appIconOverrides.values()) if (icon != null) out.add(icon.iconPackPackage);
        for (PinnedItem item : dockItems) addIconPacks(out, item);
        for (PinnedFolderItem folder : folders.values()) addIconPacks(out, folder);
    }

    private static void addIconPacks(@NonNull java.util.Set<String> out, @NonNull PinnedItem item) {
        if (item instanceof com.termux.app.launcher.model.PinnedAppItem) {
            PinnedIconOverride icon = ((com.termux.app.launcher.model.PinnedAppItem) item).iconOverride;
            if (icon != null) out.add(icon.iconPackPackage);
        } else if (item instanceof PinnedFolderItem) {
            for (PinnedItem app : ((PinnedFolderItem) item).apps) addIconPacks(out, app);
        }
    }

    private static void appendIcons(@NonNull StringBuilder out, @NonNull PinnedItem item) {
        if (item instanceof com.termux.app.launcher.model.PinnedAppItem) {
            com.termux.app.launcher.model.PinnedAppItem app =
                (com.termux.app.launcher.model.PinnedAppItem) item;
            PinnedIconOverride icon = app.iconOverride;
            if (icon == null) return;
            out.append('|').append(app.appRef.stableId()).append('=').append(icon.sourceType)
                .append(':').append(icon.iconPackPackage).append('/').append(icon.drawableName);
        } else if (item instanceof PinnedFolderItem) {
            for (com.termux.app.launcher.model.PinnedAppItem app : ((PinnedFolderItem) item).apps) {
                appendIcons(out, app);
            }
        }
    }

    @Nullable
    public PinnedFolderItem folder(@NonNull String id) {
        return folders.get(id);
    }

    /**
     * The one answer to "is this folder on the dock?": some dock item, on any dock page or row,
     * refers to it. A folder on the dock is separate from the drawer; the drawer shows only the
     * folders this says no to.
     */
    public boolean isOnDock(@NonNull String folderId) {
        for (PinnedItem item : dockItems) {
            if (item instanceof PinnedFolderItem && folderId.equals(((PinnedFolderItem) item).id)) {
                return true;
            }
        }
        return false;
    }

    /** The folders the app drawer owns: every stored folder that is not on the dock. */
    @NonNull
    public List<PinnedFolderItem> drawerFolders() {
        List<PinnedFolderItem> result = new ArrayList<>(folders.size());
        for (PinnedFolderItem folder : folders.values()) {
            if (!isOnDock(folder.id)) result.add(folder);
        }
        return result;
    }
}
