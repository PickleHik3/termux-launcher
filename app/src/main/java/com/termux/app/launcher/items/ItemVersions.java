package com.termux.app.launcher.items;

import androidx.annotation.NonNull;

import java.util.HashMap;
import java.util.Map;

/**
 * The versions a legacy backend's items carry between reads (spec section 3.3). The old stores keep
 * no version, so a backend remembers each item as it last wrote it: read back unchanged it keeps
 * the version the writer gave it, so its Undo applies; changed by any other path since, it reads one
 * version on, so an Undo that expects the written version is refused ("it has moved since").
 */
public final class ItemVersions {

    @NonNull private final Map<Integer, LauncherItem> written = new HashMap<>();

    /** {@code read} with the version it goes by. */
    @NonNull
    public LauncherItem stamp(@NonNull LauncherItem read) {
        LauncherItem was = written.get(read.id);
        if (was == null) return read;
        int version = ItemWriter.sameButVersion(was, read) ? was.version : was.version + 1;
        return read.version == version ? read : read.toBuilder().version(version).build();
    }

    /** The store now holds {@code after}, as the writer made it. */
    public void wrote(@NonNull ItemSnapshot after) {
        written.clear();
        for (LauncherItem item : after.items()) written.put(item.id, item);
    }
}
