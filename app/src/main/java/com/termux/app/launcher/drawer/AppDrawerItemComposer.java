package com.termux.app.launcher.drawer;

import androidx.annotation.NonNull;

import com.termux.app.launcher.LauncherEntries;
import com.termux.app.launcher.data.LauncherConfigSnapshot;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Deterministic mixed-list composition. Search and categories deliberately bypass this helper. */
public final class AppDrawerItemComposer {
    private AppDrawerItemComposer() {}

    @NonNull
    public static List<AppDrawerItem> compose(@NonNull List<LauncherAppEntry> sortedApps,
                                              @NonNull LauncherConfigSnapshot snapshot,
                                              boolean emptyQuery,
                                              @NonNull AppDrawerViewType viewType,
                                              @NonNull Predicate<AppRef> listedNow) {
        if (!emptyQuery || viewType == AppDrawerViewType.CATEGORIES) return appsOnly(sortedApps);

        Map<String, Integer> positions = new HashMap<>();
        for (int i = 0; i < sortedApps.size(); i++)
            positions.put(sortedApps.get(i).appRef.stableId(), i);
        Set<String> suppressed = new HashSet<>();
        List<FolderAt> insertions = new ArrayList<>();
        for (PinnedFolderItem folder : snapshot.drawerFolders()) {
            int earliest = Integer.MAX_VALUE;
            for (PinnedAppItem member : folder.apps) {
                Integer position = positions.get(member.appRef.stableId());
                if (position == null) continue;
                suppressed.add(member.appRef.stableId());
                earliest = Math.min(earliest, position);
            }
            // The drawer lists none of the launcher's own entries, but a folder made of them stays:
            // with no member in the list to stand by, it stands where its name sorts. Display goes
            // with Show Linux apps in drawer, and its folder with Linux apps goes with it.
            if (earliest == Integer.MAX_VALUE && holdsAnEntry(folder, listedNow)) earliest = placeByName(folder, sortedApps);
            // A folder whose members are all uninstalled has nothing to show, anchored or not.
            if (earliest == Integer.MAX_VALUE) continue;
            insertions.add(new FolderAt(folder, anchoredPosition(folder, positions, sortedApps.size(), earliest)));
        }
        Collections.sort(insertions, Comparator.comparingInt((FolderAt value) -> value.position)
            .thenComparing(value -> normalize(value.folder.title))
            .thenComparing(value -> value.folder.id));

        List<AppDrawerItem> result = new ArrayList<>();
        int folderIndex = 0;
        for (int i = 0; i < sortedApps.size(); i++) {
            while (folderIndex < insertions.size() && insertions.get(folderIndex).position == i)
                result.add(AppDrawerItem.folder(insertions.get(folderIndex++).folder));
            LauncherAppEntry app = sortedApps.get(i);
            if (!suppressed.contains(app.appRef.stableId())) result.add(AppDrawerItem.app(app));
        }
        while (folderIndex < insertions.size())
            result.add(AppDrawerItem.folder(insertions.get(folderIndex++).folder));
        return result;
    }

    private static boolean holdsAnEntry(@NonNull PinnedFolderItem folder, @NonNull Predicate<AppRef> listedNow) {
        for (PinnedAppItem member : folder.apps) {
            if (LauncherEntries.isEntry(member.appRef) && listedNow.test(member.appRef)) return true;
        }
        return false;
    }

    private static int placeByName(@NonNull PinnedFolderItem folder, @NonNull List<LauncherAppEntry> sortedApps) {
        String name = normalize(folder.title);
        int place = 0;
        while (place < sortedApps.size() && normalize(sortedApps.get(place).label).compareTo(name) < 0) place++;
        return place;
    }

    /**
     * @return where a folder wants to sit: its dragged-to anchor when that app is still installed,
     *     otherwise the automatic position next to its first member. An anchor pointing at a
     *     removed app degrades to automatic rather than dumping the folder at the top.
     */
    private static int anchoredPosition(@NonNull PinnedFolderItem folder,
                                        @NonNull Map<String, Integer> positions,
                                        int appCount,
                                        int automaticPosition) {
        String anchor = folder.drawerAnchor;
        if (anchor == null) return automaticPosition;
        if (PinnedFolderItem.DRAWER_ANCHOR_END.equals(anchor)) return appCount;
        Integer anchored = positions.get(anchor);
        return anchored == null ? automaticPosition : anchored;
    }

    @NonNull
    public static List<AppDrawerItem> appsOnly(@NonNull List<LauncherAppEntry> apps) {
        List<AppDrawerItem> result = new ArrayList<>(apps.size());
        for (LauncherAppEntry app : apps) result.add(AppDrawerItem.app(app));
        return result;
    }

    @NonNull private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static final class FolderAt {
        final PinnedFolderItem folder;
        final int position;
        FolderAt(PinnedFolderItem folder, int position) {
            this.folder = folder;
            this.position = position;
        }
    }
}
