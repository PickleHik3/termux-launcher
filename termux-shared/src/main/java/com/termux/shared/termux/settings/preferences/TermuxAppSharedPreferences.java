package com.termux.shared.termux.settings.preferences;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.TypedValue;
import android.os.Build;
import android.view.Display;
import android.view.WindowManager;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.termux.shared.android.PackageUtils;
import com.termux.shared.settings.preferences.AppSharedPreferences;
import com.termux.shared.settings.preferences.PreferenceDraft;
import com.termux.shared.settings.preferences.SharedPreferenceUtils;
import com.termux.shared.settings.preferences.SharedPreferencesPreview;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.logger.Logger;
import com.termux.shared.data.DataUtils;
import com.termux.shared.termux.TermuxUtils;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.FontSizeSettingsAdapter;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

public class TermuxAppSharedPreferences extends AppSharedPreferences {

    /** This screen's font size limits and default; the adapter owns how they are computed. */
    private FontSizeSettingsAdapter.Range mFontRange = FontSizeSettingsAdapter.range(1f);

    private static final String LOG_TAG = "TermuxAppSharedPreferences";

    /**
     * The multi-process handle is asked for first. Both handles are the same store (the context
     * keeps one per file whatever the mode), but asking with {@code MODE_MULTI_PROCESS} for a store
     * that already exists checks the file for an outside change, and on a store made a moment ago
     * that check always finds one: its first load has not yet recorded the file's stat, or the file
     * does not exist yet. The reload it starts can read the file before a write and land after it,
     * putting the old values back in memory over the new one. Made by the multi-process request
     * itself, the store is returned without that check.
     */
    private TermuxAppSharedPreferences(@NonNull Context context) {
        this(context, displayIdSuffixOf(context));
    }

    private TermuxAppSharedPreferences(@NonNull Context context, @NonNull String displayIdSuffix) {
        this(context, SharedPreferenceUtils.getPrivateAndMultiProcessSharedPreferences(context,
            TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION), displayIdSuffix);
    }

    private TermuxAppSharedPreferences(@NonNull Context context, @NonNull SharedPreferences multiProcessSharedPreferences,
                                       @NonNull String displayIdSuffix) {
        this(
            context,
            SharedPreferenceUtils.getPrivateSharedPreferences(context, TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION),
            multiProcessSharedPreferences,
            displayIdSuffix
        );
    }

    public TermuxAppSharedPreferences(@NonNull Context context, @NonNull SharedPreferences sharedPreferences, @Nullable SharedPreferences multiProcessSharedPreferences) {
        this(context, sharedPreferences, multiProcessSharedPreferences, displayIdSuffixOf(context));
    }

    private TermuxAppSharedPreferences(@NonNull Context context, @NonNull SharedPreferences sharedPreferences,
                                       @Nullable SharedPreferences multiProcessSharedPreferences, @NonNull String displayIdSuffix) {
        super(context, sharedPreferences, multiProcessSharedPreferences);
        mDisplayIdSuffix = displayIdSuffix;
        sTerminalPageId = sharedPreferences.getInt(PageLookKeys.KEY_TERMINAL_PAGE_ID, -1);
        setFontVariables(context);
    }

    /**
     * What a direct read of the store asks: the store, or the editing session's draft over it
     * ({@link SharedPreferencesPreview}). The getters reach it through {@link SharedPreferenceUtils}.
     */
    @Nullable
    private SharedPreferences reads() {
        return SharedPreferencesPreview.readsFor(mSharedPreferences);
    }

    /**
     * These preferences writing into {@code draft}, an editing session's {@link PreferenceDraft}:
     * {@link #over} with the per-place sizes kept, so the dock's and the keyboard's heights are
     * still the layout store's, which has its own session.
     */
    @NonNull
    public TermuxAppSharedPreferences overDraft(@NonNull PreferenceDraft draft) {
        TermuxAppSharedPreferences out = over(draft);
        out.mPlaceSizes = mPlaceSizes;
        return out;
    }

    /** These preferences over {@code sharedPreferences} instead, for the same context and display. */
    @NonNull
    public TermuxAppSharedPreferences over(@NonNull SharedPreferences sharedPreferences) {
        return new TermuxAppSharedPreferences(getContext(), sharedPreferences, getMultiProcessSharedPreferences(),
            mDisplayIdSuffix);
    }

    /**
     * The font size key's suffix for the display the handle was built for: "" for the default
     * display. Read from the caller at {@link #build}, since the handle's own context is made from
     * the application and is tied to no display: on Android 11 and later its
     * {@link Context#getDisplay} throws.
     */
    @NonNull private final String mDisplayIdSuffix;

    /**
     * The {@link TermuxConstants#TERMUX_PACKAGE_NAME} package context, made once from the
     * application context and kept while that application is the one running, so a {@link #build}
     * does not create one per call: the dock, the chrome and every pane build a handle on each
     * pass. A handle only ever reads and writes preferences, so it needs neither the caller's
     * activity token nor its display. It is keyed on the application, never on the caller: a
     * package context reaches its application through its LoadedApk, so a per-caller
     * {@code WeakHashMap} kept every caller alive through its own value, and the Robolectric suite,
     * which starts a fresh application per test, retained one asset manager and its themes per
     * test class until the heap ran out. The preference lookups themselves still run on every
     * build, so {@code MODE_MULTI_PROCESS} keeps re-checking the file exactly as before.
     */
    @Nullable private static Context sPackageContextApp;
    @Nullable private static Context sPackageContext;

    @NonNull
    private static Context applicationOf(@NonNull Context caller) {
        Context app = caller.getApplicationContext();
        return app != null ? app : caller;
    }

    /** The cached package context for {@code caller}'s application, or null when it has none yet. */
    @Nullable
    private static synchronized Context cachedPackageContext(@NonNull Context caller) {
        return sPackageContextApp == applicationOf(caller) ? sPackageContext : null;
    }

    @Nullable
    private static synchronized Context rememberPackageContext(@NonNull Context caller, @Nullable Context packageContext) {
        if (packageContext == null) return null;
        sPackageContextApp = applicationOf(caller);
        sPackageContext = packageContext;
        return packageContext;
    }

    /**
     * Get {@link TermuxAppSharedPreferences}.
     *
     * @param context The {@link Context} to use to get the {@link Context} of the
     *                {@link TermuxConstants#TERMUX_PACKAGE_NAME}.
     * @return Returns the {@link TermuxAppSharedPreferences}. This will {@code null} if an exception is raised.
     */
    @Nullable
    public static TermuxAppSharedPreferences build(@NonNull final Context context) {
        Context termuxPackageContext = cachedPackageContext(context);
        if (termuxPackageContext == null)
            termuxPackageContext = rememberPackageContext(context,
                PackageUtils.getContextForPackage(applicationOf(context), TermuxConstants.TERMUX_PACKAGE_NAME));
        if (termuxPackageContext == null)
            return null;
        else
            return new TermuxAppSharedPreferences(termuxPackageContext, displayIdSuffixOf(context));
    }

    /**
     * Get {@link TermuxAppSharedPreferences}.
     *
     * @param context The {@link Context} to use to get the {@link Context} of the
     *                {@link TermuxConstants#TERMUX_PACKAGE_NAME}.
     * @param exitAppOnError If {@code true} and failed to get package context, then a dialog will
     *                       be shown which when dismissed will exit the app.
     * @return Returns the {@link TermuxAppSharedPreferences}. This will {@code null} if an exception is raised.
     */
    public static TermuxAppSharedPreferences build(@NonNull final Context context, final boolean exitAppOnError) {
        Context termuxPackageContext = cachedPackageContext(context);
        if (termuxPackageContext == null)
            termuxPackageContext = rememberPackageContext(context,
                TermuxUtils.getContextForPackageOrExitApp(applicationOf(context), TermuxConstants.TERMUX_PACKAGE_NAME, exitAppOnError));
        if (termuxPackageContext == null)
            return null;
        else
            return new TermuxAppSharedPreferences(termuxPackageContext, displayIdSuffixOf(context));
    }

    public boolean shouldShowTerminalToolbar() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_SHOW_TERMINAL_TOOLBAR, TERMUX_APP.DEFAULT_VALUE_SHOW_TERMINAL_TOOLBAR);
    }

    public void setShowTerminalToolbar(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_SHOW_TERMINAL_TOOLBAR, value, false);
    }

    public int getAppLauncherButtonCount() {
        int buttonCount = SharedPreferenceUtils.getIntStoredAsString(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_BUTTON_COUNT, TERMUX_APP.DEFAULT_APP_LAUNCHER_BUTTON_COUNT);
        return DataUtils.clamp(buttonCount, 1, 20);
    }

    public void setAppLauncherButtonCount(int value) {
        SharedPreferenceUtils.setIntStoredAsString(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_BUTTON_COUNT, DataUtils.clamp(value, 1, 20), false);
    }

    public String getAppLauncherInputChar() {
        String value = SharedPreferenceUtils.getString(
            mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_INPUT_CHAR,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_INPUT_CHAR,
            true
        );
        String normalized = normalizeAppLauncherInputChar(value);
        if (!normalized.equals(value)) {
            value = normalized;
            SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_INPUT_CHAR, value, true);
        }
        return value;
    }

    public boolean isAppLauncherInputCharEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_INPUT_CHAR_ENABLED,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_INPUT_CHAR_ENABLED);
    }

    public void setAppLauncherInputCharEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_INPUT_CHAR_ENABLED, value, false);
    }

    /**
     * The one answer to "which character starts app search": the stored prefix's first character,
     * or a space (the same "none" every reader already treats as no prefix) while the switch is off.
     */
    public char getAppLauncherSearchPrefix() {
        return searchPrefixChar(isAppLauncherInputCharEnabled(), getAppLauncherInputChar());
    }

    public static char searchPrefixChar(boolean enabled, @Nullable String stored) {
        if (!enabled || stored == null) return ' ';
        String trimmed = stored.trim();
        return trimmed.isEmpty() ? ' ' : trimmed.charAt(0);
    }

    public void setAppLauncherInputChar(String value) {
        value = normalizeAppLauncherInputChar(value);
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_INPUT_CHAR, value, false);
    }

    public String getAppLauncherDefaultButtons() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_DEFAULT_BUTTONS, TERMUX_APP.DEFAULT_APP_LAUNCHER_DEFAULT_BUTTONS, true);
    }

    public void setAppLauncherDefaultButtons(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_DEFAULT_BUTTONS, value, false);
    }

    /**
     * Where the three sizes the layout owns actually live once the launcher has a layout store.
     *
     * <p>Dock height, keyboard height and the keyboard's chin are laid out per orientation, and
     * shared by every place like the rest of the layout. The launcher installs the layout store
     * here through {@link #setPlaceSizes}, so the getters below keep their signatures and start
     * answering for the orientation on screen. Nothing installed leaves the global values the
     * launcher kept before, which is what the Settings screens and the tests read.
     */
    public interface PlaceSizes {
        float dockHeightScale();
        void setDockHeightScale(float value);
        float keyboardHeightScale();
        void setKeyboardHeightScale(float value);
        int keyboardChinDp();
        void setKeyboardChinDp(int value);
    }

    @Nullable private PlaceSizes mPlaceSizes;

    /** Hands the three per-place sizes to the layout store. Null puts them back on the file. */
    public void setPlaceSizes(@Nullable PlaceSizes placeSizes) {
        mPlaceSizes = placeSizes;
    }

    public float getAppLauncherBarHeightScale() {
        if (mPlaceSizes != null) return mPlaceSizes.dockHeightScale();
        return getSharedAppLauncherBarHeightScale();
    }

    public void setAppLauncherBarHeightScale(float value) {
        if (mPlaceSizes != null) {
            mPlaceSizes.setDockHeightScale(value);
            return;
        }
        SharedPreferenceUtils.setFloat(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_BAR_HEIGHT,
            clampAppLauncherBarHeightScale(value), false);
    }

    /** The dock height the launcher kept for everything, before it became a layout value. */
    public float getSharedAppLauncherBarHeightScale() {
        float heightScale = SharedPreferenceUtils.getFloat(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_BAR_HEIGHT, TERMUX_APP.DEFAULT_APP_LAUNCHER_BAR_HEIGHT);
        return DataUtils.rangedOrDefault(heightScale, TERMUX_APP.DEFAULT_APP_LAUNCHER_BAR_HEIGHT,
            TERMUX_APP.MIN_APP_LAUNCHER_BAR_HEIGHT, TERMUX_APP.MAX_APP_LAUNCHER_BAR_HEIGHT);
    }

    public static float clampAppLauncherBarHeightScale(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value))
            return TERMUX_APP.DEFAULT_APP_LAUNCHER_BAR_HEIGHT;
        return Math.max(TERMUX_APP.MIN_APP_LAUNCHER_BAR_HEIGHT,
            Math.min(TERMUX_APP.MAX_APP_LAUNCHER_BAR_HEIGHT, value));
    }

    public String getAppLauncherDockStyle() {
        String value = SharedPreferenceUtils.getString(
            mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_DOCK_STYLE,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_DOCK_STYLE,
            true
        );
        return normalizeAppLauncherDockStyle(value);
    }

    /** The Style of the whole chrome, from the stored {@code docked} / {@code floating}. */
    @NonNull
    public LayoutStyle getLayoutStyle() {
        return LayoutStyle.parse(getAppLauncherDockStyle());
    }

    public void setLayoutStyle(@NonNull LayoutStyle style) {
        setAppLauncherDockStyle(style.storageValue());
    }

    // ---- Style, Corners and Margin per half of the wall (ADR 0008) ----
    //
    // Linked across the wall since #84: both halves wear the Terminal's values, the keys every
    // surface always read, a Home layout of its own included, so crossing between the halves
    // never changes the chrome's shape. A half is still named so callers that ask for one keep
    // reading and writing the right value; Home's old keys beside them (TERMUX_APP.KEY_HOME_*)
    // are dropped by the layout store's migration and never read.

    /** The Style a half wears: the Terminal's {@link #getLayoutStyle()} on either half. */
    @NonNull
    public LayoutStyle getLayoutStyle(boolean home) {
        return getLayoutStyle();
    }

    /** Sets the Style both halves wear, from either half. */
    public void setLayoutStyle(boolean home, @NonNull LayoutStyle style) {
        setLayoutStyle(style);
    }

    /**
     * Whether edit mode alone edits {@code property}: Corners and Margin, kept in the one stores
     * ({@link #oneStoreValue}). The Appearance editor neither shows nor restores them.
     */
    public static boolean isEditModeShape(@NonNull SurfaceProperty property) {
        return property == SurfaceProperty.CORNER_RADIUS || property == SurfaceProperty.SIDE_GAP;
    }

    /** What {@link #oneStoreValue} answers for a property the one stores do not hold. */
    private static final int NOT_ONE_STORE = Integer.MIN_VALUE;

    /**
     * Corners and Margin as the one stores hold them (spec one-bar-geometry-2026-12-13): the Look's
     * Corners and the one Margin. Every surface, page and editor reads these; {@link #NOT_ONE_STORE}
     * for any other property.
     */
    private int oneStoreValue(@NonNull SurfaceProperty property) {
        if (property == SurfaceProperty.CORNER_RADIUS) return getLookCornersDp();
        if (property == SurfaceProperty.SIDE_GAP) return getTrmxMarginDp();
        return NOT_ONE_STORE;
    }

    /** Writes Corners or Margin to its one store; false for any other property. */
    private boolean writeOneStore(@NonNull SurfaceProperty property, int value) {
        if (property == SurfaceProperty.CORNER_RADIUS) {
            setLookCornersDp(value);
            return true;
        }
        if (property == SurfaceProperty.SIDE_GAP) {
            setTrmxMarginDp(value);
            return true;
        }
        return false;
    }

    /**
     * Global's Corners in dp, 0 to {@link TERMUX_APP#MAX_LOOK_CORNERS_DP}, as an editing session's
     * draft holds them while one is open. Never the old "follow the style" -1.
     */
    public int getLookCornersDp() {
        SharedPreferences reads = SharedPreferencesPreview.readsFor(mSharedPreferences);
        if (reads == null) reads = mSharedPreferences;
        if (reads == null) return TERMUX_APP.DEFAULT_LOOK_CORNERS_DP;
        int dp;
        try {
            dp = reads.getInt(TERMUX_APP.KEY_LOOK_CORNERS, TERMUX_APP.DEFAULT_LOOK_CORNERS_DP);
        } catch (ClassCastException e) {
            dp = TERMUX_APP.DEFAULT_LOOK_CORNERS_DP;
        }
        return Math.max(0, Math.min(TERMUX_APP.MAX_LOOK_CORNERS_DP, dp));
    }

    /** Writes Global's Corners, clamped ({@link #getLookCornersDp}). */
    public void setLookCornersDp(int dp) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_LOOK_CORNERS,
            Math.max(0, Math.min(TERMUX_APP.MAX_LOOK_CORNERS_DP, dp)), false);
    }

    /** Corners for a half, in dp: Global's on either half. */
    public int getLayoutCornersDp(boolean home) {
        return getSurfaceGlobalValue(SurfaceProperty.CORNER_RADIUS);
    }

    /** Sets the Corners both halves wear, from either half. */
    public void setLayoutCornersDp(boolean home, int dp) {
        setSurfaceGlobalValue(SurfaceProperty.CORNER_RADIUS, dp);
    }

    /**
     * The Margin the surfaces wear, in dp as stored: Global's on every page, Home's and the
     * Terminal's alike (one Margin since 2026-11-08, {@link LookGridMarginMigration}). The half
     * is still named so callers that ask for one keep compiling against one answer.
     */
    public int getLayoutMarginDp(boolean home) {
        return getGlobalMarginDp();
    }

    /** Global's Margin, in dp as stored: what every kind of page wears until it holds its own. */
    public int getGlobalMarginDp() {
        return getSurfaceGlobalValue(SurfaceProperty.SIDE_GAP);
    }

    /** Sets Global's Margin, which every kind of page without its own follows. */
    public void setLayoutMarginDp(boolean home, int dp) {
        setSurfaceGlobalValue(SurfaceProperty.SIDE_GAP, dp);
    }

    /**
     * The Style of the whole chrome: Docked joins every piece flush into one frame around the
     * pane's opening; Floating sets each card apart with Margin's air between.
     */
    public enum LayoutStyle {
        DOCKED(TERMUX_APP.APP_LAUNCHER_DOCK_STYLE_DOCKED),
        FLOATING(TERMUX_APP.APP_LAUNCHER_DOCK_STYLE_FLOATING);

        private final String mStorageValue;

        LayoutStyle(String storageValue) {
            mStorageValue = storageValue;
        }

        public String storageValue() {
            return mStorageValue;
        }

        /** The Style a stored value names; Docked for anything unknown. Old values still read. */
        @NonNull
        public static LayoutStyle parse(@Nullable String value) {
            return TERMUX_APP.APP_LAUNCHER_DOCK_STYLE_FLOATING.equals(normalizeAppLauncherDockStyle(value))
                ? FLOATING : DOCKED;
        }
    }

    public void setAppLauncherDockStyle(String value) {
        SharedPreferenceUtils.setString(
            mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_DOCK_STYLE,
            normalizeAppLauncherDockStyle(value),
            false
        );
    }

    public int getAppLauncherDockCornerRadius() {
        int value = resolveSurfaceValue(SurfaceSlot.DOCK, SurfaceProperty.CORNER_RADIUS,
            TERMUX_APP.KEY_APP_LAUNCHER_DOCK_CORNER_RADIUS, TERMUX_APP.DEFAULT_APP_LAUNCHER_DOCK_CORNER_RADIUS, sTerminalPageId);
        if (value < 0) return TERMUX_APP.DEFAULT_APP_LAUNCHER_DOCK_CORNER_RADIUS;
        return Math.min(TERMUX_APP.MAX_APP_LAUNCHER_DOCK_CORNER_RADIUS, value);
    }

    public void setAppLauncherDockCornerRadius(int value) {
        writeSurfaceValue(SurfaceSlot.DOCK, SurfaceProperty.CORNER_RADIUS,
            TERMUX_APP.KEY_APP_LAUNCHER_DOCK_CORNER_RADIUS, value < 0 ? TERMUX_APP.DEFAULT_APP_LAUNCHER_DOCK_CORNER_RADIUS
                : Math.min(TERMUX_APP.MAX_APP_LAUNCHER_DOCK_CORNER_RADIUS, value));
    }

    public boolean isAppLauncherQuickReplySwipeEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_QUICK_REPLY_SWIPE,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_QUICK_REPLY_SWIPE);
    }

    public void setAppLauncherQuickReplySwipeEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_QUICK_REPLY_SWIPE, value, false);
    }

    public String getAppLauncherDrawerViewType() {
        return normalizeAppLauncherDrawerViewType(SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_VIEW_TYPE,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_DRAWER_VIEW_TYPE, true));
    }

    public void setAppLauncherDrawerViewType(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_VIEW_TYPE,
            normalizeAppLauncherDrawerViewType(value), false);
    }

    /** The drawer's icon size in dp as text: "auto", "48", "54" or "60". */
    public String getAppLauncherDrawerIconSize() {
        return normalizeDrawerGridValue(SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_ICON_SIZE,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_DRAWER_ICON_SIZE, true), "48", "54", "60");
    }

    public void setAppLauncherDrawerIconSize(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_ICON_SIZE,
            normalizeDrawerGridValue(value, "48", "54", "60"), false);
    }

    /** The drawer's column count as text: "auto", "4", "5" or "6". */
    public String getAppLauncherDrawerColumns() {
        return normalizeDrawerGridValue(SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_COLUMNS,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_DRAWER_COLUMNS, true), "4", "5", "6");
    }

    public void setAppLauncherDrawerColumns(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_COLUMNS,
            normalizeDrawerGridValue(value, "4", "5", "6"), false);
    }

    /** The horizontal drawer's row count as text: "auto", "3", "4", "5" or "6". */
    public String getAppLauncherDrawerRows() {
        return normalizeDrawerGridValue(SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_ROWS,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_DRAWER_ROWS, true), "3", "4", "5", "6");
    }

    public void setAppLauncherDrawerRows(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_ROWS,
            normalizeDrawerGridValue(value, "3", "4", "5", "6"), false);
    }

    /** One of {@code allowed}, else auto: a stored value this build does not know reads as auto. */
    private static String normalizeDrawerGridValue(String value, String... allowed) {
        if (value != null) {
            for (String candidate : allowed)
                if (candidate.equals(value)) return candidate;
        }
        return TERMUX_APP.APP_LAUNCHER_DRAWER_GRID_AUTO;
    }

    public String getAppLauncherDrawerSection() {
        return normalizeAppLauncherDrawerSection(SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_SECTION,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_DRAWER_SECTION, true));
    }

    public void setAppLauncherDrawerSection(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_SECTION,
            normalizeAppLauncherDrawerSection(value), false);
    }

    private static String normalizeAppLauncherDrawerSection(String value) {
        return TERMUX_APP.APP_LAUNCHER_DRAWER_SECTION_CATEGORIES.equals(value)
            ? TERMUX_APP.APP_LAUNCHER_DRAWER_SECTION_CATEGORIES
            : TERMUX_APP.APP_LAUNCHER_DRAWER_SECTION_APPS;
    }

    private static String normalizeAppLauncherDrawerViewType(String value) {
        if (TERMUX_APP.APP_LAUNCHER_DRAWER_VIEW_TYPE_DEFAULT.equals(value))
            return TERMUX_APP.APP_LAUNCHER_DRAWER_VIEW_TYPE_DEFAULT;
        if (TERMUX_APP.APP_LAUNCHER_DRAWER_VIEW_TYPE_HORIZONTAL.equals(value))
            return TERMUX_APP.APP_LAUNCHER_DRAWER_VIEW_TYPE_HORIZONTAL;
        if (TERMUX_APP.APP_LAUNCHER_DRAWER_VIEW_TYPE_CATEGORIES.equals(value))
            return TERMUX_APP.APP_LAUNCHER_DRAWER_VIEW_TYPE_CATEGORIES;
        return TERMUX_APP.APP_LAUNCHER_DRAWER_VIEW_TYPE_VERTICAL;
    }

    public boolean isAppLauncherDrawerSearchOnOpenEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_SEARCH_ON_OPEN,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_DRAWER_SEARCH_ON_OPEN);
    }

    public void setAppLauncherDrawerSearchOnOpenEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_SEARCH_ON_OPEN, value, false);
    }

    public boolean isAppLauncherDrawerSearchAndroidKeyboardEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_SEARCH_ANDROID_KEYBOARD,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_DRAWER_SEARCH_ANDROID_KEYBOARD);
    }

    public void setAppLauncherDrawerSearchAndroidKeyboardEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_SEARCH_ANDROID_KEYBOARD, value, false);
    }

    public int getAppLauncherDrawerCornerRadius() {
        LookGrid grid = lookGrid();
        // The drawer is a sheet: it wears Global's Corners, with no value of its own.
        int value = grid.value(LookGrid.Property.CORNERS, null);
        if (value < 0) return TERMUX_APP.DEFAULT_APP_LAUNCHER_DRAWER_CORNER_RADIUS;
        return Math.min(TERMUX_APP.MAX_APP_LAUNCHER_DRAWER_CORNER_RADIUS, value);
    }

    /** What {@code getStatusBarBlurRadius} answers for one page, a negative id for the wall (ADR 0015). */
    public int getStatusBarBlurRadius(int pageId) {
        return DataUtils.clamp(resolveSurfaceValue(SurfaceSlot.STATUS, SurfaceProperty.BLUR,
            TERMUX_APP.KEY_STATUS_BAR_BLUR_RADIUS, TERMUX_APP.DEFAULT_STATUS_BAR_BLUR_RADIUS, pageId), 0, 48);
    }

    public void setStatusBarBlurRadius(int value) {
        writeSurfaceValue(SurfaceSlot.STATUS, SurfaceProperty.BLUR,
            TERMUX_APP.KEY_STATUS_BAR_BLUR_RADIUS, DataUtils.clamp(value, 0, 48));
    }

    /** What {@code getStatusBarOpacity} answers for one page, a negative id for the wall (ADR 0015). */
    public int getStatusBarOpacity(int pageId) {
        return DataUtils.clamp(resolveSurfaceValue(SurfaceSlot.STATUS, SurfaceProperty.OPACITY,
            TERMUX_APP.KEY_STATUS_BAR_OPACITY, TERMUX_APP.DEFAULT_STATUS_BAR_OPACITY, pageId), 0, 100);
    }

    public void setStatusBarOpacity(int value) {
        writeSurfaceValue(SurfaceSlot.STATUS, SurfaceProperty.OPACITY,
            TERMUX_APP.KEY_STATUS_BAR_OPACITY, DataUtils.clamp(value, 0, 100));
    }

    /** What {@code getStatusBarTintStrength} answers for one page, a negative id for the wall (ADR 0015). */
    public int getStatusBarTintStrength(int pageId) {
        return DataUtils.clamp(resolveSurfaceValue(SurfaceSlot.STATUS, SurfaceProperty.TINT,
            TERMUX_APP.KEY_STATUS_BAR_TINT_STRENGTH, TERMUX_APP.DEFAULT_SURFACE_GLOBAL_TINT, pageId), 0, 100);
    }

    public void setStatusBarTintStrength(int value) {
        writeSurfaceValue(SurfaceSlot.STATUS, SurfaceProperty.TINT,
            TERMUX_APP.KEY_STATUS_BAR_TINT_STRENGTH, DataUtils.clamp(value, 0, 100));
    }

    /** How much accent colour the terminal's glass mixes in, percent. */
    public int getTerminalTintStrength() {
        return DataUtils.clamp(resolveSurfaceValue(SurfaceSlot.CANVAS, SurfaceProperty.TINT,
            TERMUX_APP.KEY_TERMINAL_TINT_STRENGTH, TERMUX_APP.DEFAULT_SURFACE_GLOBAL_TINT, sTerminalPageId), 0, 100);
    }

    public void setTerminalTintStrength(int value) {
        writeSurfaceValue(SurfaceSlot.CANVAS, SurfaceProperty.TINT,
            TERMUX_APP.KEY_TERMINAL_TINT_STRENGTH, DataUtils.clamp(value, 0, 100));
    }

    /** What {@code getInAppKeyboardTintStrength} answers for one page, a negative id for the wall (ADR 0015). */
    public int getInAppKeyboardTintStrength(int pageId) {
        return DataUtils.clamp(resolveSurfaceValue(SurfaceSlot.KEYBOARD, SurfaceProperty.TINT,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_TINT_STRENGTH, TERMUX_APP.DEFAULT_SURFACE_GLOBAL_TINT, pageId),
            0, 100);
    }

    public void setInAppKeyboardTintStrength(int value) {
        writeSurfaceValue(SurfaceSlot.KEYBOARD, SurfaceProperty.TINT,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_TINT_STRENGTH, DataUtils.clamp(value, 0, 100));
    }

    /** What {@code getDockTintStrength} answers for one page, a negative id for the wall (ADR 0015). */
    public int getDockTintStrength(int pageId) {
        return DataUtils.clamp(resolveSurfaceValue(SurfaceSlot.DOCK, SurfaceProperty.TINT,
            TERMUX_APP.KEY_DOCK_TINT_STRENGTH, TERMUX_APP.DEFAULT_SURFACE_GLOBAL_TINT, pageId), 0, 100);
    }

    public void setDockTintStrength(int value) {
        writeSurfaceValue(SurfaceSlot.DOCK, SurfaceProperty.TINT,
            TERMUX_APP.KEY_DOCK_TINT_STRENGTH, DataUtils.clamp(value, 0, 100));
    }

    /** What {@code getStatusBarGrain} answers for one page, a negative id for the wall (ADR 0015). */
    public int getStatusBarGrain(int pageId) {
        return DataUtils.clamp(resolveSurfaceValue(SurfaceSlot.STATUS, SurfaceProperty.GRAIN,
            TERMUX_APP.KEY_STATUS_BAR_GRAIN, TERMUX_APP.DEFAULT_STATUS_BAR_GRAIN, pageId), 0, 100);
    }

    public void setStatusBarGrain(int value) {
        writeSurfaceValue(SurfaceSlot.STATUS, SurfaceProperty.GRAIN,
            TERMUX_APP.KEY_STATUS_BAR_GRAIN, DataUtils.clamp(value, 0, 100));
    }

    public int getStatusBarCornerRadius() {
        int value = resolveSurfaceValue(SurfaceSlot.STATUS, SurfaceProperty.CORNER_RADIUS,
            TERMUX_APP.KEY_STATUS_BAR_CORNER_RADIUS, TERMUX_APP.DEFAULT_STATUS_BAR_CORNER_RADIUS, sTerminalPageId);
        return value < 0 ? TERMUX_APP.DEFAULT_STATUS_BAR_CORNER_RADIUS
            : Math.min(TERMUX_APP.MAX_STATUS_BAR_CORNER_RADIUS, value);
    }

    public void setStatusBarCornerRadius(int value) {
        writeSurfaceValue(SurfaceSlot.STATUS, SurfaceProperty.CORNER_RADIUS,
            TERMUX_APP.KEY_STATUS_BAR_CORNER_RADIUS, value < 0 ? TERMUX_APP.DEFAULT_STATUS_BAR_CORNER_RADIUS
                : Math.min(TERMUX_APP.MAX_STATUS_BAR_CORNER_RADIUS, value));
    }

    /**
     * Shape of the status row's two chips — the sessions indicator and the window pills — in dp, or
     * {@code -1} while they still follow the bar's own shape.
     */
    public int getStatusIndicatorCornerRadius() {
        int value = SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_INDICATOR_CORNER_RADIUS,
            TERMUX_APP.DEFAULT_STATUS_INDICATOR_CORNER_RADIUS);
        return value < 0 ? -1
            : Math.min(TERMUX_APP.MAX_STATUS_INDICATOR_CORNER_RADIUS, value);
    }

    /** Wallpaper blur radius (dp) of the terminal's bordered glass pane; 0 disables. */
    /**
     * Docked terminal frame corner radius (dp). Deliberately outside the surface cascade — see
     * {@link TERMUX_APP#KEY_TERMINAL_CORNER_RADIUS} — so it neither detaches from nor follows Global.
     */
    public int getTerminalCornerRadius() {
        return DataUtils.clamp(SharedPreferenceUtils.getInt(mSharedPreferences,
                TERMUX_APP.KEY_TERMINAL_CORNER_RADIUS, TERMUX_APP.DEFAULT_TERMINAL_CORNER_RADIUS),
            0, TERMUX_APP.MAX_TERMINAL_CORNER_RADIUS);
    }

    public void setTerminalCornerRadius(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_CORNER_RADIUS,
            DataUtils.clamp(value, 0, TERMUX_APP.MAX_TERMINAL_CORNER_RADIUS), false);
    }

    /** The panes' Blur, dp (the Terminal's Background): its own key, else the shipped value. */
    public int getTerminalGlassBlurRadius() {
        return DataUtils.clamp(SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_BG_BLUR, TERMUX_APP.DEFAULT_TERMINAL_BG_BLUR), 0,
            TERMUX_APP.MAX_TERMINAL_BG_BLUR);
    }

    public void setTerminalGlassBlurRadius(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_BG_BLUR,
            DataUtils.clamp(value, 0, TERMUX_APP.MAX_TERMINAL_BG_BLUR), false);
    }

    /**
     * The black dim over the wallpaper behind the Workspaces, percent; Home's is its own
     * ({@link #getHomeWallpaperDim}). Its own key, else the shipped value.
     */
    public int getTerminalWallpaperDim() {
        return DataUtils.clamp(SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_WALLPAPER_DIM, TERMUX_APP.DEFAULT_TERMINAL_WALLPAPER_DIM),
            0, 100);
    }

    public void setTerminalWallpaperDim(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_WALLPAPER_DIM,
            DataUtils.clamp(value, 0, 100), false);
    }

    /** The black dim over the wallpaper behind Home's pages and the AI page, percent. */
    public int getHomeWallpaperDim() {
        return DataUtils.clamp(SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_HOME_WALLPAPER_DIM, TERMUX_APP.DEFAULT_HOME_WALLPAPER_DIM), 0, 100);
    }

    public void setHomeWallpaperDim(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_HOME_WALLPAPER_DIM,
            DataUtils.clamp(value, 0, 100), false);
    }

    public int getTerminalGlassGrain() {
        return DataUtils.clamp(resolveSurfaceValue(SurfaceSlot.CANVAS, SurfaceProperty.GRAIN,
            TERMUX_APP.KEY_TERMINAL_GLASS_GRAIN, TERMUX_APP.DEFAULT_TERMINAL_GLASS_GRAIN, sTerminalPageId), 0, 100);
    }

    public void setTerminalGlassGrain(int value) {
        writeSurfaceValue(SurfaceSlot.CANVAS, SurfaceProperty.GRAIN,
            TERMUX_APP.KEY_TERMINAL_GLASS_GRAIN, DataUtils.clamp(value, 0, 100));
    }

    /**
     * Opacity of the black backdrop over the wallpaper, behind every surface (percent); 0 leaves
     * the wallpaper undimmed.
     *
     * <p>Supersedes the old {@code wallpaper_backdrop_opacity}, which stored the complement — the
     * wallpaper's own visibility — and so ran backwards under a slider labelled Opacity. A value
     * left over from that key is complemented on read rather than rewritten, so the migration is
     * idempotent and a downgrade still finds its own key intact.
     */
    public int getWallpaperBackdropDim() {
        int stored = SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_WALLPAPER_BACKDROP_DIM, -1);
        if (stored < 0) {
            int legacy = SharedPreferenceUtils.getInt(mSharedPreferences,
                TERMUX_APP.KEY_WALLPAPER_BACKDROP_OPACITY, -1);
            stored = legacy < 0
                ? TERMUX_APP.DEFAULT_WALLPAPER_BACKDROP_DIM
                : 100 - DataUtils.clamp(legacy, 0, 100);
        }
        return DataUtils.clamp(stored, 0, 100);
    }

    public void setWallpaperBackdropDim(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_WALLPAPER_BACKDROP_DIM,
            DataUtils.clamp(value, 0, 100), false);
    }

    /**
     * The starting magnification for a device that has never set the wallpaper alignment slider,
     * as a percent. Nothing OS magnifies the wallpaper at composite time and ignores a request not
     * to; every other ROM measured so far renders it unzoomed.
     *
     * @param manufacturer {@link Build#MANUFACTURER}, or {@code null} where it is unknown
     */
    public static int defaultWallpaperRenderZoom(@Nullable String manufacturer) {
        return "nothing".equalsIgnoreCase(manufacturer)
            ? TERMUX_APP.DEFAULT_WALLPAPER_RENDER_ZOOM_NOTHING_OS
            : TERMUX_APP.DEFAULT_WALLPAPER_RENDER_ZOOM;
    }

    /** Gap between tiled terminal panes, in dp. */
    public int getTerminalPaneGap() {
        return DataUtils.clamp(SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_PANE_GAP, TERMUX_APP.DEFAULT_TERMINAL_PANE_GAP),
            0, TERMUX_APP.MAX_TERMINAL_PANE_GAP);
    }

    public void setTerminalPaneGap(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_PANE_GAP,
            DataUtils.clamp(value, 0, TERMUX_APP.MAX_TERMINAL_PANE_GAP), false);
    }

    public String getTerminalPaneBorderColour() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_PANE_BORDER_COLOUR, TERMUX_APP.DEFAULT_TERMINAL_PANE_BORDER_COLOUR, true);
    }

    public void setTerminalPaneBorderColour(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_PANE_BORDER_COLOUR, value, false);
    }

    public int getTerminalPaneBorderCustom() {
        return SharedPreferenceUtils.getInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_PANE_BORDER_CUSTOM, 0);
    }

    public void setTerminalPaneBorderCustom(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_PANE_BORDER_CUSTOM, value, false);
    }

    public String getTerminalPaneFocusColour() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_PANE_FOCUS_COLOUR, TERMUX_APP.DEFAULT_TERMINAL_PANE_FOCUS_COLOUR, true);
    }

    public void setTerminalPaneFocusColour(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_PANE_FOCUS_COLOUR, value, false);
    }

    public int getTerminalPaneFocusCustom() {
        return SharedPreferenceUtils.getInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_PANE_FOCUS_CUSTOM, 0);
    }

    public void setTerminalPaneFocusCustom(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_PANE_FOCUS_CUSTOM, value, false);
    }

    public boolean getTerminalPaneGlow() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_PANE_GLOW, TERMUX_APP.DEFAULT_TERMINAL_PANE_GLOW);
    }

    public void setTerminalPaneGlow(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_PANE_GLOW, value, false);
    }

    public String getTerminalPaneGlowColour() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_PANE_GLOW_COLOUR, TERMUX_APP.DEFAULT_TERMINAL_PANE_GLOW_COLOUR, true);
    }

    public void setTerminalPaneGlowColour(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_PANE_GLOW_COLOUR, value, false);
    }

    public int getTerminalPaneGlowCustom() {
        return SharedPreferenceUtils.getInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_PANE_GLOW_CUSTOM, 0);
    }

    public void setTerminalPaneGlowCustom(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_PANE_GLOW_CUSTOM, value, false);
    }

    public static int clampSurfaceHorizontalInset(int value) {
        return DataUtils.clamp(value, 0, TERMUX_APP.MAX_SURFACE_HORIZONTAL_INSET);
    }

    public int getDockHorizontalInset() {
        return clampSurfaceHorizontalInset(resolveSurfaceValue(SurfaceSlot.DOCK, SurfaceProperty.SIDE_GAP,
            TERMUX_APP.KEY_DOCK_HORIZONTAL_INSET, TERMUX_APP.DEFAULT_SURFACE_HORIZONTAL_INSET, sTerminalPageId));
    }

    public void setDockHorizontalInset(int value) {
        writeSurfaceValue(SurfaceSlot.DOCK, SurfaceProperty.SIDE_GAP,
            TERMUX_APP.KEY_DOCK_HORIZONTAL_INSET, clampSurfaceHorizontalInset(value));
    }

    public int getInAppKeyboardHorizontalInset() {
        return clampSurfaceHorizontalInset(resolveSurfaceValue(SurfaceSlot.KEYBOARD, SurfaceProperty.SIDE_GAP,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_HORIZONTAL_INSET, TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_HORIZONTAL_INSET, sTerminalPageId));
    }

    public void setInAppKeyboardHorizontalInset(int value) {
        writeSurfaceValue(SurfaceSlot.KEYBOARD, SurfaceProperty.SIDE_GAP,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_HORIZONTAL_INSET, clampSurfaceHorizontalInset(value));
    }

    public int getStatusBarHorizontalInset() {
        return clampSurfaceHorizontalInset(resolveSurfaceValue(SurfaceSlot.STATUS, SurfaceProperty.SIDE_GAP,
            TERMUX_APP.KEY_STATUS_BAR_HORIZONTAL_INSET, TERMUX_APP.DEFAULT_SURFACE_HORIZONTAL_INSET, sTerminalPageId));
    }

    public void setStatusBarHorizontalInset(int value) {
        writeSurfaceValue(SurfaceSlot.STATUS, SurfaceProperty.SIDE_GAP,
            TERMUX_APP.KEY_STATUS_BAR_HORIZONTAL_INSET, clampSurfaceHorizontalInset(value));
    }

    /**
     * See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_WORKSPACES_PLACE}: the stored word,
     * {@code below} for anything unknown.
     */
    @NonNull
    public String getTrmxWorkspacesPlace() {
        String stored = SharedPreferenceUtils.getString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WORKSPACES_PLACE, null, true);
        return TermuxPreferenceConstants.TERMUX_APP.TRMX_WORKSPACES_PLACE_BESIDE.equals(stored)
            ? TermuxPreferenceConstants.TERMUX_APP.TRMX_WORKSPACES_PLACE_BESIDE
            : TermuxPreferenceConstants.TERMUX_APP.TRMX_WORKSPACES_PLACE_BELOW;
    }

    /** The Dock clock's face key, one of {@code TRMX_DOCK_CLOCK_FACES}; the default for anything else. */
    @NonNull
    public String getTrmxDockClockFace() {
        String stored = SharedPreferenceUtils.getString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DOCK_CLOCK_FACE, null, true);
        return TermuxPreferenceConstants.TERMUX_APP.TRMX_DOCK_CLOCK_FACES.contains(stored) ? stored
            : TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_DOCK_CLOCK_FACE;
    }

    public void setTrmxDockClockFace(@NonNull String face) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DOCK_CLOCK_FACE,
            TermuxPreferenceConstants.TERMUX_APP.TRMX_DOCK_CLOCK_FACES.contains(face) ? face
                : TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_DOCK_CLOCK_FACE, false);
    }

    /** How the Dock's navigation item looks: {@code line}, else {@code arrows}. */
    @NonNull
    public String getTrmxDockNavigationLook() {
        String stored = SharedPreferenceUtils.getString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DOCK_NAVIGATION_LOOK, null, true);
        return TermuxPreferenceConstants.TERMUX_APP.TRMX_DOCK_NAVIGATION_LINE.equals(stored)
            ? TermuxPreferenceConstants.TERMUX_APP.TRMX_DOCK_NAVIGATION_LINE
            : TermuxPreferenceConstants.TERMUX_APP.TRMX_DOCK_NAVIGATION_ARROWS;
    }

    public void setTrmxDockNavigationLook(@NonNull String look) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DOCK_NAVIGATION_LOOK, look, false);
    }

    /** Writes where the Workspaces stand: {@code beside}, else {@code below}. */
    public void setTrmxWorkspacesPlace(@NonNull String place) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WORKSPACES_PLACE,
            TermuxPreferenceConstants.TERMUX_APP.TRMX_WORKSPACES_PLACE_BESIDE.equals(place)
                ? TermuxPreferenceConstants.TERMUX_APP.TRMX_WORKSPACES_PLACE_BESIDE
                : TermuxPreferenceConstants.TERMUX_APP.TRMX_WORKSPACES_PLACE_BELOW, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_EXTRA_KEYS}. */
    public boolean isTrmxExtraKeysRowShown() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_EXTRA_KEYS,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_EXTRA_KEYS);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_DRAWER_TOOL}. */
    public boolean isTrmxDrawerToolShown() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DRAWER_TOOL,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_DRAWER_TOOL);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_BAR_RAIL_SIDE}. */
    @NonNull
    public String getTrmxBarRailSide() {
        String side = SharedPreferenceUtils.getString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_RAIL_SIDE,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_RAIL_SIDE, true);
        return side == null ? TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_RAIL_SIDE : side;
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_BAR_RAIL_SIZE}. */
    public int getTrmxBarRailSize() {
        return clampedInt(TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_RAIL_SIZE,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_RAIL_SIZE,
            TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_BAR_RAIL_SIZE,
            TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_BAR_RAIL_SIZE);
    }

    /** Writes {@link #getTrmxBarRailSize}. */
    public void setTrmxBarRailSize(int percent) {
        SharedPreferenceUtils.setInt(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_RAIL_SIZE,
            Math.max(TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_BAR_RAIL_SIZE,
                Math.min(TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_BAR_RAIL_SIZE, percent)), false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_BAR_READING}. */
    public boolean isTrmxBarReadingShown() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_READING,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_READING);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_BAR_READING_KIND}. */
    @NonNull
    public String getTrmxBarReadingKind() {
        String kind = SharedPreferenceUtils.getString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_READING_KIND,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_READING_KIND, true);
        return kind == null ? TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_READING_KIND : kind;
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_BAR_READING_DETAIL}: glyphs or values. */
    @NonNull
    public String getTrmxBarReadingDetail() {
        String detail = SharedPreferenceUtils.getString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_READING_DETAIL,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_READING_DETAIL, true);
        return TermuxPreferenceConstants.TERMUX_APP.TRMX_BAR_READING_DETAIL_VALUES.equals(detail)
            ? detail : TermuxPreferenceConstants.TERMUX_APP.TRMX_BAR_READING_DETAIL_GLYPHS;
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_BAR_APPS_PER_PAGE}: 0 is as many as fit. */
    public int getTrmxBarAppsPerPage() {
        int apps = SharedPreferenceUtils.getInt(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_APPS_PER_PAGE,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_APPS_PER_PAGE);
        return Math.max(TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_BAR_APPS_PER_PAGE,
            Math.min(TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_BAR_APPS_PER_PAGE, apps));
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_BAR_APP_ICON_SIZE}: percent, 100 is today's. */
    public int getTrmxBarAppIconSize() {
        return clampedInt(TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_APP_ICON_SIZE,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_APP_ICON_SIZE,
            TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_BAR_APP_ICON_SIZE,
            TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_BAR_APP_ICON_SIZE);
    }

    /** Writes {@link #getTrmxBarAppIconSize}. */
    public void setTrmxBarAppIconSize(int percent) {
        SharedPreferenceUtils.setInt(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_APP_ICON_SIZE,
            Math.max(TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_BAR_APP_ICON_SIZE,
                Math.min(TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_BAR_APP_ICON_SIZE, percent)), false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_BAR_APP_GAP}: dp, -1 spreads evenly. */
    public int getTrmxBarAppGap() {
        return clampedInt(TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_APP_GAP,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_APP_GAP,
            TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_BAR_APP_GAP,
            TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_BAR_APP_GAP);
    }

    /** Writes {@link #getTrmxBarAppGap}. */
    public void setTrmxBarAppGap(int dp) {
        SharedPreferenceUtils.setInt(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_APP_GAP,
            Math.max(TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_BAR_APP_GAP,
                Math.min(TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_BAR_APP_GAP, dp)), false);
    }

    /** The retired Rows of apps, and how much bigger one row's icons stood in a two-line item without it. */
    private static final String KEY_RETIRED_BAR_APP_ROWS = "terl_bar_app_rows";
    private static final float RETIRED_ONE_ROW_SCALE = 1.25f;

    /**
     * One-time: Rows of apps is gone, the Icon size deciding how many rows stand in a taller Apps
     * item. Where it was off the item drew one row of bigger icons; the Icon size takes their size.
     */
    public synchronized void foldBarAppRows() {
        if (mSharedPreferences == null || !mSharedPreferences.contains(KEY_RETIRED_BAR_APP_ROWS)) return;
        if (!SharedPreferenceUtils.getBoolean(mSharedPreferences, KEY_RETIRED_BAR_APP_ROWS, true)) {
            setTrmxBarAppIconSize(Math.round(getTrmxBarAppIconSize() * RETIRED_ONE_ROW_SCALE));
        }
        mSharedPreferences.edit().remove(KEY_RETIRED_BAR_APP_ROWS).apply();
    }

    private int clampedInt(@NonNull String key, int fallback, int min, int max) {
        return Math.max(min, Math.min(max, SharedPreferenceUtils.getInt(mSharedPreferences, key, fallback)));
    }

    /** Writes {@link #getTrmxBarAppsPerPage}. */
    public void setTrmxBarAppsPerPage(int apps) {
        SharedPreferenceUtils.setInt(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_APPS_PER_PAGE,
            Math.max(TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_BAR_APPS_PER_PAGE,
                Math.min(TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_BAR_APPS_PER_PAGE, apps)), false);
    }

    /**
     * Whether the dock's status shows the reading kept under {@code key}, one of the
     * {@code KEY_TRMX_BAR_SHOW_*} keys; on by default.
     */
    public boolean isTrmxBarReadingOn(@NonNull String key) {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, key,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_SHOW_READING);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_DOCK_HINTS}. */
    public boolean isTrmxDockHints() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DOCK_HINTS,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_DOCK_HINTS);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_LINUX_APPS_ALONE}. */
    public boolean isLinuxAppsAlone() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_LINUX_APPS_ALONE,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_LINUX_APPS_ALONE);
    }

    /** Once: an install from before Linux apps opened alone keeps them tiling. */
    public synchronized void pinLinuxAppsAlone(boolean freshInstall) {
        if (mSharedPreferences == null) return;
        if (SharedPreferenceUtils.getBoolean(mSharedPreferences,
                TermuxPreferenceConstants.TERMUX_APP.KEY_LINUX_APPS_ALONE_PINNED, false)) return;
        if (!freshInstall && !mSharedPreferences.contains(TermuxPreferenceConstants.TERMUX_APP.KEY_LINUX_APPS_ALONE)) {
            SharedPreferenceUtils.setBoolean(mSharedPreferences,
                TermuxPreferenceConstants.TERMUX_APP.KEY_LINUX_APPS_ALONE, false, false);
        }
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_LINUX_APPS_ALONE_PINNED, true, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_DOCK_NAMES}. */
    public boolean isTrmxDockNames() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DOCK_NAMES,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_DOCK_NAMES);
    }

    /**
     * One-time: an install from before Button names keeps its Dock without them; a new one gets the
     * default. Called at start-up with the real freshness, as {@link #pinDrawerViewType} is.
     */
    public synchronized void pinDockNames(boolean freshInstall) {
        if (mSharedPreferences == null) return;
        if (SharedPreferenceUtils.getBoolean(mSharedPreferences,
                TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DOCK_NAMES_PINNED, false)) return;
        if (!freshInstall && !mSharedPreferences.contains(TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DOCK_NAMES)) {
            SharedPreferenceUtils.setBoolean(mSharedPreferences,
                TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DOCK_NAMES, false, false);
        }
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DOCK_NAMES_PINNED, true, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_DOCK_SWIPE_NAVIGATES}. */
    public boolean isTrmxDockSwipeNavigates() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DOCK_SWIPE_NAVIGATES,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_DOCK_SWIPE_NAVIGATES);
    }

    /**
     * See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_DOCK_SWIPE_DIRECTION}: whether a swipe on
     * the Dock moves the screen with the finger. Anything but Point the way reads as following.
     */
    public boolean isTrmxDockSwipeFollows() {
        String stored = SharedPreferenceUtils.getString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DOCK_SWIPE_DIRECTION, null, true);
        return !TermuxPreferenceConstants.TERMUX_APP.TRMX_DOCK_SWIPE_DIRECTIONAL.equals(stored);
    }

    /** Writes {@link #isTrmxBarReadingOn}. */
    public void setTrmxBarReadingOn(@NonNull String key, boolean on) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, key, on, false);
    }

    /** Writes {@link #getTrmxBarReadingDetail}. */
    public void setTrmxBarReadingDetail(@NonNull String detail) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_READING_DETAIL, detail, false);
    }

    /**
     * The one Margin in dp (#499): the gap between windows and the control bar's air at the
     * screen's edges. Kept under the windows' Gap key, so an install keeps its Gap. See
     * {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_WINDOWS_GAP}.
     */
    public int getTrmxMarginDp() {
        int v = SharedPreferenceUtils.getInt(mSharedPreferences, TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_GAP,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_GAP);
        return Math.max(TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_WINDOWS_GAP, Math.min(TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_WINDOWS_GAP, v));
    }

    /** Writes the one Margin, clamped ({@link #getTrmxMarginDp}). */
    public void setTrmxMarginDp(int v) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_GAP,
            Math.max(TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_WINDOWS_GAP, Math.min(TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_WINDOWS_GAP, v)), false);
    }

    /** The gap between windows in dp, clamped ({@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_WINDOWS_TILE_GAP}). */
    public int getTrmxWindowsTileGapDp() {
        int v = SharedPreferenceUtils.getInt(mSharedPreferences, TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_TILE_GAP,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_TILE_GAP);
        return Math.max(TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_WINDOWS_TILE_GAP, Math.min(TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_WINDOWS_TILE_GAP, v));
    }

    public void setTrmxWindowsTileGapDp(int v) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_TILE_GAP,
            Math.max(TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_WINDOWS_TILE_GAP, Math.min(TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_WINDOWS_TILE_GAP, v)), false);
    }

    /**
     * The windows' own corner radius in dp, clamped, or {@link
     * TermuxPreferenceConstants.TERMUX_APP#TRMX_WINDOWS_CORNERS_FOLLOW_GLOBAL} while they follow
     * Global's Corners ({@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_WINDOWS_CORNERS}).
     */
    public int getTrmxWindowsCornersDp() {
        int v = SharedPreferenceUtils.getInt(mSharedPreferences, TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_CORNERS,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_CORNERS);
        return windowsCornersOf(v);
    }

    /** Stores the windows' own corners; a negative value follows Global's Corners again. */
    public void setTrmxWindowsCornersDp(int v) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_CORNERS,
            windowsCornersOf(v), false);
    }

    private static int windowsCornersOf(int v) {
        if (v < 0) return TermuxPreferenceConstants.TERMUX_APP.TRMX_WINDOWS_CORNERS_FOLLOW_GLOBAL;
        return Math.max(TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_WINDOWS_CORNERS, Math.min(TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_WINDOWS_CORNERS, v));
    }

    /** Whether the titlebar sits at the windows' bottom edge ({@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_WINDOWS_TITLE_BAR}). */
    public boolean isTrmxWindowsTitleBarAtBottom() {
        return TermuxPreferenceConstants.TERMUX_APP.TRMX_WINDOWS_TITLE_BAR_BOTTOM.equals(
            SharedPreferenceUtils.getString(mSharedPreferences, TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_TITLE_BAR,
                TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_TITLE_BAR, true));
    }

    /** Whether the panes wear no title bar at all ({@link TermuxPreferenceConstants.TERMUX_APP#TRMX_WINDOWS_TITLE_BAR_OFF}). */
    public boolean isTrmxWindowsTitleBarOff() {
        return TermuxPreferenceConstants.TERMUX_APP.TRMX_WINDOWS_TITLE_BAR_OFF.equals(
            SharedPreferenceUtils.getString(mSharedPreferences, TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_TITLE_BAR,
                TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_TITLE_BAR, true));
    }

    /** Writes the titlebar's side: {@code bottom} or {@code off}, else {@code top}. */
    public void setTrmxWindowsTitleBar(@NonNull String side) {
        String value = TermuxPreferenceConstants.TERMUX_APP.TRMX_WINDOWS_TITLE_BAR_BOTTOM.equals(side)
            || TermuxPreferenceConstants.TERMUX_APP.TRMX_WINDOWS_TITLE_BAR_OFF.equals(side)
            ? side : TermuxPreferenceConstants.TERMUX_APP.TRMX_WINDOWS_TITLE_BAR_TOP;
        SharedPreferenceUtils.setString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_TITLE_BAR, value, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_WINDOWS_FRAME_SINGLE_PANE}. */
    public boolean isTrmxWindowsFrameSinglePane() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_FRAME_SINGLE_PANE,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_FRAME_SINGLE_PANE);
    }

    public void setTrmxWindowsFrameSinglePane(boolean on) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_FRAME_SINGLE_PANE, on, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_WINDOWS_FRAME_SINGLE_DISPLAY}. */
    public boolean isTrmxWindowsFrameSingleDisplay() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_FRAME_SINGLE_DISPLAY,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_FRAME_SINGLE_DISPLAY);
    }

    public void setTrmxWindowsFrameSingleDisplay(boolean on) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_FRAME_SINGLE_DISPLAY, on, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_WINDOWS_UNFOCUSED_DIM}. */
    public int getTrmxWindowsUnfocusedDim() {
        int v = SharedPreferenceUtils.getInt(mSharedPreferences, TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_UNFOCUSED_DIM,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_UNFOCUSED_DIM);
        return Math.max(TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_WINDOWS_UNFOCUSED_DIM, Math.min(TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_WINDOWS_UNFOCUSED_DIM, v));
    }

    public void setTrmxWindowsUnfocusedDim(int v) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_UNFOCUSED_DIM,
            Math.max(TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_WINDOWS_UNFOCUSED_DIM, Math.min(TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_WINDOWS_UNFOCUSED_DIM, v)), false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_LINUX_OPACITY}. */
    public int getTrmxLinuxOpacity() {
        int v = SharedPreferenceUtils.getInt(mSharedPreferences, TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_LINUX_OPACITY,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_LINUX_OPACITY);
        return Math.max(TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_LINUX_OPACITY, Math.min(TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_LINUX_OPACITY, v));
    }

    public void setTrmxLinuxOpacity(int v) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_LINUX_OPACITY,
            Math.max(TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_LINUX_OPACITY, Math.min(TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_LINUX_OPACITY, v)), false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_WINDOWS_FOLD_TABS}. */
    public boolean isTrmxWindowsFoldTabs() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_TRMX_WINDOWS_FOLD_TABS,
            TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_FOLD_TABS);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_WINDOWS_FOLD_TABS}. */
    public void setTrmxWindowsFoldTabs(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_TRMX_WINDOWS_FOLD_TABS, value, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_WINDOWS_RIM}. */
    public boolean isTrmxWindowsRimShown() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_RIM,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_RIM);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_WINDOWS_RIM_COLOUR}. */
    @NonNull
    public String getTrmxWindowsRimColour() {
        String v = SharedPreferenceUtils.getString(mSharedPreferences, TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_RIM_COLOUR,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_RIM_COLOUR, true);
        return v == null ? TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_RIM_COLOUR : v;
    }

    /** Writes the focused window's rim colour name ({@link #getTrmxWindowsRimColour}). */
    public void setTrmxWindowsRimColour(@NonNull String name) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_RIM_COLOUR, name, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_AI_PAGE}. */
    public boolean isTrmxAiPageEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_AI_PAGE,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_AI_PAGE);
    }

    /** Writes the AI page switch ({@link #isTrmxAiPageEnabled}). */
    public void setTrmxAiPageEnabled(boolean on) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_AI_PAGE, on, false);
    }

    /** Whether the AI page's one-time tip was shown ({@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_AI_PAGE_NUDGED}). */
    public boolean isTrmxAiPageNudged() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_AI_PAGE_NUDGED, false);
    }

    public void setTrmxAiPageNudged() {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_AI_PAGE_NUDGED, true, false);
    }

    /** Writes the control bar's Drawer item ({@link #isTrmxDrawerToolShown}). */
    public void setTrmxDrawerToolShown(boolean on) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DRAWER_TOOL, on, false);
    }

    /** Writes the extra-keys row's switch under Trmx ({@link #isTrmxExtraKeysRowShown}). */
    public void setTrmxExtraKeysRowShown(boolean on) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_EXTRA_KEYS, on, false);
    }

    /** Writes the focused window's rim switch ({@link #isTrmxWindowsRimShown}). */
    public void setTrmxWindowsRimShown(boolean on) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_WINDOWS_RIM, on, false);
    }

    /**
     * The stored status place ({@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_BAR_STATUS_PLACE}),
     * or null when this install never chose one (it then follows {@link #isTrmxBarReadingShown}).
     */
    @Nullable
    public String getTrmxBarStatusPlaceStored() {
        if (mSharedPreferences == null
            || !mSharedPreferences.contains(TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_STATUS_PLACE))
            return null;
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_STATUS_PLACE,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_STATUS_PLACE, false);
    }

    /**
     * Where status stands: the stored place, anything unknown read as the dock. An install that
     * never chose one keeps what its Reading switch said ({@link #isTrmxBarReadingShown}: off is
     * hidden, on the top), and that place is written down on this first read, so the settings
     * registry ({@code launcherctl config get bar.status_place}) reads the place the screen shows.
     */
    @NonNull
    public String getTrmxBarStatusPlace() {
        String stored = getTrmxBarStatusPlaceStored();
        if (stored != null) {
            String place = stored.trim().toLowerCase(java.util.Locale.ROOT);
            return TermuxPreferenceConstants.TERMUX_APP.TRMX_BAR_STATUS_TOP.equals(place)
                || TermuxPreferenceConstants.TERMUX_APP.TRMX_BAR_STATUS_HIDDEN.equals(place)
                ? place : TermuxPreferenceConstants.TERMUX_APP.TRMX_BAR_STATUS_DOCK;
        }
        String place = isTrmxBarReadingShown() ? TermuxPreferenceConstants.TERMUX_APP.TRMX_BAR_STATUS_TOP
            : TermuxPreferenceConstants.TERMUX_APP.TRMX_BAR_STATUS_HIDDEN;
        if (mSharedPreferences != null) {
            mSharedPreferences.edit()
                .putString(TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_STATUS_PLACE, place).apply();
        }
        return place;
    }

    /** The last place status was shown before Hidden, or null when none was kept. */
    @Nullable
    public String getTrmxBarStatusLast() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_STATUS_LAST, null, false);
    }

    /** Writes the status place and the last place shown, together. */
    public void setTrmxBarStatusPlace(@NonNull String place, @NonNull String lastShown) {
        if (mSharedPreferences == null) return;
        mSharedPreferences.edit()
            .putString(TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_STATUS_PLACE, place)
            .putString(TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_STATUS_LAST, lastShown)
            .apply();
    }

    /** Writes the reading slot's switch ({@link #isTrmxBarReadingShown}). */
    public void setTrmxBarReadingShown(boolean on) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_READING, on, false);
    }

    /** The retired A–Z edge, for the one-time migration only ({@link TermuxPreferenceConstants.TERMUX_APP#KEY_TRMX_HOME_AZ_EDGE}). */
    @NonNull
    public String getTrmxHomeAzEdge() {
        String edge = SharedPreferenceUtils.getString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_HOME_AZ_EDGE,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_HOME_AZ_EDGE, true);
        return edge == null ? TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_HOME_AZ_EDGE : edge;
    }

    /** Writes the rail's side ({@link #getTrmxBarRailSide}). */
    public void setTrmxBarRailSide(@NonNull String side) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_RAIL_SIDE, side, false);
    }

    /** The control bar's tools stored under {@code key}, or null when none is stored. */
    @Nullable
    public String getTrmxBarTools(@NonNull String key) {
        return SharedPreferenceUtils.getString(mSharedPreferences, key, null, true);
    }

    /** Stores the control bar's tools under {@code key}; null clears them to the bar's own list. */
    public void setTrmxBarTools(@NonNull String key, @Nullable String tools) {
        SharedPreferenceUtils.setString(mSharedPreferences, key, tools, false);
    }

    /** The first-run hints done or dismissed, as stored; null when none ({@code KEY_TRMX_TIPS_DONE}). */
    @Nullable
    public String getTrmxTipsDone() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_TIPS_DONE, null, true);
    }

    /** Stores the first-run hints done; null or empty brings them all back. */
    public void setTrmxTipsDone(@Nullable String done) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_TIPS_DONE,
            done == null || done.isEmpty() ? null : done, false);
    }

    /** The Dock buttons' cues already shown, as stored; null when none ({@code KEY_TRMX_DOCK_CUES_SHOWN}). */
    @Nullable
    public String getTrmxDockCuesShown() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DOCK_CUES_SHOWN, null, true);
    }

    /** Stores the Dock buttons' cues shown; null brings them all back. */
    public void setTrmxDockCuesShown(@Nullable String shown) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DOCK_CUES_SHOWN, shown, false);
    }

    /** Remembers the reading the slot shows ({@link #getTrmxBarReadingKind}). */
    public void setTrmxBarReadingKind(@NonNull String kind) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_BAR_READING_KIND, kind, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_LAZY_MODE}. */
    public boolean isLazyModeEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_LAZY_MODE,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_LAZY_MODE);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_LAZY_MODE}. */
    public void setLazyModeEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_LAZY_MODE, value, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_LOW_MEMORY_PRESET}. */
    public boolean isLowMemoryPresetEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_LOW_MEMORY_PRESET,
            TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_LOW_MEMORY_PRESET);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_LOW_MEMORY_PRESET}. */
    public void setLowMemoryPresetEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_LOW_MEMORY_PRESET, value, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_LOW_MEMORY_PRESET_SNAPSHOT}; empty when none. */
    @NonNull
    public String getLowMemoryPresetSnapshot() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_LOW_MEMORY_PRESET_SNAPSHOT, "", true);
    }

    public void setLowMemoryPresetSnapshot(@Nullable String snapshot) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TermuxPreferenceConstants.TERMUX_APP.KEY_LOW_MEMORY_PRESET_SNAPSHOT,
            snapshot == null ? "" : snapshot, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_FANCIER_GLASS}. The switch alone; whether it takes effect is the chrome's call. */
    public boolean isFancierGlassEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_FANCIER_GLASS, TERMUX_APP.DEFAULT_VALUE_FANCIER_GLASS);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_LIVE_WINDOWS_WHILE_SWIPING}. */
    public boolean isLiveWindowsWhileSwipingEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_LIVE_WINDOWS_WHILE_SWIPING,
            TERMUX_APP.DEFAULT_VALUE_LIVE_WINDOWS_WHILE_SWIPING);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_FANCIER_GLASS}. */
    public void setFancierGlassEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_FANCIER_GLASS, value, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_LIVE_BLUR}. The switch alone; whether it takes effect is the chrome's call. */
    public boolean isLiveBlurEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_LIVE_BLUR, TERMUX_APP.DEFAULT_VALUE_LIVE_BLUR);
    }

    /**
     * The Live blur switch as the user set it; null while they never did, so the app's default
     * stands (under Trmx, on with more than 6 GiB of RAM: {@code LiveBlurPolicy.switchOn}).
     */
    @Nullable
    public Boolean getLiveBlurStored() {
        if (mSharedPreferences == null || !reads().contains(TERMUX_APP.KEY_LIVE_BLUR)) return null;
        return isLiveBlurEnabled();
    }

    /** Forgets the user's Live blur choice: the app's default stands again. */
    public void forgetLiveBlur() {
        if (mSharedPreferences != null) mSharedPreferences.edit().remove(TERMUX_APP.KEY_LIVE_BLUR).apply();
    }

    public void setLiveBlurEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_LIVE_BLUR, value, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_FANCIER_GLASS_BEND}. Clamped, in dp. */
    public int getFancierGlassBendDp() {
        return lookGrid().value(LookGrid.Property.DEPTH, null);
    }

    public void setFancierGlassBendDp(int value) {
        lookGrid().write(LookGrid.Property.DEPTH, null, value);
    }

    /** Shine, 0 to 100, app-wide ({@link GlassMaterial}). */
    public int getGlassShine() {
        return lookGrid().value(LookGrid.Property.SHINE, null);
    }

    public void setGlassShine(int value) {
        lookGrid().write(LookGrid.Property.SHINE, null, value);
    }

    /** Edge width, app-wide: the lens zone's share of a surface's short side, percent. */
    public int getGlassEdgeWidth() {
        return GlassMaterial.clampEdgeWidth(SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_SURFACE_GLASS_EDGE_SHARE, GlassMaterial.EDGE_WIDTH_DEFAULT));
    }

    public void setGlassEdgeWidth(int percent) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_SURFACE_GLASS_EDGE_SHARE,
            GlassMaterial.clampEdgeWidth(percent), false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_WIDGETS_ON_GLASS}. */
    public boolean isWidgetsOnGlassEnabled() {
        LookGrid grid = lookGrid();
        return !(grid.has(LookGrid.Property.OPACITY, LookGrid.Element.WIDGETS)
            && grid.has(LookGrid.Property.FROST, LookGrid.Element.WIDGETS)
            && grid.value(LookGrid.Property.OPACITY, LookGrid.Element.WIDGETS) == 100
            && grid.value(LookGrid.Property.FROST, LookGrid.Element.WIDGETS)
                == FrostStops.SOLID);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_WIDGETS_ON_GLASS}. */
    public void setWidgetsOnGlassEnabled(boolean value) {
        LookGrid grid = lookGrid();
        if (value) {
            grid.clear(LookGrid.Property.OPACITY, LookGrid.Element.WIDGETS);
            grid.clear(LookGrid.Property.FROST, LookGrid.Element.WIDGETS);
        } else {
            grid.write(LookGrid.Property.OPACITY, LookGrid.Element.WIDGETS, 100);
            grid.write(LookGrid.Property.FROST, LookGrid.Element.WIDGETS,
                FrostStops.SOLID);
        }
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_SHOW_KEY_HINTS}. */
    public boolean isShowKeyHintsEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_SHOW_KEY_HINTS, TERMUX_APP.DEFAULT_SHOW_KEY_HINTS);
    }

    public void setShowKeyHintsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_SHOW_KEY_HINTS, value, false);
    }

    public boolean isDwindleDefaultLayoutEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_DWINDLE_DEFAULT_LAYOUT, TERMUX_APP.DEFAULT_DWINDLE_DEFAULT_LAYOUT);
    }

    public void setDwindleDefaultLayoutEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_DWINDLE_DEFAULT_LAYOUT, value, false);
    }

    public boolean isFocusedPaneGrowsEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_FOCUSED_PANE_GROWS, TERMUX_APP.DEFAULT_FOCUSED_PANE_GROWS);
    }

    public void setFocusedPaneGrowsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_FOCUSED_PANE_GROWS, value, false);
    }

    public boolean isAgentPanesEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_AGENT_PANES_ENABLED, TERMUX_APP.DEFAULT_AGENT_PANES_ENABLED);
    }

    public void setAgentPanesEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_AGENT_PANES_ENABLED, value, false);
    }

    public boolean isTerminalBodySwipeEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_BODY_SWIPE, TERMUX_APP.DEFAULT_TERMINAL_BODY_SWIPE);
    }

    public void setTerminalBodySwipeEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_BODY_SWIPE, value, false);
    }

    public boolean isStatusWidgetCpuEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_WIDGET_CPU, TERMUX_APP.DEFAULT_STATUS_WIDGET_CPU);
    }

    public void setStatusWidgetCpuEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_STATUS_WIDGET_CPU, value, false);
    }

    public boolean isStatusWidgetGpuEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_WIDGET_GPU, TERMUX_APP.DEFAULT_STATUS_WIDGET_GPU);
    }

    public void setStatusWidgetGpuEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_STATUS_WIDGET_GPU, value, false);
    }

    public boolean isStatusWidgetFontToggleEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_WIDGET_FONT_TOGGLE, TERMUX_APP.DEFAULT_STATUS_WIDGET_FONT_TOGGLE);
    }

    public void setStatusWidgetFontToggleEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_STATUS_WIDGET_FONT_TOGGLE, value, false);
    }

    /** The status bar row's order as stored ({@link TERMUX_APP#KEY_STATUS_ROW_ORDER}). */
    public String getStatusRowOrder() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_ROW_ORDER, TERMUX_APP.DEFAULT_STATUS_ROW_ORDER, false);
    }

    public void setStatusRowOrder(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_STATUS_ROW_ORDER, value, false);
    }

    /** How the status bar marks the pages, as stored ({@link TERMUX_APP#KEY_PAGE_BAR_LOOK}). */
    public String getPageBarLook() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_PAGE_BAR_LOOK, TERMUX_APP.DEFAULT_PAGE_BAR_LOOK, false);
    }

    public void setPageBarLook(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_PAGE_BAR_LOOK, value, false);
    }

    /** Where the status bar stands, as stored ({@link TERMUX_APP#KEY_STATUS_PLACE}). */
    public String getStatusPlace() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_PLACE, TERMUX_APP.DEFAULT_STATUS_PLACE, false);
    }

    public void setStatusPlace(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_STATUS_PLACE, value, false);
    }

    public boolean isStatusWidgetRamEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_WIDGET_RAM, TERMUX_APP.DEFAULT_STATUS_WIDGET_RAM);
    }

    public void setStatusWidgetRamEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_STATUS_WIDGET_RAM, value, false);
    }

    public boolean isStatusWidgetBatteryEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_WIDGET_BATTERY, TERMUX_APP.DEFAULT_STATUS_WIDGET_BATTERY);
    }

    public void setStatusWidgetBatteryEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_STATUS_WIDGET_BATTERY, value, false);
    }

    public boolean isStatusWidgetMediaEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_WIDGET_MEDIA, TERMUX_APP.DEFAULT_STATUS_WIDGET_MEDIA);
    }

    public void setStatusWidgetMediaEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_STATUS_WIDGET_MEDIA, value, false);
    }

    public boolean isStatusWidgetWeatherEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_WIDGET_WEATHER, TERMUX_APP.DEFAULT_STATUS_WIDGET_WEATHER);
    }

    public void setStatusWidgetWeatherEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_STATUS_WIDGET_WEATHER, value, false);
    }

    public boolean isStatusWidgetWeatherFahrenheit() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_WIDGET_WEATHER_FAHRENHEIT, TERMUX_APP.DEFAULT_STATUS_WIDGET_WEATHER_FAHRENHEIT);
    }

    public void setStatusWidgetWeatherFahrenheit(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_STATUS_WIDGET_WEATHER_FAHRENHEIT, value, false);
    }

    public boolean isStatusWidgetNotificationsEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_WIDGET_NOTIFICATIONS, TERMUX_APP.DEFAULT_STATUS_WIDGET_NOTIFICATIONS);
    }

    public void setStatusWidgetNotificationsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_STATUS_WIDGET_NOTIFICATIONS, value, false);
    }

    public boolean isStatusClockSecondsEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_CLOCK_SECONDS, TERMUX_APP.DEFAULT_STATUS_CLOCK_SECONDS);
    }

    public void setStatusClockSecondsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_STATUS_CLOCK_SECONDS, value, false);
    }

    /** Whether the status bar shows its clock; shown unless the Status bar card turned it off. */
    public boolean isStatusClockShown() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_CLOCK_SHOWN, TERMUX_APP.DEFAULT_STATUS_CLOCK_SHOWN);
    }

    public void setStatusClockShown(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_STATUS_CLOCK_SHOWN, value, false);
    }

    /** Whose box the status row's camera gap follows: auto, custom or off; unknown reads as auto. */
    @NonNull
    public String getStatusBarCutoutMode() {
        return normalizeStatusBarCutoutMode(SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_BAR_CUTOUT_MODE, TERMUX_APP.DEFAULT_STATUS_BAR_CUTOUT_MODE, true));
    }

    public void setStatusBarCutoutMode(@Nullable String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_STATUS_BAR_CUTOUT_MODE,
            normalizeStatusBarCutoutMode(value), false);
    }

    @NonNull
    private static String normalizeStatusBarCutoutMode(@Nullable String value) {
        if (TERMUX_APP.STATUS_BAR_CUTOUT_CUSTOM.equals(value)) return TERMUX_APP.STATUS_BAR_CUTOUT_CUSTOM;
        if (TERMUX_APP.STATUS_BAR_CUTOUT_OFF.equals(value)) return TERMUX_APP.STATUS_BAR_CUTOUT_OFF;
        return TERMUX_APP.STATUS_BAR_CUTOUT_AUTO;
    }

    /** The camera gap's sideways nudge in dp, clamped to its range. */
    public int getStatusBarCutoutOffsetX() {
        return clampStatusBarCutoutOffsetX(SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_BAR_CUTOUT_OFFSET_X, TERMUX_APP.DEFAULT_STATUS_BAR_CUTOUT_OFFSET_X));
    }

    public void setStatusBarCutoutOffsetX(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_STATUS_BAR_CUTOUT_OFFSET_X,
            clampStatusBarCutoutOffsetX(value), false);
    }

    private static int clampStatusBarCutoutOffsetX(int value) {
        return Math.max(TERMUX_APP.MIN_STATUS_BAR_CUTOUT_OFFSET_X,
            Math.min(TERMUX_APP.MAX_STATUS_BAR_CUTOUT_OFFSET_X, value));
    }

    /** The camera gap's downward nudge in dp, clamped to its range. */
    public int getStatusBarCutoutOffsetY() {
        return clampStatusBarCutoutOffsetY(SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_BAR_CUTOUT_OFFSET_Y, TERMUX_APP.DEFAULT_STATUS_BAR_CUTOUT_OFFSET_Y));
    }

    public void setStatusBarCutoutOffsetY(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_STATUS_BAR_CUTOUT_OFFSET_Y,
            clampStatusBarCutoutOffsetY(value), false);
    }

    private static int clampStatusBarCutoutOffsetY(int value) {
        return Math.max(TERMUX_APP.MIN_STATUS_BAR_CUTOUT_OFFSET_Y,
            Math.min(TERMUX_APP.MAX_STATUS_BAR_CUTOUT_OFFSET_Y, value));
    }

    /** The camera gap's size in percent, clamped to its range. */
    public int getStatusBarCutoutScale() {
        return clampStatusBarCutoutScale(SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_BAR_CUTOUT_SCALE, TERMUX_APP.DEFAULT_STATUS_BAR_CUTOUT_SCALE));
    }

    public void setStatusBarCutoutScale(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_STATUS_BAR_CUTOUT_SCALE,
            clampStatusBarCutoutScale(value), false);
    }

    private static int clampStatusBarCutoutScale(int value) {
        return Math.max(TERMUX_APP.MIN_STATUS_BAR_CUTOUT_SCALE,
            Math.min(TERMUX_APP.MAX_STATUS_BAR_CUTOUT_SCALE, value));
    }

    /** The air kept from the camera in dp, clamped to its range. */
    public int getStatusBarCutoutMargin() {
        return clampStatusBarCutoutMargin(SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_BAR_CUTOUT_MARGIN, TERMUX_APP.DEFAULT_STATUS_BAR_CUTOUT_MARGIN));
    }

    public void setStatusBarCutoutMargin(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_STATUS_BAR_CUTOUT_MARGIN,
            clampStatusBarCutoutMargin(value), false);
    }

    private static int clampStatusBarCutoutMargin(int value) {
        return Math.max(TERMUX_APP.MIN_STATUS_BAR_CUTOUT_MARGIN,
            Math.min(TERMUX_APP.MAX_STATUS_BAR_CUTOUT_MARGIN, value));
    }

    /** Whether the first centre and width were already turned into nudges (see the constants). */
    public boolean isStatusBarCutoutMigrated() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_BAR_CUTOUT_MIGRATED, false);
    }

    public void setStatusBarCutoutMigrated(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_BAR_CUTOUT_MIGRATED, value, false);
    }

    /** The first centre in dp as it was stored, or null when it never was. For the migration only. */
    @Nullable
    public Integer getLegacyStatusBarCutoutCenter() {
        return mSharedPreferences != null
            && reads().contains(TERMUX_APP.KEY_STATUS_BAR_CUTOUT_CENTER)
            ? Integer.valueOf(SharedPreferenceUtils.getInt(mSharedPreferences,
                TERMUX_APP.KEY_STATUS_BAR_CUTOUT_CENTER, 0)) : null;
    }

    /** The first width in dp as it was stored, or null when it never was. For the migration only. */
    @Nullable
    public Integer getLegacyStatusBarCutoutWidth() {
        return mSharedPreferences != null
            && reads().contains(TERMUX_APP.KEY_STATUS_BAR_CUTOUT_WIDTH)
            ? Integer.valueOf(SharedPreferenceUtils.getInt(mSharedPreferences,
                TERMUX_APP.KEY_STATUS_BAR_CUTOUT_WIDTH, 32)) : null;
    }

    /** The place the weather is fetched for, trimmed; empty when it follows the device. */
    @NonNull
    public String getStatusWidgetWeatherLocation() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_WIDGET_WEATHER_LOCATION, TERMUX_APP.DEFAULT_STATUS_WIDGET_WEATHER_LOCATION, true);
        return value == null ? "" : value.trim();
    }

    /** The picked place's {latitude, longitude}, or null when none is stored or it is unreadable. */
    @Nullable
    public double[] getStatusWidgetWeatherLocationCoords() {
        return parseCoords(SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_STATUS_WIDGET_WEATHER_LOCATION_COORDS,
            TERMUX_APP.DEFAULT_STATUS_WIDGET_WEATHER_LOCATION_COORDS, true));
    }

    /** Stores a picked place: the label the weather shows and where to fetch it for. */
    public void setStatusWidgetWeatherPlace(@NonNull String label, double latitude, double longitude) {
        // Both keys in one commit: a reader seeing the new label with the old place's coordinates
        // would fetch one place's weather under another's name.
        SharedPreferences.Editor editor = mSharedPreferences.edit();
        editor.putString(TERMUX_APP.KEY_STATUS_WIDGET_WEATHER_LOCATION, label.trim());
        editor.putString(TERMUX_APP.KEY_STATUS_WIDGET_WEATHER_LOCATION_COORDS,
            String.format(java.util.Locale.ROOT, "%.5f,%.5f", latitude, longitude));
        editor.apply();
    }

    /** Back to the device's location. */
    public void clearStatusWidgetWeatherPlace() {
        mSharedPreferences.edit()
            .remove(TERMUX_APP.KEY_STATUS_WIDGET_WEATHER_LOCATION)
            .remove(TERMUX_APP.KEY_STATUS_WIDGET_WEATHER_LOCATION_COORDS)
            .apply();
    }

    /** "29.33,48.07" as {29.33, 48.07}; null for anything that is not two finite numbers. */
    @Nullable
    public static double[] parseCoords(@Nullable String value) {
        if (value == null) return null;
        int comma = value.indexOf(',');
        if (comma < 0) return null;
        try {
            double latitude = Double.parseDouble(value.substring(0, comma).trim());
            double longitude = Double.parseDouble(value.substring(comma + 1).trim());
            if (Double.isNaN(latitude) || Double.isNaN(longitude)
                || Double.isInfinite(latitude) || Double.isInfinite(longitude)) return null;
            return new double[] {latitude, longitude};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public boolean isTerminalCursorTrailEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_CURSOR_TRAIL, TERMUX_APP.DEFAULT_TERMINAL_CURSOR_TRAIL);
    }

    public void setTerminalCursorTrailEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_CURSOR_TRAIL, value, false);
    }

    public String getTerminalCursorTrailStyle() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_CURSOR_TRAIL_STYLE, TERMUX_APP.DEFAULT_TERMINAL_CURSOR_TRAIL_STYLE, true);
    }

    public void setTerminalCursorTrailStyle(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_CURSOR_TRAIL_STYLE, value, false);
    }

    public String getTerminalEngine() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_ENGINE, TERMUX_APP.DEFAULT_TERMINAL_ENGINE, true);
    }

    public void setTerminalEngine(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_ENGINE, value, false);
    }

    public String getTerminalRetroEffect() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_RETRO_EFFECT, TERMUX_APP.DEFAULT_TERMINAL_RETRO_EFFECT, true);
    }

    public void setTerminalRetroEffect(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_RETRO_EFFECT, value, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TERMINAL_RETRO_STRENGTH}. */
    public int getTerminalRetroStrength() {
        return Math.max(0, Math.min(100, SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_RETRO_STRENGTH, TERMUX_APP.DEFAULT_VALUE_TERMINAL_RETRO_STRENGTH)));
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TERMINAL_RETRO_STRENGTH}. */
    public void setTerminalRetroStrength(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_RETRO_STRENGTH,
            Math.max(0, Math.min(100, value)), false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TERMINAL_RETRO_CURVE}. */
    public int getTerminalRetroCurve() {
        return Math.max(0, Math.min(100, SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_RETRO_CURVE, TERMUX_APP.DEFAULT_VALUE_TERMINAL_RETRO_CURVE)));
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TERMINAL_RETRO_CURVE}. */
    public void setTerminalRetroCurve(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_RETRO_CURVE,
            Math.max(0, Math.min(100, value)), false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TERMINAL_SCREEN_EVENTS}. */
    public boolean isTerminalScreenEventsEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_SCREEN_EVENTS, TERMUX_APP.DEFAULT_VALUE_TERMINAL_SCREEN_EVENTS);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TERMINAL_SCREEN_EVENTS}. */
    public void setTerminalScreenEventsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_SCREEN_EVENTS, value, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TERMINAL_RETRO_COMPOSITE}. */
    public boolean isTerminalRetroCompositeEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_RETRO_COMPOSITE, TERMUX_APP.DEFAULT_VALUE_TERMINAL_RETRO_COMPOSITE);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_TERMINAL_RETRO_COMPOSITE}. */
    public void setTerminalRetroCompositeEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_RETRO_COMPOSITE, value, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_IDLE_ANIMATIONS}. */
    public boolean isIdleAnimationsEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_IDLE_ANIMATIONS, TERMUX_APP.DEFAULT_VALUE_IDLE_ANIMATIONS);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_IDLE_ANIMATIONS}. */
    public void setIdleAnimationsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_IDLE_ANIMATIONS, value, false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_IDLE_TEAR_RATE}. */
    public String getIdleTearRate() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_IDLE_TEAR_RATE, TERMUX_APP.DEFAULT_VALUE_IDLE_TEAR_RATE, true);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_IDLE_TEAR_RATE}. */
    public void setIdleTearRate(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_IDLE_TEAR_RATE, value, false);
    }

    public boolean isOsc52ClipboardReadEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_OSC52_CLIPBOARD_READ_ENABLED, TERMUX_APP.DEFAULT_TERMINAL_OSC52_CLIPBOARD_READ_ENABLED);
    }

    public void setOsc52ClipboardReadEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_OSC52_CLIPBOARD_READ_ENABLED, value, false);
    }

    /** The program names always allowed to read the clipboard; a fresh set. */
    @NonNull
    public java.util.Set<String> getClipboardReadAlways() {
        java.util.Set<String> stored = SharedPreferenceUtils.getStringSet(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_CLIPBOARD_READ_ALWAYS, null);
        return stored == null ? new java.util.HashSet<>() : new java.util.HashSet<>(stored);
    }

    public void addClipboardReadAlways(@NonNull String programName) {
        java.util.Set<String> names = getClipboardReadAlways();
        if (names.add(programName))
            SharedPreferenceUtils.setStringSet(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_CLIPBOARD_READ_ALWAYS, names, false);
    }

    public void clearClipboardReadAlways() {
        SharedPreferenceUtils.setStringSet(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_CLIPBOARD_READ_ALWAYS,
            new java.util.HashSet<>(), false);
    }

    public boolean isClipboardCleanupEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_CLIPBOARD_CLEANUP, TERMUX_APP.DEFAULT_TERMINAL_CLIPBOARD_CLEANUP);
    }

    public void setClipboardCleanupEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_CLIPBOARD_CLEANUP, value, false);
    }

    public boolean isAppLauncherDisplayAppNamesEnabled() {
        // App names are always shown; no longer user-configurable.
        return true;
    }

    public void setAppLauncherDisplayAppNamesEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_DISPLAY_APP_NAMES, value, false);
    }

    public boolean isAppLauncherBwIconsEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_BW_ICONS, TERMUX_APP.DEFAULT_APP_LAUNCHER_BW_ICONS);
    }

    public void setAppLauncherBwIconsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_BW_ICONS, value, false);
    }

    public String getAppLauncherIconPackPackage() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_ICON_PACK_PACKAGE,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_ICON_PACK_PACKAGE, true);
    }

    public void setAppLauncherIconPackPackage(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_ICON_PACK_PACKAGE, value == null ? "" : value, true);
    }

    public String getAppLauncherPinnedIconPackPackage() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ICON_PACK_PACKAGE,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_PINNED_ICON_PACK_PACKAGE, true);
    }

    public void setAppLauncherPinnedIconPackPackage(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ICON_PACK_PACKAGE, value == null ? "" : value, true);
    }

    public boolean isAppLauncherIconPackPinnedOnly() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_ICON_PACK_PINNED_ONLY,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_ICON_PACK_PINNED_ONLY);
    }

    public void setAppLauncherIconPackPinnedOnly(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_ICON_PACK_PINNED_ONLY, value, false);
    }

    public String getAppLauncherPinnedItemsV2() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ITEMS_V2,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_PINNED_ITEMS_V2, true);
    }

    public void setAppLauncherPinnedItemsV2(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ITEMS_V2, value, true);
    }

    public int getAppLauncherPinnedItemsSchemaVersion() {
        return SharedPreferenceUtils.getInt(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ITEMS_SCHEMA_VERSION,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_PINNED_ITEMS_SCHEMA_VERSION);
    }

    public void setAppLauncherPinnedItemsSchemaVersion(int version) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ITEMS_SCHEMA_VERSION, version, true);
    }

    /** Commits the normalized launcher payload and its schema marker as one durable transaction. */
    public boolean commitAppLauncherPinnedItems(String value, int version) {
        return mSharedPreferences.edit()
            .putString(TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ITEMS_V2, value)
            .putInt(TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ITEMS_SCHEMA_VERSION, version)
            .commit();
    }

    public boolean isAppLauncherAppsRowEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_APPS_ROW_ENABLED,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_APPS_ROW_ENABLED);
    }

    public void setAppLauncherAppsRowEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_APPS_ROW_ENABLED, value, false);
    }

    public boolean isAppLauncherExtraKeysRowEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_EXTRA_KEYS_ROW_ENABLED,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_EXTRA_KEYS_ROW_ENABLED);
    }

    public void setAppLauncherExtraKeysRowEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_EXTRA_KEYS_ROW_ENABLED, value, false);
    }

    /** Columns across a widget page, clamped to the range the grid can lay out. */
    public int getAppLauncherWidgetGridColumns() {
        int value = SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_WIDGET_GRID_COLUMNS,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_WIDGET_GRID_COLUMNS);
        return Math.max(TERMUX_APP.MIN_APP_LAUNCHER_WIDGET_GRID_COLUMNS,
            Math.min(TERMUX_APP.MAX_APP_LAUNCHER_WIDGET_GRID_COLUMNS, value));
    }

    public void setAppLauncherWidgetGridColumns(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_WIDGET_GRID_COLUMNS,
            Math.max(TERMUX_APP.MIN_APP_LAUNCHER_WIDGET_GRID_COLUMNS,
                Math.min(TERMUX_APP.MAX_APP_LAUNCHER_WIDGET_GRID_COLUMNS, value)), false);
    }

    /** Rows down a widget page, clamped to the range the grid can lay out. */
    public int getAppLauncherWidgetGridRows() {
        int value = SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_WIDGET_GRID_ROWS,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_WIDGET_GRID_ROWS);
        return Math.max(TERMUX_APP.MIN_APP_LAUNCHER_WIDGET_GRID_ROWS,
            Math.min(TERMUX_APP.MAX_APP_LAUNCHER_WIDGET_GRID_ROWS, value));
    }

    public void setAppLauncherWidgetGridRows(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_WIDGET_GRID_ROWS,
            Math.max(TERMUX_APP.MIN_APP_LAUNCHER_WIDGET_GRID_ROWS,
                Math.min(TERMUX_APP.MAX_APP_LAUNCHER_WIDGET_GRID_ROWS, value)), false);
    }

    public boolean isAppLauncherWidgetPaneEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_WIDGET_PANE_ENABLED,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_WIDGET_PANE_ENABLED);
    }

    public void setAppLauncherWidgetPaneEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_WIDGET_PANE_ENABLED, value, false);
    }

    /**
     * The Numerals choice of the launcher's own widgets: "sans" or "mono". A value stored by the
     * retired Tonal/Pane direction reads as the matching choice.
     */
    public String getAppLauncherBuiltinWidgetStyle() {
        return normaliseBuiltinWidgetNumerals(SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_BUILTIN_WIDGET_STYLE,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_BUILTIN_WIDGET_STYLE, true));
    }

    /** "mono" and the retired "pane" are "mono"; everything else, the retired "tonal" included, is "sans". */
    @NonNull
    public static String normaliseBuiltinWidgetNumerals(@Nullable String stored) {
        return "mono".equals(stored) || "pane".equals(stored) ? "mono" : "sans";
    }

    public void setAppLauncherBuiltinWidgetStyle(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_BUILTIN_WIDGET_STYLE, value, false);
    }

    @NonNull
    public String getX11DisplayCommand() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_X11_DISPLAY_COMMAND, TERMUX_APP.DEFAULT_X11_DISPLAY_COMMAND, true);
        return value == null || value.trim().isEmpty()
            ? TERMUX_APP.DEFAULT_X11_DISPLAY_COMMAND : value.trim();
    }

    public void setX11DisplayCommand(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_X11_DISPLAY_COMMAND, value, false);
    }

    public boolean isX11DisplayAutostartEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_X11_DISPLAY_AUTOSTART, TERMUX_APP.DEFAULT_X11_DISPLAY_AUTOSTART);
    }

    public void setX11DisplayAutostartEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_X11_DISPLAY_AUTOSTART, value, false);
    }

    public boolean isX11SetDisplayEnvEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_X11_SET_DISPLAY_ENV, TERMUX_APP.DEFAULT_X11_SET_DISPLAY_ENV);
    }

    public void setX11SetDisplayEnvEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_X11_SET_DISPLAY_ENV, value, false);
    }

    /** 0 means "leave it to the server". */
    public int getX11DisplayDpi() {
        return Math.max(0, SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_X11_DISPLAY_DPI, TERMUX_APP.DEFAULT_X11_DISPLAY_DPI));
    }

    public void setX11DisplayDpi(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences,
            TERMUX_APP.KEY_X11_DISPLAY_DPI, Math.max(0, value), false);
    }

    public boolean isX11LegacyDrawingEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_X11_LEGACY_DRAWING, TERMUX_APP.DEFAULT_X11_LEGACY_DRAWING);
    }

    public void setX11LegacyDrawingEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_X11_LEGACY_DRAWING, value, false);
    }

    public boolean isX11ForceBgraEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_X11_FORCE_BGRA, TERMUX_APP.DEFAULT_X11_FORCE_BGRA);
    }

    public void setX11ForceBgraEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_X11_FORCE_BGRA, value, false);
    }

    /** Whether a tap on a text field inside the display raises the keyboard. */
    public boolean isX11KeyboardFollowsTextEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_X11_KEYBOARD_FOLLOWS_TEXT, TERMUX_APP.DEFAULT_X11_KEYBOARD_FOLLOWS_TEXT);
    }

    public void setX11KeyboardFollowsTextEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_X11_KEYBOARD_FOLLOWS_TEXT, value, false);
    }

    /** Whether the Display place types with the phone's own keyboard instead of the launcher's. */
    public boolean isX11AndroidKeyboardEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_X11_ANDROID_KEYBOARD, TERMUX_APP.DEFAULT_X11_ANDROID_KEYBOARD);
    }

    public void setX11AndroidKeyboardEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_X11_ANDROID_KEYBOARD, value, false);
    }

    public boolean isX11DrawerAppsEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_X11_DRAWER_APPS, TERMUX_APP.DEFAULT_X11_DRAWER_APPS);
    }

    public void setX11DrawerAppsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_X11_DRAWER_APPS, value, false);
    }

    public boolean isLauncherSoundEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_LAUNCHER_SOUND, TERMUX_APP.DEFAULT_LAUNCHER_SOUND);
    }

    public void setLauncherSoundEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_LAUNCHER_SOUND, value, false);
    }

    public boolean isLauncherMediaControlsEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_LAUNCHER_MEDIA_CONTROLS, TERMUX_APP.DEFAULT_LAUNCHER_MEDIA_CONTROLS);
    }

    public void setLauncherMediaControlsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_LAUNCHER_MEDIA_CONTROLS, value, false);
    }

    /** Trimmed; empty means no window manager. */
    @NonNull
    public String getX11WindowManager() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_X11_WINDOW_MANAGER, TERMUX_APP.DEFAULT_X11_WINDOW_MANAGER, false);
        return value == null ? "" : value.trim();
    }

    public void setX11WindowManager(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_X11_WINDOW_MANAGER, value == null ? "" : value.trim(), false);
    }

    /** What the display starts with; see {@code TERMUX_APP.KEY_X11_START_WITH}. Trimmed. */
    @NonNull
    public String getX11StartWith() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_X11_START_WITH, TERMUX_APP.DEFAULT_X11_START_WITH, false);
        return value == null ? "" : value.trim();
    }

    public void setX11StartWith(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_X11_START_WITH, value == null ? "" : value.trim(), false);
    }

    /** Which display Linux apps open under; see {@code TERMUX_APP.KEY_LINUX_DISPLAY_BACKEND}. Trimmed. */
    @NonNull
    public String getLinuxDisplayBackend() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_LINUX_DISPLAY_BACKEND, TERMUX_APP.DEFAULT_LINUX_DISPLAY_BACKEND, false);
        return value == null ? TERMUX_APP.DEFAULT_LINUX_DISPLAY_BACKEND : value.trim();
    }

    public void setLinuxDisplayBackend(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_LINUX_DISPLAY_BACKEND,
            value == null ? TERMUX_APP.DEFAULT_LINUX_DISPLAY_BACKEND : value.trim(), false);
    }

    /** The command the display starts with when the choice is {@code command}. Trimmed. */
    @NonNull
    public String getX11StartWithCommand() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_X11_START_WITH_COMMAND, TERMUX_APP.DEFAULT_X11_START_WITH_COMMAND, false);
        return value == null ? "" : value.trim();
    }

    public void setX11StartWithCommand(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_X11_START_WITH_COMMAND, value == null ? "" : value.trim(), false);
    }

    public boolean areX11DefaultsApplied() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_X11_DEFAULTS_APPLIED, false);
    }

    public void setX11DefaultsApplied(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_X11_DEFAULTS_APPLIED, value, false);
    }

    /**
     * Start in as stored: {@code home} (the default), {@code workspace} or {@code display};
     * anything else is Home. Display holds only while the display starts with the launcher, which
     * the app's {@code StartInPolicy} resolves.
     */
    @NonNull
    public String getLauncherStartIn() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_LAUNCHER_START_IN, TERMUX_APP.DEFAULT_LAUNCHER_START_IN, true);
        return normalizeLauncherStartIn(value);
    }

    public void setLauncherStartIn(@Nullable String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_LAUNCHER_START_IN,
            normalizeLauncherStartIn(value), false);
    }

    /** Use as, {@code home}, {@code terminal_home} or {@code terminal}; anything else (or nothing stored) is Home. */
    @NonNull
    public String getUseAs() {
        return normalizeUseAs(SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_USE_AS, TERMUX_APP.DEFAULT_USE_AS, true));
    }

    public void setUseAs(@Nullable String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_USE_AS, normalizeUseAs(value), false);
    }

    @NonNull
    private static String normalizeUseAs(@Nullable String value) {
        if (TERMUX_APP.USE_AS_TERMINAL.equals(value)) return TERMUX_APP.USE_AS_TERMINAL;
        if (TERMUX_APP.USE_AS_TERMINAL_HOME.equals(value)) return TERMUX_APP.USE_AS_TERMINAL_HOME;
        return TERMUX_APP.USE_AS_HOME;
    }

    @NonNull
    private static String normalizeLauncherStartIn(@Nullable String value) {
        if (TERMUX_APP.LAUNCHER_START_IN_TERMINAL.equals(value))
            return TERMUX_APP.LAUNCHER_START_IN_TERMINAL;
        if (TERMUX_APP.LAUNCHER_START_IN_DISPLAY.equals(value))
            return TERMUX_APP.LAUNCHER_START_IN_DISPLAY;
        return TERMUX_APP.LAUNCHER_START_IN_HOME;
    }

    /** The palette gesture on Home: {@code swipe_up} (the default) or {@code off}. */
    @NonNull
    public String getHomePaletteGesture() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_HOME_PALETTE_GESTURE, TERMUX_APP.DEFAULT_HOME_PALETTE_GESTURE, true);
        return TERMUX_APP.HOME_PALETTE_GESTURE_OFF.equals(value)
            ? TERMUX_APP.HOME_PALETTE_GESTURE_OFF : TERMUX_APP.HOME_PALETTE_GESTURE_SWIPE_UP;
    }

    public void setHomePaletteGesture(@Nullable String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_HOME_PALETTE_GESTURE,
            TERMUX_APP.HOME_PALETTE_GESTURE_OFF.equals(value)
                ? TERMUX_APP.HOME_PALETTE_GESTURE_OFF : TERMUX_APP.HOME_PALETTE_GESTURE_SWIPE_UP,
            false);
    }

    /** Whether the keyboard swipe up on a Home page opens the palette. */
    public boolean isHomePaletteGestureEnabled() {
        return !TERMUX_APP.HOME_PALETTE_GESTURE_OFF.equals(getHomePaletteGesture());
    }

    /** Whether the user has ever set the display's text size; unset reads as the default 0. */
    public boolean hasX11DisplayDpi() {
        return mSharedPreferences != null && reads().contains(TERMUX_APP.KEY_X11_DISPLAY_DPI);
    }

    /** One of termux, arch, ubuntu, debian, fedora; anything else reads as termux. */
    public String getX11RuntimeBadge() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_X11_RUNTIME_BADGE, TERMUX_APP.DEFAULT_X11_RUNTIME_BADGE, false);
        return value == null || value.trim().isEmpty()
            ? TERMUX_APP.DEFAULT_X11_RUNTIME_BADGE : value.trim();
    }

    public void setX11RuntimeBadge(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_X11_RUNTIME_BADGE,
            value == null ? TERMUX_APP.DEFAULT_X11_RUNTIME_BADGE : value.trim(), false);
    }


    public boolean isAppLauncherNotificationDotsEnabled() {
        return isAppLauncherAppsRowEnabled() && SharedPreferenceUtils.getBoolean(
            mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_NOTIFICATION_DOTS,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_NOTIFICATION_DOTS
        );
    }

    public void setAppLauncherNotificationDotsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_NOTIFICATION_DOTS, value, false);
    }

    /**
     * The packages whose notifications go into the history; empty means nothing is recorded.
     * Always a fresh set, never the instance {@link SharedPreferences} owns.
     */
    @NonNull
    public java.util.Set<String> getNotificationHistoryPackages() {
        java.util.Set<String> stored = SharedPreferenceUtils.getStringSet(mSharedPreferences,
            TERMUX_APP.KEY_APP_NOTIFICATION_HISTORY_PACKAGES, null);
        return stored == null ? new java.util.HashSet<>() : new java.util.HashSet<>(stored);
    }

    public void setNotificationHistoryPackages(@Nullable java.util.Set<String> packages) {
        SharedPreferenceUtils.setStringSet(mSharedPreferences,
            TERMUX_APP.KEY_APP_NOTIFICATION_HISTORY_PACKAGES,
            packages == null ? new java.util.HashSet<>() : new java.util.HashSet<>(packages), false);
    }

    public boolean isNotificationHistoryPackageEnabled(@Nullable String pkg) {
        return pkg != null && getNotificationHistoryPackages().contains(pkg);
    }

    public int getNotificationHistoryRetentionDays() {
        return DataUtils.clamp(SharedPreferenceUtils.getInt(mSharedPreferences,
                TERMUX_APP.KEY_APP_NOTIFICATION_HISTORY_RETENTION_DAYS,
                TERMUX_APP.DEFAULT_APP_NOTIFICATION_HISTORY_RETENTION_DAYS),
            TERMUX_APP.MIN_APP_NOTIFICATION_HISTORY_RETENTION_DAYS,
            TERMUX_APP.MAX_APP_NOTIFICATION_HISTORY_RETENTION_DAYS);
    }

    public void setNotificationHistoryRetentionDays(int days) {
        SharedPreferenceUtils.setInt(mSharedPreferences,
            TERMUX_APP.KEY_APP_NOTIFICATION_HISTORY_RETENTION_DAYS,
            DataUtils.clamp(days, TERMUX_APP.MIN_APP_NOTIFICATION_HISTORY_RETENTION_DAYS,
                TERMUX_APP.MAX_APP_NOTIFICATION_HISTORY_RETENTION_DAYS), false);
    }

    public boolean isNotificationHistoryMaskCodesEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_NOTIFICATION_HISTORY_MASK_CODES,
            TERMUX_APP.DEFAULT_APP_NOTIFICATION_HISTORY_MASK_CODES);
    }

    public void setNotificationHistoryMaskCodesEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_NOTIFICATION_HISTORY_MASK_CODES, value, false);
    }

    /**
     * The A-Z index scrolls the apps row, so it is meaningless on its own: with the apps row off
     * it is a strip of letters that scrubs nothing. Coupled the same way the notification dots and
     * most-used page are, so the stored choice survives the apps row being toggled off and back.
     */
    public boolean isAppLauncherAzRowEnabled() {
        return isAppLauncherAppsRowEnabled() && isAppLauncherAzRowChosen();
    }

    /** The stored A-Z choice, ignoring the apps row coupling — for settings and for snapshots. */
    public boolean isAppLauncherAzRowChosen() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_AZ_ROW_ENABLED,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_AZ_ROW_ENABLED);
    }

    public void setAppLauncherAzRowEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_AZ_ROW_ENABLED, value, false);
    }

    public boolean isAppHapticsEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_HAPTICS_ENABLED,
            TERMUX_APP.DEFAULT_APP_HAPTICS_ENABLED);
    }

    public void setAppHapticsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_HAPTICS_ENABLED, value, false);
    }

    public boolean isAppLauncherRowHapticsEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_ROW_HAPTICS,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_ROW_HAPTICS);
    }

    public void setAppLauncherRowHapticsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_ROW_HAPTICS, value, false);
    }

    public boolean isAppLauncherAzDoubleTapLockEnabled() {
        return TERMUX_APP.APP_LAUNCHER_AZ_LOCK_METHOD_SHIZUKU.equals(getAppLauncherAzLockMethod());
    }

    public void setAppLauncherAzDoubleTapLockEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_AZ_DOUBLE_TAP_LOCK, value, false);
        setAppLauncherAzLockMethod(value
            ? TERMUX_APP.APP_LAUNCHER_AZ_LOCK_METHOD_SHIZUKU
            : TERMUX_APP.APP_LAUNCHER_AZ_LOCK_METHOD_OFF);
    }

    public String getAppLauncherAzLockMethod() {
        migrateAppLauncherAzLockMethodIfNeeded();
        String value = SharedPreferenceUtils.getString(
            mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_AZ_LOCK_METHOD,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_AZ_LOCK_METHOD,
            true
        );
        return normalizeAppLauncherAzLockMethod(value);
    }

    public void setAppLauncherAzLockMethod(String value) {
        SharedPreferenceUtils.setString(
            mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_AZ_LOCK_METHOD,
            normalizeAppLauncherAzLockMethod(value),
            false
        );
    }

    private void migrateAppLauncherAzLockMethodIfNeeded() {
        if (mSharedPreferences == null || reads().contains(TERMUX_APP.KEY_APP_LAUNCHER_AZ_LOCK_METHOD)) {
            return;
        }
        boolean legacyEnabled = SharedPreferenceUtils.getBoolean(
            mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_AZ_DOUBLE_TAP_LOCK,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_AZ_DOUBLE_TAP_LOCK
        );
        SharedPreferenceUtils.setString(
            mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_AZ_LOCK_METHOD,
            legacyEnabled
                ? TERMUX_APP.APP_LAUNCHER_AZ_LOCK_METHOD_SHIZUKU
                : TERMUX_APP.APP_LAUNCHER_AZ_LOCK_METHOD_OFF,
            true
        );
    }

    public static String normalizeAppLauncherAzLockMethod(@Nullable String value) {
        if (value == null) {
            return TERMUX_APP.DEFAULT_APP_LAUNCHER_AZ_LOCK_METHOD;
        }
        switch (value.trim().toLowerCase()) {
            case TERMUX_APP.APP_LAUNCHER_AZ_LOCK_METHOD_SHIZUKU:
                return TERMUX_APP.APP_LAUNCHER_AZ_LOCK_METHOD_SHIZUKU;
            case TERMUX_APP.APP_LAUNCHER_AZ_LOCK_METHOD_ROOT:
                return TERMUX_APP.APP_LAUNCHER_AZ_LOCK_METHOD_ROOT;
            case TERMUX_APP.APP_LAUNCHER_AZ_LOCK_METHOD_ACCESSIBILITY:
                return TERMUX_APP.APP_LAUNCHER_AZ_LOCK_METHOD_ACCESSIBILITY;
            case TERMUX_APP.APP_LAUNCHER_AZ_LOCK_METHOD_OFF:
            default:
                return TERMUX_APP.APP_LAUNCHER_AZ_LOCK_METHOD_OFF;
        }
    }

    public static String normalizeAppLauncherDockStyle(@Nullable String value) {
        if (value == null) {
            return TERMUX_APP.DEFAULT_APP_LAUNCHER_DOCK_STYLE;
        }
        // The old values still read, so a value written by a stale caller or restored from an old
        // backup lands on the right Style; they are never written.
        switch (value) {
            case TERMUX_APP.APP_LAUNCHER_DOCK_STYLE_LEGACY_VALARIE_CAPSULE:
            case TERMUX_APP.APP_LAUNCHER_DOCK_STYLE_LEGACY_ROUNDED:
            case TERMUX_APP.APP_LAUNCHER_DOCK_STYLE_FLOATING:
                return TERMUX_APP.APP_LAUNCHER_DOCK_STYLE_FLOATING;
            case TERMUX_APP.APP_LAUNCHER_DOCK_STYLE_LEGACY_DEFAULT:
            case TERMUX_APP.APP_LAUNCHER_DOCK_STYLE_DOCKED:
            default:
                return TERMUX_APP.APP_LAUNCHER_DOCK_STYLE_DOCKED;
        }
    }

    public boolean isAppLauncherAnimationsEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_ANIMATIONS_ENABLED,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_ANIMATIONS_ENABLED);
    }

    public void setAppLauncherAnimationsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_ANIMATIONS_ENABLED, value, false);
    }

    public boolean isAppLauncherAnimationSafeMode() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_ANIMATION_SAFE_MODE,
            TERMUX_APP.DEFAULT_APP_LAUNCHER_ANIMATION_SAFE_MODE);
    }

    public void setAppLauncherAnimationSafeMode(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_APP_LAUNCHER_ANIMATION_SAFE_MODE, value, false);
    }

    public boolean isTerminalMarginAdjustmentEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_MARGIN_ADJUSTMENT, TERMUX_APP.DEFAULT_TERMINAL_MARGIN_ADJUSTMENT);
    }

    public void setTerminalMarginAdjustment(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_MARGIN_ADJUSTMENT, value, false);
    }

    public void migrateTerminalMarginAdjustmentDefaultIfNeeded() {
        if (mSharedPreferences == null)
            return;

        boolean migrationDone = SharedPreferenceUtils.getBoolean(
            mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_MARGIN_ADJUSTMENT_DEFAULT_MIGRATION_DONE,
            TERMUX_APP.DEFAULT_TERMINAL_MARGIN_ADJUSTMENT_DEFAULT_MIGRATION_DONE
        );
        if (migrationDone)
            return;

        boolean hasStoredValue = reads().contains(TERMUX_APP.KEY_TERMINAL_MARGIN_ADJUSTMENT);
        boolean currentEnabled = isTerminalMarginAdjustmentEnabled();
        if (shouldEnableTerminalMarginAdjustmentOnMigration(migrationDone, hasStoredValue, currentEnabled)) {
            SharedPreferenceUtils.setBoolean(
                mSharedPreferences,
                TERMUX_APP.KEY_TERMINAL_MARGIN_ADJUSTMENT,
                true,
                true
            );
        }

        SharedPreferenceUtils.setBoolean(
            mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_MARGIN_ADJUSTMENT_DEFAULT_MIGRATION_DONE,
            true,
            true
        );
    }

    public static String normalizeAppLauncherInputChar(@Nullable String value) {
        if (value == null || value.trim().isEmpty()) {
            return TERMUX_APP.DEFAULT_APP_LAUNCHER_INPUT_CHAR;
        }
        return value;
    }

    public static boolean shouldEnableTerminalMarginAdjustmentOnMigration(boolean migrationDone, boolean hasStoredValue, boolean currentlyEnabled) {
        return !migrationDone && (!hasStoredValue || !currentlyEnabled);
    }

    public boolean isSoftKeyboardEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_SOFT_KEYBOARD_ENABLED, TERMUX_APP.DEFAULT_VALUE_KEY_SOFT_KEYBOARD_ENABLED);
    }

    public void setSoftKeyboardEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_SOFT_KEYBOARD_ENABLED, value, false);
    }

    public boolean isInAppKeyboardEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_IN_APP_KEYBOARD_ENABLED, TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_ENABLED);
    }

    public void setInAppKeyboardEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_IN_APP_KEYBOARD_ENABLED, value, false);
    }

    public boolean isKeyboardTurnedOff() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_KEYBOARD_TURNED_OFF, TERMUX_APP.DEFAULT_KEYBOARD_TURNED_OFF);
    }

    public void setKeyboardTurnedOff(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_KEYBOARD_TURNED_OFF, value, false);
    }

    public String getInAppKeyboardTheme() {
        String value = SharedPreferenceUtils.getString(
            mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_THEME,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_THEME,
            true
        );
        if (isValidInAppKeyboardTheme(value))
            return value;
        return TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_THEME;
    }

    public void setInAppKeyboardTheme(String value) {
        if (!isValidInAppKeyboardTheme(value))
            value = TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_THEME;
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_IN_APP_KEYBOARD_THEME, value, false);
    }

    public String getInAppKeyboardColorScheme() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_COLOR_SCHEME,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_COLOR_SCHEME, true);
        return value == null ? TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_COLOR_SCHEME : value;
    }

    public void setInAppKeyboardColorScheme(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_COLOR_SCHEME,
            value == null ? TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_COLOR_SCHEME : value, false);
    }

    private static boolean isValidInAppKeyboardTheme(String value) {
        if (value == null) return false;
        switch (value) {
            case "system":
            case "light":
            case "dark":
            case "custom":
                return true;
            default:
                return false;
        }
    }

    public boolean isInAppKeyboardHapticsEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_HAPTICS_ENABLED,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_HAPTICS_ENABLED);
    }

    public void setInAppKeyboardHapticsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_HAPTICS_ENABLED, value, false);
    }

    /** Whether the built-in keyboard learns the user's tap offsets and corrects near-miss presses. */
    public boolean isInAppKeyboardTapCorrectionEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_TAP_CORRECTION,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_TAP_CORRECTION);
    }

    public void setInAppKeyboardTapCorrectionEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_TAP_CORRECTION, value, false);
    }

    /** {@code system} or {@code on_device}; anything else stored reads as the default. */
    public String getInAppKeyboardVoiceEngine() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_ENGINE,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_ENGINE, true);
        return TERMUX_APP.IN_APP_KEYBOARD_VOICE_ENGINE_ON_DEVICE.equals(value)
            ? TERMUX_APP.IN_APP_KEYBOARD_VOICE_ENGINE_ON_DEVICE
            : TERMUX_APP.IN_APP_KEYBOARD_VOICE_ENGINE_SYSTEM;
    }

    public void setInAppKeyboardVoiceEngine(String value) {
        String engine = TERMUX_APP.IN_APP_KEYBOARD_VOICE_ENGINE_ON_DEVICE.equals(value)
            ? TERMUX_APP.IN_APP_KEYBOARD_VOICE_ENGINE_ON_DEVICE
            : TERMUX_APP.IN_APP_KEYBOARD_VOICE_ENGINE_SYSTEM;
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_ENGINE, engine, false);
    }

    public boolean isInAppKeyboardVoiceOnDevice() {
        return TERMUX_APP.IN_APP_KEYBOARD_VOICE_ENGINE_ON_DEVICE.equals(getInAppKeyboardVoiceEngine());
    }

    /** Whether the speech engine was ever picked; unpicked, the app goes on-device once a speech model is installed. */
    public boolean isInAppKeyboardVoiceEngineChosen() {
        return reads().contains(TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_ENGINE);
    }

    /** {@code auto} or an ISO 639-1 code, lowercased. */
    public String getInAppKeyboardVoiceLanguage() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_LANGUAGE,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_LANGUAGE, true);
        return value == null ? TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_LANGUAGE
            : value.trim().toLowerCase(java.util.Locale.ROOT);
    }

    public void setInAppKeyboardVoiceLanguage(String value) {
        String language = value == null || value.trim().isEmpty()
            ? TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_LANGUAGE
            : value.trim().toLowerCase(java.util.Locale.ROOT);
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_LANGUAGE, language, false);
    }

    public boolean isInAppKeyboardVoiceSoundsEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_SOUNDS,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_SOUNDS);
    }

    public void setInAppKeyboardVoiceSoundsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_SOUNDS, value, false);
    }

    public boolean isInAppKeyboardVoicePolishEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_POLISH,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_POLISH);
    }

    public void setInAppKeyboardVoicePolishEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_POLISH, value, false);
    }

    /** The installed chat model id "Polish dictation" is pinned to, or {@code ""} for Automatic. */
    public String getInAppKeyboardVoicePolishModelId() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_POLISH_MODEL,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_POLISH_MODEL, true);
        return value == null ? TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_POLISH_MODEL : value;
    }

    public void setInAppKeyboardVoicePolishModelId(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_POLISH_MODEL,
            value == null ? TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_POLISH_MODEL : value, false);
    }

    /** {@code light} or {@code polished}; anything else stored reads as the default, Polished. */
    public String getInAppKeyboardVoicePolishLevel() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_POLISH_LEVEL,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_POLISH_LEVEL, true);
        return TERMUX_APP.IN_APP_KEYBOARD_VOICE_POLISH_LEVEL_LIGHT.equals(value)
            ? TERMUX_APP.IN_APP_KEYBOARD_VOICE_POLISH_LEVEL_LIGHT
            : TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_POLISH_LEVEL;
    }

    public void setInAppKeyboardVoicePolishLevel(String value) {
        String level = TERMUX_APP.IN_APP_KEYBOARD_VOICE_POLISH_LEVEL_LIGHT.equals(value)
            ? TERMUX_APP.IN_APP_KEYBOARD_VOICE_POLISH_LEVEL_LIGHT
            : TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_POLISH_LEVEL;
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_POLISH_LEVEL, level, false);
    }

    /** {@code normal} or {@code high}; anything else stored reads as the default, Normal. */
    public String getInAppKeyboardVoiceMicSensitivity() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_MIC_SENSITIVITY,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_MIC_SENSITIVITY, true);
        return TERMUX_APP.IN_APP_KEYBOARD_VOICE_MIC_SENSITIVITY_HIGH.equals(value)
            ? TERMUX_APP.IN_APP_KEYBOARD_VOICE_MIC_SENSITIVITY_HIGH
            : TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_MIC_SENSITIVITY;
    }

    public void setInAppKeyboardVoiceMicSensitivity(String value) {
        String sensitivity = TERMUX_APP.IN_APP_KEYBOARD_VOICE_MIC_SENSITIVITY_HIGH.equals(value)
            ? TERMUX_APP.IN_APP_KEYBOARD_VOICE_MIC_SENSITIVITY_HIGH
            : TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_MIC_SENSITIVITY;
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_MIC_SENSITIVITY, sensitivity, false);
    }

    /** One of {@link TERMUX_APP#IN_APP_KEYBOARD_VOICE_PAUSE_MS_CHOICES}; anything else stored reads as the default. */
    public int getInAppKeyboardVoicePauseMs() {
        int value = SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_PAUSE_MS,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_PAUSE_MS);
        for (int choice : TERMUX_APP.IN_APP_KEYBOARD_VOICE_PAUSE_MS_CHOICES) {
            if (choice == value) return value;
        }
        return TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_PAUSE_MS;
    }

    public void setInAppKeyboardVoicePauseMs(int value) {
        int pause = TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_PAUSE_MS;
        for (int choice : TERMUX_APP.IN_APP_KEYBOARD_VOICE_PAUSE_MS_CHOICES) {
            if (choice == value) pause = value;
        }
        SharedPreferenceUtils.setInt(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_PAUSE_MS, pause, false);
    }

    /** One of {@link TERMUX_APP#IN_APP_KEYBOARD_VOICE_SILENCE_TIMEOUT_MS_CHOICES}; anything else stored reads as the default. */
    public int getInAppKeyboardVoiceSilenceTimeoutMs() {
        int value = SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_SILENCE_TIMEOUT_MS,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_SILENCE_TIMEOUT_MS);
        for (int choice : TERMUX_APP.IN_APP_KEYBOARD_VOICE_SILENCE_TIMEOUT_MS_CHOICES) {
            if (choice == value) return value;
        }
        return TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_SILENCE_TIMEOUT_MS;
    }

    public void setInAppKeyboardVoiceSilenceTimeoutMs(int value) {
        int timeout = TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_VOICE_SILENCE_TIMEOUT_MS;
        for (int choice : TERMUX_APP.IN_APP_KEYBOARD_VOICE_SILENCE_TIMEOUT_MS_CHOICES) {
            if (choice == value) timeout = value;
        }
        SharedPreferenceUtils.setInt(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_VOICE_SILENCE_TIMEOUT_MS, timeout, false);
    }

    public boolean isInAppKeyboardKeySoundEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_SOUND_ENABLED,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_SOUND_ENABLED);
    }

    public void setInAppKeyboardKeySoundEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_SOUND_ENABLED, value, false);
    }

    /** Whether a pressed key floats above the finger with its other characters around it. */
    public boolean isInAppKeyboardKeyPopupEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_POPUP,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_POPUP);
    }

    public void setInAppKeyboardKeyPopupEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_POPUP, value, false);
    }

    /** Absolute path of the imported label font file, or empty for the default typeface. */
    public String getInAppKeyboardFontPath() {
        String value = SharedPreferenceUtils.getString(
            mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_FONT_PATH,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_FONT_PATH,
            true
        );
        return value == null ? TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_FONT_PATH : value;
    }

    public void setInAppKeyboardFontPath(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_FONT_PATH,
            value == null ? TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_FONT_PATH : value, false);
    }

    /** Extra-key names selectable for merging into the in-app keyboard layout, in catalog order. */
    public static final String[] IN_APP_KEYBOARD_EXTRA_KEY_NAMES = {
        "tab", "esc", "capslock", "compose", "home", "end", "page_up", "page_down",
        "copy", "paste", "cut", "selectAll", "undo", "redo",
        "delete_word", "forward_delete_word", "shareText", "pasteAsPlainText",
        "switch_greekmath", "meta", "alt", "superscript", "subscript",
        "f11_placeholder", "f12_placeholder", "menu", "scroll_lock",
        "€", "ß", "£", "§", "†", "ª", "º",
        "accent_aigu", "accent_grave", "accent_circonflexe", "accent_tilde",
        "accent_cedille", "accent_trema", "accent_ring", "accent_caron",
        "accent_macron", "accent_ogonek", "accent_breve", "accent_dot_above",
        "accent_double_aigu", "accent_slash", "accent_bar",
        // A launcher action offered in the same catalogue: it steps the keyboard between docked,
        // floating and split. The canonical order here is what a selection is written back in, so
        // a name missing from this list would be dropped on save.
        "tool:keyboard.cycle_form"
    };

    /**
     * Comma-joined subset of {@link #IN_APP_KEYBOARD_EXTRA_KEY_NAMES} in canonical order (an
     * empty string means "none enabled"), or the
     * {@link TERMUX_APP#DEFAULT_IN_APP_KEYBOARD_EXTRA_KEYS} sentinel when the user never chose
     * a selection and the built-in defaults apply.
     */
    public String getInAppKeyboardExtraKeys() {
        String value = SharedPreferenceUtils.getString(
            mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_EXTRA_KEYS,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_EXTRA_KEYS,
            true
        );
        return normalizeInAppKeyboardExtraKeys(value);
    }

    /** The id of the search engine web queries go to; the engine table owns the fallback. */
    public String getWebSearchEngine() {
        return SharedPreferenceUtils.getString(
            mSharedPreferences,
            TERMUX_APP.KEY_WEB_SEARCH_ENGINE,
            TERMUX_APP.DEFAULT_WEB_SEARCH_ENGINE,
            true
        );
    }

    public void setWebSearchEngine(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_WEB_SEARCH_ENGINE,
            value == null || value.isEmpty() ? TERMUX_APP.DEFAULT_WEB_SEARCH_ENGINE : value,
            false);
    }

    /** A search URL template with one {@code %s}, used only while the engine is {@code custom}. */
    public String getWebSearchCustomUrl() {
        return SharedPreferenceUtils.getString(
            mSharedPreferences,
            TERMUX_APP.KEY_WEB_SEARCH_CUSTOM_URL,
            TERMUX_APP.DEFAULT_WEB_SEARCH_CUSTOM_URL,
            true
        );
    }

    public void setWebSearchCustomUrl(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_WEB_SEARCH_CUSTOM_URL,
            value == null ? TERMUX_APP.DEFAULT_WEB_SEARCH_CUSTOM_URL : value, false);
    }

    /** Comma-joined layout ids of the hot-swap ring, unvalidated; the keyboard host owns the catalog. */
    public String getInAppKeyboardLayouts() {
        return SharedPreferenceUtils.getString(
            mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_LAYOUTS,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_LAYOUTS,
            true
        );
    }

    public void setInAppKeyboardLayouts(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_LAYOUTS,
            value == null || value.isEmpty()
                ? TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_LAYOUTS : value, false);
    }

    /** The layout the ring is on. Falls back to the first selected layout when it is stale. */
    public String getInAppKeyboardActiveLayout() {
        return SharedPreferenceUtils.getString(
            mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_ACTIVE_LAYOUT,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_ACTIVE_LAYOUT,
            true
        );
    }

    public void setInAppKeyboardActiveLayout(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_ACTIVE_LAYOUT,
            value == null || value.isEmpty()
                ? TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_ACTIVE_LAYOUT : value, false);
    }

    /** The user's own edits to the keyboard's keys, as {@code KeyEdits} stores them; empty for none. */
    public String getInAppKeyboardKeyEdits() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_EDITS, "", true);
    }

    public void setInAppKeyboardKeyEdits(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_EDITS, value == null ? "" : value, false);
    }

    public void setInAppKeyboardExtraKeys(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_EXTRA_KEYS,
            normalizeInAppKeyboardExtraKeys(value), false);
    }

    /**
     * Drops unknown names and rewrites the survivors in canonical catalog order. The
     * never-chose sentinel (and {@code null}) pass through unchanged; an empty string is a
     * valid "none enabled" selection.
     */
    public static String normalizeInAppKeyboardExtraKeys(String value) {
        if (value == null || TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_EXTRA_KEYS.equals(value))
            return TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_EXTRA_KEYS;
        if (value.isEmpty())
            return "";
        java.util.Set<String> selected = new java.util.HashSet<>(
            java.util.Arrays.asList(value.split(",")));
        StringBuilder result = new StringBuilder();
        for (String name : IN_APP_KEYBOARD_EXTRA_KEY_NAMES) {
            if (!selected.contains(name)) continue;
            if (result.length() > 0) result.append(',');
            result.append(name);
        }
        return result.toString();
    }

    public float getInAppKeyboardHeightScale() {
        if (mPlaceSizes != null) return mPlaceSizes.keyboardHeightScale();
        return getSharedInAppKeyboardHeightScale(isLandscapeOrientation());
    }

    /**
     * The keyboard height the launcher kept globally for one orientation, whatever place is on
     * screen. Landscape falls back to portrait's number, which is what it always did.
     */
    public float getSharedInAppKeyboardHeightScale(boolean landscape) {
        float defaultValue = SharedPreferenceUtils.getFloat(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_HEIGHT_SCALE,
            getDefaultInAppKeyboardHeightScale());
        if (Float.isNaN(defaultValue) || Float.isInfinite(defaultValue))
            defaultValue = getDefaultInAppKeyboardHeightScale();
        if (!landscape)
            return clampInAppKeyboardHeightScale(defaultValue);
        float value = SharedPreferenceUtils.getFloat(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_HEIGHT_SCALE_LANDSCAPE,
            defaultValue);
        if (Float.isNaN(value) || Float.isInfinite(value)) return clampInAppKeyboardHeightScale(defaultValue);
        return clampInAppKeyboardHeightScale(value);
    }

    public void setInAppKeyboardHeightScale(float value) {
        if (mPlaceSizes != null) {
            mPlaceSizes.setKeyboardHeightScale(value);
            return;
        }
        SharedPreferenceUtils.setFloat(mSharedPreferences,
            isLandscapeOrientation()
                ? TERMUX_APP.KEY_IN_APP_KEYBOARD_HEIGHT_SCALE_LANDSCAPE
                : TERMUX_APP.KEY_IN_APP_KEYBOARD_HEIGHT_SCALE,
            clampInAppKeyboardHeightScale(value), false);
    }

    private boolean isLandscapeOrientation() {
        return getContext().getResources().getConfiguration().orientation
            == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    }

    public static float clampInAppKeyboardHeightScale(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value))
            return TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_HEIGHT_SCALE;
        return Math.max(TERMUX_APP.MIN_IN_APP_KEYBOARD_HEIGHT_SCALE,
            Math.min(TERMUX_APP.MAX_IN_APP_KEYBOARD_HEIGHT_SCALE, value));
    }

    /**
     * How wide a floating keyboard is, as a fraction of the width it could take. One value per
     * orientation, each with its own default and its own key: unlike the height scale, landscape
     * does not fall back to what portrait was set to, because a fraction that suits one is wrong
     * for the other.
     */
    public float getInAppKeyboardFloatingWidthScale() {
        boolean landscape = isLandscapeOrientation();
        float defaultValue = landscape
            ? TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE_LANDSCAPE
            : TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE;
        float value = SharedPreferenceUtils.getFloat(mSharedPreferences,
            landscape ? TERMUX_APP.KEY_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE_LANDSCAPE
                : TERMUX_APP.KEY_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE,
            defaultValue);
        if (Float.isNaN(value) || Float.isInfinite(value)) return defaultValue;
        return clampInAppKeyboardFloatingWidthScale(value);
    }

    public void setInAppKeyboardFloatingWidthScale(float value) {
        SharedPreferenceUtils.setFloat(mSharedPreferences,
            isLandscapeOrientation()
                ? TERMUX_APP.KEY_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE_LANDSCAPE
                : TERMUX_APP.KEY_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE,
            clampInAppKeyboardFloatingWidthScale(value), false);
    }

    public static float clampInAppKeyboardFloatingWidthScale(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value))
            return TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE;
        return Math.max(TERMUX_APP.MIN_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE,
            Math.min(TERMUX_APP.MAX_IN_APP_KEYBOARD_FLOATING_WIDTH_SCALE, value));
    }

    /**
     * How tall a floating keyboard's rows are, as a multiplier on the height the same keyboard
     * has docked. One value per orientation and its own key each, like the floating width beside
     * it: the drag on the card's corner and the Settings slider write the same number.
     */
    public float getInAppKeyboardFloatingHeightScale() {
        boolean landscape = isLandscapeOrientation();
        float defaultValue = landscape
            ? TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE_LANDSCAPE
            : TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE;
        float value = SharedPreferenceUtils.getFloat(mSharedPreferences,
            landscape ? TERMUX_APP.KEY_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE_LANDSCAPE
                : TERMUX_APP.KEY_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE,
            defaultValue);
        if (Float.isNaN(value) || Float.isInfinite(value)) return defaultValue;
        return clampInAppKeyboardFloatingHeightScale(value);
    }

    public void setInAppKeyboardFloatingHeightScale(float value) {
        SharedPreferenceUtils.setFloat(mSharedPreferences,
            isLandscapeOrientation()
                ? TERMUX_APP.KEY_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE_LANDSCAPE
                : TERMUX_APP.KEY_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE,
            clampInAppKeyboardFloatingHeightScale(value), false);
    }

    public static float clampInAppKeyboardFloatingHeightScale(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value))
            return TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE;
        return Math.max(TERMUX_APP.MIN_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE,
            Math.min(TERMUX_APP.MAX_IN_APP_KEYBOARD_FLOATING_HEIGHT_SCALE, value));
    }

    /** The gap a split keyboard parts its rows by, as a fraction of the keyboard's width. */
    public float getInAppKeyboardSplitGapFraction() {
        boolean landscape = isLandscapeOrientation();
        float defaultValue = landscape
            ? TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION_LANDSCAPE
            : TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION;
        float value = SharedPreferenceUtils.getFloat(mSharedPreferences,
            landscape ? TERMUX_APP.KEY_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION_LANDSCAPE
                : TERMUX_APP.KEY_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION,
            defaultValue);
        if (Float.isNaN(value) || Float.isInfinite(value)) return defaultValue;
        return clampInAppKeyboardSplitGapFraction(value);
    }

    public void setInAppKeyboardSplitGapFraction(float value) {
        SharedPreferenceUtils.setFloat(mSharedPreferences,
            isLandscapeOrientation()
                ? TERMUX_APP.KEY_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION_LANDSCAPE
                : TERMUX_APP.KEY_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION,
            clampInAppKeyboardSplitGapFraction(value), false);
    }

    public static float clampInAppKeyboardSplitGapFraction(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value))
            return TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION;
        return Math.max(TERMUX_APP.MIN_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION,
            Math.min(TERMUX_APP.MAX_IN_APP_KEYBOARD_SPLIT_GAP_FRACTION, value));
    }

    public float getInAppKeyboardKeyMarginScale() {
        float defaultValue = getDefaultInAppKeyboardKeyMarginScale();
        float value = SharedPreferenceUtils.getFloat(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_MARGIN_SCALE,
            defaultValue);
        if (Float.isNaN(value) || Float.isInfinite(value)) return defaultValue;
        return clampInAppKeyboardKeyMarginScale(value);
    }

    public void setInAppKeyboardKeyMarginScale(float value) {
        SharedPreferenceUtils.setFloat(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_MARGIN_SCALE,
            clampInAppKeyboardKeyMarginScale(value), false);
    }

    public static float clampInAppKeyboardKeyMarginScale(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value))
            return TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_MARGIN_SCALE;
        return Math.max(TERMUX_APP.MIN_IN_APP_KEYBOARD_KEY_MARGIN_SCALE,
            Math.min(TERMUX_APP.MAX_IN_APP_KEYBOARD_KEY_MARGIN_SCALE, value));
    }

    public float getInAppKeyboardKeyCornerRadiusDp() {
        float defaultValue = getDefaultInAppKeyboardKeyCornerRadiusDp();
        float value = SharedPreferenceUtils.getFloat(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP,
            defaultValue);
        if (Float.isNaN(value) || Float.isInfinite(value) || value < 0f) return defaultValue;
        return clampInAppKeyboardKeyCornerRadiusDp(value);
    }

    private boolean usesRoundedInAppKeyboardDefaults() {
        return getLayoutStyle() == LayoutStyle.FLOATING;
    }

    /** The keyboard height a place that has never been given one of its own opens at. */
    public float getDefaultInAppKeyboardHeightScale() {
        return usesRoundedInAppKeyboardDefaults()
            ? TERMUX_APP.DEFAULT_ROUNDED_IN_APP_KEYBOARD_HEIGHT_SCALE
            : TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_HEIGHT_SCALE;
    }

    private float getDefaultInAppKeyboardKeyMarginScale() {
        return usesRoundedInAppKeyboardDefaults()
            ? TERMUX_APP.DEFAULT_ROUNDED_IN_APP_KEYBOARD_KEY_MARGIN_SCALE
            : TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_MARGIN_SCALE;
    }

    private float getDefaultInAppKeyboardKeyCornerRadiusDp() {
        return usesRoundedInAppKeyboardDefaults()
            ? TERMUX_APP.DEFAULT_ROUNDED_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP
            : TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP;
    }

    public void setInAppKeyboardKeyCornerRadiusDp(float value) {
        SharedPreferenceUtils.setFloat(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP,
            clampInAppKeyboardKeyCornerRadiusDp(value), false);
    }

    public static float clampInAppKeyboardKeyCornerRadiusDp(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value) || value < 0f)
            return TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP;
        return Math.min(TERMUX_APP.MAX_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP, value);
    }

    /**
     * The keys' own corner radius in dp, clamped, or {@link
     * TermuxPreferenceConstants.TERMUX_APP#IN_APP_KEYBOARD_KEY_CORNERS_FOLLOW_GLOBAL} while they
     * follow Global's Corners ({@link TermuxPreferenceConstants.TERMUX_APP#KEY_IN_APP_KEYBOARD_OWN_KEY_CORNERS}).
     */
    public int getInAppKeyboardOwnKeyCornersDp() {
        return ownKeyCornersOf(SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_OWN_KEY_CORNERS,
            TERMUX_APP.IN_APP_KEYBOARD_KEY_CORNERS_FOLLOW_GLOBAL));
    }

    /** Stores the keys' own corners; a negative value follows Global's Corners again. */
    public void setInAppKeyboardOwnKeyCornersDp(int dp) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_IN_APP_KEYBOARD_OWN_KEY_CORNERS,
            ownKeyCornersOf(dp), false);
    }

    private static int ownKeyCornersOf(int dp) {
        if (dp < 0) return TERMUX_APP.IN_APP_KEYBOARD_KEY_CORNERS_FOLLOW_GLOBAL;
        return Math.min(TERMUX_APP.MAX_IN_APP_KEYBOARD_OWN_KEY_CORNERS, dp);
    }

    /** Extra air under the last key row, in dp, inside the keyboard's own surface. */
    public int getInAppKeyboardBottomPadding() {
        if (mPlaceSizes != null) return mPlaceSizes.keyboardChinDp();
        return getSharedInAppKeyboardBottomPadding();
    }

    /** The chin the launcher kept for everything, before it became a layout value. */
    public int getSharedInAppKeyboardBottomPadding() {
        return clampInAppKeyboardBottomPadding(SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_BOTTOM_PADDING,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_BOTTOM_PADDING));
    }

    public static int clampInAppKeyboardBottomPadding(int value) {
        return DataUtils.clamp(value, TERMUX_APP.MIN_IN_APP_KEYBOARD_BOTTOM_PADDING,
            TERMUX_APP.MAX_IN_APP_KEYBOARD_BOTTOM_PADDING);
    }

    public int getInAppKeyboardKeyOpacity() {
        return clampInAppKeyboardKeyOpacity(SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_OPACITY,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_OPACITY));
    }

    public void setInAppKeyboardKeyOpacity(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_OPACITY,
            clampInAppKeyboardKeyOpacity(value), false);
    }

    public boolean isInAppKeyboardOpacityLinked() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_OPACITY_LINKED,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_OPACITY_LINKED);
    }

    public void setInAppKeyboardOpacityLinked(boolean linked) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_OPACITY_LINKED, linked, false);
    }

    /** Negative values collapse to the -1 "theme-defined" sentinel. */
    public static int clampInAppKeyboardKeyOpacity(int value) {
        if (value < 0) return TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_OPACITY;
        return Math.min(TERMUX_APP.MAX_IN_APP_KEYBOARD_KEY_OPACITY, value);
    }

    /** What {@code getInAppKeyboardBackgroundOpacity} answers for one page, a negative id for the wall (ADR 0015). */
    public int getInAppKeyboardBackgroundOpacity(int pageId) {
        return clampInAppKeyboardBackgroundOpacity(resolveSurfaceValue(SurfaceSlot.KEYBOARD, SurfaceProperty.OPACITY,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_BACKGROUND_OPACITY, TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_BACKGROUND_OPACITY, pageId));
    }

    public void setInAppKeyboardBackgroundOpacity(int value) {
        writeSurfaceValue(SurfaceSlot.KEYBOARD, SurfaceProperty.OPACITY,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_BACKGROUND_OPACITY, clampInAppKeyboardBackgroundOpacity(value));
    }

    public static int clampInAppKeyboardBackgroundOpacity(int value) {
        return Math.max(TERMUX_APP.MIN_IN_APP_KEYBOARD_BACKGROUND_OPACITY,
            Math.min(TERMUX_APP.MAX_IN_APP_KEYBOARD_BACKGROUND_OPACITY, value));
    }

    /**
     * Wallpaper blur radius (dp) of the keyboard's glass: the KEYBOARD slot's BLUR cell, so it
     * follows Global until the editor's row is detached and holds its own number after that.
     */
    /** What {@code getInAppKeyboardBlurRadius} answers for one page, a negative id for the wall (ADR 0015). */
    public int getInAppKeyboardBlurRadius(int pageId) {
        return DataUtils.clamp(resolveSurfaceValue(SurfaceSlot.KEYBOARD, SurfaceProperty.BLUR,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_BLUR_RADIUS, TERMUX_APP.DEFAULT_SURFACE_GLOBAL_BLUR, pageId),
            TERMUX_APP.MIN_IN_APP_KEYBOARD_BLUR_RADIUS, TERMUX_APP.MAX_IN_APP_KEYBOARD_BLUR_RADIUS);
    }

    public void setInAppKeyboardBlurRadius(int value) {
        writeSurfaceValue(SurfaceSlot.KEYBOARD, SurfaceProperty.BLUR,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_BLUR_RADIUS,
            DataUtils.clamp(value, TERMUX_APP.MIN_IN_APP_KEYBOARD_BLUR_RADIUS,
                TERMUX_APP.MAX_IN_APP_KEYBOARD_BLUR_RADIUS));
    }

    /** What {@code getInAppKeyboardGrain} answers for one page, a negative id for the wall (ADR 0015). */
    public int getInAppKeyboardGrain(int pageId) {
        return DataUtils.clamp(resolveSurfaceValue(SurfaceSlot.KEYBOARD, SurfaceProperty.GRAIN,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_GRAIN, TERMUX_APP.DEFAULT_SURFACE_GLOBAL_GRAIN, pageId),
            TERMUX_APP.MIN_IN_APP_KEYBOARD_GRAIN, TERMUX_APP.MAX_IN_APP_KEYBOARD_GRAIN);
    }

    public void setInAppKeyboardGrain(int value) {
        writeSurfaceValue(SurfaceSlot.KEYBOARD, SurfaceProperty.GRAIN,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_GRAIN,
            DataUtils.clamp(value, TERMUX_APP.MIN_IN_APP_KEYBOARD_GRAIN,
                TERMUX_APP.MAX_IN_APP_KEYBOARD_GRAIN));
    }

    /**
     * Opacity (percent) of the keyboard's whole backdrop stack — the blurred wallpaper crop and
     * the tint above it together, applied as one alpha over the finished drawable. {@code -1}
     * (the stored default) renders the stack fully opaque, exactly as every keyboard has until
     * now. Distinct from {@code getInAppKeyboardBackgroundOpacity}, which is only the tint
     * layer's own colour intensity.
     */
    /** What {@code getInAppKeyboardBackdropOpacity} answers for one page (ADR 0015). */
    public int getInAppKeyboardBackdropOpacity(int pageId) {
        int raw = readPageInt(TERMUX_APP.KEY_IN_APP_KEYBOARD_BACKDROP_OPACITY, pageId,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_BACKDROP_OPACITY);
        if (raw < 0) return TERMUX_APP.MAX_IN_APP_KEYBOARD_BACKDROP_OPACITY;
        return DataUtils.clamp(raw, TERMUX_APP.MIN_IN_APP_KEYBOARD_BACKDROP_OPACITY,
            TERMUX_APP.MAX_IN_APP_KEYBOARD_BACKDROP_OPACITY);
    }

    /** Sets the keyboard's backdrop opacity on both halves. */
    public void setInAppKeyboardBackdropOpacity(int value) {
        setInAppKeyboardBackdropOpacity(PAGE_ALL, value);
    }

    /** Sets the keyboard's backdrop opacity for one page; PAGE_ALL sets all. */
    public void setInAppKeyboardBackdropOpacity(int pageId, int value) {
        int clamped = DataUtils.clamp(value, TERMUX_APP.MIN_IN_APP_KEYBOARD_BACKDROP_OPACITY,
            TERMUX_APP.MAX_IN_APP_KEYBOARD_BACKDROP_OPACITY);
        if (pageId > PAGE_ALL)
            SharedPreferenceUtils.setInt(mSharedPreferences,
                surfacePageKey(TERMUX_APP.KEY_IN_APP_KEYBOARD_BACKDROP_OPACITY, pageId), clamped,
                false);
        else
            writeSharedInt(TERMUX_APP.KEY_IN_APP_KEYBOARD_BACKDROP_OPACITY, clamped);
    }

    // The three raw accessors below read and write the stored key verbatim, ignoring the link,
    // unlike their resolved counterparts above. They exist only for the editor's entry snapshot
    // (Undo/Reset): restoring the *resolved* number through the ordinary setter would write it to
    // Global or detach a row. Nothing else in the app should need them.

    public int getInAppKeyboardBlurRadiusRaw() {
        return SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_BLUR_RADIUS,
            TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_BLUR_RADIUS);
    }

    public void setInAppKeyboardBlurRadiusRaw(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_BLUR_RADIUS, value, false);
    }

    public void setInAppKeyboardBackdropOpacityRaw(int value) {
        SharedPreferenceUtils.setInt(mSharedPreferences,
            TERMUX_APP.KEY_IN_APP_KEYBOARD_BACKDROP_OPACITY, value, false);
    }

    public boolean isSoftKeyboardEnabledOnlyIfNoHardware() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_SOFT_KEYBOARD_ENABLED_ONLY_IF_NO_HARDWARE, TERMUX_APP.DEFAULT_VALUE_KEY_SOFT_KEYBOARD_ENABLED_ONLY_IF_NO_HARDWARE);
    }

    public void setSoftKeyboardEnabledOnlyIfNoHardware(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_SOFT_KEYBOARD_ENABLED_ONLY_IF_NO_HARDWARE, value, false);
    }

    public boolean isPassCtrlSpaceToAndroidEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_PASS_CTRL_SPACE_TO_ANDROID, TERMUX_APP.DEFAULT_VALUE_KEY_PASS_CTRL_SPACE_TO_ANDROID);
    }

    public void setPassCtrlSpaceToAndroidEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_PASS_CTRL_SPACE_TO_ANDROID, value, false);
    }

    public boolean isRemoveTaskOnActivityFinishEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_ACTIVITY_FINISH_REMOVE_TASK, TERMUX_APP.DEFAULT_VALUE_KEY_ACTIVITY_FINISH_REMOVE_TASK);
    }

    public void setRemoveTaskOnActivityFinishEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_ACTIVITY_FINISH_REMOVE_TASK, value, false);
    }

    public boolean isShowInRecentsWhenNotDefaultEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_SHOW_IN_RECENTS_WHEN_NOT_DEFAULT, TERMUX_APP.DEFAULT_VALUE_KEY_SHOW_IN_RECENTS_WHEN_NOT_DEFAULT);
    }

    public void setShowInRecentsWhenNotDefaultEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_SHOW_IN_RECENTS_WHEN_NOT_DEFAULT, value, false);
    }

    public boolean shouldKeepScreenOn() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_KEEP_SCREEN_ON, TERMUX_APP.DEFAULT_VALUE_KEEP_SCREEN_ON);
    }

    public void setKeepScreenOn(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_KEEP_SCREEN_ON, value, false);
    }

    public boolean isCompatibilityModeEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_COMPATIBILITY_MODE, TERMUX_APP.DEFAULT_VALUE_COMPATIBILITY_MODE);
    }

    public void setCompatibilityModeEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_COMPATIBILITY_MODE, value, false);
    }

    public String getTopPaneClockStyle() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_TOP_PANE_CLOCK_STYLE, TERMUX_APP.DEFAULT_TOP_PANE_CLOCK_STYLE, true);
        return normalizeTopPaneClockStyle(value);
    }

    public void setTopPaneClockStyle(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_TOP_PANE_CLOCK_STYLE,
            normalizeTopPaneClockStyle(value), false);
    }

    private static String normalizeTopPaneClockStyle(String value) {
        if (TERMUX_APP.TOP_PANE_CLOCK_STYLE_LCD.equals(value)
            || TERMUX_APP.TOP_PANE_CLOCK_STYLE_MINIMAL.equals(value)
            || TERMUX_APP.TOP_PANE_CLOCK_STYLE_MINIMAL_MEDIUM.equals(value)
            || TERMUX_APP.TOP_PANE_CLOCK_STYLE_LED.equals(value)
            || TERMUX_APP.TOP_PANE_CLOCK_STYLE_TAPE.equals(value)
            || TERMUX_APP.TOP_PANE_CLOCK_STYLE_SLAB.equals(value)) {
            return value;
        }
        return TERMUX_APP.TOP_PANE_CLOCK_STYLE_FLIP;
    }

    public String getTopPaneClockAlignment() {
        String value = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_TOP_PANE_CLOCK_ALIGNMENT,
            TERMUX_APP.DEFAULT_TOP_PANE_CLOCK_ALIGNMENT, true);
        return normalizeTopPaneClockAlignment(value);
    }

    public void setTopPaneClockAlignment(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_TOP_PANE_CLOCK_ALIGNMENT,
            normalizeTopPaneClockAlignment(value), false);
    }

    private static String normalizeTopPaneClockAlignment(String value) {
        if (TERMUX_APP.TOP_PANE_CLOCK_ALIGNMENT_CENTER.equals(value)
            || TERMUX_APP.TOP_PANE_CLOCK_ALIGNMENT_RIGHT.equals(value)) {
            return value;
        }
        return TERMUX_APP.TOP_PANE_CLOCK_ALIGNMENT_LEFT;
    }

    public boolean isTopPaneClockAmPmEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_TOP_PANE_CLOCK_AM_PM, TERMUX_APP.DEFAULT_TOP_PANE_CLOCK_AM_PM);
    }

    public void setTopPaneClockAmPmEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_TOP_PANE_CLOCK_AM_PM, value, false);
    }

    public boolean isTopPaneClockCollapsed() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_TOP_PANE_CLOCK_COLLAPSED,
            TERMUX_APP.DEFAULT_TOP_PANE_CLOCK_COLLAPSED);
    }

    public String getEssentialNotificationRules() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_ESSENTIAL_NOTIFICATION_RULES,
            TERMUX_APP.DEFAULT_ESSENTIAL_NOTIFICATION_RULES, true);
    }

    public void setEssentialNotificationRules(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences,
            TERMUX_APP.KEY_ESSENTIAL_NOTIFICATION_RULES,
            value == null || value.isEmpty()
                ? TERMUX_APP.DEFAULT_ESSENTIAL_NOTIFICATION_RULES : value, true);
    }

    /** {default, min, max} font sizes in px for {@code context}'s screen, from the font size adapter. */
    public static int[] getDefaultFontSizes(Context context) {
        FontSizeSettingsAdapter.Range range = fontRange(context);
        return new int[]{range.defaultSize, range.min, range.max};
    }

    /** The font size limits of {@code context}'s screen. */
    public static FontSizeSettingsAdapter.Range fontRange(Context context) {
        return FontSizeSettingsAdapter.range(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 1, context.getResources().getDisplayMetrics()));
    }

    public void setFontVariables(Context context) {
        mFontRange = fontRange(context);
    }

    /** The display's key suffix for the per-display settings: "" for the default display. */
    @NonNull
    public String getDisplaySuffix() {
        return mDisplayIdSuffix;
    }

    private String getDisplayIdAsString() {
        return mDisplayIdSuffix;
    }

    /** "" for the default display, else its id; a context tied to no display counts as the default. */
    @NonNull
    private static String displayIdSuffixOf(@NonNull Context context) {
        Display display;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display = context.getDisplay();
            } else {
                display = ((WindowManager) context.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay();
            }
        } catch (UnsupportedOperationException e) {
            // The application, a service: a context with no display of its own.
            return "";
        }
        int d = display == null ? Display.DEFAULT_DISPLAY : display.getDisplayId();
        if (d == Display.DEFAULT_DISPLAY)
            return "";
        else
            return Integer.toString(d);
    }

    public int getFontSize() {
        int fontSize = SharedPreferenceUtils.getIntStoredAsString(mSharedPreferences, TERMUX_APP.KEY_FONTSIZE + getDisplayIdAsString(), mFontRange.defaultSize);
        return mFontRange.clamp(fontSize);
    }

    public void setFontSize(int value) {
        SharedPreferenceUtils.setIntStoredAsString(mSharedPreferences, TERMUX_APP.KEY_FONTSIZE + getDisplayIdAsString(), value, false);
    }

    public void changeFontSize(boolean increase) {
        setFontSize(stepFontSize(getFontSize(), increase));
    }

    public int getMinFontSize() { return mFontRange.min; }

    public int getMaxFontSize() { return mFontRange.max; }

    /** The Compact size as stored: 0 while it is derived from the app-wide default. */
    public int getStoredCompactFontSize() {
        return Math.max(0, SharedPreferenceUtils.getIntStoredAsString(mSharedPreferences,
            TERMUX_APP.KEY_COMPACT_FONTSIZE + getDisplayIdAsString(), 0));
    }

    /** Stores the Compact size; 0 goes back to deriving it from the app-wide default. */
    public void setStoredCompactFontSize(int value) {
        SharedPreferenceUtils.setIntStoredAsString(mSharedPreferences,
            TERMUX_APP.KEY_COMPACT_FONTSIZE + getDisplayIdAsString(), Math.max(0, value), false);
    }

    /** {@code current} stepped one zoom increment, clamped to this display's font size limits. */
    public int stepFontSize(int current, boolean increase) {
        int fontSize = current + (increase ? 1 : -1) * 2;
        return mFontRange.clamp(fontSize);
    }

    /**
     * Scratchpad text size is display-local just like the main terminal size. The first read copies
     * the current main size, making this a migration-free, one-time initialization.
     */
    public int getScratchpadFontSize() {
        String key = TERMUX_APP.KEY_FONTSIZE + "_scratchpad" + getDisplayIdAsString();
        if (!reads().contains(key)) {
            SharedPreferenceUtils.setIntStoredAsString(mSharedPreferences, key, getFontSize(), false);
        }
        return mFontRange.clamp(SharedPreferenceUtils.getIntStoredAsString(
            mSharedPreferences, key, getFontSize()));
    }

    public void setScratchpadFontSize(int value) {
        String key = TERMUX_APP.KEY_FONTSIZE + "_scratchpad" + getDisplayIdAsString();
        SharedPreferenceUtils.setIntStoredAsString(mSharedPreferences, key,
            mFontRange.clamp(value), false);
    }

    public void changeScratchpadFontSize(boolean increase) {
        setScratchpadFontSize(getScratchpadFontSize() + (increase ? 2 : -2));
    }

    public String getCurrentSession() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_CURRENT_SESSION, null, true);
    }

    public void setCurrentSession(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_CURRENT_SESSION, value, false);
    }

    public int getLogLevel() {
        return SharedPreferenceUtils.getInt(mSharedPreferences, TERMUX_APP.KEY_LOG_LEVEL, Logger.DEFAULT_LOG_LEVEL);
    }

    public void setLogLevel(Context context, int logLevel) {
        logLevel = Logger.setLogLevel(context, logLevel);
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_LOG_LEVEL, logLevel, false);
    }

    public int getLastNotificationId() {
        return SharedPreferenceUtils.getInt(mSharedPreferences, TERMUX_APP.KEY_LAST_NOTIFICATION_ID, TERMUX_APP.DEFAULT_VALUE_KEY_LAST_NOTIFICATION_ID);
    }

    public void setLastNotificationId(int notificationId) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_LAST_NOTIFICATION_ID, notificationId, false);
    }

    public synchronized int getAndIncrementAppShellNumberSinceBoot() {
        // Keep value at MAX_VALUE on integer overflow and not 0, since not first shell
        return SharedPreferenceUtils.getAndIncrementInt(mSharedPreferences, TERMUX_APP.KEY_APP_SHELL_NUMBER_SINCE_BOOT, TERMUX_APP.DEFAULT_VALUE_APP_SHELL_NUMBER_SINCE_BOOT, true, Integer.MAX_VALUE);
    }

    public synchronized void resetAppShellNumberSinceBoot() {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_APP_SHELL_NUMBER_SINCE_BOOT, TERMUX_APP.DEFAULT_VALUE_APP_SHELL_NUMBER_SINCE_BOOT, true);
    }

    public synchronized int getAndIncrementTerminalSessionNumberSinceBoot() {
        // Keep value at MAX_VALUE on integer overflow and not 0, since not first shell
        // apply(), not commit(): this runs on the main thread while a shell is being created, and a
        // synchronous commit fsyncs the preferences file (~140 ms measured). The number only has to
        // be unique since boot; a write lost to a crash would at worst reuse one.
        return SharedPreferenceUtils.getAndIncrementInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_SESSION_NUMBER_SINCE_BOOT, TERMUX_APP.DEFAULT_VALUE_TERMINAL_SESSION_NUMBER_SINCE_BOOT, false, Integer.MAX_VALUE);
    }

    public synchronized void resetTerminalSessionNumberSinceBoot() {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_SESSION_NUMBER_SINCE_BOOT, TERMUX_APP.DEFAULT_VALUE_TERMINAL_SESSION_NUMBER_SINCE_BOOT, true);
    }

    public boolean isTerminalViewKeyLoggingEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_VIEW_KEY_LOGGING_ENABLED, TERMUX_APP.DEFAULT_VALUE_TERMINAL_VIEW_KEY_LOGGING_ENABLED);
    }

    public void setTerminalViewKeyLoggingEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_VIEW_KEY_LOGGING_ENABLED, value, false);
    }

    public boolean isUseSystemWallpaperEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_USE_SYSTEM_WALLPAPER, TERMUX_APP.DEFAULT_VALUE_USE_SYSTEM_WALLPAPER);
    }

    public void setUseSystemWallpaperEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_USE_SYSTEM_WALLPAPER, value, false);
    }

    public boolean isWallpaperParallaxEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_WALLPAPER_PARALLAX, TERMUX_APP.DEFAULT_VALUE_WALLPAPER_PARALLAX);
    }

    public void setWallpaperParallaxEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_WALLPAPER_PARALLAX, value, false);
    }

    public boolean isWallpaperReadPermissionPrompted() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_WALLPAPER_READ_PERMISSION_PROMPTED, TERMUX_APP.DEFAULT_VALUE_WALLPAPER_READ_PERMISSION_PROMPTED);
    }

    public void setWallpaperReadPermissionPrompted(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_WALLPAPER_READ_PERMISSION_PROMPTED, value, false);
    }

    public boolean isDisplayEnablePrompted() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_DISPLAY_ENABLE_PROMPTED, TERMUX_APP.DEFAULT_VALUE_DISPLAY_ENABLE_PROMPTED);
    }

    public void setDisplayEnablePrompted(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_DISPLAY_ENABLE_PROMPTED, value, false);
    }

    /** Whether this release's "take the new key row?" card has been answered. */
    public boolean isExtraKeysDefaultOffered() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_EXTRA_KEYS_DEFAULT_OFFERED, TERMUX_APP.DEFAULT_VALUE_EXTRA_KEYS_DEFAULT_OFFERED);
    }

    public void setExtraKeysDefaultOffered(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_EXTRA_KEYS_DEFAULT_OFFERED, value, false);
    }

    /** The key row this toolbar page held before the new row was taken, or an empty string. */
    @NonNull
    public String getPreviousExtraKeys(int page) {
        if (page < 0 || page >= TERMUX_APP.KEY_PREVIOUS_EXTRA_KEYS.length) return TERMUX_APP.DEFAULT_VALUE_PREVIOUS_EXTRA_KEYS;
        String value = SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_PREVIOUS_EXTRA_KEYS[page], TERMUX_APP.DEFAULT_VALUE_PREVIOUS_EXTRA_KEYS, false);
        return value == null ? TERMUX_APP.DEFAULT_VALUE_PREVIOUS_EXTRA_KEYS : value;
    }

    public void setPreviousExtraKeys(int page, @NonNull String value) {
        if (page < 0 || page >= TERMUX_APP.KEY_PREVIOUS_EXTRA_KEYS.length) return;
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_PREVIOUS_EXTRA_KEYS[page], value, false);
    }

    public boolean isFirstRunChainDone() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_FIRST_RUN_CHAIN_DONE, TERMUX_APP.DEFAULT_VALUE_FIRST_RUN_CHAIN_DONE);
    }

    public void setFirstRunChainDone(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_FIRST_RUN_CHAIN_DONE, value, false);
    }

    public boolean isFirstRunPermissionsCardSeen() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_FIRST_RUN_PERMISSIONS_CARD_SEEN, TERMUX_APP.DEFAULT_VALUE_FIRST_RUN_PERMISSIONS_CARD_SEEN);
    }

    public void setFirstRunPermissionsCardSeen(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_FIRST_RUN_PERMISSIONS_CARD_SEEN, value, false);
    }

    /**
     * The panes' Opacity, percent (the Terminal's Background): its own key, else the Terminal's
     * shipped value, never Global's.
     */
    public int getTerminalBackgroundOpacity() {
        return DataUtils.clamp(SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_TERMINAL_BG_OPACITY, TERMUX_APP.DEFAULT_TERMINAL_BG_OPACITY), 0, 100);
    }

    /** Writes the panes' Opacity, and in wallpaper mode the copy that mode restores from. */
    public void setTerminalBackgroundOpacity(int value) {
        int clamped = DataUtils.clamp(value, 0, 100);
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_BG_OPACITY,
            clamped, false);
        if (isUseSystemWallpaperEnabled()) {
            setWallpaperEnabledTerminalBackgroundOpacity(clamped);
        }
    }

    /**
     * One-time fold of the old per-surface values into Global plus overrides. Runs before anything
     * reads a surface value, and is written so that every install keeps exactly the look it had:
     * Global takes the dock's numbers, and any surface whose stored value already differed starts
     * detached. Installs that had the old all-or-nothing "match all surfaces" switch on are fully
     * linked, which is what that switch meant.
     *
     * <p>Deliberately reads the raw keys rather than the getters - the getters resolve through
     * inheritance, which is exactly what is not established yet.
     */
    public synchronized void migrateLookGrid(@NonNull java.util.Collection<Integer> pageIds) {
        migrateLookGrid(pageIds, isFreshInstall());
    }

    /**
     * As {@link #migrateLookGrid(java.util.Collection)}, with freshness decided by the caller:
     * start-up asks {@link #isFreshInstall()} once, before any migration writes a bookkeeping key
     * that would make a first run look used.
     */
    public synchronized void migrateLookGrid(@NonNull java.util.Collection<Integer> pageIds,
                                             boolean freshInstall) {
        adoptShippedSurfaceDefaults(freshInstall);
        pinDrawerViewType(freshInstall);
        forgetDrawerSearchBottom(freshInstall);
        if (mSharedPreferences != null)
            LookGridMigration.run(new LookGrid.PrefsStore(mSharedPreferences), pageIds, freshInstall);
        migrateLayoutStyle();
        dropOldShapeKeys();
    }

    /**
     * One-time (spec one-bar-geometry-2026-12-13): deletes the old Corners and Margin, every
     * surface's own corner and side gap, and the look grid's Corners and Margin cells. Nothing reads
     * them: the Look's Corners ({@link TERMUX_APP#KEY_LOOK_CORNERS}) and the one Margin
     * ({@link TERMUX_APP#KEY_TRMX_WINDOWS_GAP}) are what every bar already wore, so nothing on
     * screen moves but the keyboard's and the top bar's side gap, once.
     */
    public synchronized void dropOldShapeKeys() {
        if (mSharedPreferences == null || SharedPreferenceUtils.getBoolean(mSharedPreferences,
                TERMUX_APP.KEY_OLD_SHAPE_KEYS_DROPPED, false))
            return;
        SharedPreferences.Editor editor = mSharedPreferences.edit();
        for (String key : OLD_SHAPE_KEYS) editor.remove(key);
        for (String key : mSharedPreferences.getAll().keySet()) {
            LookGrid.Key cell = LookGrid.parse(key);
            if (cell != null && (cell.property == LookGrid.Property.CORNERS
                    || cell.property == LookGrid.Property.MARGIN))
                editor.remove(key);
        }
        editor.putBoolean(TERMUX_APP.KEY_OLD_SHAPE_KEYS_DROPPED, true);
        editor.commit();
    }

    /** The stored names {@link #dropOldShapeKeys} deletes, beside the grid's cells. */
    static final String[] OLD_SHAPE_KEYS = {
        TERMUX_APP.KEY_SURFACE_GLOBAL_CORNER_RADIUS,
        TERMUX_APP.KEY_SURFACE_GLOBAL_SIDE_GAP,
        TERMUX_APP.KEY_APP_LAUNCHER_DOCK_CORNER_RADIUS,
        TERMUX_APP.KEY_STATUS_BAR_CORNER_RADIUS,
        TERMUX_APP.KEY_DOCK_HORIZONTAL_INSET,
        TERMUX_APP.KEY_STATUS_BAR_HORIZONTAL_INSET,
        TERMUX_APP.KEY_IN_APP_KEYBOARD_HORIZONTAL_INSET,
    };

    /**
     * One-time: an existing install keeps the drawer type it had before Default shipped. A type it
     * stored is already kept; one it never stored (so it read Vertical) is written as Vertical.
     * A new install gets the Default. Carries its own marker because the shipped-defaults step
     * above has long since fired on every existing install. Start-up calls this with the real
     * freshness before the appearance reset, which would otherwise make an upgrade look fresh;
     * {@link #migrateLookGrid(java.util.Collection, boolean)} calls it too, and the marker makes
     * the second call a no-op.
     */
    public synchronized void pinDrawerViewType(boolean freshInstall) {
        if (mSharedPreferences == null) return;
        if (SharedPreferenceUtils.getBoolean(mSharedPreferences,
                TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_VIEW_TYPE_PINNED, false))
            return;
        if (!freshInstall)
            pinPreShippedDefaults(PRE_SHIPPED_DRAWER_DEFAULTS);
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_VIEW_TYPE_PINNED, true, false);
    }

    /**
     * One-time: forgets the stored Bottom search bar value, so every existing install starts from
     * the new default (bottom) and a choice made after this is kept. Until now the row's XML
     * default was off, and the settings page writes a switch's default back when it attaches, so
     * {@code false} sits in the store of anyone who merely opened the Drawer page; the bar has
     * stood at the bottom since pre.8 whatever the row held. A deliberate top choice cannot be told
     * from that write-back, so it is forgotten once too. A new install has nothing to forget and
     * only gets the marker. Runs beside {@link #pinDrawerViewType(boolean)} at start-up, before
     * anything reads the value; the marker makes every later call a read of one boolean.
     */
    public synchronized void forgetDrawerSearchBottom(boolean freshInstall) {
        if (mSharedPreferences == null) return;
        if (SharedPreferenceUtils.getBoolean(mSharedPreferences,
                TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_SEARCH_BOTTOM_FORGOTTEN, false))
            return;
        SharedPreferences.Editor editor = mSharedPreferences.edit();
        if (!freshInstall)
            editor.remove(TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_SEARCH_BOTTOM);
        editor.putBoolean(TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_SEARCH_BOTTOM_FORGOTTEN, true);
        editor.commit();
    }

    private static final Object[][] PRE_SHIPPED_DRAWER_DEFAULTS = {
        {TERMUX_APP.KEY_APP_LAUNCHER_DRAWER_VIEW_TYPE, TERMUX_APP.APP_LAUNCHER_DRAWER_VIEW_TYPE_VERTICAL},
    };

    /**
     * One-time, idempotent migration of the Style rework: the stored style values become
     * {@code docked} / {@code floating} ({@code default} and {@code rounded} until now), the
     * per-surface corner and side-gap overrides are dropped so every surface reads the Global values,
     * and {@code terminal_flush_dock} goes, which Docked covers. These old keys are read only here.
     */
    public synchronized void migrateLayoutStyle() {
        if (SharedPreferenceUtils.getBoolean(mSharedPreferences,
                TERMUX_APP.KEY_LAYOUT_STYLE_MIGRATED, false))
            return;
        String stored = SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_APP_LAUNCHER_DOCK_STYLE, null, false);
        SharedPreferences.Editor editor = mSharedPreferences.edit();
        if (stored != null)
            editor.putString(TERMUX_APP.KEY_APP_LAUNCHER_DOCK_STYLE,
                normalizeAppLauncherDockStyle(stored));
        for (SurfaceSlot slot : SurfaceSlot.values()) {
            editor.remove(LookGridMigration.INHERIT_PREFIX + slot.key + "_"
                + SurfaceProperty.CORNER_RADIUS.key);
            editor.remove(LookGridMigration.INHERIT_PREFIX + slot.key + "_"
                + SurfaceProperty.SIDE_GAP.key);
        }
        editor.remove(TERMUX_APP.KEY_APP_LAUNCHER_DOCK_CORNER_RADIUS);
        editor.remove(TERMUX_APP.KEY_STATUS_BAR_CORNER_RADIUS);
        editor.remove(TERMUX_APP.KEY_DOCK_HORIZONTAL_INSET);
        editor.remove(TERMUX_APP.KEY_STATUS_BAR_HORIZONTAL_INSET);
        editor.remove(TERMUX_APP.KEY_IN_APP_KEYBOARD_HORIZONTAL_INSET);
        editor.remove(TERMUX_APP.KEY_LEGACY_TERMINAL_FLUSH_DOCK);
        editor.putBoolean(TERMUX_APP.KEY_LAYOUT_STYLE_MIGRATED, true);
        editor.commit();
    }


    /**
     * Folds the keyboard's legacy blur and grain keys into the KEYBOARD slot, once. They used to
     * hold a number, or {@code -1} for "same as the dock", outside the inheritance model. A stored
     * number is a real opinion and starts detached; {@code -1} follows Global, except where the dock
     * itself is detached, in which case the keyboard takes the dock's number, so the look it
     * followed does not move.
     */

    /**
     * Relinks a keyboard-opacity row the fold detached at the old sentinel default. Before the
     * tuned Docked look, {@code 100} on the keyboard-opacity key meant "never touched — render the
     * shared dock material"; the fold read it as a stored opinion and detached it, and once the
     * default moved off 100 the detach started counting as a background override — which silently
     * split the unified dock/keyboard/nav glass sheet at the keyboard's bottom edge. A detached row
     * holding exactly the sentinel can only be that fold artifact (even a hand-dragged 100 meant
     * "no override" under the old semantics), so it goes back to following Global. Any other value is
     * a real opinion and stays. Runs once, after the fold, under its own marker — installs that
     * folded under earlier builds still need it.
     */

    /**
     * Decides, once, whether this install gets the shipped Docked look or keeps the one it already
     * had. A new install simply reads the current defaults, so the only thing it needs written is
     * the one asymmetry a default cannot express. An existing install has the pre-shipped numbers
     * pinned into every key it never set, which is what keeps changing what ships from reaching
     * anyone who has already been using the app.
     *
     * <p>Runs before {@link #migrateSurfaceInheritance()}'s fold and carries its own marker, since
     * an install can have folded under an earlier build and still need this.
     */
    private void adoptShippedSurfaceDefaults(boolean freshInstall) {
        if (SharedPreferenceUtils.getBoolean(mSharedPreferences,
                TERMUX_APP.KEY_SHIPPED_SURFACE_DEFAULTS_ADOPTED, false))
            return;

        if (freshInstall) {
            // A fresh install opens on the Frosted look with an 8dp margin (Frosted is Mist's
            // face on Clear's edge, GlassMaterial's realistic Depth and Shine). Written here
            // rather than by moving the DEFAULT_* constants: an install that went through this
            // branch under an earlier build never stored these keys, and a changed constant would
            // restyle it. Every surface stays linked to Global, so the editor shows Frosted.
            setSurfaceGlobalValue(SurfaceProperty.BLUR, FRESH_INSTALL_BASE_BLUR);
            setSurfaceGlobalValue(SurfaceProperty.OPACITY, FRESH_INSTALL_BASE_OPACITY);
            setSurfaceGlobalValue(SurfaceProperty.GRAIN, FRESH_INSTALL_BASE_GRAIN);
            setSurfaceMaterial(TERMUX_APP.SURFACE_MATERIAL_FROST);
            // The ink follows the wallpaper (the scheme's, which is also the unset default); the
            // fixed Obsidian ink painted one navy over every wallpaper in dark themes. Written,
            // not left unset, so an install that held Obsidian from an earlier build is replaced.
            setSurfaceGlassTint(TERMUX_APP.GLASS_TINT_SCHEME);
            setSurfaceGlassMotion(TERMUX_APP.GLASS_MOTION_MIST);
            setFancierGlassBendDp(FRESH_INSTALL_GLASS_BEND);
            setGlassShine(GlassMaterial.SHINE_DEFAULT);
            // The one Margin opens at its shipped 8dp; the old pane gap matches it.
            setTerminalPaneGap(FRESH_INSTALL_MARGIN);
            // Applying a wallpaper restores the glass it remembers for wallpaper mode; it has to
            // remember Clear's, or the first wallpaper would put the old look back.
            setWallpaperEnabledAppBarOpacity(FRESH_INSTALL_BASE_OPACITY);
            // The terminal's copy is its own Background's shipped Opacity, never Global's.
            setWallpaperEnabledTerminalBackgroundOpacity(TERMUX_APP.DEFAULT_TERMINAL_BG_OPACITY);
            setWallpaperEnabledExtraKeysBlurRadius(FRESH_INSTALL_BASE_BLUR);
            // The status bar marks the pages with the Marks line. Written, not a changed default:
            // an existing install reads the absent key as Glyphs and keeps its window chips.
            setPageBarLook(TERMUX_APP.PAGE_BAR_LOOK_MARKS);
            // The status bar opens on the thin row in the top pane. Written for the same reason:
            // an existing install reads the absent key as the strip and keeps it. (Home's status
            // bar is hidden on a new install by PlaceLayoutStore, which holds the layouts.)
            setStatusPlace(TERMUX_APP.STATUS_PLACE_PANE);
            // Nothing to fold either, and folding would do harm: the fold seeds Global from the
            // dock's numbers, which here means the dock's own denser opacity rather than the
            // shared one the other surfaces are meant to open at.
            SharedPreferenceUtils.setBoolean(mSharedPreferences,
                TERMUX_APP.KEY_SURFACE_INHERITANCE_MIGRATED, true, false);
        } else {
            // The dock's numbers come first because the fold reads them as its reference for Global:
            // an install that never touched a dock control would otherwise be handed the new
            // shared layer through the back door.
            pinPreShippedDefaults(PRE_SHIPPED_DOCK_DEFAULTS);
            pinPreShippedDefaults(PRE_SHIPPED_DEFAULTS);
        }

        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_SHIPPED_SURFACE_DEFAULTS_ADOPTED, true, true);
    }

    /**
     * The Clear look's numbers and the margin a fresh install opens with. The app module's
     * SurfacePresets holds Clear itself, out of reach here; a test there checks that a fresh
     * store matches it.
     */
    // Clear's blur and grain are its point on the editor's Glass curve (Glass 20).
    private static final int FRESH_INSTALL_BASE_BLUR = 25;
    private static final int FRESH_INSTALL_BASE_OPACITY = 60;
    private static final int FRESH_INSTALL_BASE_GRAIN = 7;
    private static final int FRESH_INSTALL_GLASS_BEND = GlassMaterial.REALISTIC_BEND_DP;
    private static final int FRESH_INSTALL_MARGIN = 8;

    /**
     * Whether this install has never run. The logger writes the log level before anything else on
     * every launch, including the very first, so it is the one key a genuinely fresh install can
     * already have; any other key means the app has been used and its look is the user's, not the
     * shipped one's.
     */
    public boolean isFreshInstall() {
        for (String key : reads().getAll().keySet()) {
            if (!TERMUX_APP.KEY_LOG_LEVEL.equals(key))
                return false;
        }
        return true;
    }

    /**
     * The surface values as they stood before the shipped Docked look was captured from a tuned
     * device. Written into an install that predates it, for every key it never set, so that
     * changing what ships changes only what new installs see. Values the editor writes on detach
     * are deliberately absent: those keys are filled from the resolved number at the moment a row
     * is detached, so a stale default can never surface through them.
     */
    private static final Object[][] PRE_SHIPPED_DOCK_DEFAULTS = {
        {TERMUX_APP.KEY_EXTRAKEYS_BLUR_RADIUS, 10},
        {TERMUX_APP.KEY_APP_BAR_OPACITY, 46},
        {TERMUX_APP.KEY_DOCK_GLASS_GRAIN, 39},
        {TERMUX_APP.KEY_APP_LAUNCHER_DOCK_CORNER_RADIUS, -1},
        {TERMUX_APP.KEY_DOCK_HORIZONTAL_INSET, 10},
    };

    private static final Object[][] PRE_SHIPPED_DEFAULTS = {
        {TERMUX_APP.KEY_TERMINAL_BORDER_ENABLED, Boolean.FALSE},
        {TERMUX_APP.KEY_TERMINAL_CORNER_RADIUS, 0},
        {TERMUX_APP.KEY_TERMINAL_PANE_GAP, 1},
        {TERMUX_APP.KEY_IN_APP_KEYBOARD_HEIGHT_SCALE, 1.0830541f},
        {TERMUX_APP.KEY_IN_APP_KEYBOARD_KEY_CORNER_RADIUS_DP, 2.7f},
        {TERMUX_APP.KEY_TOP_PANE_CLOCK_STYLE, TERMUX_APP.TOP_PANE_CLOCK_STYLE_FLIP},
        {TERMUX_APP.KEY_TOP_PANE_CLOCK_AM_PM, Boolean.FALSE},
        {TERMUX_APP.KEY_TOP_PANE_CLOCK_COLLAPSED, Boolean.FALSE},
        {TERMUX_APP.KEY_WALLPAPER_ENABLED_TERMINAL_BACKGROUND_OPACITY, 47},
        {TERMUX_APP.KEY_WALLPAPER_ENABLED_APP_BAR_OPACITY, 46},
        {TERMUX_APP.KEY_WALLPAPER_ENABLED_EXTRAKEYS_BLUR_RADIUS, 10},
    };

    /** Writes each pre-shipped value that this install has no opinion of its own about. */
    private void pinPreShippedDefaults(@NonNull Object[][] defaults) {
        for (Object[] entry : defaults) {
            String key = (String) entry[0];
            if (reads().contains(key))
                continue;
            Object value = entry[1];
            if (value instanceof Boolean)
                SharedPreferenceUtils.setBoolean(mSharedPreferences, key, (Boolean) value, false);
            else if (value instanceof Float)
                SharedPreferenceUtils.setFloat(mSharedPreferences, key, (Float) value, false);
            else if (value instanceof String)
                SharedPreferenceUtils.setString(mSharedPreferences, key, (String) value, false);
            else
                SharedPreferenceUtils.setInt(mSharedPreferences, key, (Integer) value, false);
        }
    }

    /**
     * Writes a surface's value through whatever link it currently has: while the surface follows
     * Global the number lands on Global and every other follower moves with it, and once detached it
     * lands on the surface's own key. This is what keeps callers that legitimately mean "make this
     * surface look like X" - the Settings sliders, the wallpaper-mode policy - from silently
     * detaching a surface as a side effect, and it is why every existing setter can stay as-is.
     */
    // ------------------------------------------------------------------------ the look grid
    //
    // Every look value lives in one grid (ADR 0017, LookGrid): Global and the element's own. The
    // chrome wears one look on every page (ADR 0031), so a page id handed to the surface API below
    // no longer changes the answer or the cell written. The named getters answer the resolved
    // number and a setter writes Global or the element's own cell. Blur is held as its Frost stop
    // and answered in dp.

    /** The look grid over this store. */
    @NonNull
    public LookGrid lookGrid() {
        return new LookGrid(new LookGrid.PrefsStore(mSharedPreferences));
    }

    /** A grid number in the property's old unit: a Frost stop as its blur in dp. */
    private static int fromGrid(@NonNull SurfaceProperty property, int value) {
        return property == SurfaceProperty.BLUR ? FrostStops.blurDpFor(value) : value;
    }

    /** A number in the property's old unit as the grid holds it: a blur as its nearest stop. */
    private static int toGrid(@NonNull SurfaceProperty property, int value) {
        return property == SurfaceProperty.BLUR ? FrostStops.nearestStopByBlur(value) : value;
    }

    /** The element column a surface's property is held in, or null where it has none (margin). */
    @Nullable
    private static LookGrid.Element cellElement(@NonNull SurfaceSlot slot,
                                                @NonNull SurfaceProperty property) {
        return property.grid.perElement ? slot.element : null;
    }

    /**
     * A named setter's write: the surface's own cell everywhere when it holds one, else Global, which
     * every surface following it shows. "Make this surface show X" (the Settings sliders, the
     * wallpaper-mode and low-memory policies) neither detaches a surface nor misses a detached one.
     */
    private void writeSurfaceValue(SurfaceSlot slot, SurfaceProperty property, String overrideKey,
                                   int value) {
        LookGrid.Element element = cellElement(slot, property);
        LookGrid grid = lookGrid();
        if (element != null && hasSurfaceProperty(slot, property)
                && grid.has(property.grid, element))
            grid.write(property.grid, element, toGrid(property, value));
        else
            setSurfaceGlobalValue(property, value);
    }


    /**
     * Writes a surface's value on one half through that half's link: onto the half's Global while
     * the surface follows it there, onto the surface's own key for that half once detached. A
     * null half writes both halves, as the named setters do; so does a surface not held per half.
     */
    public void setSurfaceValue(@NonNull SurfaceSlot slot, @NonNull SurfaceProperty property,
                                int pageId, int value) {
        writeSurfaceRaw(slot, property, pageId, value);
    }

    /**
     * The key of the Terminal's (the Terminal page's) own value of a surface's property, or null
     * for any other half, a value a page may not hold, or when no Terminal page is known.
     */
    @Nullable

    /**
     * Makes a surface show exactly {@code value} while disturbing the others as little as it can:
     * it stays on (or returns to) Global when Global already gives that number, and detaches only when
     * it genuinely cannot. For callers restoring a remembered per-surface picture - wallpaper mode
     * - where some surfaces agreed and some did not.
     */
    public void setSurfaceValueExact(SurfaceSlot slot, SurfaceProperty property, int value) {
        LookGrid.Element element = cellElement(slot, property);
        if (element == null || !hasSurfaceProperty(slot, property))
            return;
        if (getSurfaceGlobalValue(property, PAGE_WALL) == value)
            lookGrid().clear(property.grid, element);
        else
            lookGrid().write(property.grid, element, toGrid(property, value));
    }

    /**
     * Writes the surface's own key regardless of the link, without changing it, on both halves.
     * Migration/undo.
     */
    public void setSurfaceRawValue(SurfaceSlot slot, SurfaceProperty property, int value) {
        writeSurfaceRaw(slot, property, value);
    }

    /** Detaches this one property from Global on both halves and gives it {@code value}. */
    public void detachSurfaceValue(SurfaceSlot slot, SurfaceProperty property, int value) {
        detachSurfaceValue(slot, property, PAGE_ALL, value);
    }

    /**
     * Detaches this one property from the half's Global on that half and gives it {@code value}: the
     * editor's drag path. PAGE_ALL, or a surface not held per half, detaches both.
     */
    public void detachSurfaceValue(SurfaceSlot slot, SurfaceProperty property,
                                   int pageId, int value) {
        writeSurfaceRaw(slot, property, pageId, value);
    }

    private void writeSurfaceRaw(SurfaceSlot slot, SurfaceProperty property, int value) {
        writeSurfaceRaw(slot, property, PAGE_ALL, value);
    }

    /**
     * Writes the element's own cell (ADR 0031: the same on every page, whatever {@code pageId}).
     * Margin, which has no element column, writes Global.
     */
    private void writeSurfaceRaw(SurfaceSlot slot, SurfaceProperty property,
                                 int pageId, int value) {
        if (!hasSurfaceProperty(slot, property))
            return;
        lookGrid().write(property.grid, cellElement(slot, property), toGrid(property, value));
    }

    /**
     * The preference key holding a surface's own value for a property, or null where the surface
     * has no such property. Public because the preset format names cells by these keys — a preset
     * carrying one is a detached override — and the presets need the same mapping to read them.
     */
    @Nullable
    public static String surfaceOverrideKey(SurfaceSlot slot, SurfaceProperty property) {
        if (!hadOwnKey(slot, property))
            return null;
        switch (slot) {
            case KEYBOARD:
                switch (property) {
                    case BLUR: return TERMUX_APP.KEY_IN_APP_KEYBOARD_BLUR_RADIUS;
                    case OPACITY: return TERMUX_APP.KEY_IN_APP_KEYBOARD_BACKGROUND_OPACITY;
                    case GRAIN: return TERMUX_APP.KEY_IN_APP_KEYBOARD_GRAIN;
                    case TINT: return TERMUX_APP.KEY_IN_APP_KEYBOARD_TINT_STRENGTH;
                    default: return TERMUX_APP.KEY_IN_APP_KEYBOARD_HORIZONTAL_INSET;
                }
            case STATUS:
                switch (property) {
                    case BLUR: return TERMUX_APP.KEY_STATUS_BAR_BLUR_RADIUS;
                    case OPACITY: return TERMUX_APP.KEY_STATUS_BAR_OPACITY;
                    case GRAIN: return TERMUX_APP.KEY_STATUS_BAR_GRAIN;
                    case TINT: return TERMUX_APP.KEY_STATUS_BAR_TINT_STRENGTH;
                    case CORNER_RADIUS: return TERMUX_APP.KEY_STATUS_BAR_CORNER_RADIUS;
                    default: return TERMUX_APP.KEY_STATUS_BAR_HORIZONTAL_INSET;
                }
            case CANVAS:
                switch (property) {
                    case BLUR: return TERMUX_APP.KEY_TERMINAL_GLASS_BLUR_RADIUS;
                    case GRAIN: return TERMUX_APP.KEY_TERMINAL_GLASS_GRAIN;
                    case TINT: return TERMUX_APP.KEY_TERMINAL_TINT_STRENGTH;
                    default: return TERMUX_APP.KEY_TERMINAL_BACKGROUND_OPACITY;
                }
            default:
                switch (property) {
                    case BLUR: return TERMUX_APP.KEY_EXTRAKEYS_BLUR_RADIUS;
                    case OPACITY: return TERMUX_APP.KEY_APP_BAR_OPACITY;
                    case GRAIN: return TERMUX_APP.KEY_DOCK_GLASS_GRAIN;
                    case TINT: return TERMUX_APP.KEY_DOCK_TINT_STRENGTH;
                    case CORNER_RADIUS: return TERMUX_APP.KEY_APP_LAUNCHER_DOCK_CORNER_RADIUS;
                    default: return TERMUX_APP.KEY_DOCK_HORIZONTAL_INSET;
                }
        }
    }

    // ------------------------------------------------------------------ surface inheritance
    //
    // Five properties are shared across the surfaces. Each (surface, property) pair either follows
    // the Global value or holds its own override, and the resolution runs here rather than at the
    // call sites: every existing getter below already returns the resolved number, so the whole
    // render pipeline sees the right value without knowing inheritance exists. Only the editor
    // reaches for the raw halves.

    /** The surfaces that can carry an override. Sessions is deliberately not one: it is not glass. */
    public enum SurfaceSlot {
        DOCK("dock", LookGrid.Element.DOCK), KEYBOARD("keyboard", LookGrid.Element.KEYBOARD),
        STATUS("status", LookGrid.Element.STATUS), CANVAS("canvas", LookGrid.Element.TERMINAL),
        WIDGETS("widgets", LookGrid.Element.WIDGETS), SHEETS("sheets", LookGrid.Element.SHEETS);

        public final String key;
        /** The grid's element this surface is (ADR 0017). */
        @NonNull public final LookGrid.Element element;
        SurfaceSlot(String key, @NonNull LookGrid.Element element) {
            this.key = key;
            this.element = element;
        }
    }

    /**
     * Whether a property's value is held per half: the glass numbers, blur, opacity, grain and
     * tint. Corners and margin are the chrome's shape, which stays one for both halves (ADR 0013
     * §4, the layout's own reading of Corners and Margin).
     */
    public static boolean isPerPageProperty(@NonNull SurfaceProperty property) {
        return property == SurfaceProperty.BLUR || property == SurfaceProperty.OPACITY
            || property == SurfaceProperty.GRAIN || property == SurfaceProperty.TINT;
    }

    /**
     * Whether a surface's own value for a property is held per half. The canvas is the terminal's,
     * which only the Terminal has, so it holds one value and reads the Terminal's Global.
     */
    public static boolean isPerPage(@NonNull SurfaceSlot slot, @NonNull SurfaceProperty property) {
        return slot != SurfaceSlot.CANVAS && isPerPageProperty(property)
            && hadOwnKey(slot, property);
    }

    /** A look read or written for the wall itself: Global, whose keys are the plain ones. */
    public static final int PAGE_WALL = -1;

    /**
     * No page named: the plain keys on a read, and on a write the plain key with every page's own
     * value of it dropped, so the number shows on all pages.
     */
    public static final int PAGE_ALL = -2;

    /** The Terminal page's id as the app last told these preferences; -1 when it has none. */
    private static volatile int sTerminalPageId = -1;

    /**
     * The Terminal page's id, for the readers that name no page (the settings screens, which
     * answer the terminal's look); {@link #PAGE_WALL} while none is known. A caller that knows
     * its page passes that page's id instead.
     */
    public static int terminalPageId() {
        return sTerminalPageId;
    }

    /** Whether the Terminal page is one the preferences know (so it can hold its own values). */
    public static boolean hasTerminalPage() {
        return sTerminalPageId >= 0;
    }

    /** Tells the preferences which page the Terminal is (ADR 0015); -1 for none. */
    public static void setTerminalPageId(int pageId) {
        sTerminalPageId = pageId;
    }

    /**
     * The key a page's value of {@code key} lives under (ADR 0015 §6). The wall ({@code pageId}
     * below 0) is the plain key; so is any key a page may not hold its own value of; a key a page
     * may ({@link PageLookKeys#DETACHABLE}) is {@code <key>@<pageId>}, which holds a value only
     * once one was written there. Public because the preset format names it.
     */
    @NonNull
    public static String surfacePageKey(@NonNull String key, int pageId) {
        if (pageId >= 0 && PageLookKeys.DETACHABLE.contains(key))
            return PageLookKeys.pageKey(key, pageId);
        return key;
    }

    /** The shared properties. Not every slot has every one - see {@link #hasSurfaceProperty}. */
    public enum SurfaceProperty {
        BLUR("blur", TERMUX_APP.KEY_SURFACE_GLOBAL_BLUR, TERMUX_APP.DEFAULT_SURFACE_GLOBAL_BLUR,
            LookGrid.Property.FROST),
        OPACITY("opacity", TERMUX_APP.KEY_SURFACE_GLOBAL_OPACITY, TERMUX_APP.DEFAULT_SURFACE_GLOBAL_OPACITY,
            LookGrid.Property.OPACITY),
        GRAIN("grain", TERMUX_APP.KEY_SURFACE_GLOBAL_GRAIN, TERMUX_APP.DEFAULT_SURFACE_GLOBAL_GRAIN,
            LookGrid.Property.GRAIN),
        TINT("tint", TERMUX_APP.KEY_SURFACE_GLOBAL_TINT, TERMUX_APP.DEFAULT_SURFACE_GLOBAL_TINT,
            LookGrid.Property.TINT),
        CORNER_RADIUS("corner_radius", TERMUX_APP.KEY_SURFACE_GLOBAL_CORNER_RADIUS,
            TERMUX_APP.DEFAULT_SURFACE_GLOBAL_CORNER_RADIUS, LookGrid.Property.CORNERS),
        SIDE_GAP("side_gap", TERMUX_APP.KEY_SURFACE_GLOBAL_SIDE_GAP, TERMUX_APP.DEFAULT_SURFACE_GLOBAL_SIDE_GAP,
            LookGrid.Property.MARGIN);

        public final String key;
        /** The old preference key of the shared Global value (presets and the upgrade name it). */
        public final String globalKey;
        public final int globalDefault;
        /** The grid's property; blur is held as its Frost stop. */
        @NonNull public final LookGrid.Property grid;

        SurfaceProperty(String key, String globalKey, int globalDefault, @NonNull LookGrid.Property grid) {
            this.key = key;
            this.globalKey = globalKey;
            this.globalDefault = globalDefault;
            this.grid = grid;
        }

        /** The property whose Global value a preference key holds, or null for any other key. */
        @Nullable
        public static SurfaceProperty forGlobalKey(@Nullable String key) {
            for (SurfaceProperty property : values()) {
                if (property.globalKey.equals(key))
                    return property;
            }
            return null;
        }
    }

    /**
     * Whether a property is real for a slot. The keyboard's capsule is cut from the same glass as
     * the dock's, so it has no corner radius of its own (it wears the dock's); the terminal canvas
     * has no capsule radius and no screen edge gap. Showing an inherited row for one of these would
     * display a number controlling nothing.
     */
    public static boolean hasSurfaceProperty(SurfaceSlot slot, SurfaceProperty property) {
        return property != SurfaceProperty.SIDE_GAP || slot == SurfaceSlot.DOCK
            || slot == SurfaceSlot.KEYBOARD || slot == SurfaceSlot.STATUS;
    }

    /** Whether the old store had a key of a surface's own for a property (presets name it). */
    private static boolean hadOwnKey(SurfaceSlot slot, SurfaceProperty property) {
        switch (slot) {
            case KEYBOARD:
                return property != SurfaceProperty.CORNER_RADIUS;
            case CANVAS:
                return property == SurfaceProperty.BLUR || property == SurfaceProperty.OPACITY
                    || property == SurfaceProperty.GRAIN || property == SurfaceProperty.TINT;
            case DOCK:
            case STATUS:
                return true;
            default:
                return false;
        }
    }

    /**
     * Corners and side gap are one value each since the Style rework: the per-surface overrides
     * (DOCK, KEYBOARD, STATUS, CANVAS) are retired, so every surface reads Global for them whatever
     * a stale flag says. {@link #migrateLayoutStyle()} deletes the old keys.
     */


    /** True while this surface still follows the Terminal's Global for this property. */
    public boolean isSurfaceInheriting(SurfaceSlot slot, SurfaceProperty property) {
        return isSurfaceInheriting(slot, property, sTerminalPageId);
    }

    /** True while this surface still follows the half's Global for this property on that half. */
    public boolean isSurfaceInheriting(SurfaceSlot slot, SurfaceProperty property,
                                       int pageId) {
        LookGrid.Element element = cellElement(slot, property);
        if (element == null || !hasSurfaceProperty(slot, property))
            return true;
        return !lookGrid().holdsOwn(property.grid, element);
    }

    /** Links or unlinks the surface on both halves: the shared flag, with either half's dropped. */
    public void setSurfaceInheriting(SurfaceSlot slot, SurfaceProperty property, boolean inherit) {
        setSurfaceInheriting(slot, property, PAGE_ALL, inherit);
    }

    /**
     * Links or unlinks the surface on one half; PAGE_ALL (or a surface whose value is not held
     * per half) writes both, as {@link #setSurfaceInheriting(SurfaceSlot, SurfaceProperty, boolean)}.
     */
    public void setSurfaceInheriting(SurfaceSlot slot, SurfaceProperty property,
                                     int pageId, boolean inherit) {
        LookGrid.Element element = cellElement(slot, property);
        if (element == null || !hasSurfaceProperty(slot, property))
            return;
        LookGrid grid = lookGrid();
        if (inherit) {
            grid.clear(property.grid, element);
        } else if (!grid.has(property.grid, element)) {
            grid.write(property.grid, element, grid.value(property.grid, element));
        }
    }

    /** How many properties this surface has detached from Global - the editor's tab badge. */
    public int surfaceOverrideCount(SurfaceSlot slot) {
        return surfaceOverrideCount(slot, sTerminalPageId);
    }

    /** How many properties this surface has detached from the half's Global on that half. */
    public int surfaceOverrideCount(SurfaceSlot slot, int pageId) {
        int count = 0;
        for (SurfaceProperty property : SurfaceProperty.values()) {
            if (hasSurfaceProperty(slot, property) && !isSurfaceInheriting(slot, property, pageId))
                count++;
        }
        return count;
    }

    /** Puts every property of a surface back on Global, on both halves. */
    public void reattachSurface(SurfaceSlot slot) {
        for (SurfaceProperty property : SurfaceProperty.values())
            setSurfaceInheriting(slot, property, true);
    }

    /**
     * The editor's Reset on one half: every property of the surface back on that half's Look
     * (its Global). The other half keeps what it has. A surface not held per half resets on both.
     */
    public void resetSurfaceToLook(@NonNull SurfaceSlot slot, int pageId) {
        for (SurfaceProperty property : SurfaceProperty.values())
            setSurfaceInheriting(slot, property, pageId, true);
    }

    /** The Terminal's Global value for a property, before any surface's clamp is applied to it. */
    public int getSurfaceGlobalValue(SurfaceProperty property) {
        return getSurfaceGlobalValue(property, sTerminalPageId);
    }

    /** A half's Global value: its own once written, the shared one until then. */
    public int getSurfaceGlobalValue(SurfaceProperty property, int pageId) {
        int one = oneStoreValue(property);
        if (one != NOT_ONE_STORE) return one;
        // Global has no page of its own in this wave (as before the grid: the Global keys were never
        // page keys), so every page reads the wall's.
        return fromGrid(property, lookGrid().value(property.grid, null));
    }

    /** Sets Global on both halves: the shared key, with either half's own dropped. */
    public void setSurfaceGlobalValue(SurfaceProperty property, int value) {
        if (writeOneStore(property, value)) return;
        lookGrid().write(property.grid, null, toGrid(property, value));
    }

    /** Sets one half's Global; PAGE_ALL, or a property not held per half, sets both. */
    public void setSurfaceGlobalValue(SurfaceProperty property, int pageId, int value) {
        setSurfaceGlobalValue(property, value);
    }

    /** The material family a half's Global triple was last set from. */
    @NonNull
    public String getSurfaceMaterial(int pageId) {
        String key = TERMUX_APP.KEY_SURFACE_MATERIAL;
        if (pageId > PAGE_ALL && containsKey(surfacePageKey(key, pageId)))
            key = surfacePageKey(key, pageId);
        return SharedPreferenceUtils.getString(mSharedPreferences, key,
            TERMUX_APP.DEFAULT_SURFACE_MATERIAL, true);
    }

    public void setSurfaceMaterial(@Nullable String material) {
        setSurfaceMaterial(PAGE_ALL, material);
    }

    /** Sets one half's material family; PAGE_ALL sets all. */
    public void setSurfaceMaterial(int pageId, @Nullable String material) {
        String value = material == null ? TERMUX_APP.DEFAULT_SURFACE_MATERIAL : material;
        String key = TERMUX_APP.KEY_SURFACE_MATERIAL;
        if (pageId > PAGE_ALL) {
            SharedPreferenceUtils.setString(mSharedPreferences, surfacePageKey(key, pageId), value,
                false);
            return;
        }
        if (mSharedPreferences == null) return;
        SharedPreferences.Editor editor = mSharedPreferences.edit().putString(key, value);
        removePageKeys(editor, key);
        editor.apply();
    }

    /** Where on the family's curve a half's Global triple was last set. 0..100. */
    public int getSurfaceMaterialIntensity(int pageId) {
        int intensity = readPageInt(TERMUX_APP.KEY_SURFACE_MATERIAL_INTENSITY, pageId,
            TERMUX_APP.DEFAULT_SURFACE_MATERIAL_INTENSITY);
        return Math.max(0, Math.min(100, intensity));
    }

    public void setSurfaceMaterialIntensity(int intensity) {
        setSurfaceMaterialIntensity(PAGE_ALL, intensity);
    }

    /** Sets one half's point on the family's curve; PAGE_ALL sets all. */
    public void setSurfaceMaterialIntensity(int pageId, int intensity) {
        int value = Math.max(0, Math.min(100, intensity));
        if (pageId > PAGE_ALL)
            SharedPreferenceUtils.setInt(mSharedPreferences,
                surfacePageKey(TERMUX_APP.KEY_SURFACE_MATERIAL_INTENSITY, pageId), value, false);
        else
            writeSharedInt(TERMUX_APP.KEY_SURFACE_MATERIAL_INTENSITY, value);
    }

    // ---- the half keys' plumbing

    private boolean containsKey(@NonNull String key) {
        return mSharedPreferences != null && reads().contains(key);
    }

    /** {@code key}'s value for a half: the half's own once written, else the shared one. */
    private int readPageInt(@NonNull String key, int pageId, int defaultValue) {
        if (pageId > PAGE_ALL && containsKey(surfacePageKey(key, pageId)))
            key = surfacePageKey(key, pageId);
        return SharedPreferenceUtils.getInt(mSharedPreferences, key, defaultValue);
    }

    /** Writes the shared key and drops both halves' own, in one editor: "both halves". */
    private void writeSharedInt(@NonNull String key, int value) {
        if (mSharedPreferences == null) return;
        SharedPreferences.Editor editor = mSharedPreferences.edit().putInt(key, value);
        removePageKeys(editor, key);
        editor.apply();
    }

    /** Drops every page's own value of {@code key} (PAGE_ALL: the number shows on all pages). */
    private void removePageKeys(@NonNull SharedPreferences.Editor editor, @NonNull String key) {
        if (mSharedPreferences == null || !PageLookKeys.everHeld().contains(key)) return;
        String prefix = key + PageLookKeys.PAGE_SEPARATOR;
        for (String stored : reads().getAll().keySet()) {
            if (stored.startsWith(prefix) && isPageId(stored, prefix.length()))
                editor.remove(stored);
        }
    }

    private static boolean isPageId(@NonNull String key, int from) {
        if (from >= key.length()) return false;
        for (int i = from; i < key.length(); i++) {
            if (!Character.isDigit(key.charAt(i))) return false;
        }
        return true;
    }

    /** The glass tint colour a preset chose; {@code scheme} unless it named another that we know. */
    @NonNull
    public String getSurfaceGlassTint() {
        return knownOrDefault(TERMUX_APP.KEY_SURFACE_GLASS_TINT, TERMUX_APP.DEFAULT_SURFACE_GLASS_TINT,
            TERMUX_APP.GLASS_TINT_SCHEME, TERMUX_APP.GLASS_TINT_OBSIDIAN,
            TERMUX_APP.GLASS_TINT_MATERIAL);
    }

    public void setSurfaceGlassTint(@Nullable String tint) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_SURFACE_GLASS_TINT,
            tint == null ? TERMUX_APP.DEFAULT_SURFACE_GLASS_TINT : tint, false);
    }

    /** The Global rim cell, which only {@code launcherctl look} writes now; {@code hairline} by default. */
    @NonNull
    public String getSurfaceGlassRim() {
        switch (lookGrid().value(LookGrid.Property.RIM, null)) {
            case LookGrid.RIM_GRADIENT: return TERMUX_APP.GLASS_RIM_GRADIENT;
            default: return TERMUX_APP.GLASS_RIM_HAIRLINE;
        }
    }

    /** The glass motion profile a preset chose; {@code classic} unless it named another we know. */
    @NonNull
    public String getSurfaceGlassMotion() {
        return knownOrDefault(TERMUX_APP.KEY_SURFACE_GLASS_MOTION,
            TERMUX_APP.DEFAULT_SURFACE_GLASS_MOTION,
            TERMUX_APP.GLASS_MOTION_CLASSIC, TERMUX_APP.GLASS_MOTION_MIST);
    }

    public void setSurfaceGlassMotion(@Nullable String motion) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_SURFACE_GLASS_MOTION,
            motion == null ? TERMUX_APP.DEFAULT_SURFACE_GLASS_MOTION : motion, false);
    }

    /** The accent the tint amount mixes in; {@code primary} unless another known one is stored. */
    @NonNull
    public String getSurfaceGlassTintHue() {
        switch (lookGrid().value(LookGrid.Property.TINT_HUE, null)) {
            case LookGrid.TINT_HUE_SECONDARY: return TERMUX_APP.GLASS_TINT_HUE_SECONDARY;
            case LookGrid.TINT_HUE_TERTIARY: return TERMUX_APP.GLASS_TINT_HUE_TERTIARY;
            default: return TERMUX_APP.GLASS_TINT_HUE_PRIMARY;
        }
    }

    /** Writes a known hue; anything else writes the default. */
    public void setSurfaceGlassTintHue(@Nullable String hue) {
        lookGrid().write(LookGrid.Property.TINT_HUE, null,
            LookGridMigration.tintHueOf(hue == null ? TERMUX_APP.DEFAULT_SURFACE_GLASS_TINT_HUE : hue));
    }

    /** The key Global's (null) or a surface's Glass slider position is stored under. */
    @NonNull
    public static String surfaceGlassPositionKey(@Nullable SurfaceSlot slot) {
        return slot == null ? TERMUX_APP.KEY_SURFACE_GLASS_POSITION
            : TERMUX_APP.KEY_SURFACE_GLASS_POSITION + "_" + slot.key;
    }

    /**
     * Where Global's (null) or a surface's Glass slider was left, clamped to 0..100, or -1 when
     * none is stored. See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_SURFACE_GLASS_POSITION}.
     */
    public int getSurfaceGlassPosition(@Nullable SurfaceSlot slot) {
        String key = surfaceGlassPositionKey(slot);
        if (mSharedPreferences == null || !reads().contains(key)) return -1;
        return DataUtils.clamp(SharedPreferenceUtils.getInt(mSharedPreferences, key, -1),
            TERMUX_APP.MIN_SURFACE_GLASS_POSITION, TERMUX_APP.MAX_SURFACE_GLASS_POSITION);
    }

    /** Stores a Glass slider position, clamped; a negative one forgets it. */
    public void setSurfaceGlassPosition(@Nullable SurfaceSlot slot, int value) {
        String key = surfaceGlassPositionKey(slot);
        if (value < 0) {
            if (mSharedPreferences != null) mSharedPreferences.edit().remove(key).apply();
            return;
        }
        SharedPreferenceUtils.setInt(mSharedPreferences, key, DataUtils.clamp(value,
            TERMUX_APP.MIN_SURFACE_GLASS_POSITION, TERMUX_APP.MAX_SURFACE_GLASS_POSITION), false);
    }

    /** See {@link TermuxPreferenceConstants.TERMUX_APP#KEY_SURFACE_GLASS_VIBRANCY}. Clamped. */
    public int getSurfaceGlassVibrancy() {
        return lookGrid().value(LookGrid.Property.VIBRANCY, null);
    }

    public void setSurfaceGlassVibrancy(int value) {
        lookGrid().write(LookGrid.Property.VIBRANCY, null, value);
    }

    /** A stored enum-like string if it is one of {@code known}, else the default. */
    @NonNull
    private String knownOrDefault(String key, String fallback, String... known) {
        String stored = SharedPreferenceUtils.getString(mSharedPreferences, key, fallback, true);
        for (String candidate : known)
            if (candidate.equals(stored)) return stored;
        return fallback;
    }

    /** The pinned Custom look, as stored JSON; empty until the user saves one. */
    @NonNull
    public String getSurfaceCustomPreset() {
        return SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_SURFACE_CUSTOM_PRESET, "", true);
    }

    public void setSurfaceCustomPreset(@Nullable String look) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_SURFACE_CUSTOM_PRESET,
            look == null ? "" : look, false);
    }

    /**
     * The number a surface should actually use: its own override when detached, Global otherwise.
     * Callers still apply their own clamp, so a Global value outside one surface's range (the
     * terminal's 48dp blur ceiling, say) narrows there instead of leaking.
     */
    /** The number a surface uses on one half: that half's link, Global and own value. */
    private int resolveSurfaceValue(SurfaceSlot slot, SurfaceProperty property,
                                    String overrideKey, int overrideDefault,
                                    int pageId) {
        return getSurfaceValue(slot, property, pageId);
    }

    /**
     * The number a surface uses on a half, before its own clamp: what its named getter answers for
     * that half. The crossing reads both halves' numbers with it. A slot without the property
     * answers the shipped value.
     */
    public int getSurfaceValue(@NonNull SurfaceSlot slot, @NonNull SurfaceProperty property,
                               int pageId) {
        // Corners and Margin have no own value on any surface: every one wears the one number.
        int one = oneStoreValue(property);
        if (one != NOT_ONE_STORE) return one;
        return fromGrid(property,
            lookGrid().value(property.grid, cellElement(slot, property)));
    }

    /**
     * The dp a stored -1 corner radius ("follow the style") stands for. This is the ONE place the
     * sentinel is resolved for display; the render paths keep their own px caps (half the surface
     * height) on top of it. Docked resolves to a straight edge whatever the slot - Docked has
     * always been square, and an upgrade must not quietly round it. Floating resolves to the
     * shared rounded-surface token, except the status surface, which shipped with its own larger
     * adaptive radius and keeps it. A null slot is any non-slot rounded surface (the drawer).
     */
    public static int resolveAutoCornerRadiusDp(@Nullable SurfaceSlot slot, boolean floating) {
        if (!floating)
            return 0;
        return slot == SurfaceSlot.STATUS
            ? TERMUX_APP.STATUS_AUTO_CORNER_RADIUS_MAX_DP
            : TERMUX_APP.DEFAULT_ROUNDED_SURFACE_CORNER_RADIUS_DP;
    }

    /** The surface's own stored number, ignoring inheritance. For the editor's detached rows. */
    public int getSurfaceOverrideValue(SurfaceSlot slot, SurfaceProperty property) {
        return getSurfaceOverrideValue(slot, property, sTerminalPageId);
    }

    /** The surface's own stored number on a half, ignoring inheritance. */
    public int getSurfaceOverrideValue(SurfaceSlot slot, SurfaceProperty property,
                                       int pageId) {
        return getSurfaceValue(slot, property, pageId);
    }

    /** The shipped value behind {@link #surfaceOverrideKey}, cell for cell. */
    private static int surfaceOverrideDefault(SurfaceSlot slot, SurfaceProperty property) {
        switch (slot) {
            case KEYBOARD:
                switch (property) {
                    case BLUR: return TERMUX_APP.DEFAULT_SURFACE_GLOBAL_BLUR;
                    case OPACITY: return TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_BACKGROUND_OPACITY;
                    case GRAIN: return TERMUX_APP.DEFAULT_SURFACE_GLOBAL_GRAIN;
                    case TINT: return TERMUX_APP.DEFAULT_SURFACE_GLOBAL_TINT;
                    default: return TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_HORIZONTAL_INSET;
                }
            case STATUS:
                switch (property) {
                    case BLUR: return TERMUX_APP.DEFAULT_STATUS_BAR_BLUR_RADIUS;
                    case OPACITY: return TERMUX_APP.DEFAULT_STATUS_BAR_OPACITY;
                    case GRAIN: return TERMUX_APP.DEFAULT_STATUS_BAR_GRAIN;
                    case TINT: return TERMUX_APP.DEFAULT_SURFACE_GLOBAL_TINT;
                    case CORNER_RADIUS: return TERMUX_APP.DEFAULT_STATUS_BAR_CORNER_RADIUS;
                    default: return TERMUX_APP.DEFAULT_SURFACE_HORIZONTAL_INSET;
                }
            case CANVAS:
                switch (property) {
                    case BLUR: return TERMUX_APP.DEFAULT_TERMINAL_GLASS_BLUR_RADIUS;
                    case GRAIN: return TERMUX_APP.DEFAULT_TERMINAL_GLASS_GRAIN;
                    case TINT: return TERMUX_APP.DEFAULT_SURFACE_GLOBAL_TINT;
                    default: return TERMUX_APP.DEFAULT_VALUE_TERMINAL_BACKGROUND_OPACITY;
                }
            default:
                switch (property) {
                    case BLUR: return TERMUX_APP.DEFAULT_VALUE_EXTRAKEYS_BLUR_RADIUS;
                    case OPACITY: return TERMUX_APP.DEFAULT_VALUE_APP_BAR_OPACITY;
                    case GRAIN: return TERMUX_APP.DEFAULT_VALUE_DOCK_GLASS_GRAIN;
                    case TINT: return TERMUX_APP.DEFAULT_SURFACE_GLOBAL_TINT;
                    case CORNER_RADIUS: return TERMUX_APP.DEFAULT_APP_LAUNCHER_DOCK_CORNER_RADIUS;
                    default: return TERMUX_APP.DEFAULT_SURFACE_HORIZONTAL_INSET;
                }
        }
    }

    /** What {@code getExtraKeysBlurRadius} answers for one page, a negative id for the wall (ADR 0015). */
    public int getExtraKeysBlurRadius(int pageId) {
        return DataUtils.clamp(resolveSurfaceValue(SurfaceSlot.DOCK, SurfaceProperty.BLUR,
            TERMUX_APP.KEY_EXTRAKEYS_BLUR_RADIUS, TERMUX_APP.DEFAULT_VALUE_EXTRAKEYS_BLUR_RADIUS, pageId), 0, 48);
    }

    public void setExtraKeysBlurRadius(int value) {
        writeSurfaceValue(SurfaceSlot.DOCK, SurfaceProperty.BLUR,
            TERMUX_APP.KEY_EXTRAKEYS_BLUR_RADIUS, DataUtils.clamp(value, 0, 48));
    }

    /** What {@code getDockGlassGrain} answers for one page, a negative id for the wall (ADR 0015). */
    public int getDockGlassGrain(int pageId) {
        return DataUtils.clamp(resolveSurfaceValue(SurfaceSlot.DOCK, SurfaceProperty.GRAIN,
            TERMUX_APP.KEY_DOCK_GLASS_GRAIN, TERMUX_APP.DEFAULT_VALUE_DOCK_GLASS_GRAIN, pageId), 0, 100);
    }

    public void setDockGlassGrain(int value) {
        writeSurfaceValue(SurfaceSlot.DOCK, SurfaceProperty.GRAIN,
            TERMUX_APP.KEY_DOCK_GLASS_GRAIN, DataUtils.clamp(value, 0, 100));
    }

    /**
     * Always on. The frame is what the glass rim, the pane inset and the help guide's boxes are
     * drawn against, so it is no longer a choice; the stored value is kept for old looks that
     * still carry the key, and ignored.
     */
    public boolean isTerminalBorderEnabled() {
        return true;
    }

    public void setTerminalBorderEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_BORDER_ENABLED, value, false);
    }

    /** What {@code getAppBarOpacity} answers for one page, a negative id for the wall (ADR 0015). */
    public int getAppBarOpacity(int pageId) {
        return DataUtils.clamp(resolveSurfaceValue(SurfaceSlot.DOCK, SurfaceProperty.OPACITY,
            TERMUX_APP.KEY_APP_BAR_OPACITY, TERMUX_APP.DEFAULT_VALUE_APP_BAR_OPACITY, pageId), 0, 100);
    }

    public void setAppBarOpacity(int value) {
        int clamped = DataUtils.clamp(value, 0, 100);
        writeSurfaceValue(SurfaceSlot.DOCK, SurfaceProperty.OPACITY,
            TERMUX_APP.KEY_APP_BAR_OPACITY, clamped);
        if (isUseSystemWallpaperEnabled()) {
            setWallpaperEnabledAppBarOpacity(clamped);
        }
    }

    public int getWallpaperEnabledTerminalBackgroundOpacity() {
        int opacity = SharedPreferenceUtils.getInt(
            mSharedPreferences,
            TERMUX_APP.KEY_WALLPAPER_ENABLED_TERMINAL_BACKGROUND_OPACITY,
            TERMUX_APP.DEFAULT_VALUE_WALLPAPER_ENABLED_TERMINAL_BACKGROUND_OPACITY
        );
        return DataUtils.clamp(opacity, 0, 100);
    }

    public void setWallpaperEnabledTerminalBackgroundOpacity(int value) {
        SharedPreferenceUtils.setInt(
            mSharedPreferences,
            TERMUX_APP.KEY_WALLPAPER_ENABLED_TERMINAL_BACKGROUND_OPACITY,
            DataUtils.clamp(value, 0, 100),
            false
        );
    }

    public int getWallpaperEnabledAppBarOpacity() {
        int opacity = SharedPreferenceUtils.getInt(
            mSharedPreferences,
            TERMUX_APP.KEY_WALLPAPER_ENABLED_APP_BAR_OPACITY,
            TERMUX_APP.DEFAULT_VALUE_WALLPAPER_ENABLED_APP_BAR_OPACITY
        );
        return DataUtils.clamp(opacity, 0, 100);
    }

    public void setWallpaperEnabledAppBarOpacity(int value) {
        SharedPreferenceUtils.setInt(
            mSharedPreferences,
            TERMUX_APP.KEY_WALLPAPER_ENABLED_APP_BAR_OPACITY,
            DataUtils.clamp(value, 0, 100),
            false
        );
    }

    public int getWallpaperEnabledExtraKeysBlurRadius() {
        int radius = SharedPreferenceUtils.getInt(
            mSharedPreferences,
            TERMUX_APP.KEY_WALLPAPER_ENABLED_EXTRAKEYS_BLUR_RADIUS,
            TERMUX_APP.DEFAULT_VALUE_WALLPAPER_ENABLED_EXTRAKEYS_BLUR_RADIUS
        );
        return Math.max(radius, 0);
    }

    public void setWallpaperEnabledExtraKeysBlurRadius(int value) {
        SharedPreferenceUtils.setInt(
            mSharedPreferences,
            TERMUX_APP.KEY_WALLPAPER_ENABLED_EXTRAKEYS_BLUR_RADIUS,
            Math.max(value, 0),
            false
        );
    }

    public int getManagedWallpaperSystemId() {
        return SharedPreferenceUtils.getInt(
            mSharedPreferences,
            TERMUX_APP.KEY_MANAGED_WALLPAPER_SYSTEM_ID,
            TERMUX_APP.DEFAULT_VALUE_MANAGED_WALLPAPER_SYSTEM_ID
        );
    }

    public void setManagedWallpaperSystemId(int value) {
        SharedPreferenceUtils.setInt(
            mSharedPreferences,
            TERMUX_APP.KEY_MANAGED_WALLPAPER_SYSTEM_ID,
            value,
            false
        );
    }

    /** Whether the launcher's wallpaper is its own picture, not the phone's; see {@code KEY_WALLPAPER_APP_ONLY}. */
    public boolean isWallpaperAppOnly() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_WALLPAPER_APP_ONLY,
            TERMUX_APP.DEFAULT_VALUE_WALLPAPER_APP_ONLY);
    }

    public void setWallpaperAppOnly(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_WALLPAPER_APP_ONLY, value, false);
    }

    /** The app-only picture's Material seed; see {@code KEY_WALLPAPER_APP_ONLY_SEED}. */
    public int getWallpaperAppOnlySeed() {
        return SharedPreferenceUtils.getInt(mSharedPreferences, TERMUX_APP.KEY_WALLPAPER_APP_ONLY_SEED,
            TERMUX_APP.DEFAULT_VALUE_WALLPAPER_APP_ONLY_SEED);
    }

    /** The picture the seed was taken from; see {@code KEY_WALLPAPER_APP_ONLY_SEED_STAMP}. */
    public long getWallpaperAppOnlySeedStamp() {
        return SharedPreferenceUtils.getLong(mSharedPreferences, TERMUX_APP.KEY_WALLPAPER_APP_ONLY_SEED_STAMP,
            TERMUX_APP.DEFAULT_VALUE_WALLPAPER_APP_ONLY_SEED_STAMP);
    }

    /** Stores a seed with the stamp of the picture it was taken from, the two together. */
    public void setWallpaperAppOnlySeed(int seed, long stamp) {
        mSharedPreferences.edit()
            .putInt(TERMUX_APP.KEY_WALLPAPER_APP_ONLY_SEED, seed)
            .putLong(TERMUX_APP.KEY_WALLPAPER_APP_ONLY_SEED_STAMP, stamp)
            .apply();
    }

    /**
     * Writes the app-only mark, the system id and the seed with its stamp in one synchronous
     * edit; true when it reached the file. For a caller that drops its recovery data next.
     */
    public boolean commitWallpaperAppOnlyState(boolean appOnly, int systemId, int seed, long stamp) {
        if (mSharedPreferences == null) return false;
        return mSharedPreferences.edit()
            .putInt(TERMUX_APP.KEY_MANAGED_WALLPAPER_SYSTEM_ID, systemId)
            .putInt(TERMUX_APP.KEY_WALLPAPER_APP_ONLY_SEED, seed)
            .putLong(TERMUX_APP.KEY_WALLPAPER_APP_ONLY_SEED_STAMP, stamp)
            .putBoolean(TERMUX_APP.KEY_WALLPAPER_APP_ONLY, appOnly)
            .commit();
    }

    /** The picker's remembered "Also set as phone wallpaper". */
    public boolean isWallpaperAlsoSetPhone() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_WALLPAPER_ALSO_SET_PHONE,
            TERMUX_APP.DEFAULT_VALUE_WALLPAPER_ALSO_SET_PHONE);
    }

    public void setWallpaperAlsoSetPhone(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_WALLPAPER_ALSO_SET_PHONE, value, false);
    }

    public int getManagedWallpaperLockId() {
        return SharedPreferenceUtils.getInt(
            mSharedPreferences,
            TERMUX_APP.KEY_MANAGED_WALLPAPER_LOCK_ID,
            TERMUX_APP.DEFAULT_VALUE_MANAGED_WALLPAPER_LOCK_ID
        );
    }

    public void setManagedWallpaperLockId(int value) {
        SharedPreferenceUtils.setInt(
            mSharedPreferences,
            TERMUX_APP.KEY_MANAGED_WALLPAPER_LOCK_ID,
            value,
            false
        );
    }
    
    /**
     * The Lock wallpaper slot, normalised: {@code same_as_home} (default, and for anything
     * unreadable) or {@code photo}.
     */
    @androidx.annotation.NonNull
    public String getWallpaperLockChoice() {
        return normaliseWallpaperLockChoice(SharedPreferenceUtils.getString(mSharedPreferences,
            TERMUX_APP.KEY_WALLPAPER_LOCK_CHOICE, TERMUX_APP.DEFAULT_VALUE_WALLPAPER_LOCK_CHOICE, true));
    }

    /** Stores the Lock slot; anything {@link #getWallpaperLockChoice} would not read back is stored as the default. */
    public void setWallpaperLockChoice(@Nullable String choice) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_WALLPAPER_LOCK_CHOICE,
            normaliseWallpaperLockChoice(choice), false);
    }

    @androidx.annotation.NonNull
    public static String normaliseWallpaperLockChoice(@Nullable String choice) {
        if (choice == null) return TERMUX_APP.DEFAULT_VALUE_WALLPAPER_LOCK_CHOICE;
        String c = choice.trim();
        if (TERMUX_APP.VALUE_WALLPAPER_LOCK_PHOTO.equals(c)) return c;
        return TERMUX_APP.DEFAULT_VALUE_WALLPAPER_LOCK_CHOICE;
    }

    public boolean isTerminalDynamicColorsEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_DYNAMIC_COLORS_ENABLED, TERMUX_APP.DEFAULT_VALUE_TERMINAL_DYNAMIC_COLORS_ENABLED);
    }

    public boolean isMotionLogEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_MOTION_LOG_ENABLED, TERMUX_APP.DEFAULT_VALUE_MOTION_LOG_ENABLED);
    }

    public void setMotionLogEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_MOTION_LOG_ENABLED, value, false);
    }

    /** The page bar's glass as stored, "concave" or "well"; the caller parses and defaults it. */
    @NonNull
    public String getPageBarGlassStyle() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_PAGE_BAR_GLASS_STYLE,
            TERMUX_APP.DEFAULT_VALUE_PAGE_BAR_GLASS_STYLE, true);
    }

    public void setPageBarGlassStyle(@NonNull String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_PAGE_BAR_GLASS_STYLE, value, false);
    }

    public void setTerminalDynamicColorsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_DYNAMIC_COLORS_ENABLED, value, false);
    }

    @NonNull
    public TerminalContrastLevel getTerminalContrastLevel() {
        SettingDeclaration contrast = SettingDeclarations.TERMINAL_CONTRAST;
        return TerminalContrastLevel.from(contrast.storedChoiceOrDefault(
            SharedPreferenceUtils.getString(mSharedPreferences, contrast.key,
                contrast.defaultStoredChoice(), true)));
    }

    public void setTerminalContrastLevel(@Nullable String value) {
        TerminalContrastLevel level = TerminalContrastLevel.from(value == null ? "" : value);
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_CONTRAST_LEVEL,
            level.value, false);
    }

    public boolean isAdaptiveLegibility() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_ADAPTIVE_LEGIBILITY,
            TERMUX_APP.DEFAULT_VALUE_ADAPTIVE_LEGIBILITY);
    }

    public void setAdaptiveLegibility(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_ADAPTIVE_LEGIBILITY, value, false);
    }

    /** The shipped theme templates the user has turned on, by template id. */
    @NonNull
    public java.util.Set<String> getThemeTemplatesEnabled() {
        java.util.Set<String> enabled = SharedPreferenceUtils.getStringSet(mSharedPreferences,
            TERMUX_APP.KEY_THEME_TEMPLATES_ENABLED, java.util.Collections.emptySet());
        // Copied out: the set a SharedPreferences hands back must not be modified, and callers pass
        // it straight to a preference dialog that will.
        return enabled == null ? new java.util.LinkedHashSet<>() : new java.util.LinkedHashSet<>(enabled);
    }

    public void setThemeTemplatesEnabled(@Nullable java.util.Set<String> value) {
        SharedPreferenceUtils.setStringSet(mSharedPreferences, TERMUX_APP.KEY_THEME_TEMPLATES_ENABLED,
            value == null ? java.util.Collections.emptySet() : new java.util.LinkedHashSet<>(value), false);
    }

    public boolean arePluginErrorNotificationsEnabled(boolean readFromFile) {
        if (readFromFile)
            return SharedPreferenceUtils.getBoolean(mMultiProcessSharedPreferences, TERMUX_APP.KEY_PLUGIN_ERROR_NOTIFICATIONS_ENABLED, TERMUX_APP.DEFAULT_VALUE_PLUGIN_ERROR_NOTIFICATIONS_ENABLED);
        else
            return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_PLUGIN_ERROR_NOTIFICATIONS_ENABLED, TERMUX_APP.DEFAULT_VALUE_PLUGIN_ERROR_NOTIFICATIONS_ENABLED);
    }

    public void setPluginErrorNotificationsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_PLUGIN_ERROR_NOTIFICATIONS_ENABLED, value, false);
    }

    public boolean areCrashReportNotificationsEnabled(boolean readFromFile) {
        if (readFromFile)
            return SharedPreferenceUtils.getBoolean(mMultiProcessSharedPreferences, TERMUX_APP.KEY_CRASH_REPORT_NOTIFICATIONS_ENABLED, TERMUX_APP.DEFAULT_VALUE_CRASH_REPORT_NOTIFICATIONS_ENABLED);
        else
            return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_CRASH_REPORT_NOTIFICATIONS_ENABLED, TERMUX_APP.DEFAULT_VALUE_CRASH_REPORT_NOTIFICATIONS_ENABLED);
    }

    public void setCrashReportNotificationsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_CRASH_REPORT_NOTIFICATIONS_ENABLED, value, false);
    }

    /** The first-boot tour run the user has finished, or 0. */
    public int getFirstBootTourCompletedVersion() {
        return SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_FIRST_BOOT_TOUR_COMPLETED_VERSION,
            TERMUX_APP.DEFAULT_FIRST_BOOT_TOUR_COMPLETED_VERSION);
    }

    public void setFirstBootTourCompletedVersion(int version) {
        SharedPreferenceUtils.setInt(mSharedPreferences,
            TERMUX_APP.KEY_FIRST_BOOT_TOUR_COMPLETED_VERSION, version, true);
    }

    /** The setup wizard version the user has finished or skipped, or 0. */
    public int getSetupWizardVersion() {
        return SharedPreferenceUtils.getInt(mSharedPreferences,
            TERMUX_APP.KEY_SETUP_WIZARD_VERSION, TERMUX_APP.DEFAULT_SETUP_WIZARD_VERSION);
    }

    public void setSetupWizardVersion(int version) {
        SharedPreferenceUtils.setInt(mSharedPreferences,
            TERMUX_APP.KEY_SETUP_WIZARD_VERSION, version, true);
    }

    /** Whether Use as was ever stored: false on an install that never chose. */
    public boolean isUseAsStored() {
        return mSharedPreferences != null && reads().contains(TERMUX_APP.KEY_USE_AS);
    }

    /** Whether the Appearance editor's theme hint has been dismissed for good. */
    public boolean isAppearanceThemeHintSeen() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APPEARANCE_THEME_HINT_SEEN, TERMUX_APP.DEFAULT_APPEARANCE_THEME_HINT_SEEN);
    }

    public void setAppearanceThemeHintSeen(boolean seen) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_APPEARANCE_THEME_HINT_SEEN, seen, true);
    }

    public boolean isLauncherCtlRootRebootEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences,
            TERMUX_APP.KEY_LAUNCHERCTL_ROOT_REBOOT, TERMUX_APP.DEFAULT_LAUNCHERCTL_ROOT_REBOOT);
    }

    public void setLauncherCtlRootRebootEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences,
            TERMUX_APP.KEY_LAUNCHERCTL_ROOT_REBOOT, value, false);
    }
}
