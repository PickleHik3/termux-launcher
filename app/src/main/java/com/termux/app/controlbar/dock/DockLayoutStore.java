package com.termux.app.controlbar.dock;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.StatusPlacement;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.shared.logger.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Where the Dock layouts live (ADR 0051, ADR 0041): the lines the user's own layouts are stored as
 * ({@link DockLayoutText}), in a SharedPreferences file of their own, and the layouts those lines
 * make over the shipped ones.
 *
 * <p>A layout is <em>stored</em> once the user's arrangement for it differs from what ships; until
 * then it is derived from today's settings each time ({@link DockShippedLayouts}) and follows them.
 * Storing Terminal's does not freeze Home's. {@link #update} stores the layouts that differ from
 * the shipped ones, and a layout set back to the shipped arrangement is no longer stored.
 *
 * <p>{@link #current()} is a field read: the layouts are rebuilt only when the lines change or
 * the shipped inputs did (the source watches them, {@link DockShippedLayouts.Source#watch}). Lines that no longer parse (a hand-edited file,
 * an action that went away) never blank the Dock: the shipped layouts stand and {@link #problems}
 * says what was wrong. Listeners are told once per change, on the main thread.
 */
public final class DockLayoutStore {

    /** The SharedPreferences file the lines live in: one string per line id. */
    public static final String PREFS = "dock_layouts";

    /** Where the lines are kept; the app's file, or a map in a test. */
    public interface Storage {
        /** Every stored line by id; empty when nothing is stored. */
        @NonNull
        Map<String, String> read();

        /** Replaces every stored line; throws when they could not be kept, so nothing is reported saved. */
        void write(@NonNull Map<String, String> lines);
    }

    /** The layouts to store, made from the ones held, under the store's lock ({@link #update(Rewrite)}). */
    public interface Rewrite {
        /** The layouts to store in place of {@code current}; throws to store nothing. */
        @NonNull
        DockLayouts rewrite(@NonNull DockLayouts current) throws Refused;
    }

    /** A {@link Rewrite} that stores nothing, and why in plain words. */
    public static final class Refused extends Exception {
        public Refused(@NonNull String reason) {
            super(reason);
        }
    }

    /** Told after the layouts changed. */
    public interface Listener {
        void onDockLayoutsChanged(@NonNull DockLayouts layouts);
    }

    /** Runs a listener call on the main thread: in place when already there, else posted. */
    public interface Main {
        void run(@NonNull Runnable work);
    }

    /** {@link SharedPreferences} as a {@link Storage}. */
    public static final class PrefsStorage implements Storage {
        @NonNull private final SharedPreferences mPrefs;

        public PrefsStorage(@NonNull SharedPreferences prefs) {
            mPrefs = prefs;
        }

        @NonNull
        @Override
        public Map<String, String> read() {
            Map<String, String> lines = new LinkedHashMap<>();
            for (Map.Entry<String, ?> entry : mPrefs.getAll().entrySet()) {
                if (entry.getValue() instanceof String) lines.put(entry.getKey(), (String) entry.getValue());
            }
            return lines;
        }

        /**
         * Writes with {@code apply()}, as every other setting's store does: the in-memory lines are
         * the truth at once and the platform writes them to disk off the main thread (settings
         * files are applied on the main looper, where {@code commit()} would stall the home
         * screen). A write the disk refuses later is not observable here, as for any preference.
         */
        @Override
        public void write(@NonNull Map<String, String> lines) {
            SharedPreferences.Editor editor = mPrefs.edit().clear();
            for (Map.Entry<String, String> entry : lines.entrySet()) editor.putString(entry.getKey(), entry.getValue());
            editor.apply();
        }
    }

    /** The device's main thread. */
    @NonNull
    public static final Main DEVICE_MAIN = new Main() {
        @Nullable private Handler mHandler;

        @Override
        public void run(@NonNull Runnable work) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                work.run();
                return;
            }
            synchronized (this) {
                if (mHandler == null) mHandler = new Handler(Looper.getMainLooper());
                mHandler.post(work);
            }
        }
    };

    /**
     * The line written with every save, saying which form the lines have. Lines with no marker
     * come from before the status row lived in Home's layout under every place; "2" from before
     * each status part was an item with a place of its own. {@link #migrate} brings either forward
     * once, and what is saved after is trusted as it is. "3" is the cell grid from before the canvas:
     * {@link #rewriteOldForm} writes it again on units once.
     */
    static final String FORMAT_KEY = "format";
    static final String FORMAT = "4";
    /**
     * The one store and the file it reads. One slot, not a map keyed weakly on the file: the store
     * holds its file, so such a key was never let go, and every Application a test process built
     * stayed alive with each of its windows. The app has one file, so this is the same store.
     */
    private static final Object SHARED_LOCK = new Object();
    @Nullable private static SharedPreferences sSharedFile;
    @Nullable private static DockLayoutStore sShared;

    @NonNull private final Storage mStorage;
    @NonNull private final DockShippedLayouts.Source mShipped;
    @NonNull private final Main mMain;
    @NonNull private final CopyOnWriteArrayList<Listener> mListeners = new CopyOnWriteArrayList<>();
    /** The stored lines, in written order; only what the user's layouts and buttons say. */
    @NonNull private Map<String, String> mLines;
    @NonNull private volatile DockLayouts mCurrent;
    /** What the Dock is drawn with for the length of a picture ({@link #tryOn}); null at any other time. */
    @Nullable private volatile DockLayouts mTried;
    @NonNull private volatile List<DockLayoutText.Problem> mProblems = Collections.emptyList();

    public DockLayoutStore(@NonNull Storage storage, @NonNull DockShippedLayouts.Source shipped,
                           @NonNull Main main) {
        mStorage = storage;
        mShipped = shipped;
        mMain = main;
        Map<String, String> lines;
        try {
            lines = storage.read();
        } catch (RuntimeException e) {
            lines = new LinkedHashMap<>();
        }
        lines.remove(FORMAT_KEY);
        if (newSetsDue(shipped)) {
            // Every Dock becomes its new set once: the saved ones go.
            // Marked done only once they went: a failed write tries again at the next start.
            try {
                if (!lines.isEmpty()) storage.write(new LinkedHashMap<String, String>());
                lines = new LinkedHashMap<>();
                shipped.newSetsAdopted();
            } catch (RuntimeException e) {
                warn("the saved layouts could not be replaced by the new sets: " + e);
            }
        }
        mLines = lines;
        mCurrent = StatusItems.withTopRows(DockLayoutDefaults.sets(false, StatusPlacement.TOP, false, false));
        mSwitches = switchesNow();
        rebuild();
        // Only over the new sets and readable lines: a wipe still owed would drop the strip again.
        if (!newSetsDue(shipped) && mProblems.isEmpty()) migrateAz();
        if (mProblems.isEmpty()) rewriteOldForm();
        try {
            shipped.watch(this::refresh);
        } catch (RuntimeException e) {
            warn("the settings the shipped layouts follow cannot be watched: " + e);
        }
    }

    /**
     * Writes layouts saved on the old cell grid (format 3: they carry a cells or row height line)
     * again on units, once; they already read onto units, so nothing the user sees changes. A refused
     * write is tried again at the next start.
     */
    private void rewriteOldForm() {
        boolean old = false;
        for (String id : mLines.keySet()) old |= id.endsWith(".cells") || id.endsWith(".row_height");
        if (!old) return;
        try {
            String refused = store(mCurrent);
            if (refused != null) warn("the layouts saved on cells could not be written on the canvas: " + refused);
        } catch (RuntimeException e) {
            warn("the layouts saved on cells could not be written on the canvas: " + e);
        }
    }

    /**
     * The one-time step that reads {@code home.az_edge} into Home's layout ({@link AzEdgeMigration}).
     * Marked done once it held, or when there was nothing to move; a refused store is tried again at
     * the next start. Run only once the new sets stand and the stored lines read.
     */
    private void migrateAz() {
        try {
            String edge = mShipped.azEdgeToMigrate();
            if (edge == null) return;
            DockLayouts layouts = mCurrent;
            DockLayout home = layouts.of(DockLayoutKind.HOME);
            DockLayout next = AzEdgeMigration.migrate(home, edge);
            if (!next.equals(home)) {
                String refused = store(layouts.with(DockLayoutKind.HOME, next));
                if (refused != null) {
                    warn("the A-Z strip could not be read into Home's Dock: " + refused);
                    return;
                }
            }
            mShipped.azEdgeMigrated();
        } catch (RuntimeException e) {
            warn("the A-Z strip could not be read into Home's Dock: " + e);
        }
    }

    /**
     * Stands Home's A-Z strip at {@code edge} ({@link AzEdgeMigration#place}). Null when saved; else
     * the reason it was refused.
     */
    @Nullable
    public synchronized String placeAz(@NonNull String edge) {
        return update(current -> current.with(DockLayoutKind.HOME,
            AzEdgeMigration.place(current.of(DockLayoutKind.HOME), edge)));
    }

    /** Whether the source owes the one-time step for the new default Docks; false when it cannot tell. */
    private static boolean newSetsDue(@NonNull DockShippedLayouts.Source shipped) {
        try {
            return shipped.newSetsDue();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The readings the older switches left on ({@link DockShippedLayouts.Source#readingsShown}); every one when they cannot be told. */
    @NonNull
    private List<DockBlock> readingsShown() {
        try {
            return mShipped.readingsShown();
        } catch (RuntimeException e) {
            return StatusItems.CLUSTER;
        }
    }

    /** {@code items} without the readings the older switches turned off. */
    @NonNull
    private List<DockItem> shownOnly(@NonNull List<DockItem> items) {
        List<DockBlock> shown = readingsShown();
        List<DockItem> out = new ArrayList<>(items.size());
        for (DockItem item : items) {
            DockBlock block = item.block();
            if (block == null || !block.isReading() || shown.contains(block)) out.add(item);
        }
        return out;
    }

    /** {@code layout} as shipped on this install: its status without the readings the older switches turned off. */
    @NonNull
    private DockLayout shippedLayout(@NonNull DockLayout layout) {
        List<DockRow> rows = new ArrayList<>(layout.rows());
        boolean changed = false;
        for (int r = 0; r < rows.size(); r++) {
            DockRow row = rows.get(r);
            List<DockItem> page = row.itemsOf(0);
            List<DockItem> kept = shownOnly(page);
            if (kept.size() == page.size()) continue;
            // A plate or divider that held a dropped reading wraps what is left (Home's Search | weather).
            rows.set(r, row.withPage(0, kept).withTrim(0, row.trim(0).wrapping(kept)));
            changed = true;
        }
        return changed ? layout.withRows(rows) : layout;
    }

    /** The app's one store, shared by every reader in the process so none holds a different copy. */
    @NonNull
    public static DockLayoutStore shared(@NonNull Context context) {
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        SharedPreferences file = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        synchronized (SHARED_LOCK) {
            if (sShared == null || sSharedFile != file) {
                sShared = new DockLayoutStore(new PrefsStorage(file), DockShippedLayouts.device(app), DEVICE_MAIN);
                sSharedFile = file;
            }
            return sShared;
        }
    }

    /** The layouts the Dock draws; never null, and a field read. */
    @NonNull
    public DockLayouts current() {
        DockLayouts tried = mTried;
        return tried != null && Looper.myLooper() == Looper.getMainLooper() ? tried : mCurrent;
    }

    /**
     * Has the Dock drawn with {@code layouts} until it is called with null, in the same step of the main thread: nothing is
     * stored, and other threads and every write go by what the file holds.
     */
    public void tryOn(@Nullable DockLayouts layouts) {
        mTried = layouts == null ? null : StatusItems.withTopRows(layouts);
        notifyListeners();
    }

    /** Whether the user holds layouts or buttons of their own. */
    public synchronized boolean stored() {
        return !mLines.isEmpty();
    }

    /** Whether the user holds an arrangement of their own for {@code kind}. */
    public synchronized boolean isStored(@NonNull DockLayoutKind kind) {
        String prefix = "bar." + kind.id();
        for (String id : mLines.keySet()) if (id.equals(prefix) || id.startsWith(prefix + ".")) return true;
        return false;
    }

    /** Whether the user defined the button {@code name}. */
    public synchronized boolean isButtonStored(@NonNull String name) {
        return mLines.containsKey("bar.button." + name);
    }

    /** What was wrong with the stored lines when they last failed to read; empty when they read. */
    @NonNull
    public List<DockLayoutText.Problem> problems() {
        return mProblems;
    }

    /**
     * Stores {@code layouts}: the layouts that differ from the shipped ones, and every named
     * button. Null when saved (or when nothing changed); else the plain reason it was refused,
     * with nothing saved.
     */
    @Nullable
    public synchronized String update(@NonNull DockLayouts layouts) {
        refresh();
        return store(layouts);
    }

    /** Stores {@code layouts} over the lines held now; the caller holds the lock and has refreshed. */
    @Nullable
    private String store(@NonNull DockLayouts layouts) {
        DockLimits.Problem problem = DockLimits.check(layouts);
        if (problem.isProblem()) return problem.message();
        DockLayouts shipped = shippedLayouts();
        Map<String, String> all = DockLayoutText.format(layouts, DockNames.INSTANCE);
        Map<String, String> next = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : all.entrySet()) {
            if (entry.getKey().startsWith("bar.button.")) next.put(entry.getKey(), entry.getValue());
        }
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            if (!differs(kind, layouts, shipped)) continue;
            String prefix = "bar." + kind.id();
            for (Map.Entry<String, String> entry : all.entrySet()) {
                String id = entry.getKey();
                if (id.equals(prefix) || id.startsWith(prefix + ".")) next.put(id, entry.getValue());
            }
        }
        return save(next, shipped);
    }

    /**
     * {@link #update(DockLayouts)} with layouts made from the ones held at that moment, under the
     * store's lock, so no other writer's change lands between reading and storing. Null when saved
     * (or when nothing changed); else the reason, with nothing saved.
     */
    @Nullable
    public synchronized String update(@NonNull Rewrite rewrite) {
        refresh();
        DockLayouts current = mCurrent;
        DockLayouts next;
        try {
            next = rewrite.rewrite(current);
        } catch (Refused e) {
            String reason = e.getMessage();
            return reason == null || reason.isEmpty() ? "The layouts cannot be stored." : reason;
        }
        // One refresh and one read of the stored lines for the whole rewrite.
        return next == current ? null : store(next);
    }

    /**
     * Drops {@code kind}'s own lines, so it reads shipped again (and follows the settings). Null
     * when done; else the plain reason it could not be, with nothing changed.
     */
    @Nullable
    public synchronized String reset(@NonNull DockLayoutKind kind) {
        String prefix = "bar." + kind.id();
        Map<String, String> next = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : mLines.entrySet()) {
            String id = entry.getKey();
            if (!id.equals(prefix) && !id.startsWith(prefix + ".")) next.put(id, entry.getValue());
        }
        return save(next, shippedLayouts());
    }

    /**
     * Drops every stored line: all four layouts read shipped, and the named buttons go. Null when
     * done; else the plain reason it could not be, with nothing changed.
     */
    @Nullable
    public synchronized String resetAll() {
        return save(new LinkedHashMap<String, String>(), shippedLayouts());
    }

    /**
     * Rebuilds what is not stored from today's settings. The source runs it when the Drawer
     * tool, the A-Z edge or a stored tool order changes; calling it again is harmless.
     * Listeners are told only if the layouts changed.
     */
    public synchronized void refresh() {
        DockLayouts before = mCurrent;
        followSwitches();
        rebuild();
        if (!before.equals(mCurrent)) notifyListeners();
    }

    /** The Drawer item and A-Z edge switches as last seen; null when the source cannot tell. */
    @Nullable private DockSwitchPolicy.Switches mSwitches;

    @Nullable
    private DockSwitchPolicy.Switches switchesNow() {
        try {
            return mShipped.switches();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * A flipped Drawer item or A-Z edge switch reaches a Home layout the user stored too: the
     * layout gains or loses the item ({@link DockSwitchPolicy}). Unstored layouts derive from the
     * switches on their own.
     */
    private void followSwitches() {
        DockSwitchPolicy.Switches now = switchesNow();
        DockSwitchPolicy.Switches was = mSwitches;
        mSwitches = now;
        if (now == null || was == null || now.equals(was) || !isStored(DockLayoutKind.HOME)) return;
        rebuild();
        DockLayout home = mCurrent.of(DockLayoutKind.HOME);
        DockLayout next = DockSwitchPolicy.apply(home, was, now);
        if (next.equals(home)) return;
        String refused = store(mCurrent.with(DockLayoutKind.HOME, next));
        if (refused == null) return;
        // Keep the flip pending: the next refresh tries it again rather than losing it.
        mSwitches = was;
        warn("a switch change could not reach the stored Home: " + refused);
    }

    public void addListener(@NonNull Listener listener) {
        mListeners.addIfAbsent(listener);
    }

    public void removeListener(@NonNull Listener listener) {
        mListeners.remove(listener);
    }

    /** The shipped layouts as the settings say them now. */
    @NonNull
    public DockLayouts shipped() {
        return shippedLayouts();
    }

    private static boolean differs(@NonNull DockLayoutKind kind, @NonNull DockLayouts layouts,
                                   @NonNull DockLayouts shipped) {
        // A layout is the same with or without its empty top row: lines read from a file carry none.
        if (kind != DockLayoutKind.LINUX_APPS) {
            return !StatusItems.withTopRow(layouts.of(kind)).equals(StatusItems.withTopRow(shipped.of(kind)));
        }
        DockLayout own = layouts.ownLinuxApps();
        DockLayout shippedOwn = shipped.ownLinuxApps();
        return own == null ? shippedOwn != null
            : shippedOwn == null || !StatusItems.withTopRow(own).equals(StatusItems.withTopRow(shippedOwn));
    }

    @NonNull
    private DockLayouts shippedLayouts() {
        try {
            DockLayouts layouts = mShipped.layouts();
            for (DockLayoutKind kind : DockLayoutKind.values()) {
                if (kind == DockLayoutKind.LINUX_APPS && layouts.isLinked()) continue;
                DockLayout layout = layouts.of(kind);
                DockLayout shipped = shippedLayout(layout);
                if (shipped != layout) layouts = layouts.with(kind, shipped);
            }
            return StatusItems.withTopRows(layouts);
        } catch (RuntimeException e) {
            warn("the shipped layouts could not be derived: " + e);
            return StatusItems.withTopRows(DockLayoutDefaults.sets(false, StatusPlacement.TOP, false, false));
        }
    }

    /** Writes {@code next} when it differs from what is stored, and rebuilds; the refusal or null. */
    @Nullable
    private String save(@NonNull Map<String, String> next, @NonNull DockLayouts shipped) {
        if (next.equals(mLines)) return null;
        DockLayoutText.Result read = DockLayoutText.parse(next, shipped, null);
        if (!read.ok()) {
            List<DockLayoutText.Problem> problems = read.problems();
            return problems.isEmpty() ? "The layouts cannot be stored." : problems.get(0).message();
        }
        try {
            Map<String, String> marked = new LinkedHashMap<>(next);
            if (!marked.isEmpty()) marked.put(FORMAT_KEY, FORMAT);
            mStorage.write(marked);
        } catch (RuntimeException e) {
            warn("the layouts could not be written: " + e);
            return "The layouts could not be saved.";
        }
        mLines = next;
        DockLayouts before = mCurrent;
        rebuild();
        if (!before.equals(mCurrent)) notifyListeners();
        return null;
    }

    /** Reads the lines over the shipped layouts; a failure leaves the shipped ones standing. */
    private void rebuild() {
        DockLayouts shipped = shippedLayouts();
        if (mLines.isEmpty()) {
            mCurrent = shipped;
            mProblems = Collections.emptyList();
            return;
        }
        DockLayoutText.Result read;
        try {
            read = DockLayoutText.parse(mLines, shipped, null);
        } catch (RuntimeException e) {
            warn("the stored layouts could not be read: " + e);
            mCurrent = shipped;
            mProblems = Collections.emptyList();
            return;
        }
        DockLayouts layouts = read.layouts();
        if (read.ok() && layouts != null) {
            // Every layout holds its top row, last: the editor's board drops status items into it.
            mCurrent = StatusItems.withTopRows(layouts);
            mProblems = Collections.emptyList();
        } else {
            mCurrent = shipped;
            mProblems = Collections.unmodifiableList(new ArrayList<>(read.problems()));
            warn("the stored layouts do not read, the shipped ones stand: "
                + mProblems);
        }
    }

    /** Logs, and never throws: the store sits on the home screen's start-up path. */
    private static void warn(@NonNull String message) {
        try {
            Logger.logWarn("DockLayoutStore", message);
        } catch (RuntimeException ignored) {
            // A log that cannot be written changes nothing.
        }
    }

    private void notifyListeners() {
        mMain.run(() -> {
            DockLayouts layouts = current();
            for (Listener listener : mListeners) {
                try {
                    listener.onDockLayoutsChanged(layouts);
                } catch (RuntimeException e) {
                    warn("a listener failed: " + e);
                }
            }
        });
    }

    /**
     * Stores {@code lines} in place of every stored line, as {@link #storedLines} gave them once. Null when done; else the
     * plain reason it could not be, with nothing changed.
     */
    @Nullable
    public synchronized String putLines(@NonNull Map<String, String> lines) {
        return save(new LinkedHashMap<>(lines), shippedLayouts());
    }

    /** A copy of the stored lines, in written order. */
    @NonNull
    public synchronized Map<String, String> storedLines() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(mLines));
    }
}
