package com.termux.app.setup;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.launcher.LauncherEntries;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.shared.logger.Logger;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The Dock's pins as the first launch holds them. A fresh install starts with this phone's own
 * Phone, Messages, Browser, Camera and Files apps and the Terminal; everyone else with the pins they
 * have.
 */
final class FlowPins {

    private static final String LOG_TAG = "FlowPins";

    /** Told on the main thread once what was asked for is known. */
    interface Done<T> {
        void done(@NonNull T value);
    }

    private FlowPins() {}

    /** Reads the pins to start on into {@code picks}, once; {@code done} runs when they are there. */
    static void seed(@NonNull Context context, @NonNull FlowPicks picks, boolean fresh, @NonNull Runnable done) {
        if (picks.pins != null) return;
        if (!fresh) {
            picks.pins = LauncherConfigRepository.getInstance(context).loadPinnedItems();
            done.run();
            return;
        }
        picks.pinsRead = done;
        if (picks.pinsReading) return;
        picks.pinsReading = true;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        onWorker(() -> starting(app), pins -> read(app, picks, pins));
    }

    /** The starting pins came: the page shows them, or a flow that has ended stores them. */
    static void read(@NonNull Context context, @NonNull FlowPicks picks, @NonNull List<PinnedItem> pins) {
        Runnable told = picks.pinsRead;
        picks.pinsRead = null;
        picks.pinsReading = false;
        picks.pins = pins;
        picks.pinsChanged = true;
        if (picks.pinsSaveWhenRead) save(context, picks);
        else if (told != null) told.run();
    }

    /** Stores the pins when they are the flow's to write. */
    static void save(@NonNull Context context, @NonNull FlowPicks picks) {
        picks.pinsSaveWhenRead = picks.pinsReading;
        picks.pinsRead = null;
        if (picks.pins != null && picks.pinsChanged)
            LauncherConfigRepository.getInstance(context).savePinnedItems(picks.pins);
    }

    /** The starting pins found on this phone, in order. */
    @WorkerThread
    @NonNull
    private static List<PinnedItem> starting(@NonNull Context context) {
        LauncherAppDataProvider apps = LauncherAppDataProvider.getInstance(context);
        // Fills the catalogue the packages are looked up in.
        apps.getAllAppsBlocking();
        List<AppRef> found = new ArrayList<>();
        for (Intent asked : roles()) {
            String name = handler(context.getPackageManager(), asked);
            LauncherAppEntry entry = name == null ? null : apps.findDefaultByPackage(name);
            found.add(entry == null ? null : entry.appRef);
        }
        found.add(LauncherEntries.terminal());
        return pinsOf(found);
    }

    /** {@code found} as pins: what the phone has none of is left out, and nothing stands twice. */
    @NonNull
    static List<PinnedItem> pinsOf(@NonNull List<AppRef> found) {
        Set<String> seen = new LinkedHashSet<>();
        List<PinnedItem> pins = new ArrayList<>();
        for (AppRef ref : found)
            if (ref != null && seen.add(ref.stableId())) pins.add(new PinnedAppItem(ref));
        return pins;
    }

    /** What Phone, Messages, Browser, Camera and Files each answer to. */
    @NonNull
    private static List<Intent> roles() {
        List<Intent> roles = new ArrayList<>();
        roles.add(new Intent(Intent.ACTION_DIAL));
        roles.add(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")));
        roles.add(new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE));
        roles.add(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
        roles.add(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_FILES));
        return roles;
    }

    /** The package that answers {@code intent}: the one the person set, else the phone's own. */
    @Nullable
    private static String handler(@NonNull PackageManager packages, @NonNull Intent intent) {
        try {
            ResolveInfo set = packages.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
            List<ResolveInfo> all = packages.queryIntentActivities(intent, 0);
            // With nothing set, Android answers with its own chooser, which is not among them.
            if (set != null && set.activityInfo != null)
                for (ResolveInfo info : all)
                    if (info.activityInfo != null
                        && info.activityInfo.packageName.equals(set.activityInfo.packageName))
                        return info.activityInfo.packageName;
            for (ResolveInfo info : all)
                if (info.activityInfo != null && (info.activityInfo.applicationInfo.flags
                    & ApplicationInfo.FLAG_SYSTEM) != 0) return info.activityInfo.packageName;
            return all.isEmpty() || all.get(0).activityInfo == null ? null
                : all.get(0).activityInfo.packageName;
        } catch (RuntimeException unanswered) {
            return null;
        }
    }

    // ---- changing them ------------------------------------------------------------------------

    /** Moves the pin at {@code at} by {@code by} places; false at an end. */
    static boolean move(@NonNull FlowPicks picks, int at, int by) {
        List<PinnedItem> pins = picks.pins;
        int to = at + by;
        if (pins == null || at < 0 || at >= pins.size() || to < 0 || to >= pins.size()) return false;
        List<PinnedItem> next = new ArrayList<>(pins);
        next.add(to, next.remove(at));
        change(picks, next);
        return true;
    }

    static void remove(@NonNull FlowPicks picks, int at) {
        if (picks.pins == null || at < 0 || at >= picks.pins.size()) return;
        List<PinnedItem> next = new ArrayList<>(picks.pins);
        next.remove(at);
        change(picks, next);
    }

    static void add(@NonNull FlowPicks picks, @NonNull AppRef ref) {
        if (picks.pins == null || holds(picks.pins, ref)) return;
        List<PinnedItem> next = new ArrayList<>(picks.pins);
        next.add(new PinnedAppItem(ref));
        change(picks, next);
    }

    private static void change(@NonNull FlowPicks picks, @NonNull List<PinnedItem> next) {
        picks.pins = next;
        picks.pinsChanged = true;
    }

    /** Whether {@code ref} is pinned, on its own or in a folder. */
    static boolean holds(@NonNull List<PinnedItem> pins, @NonNull AppRef ref) {
        for (PinnedItem pin : pins) {
            if (pin instanceof PinnedAppItem && ((PinnedAppItem) pin).appRef.stableId().equals(ref.stableId()))
                return true;
            if (pin instanceof PinnedFolderItem && ((PinnedFolderItem) pin).containsApp(ref)) return true;
        }
        return false;
    }

    // ---- showing them -------------------------------------------------------------------------

    /** One pin as it is shown; {@code icon} is null for a folder and for an app that is gone. */
    static final class Shown {
        @NonNull final String label;
        @Nullable final Drawable icon;
        /** The icon is one of the launcher's own glyphs, drawn in the ink of what it stands on. */
        final boolean glyph;

        Shown(@NonNull String label, @Nullable Drawable icon, boolean glyph) {
            this.label = label;
            this.icon = icon;
            this.glyph = glyph;
        }

        void into(@NonNull android.widget.ImageView view, int ink) {
            if (icon != null) view.setImageDrawable(icon);
            else view.setImageResource(com.termux.R.drawable.ic_symbol_folder);
            if (icon == null || glyph) view.setColorFilter(ink);
        }
    }

    /** Reads the pins' names and icons away from the main thread. */
    static void show(@NonNull Context context, @NonNull List<PinnedItem> pins, @NonNull Done<List<Shown>> done) {
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        List<PinnedItem> asked = new ArrayList<>(pins);
        onWorker(() -> {
            LauncherAppDataProvider apps = LauncherAppDataProvider.getInstance(app);
            apps.getAllAppsBlocking();
            List<Shown> shown = new ArrayList<>(asked.size());
            for (PinnedItem pin : asked) {
                if (pin instanceof PinnedFolderItem) {
                    shown.add(new Shown(((PinnedFolderItem) pin).title, null, false));
                    continue;
                }
                AppRef ref = ((PinnedAppItem) pin).appRef;
                LauncherAppEntry entry = apps.findByRef(ref);
                Drawable icon = entry == null ? null : LauncherAppDataProvider.artworkFor(app, entry);
                // A view changes its drawable's bounds: the launcher's own copy is left alone.
                if (icon != null && icon.getConstantState() != null)
                    icon = icon.getConstantState().newDrawable(app.getResources());
                shown.add(new Shown(entry == null ? ref.packageName : entry.label, icon,
                    LauncherEntries.isEntry(ref)));
            }
            return shown;
        }, done);
    }

    /** Every app that could be pinned, by name. */
    static void apps(@NonNull Context context, @NonNull Done<List<LauncherAppEntry>> done) {
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        onWorker(() -> new ArrayList<>(LauncherAppDataProvider.getInstance(app).getAllAppsBlocking()), done);
    }

    private interface Work<T> {
        @NonNull T run();
    }

    private static <T> void onWorker(@NonNull Work<T> work, @NonNull Done<T> done) {
        Handler main = new Handler(Looper.getMainLooper());
        Thread thread = new Thread(() -> {
            try {
                T value = work.run();
                main.post(() -> done.done(value));
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Could not read the apps", e);
            }
        }, "setup-pins");
        thread.setDaemon(true);
        thread.start();
    }
}
