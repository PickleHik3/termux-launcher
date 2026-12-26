package com.termux.app.place;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.dock.DockStyle;
import com.termux.app.page.PageKind;
import com.termux.app.place.PlaceLayout.Edge;
import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.app.place.PlaceLayout.KeyboardMode;
import com.termux.app.place.layout.LayoutStore;
import com.termux.app.place.layout.Layouts;
import com.termux.app.place.layout.LayoutsJson;
import com.termux.app.place.layout.SharedChromeFold;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import static com.termux.app.place.LayoutKeys.kindKey;
import static com.termux.app.place.LayoutKeys.layoutKey;
import static com.termux.app.place.LayoutKeys.layoutWideKey;
import static com.termux.app.place.LayoutKeys.memoryKey;
import static com.termux.app.place.LayoutKeys.placeKey;

/**
 * Brings an older install's layout keys up to the {@code layouts} documents {@link
 * PlaceLayoutStore} reads (ADR 0020), once per install, as the launcher starts. Each step runs
 * only on a store from before the version it was added at.
 *
 * <p>Versions 1 to 5 kept an arrangement per place and orientation. Version 6 folded those into
 * one shared arrangement, seeding each value from the place it showed on, and the place-scoped
 * look overrides into the shared look. Version 7 made minimal mode one flag, version 8 dropped the
 * alphabets index's pull tab flag, version 9 moved Home onto the shared layout, keeping one that
 * differed. Version 10 gave that layout the Terminal's status bar, 11 turned the Prompt line
 * design into the Tray with the Search field, 12 the Taskbar into the Tray with the Drawer tile,
 * 13 dropped Home's own sizes, 14 gave every install a Home layout, 15 kept which elements each
 * kind of page shows, and 16 dropped the Home layout switch. Version 17 folds the flat keys those
 * steps left into the documents; the flat keys stay as they are for a downgrade.
 *
 * <p>No Android views here: it works on {@link SharedPreferences} and is tested as such.
 */
final class PlaceLayoutUpgrade {

    /** Bumped when a new set of old keys has to be folded into the current ones. */
    @VisibleForTesting static final int VERSION = 17;

    /** The last version of the flat {@code layout.*} keys, which {@link LayoutsMigration} folds. */
    private static final int FLAT_VERSION = 16;

    @VisibleForTesting static final String KEY_MIGRATED = "place.migrated";

    /**
     * Set once {@link #resetPortraitKeyboardResizeOnce} has run, on every install, fresh ones
     * included. A flag of its own and not a {@link #VERSION} step: the pre-release line ships the
     * same reset under this same key at a lower version number, and a version bump there would
     * make a later move to this line skip its own steps. One key for both, so it runs once across
     * them.
     */
    @VisibleForTesting static final String KEY_KEYBOARD_OVERLAY_RESET_DONE =
        "place_keyboard_overlay_reset_done";

    /**
     * Set once {@link #dropStaleLandscapeGridOnce} has run. While one grid served both
     * orientations (ADR 0020 §12) a landscape count was never read; one left from before then,
     * or written by a reset or {@code launcherctl layout set} since, would change what landscape
     * shows on the first start of a build that reads it again (§13), so it goes once.
     */
    @VisibleForTesting static final String KEY_LANDSCAPE_GRID_RESET_DONE =
        "place_landscape_grid_reset_done";

    /** Where a place kept its own value for a shared look key, before the look was one look. */
    private static final String LEGACY_LOOK_INFIX = ".look.";

    private static final String KEY_STATUS_BAR = Element.STATUS.storageKey();
    private static final String KEY_APPS_ROW = Element.APPS.storageKey();
    private static final String KEY_AZ_ROW = "az_row";
    private static final String KEY_AZ_BAR = Element.AZ.storageKey();
    /** Whether a shown alphabets index stood as its pull tab; version 8 deletes it. */
    private static final String LEGACY_KEY_AZ_MINIMISED = "az_minimised";

    /**
     * An element's position in its edge's stack, beside its placement:
     * {@code layout.<orientation>.<placement key>_order}. Absent is {@link Element#defaultOrder}.
     */
    private static final String ORDER_SUFFIX = "_order";

    /**
     * Whether a bottom band stood under the keyboard rather than over it, beside its order:
     * {@code layout.<orientation>.<placement key>_under_keyboard}.
     */
    private static final String UNDER_KEYBOARD_SUFFIX = "_under_keyboard";

    /**
     * The edge a put-away bar comes back to, beside its placement:
     * {@code layout.<orientation>.<placement key>_restore_edge}. The status bar and the pinned apps
     * store {@code hidden} in their placement key, which leaves no room for the edge.
     */
    private static final String RESTORE_EDGE_SUFFIX = "_restore_edge";

    /** A row placement that is not an edge at all. */
    private static final String VALUE_HIDDEN = "hidden";

    private static final String KEY_KEYBOARD_MODE = LayoutsJson.KEYBOARD_MODE;
    private static final String KEY_KEYBOARD_FORM = LayoutsJson.KEYBOARD_FORM;
    private static final String KEY_WIDGET_COLUMNS = "widget_columns";
    private static final String KEY_WIDGET_ROWS = "widget_rows";
    private static final String KEY_DOCK_HEIGHT = LayoutsJson.DOCK_HEIGHT;
    private static final String KEY_KEYBOARD_HEIGHT = LayoutsJson.KEYBOARD_HEIGHT;
    private static final String KEY_KEYBOARD_CHIN = "keyboard_chin";
    private static final String KEY_STATUS_COMPACT = "status_compact";
    private static final String KEY_KEYBOARD_OPEN = LayoutsJson.KEYBOARD_OPEN;
    private static final String KEY_KEYBOARD_FLOAT_X = "keyboard_float_x";
    private static final String KEY_KEYBOARD_FLOAT_Y = "keyboard_float_y";
    /** The order of the Dock card's old Bars list: {@code layout.<orientation>.bar_order}. */
    private static final String KEY_BAR_ORDER = "bar_order";
    /** {@code layout.home.keyboard_shown}: Home's keyboard is always on. */
    private static final String KEY_HOME_KEYBOARD = "keyboard_shown";

    /** Home's dock style before version 9: {@code layout.home.dock_style}. */
    private static final String LEGACY_KEY_HOME_DOCK_STYLE = "dock_style";
    /** Where the Taskbar's Home tile stood before version 9: {@code layout.home.taskbar_home_tile}. */
    private static final String LEGACY_KEY_HOME_TASKBAR_HOME_TILE = "taskbar_home_tile";
    /** A layout's Dock design, a {@link DockStyle} id, one value for both orientations. */
    private static final String KEY_DOCK_DESIGN = LayoutsJson.DOCK_DESIGN;
    private static final String KEY_SEARCH_FIELD = LayoutsJson.SEARCH_FIELD;
    private static final String KEY_DRAWER_TILE = LayoutsJson.DRAWER_TILE;
    private static final String KEY_DRAWER_TILE_POSITION = LayoutsJson.DRAWER_TILE_POSITION;
    /**
     * Minimal mode: {@code place.minimal} since version 7, {@code place.<p>.minimal} before it.
     */
    private static final String KEY_MINIMAL = "minimal";
    /** Whether Home held a layout of its own, from version 9 to 16. */
    @VisibleForTesting static final String KEY_HOME_LAYOUT = LayoutKeys.PLACE + "home_layout";
    /** How the keyboard came back on a place; gone with version 6. */
    private static final String LEGACY_KEY_KEYBOARD_ON_ENTER = "keyboard_on_enter";
    /** The old status-bar hide switch of the display alone, dropped by version 1. */
    private static final String LEGACY_KEY_X11_HIDE_STATUS_BAR = "x11_hide_status_bar";

    /** The extra keys' placement keys, from when they were an element; version 6 drops them. */
    private static final String LEGACY_KEY_EXTRA_KEYS = "extra_keys";
    private static final String[] LEGACY_EXTRA_KEYS_KEYS = {
        LEGACY_KEY_EXTRA_KEYS, LEGACY_KEY_EXTRA_KEYS + ORDER_SUFFIX,
        LEGACY_KEY_EXTRA_KEYS + UNDER_KEYBOARD_SUFFIX, LEGACY_KEY_EXTRA_KEYS + RESTORE_EDGE_SUFFIX
    };

    /** What a layout holds per orientation. */
    private static final String[] ARRANGEMENT_KEYS = {
        KEY_STATUS_BAR, KEY_APPS_ROW, KEY_AZ_ROW, KEY_AZ_BAR,
        KEY_KEYBOARD_MODE,
        KEY_KEYBOARD_FORM, KEY_WIDGET_COLUMNS, KEY_WIDGET_ROWS,
        KEY_DOCK_HEIGHT, KEY_KEYBOARD_HEIGHT, KEY_KEYBOARD_CHIN,
        KEY_STATUS_BAR + ORDER_SUFFIX, KEY_APPS_ROW + ORDER_SUFFIX, KEY_AZ_BAR + ORDER_SUFFIX,
        KEY_APPS_ROW + UNDER_KEYBOARD_SUFFIX, KEY_AZ_BAR + UNDER_KEYBOARD_SUFFIX,
        KEY_STATUS_BAR + RESTORE_EDGE_SUFFIX, KEY_APPS_ROW + RESTORE_EDGE_SUFFIX,
        KEY_BAR_ORDER
    };

    /**
     * Everything version 6 folds out of the per-place keys, per orientation: the arrangement, and
     * the two things remembered beside it — the bar's resting state and where a floating keyboard
     * was parked.
     */
    private static final String[] FOLDED_KEYS = concat(ARRANGEMENT_KEYS,
        KEY_STATUS_COMPACT, KEY_KEYBOARD_FLOAT_X, KEY_KEYBOARD_FLOAT_Y);

    /** What a layout holds once for both orientations. */
    private static final String[] LAYOUT_WIDE_KEYS = {
        KEY_DOCK_DESIGN, KEY_SEARCH_FIELD, KEY_DRAWER_TILE, KEY_DRAWER_TILE_POSITION
    };

    /** The sizes Home's layout never holds of its own (#84): it reads the shared layout's. */
    private static final String[] LINKED_KEYS = {
        KEY_DOCK_HEIGHT, KEY_KEYBOARD_HEIGHT, KEY_KEYBOARD_CHIN
    };

    @NonNull private final TermuxAppSharedPreferences mPreferences;
    @NonNull private final LayoutDocumentPrefs mStore;

    /** The orientations whose Home layout has been given its start ({@link #seedHome}). */
    @NonNull private final Set<PlaceOrientation> mHomeSeeded = EnumSet.noneOf(PlaceOrientation.class);

    private PlaceLayoutUpgrade(@NonNull TermuxAppSharedPreferences preferences,
                               @NonNull SharedPreferences flat) {
        mPreferences = preferences;
        mStore = new LayoutDocumentPrefs(flat);
    }

    /**
     * The launcher's preferences with every upgrade step run and the layout keys read from their
     * documents; null where there are no preferences to read.
     */
    @Nullable
    static LayoutDocumentPrefs bringUpToDate(@NonNull TermuxAppSharedPreferences preferences) {
        SharedPreferences flat = preferences.getSharedPreferences();
        if (flat == null) return null;
        PlaceLayoutUpgrade upgrade = new PlaceLayoutUpgrade(preferences, flat);
        upgrade.migrateIfNeeded();
        upgrade.retireMinimalMode();
        upgrade.resetPortraitKeyboardResizeOnce();
        upgrade.foldIntoLayoutsIfNeeded();
        upgrade.useLayoutDocumentsIfFolded();
        upgrade.foldSharedChromeIfNeeded();
        upgrade.dropStaleLandscapeGridOnce();
        return upgrade.mStore;
    }

    // ---------------------------------------------------------------- the steps

    /**
     * Folds the launcher's old keys into the current ones, once. Each step is gated on the version
     * it was introduced at, so an install already migrated to an earlier version only runs the
     * steps added since — re-running an earlier step would stomp choices the user has made since
     * migrating to it.
     *
     * <p>Steps 1 to 5 predate the shared layout and still write the per-place keys they always
     * wrote; step 6 then folds those into the shared ones. They are applied first, on an editor of
     * their own, because an editor's puts are invisible to reads until it is applied and step 6
     * reads what they wrote.
     */
    private void migrateIfNeeded() {
        int fromVersion = mStore.getInt(KEY_MIGRATED, 0);
        if (fromVersion >= FLAT_VERSION) return;
        migrateFrom(fromVersion, fromVersion == 0 && !holdsAnyPlaceKeys());
    }

    /** Whether the store holds any layout or place key: false for an install that never ran it. */
    private boolean holdsAnyPlaceKeys() {
        for (String key : mStore.getAll().keySet()) {
            if (key.startsWith(LayoutKeys.LAYOUT) || key.startsWith(LayoutKeys.PLACE)) return true;
        }
        // The keys the first migration steps fold: an install that predates the store has them.
        return mStore.contains(TERMUX_APP.KEY_APP_LAUNCHER_DOCK_RAIL_SIDE)
            || mStore.contains(TERMUX_APP.KEY_X11_EXTRA_KEYS_SIDE)
            || mStore.contains(TERMUX_APP.KEY_X11_KEYBOARD_SHOWN)
            || mStore.contains(TERMUX_APP.KEY_TOP_PANE_CLOCK_COLLAPSED)
            || !mPreferences.isAppLauncherAppsRowEnabled()
            || !mPreferences.isAppLauncherExtraKeysRowEnabled()
            || !mPreferences.isAppLauncherAzRowEnabled();
    }

    private void migrateFrom(int fromVersion, boolean freshInstall) {
        if (fromVersion < 5) {
            SharedPreferences.Editor editor = mStore.edit();
            migrateBeforeSharedLayout(editor, fromVersion);
            editor.apply();
        }
        SharedPreferences.Editor editor = mStore.edit();
        if (fromVersion < 6) migrateToSharedLayout(editor);
        if (fromVersion < 7) migrateToOneMinimalMode(editor);
        if (fromVersion < 8) migrateAwayFromAzTab(editor);
        editor.apply();
        // Version 9 compares the layouts through the store's own reads, which see only what the
        // steps before it have applied.
        if (fromVersion < 9) migrateToOneLayout();
        if (fromVersion < 10) migrateHomeLayoutToTheBar();
        if (fromVersion < 11) migratePromptLineToTheSearchField();
        if (fromVersion < 12) migrateTaskbarToTheDrawerTile();
        if (fromVersion < 13) migrateToLinkedKeys();
        if (fromVersion < 14) migrateToHomeLayoutAlways();
        // A new install keeps the page kinds' defaults; an upgrade writes what each wore.
        if (fromVersion < 15 && !freshInstall) migrateToKindVisibility();
        if (fromVersion < 16) migrateToPageLayouts();
        // A new install starts on the new default design; an install that ran this store before
        // (fromVersion above 0) or was updated from an earlier build keeps the absent key's tray.
        if (startsOnNewInstallDefault(fromVersion, installTimes())) {
            seedNewInstallDockDesign();
            seedNewInstallHomeStatusHidden();
        }
        mStore.edit().putInt(KEY_MIGRATED, FLAT_VERSION).apply();
    }

    /** Once folded, the layout keys are read from and written to the documents. */
    private void useLayoutDocumentsIfFolded() {
        Context context = mPreferences.getContext();
        if (context == null || mStore.getInt(KEY_MIGRATED, 0) < VERSION) return;
        mStore.useDocuments(LayoutStore.shared(context));
    }

    /**
     * Once per install: the dock's design, search field and drawer tile and the status bar's edge
     * and compact rest become one value for every page, Home's ({@link SharedChromeFold}, ADR 0023
     * §1). Waits for the documents; a store that has none yet runs it on a later start.
     */
    private void foldSharedChromeIfNeeded() {
        LayoutStore documents = mStore.documents();
        if (documents == null
            || mStore.getBoolean(SharedChromeFold.KEY_MIGRATED, false)) return;
        Layouts before = documents.current();
        Layouts after = SharedChromeFold.fold(before);
        if (!after.equals(before)) documents.replaceAll(after);
        mStore.edit().putBoolean(SharedChromeFold.KEY_MIGRATED, true).apply();
    }

    /**
     * Step 17 (ADR 0020 §7): folds the version-16 flat keys into the five documents of the
     * {@code layouts} file in one write, and the Start-in page's looks into its kind's cells.
     * Runs after the portrait keyboard reset so the fold sees it. Touches no flat layout key.
     */
    private void foldIntoLayoutsIfNeeded() {
        if (mStore.getInt(KEY_MIGRATED, 0) >= VERSION) return;
        Context context = mPreferences.getContext();
        if (context == null) return;
        String wall = context.getSharedPreferences(
                com.termux.app.wall.WallPagesStore.PREFS, Context.MODE_PRIVATE)
            .getString(com.termux.app.wall.WallPagesStore.KEY_STATE, null);
        LayoutsMigration fold = new LayoutsMigration(mStore.getAll(), wall,
            context.getResources().getConfiguration().smallestScreenWidthDp);
        LayoutStore.shared(context).replaceAll(fold.layouts());
        mStore.edit().putInt(KEY_MIGRATED, VERSION).apply();
    }

    /**
     * Whether this first run of the store is a new install's, which starts on
     * {@link DockStyle#NEW_INSTALL_DEFAULT} rather than the tray an absent design reads as. Only
     * an install the store has never migrated ({@code migratedFrom} 0: no build since 2026-09-06
     * has run on it) whose package was installed and never updated (the two install times equal,
     * as Android sets them on a fresh install). An install updated from an older build has
     * {@code migratedFrom} 0 too when that build predates the store, but its last update is later
     * than its first install, so it keeps the tray. {@code installTimes} is null where the
     * package manager cannot answer, which keeps the tray.
     */
    @VisibleForTesting
    static boolean startsOnNewInstallDefault(int migratedFrom, @Nullable long[] installTimes) {
        if (migratedFrom != 0 || installTimes == null || installTimes.length < 2) return false;
        long first = installTimes[0];
        long last = installTimes[1];
        return first > 0L && first == last;
    }

    /** This package's first install and last update times, or null where they cannot be read. */
    @Nullable
    private long[] installTimes() {
        try {
            Context context = mPreferences.getContext();
            PackageManager manager = context == null ? null : context.getPackageManager();
            if (manager == null) return null;
            PackageInfo info = manager.getPackageInfo(context.getPackageName(), 0);
            return info == null ? null : new long[] {info.firstInstallTime, info.lastUpdateTime};
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
    }

    /**
     * A new install's layouts hold {@link DockStyle#NEW_INSTALL_DEFAULT}, each written where
     * nothing is stored yet, so the absent key goes on reading as the tray for every install that
     * predates the new default.
     */
    private void seedNewInstallDockDesign() {
        SharedPreferences.Editor editor = mStore.edit();
        boolean wrote = false;
        for (LayoutVariant variant : LayoutVariant.values()) {
            String key = layoutWideKey(variant, KEY_DOCK_DESIGN);
            if (mStore.contains(key)) continue;
            editor.putString(key, DockStyle.NEW_INSTALL_DEFAULT.storageValue());
            wrote = true;
        }
        if (wrote) editor.apply();
    }

    /**
     * The flat keys a new install's Home layout holds so its status bar is hidden: Home's status
     * visibility in each orientation, written false. An absent key still reads as shown, so an
     * install that predates this default keeps Home's status bar.
     */
    @NonNull
    static String[] newInstallHiddenHomeStatusKeys() {
        PlaceOrientation[] orientations = PlaceOrientation.values();
        String[] keys = new String[orientations.length];
        for (int i = 0; i < keys.length; i++) {
            keys[i] = kindKey(PageKind.HOME, orientations[i], Element.STATUS);
        }
        return keys;
    }

    /**
     * A new install's Home hides the status bar, each written where nothing is stored yet; the
     * fold into the layout documents that follows carries them
     * ({@link #newInstallHiddenHomeStatusKeys}).
     */
    private void seedNewInstallHomeStatusHidden() {
        SharedPreferences.Editor editor = mStore.edit();
        boolean wrote = false;
        for (String key : newInstallHiddenHomeStatusKeys()) {
            if (mStore.contains(key)) continue;
            editor.putBoolean(key, false);
            wrote = true;
        }
        if (wrote) editor.apply();
    }

    /**
     * Minimal mode has no way in any more (#513): a launcher left in it comes back to the normal
     * layout, once, at start-up. Its flag is deleted, so this writes nothing on later starts.
     */
    private void retireMinimalMode() {
        String minimal = LayoutKeys.PLACE + KEY_MINIMAL;
        if (mStore.contains(minimal)) mStore.edit().remove(minimal).apply();
    }

    /**
     * Once per install, after the migration: a portrait keyboard mode stored as Resize goes, so the
     * display reads the Overlay default. Before Overlay was the portrait default, the Layout
     * editor of the time wrote back the Resize it was falling back to, so a stored portrait Resize
     * is far more often that visit than a choice; the touchpad's mode button switches it back.
     * Every layout's portrait key, since the minimal and Home layouts seed from the normal one and
     * the display wears the normal or the minimal one. A stored Overlay and landscape are left
     * alone: landscape always defaulted to Overlay, so what it holds was chosen. The flag is set
     * whether or not anything was removed, so a fresh install never runs it and a Resize picked
     * after it is kept.
     */
    private void resetPortraitKeyboardResizeOnce() {
        if (mStore.getBoolean(KEY_KEYBOARD_OVERLAY_RESET_DONE, false)) return;
        String resize = KeyboardMode.RESIZE.storageValue();
        SharedPreferences.Editor editor = mStore.edit();
        for (LayoutVariant variant : LayoutVariant.values()) {
            String key = layoutKey(variant, PlaceOrientation.PORTRAIT, KEY_KEYBOARD_MODE);
            if (resize.equals(mStore.getString(key, null))) editor.remove(key);
        }
        editor.putBoolean(KEY_KEYBOARD_OVERLAY_RESET_DONE, true).apply();
    }

    /**
     * Once per install, with the documents in use: drops landscape's widget columns and rows, so
     * landscape follows portrait and shows the grid it showed before it could hold its own. Waits
     * for the documents, as the shared chrome fold does.
     */
    private void dropStaleLandscapeGridOnce() {
        if (mStore.documents() == null
            || mStore.getBoolean(KEY_LANDSCAPE_GRID_RESET_DONE, false)) return;
        SharedPreferences.Editor editor = mStore.edit();
        for (String key : new String[] {KEY_WIDGET_COLUMNS, KEY_WIDGET_ROWS}) {
            String landscape = layoutKey(LayoutVariant.HOME, PlaceOrientation.LANDSCAPE, key);
            if (mStore.contains(landscape)) editor.remove(landscape);
        }
        editor.putBoolean(KEY_LANDSCAPE_GRID_RESET_DONE, true).apply();
    }

    /** Versions 1 to 5, exactly as they ran when the arrangement was still kept per place. */
    private void migrateBeforeSharedLayout(@NonNull SharedPreferences.Editor editor,
                                           int fromVersion) {
        if (fromVersion < 1) {
            // The landscape rail's edge was the only place-and-orientation setting the launcher
            // had. It described every place, because there was only one rail.
            if (mStore.contains(TERMUX_APP.KEY_APP_LAUNCHER_DOCK_RAIL_SIDE)) {
                String right = Edge.RIGHT.storageValue();
                String side = right.equals(
                    mStore.getString(TERMUX_APP.KEY_APP_LAUNCHER_DOCK_RAIL_SIDE, null))
                    ? right : Edge.LEFT.storageValue();
                for (PageKind place : PageKind.values()) {
                    editor.putString(legacyArrangementKey(place, PlaceOrientation.LANDSCAPE,
                        KEY_APPS_ROW), side);
                }
            }

            // The display's own hide switch is not carried over: the shared layout starts with
            // the bar shown.
            editor.remove(LEGACY_KEY_X11_HIDE_STATUS_BAR);

            if (mStore.contains(TERMUX_APP.KEY_X11_KEYBOARD_SHOWN)) {
                editor.putBoolean(memoryKey(PageKind.DISPLAY, KEY_KEYBOARD_OPEN),
                    mStore.getBoolean(TERMUX_APP.KEY_X11_KEYBOARD_SHOWN, false));
                editor.remove(TERMUX_APP.KEY_X11_KEYBOARD_SHOWN);
            }

            if (mStore.contains(TERMUX_APP.KEY_TOP_PANE_CLOCK_COLLAPSED)) {
                boolean compact = mStore.getBoolean(TERMUX_APP.KEY_TOP_PANE_CLOCK_COLLAPSED, false);
                // Straight into the per-orientation keys version 5 moved this to. An install
                // that migrated before version 5 kept it under the place's memory key, and the
                // step below folds that one; writing it here as well would leave the old key
                // behind, since every removal an editor carries is applied before every put.
                for (PageKind place : PageKind.values()) {
                    for (PlaceOrientation orientation : PlaceOrientation.values()) {
                        editor.putBoolean(legacyArrangementKey(place, orientation,
                            KEY_STATUS_COMPACT), compact);
                    }
                }
            }
        }

        if (fromVersion < 2) {
            // The Layout page replaced the global apps-row switch with a Hidden
            // placement. A master that was off becomes Hidden everywhere, once; resolve() has no
            // more use for the master afterwards.
            if (!mPreferences.isAppLauncherAppsRowEnabled()) {
                for (PageKind place : PageKind.values()) {
                    for (PlaceOrientation orientation : PlaceOrientation.values()) {
                        editor.putString(legacyArrangementKey(place, orientation, KEY_APPS_ROW),
                            VALUE_HIDDEN);
                    }
                }
            }
        }

        if (fromVersion < 3) {
            // Dock height, keyboard height and the keyboard's chin became layout values. Each
            // place and orientation is seeded with the number it was already resolving to, so an
            // upgrade changes nothing on screen: the keyboard's height from the global for that
            // orientation, the chin from the one global there was, and the dock's height from the
            // place's own look override where it had taken one. A value nobody ever set is left
            // unwritten — the read still answers with the shipped default, and pinning it would
            // freeze a default that still moves with the dock's style.
            for (PageKind place : PageKind.values()) {
                String dockOverride = legacyLookKey(place, TERMUX_APP.KEY_APP_LAUNCHER_BAR_HEIGHT);
                Float dock = storedFloat(dockOverride);
                if (dock == null) dock = storedFloat(TERMUX_APP.KEY_APP_LAUNCHER_BAR_HEIGHT);
                for (PlaceOrientation orientation : PlaceOrientation.values()) {
                    if (dock != null) {
                        editor.putFloat(legacyArrangementKey(place, orientation, KEY_DOCK_HEIGHT),
                            TermuxAppSharedPreferences.clampAppLauncherBarHeightScale(dock));
                    }
                    Float keyboard = storedKeyboardHeightScale(orientation);
                    if (keyboard != null) {
                        editor.putFloat(legacyArrangementKey(place, orientation,
                                KEY_KEYBOARD_HEIGHT),
                            TermuxAppSharedPreferences.clampInAppKeyboardHeightScale(keyboard));
                    }
                    if (mStore.contains(TERMUX_APP.KEY_IN_APP_KEYBOARD_BOTTOM_PADDING)) {
                        editor.putInt(legacyArrangementKey(place, orientation, KEY_KEYBOARD_CHIN),
                            TermuxAppSharedPreferences.clampInAppKeyboardBottomPadding(
                                mStore.getInt(TERMUX_APP.KEY_IN_APP_KEYBOARD_BOTTOM_PADDING,
                                    TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_BOTTOM_PADDING)));
                    }
                }
                // Dock height left the scopable look keys, so a place's old override has
                // nothing left to answer and goes with them.
                editor.remove(dockOverride);
            }
        }

        // Version 4 stood every bar on a stack it can be re-ordered in. There is nothing to fold:
        // the placement keys keep their values, and an absent order key already reads as the stack
        // the launcher has always drawn, so an upgraded install renders identically. Writing the
        // shipped orders out would only freeze numbers that still move with the default stack.

        if (fromVersion < 5) {
            // The status bar's resting state was remembered per place and nothing else, so the
            // state a portrait screen was left in decided how much of a landscape screen's height
            // the bar took. It became per place and orientation, beside the sizes version 3 moved.
            //
            // BOTH orientations are seeded with the one value the place had, so nobody is asked
            // again for a choice they have already made. Only a place that never stored one is
            // left unwritten, which is the one case the landscape default is allowed to answer.
            for (PageKind place : PageKind.values()) {
                String legacy = memoryKey(place, KEY_STATUS_COMPACT);
                if (!mStore.contains(legacy)) continue;
                boolean compact = mStore.getBoolean(legacy, false);
                for (PlaceOrientation orientation : PlaceOrientation.values()) {
                    editor.putBoolean(legacyArrangementKey(place, orientation, KEY_STATUS_COMPACT),
                        compact);
                }
                editor.remove(legacy);
            }
        }
    }

    /**
     * Version 6: one layout per orientation and one look, shared by every place (ADR 0003).
     *
     * <p>Each orientation is seeded from the place that value was actually showing on, so an
     * upgrade never moves what the user sees on the terminal: the terminal's for everything the
     * terminal draws, the home place's for the widget grid — the terminal has no grid and never
     * offered one — and the display's for the keyboard mode, which nothing but the display ever
     * read. A value the source place never stored is left unwritten, so the shared read answers
     * with the same global or default the source place was answering with. Every place's own copy
     * is then dropped, whether or not it was the source.
     *
     * <p>The look folds the same way: where the terminal had taken a value of its own, that value
     * becomes the shared one; everywhere else the shared value it was already falling back to
     * stands. Every place's own look key goes.
     */
    private void migrateToSharedLayout(@NonNull SharedPreferences.Editor editor) {
        Map<String, ?> all = mStore.getAll();
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            for (String key : FOLDED_KEYS) {
                Object seed = all.get(legacyArrangementKey(sourceOf(key), orientation, key));
                if (seed != null) put(editor, layoutKey(LayoutVariant.NORMAL, orientation, key), seed);
                for (PageKind place : PageKind.values())
                    editor.remove(legacyArrangementKey(place, orientation, key));
            }
            for (String key : LEGACY_EXTRA_KEYS_KEYS) {
                for (PageKind place : PageKind.values())
                    editor.remove(legacyArrangementKey(place, orientation, key));
            }
        }
        for (PageKind place : PageKind.values())
            editor.remove(memoryKey(place, LEGACY_KEY_KEYBOARD_ON_ENTER));
        // A Home memory from before version 6 is stale: Home starts its own memory closed.
        editor.remove(memoryKey(PageKind.HOME, KEY_KEYBOARD_OPEN));

        for (Map.Entry<String, ?> entry : all.entrySet()) {
            PageKind owner = ownerOfLegacyLookKey(entry.getKey());
            if (owner == null) continue;
            if (owner == PageKind.TERMINAL && entry.getValue() != null) {
                String shared = entry.getKey().substring(
                    (LayoutKeys.PLACE + placeKey(owner) + LEGACY_LOOK_INFIX).length());
                put(editor, shared, entry.getValue());
            }
            editor.remove(entry.getKey());
        }
    }

    /**
     * Version 7: one minimal mode for the whole launcher. The terminal's own flag decides, since
     * the terminal is the place the mode was built for and the one a launch comes back to; a
     * terminal that never stored one defers to the display's. Every place's own flag then goes.
     */
    private void migrateToOneMinimalMode(@NonNull SharedPreferences.Editor editor) {
        String terminal = memoryKey(PageKind.TERMINAL, KEY_MINIMAL);
        String display = memoryKey(PageKind.DISPLAY, KEY_MINIMAL);
        Boolean minimal = null;
        if (mStore.contains(terminal)) minimal = mStore.getBoolean(terminal, false);
        else if (mStore.contains(display)) minimal = mStore.getBoolean(display, false);
        if (minimal != null) editor.putBoolean(LayoutKeys.PLACE + KEY_MINIMAL, minimal);
        for (PageKind place : PageKind.values())
            editor.remove(memoryKey(place, KEY_MINIMAL));
    }

    /**
     * Version 8: the alphabets index's minimised pull tab is gone. Its flag is deleted from both
     * layouts in both orientations and nothing else is written: {@code az_row} is still true for
     * an index that was minimised, so it reads as shown, standing as a band on the edge the tab
     * was on — the form it folded from.
     */
    private void migrateAwayFromAzTab(@NonNull SharedPreferences.Editor editor) {
        for (LayoutVariant variant : LayoutVariant.values()) {
            for (PlaceOrientation orientation : PlaceOrientation.values())
                editor.remove(layoutKey(variant, orientation, LEGACY_KEY_AZ_MINIMISED));
        }
    }

    /**
     * Version 9: one layout dresses both halves (ADR 0009). Home's saved arrangement (in either
     * orientation, where the dock's rows stand, whether each is put away, their order and which
     * stand under the keyboard: {@link #homeArrangementDiffers}; and, only while Home's keyboard is
     * always on, the keyboard's form: {@link #homeKeyboardFormDiffers}) is compared with the
     * Terminal's normal one. Where anything differs the Home layout is turned on and Home keeps
     * its arrangement, so its rows stand where they stood. Where nothing does, Home wears the
     * shared layout and its own arrangement keys go; the widget grid and always on are Home's
     * either way and stay. The linked sizes (the dock's and the Strip row's heights, the
     * keyboard's height and chin) and Style, Corners and Margin are no difference (#84): Home
     * reads them from the Terminal's whatever it stored, and version 13 drops its copies. The
     * Dock design is no difference either: Home's pick becomes the design of the shared layout,
     * normal and minimal, and of the Home layout, with the Taskbar's tile position beside it,
     * under every layout's own keys; Home's old keys for them go.
     */
    private void migrateToOneLayout() {
        String legacyStyle = layoutWideKey(LayoutVariant.HOME, LEGACY_KEY_HOME_DOCK_STYLE);
        String legacyTile = layoutWideKey(LayoutVariant.HOME, LEGACY_KEY_HOME_TASKBAR_HOME_TILE);
        String style = mStore.getString(legacyStyle, null);
        String tile = mStore.getString(legacyTile, null);
        // The status bar is no difference: Home wore none before version 10, so what its layout
        // held for the bar was only ever the seed's "put away" (#90). The sizes are no difference
        // because the Home layout reads them linked, from the normal layout.
        boolean differs = homeHoldsArrangement()
            && (homeArrangementDiffers()
                || (mStore.getBoolean(layoutWideKey(LayoutVariant.HOME, KEY_HOME_KEYBOARD), false)
                    && homeKeyboardFormDiffers()));

        SharedPreferences.Editor editor = mStore.edit();
        for (LayoutVariant variant : LayoutVariant.values()) {
            if (style != null) putDockDesign(editor, variant, DockStyle.parse(style));
            if (tile != null)
                editor.putString(layoutWideKey(variant, KEY_DRAWER_TILE_POSITION), tile);
        }
        editor.remove(legacyStyle).remove(legacyTile);
        if (differs) {
            editor.putBoolean(KEY_HOME_LAYOUT, true);
        } else {
            for (PlaceOrientation orientation : PlaceOrientation.values()) {
                for (String key : ARRANGEMENT_KEYS) {
                    if (!isGridKey(key))
                        editor.remove(layoutKey(LayoutVariant.HOME, orientation, key));
                }
            }
        }
        editor.apply();
    }

    /**
     * Version 10: Home wears the status bar (#90). A Home layout held the bar only as its seed
     * put it away, never as the user placed it, so it takes the Terminal's normal bar instead:
     * where the bar stands, whether it is put away, its place in the stack and the edge it comes
     * back to, in either orientation. A Home layout that holds nothing yet is seeded on first use
     * as before, now with the bar.
     */
    private void migrateHomeLayoutToTheBar() {
        if (!homeHoldsArrangement()) return;
        Map<String, ?> all = mStore.getAll();
        SharedPreferences.Editor editor = mStore.edit();
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            for (String key : new String[] {KEY_STATUS_BAR, KEY_STATUS_BAR + ORDER_SUFFIX,
                    KEY_STATUS_BAR + RESTORE_EDGE_SUFFIX}) {
                copy(editor, all, layoutKey(LayoutVariant.NORMAL, orientation, key),
                    layoutKey(LayoutVariant.HOME, orientation, key));
            }
        }
        editor.apply();
    }

    /**
     * Version 11: the Prompt line design is the Search field now (#96). Every layout that holds
     * it, normal, minimal or Home's, holds the Tray instead with the field on, so its search
     * field stays where it was. Every other layout keeps its design and its stored toggle.
     */
    private void migratePromptLineToTheSearchField() {
        SharedPreferences.Editor editor = mStore.edit();
        for (LayoutVariant variant : LayoutVariant.values()) {
            String design = layoutWideKey(variant, KEY_DOCK_DESIGN);
            if (!DockStyle.PROMPT_LINE.storageValue().equals(mStore.getString(design, null)))
                continue;
            editor.putString(design, DockStyle.GLASS_TRAY.storageValue())
                .putBoolean(layoutWideKey(variant, KEY_SEARCH_FIELD), true);
        }
        editor.apply();
    }

    /**
     * Version 12: the Taskbar design is the Drawer tile now (#97). Every layout that holds it,
     * normal, minimal or Home's, holds the Tray instead with the tile on, and the tile stays where
     * the user had dragged it ({@link #KEY_DRAWER_TILE_POSITION} is untouched). Every other layout
     * keeps its design and its stored toggle.
     */
    private void migrateTaskbarToTheDrawerTile() {
        SharedPreferences.Editor editor = mStore.edit();
        for (LayoutVariant variant : LayoutVariant.values()) {
            String design = layoutWideKey(variant, KEY_DOCK_DESIGN);
            if (!DockStyle.TASKBAR.storageValue().equals(mStore.getString(design, null)))
                continue;
            editor.putString(design, DockStyle.GLASS_TRAY.storageValue())
                .putBoolean(layoutWideKey(variant, KEY_DRAWER_TILE), true);
        }
        editor.apply();
    }

    /**
     * Version 13: the linked keys (#84). The Home layout holds no sizes and no shape of its own
     * any more: its stored dock and Strip row heights and keyboard height and chin go, in both
     * orientations, and so do Home's own Style, Corners and Margin, so Home wears the Terminal's
     * values for all of them. The Home layout switch is left as it is, since it may be the user's
     * choice; whatever else Home's own layout holds (its rows, their order and edge, its design
     * and toggles, its keyboard form) stays. A step of its own rather than a change to version 9,
     * so a store this branch has already taken to version 12 drops its copies too.
     */
    private void migrateToLinkedKeys() {
        SharedPreferences.Editor editor = mStore.edit();
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            for (String key : LINKED_KEYS)
                editor.remove(layoutKey(LayoutVariant.HOME, orientation, key));
        }
        editor.remove(TERMUX_APP.KEY_HOME_LAYOUT_STYLE)
            .remove(TERMUX_APP.KEY_HOME_SURFACE_CORNER_RADIUS)
            .remove(TERMUX_APP.KEY_HOME_SURFACE_SIDE_GAP);
        editor.apply();
    }

    /**
     * Version 14: Home and the Terminal each keep their own layout (editor-redesign §1, §9). A
     * Home that wore the shared layout gets a copy of the Terminal's normal one, the layout it
     * was wearing, so nothing on screen moves: where every bar stands, which are put away (the
     * hidden stack) and their order, the Dock design and its toggles ({@link #copySharedIntoHome}).
     * The keyboard's height and chin (Bottom padding) and the other linked sizes need no copy:
     * the Home layout reads them from the normal one ({@link #LINKED_KEYS}). A Home layout
     * already on is left as it is.
     */
    private void migrateToHomeLayoutAlways() {
        // The widget grid is Home's alone and read only from Home's keys. A grid still held in
        // the shared (normal) keys, where the older steps put it, moves to Home's, unless Home
        // already holds its own.
        Map<String, ?> stored = mStore.getAll();
        SharedPreferences.Editor gridEditor = mStore.edit();
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            for (String key : ARRANGEMENT_KEYS) {
                if (!isGridKey(key)) continue;
                String home = layoutKey(LayoutVariant.HOME, orientation, key);
                Object shared = stored.get(layoutKey(LayoutVariant.NORMAL, orientation, key));
                if (shared != null && !stored.containsKey(home)) put(gridEditor, home, shared);
            }
        }
        gridEditor.apply();
        if (mStore.getBoolean(KEY_HOME_LAYOUT, false)) return;
        copySharedIntoHome();
        mStore.edit().putBoolean(KEY_HOME_LAYOUT, true).apply();
    }

    /**
     * Version 15: which elements show becomes a setting of the kind of page (the page model,
     * #171). The Home layout's visibility becomes the Home kind's (the shared layout's while Home
     * holds no layout of its own); the shared layout's becomes the Terminal kind's, and the
     * Display kind's, which a display window shares with it for now, so the dock stays on the
     * Terminal page and nothing moves. Each orientation is copied on its own. The stored
     * "hidden" values stay where they are, as the legacy arrangement.
     */
    private void migrateToKindVisibility() {
        LayoutVariant homeSource = mStore.getBoolean(KEY_HOME_LAYOUT, false)
            ? LayoutVariant.HOME : LayoutVariant.NORMAL;
        SharedPreferences.Editor editor = mStore.edit();
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            for (Element element : Element.values()) {
                boolean home = !storedSlot(homeSource, orientation, element).hidden;
                boolean terminal =
                    !storedSlot(LayoutVariant.NORMAL, orientation, element).hidden;
                editor.putBoolean(kindKey(PageKind.HOME, orientation, element), home);
                editor.putBoolean(kindKey(PageKind.TERMINAL, orientation, element), terminal);
                editor.putBoolean(kindKey(PageKind.DISPLAY, orientation, element), terminal);
            }
        }
        editor.apply();
    }

    /**
     * Step 16: no layout is switched on for Home any more. What Home's layout holds stays, for the
     * fold to read; an orientation it held nothing in is given the shared layout first, as reading
     * it did.
     */
    private void migrateToPageLayouts() {
        if (!mStore.getBoolean(KEY_HOME_LAYOUT, false)) return;
        // A Home layout that holds nothing yet is the shared one.
        if (homeHoldsArrangement()) {
            for (PlaceOrientation orientation : PlaceOrientation.values()) seedHome(orientation);
        }
        mStore.edit().putBoolean(KEY_HOME_LAYOUT, false).apply();
    }

    // ---------------------------------------------------------------- a layout as the flat keys hold it

    /** Whether Home's arrangement differs from the shared one, its status bar aside. */
    private boolean homeArrangementDiffers() {
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            for (Element element : Element.values()) {
                if (element == Element.STATUS) continue;
                if (!storedSlot(LayoutVariant.HOME, orientation, element)
                    .sameAs(storedSlot(LayoutVariant.NORMAL, orientation, element)))
                    return true;
            }
        }
        return false;
    }

    /** Whether the two layouts store different keyboard types. */
    private boolean homeKeyboardFormDiffers() {
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            if (keyboardForm(LayoutVariant.HOME, orientation)
                != keyboardForm(LayoutVariant.NORMAL, orientation))
                return true;
        }
        return false;
    }

    /**
     * Whether the Home layout holds any arrangement of its own, beyond the widget grid. One that
     * never did has nothing to differ by, and is not seeded only to be compared.
     */
    private boolean homeHoldsArrangement() {
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            for (String key : ARRANGEMENT_KEYS) {
                if (!isGridKey(key) && mStore.contains(layoutKey(LayoutVariant.HOME, orientation, key)))
                    return true;
            }
        }
        return false;
    }

    /**
     * Home's layout set to what the shared one gave it: every arrangement key but the widget grid's
     * (Home's whichever layout asks), the linked sizes (read from the shared layout, so a stale copy
     * is only dropped) and the keyboard's type, which is the one keyboard's and stays as it was.
     */
    private void copySharedIntoHome() {
        Map<String, ?> all = mStore.getAll();
        SharedPreferences.Editor editor = mStore.edit();
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            for (String key : ARRANGEMENT_KEYS) {
                if (isGridKey(key) || KEY_KEYBOARD_FORM.equals(key)) continue;
                String home = layoutKey(LayoutVariant.HOME, orientation, key);
                if (isLinkedKey(key)) editor.remove(home);
                else copy(editor, all, layoutKey(LayoutVariant.NORMAL, orientation, key), home);
            }
        }
        for (String key : LAYOUT_WIDE_KEYS)
            copy(editor, all, layoutWideKey(LayoutVariant.NORMAL, key),
                layoutWideKey(LayoutVariant.HOME, key));
        editor.apply();
    }

    /**
     * Gives Home's layout its start in one orientation, once, where it has stored nothing: a copy
     * of what the shared layout has stored.
     */
    private void seedHome(@NonNull PlaceOrientation orientation) {
        if (!mHomeSeeded.add(orientation)) return;
        for (String key : ARRANGEMENT_KEYS) {
            if (mStore.contains(layoutKey(LayoutVariant.HOME, orientation, key))) return;
        }
        Map<String, ?> all = mStore.getAll();
        SharedPreferences.Editor editor = mStore.edit();
        for (String key : ARRANGEMENT_KEYS) {
            // Home reads its linked keys from the shared layout; a copy would be dead.
            if (isLinkedKey(key)) continue;
            Object value = all.get(layoutKey(LayoutVariant.NORMAL, orientation, key));
            if (value != null) put(editor, layoutKey(LayoutVariant.HOME, orientation, key), value);
        }
        editor.apply();
    }

    /** Where an element stands: its placement, its edge and its place in that edge's stack. */
    @NonNull
    private Slot storedSlot(@NonNull LayoutVariant layout, @NonNull PlaceOrientation orientation,
                            @NonNull Element element) {
        Edge edge = elementEdge(layout, orientation, element);
        String placement = element.storageKey();
        String order = key(layout, orientation, placement + ORDER_SUFFIX);
        int position = mStore.contains(order)
            ? Math.max(0, mStore.getInt(order, element.defaultOrder(edge)))
            : element.defaultOrder(edge);
        boolean under = element.underKeyboardAllowed()
            && mStore.getBoolean(key(layout, orientation, placement + UNDER_KEYBOARD_SUFFIX), false);
        boolean hidden = element == Element.AZ ? !azRowShown(layout, orientation)
            : VALUE_HIDDEN.equals(readString(layout, orientation, placement));
        return new Slot(hidden, edge, position, under);
    }

    /**
     * The edge an element's placement names. A bar that is put away names none, so it answers with
     * the edge remembered when it went away, and failing that the bar's own: the top for the status
     * bar, the bottom for the rows.
     */
    @NonNull
    private Edge elementEdge(@NonNull LayoutVariant layout, @NonNull PlaceOrientation orientation,
                             @NonNull Element element) {
        String raw = readString(layout, orientation, element.storageKey());
        if (element == Element.AZ) return Edge.parse(raw, Edge.BOTTOM);
        Edge own = element == Element.STATUS ? Edge.TOP : Edge.BOTTOM;
        if (VALUE_HIDDEN.equals(raw))
            return Edge.parse(readString(layout, orientation,
                element.storageKey() + RESTORE_EDGE_SUFFIX), own);
        boolean rail = element == Element.APPS && orientation == PlaceOrientation.LANDSCAPE;
        return Edge.parse(raw, rail ? Edge.LEFT : own);
    }

    private boolean azRowShown(@NonNull LayoutVariant layout, @NonNull PlaceOrientation orientation) {
        String key = key(layout, orientation, KEY_AZ_ROW);
        return mStore.contains(key) ? mStore.getBoolean(key, true)
            : mPreferences.isAppLauncherAzRowEnabled();
    }

    @NonNull
    private KeyboardForm keyboardForm(@NonNull LayoutVariant layout,
                                      @NonNull PlaceOrientation orientation) {
        return KeyboardForm.parse(readString(layout, orientation, KEY_KEYBOARD_FORM),
            KeyboardForm.DOCKED);
    }

    @Nullable
    private String readString(@NonNull LayoutVariant layout, @NonNull PlaceOrientation orientation,
                              @NonNull String key) {
        return mStore.getString(key(layout, orientation, key), null);
    }

    /** One of a layout's keys, for reading: Home's is given its start first. */
    @NonNull
    private String key(@NonNull LayoutVariant layout, @NonNull PlaceOrientation orientation,
                       @NonNull String key) {
        if (layout == LayoutVariant.HOME) seedHome(orientation);
        return layoutKey(layout, orientation, key);
    }

    /** Where an element stands in a layout, to compare two layouts by. */
    private static final class Slot {
        final boolean hidden;
        @NonNull private final Edge mEdge;
        /** Its position in that edge's stack, 0 outermost. */
        private final int mOrder;
        /** Under the keyboard, which only a bottom band can stand. */
        private final boolean mUnderKeyboard;

        Slot(boolean hidden, @NonNull Edge edge, int order, boolean underKeyboard) {
            this.hidden = hidden;
            mEdge = edge;
            mOrder = order;
            mUnderKeyboard = underKeyboard && edge == Edge.BOTTOM;
        }

        boolean sameAs(@NonNull Slot other) {
            return hidden == other.hidden && mEdge == other.mEdge && mOrder == other.mOrder
                && mUnderKeyboard == other.mUnderKeyboard;
        }
    }

    // ---------------------------------------------------------------- keys and values

    /** Whether {@code key} is one of the {@link #LINKED_KEYS}. */
    private static boolean isLinkedKey(@NonNull String key) {
        for (String linked : LINKED_KEYS) {
            if (linked.equals(key)) return true;
        }
        return false;
    }

    /** The widget grid's keys, which live in the Home layout's scope but are Home's whatever it wears. */
    private static boolean isGridKey(@NonNull String key) {
        return KEY_WIDGET_COLUMNS.equals(key) || KEY_WIDGET_ROWS.equals(key);
    }

    /** Where a place kept its own copy of an arrangement value, before version 6 shared them. */
    @VisibleForTesting
    @NonNull
    static String legacyArrangementKey(@NonNull PageKind place,
                                       @NonNull PlaceOrientation orientation,
                                       @NonNull String key) {
        return LayoutKeys.PLACE + placeKey(place) + "." + orientation.storageValue() + "." + key;
    }

    /** Where a place kept its own value for a shared look key, before version 6 folded them. */
    @VisibleForTesting
    @NonNull
    static String legacyLookKey(@NonNull PageKind place, @NonNull String key) {
        return LayoutKeys.PLACE + placeKey(place) + LEGACY_LOOK_INFIX + key;
    }

    /** The place whose copy of an arrangement value is the one every place shares from version 6. */
    @NonNull
    private static PageKind sourceOf(@NonNull String key) {
        switch (key) {
            case KEY_WIDGET_COLUMNS:
            case KEY_WIDGET_ROWS:
                return PageKind.HOME;
            case KEY_KEYBOARD_MODE:
                return PageKind.DISPLAY;
            default:
                return PageKind.TERMINAL;
        }
    }

    /** The place a stored per-place look key belonged to, or null for any other key. */
    @Nullable
    private static PageKind ownerOfLegacyLookKey(@NonNull String key) {
        if (!key.startsWith(LayoutKeys.PLACE)) return null;
        for (PageKind place : PageKind.values()) {
            if (key.startsWith(LayoutKeys.PLACE + placeKey(place) + LEGACY_LOOK_INFIX)) return place;
        }
        return null;
    }

    /**
     * One layout's design as version 9 moved it, with the Drawer tile the Taskbar brought then:
     * version 12 turns that Taskbar into the Tray and keeps the tile.
     */
    private static void putDockDesign(@NonNull SharedPreferences.Editor editor,
                                      @NonNull LayoutVariant variant, @NonNull DockStyle style) {
        editor.putString(layoutWideKey(variant, KEY_DOCK_DESIGN), style.storageValue())
            .putBoolean(layoutWideKey(variant, KEY_DRAWER_TILE), style == DockStyle.TASKBAR);
    }

    /** {@code to} set to what {@code all} holds under {@code from}, or removed where it holds none. */
    private static void copy(@NonNull SharedPreferences.Editor editor, @NonNull Map<String, ?> all,
                             @NonNull String from, @NonNull String to) {
        Object value = all.get(from);
        if (value != null) put(editor, to, value);
        else editor.remove(to);
    }

    /** Writes a value read back from {@link SharedPreferences#getAll()} under a new key. */
    @SuppressWarnings("unchecked")
    private static void put(@NonNull SharedPreferences.Editor editor, @NonNull String key,
                            @NonNull Object value) {
        if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
        else if (value instanceof Integer) editor.putInt(key, (Integer) value);
        else if (value instanceof Long) editor.putLong(key, (Long) value);
        else if (value instanceof Float) editor.putFloat(key, (Float) value);
        else if (value instanceof String) editor.putString(key, (String) value);
        else if (value instanceof Set) editor.putStringSet(key, (Set<String>) value);
    }

    /** The keyboard height stored for one orientation; landscape falls back to portrait's. */
    @Nullable
    private Float storedKeyboardHeightScale(@NonNull PlaceOrientation orientation) {
        if (orientation == PlaceOrientation.LANDSCAPE) {
            Float landscape = storedFloat(TERMUX_APP.KEY_IN_APP_KEYBOARD_HEIGHT_SCALE_LANDSCAPE);
            if (landscape != null) return landscape;
        }
        return storedFloat(TERMUX_APP.KEY_IN_APP_KEYBOARD_HEIGHT_SCALE);
    }

    /** A float the file actually holds, or null where it never held one. */
    @Nullable
    private Float storedFloat(@NonNull String key) {
        if (!mStore.contains(key)) return null;
        float value = mStore.getFloat(key, Float.NaN);
        return Float.isNaN(value) || Float.isInfinite(value) ? null : value;
    }

    @NonNull
    private static String[] concat(@NonNull String[] head, @NonNull String... tail) {
        String[] out = new String[head.length + tail.length];
        System.arraycopy(head, 0, out, 0, head.length);
        System.arraycopy(tail, 0, out, head.length, tail.length);
        return out;
    }
}
