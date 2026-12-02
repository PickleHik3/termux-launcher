package com.termux.app.launcher.items;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.widget.HomeFolderPolicy;
import com.termux.app.launcher.widget.LauncherWidgetRecord;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One folder moving between Home and the dock, as one thing: its name, its apps in order, its look
 * (rows, columns, tint) and its drawer anchor travel with it both ways. Home's record has no field
 * for the look, the anchor or the dock's folder id, so they ride in its options bundle under the
 * keys below; a folder that goes Home → dock → Home (or dock → Home → dock) comes back equal.
 * The one-store migration maps folders through the same two functions, so a folder moved by hand
 * and a folder migrated come out the same. Pure.
 */
public final class FolderTransfer {

    /** The dock folder's rows ({@link PinnedFolderItem#rows}), on a Home folder's options. */
    public static final String ROWS = "folder.rows";
    /** The dock folder's columns. */
    public static final String COLS = "folder.cols";
    /** Whether the dock folder's own tint is on. */
    public static final String TINT_ON = "folder.tintOn";
    /** The dock folder's tint colour. */
    public static final String TINT = "folder.tint";
    /**
     * The dock folder's drawer anchor; absent for "automatic" (null), empty for
     * {@link PinnedFolderItem#DRAWER_ANCHOR_END}.
     */
    public static final String DRAWER_ANCHOR = "folder.drawerAnchor";
    /** The id the folder had on the dock, so it comes back under the same one. */
    public static final String DOCK_ID = "folder.dockId";

    /** The label an app goes by now, or null when it is not known. */
    public interface Labels {
        @Nullable String labelOf(@NonNull AppRef app);
    }

    /** A dock folder as Home stores it: what {@code LauncherWidgetRecord.folder} takes. */
    public static final class HomeFolder {
        @NonNull public final String name;
        @NonNull public final List<LauncherWidgetRecord.FolderApp> apps;
        @NonNull public final Bundle options;

        HomeFolder(@NonNull String name, @NonNull List<LauncherWidgetRecord.FolderApp> apps,
                   @NonNull Bundle options) {
            this.name = name;
            this.apps = Collections.unmodifiableList(apps);
            this.options = options;
        }
    }

    /**
     * The dock's side of undoing a folder's move to Home: it pins the folder as Home holds it now
     * ({@link #toDock(LauncherWidgetRecord, String)}, so apps added on Home since come back with
     * it) where it stood on the dock.
     */
    public interface PutBack {
        /**
         * Pins {@code now} back; what takes that pin off again (when Home then fails to let the
         * folder go, so it is never on both nor on neither), or null when the dock refused and
         * nothing changed.
         */
        @Nullable Runnable putBack(@NonNull PinnedFolderItem now);
    }

    private FolderTransfer() {}

    /**
     * {@code folder} off the dock, as a Home folder: its title (or {@code fallbackName} when it has
     * none), its apps in order under the labels {@code labels} gives them, and its look, anchor and
     * id in the options.
     */
    @NonNull
    public static HomeFolder toHome(@NonNull PinnedFolderItem folder, @NonNull Labels labels,
                                    @NonNull String fallbackName) {
        List<LauncherWidgetRecord.FolderApp> apps = new ArrayList<>(folder.apps.size());
        for (PinnedAppItem member : folder.apps) {
            if (member == null || member.appRef == null) continue;
            apps.add(new LauncherWidgetRecord.FolderApp(member.appRef,
                labels.labelOf(member.appRef)));
        }
        Bundle options = new Bundle();
        options.putInt(ROWS, folder.rows);
        options.putInt(COLS, folder.cols);
        options.putBoolean(TINT_ON, folder.tintOverrideEnabled);
        options.putInt(TINT, folder.tintColor);
        if (folder.drawerAnchor != null) options.putString(DRAWER_ANCHOR, folder.drawerAnchor);
        options.putString(DOCK_ID, folder.id);
        return new HomeFolder(HomeFolderPolicy.name(folder.title, fallbackName), apps, options);
    }

    /**
     * A Home folder ({@code name}, {@code apps} in order, {@code options} as its record holds
     * them) as a dock folder: under the id it had on the dock when it came from there, else
     * {@code freshId}; with the look and anchor it carried, else a new dock folder's.
     */
    @NonNull
    public static PinnedFolderItem toDock(@NonNull String name,
                                          @NonNull List<LauncherWidgetRecord.FolderApp> apps,
                                          @NonNull Bundle options, @NonNull String freshId) {
        String id = options.getString(DOCK_ID);
        PinnedFolderItem folder = new PinnedFolderItem(id == null || id.isEmpty() ? freshId : id,
            name);
        folder.rows = clampGrid(options.getInt(ROWS, PinnedFolderItem.DEFAULT_ROWS));
        folder.cols = clampGrid(options.getInt(COLS, PinnedFolderItem.DEFAULT_COLS));
        folder.tintOverrideEnabled = options.getBoolean(TINT_ON, folder.tintOverrideEnabled);
        folder.tintColor = options.getInt(TINT, folder.tintColor);
        folder.drawerAnchor = options.containsKey(DRAWER_ANCHOR)
            ? options.getString(DRAWER_ANCHOR, PinnedFolderItem.DRAWER_ANCHOR_END) : null;
        for (LauncherWidgetRecord.FolderApp app : apps) {
            if (folder.apps.size() >= PinnedFolderItem.MAX_APPS) break;
            AppRef ref = app.app();
            if (folder.containsApp(ref)) continue;
            folder.apps.add(new PinnedAppItem(ref));
        }
        return folder;
    }

    /** A Home folder record as a dock folder ({@link #toDock(String, List, Bundle, String)}). */
    @NonNull
    public static PinnedFolderItem toDock(@NonNull LauncherWidgetRecord record,
                                          @NonNull String freshId) {
        if (!record.isFolder()) throw new IllegalArgumentException("not a folder");
        return toDock(record.folderName(), record.folderApps(), record.sizeOptions(), freshId);
    }

    /** {@code folder} under another id, everything else the same (its apps shared, not copied). */
    @NonNull
    public static PinnedFolderItem withId(@NonNull PinnedFolderItem folder, @NonNull String id) {
        PinnedFolderItem copy = new PinnedFolderItem(id, folder.title);
        copy.rows = folder.rows;
        copy.cols = folder.cols;
        copy.tintOverrideEnabled = folder.tintOverrideEnabled;
        copy.tintColor = folder.tintColor;
        copy.drawerAnchor = folder.drawerAnchor;
        copy.apps.addAll(folder.apps);
        return copy;
    }

    private static int clampGrid(int value) {
        return Math.max(1, Math.min(PinnedFolderItem.MAX_GRID, value));
    }
}
