package com.termux.app.controlbar;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.controlbar.dock.FrequentShow;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.data.LauncherHiddenAppsStore;
import com.termux.app.launcher.data.LauncherUsageStatsStore;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.launcher.widget.HomeItemUndo;
import com.termux.app.notice.AppNotice;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * What the Dock's Frequent apps item lists, from the launcher's own stores: the catalogue, how much
 * each app is used, the pins and the apps hidden from the item. It says when a launch or a hidden app
 * changes that; a pin or the catalogue changing is already the bar's to hear.
 */
public final class FrequentAppsSource {

    @NonNull private final Context mContext;
    @NonNull private final Runnable mChanged;
    /** The catalogue was asked for because the item found it empty: asked once. */
    private boolean mAsked;

    /** {@code changed} runs on the main thread. */
    public FrequentAppsSource(@NonNull Context context, @NonNull Runnable changed) {
        mContext = context;
        mChanged = changed;
        LauncherUsageStatsStore.getInstance(context).addLaunchListener(changed);
        hidden().addListener(changed);
    }

    /** Lets go of the stores, which outlive the activity. */
    public void close() {
        LauncherUsageStatsStore.getInstance(mContext).removeLaunchListener(mChanged);
        hidden().removeListener(mChanged);
    }

    @NonNull
    private LauncherHiddenAppsStore hidden() {
        return LauncherAppDataProvider.getInstance(mContext).frequentHiddenApps();
    }

    /** The apps {@code show} takes, the most used first; the pinned ones left out {@code besidePins}. */
    @NonNull
    public List<LauncherAppEntry> ranked(@NonNull FrequentShow show, boolean besidePins) {
        LauncherAppDataProvider catalogue = LauncherAppDataProvider.getInstance(mContext);
        List<LauncherAppEntry> all = catalogue.getAllApps();
        if (all.isEmpty() && !mAsked) {
            // Nothing else may have loaded it yet: the drawer does when it first opens.
            mAsked = true;
            catalogue.warmAsync(mChanged);
        }
        Set<String> left = new HashSet<>(hidden().hiddenStableIds());
        if (besidePins) left.addAll(pinnedIds());
        LauncherUsageStatsStore usage = LauncherUsageStatsStore.getInstance(mContext);
        long now = System.currentTimeMillis();
        return FrequentApps.rank(all, show, left, id -> usage.use(id, now), FrequentApps.LIMIT);
    }

    /** The stable ids of the pinned apps and of the apps in the pinned folders. */
    @NonNull
    private Set<String> pinnedIds() {
        Set<String> ids = new HashSet<>();
        for (PinnedItem item : LauncherConfigRepository.getInstance(mContext).loadPinnedItems()) {
            if (item instanceof PinnedAppItem) {
                ids.add(((PinnedAppItem) item).appRef.stableId());
            } else if (item instanceof PinnedFolderItem) {
                for (PinnedAppItem app : ((PinnedFolderItem) item).apps) ids.add(app.appRef.stableId());
            }
        }
        return ids;
    }

    /** {@code entry} as the Dock draws a pin of it. */
    @NonNull
    public ControlBarView.PinnedApp tile(@NonNull LauncherAppEntry entry) {
        return new ControlBarView.PinnedApp(LauncherAppDataProvider.getInstance(mContext).icons().artwork(entry),
            entry.label != null ? entry.label : "", entry.appRef.packageName, entry);
    }

    /** Leaves {@code entry} out of the item, offering it back. */
    public void hide(@NonNull LauncherAppEntry entry) {
        String id = entry.appRef.stableId();
        hidden().setHidden(id, true);
        AppNotice.undoable(mContext, mContext.getString(R.string.dock_frequent_hidden_notice, entry.label),
            mContext.getString(R.string.home_item_removed_undo_hint), () -> hidden().setHidden(id, false),
            HomeItemUndo.HOLD_MS, R.drawable.ic_rl_eye_off);
    }
}
