package com.termux.app.launcher.data;

import androidx.annotation.NonNull;

import com.termux.app.launcher.model.LauncherAppEntry;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** The apps the user hid from the drawer, in the order the Hidden apps list shows them. */
public final class HiddenAppsList {

    private HiddenAppsList() {
    }

    /** The entries whose stable id is hidden, sorted by lower-cased label. */
    @NonNull
    public static List<LauncherAppEntry> hiddenEntries(@NonNull Collection<LauncherAppEntry> allEntries,
                                                       @NonNull Set<String> hiddenStableIds) {
        List<LauncherAppEntry> hidden = new ArrayList<>();
        for (LauncherAppEntry entry : allEntries) {
            if (hiddenStableIds.contains(entry.appRef.stableId())) hidden.add(entry);
        }
        hidden.sort(Comparator.comparing((LauncherAppEntry e) -> e.labelLower));
        return hidden;
    }
}
