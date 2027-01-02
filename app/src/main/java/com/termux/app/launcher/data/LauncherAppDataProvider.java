package com.termux.app.launcher.data;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.launcher.icon.DockIconCache;
import com.termux.app.launcher.icon.LauncherIconStore;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class LauncherAppDataProvider {

    private static LauncherAppDataProvider instance;

    private final Context context;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = newIdleFriendlyExecutor();
    private final LauncherIconResolver iconResolver;
    private final IconPackRepository iconPackRepository;
    private final LauncherIconStore iconStore;
    /** Memoized {@link #iconPackIdentity()}; null means "ask the packages again". */
    @Nullable private String iconPackIdentity;
    /** How many times all the artwork went stale: the part of the identity no package's version tells. */
    private int artworkRevision;
    private List<LauncherAppEntry> cachedApps = Collections.emptyList();
    private final Map<String, LauncherAppEntry> cachedById = new LinkedHashMap<>();
    private final Map<String, LauncherAppEntry> cachedFirstByPackage = new HashMap<>();
    private final Map<String, LauncherAppEntry> cachedDefaultByPackage = new HashMap<>();
    private final Map<Character, List<LauncherAppEntry>> letterBuckets = new HashMap<>();
    private final List<Runnable> pendingRefreshCallbacks = new ArrayList<>();
    private final List<WeakReference<IconArtworkListener>> artworkListeners = new ArrayList<>();
    /** Written under the lock, read without it. */
    private volatile int catalogueRevision;
    private final LauncherHiddenAppsStore hiddenAppsStore;
    private final LauncherHiddenAppsStore frequentHiddenAppsStore;
    private boolean loaded;
    /** The catalogue in force holds an entry resolved from a stand-in. See {@link #onIconPackLanded}. */
    private boolean catalogueHasStandIns;
    private boolean loading;
    private boolean refreshing;
    private int refreshGeneration;

    private LauncherAppDataProvider(@NonNull Context context) {
        this.context = context.getApplicationContext();
        this.iconResolver = new LauncherIconResolver(this.context);
        this.iconPackRepository = IconPackRepository.getInstance(this.context);
        this.hiddenAppsStore = new LauncherHiddenAppsStore(this.context);
        this.frequentHiddenAppsStore = LauncherHiddenAppsStore.ofFrequentApps(this.context);
        this.iconStore = new LauncherIconStore(
            this.context.getResources(),
            // Sized by the phone already, so only a memory step-down shrinks it (ADR 0065).
            Math.max(1, Math.round(DockIconCache.memoryClassMb(this.context)
                * com.termux.app.memory.MemoryBudget.of(this.context).stepDownFactor())),
            new LauncherIconStore.ArtworkLoader() {
                @Nullable @Override
                public Drawable load(@NonNull AppRef ref) {
                    return loadArtwork(ref).drawable;
                }

                @NonNull @Override
                public LauncherIconStore.Artwork loadArtwork(@NonNull AppRef ref) {
                    if (com.termux.app.x11.X11Apps.isLinuxApp(ref))
                        return LauncherIconStore.Artwork.kept(linuxAppIcon(ref));
                    if (com.termux.app.launcher.LauncherEntries.isEntry(ref))
                        return LauncherIconStore.Artwork.kept(launcherEntryIcon(ref));
                    LauncherIconResolver.ResolvedIcon resolved = iconResolver.resolveDetailed(ref, null, null);
                    return resolved.provisional ? LauncherIconStore.Artwork.standIn(resolved.drawable)
                        : LauncherIconStore.Artwork.kept(resolved.drawable);
                }
            });
        // A pack the main thread drew stand-ins for has been parsed: every surface draws again.
        this.iconPackRepository.setPackLandedListener(this::onIconPackLanded);
        watchIconLook();
    }

    /**
     * What Settings changes about every icon: its size and Monochrome icons. Held so the
     * preferences' weak reference to it lives as long as the provider.
     */
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener iconLookListener =
        (prefs, key) -> {
            if (com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                    .KEY_APP_LAUNCHER_DRAWER_ICON_SIZE.equals(key)) {
                // A raised cap dropped the store; the renders made from the old artwork are stale
                // with it.
                if (applyIconSizes(prefs)) reloadArtwork();
            } else if (com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                    .KEY_APP_LAUNCHER_BW_ICONS.equals(key)) {
                applyMonochrome();
                reloadArtwork();
            }
        };

    /** Every icon the store hands out is grey while Monochrome icons is on. */
    private void applyMonochrome() {
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context, false);
        iconStore.setMonochrome(preferences != null && preferences.isAppLauncherBwIconsEnabled());
    }

    /**
     * Keeps the store's artwork cap on the largest icon any surface will draw: the drawer's Icon
     * size step (Auto is 48dp) and Home's size preset, never less than the dock's 48dp. A larger
     * icon on a dense screen needs more pixels than the base cap keeps. Follows Monochrome icons too.
     */
    private void watchIconLook() {
        android.content.SharedPreferences prefs = context.getSharedPreferences(
            com.termux.shared.termux.TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE);
        applyIconSizes(prefs);
        applyMonochrome();
        prefs.registerOnSharedPreferenceChangeListener(iconLookListener);
        // Home draws IconSizeCap.effective(layout size, published cap): the cap is published after
        // layout and the layout size can change on its own, so both re-run the policy, off the
        // layout pass, coalesced.
        com.termux.app.dock.IconSizeCap.setPublishListener(publishListener);
        com.termux.app.place.layout.LayoutStore.shared(context).addListener(layoutListener);
    }

    private final Runnable publishListener = this::scheduleIconSizeRefresh;
    private final com.termux.app.place.layout.LayoutStore.Listener layoutListener =
        layouts -> scheduleIconSizeRefresh();

    /**
     * Test-only: drops the shared instance and the listeners it registered, so a test that
     * builds a fresh provider leaves none behind on a dead one. The app keeps one for the process.
     */
    @androidx.annotation.VisibleForTesting
    public static synchronized void resetForTest() {
        if (instance == null) return;
        instance.stopWatchingIconLook();
        instance = null;
    }

    private void stopWatchingIconLook() {
        context.getSharedPreferences(
            com.termux.shared.termux.TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(iconLookListener);
        com.termux.app.dock.IconSizeCap.clearPublishListener(publishListener);
        com.termux.app.place.layout.LayoutStore.shared(context).removeListener(layoutListener);
        iconSizeHandler.removeCallbacks(iconSizeRefresh);
        executor.shutdown();
    }

    private final android.os.Handler iconSizeHandler =
        new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable iconSizeRefresh = this::refreshIconSizes;

    /**
     * Android's Display size moved: the same icons take a different number of pixels now. The
     * artwork loads again whatever the cap does, since a plain bitmap icon was picked for the old
     * scale and is never enlarged.
     */
    @androidx.annotation.MainThread
    public void onDisplayScaleChanged() {
        applyIconSizes(iconSizePreferences());
        reloadArtwork();
    }

    /**
     * Every icon is loaded and drawn again at its present size. The app list stays meanwhile: the
     * Dock redraws its pins from it, and a pin it could not find there would be left out.
     */
    private void reloadArtwork() {
        dropArtwork();
        refreshAsync(null, this::notifyIconArtworkInvalidated);
    }

    private void refreshIconSizes() {
        if (applyIconSizes(iconSizePreferences())) reloadArtwork();
    }

    private android.content.SharedPreferences iconSizePreferences() {
        return context.getSharedPreferences(
            com.termux.shared.termux.TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE);
    }

    private void scheduleIconSizeRefresh() {
        iconSizeHandler.removeCallbacks(iconSizeRefresh);
        iconSizeHandler.post(iconSizeRefresh);
    }

    /** @return true when the store's cap rose and it was dropped. */
    private boolean applyIconSizes(@NonNull android.content.SharedPreferences prefs) {
        float largest = com.termux.app.launcher.widget.HomeIconSize.DOCK_ICON_DP;
        try {
            String drawer = prefs.getString(com.termux.shared.termux.settings.preferences
                .TermuxPreferenceConstants.TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_ICON_SIZE, null);
            if (drawer != null) largest = Math.max(largest, Integer.parseInt(drawer.trim()));
        } catch (RuntimeException ignored) {
            // "auto" and garbage read as Auto's 48dp.
        }
        try {
            // The size Home really draws (layout size held to the dock's published cap).
            largest = Math.max(largest,
                com.termux.app.launcher.home.HomeSettings.iconStyle(context).iconDp);
        } catch (RuntimeException ignored) {
            // An unreadable Home size draws at the dock's.
        }
        boolean raised = iconStore.setLargestIconDp(largest);
        iconResolver.setArtworkCapPx(iconStore.capPx());
        return raised;
    }

    /**
     * Runs on the parse thread when a pack the main thread was told is pending lands. Nothing
     * kept a stand-in, so redrawing is all it takes; a catalogue built on the main thread in that
     * window (a blocking load) carries stand-in entries and is rebuilt first.
     */
    private void onIconPackLanded() {
        boolean rebuild;
        synchronized (this) {
            rebuild = loaded && catalogueHasStandIns;
        }
        if (rebuild) refreshAsync(null, this::notifyIconArtworkInvalidated);
        else mainHandler.post(this::notifyIconArtworkInvalidated);
    }

    /**
     * The Linux apps the last listing found, by id. The icon store asks for one drawable at a
     * time, and a scan now reads every container's desktop files as well as the prefix's, so
     * answering from the listing the drawer was just built from is what keeps a full scan from
     * happening once per tile. An id that is not in it — a pin from before the display was
     * switched on — still falls back to a scan.
     */
    @NonNull
    private volatile Map<String, com.termux.app.x11.LinuxAppCatalog.LinuxApp> linuxAppsById =
        Collections.emptyMap();

    /**
     * A Linux app's icon, from the prefix or from the container it is installed in, or a coloured
     * plate for one that brings none.
     */
    @NonNull
    private Drawable linuxAppIcon(@NonNull AppRef ref) {
        String id = com.termux.app.x11.X11Apps.desktopId(ref);
        com.termux.app.x11.LinuxAppCatalog.LinuxApp app = linuxAppsById.get(id);
        if (app == null) {
            app = com.termux.app.x11.LinuxAppCatalog.lookUp(com.termux.app.x11.LinuxAppCatalog.roots(), id);
        }
        return linuxAppIcon(id, app == null ? null : com.termux.app.x11.LinuxAppIcons.find(app));
    }

    @NonNull
    private Drawable linuxAppIcon(@NonNull String id, @Nullable java.io.File file) {
        Drawable icon = file == null ? null
            : com.termux.app.x11.LinuxAppIcons.load(context.getResources(), file);
        return icon != null ? icon : com.termux.app.x11.LinuxAppIcons.plate(context, id);
    }

    /** The mark the launcher's own entries wear: a prompt for Terminal, a screen for Display. */
    @Nullable
    private Drawable launcherEntryIcon(@NonNull AppRef ref) {
        String id = com.termux.app.launcher.LauncherEntries.idOf(ref);
        int icon = com.termux.app.launcher.LauncherEntries.DISPLAY.equals(id)
            ? com.termux.R.drawable.ic_symbol_desktop_windows
            : com.termux.app.launcher.LauncherEntries.ASSISTANT.equals(id)
                ? com.termux.R.drawable.ic_rl_assistant : com.termux.R.drawable.ic_symbol_terminal;
        return androidx.core.content.ContextCompat.getDrawable(context, icon);
    }

    /**
     * The launcher's own entries: Terminal and Assistant always, and Display wherever
     * Linux apps are listed — a build with the server and Show Linux apps in drawer on. The
     * drawer itself leaves them out ({@link #getDrawerApps()}).
     */
    private void addLauncherEntries(@NonNull Snapshot snapshot) {
        addLauncherEntry(snapshot, com.termux.app.launcher.LauncherEntries.terminal(),
            context.getString(com.termux.R.string.launcher_entry_terminal));
        addLauncherEntry(snapshot, com.termux.app.launcher.LauncherEntries.assistant(),
            context.getString(com.termux.R.string.launcher_entry_assistant));
        if (!listsLinuxApps(com.termux.app.x11.X11ServerSupport.isAvailable(context), showLinuxApps())) return;
        addLauncherEntry(snapshot, com.termux.app.launcher.LauncherEntries.display(),
            context.getString(com.termux.R.string.launcher_entry_display));
    }

    /** Whether the catalogue as it stands lists Linux apps: the Display entry comes and goes with them. */
    public synchronized boolean hasLinuxApps() {
        return cachedById.containsKey(com.termux.app.launcher.LauncherEntries.display().stableId());
    }

    /** Show Linux apps in drawer, at its default when the preferences cannot be read. */
    private boolean showLinuxApps() {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        return prefs == null
            ? com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                .DEFAULT_X11_DRAWER_APPS
            : prefs.isX11DrawerAppsEnabled();
    }

    /**
     * Whether the catalogue lists Linux apps and the Display entry: a build with the server and
     * Show Linux apps in drawer on. Nothing else decides it — not whether a display runs.
     */
    static boolean listsLinuxApps(boolean x11Server, boolean showLinuxApps) {
        return x11Server && showLinuxApps;
    }

    /**
     * What the desktop files looked like when the catalogue last listed the Linux apps, as
     * {@link com.termux.app.x11.LinuxAppCatalog#signature}; {@link #UNLISTED} before any listing.
     */
    private volatile long linuxAppsSignature = UNLISTED;
    private static final long UNLISTED = Long.MIN_VALUE;

    /**
     * Whether desktop files came or went since the catalogue listed the Linux apps. A loaded
     * catalogue only; a build without the server, or with Show Linux apps off, is never stale.
     * File work (a stat per directory): call off the main thread.
     */
    boolean linuxAppsStale() {
        synchronized (this) {
            if (!loaded) return false;
        }
        if (!listsLinuxApps(com.termux.app.x11.X11ServerSupport.isAvailable(context), showLinuxApps())) return false;
        return com.termux.app.x11.LinuxAppCatalog.signature(
            com.termux.app.x11.LinuxAppCatalog.roots()) != linuxAppsSignature;
    }

    /**
     * Re-list the catalogue in the background if desktop files changed since it last listed the
     * Linux apps — a {@code pkg install} in a pane leaves no broadcast and no resume behind — and
     * run {@code onChanged} on the main thread once the new catalogue is in. Nothing happens when
     * nothing changed, so a surface about to show the catalogue (the palette) can ask every time.
     */
    public void refreshIfLinuxAppsChanged(@Nullable Runnable onChanged) {
        if (!com.termux.app.x11.X11ServerSupport.isAvailable(context)) return;
        executor.execute(() -> {
            if (linuxAppsStale()) {
                // The same change may be a distro that was just installed: it needs its sound.
                com.termux.app.sound.LauncherSound.get(context).onContainersMaybeChanged();
                refreshAsync(null, onChanged);
            }
        });
    }

    /**
     * {@link #getAllAppsBlocking()}, re-listed first when desktop files changed since the last
     * listing, for a caller that resolves one app by name now (launcherctl) and must not answer
     * "not found" for one installed a moment ago. Blocks on the scan; never call it on the main
     * thread.
     */
    @NonNull
    public List<LauncherAppEntry> getAllAppsWithCurrentLinuxAppsBlocking() {
        List<LauncherAppEntry> apps = getAllAppsBlocking();
        if (!linuxAppsStale()) return apps;
        Snapshot snapshot = loadSnapshot();
        synchronized (this) {
            // A newer load is not overtaken; this one simply lands first.
            applySnapshotLocked(snapshot);
            return visibleOnly(cachedApps);
        }
    }

    private void addLauncherEntry(@NonNull Snapshot snapshot, @NonNull AppRef ref,
                                  @NonNull String label) {
        if (snapshot.byId.containsKey(ref.stableId())) return;
        iconStore.prime(ref, launcherEntryIcon(ref));
        LauncherAppEntry entry = new LauncherAppEntry(ref, label, null, false,
            ApplicationInfo.CATEGORY_UNDEFINED, 0L);
        snapshot.apps.add(entry);
        snapshot.byId.put(ref.stableId(), entry);
        char key = normalizeLetter(label.isEmpty() ? '#' : label.charAt(0));
        List<LauncherAppEntry> bucket = snapshot.letterBuckets.get(key);
        if (bucket == null) {
            bucket = new ArrayList<>();
            snapshot.letterBuckets.put(key, bucket);
        }
        bucket.add(entry);
    }

    /**
     * The Linux apps in the prefix and in every installed distro container, when the user wants
     * them listed (Show Linux apps in drawer); nothing else decides it. They are catalogue entries
     * like any other — ranked, pinnable, searchable — under the reserved package
     * {@link com.termux.app.x11.X11Apps#PACKAGE}; a tap runs them on the display, opening a
     * display window if none is up.
     */
    private void addLinuxApps(@NonNull Snapshot snapshot) {
        linuxAppsById = Collections.emptyMap();
        if (!listsLinuxApps(com.termux.app.x11.X11ServerSupport.isAvailable(context), showLinuxApps())) return;
        List<com.termux.app.x11.LinuxAppCatalog.Root> roots = com.termux.app.x11.LinuxAppCatalog.roots();
        // Read before the scan: a file landing during it shows as a change next time, not as none.
        linuxAppsSignature = com.termux.app.x11.LinuxAppCatalog.signature(roots);
        Map<String, com.termux.app.x11.LinuxAppCatalog.LinuxApp> byId = new HashMap<>();
        for (com.termux.app.x11.LinuxAppCatalog.LinuxApp app
                : com.termux.app.x11.LinuxAppCatalog.scan(roots)) {
            byId.put(app.id, app);
            AppRef ref = com.termux.app.x11.X11Apps.ref(app.id);
            if (snapshot.byId.containsKey(ref.stableId())) continue;
            java.io.File icon = com.termux.app.x11.LinuxAppIcons.find(app);
            iconStore.prime(ref, linuxAppIcon(app.id, icon));
            LauncherAppEntry entry = new LauncherAppEntry(ref, app.name, null, false,
                ApplicationInfo.CATEGORY_UNDEFINED, 0L,
                icon == null ? 0L : 31L * icon.getPath().hashCode() + icon.lastModified());
            snapshot.apps.add(entry);
            snapshot.byId.put(ref.stableId(), entry);
            char key = normalizeLetter(app.name.isEmpty() ? '#' : app.name.charAt(0));
            List<LauncherAppEntry> bucket = snapshot.letterBuckets.get(key);
            if (bucket == null) {
                bucket = new ArrayList<>();
                snapshot.letterBuckets.put(key, bucket);
            }
            bucket.add(entry);
        }
        linuxAppsById = byId;
    }

    /**
     * Where an app's raw artwork lives. Catalogue entries carry identity, not pixels — see
     * {@link LauncherIconStore} — so anything that wants to draw an app's own icon asks here.
     */
    @NonNull
    public LauncherIconStore icons() {
        return iconStore;
    }

    /**
     * {@code entry}'s icon with {@code pack} in the global icon pack's place ("" for the system's
     * icons), for a place with a pack of its own. Nothing here holds it: the caller keeps what it
     * draws. Waits while the pack is parsed.
     */
    @WorkerThread
    @Nullable
    public Drawable artworkFrom(@NonNull LauncherAppEntry entry, @NonNull String pack) {
        AppRef ref = entry.appRef;
        // What no icon pack dresses is the same everywhere.
        if (entry.icon != null || com.termux.app.x11.X11Apps.isLinuxApp(ref)
            || com.termux.app.launcher.LauncherEntries.isEntry(ref)) return iconStore.artwork(entry);
        return iconStore.dressed(iconResolver.resolveFrom(pack, ref).drawable);
    }

    /**
     * The icon-pack configuration now in force, as a token that changes whenever the treatment
     * does, and whenever all the artwork went stale ({@link #dropArtwork}: a pack one app's icon
     * was chosen from was updated, a pack's calendar turned its day). Every cache of treated artwork keys on it — the store here, and the rendered-icon
     * caches that live with their surfaces — so a pack switch cannot serve a render made under the
     * previous pack. Read from the packages once and held until an invalidation.
     */
    @NonNull
    public synchronized String iconPackIdentity() {
        if (iconPackIdentity == null) {
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context, false);
            iconPackIdentity = preferences == null ? "" : iconPackRepository.activeIconPackIdentity(
                preferences.getAppLauncherIconPackPackage(),
                preferences.getAppLauncherPinnedIconPackPackage());
            iconPackIdentity += "#" + artworkRevision;
            iconStore.setIconPackIdentity(iconPackIdentity);
        }
        return iconPackIdentity;
    }

    /** Nothing drawn until now is good: the raw artwork goes, and every drawing is filed under a new identity. */
    private synchronized void dropArtwork() {
        artworkRevision++;
        iconPackIdentity = null;
        iconStore.invalidateAll();
        // Named now, so what the coming scan puts in the store is already filed under it.
        iconPackIdentity();
    }

    /**
     * The provider if one has already been built, and null otherwise. Clearing a cache is not a
     * reason to construct the thing that owns it: there is nothing held to clear until something
     * has asked for artwork, and building a catalogue provider as a side effect of an invalidation
     * pulls the whole icon-resolution stack up with it.
     */
    @Nullable
    public static synchronized LauncherAppDataProvider peekInstance() {
        return instance;
    }

    /** Shorthand for {@code getInstance(context).icons().artwork(entry)}. */
    @Nullable
    public static Drawable artworkFor(@NonNull Context context,
                                      @Nullable LauncherAppEntry entry) {
        return getInstance(context).icons().artwork(entry);
    }

    /**
     * {@code entry}'s icon for a list written in {@code ink}. The launcher's own entries wear a bare
     * glyph, white wherever nothing else is said, which a light sheet swallows: they get the ink, on
     * a copy of their own. Every other icon is as {@link #artworkFor(Context, LauncherAppEntry)} has it.
     */
    @Nullable
    public static Drawable artworkFor(@NonNull Context context, @Nullable LauncherAppEntry entry,
                                      @androidx.annotation.ColorInt int ink) {
        Drawable artwork = artworkFor(context, entry);
        if (artwork == null || !com.termux.app.launcher.LauncherEntries.wearsGlyph(entry)) return artwork;
        Drawable.ConstantState state = artwork.getConstantState();
        if (state == null) return artwork;
        Drawable own = state.newDrawable(context.getResources()).mutate();
        own.setTint(ink);
        return own;
    }

    @NonNull
    private static ExecutorService newIdleFriendlyExecutor() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
            0, 1, 15L, TimeUnit.SECONDS, new LinkedBlockingQueue<>()
        );
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    @NonNull
    public static synchronized LauncherAppDataProvider getInstance(@NonNull Context context) {
        if (instance == null) {
            instance = new LauncherAppDataProvider(context);
        }
        return instance;
    }

    /**
     * Empties the list and drops the callbacks waiting for it, telling nobody: until someone loads it
     * again, whatever reads it (the Dock's pins, the drawer) finds no apps. A change to a loaded list
     * goes through {@link #refreshAsync}, which serves the old one until the new one is in.
     */
    public synchronized void invalidate() {
        refreshGeneration++;
        iconPackIdentity = null;
        terminalEntry = null;
        loading = false;
        loaded = false;
        refreshing = false;
        cachedApps = Collections.emptyList();
        cachedById.clear();
        cachedFirstByPackage.clear();
        cachedDefaultByPackage.clear();
        letterBuckets.clear();
        pendingRefreshCallbacks.clear();
        // A caller waiting on the abandoned load scans for itself now.
        notifyAll();
    }

    /**
     * Everything an icon-pack change makes stale, in one call: the catalogue, the raw artwork
     * store, the parsed pack resources, and — through {@link IconArtworkListener} — the
     * rendered-icon caches that live with the surfaces drawing them.
     *
     * <p>This exists because {@link #invalidate()} alone resets catalogue state and nothing else,
     * while the settings screen that changes the pack has only the provider to talk to. The dock
     * therefore kept drawing the previous pack until some unrelated gesture rebound its rows.
     */
    public void invalidateIconArtwork() {
        invalidateIconArtwork(false);
    }

    /**
     * {@link #invalidateIconArtwork()}, optionally keeping the parsed packs (a pack's name map,
     * no pixels; a few are held, and a pack whose version moved is parsed again when it is
     * next asked for). The Icons mode parses the chosen pack off the main thread first
     * ({@link #warmIconPack}) and then switches with this, so the dock's redraw on the main thread
     * finds the parse waiting.
     */
    public void invalidateIconArtwork(boolean keepParsedPacks) {
        // The resolver and this provider share the process-wide repository, so this one call
        // drops the parsed packs and the pack resources, and keeping them means not calling it.
        if (!keepParsedPacks)
            iconResolver.clearCache();
        if (hasLoadedApps()) {
            reloadArtwork();
            return;
        }
        // A first load under way resolves against the packs as they were: it is abandoned.
        dropArtwork();
        invalidate();
        mainHandler.post(this::notifyIconArtworkInvalidated);
    }

    /** Parses {@code packageName} so the next icon from it is quick; slow, so off the main thread. */
    public void warmIconPack(@Nullable String packageName) {
        iconResolver.warmPack(packageName);
    }

    /**
     * Something holding renders made from this provider's artwork — a dock row, a drawer — that
     * has to be told when the artwork behind them changed. Registered weakly: a surface that has
     * gone away is not a reason to keep it alive, and the provider outlives every view.
     */
    public interface IconArtworkListener {
        /** All the artwork changed (an icon pack, a larger icon size): nothing held is good. */
        void onIconArtworkInvalidated();

        /**
         * An app was updated or installed and the catalogue lists it now, or one left it. Drawings are filed by
         * {@link LauncherAppEntry#artworkId}, so asking again with the new entries is all it takes.
         * For a surface that no refresh of its own redraws.
         */
        default void onAppIconsUpdated() {}
    }

    public synchronized void addIconArtworkListener(@NonNull IconArtworkListener listener) {
        for (WeakReference<IconArtworkListener> held : artworkListeners) {
            if (held.get() == listener) return;
        }
        artworkListeners.add(new WeakReference<>(listener));
    }

    public synchronized void removeIconArtworkListener(@NonNull IconArtworkListener listener) {
        for (int i = artworkListeners.size() - 1; i >= 0; i--) {
            IconArtworkListener held = artworkListeners.get(i).get();
            if (held == null || held == listener) artworkListeners.remove(i);
        }
    }

    private void notifyIconArtworkInvalidated() {
        tellArtworkListeners(IconArtworkListener::onIconArtworkInvalidated);
    }

    private void tellArtworkListeners(@NonNull java.util.function.Consumer<IconArtworkListener> what) {
        List<IconArtworkListener> live = new ArrayList<>();
        synchronized (this) {
            for (int i = artworkListeners.size() - 1; i >= 0; i--) {
                IconArtworkListener held = artworkListeners.get(i).get();
                if (held == null) artworkListeners.remove(i);
                else live.add(held);
            }
        }
        for (IconArtworkListener listener : live) what.accept(listener);
    }

    /** Moves on whenever another catalogue is served: an entry looked up under an older one is asked for again. */
    public int catalogueRevision() {
        return catalogueRevision;
    }

    public synchronized boolean hasLoadedApps() {
        return loaded;
    }

    /**
     * Test-only: starts the catalogue scan and returns once it has run, so the warm-up callbacks
     * are already posted and {@link #hasLoadedApps()} holds. A test then drains the main looper
     * once and nothing from the scan can land later.
     */
    @androidx.annotation.VisibleForTesting
    public void loadBlockingForTest() {
        warmAsync(null);
        try {
            // One worker, FIFO: this runs after the scan.
            executor.submit(() -> { }).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("catalogue scan did not finish", e);
        }
    }

    public void warmAsync(@Nullable Runnable callback) {
        boolean shouldStartLoad = false;
        int generationToLoad = -1;
        synchronized (this) {
            if (callback != null) {
                pendingRefreshCallbacks.add(callback);
            }
            if (loaded) {
                // While a refresh is in flight the current snapshot is about to be replaced;
                // hold the callbacks so they fire once against the fresh data instead of now
                // against the stale one.
                if (!refreshing) {
                    dispatchRefreshCallbacksLocked();
                }
                return;
            }
            if (!loading) {
                loading = true;
                generationToLoad = ++refreshGeneration;
                shouldStartLoad = true;
            }
        }
        if (!shouldStartLoad) {
            return;
        }

        final int capturedGeneration = generationToLoad;
        executor.execute(() -> {
            Snapshot snapshot = loadSnapshot();
            List<Runnable> callbacks;
            synchronized (LauncherAppDataProvider.this) {
                if (capturedGeneration != refreshGeneration) {
                    return;
                }
                applySnapshotLocked(snapshot);
                callbacks = new ArrayList<>(pendingRefreshCallbacks);
                pendingRefreshCallbacks.clear();
            }
            for (Runnable pending : callbacks) {
                if (pending != null) {
                    mainHandler.post(pending);
                }
            }
        });
    }

    /**
     * Reloads the catalogue in the background while the current snapshot keeps serving reads —
     * unlike {@link #invalidate()} + {@link #warmAsync}, callers never observe an empty list, so
     * the drawer grid and dock stay populated across a package change instead of blanking for the
     * whole rebuild.
     *
     * <p>{@code changedPackages} names the packages a broadcast reported as touched: entries from
     * any other package are reused from the previous snapshot (same object, icon resolution
     * skipped) when their label and package update time are unchanged. Pass {@code null} when the
     * change scope is unknown (or icons must re-render, e.g. dynamic calendar day flips) to force
     * a full rebuild of every entry.
     */
    public void refreshAsync(@Nullable Set<String> changedPackages, @Nullable Runnable callback) {
        boolean cold;
        Map<String, LauncherAppEntry> previousById = null;
        int generationToLoad = -1;
        synchronized (this) {
            if (callback != null) {
                pendingRefreshCallbacks.add(callback);
            }
            cold = !loaded;
            if (!cold) {
                generationToLoad = ++refreshGeneration;
                refreshing = true;
                if (changedPackages != null) {
                    previousById = new LinkedHashMap<>(cachedById);
                }
            }
        }
        if (cold) {
            // Nothing on screen to preserve; the plain warm-up path already serves this case and
            // will drain the callback queued above.
            warmAsync(null);
            return;
        }
        final int capturedGeneration = generationToLoad;
        final Map<String, LauncherAppEntry> reusableById = previousById;
        final Set<String> changed = changedPackages;
        executor.execute(() -> {
            Snapshot snapshot = loadSnapshot(reusableById, changed);
            List<Runnable> callbacks;
            synchronized (LauncherAppDataProvider.this) {
                if (capturedGeneration != refreshGeneration) {
                    return;
                }
                applySnapshotLocked(snapshot);
                callbacks = new ArrayList<>(pendingRefreshCallbacks);
                pendingRefreshCallbacks.clear();
            }
            for (Runnable pending : callbacks) {
                if (pending != null) {
                    mainHandler.post(pending);
                }
            }
        });
    }

    /**
     * {@link #refreshAsync} for a package change, {@code landed} run on the main thread once the
     * new snapshot is in. An update to an icon pack in use, or a change of unknown scope
     * ({@code null}), draws every icon again: each entry is rebuilt against the packs as they are
     * now, and the surfaces holding renders are told, after {@code landed}.
     */
    public void refreshAfterPackageChange(@Nullable Set<String> changedPackages, @Nullable Runnable landed) {
        if (changedPackages != null && !touchesIconPackInUse(changedPackages)) {
            refreshAsync(changedPackages, landed);
            return;
        }
        iconResolver.clearCache();
        dropArtwork();
        refreshAsync(null, () -> {
            if (landed != null) landed.run();
            notifyIconArtworkInvalidated();
        });
    }

    /** Whether one of {@code changedPackages} is an icon pack that dresses any app's icon now. */
    private boolean touchesIconPackInUse(@NonNull Set<String> changedPackages) {
        Set<String> packs = new java.util.HashSet<>();
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context, false);
        if (preferences != null) {
            packs.add(preferences.getAppLauncherIconPackPackage());
            packs.add(preferences.getAppLauncherPinnedIconPackPackage());
        }
        LauncherConfigRepository.getInstance(context).loadSnapshot().addIconPacks(packs);
        return CatalogueRefreshPlan.touchesIconPack(changedPackages, packs);
    }

    private void applySnapshotLocked(@NonNull Snapshot snapshot) {
        if (loaded && changesIcons(cachedById, snapshot.byId))
            mainHandler.post(() -> tellArtworkListeners(IconArtworkListener::onAppIconsUpdated));
        catalogueRevision++;
        cachedApps = immutableEntryList(snapshot.apps);
        cachedById.clear();
        cachedById.putAll(snapshot.byId);
        cachedFirstByPackage.clear();
        cachedFirstByPackage.putAll(snapshot.firstByPackage);
        cachedDefaultByPackage.clear();
        cachedDefaultByPackage.putAll(snapshot.defaultByPackage);
        cacheLetterBuckets(snapshot.letterBuckets);
        catalogueHasStandIns = snapshot.hasStandIns;
        loaded = true;
        loading = false;
        refreshing = false;
        notifyAll();
    }

    /** Whether an app came, went or changed its version between {@code previous} and {@code next}. */
    private static boolean changesIcons(@NonNull Map<String, LauncherAppEntry> previous,
                                         @NonNull Map<String, LauncherAppEntry> next) {
        if (previous.size() != next.size()) return true;
        for (Map.Entry<String, LauncherAppEntry> listed : next.entrySet()) {
            LauncherAppEntry before = previous.get(listed.getKey());
            if (before == null || before.artworkVersion != listed.getValue().artworkVersion) return true;
        }
        return false;
    }

    /**
     * The one store behind {@link #getAllApps()}'s filtering — shared rather than re-created, so
     * a settings screen that edits it and this always-live provider never disagree. See the
     * store's own class comment.
     */
    @NonNull
    public LauncherHiddenAppsStore hiddenApps() {
        return hiddenAppsStore;
    }

    /** The apps the user hid from the Dock's Frequent apps item; the drawer still shows them. */
    @NonNull
    public LauncherHiddenAppsStore frequentHiddenApps() {
        return frequentHiddenAppsStore;
    }

    @NonNull
    public synchronized List<LauncherAppEntry> getAllApps() {
        return visibleOnly(cachedApps);
    }

    /**
     * What the drawer lists: {@link #getAllApps()} without the launcher's own entries. Those are
     * put on the Dock or Home from edit mode, and the palette finds them by name.
     */
    @NonNull
    public List<LauncherAppEntry> getDrawerApps() {
        List<LauncherAppEntry> apps = new ArrayList<>(getAllApps());
        apps.removeIf(entry -> com.termux.app.launcher.LauncherEntries.isEntry(entry.appRef));
        return apps;
    }

    @NonNull
    public List<LauncherAppEntry> getAllAppsBlocking() {
        return visibleOnly(ensureLoadedBlocking());
    }

    /**
     * Every app the catalogue holds, hidden ones included — for the settings screen that lists
     * every drawer app so a hidden one can be found again and un-hidden. Every other caller wants
     * {@link #getAllAppsBlocking()} instead, which leaves hidden apps out.
     */
    @NonNull
    public List<LauncherAppEntry> getAllAppsIncludingHiddenBlocking() {
        return ensureLoadedBlocking();
    }

    /**
     * How long {@link #ensureLoadedBlocking} waits on a warm-up already scanning before it scans
     * for itself, as it always did. Only a load that has wedged gets near it.
     */
    private static final long IN_FLIGHT_LOAD_WAIT_MS = 10_000L;

    @NonNull
    private List<LauncherAppEntry> ensureLoadedBlocking() {
        synchronized (this) {
            if (loaded) {
                return cachedApps;
            }
            // A warm-up is already scanning the package manager: wait for its snapshot rather
            // than starting a second full scan beside it. applySnapshotLocked and invalidate
            // both notify, so the wait ends as soon as the load lands or is abandoned.
            long deadline = android.os.SystemClock.uptimeMillis() + IN_FLIGHT_LOAD_WAIT_MS;
            while (loading && !loaded) {
                long remaining = deadline - android.os.SystemClock.uptimeMillis();
                if (remaining <= 0) break;
                try {
                    wait(remaining);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            if (loaded) {
                return cachedApps;
            }
        }

        Snapshot snapshot = loadSnapshot();
        synchronized (this) {
            applySnapshotLocked(snapshot);
            return cachedApps;
        }
    }

    /**
     * Drops hidden apps from a list the catalogue produced. Left out entirely: {@link #findByRef},
     * {@link #findFirstByPackage} and {@link #findDefaultByPackage}, which a pin, a folder member
     * or a terminal "open <package>" command still needs to resolve after the app it names is
     * hidden — hiding removes an app from discovery, not from what already points at it.
     */
    @NonNull
    private List<LauncherAppEntry> visibleOnly(@NonNull List<LauncherAppEntry> apps) {
        if (apps.isEmpty() || hiddenAppsStore.isEmpty()) return apps;
        return filterHidden(apps, hiddenAppsStore.hiddenStableIds());
    }

    /**
     * The filter itself, kept pure and static so it is testable against a hand-built list —
     * including a Linux app's container-qualified {@code AppRef} — without a package-manager
     * scan. Matches by {@link AppRef#stableId()}, the same id pins, folders and rankings key on.
     */
    @NonNull
    static List<LauncherAppEntry> filterHidden(@NonNull List<LauncherAppEntry> apps,
                                               @NonNull Set<String> hiddenStableIds) {
        if (apps.isEmpty() || hiddenStableIds.isEmpty()) return apps;
        List<LauncherAppEntry> visible = new ArrayList<>(apps.size());
        for (LauncherAppEntry entry : apps) {
            if (!hiddenStableIds.contains(entry.appRef.stableId())) visible.add(entry);
        }
        return visible;
    }

    @Nullable
    public synchronized LauncherAppEntry findByRef(@NonNull AppRef ref) {
        LauncherAppEntry entry = cachedById.get(ref.stableId());
        if (entry == null && com.termux.app.launcher.LauncherEntries.isAlwaysListed(ref)) {
            // Terminal is in every catalogue, so it resolves even while none is loaded (before
            // the first load, after an invalidate): the dock's prune of unresolvable pins must
            // never take the way back to the Terminal off the row.
            entry = com.termux.app.launcher.LauncherEntries.ASSISTANT.equals(
                com.termux.app.launcher.LauncherEntries.idOf(ref)) ? assistantEntry() : terminalEntry();
        }
        return entry;
    }

    @Nullable private LauncherAppEntry terminalEntry;
    @Nullable private LauncherAppEntry assistantEntry;

    @NonNull
    private LauncherAppEntry assistantEntry() {
        if (assistantEntry == null) {
            assistantEntry = new LauncherAppEntry(com.termux.app.launcher.LauncherEntries.assistant(),
                context.getString(com.termux.R.string.launcher_entry_assistant), null, false,
                ApplicationInfo.CATEGORY_UNDEFINED, 0L);
        }
        return assistantEntry;
    }

    @NonNull
    private LauncherAppEntry terminalEntry() {
        if (terminalEntry == null) {
            terminalEntry = new LauncherAppEntry(com.termux.app.launcher.LauncherEntries.terminal(),
                context.getString(com.termux.R.string.launcher_entry_terminal), null, false,
                ApplicationInfo.CATEGORY_UNDEFINED, 0L);
        }
        return terminalEntry;
    }

    @Nullable
    public synchronized LauncherAppEntry findDefaultByPackage(@NonNull String packageName) {
        LauncherAppEntry entry = cachedDefaultByPackage.get(packageName);
        if (entry == null) {
            entry = cachedFirstByPackage.get(packageName);
        }
        return entry;
    }

    /** The entry of {@code activity}; the package's default one where that is null or gone. */
    @Nullable
    public LauncherAppEntry find(@NonNull String packageName, @Nullable String activity) {
        LauncherAppEntry entry = activity == null ? null : findByRef(new AppRef(packageName, activity));
        return entry != null ? entry : findDefaultByPackage(packageName);
    }

    @Nullable
    public synchronized LauncherAppEntry findFirstByPackage(@NonNull String packageName) {
        LauncherAppEntry entry = cachedFirstByPackage.get(packageName);
        return entry;
    }

    @NonNull
    public synchronized List<LauncherAppEntry> getAppsForLetter(char letter) {
        List<LauncherAppEntry> bucket = letterBuckets.get(normalizeLetter(letter));
        return bucket == null ? Collections.emptyList() : visibleOnly(bucket);
    }

    private void dispatchRefreshCallbacksLocked() {
        List<Runnable> callbacks = new ArrayList<>(pendingRefreshCallbacks);
        pendingRefreshCallbacks.clear();
        for (Runnable callback : callbacks) {
            if (callback != null) {
                mainHandler.post(callback);
            }
        }
    }

    @NonNull
    private Snapshot loadSnapshot() {
        return loadSnapshot(null, null);
    }

    @NonNull
    private Snapshot loadSnapshot(@Nullable Map<String, LauncherAppEntry> previousById,
                                  @Nullable Set<String> changedPackages) {
        // Beside this scan, so the drawer finds it done instead of asking on the frame it opens.
        com.termux.app.launcher.drawer.AppDrawerSystemRoleResolver.prepare(context);
        PackageManager packageManager = context.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN, null);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> launchables = packageManager.queryIntentActivities(main, 0);
        Collections.sort(launchables, new ResolveInfo.DisplayNameComparator(packageManager));
        Map<String, ComponentName> defaultComponentsByPackage = new HashMap<>();
        // One package lookup feeds every launcher activity in that package. This load runs on the
        // provider worker; category tiles never touch PackageManager while binding.
        PackageTimesCache packageTimesByPackage = new PackageTimesCache();

        Snapshot snapshot = new Snapshot();
        for (ResolveInfo resolveInfo : launchables) {
            ActivityInfo info = resolveInfo.activityInfo;
            if (info == null || info.packageName == null || info.name == null) continue;
            CharSequence labelSequence = info.loadLabel(packageManager);
            String label = labelSequence != null ? labelSequence.toString() : info.packageName;
            AppRef ref = new AppRef(info.packageName, info.name);
            PackageTimes times = packageTimesByPackage.valueFor(ref.packageName,
                packageName -> readPackageTimes(packageManager, packageName));
            LauncherAppEntry entry = reusableEntry(previousById, changedPackages, ref, label,
                times.lastUpdateEpochMs);
            if (entry == null) {
                LauncherIconResolver.ResolvedIcon resolvedIcon = iconResolver.resolveDetailed(ref, null, null);
                // Resolved on this worker, so the first paint is as warm as it ever was — but the
                // pixels go to the budgeted store rather than onto the entry, which would keep one
                // icon per installed app alive for the life of the process. A stand-in (only a
                // load on the main thread gets one) is not kept.
                if (resolvedIcon.provisional) snapshot.hasStandIns = true;
                else iconStore.prime(ref, resolvedIcon.drawable);
                int category = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    && info.applicationInfo != null
                    ? gameNormalizedCategory(info.applicationInfo)
                    : ApplicationInfo.CATEGORY_UNDEFINED;
                entry = new LauncherAppEntry(ref, label, null,
                    resolvedIcon.iconPackArtwork, category, times.firstInstallEpochMs,
                    times.lastUpdateEpochMs);
            }
            snapshot.apps.add(entry);
            snapshot.byId.put(ref.stableId(), entry);
            if (!snapshot.firstByPackage.containsKey(ref.packageName)) {
                snapshot.firstByPackage.put(ref.packageName, entry);
            }
            ComponentName defaultComponent = defaultComponentsByPackage.get(ref.packageName);
            if (!defaultComponentsByPackage.containsKey(ref.packageName)) {
                Intent defaultIntent = packageManager.getLaunchIntentForPackage(ref.packageName);
                defaultComponent = defaultIntent == null ? null : defaultIntent.getComponent();
                defaultComponentsByPackage.put(ref.packageName, defaultComponent);
            }
            if (defaultComponent != null
                && ref.packageName.equals(defaultComponent.getPackageName())
                && normalizeActivityName(ref).equals(defaultComponent.getClassName())) {
                snapshot.defaultByPackage.put(ref.packageName, entry);
            }
            char key = normalizeLetter(label.isEmpty() ? '#' : label.charAt(0));
            List<LauncherAppEntry> bucket = snapshot.letterBuckets.get(key);
            if (bucket == null) {
                bucket = new ArrayList<>();
                snapshot.letterBuckets.put(key, bucket);
            }
            bucket.add(entry);
        }
        addProfileApps(snapshot, packageManager, defaultComponentsByPackage,
            previousById, changedPackages);
        addLinuxApps(snapshot);
        addLauncherEntries(snapshot);
        return snapshot;
    }

    /**
     * The previous snapshot's entry for {@code ref}, if the package broadcast scope and the
     * version of its artwork both say its label and icon cannot have changed. Reuse skips icon-pack
     * resolution and drawable loading — the dominant cost of a snapshot build.
     */
    @Nullable
    private static LauncherAppEntry reusableEntry(@Nullable Map<String, LauncherAppEntry> previousById,
                                                  @Nullable Set<String> changedPackages,
                                                  @NonNull AppRef ref,
                                                  @NonNull String label,
                                                  long artworkVersion) {
        if (previousById == null || changedPackages == null) return null;
        if (changedPackages.contains(ref.packageName)) return null;
        LauncherAppEntry previous = previousById.get(ref.stableId());
        return previous != null && previous.label.equals(label)
            && previous.artworkVersion == artworkVersion ? previous : null;
    }

    private void addProfileApps(@NonNull Snapshot snapshot,
                                @NonNull PackageManager packageManager,
                                @NonNull Map<String, ComponentName> defaultComponentsByPackage,
                                @Nullable Map<String, LauncherAppEntry> previousById,
                                @Nullable Set<String> changedPackages) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return;
        }
        try {
            LauncherApps launcherApps = (LauncherApps) context.getSystemService(Context.LAUNCHER_APPS_SERVICE);
            UserManager userManager = (UserManager) context.getSystemService(Context.USER_SERVICE);
            if (launcherApps == null || userManager == null) {
                return;
            }
            // Some OEM/private-space profiles are launcher-visible before (or without) appearing
            // in UserManager#getUserProfiles. Use the union so every profile Android exposes to a
            // launcher gets the same identity treatment.
            LinkedHashSet<UserHandle> profiles = new LinkedHashSet<>();
            List<UserHandle> userManagerProfiles = userManager.getUserProfiles();
            if (userManagerProfiles != null) profiles.addAll(userManagerProfiles);
            List<UserHandle> launcherProfiles = launcherApps.getProfiles();
            if (launcherProfiles != null) profiles.addAll(launcherProfiles);
            if (profiles.isEmpty()) {
                return;
            }
            UserHandle currentUser = Process.myUserHandle();
            for (UserHandle profile : profiles) {
                if (profile == null || profile.equals(currentUser)) {
                    continue;
                }
                addProfileAppsForUser(snapshot, packageManager, launcherApps, userManager,
                    profile, defaultComponentsByPackage, previousById, changedPackages);
            }
        } catch (Throwable ignored) {
            // Profile access varies by Android build. Primary-user discovery above remains valid.
        }
    }

    private void addProfileAppsForUser(@NonNull Snapshot snapshot,
                                       @NonNull PackageManager packageManager,
                                       @NonNull LauncherApps launcherApps,
                                       @NonNull UserManager userManager,
                                       @NonNull UserHandle profile,
                                       @NonNull Map<String, ComponentName> defaultComponentsByPackage,
                                       @Nullable Map<String, LauncherAppEntry> previousById,
                                       @Nullable Set<String> changedPackages) {
        try {
            List<LauncherActivityInfo> activities = launcherApps.getActivityList(null, profile);
            if (activities == null || activities.isEmpty()) {
                return;
            }
            int userId = userIdOf(profile);
            long serial = userManager.getSerialNumberForUser(profile);
            String suffix = profileSuffix(userId, serial);
            for (LauncherActivityInfo activity : activities) {
                if (activity == null || activity.getComponentName() == null) continue;
                ComponentName component = activity.getComponentName();
                String packageName = component.getPackageName();
                String activityName = component.getClassName();
                if (packageName == null || packageName.isEmpty()
                    || activityName == null || activityName.isEmpty()) {
                    continue;
                }
                String rawLabel = activity.getLabel() != null
                    ? activity.getLabel().toString() : packageName;
                String label = rawLabel + suffix;
                AppRef ref = new AppRef(packageName, activityName, userId, serial, true, suffix.trim());
                EntryMetadata metadata = readProfileMetadata(activity, Build.VERSION.SDK_INT);
                LauncherAppEntry reused = reusableEntry(previousById, changedPackages, ref, label,
                    metadata.artworkVersion);
                if (reused != null) {
                    addEntry(snapshot, packageManager, defaultComponentsByPackage, reused);
                    continue;
                }
                Drawable icon = null;
                try {
                    icon = activity.getIcon(0);
                } catch (Throwable ignored) {
                }
                // Resolve icon-pack and per-app choices for the exact profile, while keeping the
                // LauncherApps-provided profile icon as the system fallback.
                LauncherIconResolver.ResolvedIcon resolvedIcon = iconResolver.resolveDetailed(ref, null, icon);
                if (resolvedIcon.provisional) snapshot.hasStandIns = true;
                else iconStore.prime(ref, resolvedIcon.drawable);
                addEntry(snapshot, packageManager, defaultComponentsByPackage,
                    new LauncherAppEntry(ref, label, null, resolvedIcon.iconPackArtwork,
                        metadata.applicationCategory, metadata.firstInstallTimeEpochMs,
                        metadata.artworkVersion));
            }
        } catch (SecurityException ignored) {
        } catch (Throwable ignored) {
        }
    }

    /** {@link LauncherAppEntry#artworkVersion} of an app of this profile: when it was last updated. */
    public static long artworkVersionOf(@NonNull PackageManager packageManager, @NonNull String packageName) {
        return readPackageTimes(packageManager, packageName).lastUpdateEpochMs;
    }

    private static PackageTimes readPackageTimes(@NonNull PackageManager packageManager,
                                                 @NonNull String packageName) {
        try {
            PackageInfo info = packageManager.getPackageInfo(packageName, 0);
            return info == null ? PackageTimes.UNKNOWN
                : new PackageTimes(Math.max(0L, info.firstInstallTime), Math.max(0L, info.lastUpdateTime));
        } catch (Throwable ignored) {
            return PackageTimes.UNKNOWN;
        }
    }

    static final class PackageTimes {
        static final PackageTimes UNKNOWN = new PackageTimes(0L, 0L);
        final long firstInstallEpochMs;
        final long lastUpdateEpochMs;
        PackageTimes(long firstInstallEpochMs, long lastUpdateEpochMs) {
            this.firstInstallEpochMs = firstInstallEpochMs;
            this.lastUpdateEpochMs = lastUpdateEpochMs;
        }
    }

    @NonNull
    static EntryMetadata readProfileMetadata(@NonNull LauncherActivityInfo activity, int sdkInt) {
        int category = ApplicationInfo.CATEGORY_UNDEFINED;
        long artworkVersion = 0L;
        try {
            ApplicationInfo applicationInfo = activity.getApplicationInfo();
            if (applicationInfo != null) {
                if (sdkInt >= Build.VERSION_CODES.O) category = gameNormalizedCategory(applicationInfo);
                // Another profile's update times are not readable from here; where the app is
                // installed is, and every update installs it somewhere else.
                if (applicationInfo.sourceDir != null) artworkVersion = applicationInfo.sourceDir.hashCode();
            }
        } catch (Throwable ignored) {
        }
        long firstInstallTime = 0L;
        try {
            firstInstallTime = Math.max(0L, activity.getFirstInstallTime());
        } catch (Throwable ignored) {
        }
        return new EntryMetadata(category, firstInstallTime, artworkVersion);
    }

    static final class EntryMetadata {
        final int applicationCategory;
        final long firstInstallTimeEpochMs;
        final long artworkVersion;
        EntryMetadata(int applicationCategory, long firstInstallTimeEpochMs, long artworkVersion) {
            this.applicationCategory = applicationCategory;
            this.firstInstallTimeEpochMs = firstInstallTimeEpochMs;
            this.artworkVersion = artworkVersion;
        }
    }

    /**
     * Pre-category-API games declare {@code FLAG_IS_GAME} instead of {@code CATEGORY_GAME}; the
     * flag is the same signal, so it fills in only when the declared category is undefined.
     */
    static int gameNormalizedCategory(@NonNull ApplicationInfo applicationInfo) {
        int category = applicationInfo.category;
        if (category == ApplicationInfo.CATEGORY_UNDEFINED
            && (applicationInfo.flags & ApplicationInfo.FLAG_IS_GAME) != 0)
            return ApplicationInfo.CATEGORY_GAME;
        return category;
    }

    interface PackageTimesReader { @NonNull PackageTimes read(@NonNull String packageName); }

    /** Worker-local package cache; multiple launcher activities pay one PackageInfo lookup. */
    static final class PackageTimesCache {
        private final Map<String, PackageTimes> values = new HashMap<>();
        @NonNull PackageTimes valueFor(@NonNull String packageName, @NonNull PackageTimesReader reader) {
            PackageTimes value = values.get(packageName);
            if (value != null) return value;
            PackageTimes loaded;
            try {
                loaded = reader.read(packageName);
            } catch (Throwable ignored) {
                loaded = PackageTimes.UNKNOWN;
            }
            values.put(packageName, loaded);
            return loaded;
        }
    }

    @NonNull
    private static String profileSuffix(int userId, long serial) {
        if (userId >= 0) {
            return " · Clone " + userId;
        }
        if (serial >= 0) {
            return " · Clone " + serial;
        }
        return " · Clone";
    }

    // UserHandle.getIdentifier() is @SystemApi — reachable only via reflection from app code.
    // Resolve once; any failure (hidden-API policy, vendor mismatch) degrades to -1 forever.
    @Nullable private static Method sGetIdentifierMethod;
    private static boolean sGetIdentifierResolved;

    public static int userIdOf(@NonNull UserHandle userHandle) {
        try {
            if (!sGetIdentifierResolved) {
                sGetIdentifierResolved = true;
                sGetIdentifierMethod = UserHandle.class.getMethod("getIdentifier");
            }
            if (sGetIdentifierMethod == null) return -1;
            Object result = sGetIdentifierMethod.invoke(userHandle);
            return result instanceof Integer ? (Integer) result : -1;
        } catch (Throwable ignored) {
            sGetIdentifierMethod = null;
            return -1;
        }
    }

    private void addEntry(@NonNull Snapshot snapshot,
                          @NonNull PackageManager packageManager,
                          @NonNull Map<String, ComponentName> defaultComponentsByPackage,
                          @NonNull LauncherAppEntry entry) {
        AppRef ref = entry.appRef;
        snapshot.apps.add(entry);
        snapshot.byId.put(ref.stableId(), entry);
        if (!snapshot.firstByPackage.containsKey(ref.packageName)) {
            snapshot.firstByPackage.put(ref.packageName, entry);
        }
        ComponentName defaultComponent = defaultComponentsByPackage.get(ref.packageName);
        if (!defaultComponentsByPackage.containsKey(ref.packageName)) {
            Intent defaultIntent = packageManager.getLaunchIntentForPackage(ref.packageName);
            defaultComponent = defaultIntent == null ? null : defaultIntent.getComponent();
            defaultComponentsByPackage.put(ref.packageName, defaultComponent);
        }
        if (!ref.clonedProfile && defaultComponent != null
            && ref.packageName.equals(defaultComponent.getPackageName())
            && normalizeActivityName(ref).equals(defaultComponent.getClassName())) {
            snapshot.defaultByPackage.put(ref.packageName, entry);
        }
        char key = normalizeLetter(entry.label.isEmpty() ? '#' : entry.label.charAt(0));
        List<LauncherAppEntry> bucket = snapshot.letterBuckets.get(key);
        if (bucket == null) {
            bucket = new ArrayList<>();
            snapshot.letterBuckets.put(key, bucket);
        }
        bucket.add(entry);
    }

    @NonNull
    private String normalizeActivityName(@NonNull AppRef ref) {
        if (ref.activityName.startsWith(".")) {
            return ref.packageName + ref.activityName;
        }
        return ref.activityName;
    }

    private void cacheLetterBuckets(@NonNull Map<Character, List<LauncherAppEntry>> source) {
        letterBuckets.clear();
        for (Map.Entry<Character, List<LauncherAppEntry>> entry : source.entrySet()) {
            letterBuckets.put(entry.getKey(), immutableEntryList(entry.getValue()));
        }
    }

    @NonNull
    private static List<LauncherAppEntry> immutableEntryList(@NonNull List<LauncherAppEntry> source) {
        return Collections.unmodifiableList(new ArrayList<>(source));
    }

    private static char normalizeLetter(char c) {
        char upper = Character.toUpperCase(c);
        if (upper >= 'A' && upper <= 'Z') {
            return upper;
        }
        return '#';
    }

    public static char normalizeLetter(@NonNull String label) {
        if (label.isEmpty()) return '#';
        return normalizeLetter(label.toUpperCase(Locale.US).charAt(0));
    }

    private static final class Snapshot {
        final List<LauncherAppEntry> apps = new ArrayList<>();
        final Map<String, LauncherAppEntry> byId = new LinkedHashMap<>();
        final Map<String, LauncherAppEntry> firstByPackage = new HashMap<>();
        final Map<String, LauncherAppEntry> defaultByPackage = new HashMap<>();
        final Map<Character, List<LauncherAppEntry>> letterBuckets = new HashMap<>();
        /** An entry was resolved from a stand-in: only a load on the main thread gets one. */
        boolean hasStandIns;
    }
}
