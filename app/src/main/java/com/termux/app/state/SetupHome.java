package com.termux.app.state;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.launcher.widget.HomeArrangement;
import com.termux.app.launcher.widget.HomeDesk;
import com.termux.app.launcher.widget.LauncherWidgetRepository;
import com.termux.app.launcher.widget.WallHomePages;
import com.termux.app.wall.WallPagesStore;
import com.termux.shared.logger.Logger;

import org.json.JSONException;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What stands on Home's pages and what is pinned, in a {@link Setup}: each is one entry, as its items hang together. Main thread. */
final class SetupHome {
    private static final String LOG_TAG = "SetupHome";
    static final String ITEMS = "items", PINNED = "pinned";

    private SetupHome() {
    }

    @NonNull
    static Map<String, String> read(@NonNull Context app) {
        Map<String, String> entries = new TreeMap<>();
        HomeDesk desk = HomeDesk.open();
        HomeArrangement home = desk != null ? desk.now() : HomeArrangement.of(LauncherWidgetRepository.create(app, pagesOf(app)));
        entries.put(Setup.HOME + "/" + ITEMS, home.text());
        entries.put(Setup.HOME + "/" + PINNED, LauncherConfigRepository.getInstance(app).pinnedText());
        return entries;
    }

    /** Home's pages in their order, for a look at them: nothing that is done to these is kept. */
    @NonNull
    private static WallHomePages pagesOf(@NonNull Context app) {
        WallPagesStore.MemoryStorage apart = new WallPagesStore.MemoryStorage();
        String stored = new WallPagesStore.PrefsStorage(app).read();
        if (stored != null) apart.write(stored);
        WallPagesStore store = new WallPagesStore(apart);
        return new WallHomePages(() -> store);
    }

    /** Writes each of {@code texts} under its name, {@link #ITEMS} or {@link #PINNED}; {@code failed} gets the entries that were not written. */
    static void write(@NonNull Context app, @NonNull Map<String, String> texts, @NonNull Collection<String> failed) {
        for (Map.Entry<String, String> each : texts.entrySet()) {
            boolean put = false;
            try {
                if (each.getKey().equals(ITEMS)) put = items(each.getValue());
                else if (each.getKey().equals(PINNED)) put = pinned(app, each.getValue());
            } catch (JSONException | RuntimeException e) {
                Logger.logWarn(LOG_TAG, "Home's " + each.getKey() + " cannot be put back: " + e.getMessage());
            }
            if (!put) failed.add(Setup.HOME + "/" + each.getKey());
        }
    }

    /** Only the launcher that is open knows its pages. */
    private static boolean items(@NonNull String text) throws JSONException {
        HomeDesk desk = HomeDesk.open();
        return desk != null && desk.put(HomeArrangement.read(text));
    }

    private static boolean pinned(@NonNull Context app, @NonNull String text) throws JSONException {
        LauncherConfigRepository pins = LauncherConfigRepository.getInstance(app);
        List<PinnedItem> items = pins.readPinned(text);
        return pins.replacePinnedItems(items);
    }
}
