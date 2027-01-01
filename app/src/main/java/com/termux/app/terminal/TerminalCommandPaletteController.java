package com.termux.app.terminal;

import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;

import com.termux.app.haptics.Haptics;
import com.termux.app.notice.AppNotice;
import com.termux.R;
import com.termux.app.Spring;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherUsageStatsStore;
import com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler;
import com.termux.launcherctl.LauncherToolRegistry;
import com.termux.shared.logger.Logger;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import juloo.keyboard2.KeyValue;

/**
 * The command palette: one in-activity overlay, opened by every door, that finds apps, windows,
 * contacts and registry actions and runs them ({@link TerminalActionDispatcher}, or the place's
 * own host, {@link CommandPaletteTrmxHost}). It floats on a card of its own above the Dock and
 * the keys, wearing the glass the host gives it ({@link CommandPaletteGlass}), or a glass of its
 * own before the look is up.
 *
 * <p>It is deliberately not a {@code Dialog}. A dialog window takes focus, which summons the
 * system IME — the very thing the fork suppresses while the in-app keyboard is up. Instead the
 * palette is a view inside the activity and never asks for input focus: it reads typing by
 * claiming resolved key values in the keyboard's own pipeline
 * ({@link TerminalKeyEventHandler.KeyValueInterceptor}) before they reach the terminal, and
 * hardware strokes through {@link #handleHardwareKey}. No IME is ever involved.
 *
 * <p>The motion reuses {@link Spring}
 * — the dock plank's integrator, constants and reduce-motion rule — on two channels: one for the
 * sprout from the space bar, one for the bottom-anchored height so result-count changes glide
 * without the bottom edge drifting.
 */
public final class TerminalCommandPaletteController
    implements Choreographer.FrameCallback, CommandPaletteView.Callbacks,
    TerminalKeyEventHandler.KeyValueInterceptor {

    /**
     * What the palette needs from the activity it lives in: its context, its views, the in-app
     * keyboard it sprouts from, the planes it yields to, the sessions it lists, the glass and shape
     * it wears, and the few things only an activity can do.
     */
    public interface Host extends com.termux.app.chrome.PanelBackdrop.GlassBlur {
        // ---------------------------------------------------------- context and resources

        /** The activity's own context: strings, resources, notices, stores. */
        @NonNull Context context();

        // ---------------------------------------------------------- views

        @Nullable <T extends View> T findView(int viewId);

        // ---------------------------------------------------------- keyboard

        @Nullable com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard inAppKeyboard();

        /**
         * How far the bottom stack is still drawn below its settled place by the keyboard's
         * reveal alone (the reveal's share, not the system IME's lift); 0 when settled.
         */
        default float dockedKeyboardTravelPx() {
            return 0f;
        }

        /** The in-app keyboard's space bar on screen; false when the keyboard is hidden. */
        boolean inAppKeyboardSpaceBarRect(@NonNull Rect out);

        boolean isInAppKeyboardEnabled();

        @NonNull List<String> inAppKeyboardLayoutRing();

        @NonNull String activeInAppKeyboardLayoutId();

        /** Claims (or releases) the in-app keyboard's single interceptor slot for the palette. */
        void setCommandPaletteInterceptorActive(boolean active);

        /** The palette settled shut and its host is hidden: what counts the open layers counts again. */
        default void onPaletteSettledShut() {}

        // ---------------------------------------------------------- other sheets

        /** Shuts the app drawer without animating, building it if it was never built. */
        void closeAppDrawerImmediate();

        /** Dismisses every sheet on the terminal sheet plane. */
        void dismissTerminalSheets();

        /**
         * Asks {@code title} ({@code message} may be empty) on a confirm card a layer above the
         * rest; {@code confirmLabel} runs {@code onConfirm}, anything else runs nothing.
         */
        void confirm(@NonNull String title, @NonNull String message, @NonNull String confirmLabel,
                     @NonNull Runnable onConfirm);

        // ---------------------------------------------------------- sessions

        @Nullable com.termux.terminal.TerminalSession currentSession();

        // ---------------------------------------------------------- glass and shape

        /** Wallpaper frost for the palette's glass; true when the frost stands in for the blur. */
        boolean applyCommandPaletteWallpaperFrost(@NonNull ImageView frost);

        /**
         * The stored wallpaper frame for the palette's glass at {@code blurDp}, for a panel the
         * glass service has not granted Live; true when it was laid. Trmx's: Global's blur.
         */
        default boolean applyCommandPaletteWallpaperFrost(@NonNull ImageView frost, int blurDp) {
            return applyCommandPaletteWallpaperFrost(frost);
        }

        /** The Menus and dialogs surface's Corners, as stored (dp; -1 follows the style). */
        int commandPaletteCornersDp();

        /** Whether chrome is in the Floating style rather than Docked. */
        boolean isFloatingStyle();

        /** Row-level haptic ticks, shared with the dock's rows. */
        boolean isRowHapticsEnabled();

        // ---------------------------------------------------------- activity actions

        void startActivity(@NonNull Intent intent);

        /** Asks for contact access, answered in the activity's permission result. */
        void requestContactsPermission();

        /**
         * The reading behind the palette's Glance line, sharing the Home widgets' sources; null
         * where there are none to share, and then the palette shows no line.
         */
        @Nullable
        default com.termux.app.launcher.widget.builtin.GlanceReading glanceReading() {
            return null;
        }
    }

    private static final String LOG_TAG = "TerminalCommandPalette";

    // Geometry, in dp, from the handoff's reference frame.
    private static final float SIDE_INSET = 14f;
    /** The tallest and widest the glass grows (the Trmx sheets' measure). */
    private static final float BAR_MAX_HEIGHT = 440f;
    /** Tiles the empty query offers: the most-used rows, All apps among them. */
    private static final int BAR_TILE_COUNT = 8;
    private static final float SEED_WIDTH = 161f;
    private static final float SEED_HEIGHT = 52f;
    // Content reads well before the sprout settles: the rectangle is recognisable from about a
    // fifth of the way in, and an end of exactly 1 would leave the content waiting on the
    // spring's last, invisible millimetres.
    private static final float BODY_FADE_START = 0.22f;
    private static final float BODY_FADE_END = 0.72f;

    private enum Mode { LIST, ARGUMENT, CHOICES, CAPTURE }

    /** How long the Glance line's offer to hide it stands before the line reads as before. */
    private static final long GLANCE_OFFER_MS = 4000L;

    /** The tiles the empty query falls back on for the slots usage leaves empty. */
    private static final List<String> DEFAULT_TILE_TOOLS = java.util.Collections.unmodifiableList(
        java.util.Arrays.asList(
            LauncherToolRegistry.TOOL_TERMINAL_TOGGLE_SOFT_KEYBOARD,
            LauncherToolRegistry.TOOL_TERMINAL_HINTS,
            LauncherToolRegistry.TOOL_PANE_SPLIT,
            LauncherToolRegistry.TOOL_TERMINAL_FONT_SIZE_INCREASE,
            LauncherToolRegistry.TOOL_PANE_NEW));

    private final Host mPaletteHost;
    /** {@link Host#context()}, read once: the activity's context, for strings and stores. */
    private final Context mUiContext;
    private final CommandPaletteActionStats mStats;
    private final CommandPaletteQueryMemory.Store mQueryMemory;
    private final LauncherAppDataProvider mAppProvider;
    private final LauncherUsageStatsStore mAppUsageStats;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final float mDensity;
    /** The query's keys, from every keyboard (FieldKeys' rule); capture is routed ahead of it. */
    @NonNull private final com.termux.app.terminal.inappkeyboard.FieldIntake mKeys;
    private final com.termux.app.terminal.inappkeyboard.FieldEditor.Field mQueryField =
        new com.termux.app.terminal.inappkeyboard.FieldEditor.Field() {
            @NonNull @Override public String fieldText() { return mQuery; }

            @Override public void replaceFieldText(@NonNull String text) {
                if (text.equals(mQuery)) return;
                mQuery = text;
                mQueryCursor = text.length();
                onQueryChanged();
            }

            @Override public void insertFieldText(@NonNull String text) { appendText(text); }
        };

    /**
     * The dock plank's 170/17 pair is tuned for a plank that tilts continuously under a finger; a
     * surface that appears on demand wants to be there in about a fifth of a second, so both
     * channels run much stiffer. This stiffness is only safe because {@link Spring} substeps —
     * integrated in one jump it diverges on any dropped frame. The sprout keeps a trace of
     * overshoot, the height channel none, since a bouncing bottom edge would read as the list
     * resizing twice.
     */
    private final Spring mProgress = new Spring(0f, 900f, 50f);
    /** The springs' share of their own time at the chosen animation speed; see {@link #kick}. */
    private float mSpringTime = 1f;
    private final Spring mHeight = new Spring(0f, 820f, 55f);
    /**
     * Under Trmx the palette floats on a card of its own above the Dock, wearing the glass the
     * host gives it on {@link #mCardGlassView} ({@link CommandPaletteGlass}).
     */
    private boolean mCardGlass;
    @Nullable private View mCardGlassView;
    /** The host's card glass, when it has one to give. */
    @Nullable private CommandPaletteGlass.Source mCardGlassSource;
    /** Where the card's glass stands now, host coordinates; empty while it is not worn. */
    @NonNull private final RectF mCardGlassBounds = new RectF();
    @NonNull private final RectF mCardGlassRest = new RectF();

    private final Rect mScratchRect = new Rect();
    private final int[] mLocation = new int[2];
    private final RectF mSeed = new RectF();
    /** How tall the Dock is that the card grows out of; NaN for any other seed ({@link #resolveSeed}). */
    private float mSeedBarHeight = Float.NaN;
    /** Whether this show's seed is the space bar, rather than the bar or the terminal's foot. */
    private boolean mSeedFromSpaceBar;
    private final RectF mFrame = new RectF();
    /** Terminal area, in host coordinates: the only region the overlay swallows taps over. */
    private final RectF mModalBounds = new RectF();

    private FrameLayout mHost;
    private FrameLayout mGlass;
    private CommandPaletteView mView;
    /** The glass's picture of what is beneath it, when the backdrop is not a wallpaper frost. */
    @Nullable private com.termux.app.chrome.PanelBackdrop mBackdrop;

    private boolean mOpen;
    private boolean mFrameScheduled;
    private long mLastFrameTimeNanos;
    /** True while {@link #doFrame} runs: a kick from inside it continues the loop and keeps its clock. */
    private boolean mInFrame;
    /** Where the open glass ends; it grows upward from here. */
    private float mAnchorY;
    /** The tallest the glass may grow in the room it was placed in. */
    private float mMaxHeightPx = Float.MAX_VALUE;
    private float mCurrentRadius;
    /** The open radius, read once per open: the Menus and dialogs surface's Corners. */
    private float mOpenRadiusPx;

    private final List<CommandPaletteFilter.Entry> mEntries = new ArrayList<>();
    /** Parallel to {@link #mRows}: the entry a row runs, or null for a rule or notice. */
    private final List<CommandPaletteFilter.Entry> mRowEntries = new ArrayList<>();
    private List<CommandPaletteView.Row> mRows = new ArrayList<>();

    /**
     * Row artwork for the current row list, keyed by {@link CommandPaletteFilter.Entry#iconKey}.
     * Rebuilt with the rows so a stale icon can never outlive the app row it belonged to.
     */
    private final Map<String, Drawable> mRowIcons = new HashMap<>();
    /** The keys of {@link #mRowIcons} that are the launcher's own bare glyphs, which the view inks. */
    private final Set<String> mRowGlyphs = new HashSet<>();
    /** The phone inside a contact row's call chip; white, so it reads on the glass. */
    @Nullable private Drawable mCallIcon;
    @Nullable private Drawable mWindowIcon;
    /**
     * Stable id to the chord bound to that app. Built once per show() and again when a cold app
     * cache lands or a capture writes a new binding — never per keystroke, since resolving it walks
     * every binding in the config.
     */
    @NonNull private Map<String, String> mAppShortcuts = java.util.Collections.emptyMap();
    /** Lookup key to the chord bound to that contact; rebuilt with {@link #mAppShortcuts}. */
    @NonNull private Map<String, String> mContactShortcuts = java.util.Collections.emptyMap();

    /**
     * The warm contact cache the current search narrows, loaded when the
     * palette opens with contact access already granted, or when access
     * lands after the allow row asked for it.
     */
    @NonNull private List<CommandPaletteContacts.Contact> mContacts =
        java.util.Collections.emptyList();
    /** Whether contact search is live: the permission granted. */
    private boolean mContactsAccess;
    /** The row keys of the apps one tap away where this show opened ({@link CommandPaletteTrmxHost#appsInReach}). */
    @NonNull private Set<String> mAppsInReach = new HashSet<>();
    /** Whether this show already asked for contact access; the allow row stays hidden once it has. */
    private boolean mContactsRequested;

    /**
     * Decayed usage, by app stable id and by palette row key, that breaks ties between equal
     * matches. Taken once per show() rather than per keystroke: a run collapses the palette anyway,
     * and nothing typed should reshuffle rows that match equally well.
     */
    @NonNull private Map<String, Double> mAppUsage = java.util.Collections.emptyMap();
    @NonNull private Map<String, Double> mRowUsage = java.util.Collections.emptyMap();
    /**
     * Where the synonyms, settings and guide sections are found. Loaded off the main thread at the
     * first typed search and dropped when the palette closes.
     */
    @Nullable private CommandPaletteExtras.Index mExtras;
    @NonNull private CommandPaletteSources mSources = CommandPaletteSources.NONE;
    private boolean mExtrasAsked;
    /** Bumped at each drop, so a load that lands late is not kept. */
    private int mExtrasShow;
    /**
     * The list row last picked from a search, and the query that found it. Query memory learns the
     * pair only once the row actually runs, which for a submenu, an argument row or a confirmed
     * action is a step or two later.
     */
    @Nullable private String mPickQuery;
    @Nullable private String mPickKey;

    private Mode mMode = Mode.LIST;
    /** The Glance line's reading while this show holds it; null with the line off or no source. */
    @Nullable private com.termux.app.launcher.widget.builtin.GlanceReading mGlance;
    /** Whether the Glance line shows its offer to hide it. */
    private boolean mGlanceOffer;
    private final Runnable mGlanceOfferEnd = () -> setGlanceOffer(false);
    /**
     * The stroke captured so far in {@link Mode#CAPTURE}, or empty while waiting for a key.
     * Deliberately not mQuery: backspace clears it whole rather than a character at a time, and it
     * must never be filtered against anything.
     */
    @NonNull private String mCaptureStroke = "";
    /** Tool already holding the captured stroke, shown as a warning rather than a refusal. */
    @Nullable private String mCaptureConflict;
    /**
     * Set when a system IME committed text while capturing. Committed text carries no key code and
     * no modifier state, so there is nothing to capture from it; the notice row says so instead of
     * leaving the user pressing keys at a surface that never answers.
     */
    private boolean mCaptureNeedsKeyEvent;
    private String mQuery = "";
    /** Caret position inside {@link #mQuery}, clamped to [0, length]. */
    private int mQueryCursor;
    /** Whether the arrows put the selection on a row Enter does not take by itself. */
    private boolean mHeldRowPicked;
    /**
     * Rows this list added under the direct matches that Enter never takes by itself
     * ({@link CommandPaletteExtras#needsTap}).
     */
    private final java.util.Set<CommandPaletteFilter.Entry> mTapOnly = new java.util.HashSet<>();
    private int mFocus = 0;
    @Nullable private CommandPaletteFilter.Entry mPendingEntry;
    private String mCrumb = "";
    /** What the palette asks of the place it opens over; does nothing until the activity installs one. */
    @NonNull private CommandPaletteTrmxHost mTrmxHost = CommandPaletteTrmxHost.NONE;
    /** Where the Dock's top row ends: the Trmx host's, when it knows. */
    @NonNull private CommandPaletteTopRow mTopRow = CommandPaletteTopRow.NONE;
    /** The palette raised its keyboard, which goes down again with the palette. */
    private boolean mRaisedKeyboard;
    /** What a door typed already, put in once the palette opens. */
    @Nullable private String mInitialQuery;
    /** Global's look for this show, or null before the look is up (then the keyboard's glass). */
    @Nullable private CommandPaletteTrmxHost.Material mTrmxMaterial;
    /** The keyboard's glass, the palette's own without Trmx's material. */
    @Nullable private CommandPaletteView.GlassBaseSource mKeyboardGlass;
    /** The open glass's sides in host coordinates; NaN for the full width less the side insets. */
    private float mOpenLeft = Float.NaN;
    private float mOpenRight = Float.NaN;

    public TerminalCommandPaletteController(@NonNull Host host,
                                            @NonNull CommandPaletteSources sources) {
        this(host);
        mSources = sources;
    }

    public TerminalCommandPaletteController(@NonNull Host host) {
        this(host, ClipboardText.forContext(host.context()));
    }

    TerminalCommandPaletteController(@NonNull Host host,
                                     @NonNull ClipboardText clipboardSource) {
        mPaletteHost = host;
        Context activity = host.context();
        mUiContext = activity;
        mStats = new CommandPaletteActionStats(activity);
        mQueryMemory = new CommandPaletteQueryMemory.Store(activity);
        mAppProvider = LauncherAppDataProvider.getInstance(activity);
        mAppUsageStats = LauncherUsageStatsStore.getInstance(activity);
        mDensity = activity.getResources().getDisplayMetrics().density;
        mKeys = new com.termux.app.terminal.inappkeyboard.FieldIntake(new Keys(), clipboardSource);
    }

    public boolean isOpen() {
        return mOpen;
    }

    /** The query line as typed so far. */
    @VisibleForTesting
    @NonNull
    public String query() {
        return mQuery;
    }

    /** Installs what the palette asks of the place it opens over; null puts back the no-op. */
    public void setTrmxHost(@Nullable CommandPaletteTrmxHost host) {
        mTrmxHost = host == null ? CommandPaletteTrmxHost.NONE : host;
        mTopRow = host instanceof CommandPaletteTopRow ? (CommandPaletteTopRow) host : CommandPaletteTopRow.NONE;
        mCardGlassSource = host instanceof CommandPaletteGlass.Source
            ? (CommandPaletteGlass.Source) host : null;
    }

    /**
     * Every door that toggles (the control bar's search, its binding, the Super key, the space-bar
     * swipe, the context menu, the chords): opens the palette, or puts it away.
     */
    public void toggle() {
        if (mOpen) {
            collapse();
            return;
        }
        open();
    }

    /**
     * Opens the palette with a keyboard to type on: one already up, or one raised now that goes
     * down again with the palette. A keyboard raised now is laid out by the next frame, so the
     * palette opens once the keyboard stands where it will be. An open palette is left as it is.
     */
    public void open() {
        open(null);
    }

    /** As {@link #open()}, with {@code initialQuery} already typed when there is one. */
    public void open(@Nullable String initialQuery) {
        // Open, or waiting a frame for the keyboard it raised: a second door changes nothing.
        if (mOpen || mRaisedKeyboard) return;
        mInitialQuery = initialQuery == null || initialQuery.isEmpty() ? null : initialQuery;
        if (!mTrmxHost.raiseKeyboard()) {
            showWithKeyboard(false);
            return;
        }
        mRaisedKeyboard = true;
        mHandler.post(() -> {
            if (mOpen || !mRaisedKeyboard) return;
            showWithKeyboard(true);
        });
    }

    /**
     * The one Margin ({@code windows.gap}) in px, read once per open: the glass's side gap
     * ({@link CommandPaletteBarRoom#sideInsetPx}). NaN when it cannot be read.
     */
    private float mTrmxMarginPx = Float.NaN;

    private float readTrmxMarginPx() {
        View host = mHost;
        if (host == null) return Float.NaN;
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(
                host.getContext());
        if (preferences == null) return Float.NaN;
        return dp(com.termux.app.controlbar.ControlBarPlacement.marginDp(preferences));
    }

    private void showWithKeyboard(boolean raised) {
        mRaisedKeyboard = raised;
        String query = mInitialQuery;
        mInitialQuery = null;
        show();
        // A palette that could not open must not leave its keyboard behind.
        if (!mOpen) {
            endKeyboardPairing();
            return;
        }
        if (query != null) appendText(query);
    }

    /** The palette closed: the keyboard it raised goes down with it. */
    private void endKeyboardPairing() {
        if (!mRaisedKeyboard) return;
        mRaisedKeyboard = false;
        mTrmxHost.lowerKeyboard();
    }

    /**
     * A key typed with the palette shut, after the bound keys have had their turn (typing on Home,
     * {@link CommandPalettePlaceRows#typingOpens}): opens the palette with {@code text} as its
     * query.
     *
     * @return whether the palette took the text; false leaves it to the caller
     */
    public boolean openWithTypedText(@Nullable String text) {
        if (!CommandPalettePlaceRows.opensOnTyped(mOpen || mRaisedKeyboard, text)) return false;
        open(text);
        return true;
    }

    /**
     * Typed while the palette waits for the keyboard it raised ({@link #open(String)}): a pasted line or a fast
     * typist's next letters, which belong to the query it opens with.
     */
    private boolean typedOnTheWayUp(int codePoint, boolean ctrlDown) {
        if (!mRaisedKeyboard || ctrlDown || Character.isISOControl(codePoint)) return false;
        mInitialQuery = (mInitialQuery == null ? "" : mInitialQuery) + new String(Character.toChars(codePoint));
        return true;
    }

    /** Opens without raising a keyboard: the doors go through {@link #open()}. */
    @VisibleForTesting
    void show() {
        if (!bindViews()) return;
        mTrmxMarginPx = readTrmxMarginPx();
        // Two full-screen glass surfaces must never stack: the palette is transient and summonable
        // over anything, so the drawer is the one that yields. Immediate rather than animated —
        // a plane springing shut behind a palette sprouting open reads as a glitch, not a handoff.
        mPaletteHost.closeAppDrawerImmediate();
        // Same rule for the sheet plane, which owns the same interceptor slot: the palette is the
        // one surface summonable over anything, so the modal sheets are the ones that yield.
        mPaletteHost.dismissTerminalSheets();
        // Read once per show: Global's look, worn whole (tint, blur, Corners).
        mTrmxMaterial = mTrmxHost.material();
        mEntries.clear();
        // The apps lead (CommandPaletteTrmxSet, built per query); then the place's own rows (Home's,
        // the open windows), the actions (the terminal's own only while a terminal is in front)
        // and the keyboard rows.
        mEntries.addAll(CommandPalettePlaceRows.rows(mUiContext, mTrmxHost));
        mEntries.addAll(TerminalCommandPalette.buildToolEntries(mUiContext,
            !CommandPaletteDoor.offersTerminalRows(mTrmxHost.front()), mTrmxHost.homeInFront()));
        mEntries.addAll(TerminalCommandPalette.buildKeyboardLayoutEntries(mPaletteHost));
        mEntries.addAll(TerminalCommandPalette.buildKeyboardFormEntries(mPaletteHost));
        if (mEntries.isEmpty()) {
            AppNotice.show(mUiContext, R.string.palette_empty, false);
            return;
        }
        mMode = Mode.LIST;
        mQuery = "";
        mQueryCursor = 0;
        mKeys.reset();
        mCrumb = "";
        mPendingEntry = null;
        mCaptureStroke = "";
        mCaptureConflict = null;
        mFocus = 0;
        mOnTiles = false;
        mOpen = true;
        mKeysUnder.opening();
        com.termux.app.chrome.UnderGlass.over(this);
        startGlance();
        mPickQuery = null;
        mPickKey = null;
        long now = System.currentTimeMillis();
        mRowUsage = mStats.decayedScores(now);
        mAppUsage = mAppUsageStats.decayedScores(mAppProvider.getAllApps(), now);
        mAppShortcuts = TerminalCommandPalette.buildAppShortcuts(mAppProvider);
        mContactShortcuts = TerminalCommandPalette.buildContactShortcuts();
        // Contact search is live only with contact access; the cache warms
        // with the palette so a first query does not sweep the contacts itself.
        mContactsAccess = ContextCompat.checkSelfPermission(mUiContext,
            Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
        mContactsRequested = false;
        // The last show's list stands until this one's is in, so the people are there at once.
        if (!mContactsAccess) mContacts = java.util.Collections.emptyList();
        mAppsInReach = new HashSet<>();
        for (String app : mTrmxHost.appsInReach()) mAppsInReach.add(CommandPaletteStrip.appKey(app));
        if (mContactsAccess) {
            CommandPaletteContacts.load(mUiContext, this::onContactsLoaded);
        }

        applyGlassSource();
        mView.refreshPalette();
        mOpenRadiusPx = mTrmxMaterial != null ? mTrmxMaterial.cornerRadiusPx
            : dp(CommandPaletteShape.openRadiusDp(mPaletteHost.commandPaletteCornersDp(),
                mPaletteHost.isFloatingStyle()));
        mView.setArgumentMode(false, "", "");
        mView.setQuery("", mUiContext.getString(R.string.palette_search_hint));
        rebuildRows();
        // A cold app list arrives later; the palette opens now and grows its Apps section when
        // the load lands.
        if (!mAppProvider.hasLoadedApps())
            mAppProvider.warmAsync(() -> {
                // The chords could not resolve against a cold cache, so rebuild the index too.
                mAppShortcuts = TerminalCommandPalette.buildAppShortcuts(mAppProvider);
                mAppUsage = mAppUsageStats.decayedScores(mAppProvider.getAllApps(),
                    System.currentTimeMillis());
                if (mOpen && mMode == Mode.LIST) rebuildRows();
            });
        // A Linux app installed from a pane leaves no broadcast and no resume behind; its desktop
        // file is read now, off this thread, and the rows grow when the new list is in.
        else mAppProvider.refreshIfLinuxAppsChanged(() -> {
            if (!mOpen) return;
            mAppUsage = mAppUsageStats.decayedScores(mAppProvider.getAllApps(),
                System.currentTimeMillis());
            if (mMode == Mode.LIST) rebuildRows();
        });

        resolveAnchor();
        // Under Trmx the card wears the glass the host gives it, and the palette draws its
        // content only.
        mCardGlass = mTrmxMaterial != null && mCardGlassView != null && mCardGlassSource != null;
        mView.setOverHostGlass(mCardGlass);
        resolveSeed();
        mView.setModalBounds(mModalBounds);
        mView.setOpenFrameWidth(openFrameWidth());
        mView.resetScroll();
        mProgress.reset(0f);
        mHeight.reset(targetHeight());
        mProgress.target = 1f;
        applyBackdropMaterial();
        mGlass.setVisibility(View.VISIBLE);
        mHost.setVisibility(View.VISIBLE);
        aimHeight();
        applyFrame();
        mPaletteHost.setCommandPaletteInterceptorActive(true);
        mTrmxHost.paletteShown(true);
        // The query line takes every key from here on, and a line with nothing blinking in it does
        // not look like one that does.
        mView.setCaretBlinking(true);
        kick();
    }

    /** esc, an outside tap, or a second invocation: reverse the sprout and clear the query. */
    public void collapse() {
        if (!mOpen) return;
        mOpen = false;
        mMode = Mode.LIST;
        mQuery = "";
        mQueryCursor = 0;
        mCaptureStroke = "";
        mCaptureConflict = null;
        mPendingEntry = null;
        mCrumb = "";
        dropExtras();
        stopGlance();
        mPaletteHost.setCommandPaletteInterceptorActive(false);
        mTrmxHost.paletteShown(false);
        // Nothing of the palette's may keep ticking behind a closed palette.
        if (mView != null) mView.setCaretBlinking(false);
        mProgress.target = 0f;
        aimHeight();
        kick();
        endKeyboardPairing();
    }

    /** The palette's host for the Home exit while it is open, else null. */
    @Nullable
    public View exitView() {
        return mOpen ? mHost : null;
    }

    /** Drops the overlay without animating, for pause, configuration change and destroy. */
    public void dismissImmediately() {
        mOpen = false;
        mMode = Mode.LIST;
        mCaptureStroke = "";
        mCaptureConflict = null;
        // Every way shut gives the reading back: a reading left started is held by the battery
        // source for the life of the process, and holds the activity with it.
        stopGlance();
        dropExtras();
        mPaletteHost.setCommandPaletteInterceptorActive(false);
        mTrmxHost.paletteShown(false);
        if (mView != null) mView.setCaretBlinking(false);
        mProgress.reset(0f);
        if (mGlass != null) mGlass.setVisibility(View.INVISIBLE);
        releaseCardGlass();
        if (mHost != null) mHost.setVisibility(View.INVISIBLE);
        com.termux.app.chrome.UnderGlass.gone(this);
        mPaletteHost.onPaletteSettledShut();
        endKeyboardPairing();
    }

    /** Re-resolves roles after a theme, wallpaper-color or configuration change. */
    public void refreshAppearance() {
        if (mView != null) mView.refreshPalette();
    }

    private boolean bindViews() {
        if (mView != null) return true;
        mHost = mPaletteHost.findView(R.id.command_palette_host);
        mGlass = mPaletteHost.findView(R.id.command_palette_glass);
        mCardGlassView = mPaletteHost.findView(R.id.command_palette_card_glass);
        View blur = mPaletteHost.findView(R.id.command_palette_blur);
        if (mHost == null || mGlass == null || blur == null) return false;
        mBackdrop = blur instanceof ImageView
            ? new com.termux.app.chrome.PanelBackdrop((ImageView) blur, blur) : null;
        mGlass.setClipToOutline(true);
        mGlass.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                // Clipping the blur to the animated rounded rect is what keeps the backdrop
                // frost inside the palette without re-measuring a view per frame.
                //
                // Round INWARD, never with Math.round: the frame is fractional, and a clip half a
                // pixel outside the painted surface let the bright frosted wallpaper leak past the
                // paint as a hairline. It showed up as a light seam along the bottom edge — the
                // edge where the glass interior is darkest and the leak most visible.
                outline.setRoundRect((int) Math.ceil(mFrame.left), (int) Math.ceil(mFrame.top),
                    (int) Math.floor(mFrame.right), (int) Math.floor(mFrame.bottom),
                    mCurrentRadius);
            }
        });
        mView = new CommandPaletteView(mUiContext);
        mView.setCallbacks(this);
        // The sheet wears the keyboard's glass: the same theme, Look, scheme and deck look.
        mKeyboardGlass = () -> {
            com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard keyboard =
                mPaletteHost.inAppKeyboard();
            return keyboard != null ? keyboard.glassBaseColor(mUiContext)
                : com.termux.app.terminal.inappkeyboard.InAppKeyboardPaletteFactory
                    .resolveDockGlassBaseColor(mUiContext);
        };
        mView.setGlassBaseSource(mKeyboardGlass);
        mView.setPassThroughSource(this::passThroughRects);
        mHost.addView(mView, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        // Stay above the backdrop pane in z. Without this the whole ledger — surface tint and
        // text — renders UNDER the translucent pane and reads muted and fuzzy.
        //
        // The null outline provider is what keeps that elevation from casting a shadow. Today it
        // would be empty by accident — the default BACKGROUND provider over a view with no
        // background — so say it out loud: a future setBackground(...) would silently start casting
        // the square band applyFrame() already documents fighting.
        mView.setOutlineProvider(null);
        mView.setElevation(dp(1f));
        // On Home the glass stands above the keyboard, so it follows it when it settles or changes
        // height under an open palette (a keyboard laid out late, a rotation).
        View stack = mPaletteHost.findView(R.id.docked_keyboard_host);
        if (stack != null) stack.addOnLayoutChangeListener(
            (v, l, t, r, b, ol, ot, or, ob) -> onStackLayoutChanged(t != ot || b != ob));
        // From the bar the glass stays above the keys, which can be laid out late inside the stack.
        View keyboard = mPaletteHost.findView(R.id.inapp_keyboard_container);
        if (keyboard != null) keyboard.addOnLayoutChangeListener(
            (v, l, t, r, b, ol, ot, or, ob) -> askPlaceCheck());
        return true;
    }

    // ------------------------------------------------------------------ motion

    private void kick() {
        if (mFrameScheduled) return;
        mFrameScheduled = true;
        // A re-post from inside doFrame keeps the frame clock (see PanePlank.kick).
        if (!mInFrame) {
            mLastFrameTimeNanos = 0L;
            // General › Animation speed, read once per run of the springs.
            mSpringTime = com.termux.app.AnimationSpeed.springTime(mUiContext);
        }
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        mInFrame = true;
        try {
            doFrameInner(frameTimeNanos);
        } finally {
            mInFrame = false;
        }
    }

    private void doFrameInner(long frameTimeNanos) {
        mFrameScheduled = false;
        float dt = mLastFrameTimeNanos == 0L
            ? Spring.MIN_DT
            : (frameTimeNanos - mLastFrameTimeNanos) / 1_000_000_000f;
        mLastFrameTimeNanos = frameTimeNanos;
        // The springs run on a clock stretched or squeezed by the animation speed.
        dt = Spring.clampDelta(dt) / mSpringTime;
        boolean reduced = isReducedMotion();
        boolean moving = mProgress.tick(reduced, dt);
        moving |= mHeight.tick(reduced, dt);
        applyFrame();
        // The picture stands still while the glass moves (a Snapshot taken on the open) and is
        // retaken once when the palette settles open, like the drawer's. What is behind it is the
        // terminal, so a settled palette shows the terminal as it was when it settled. A close
        // never retakes it.
        if (mBackdrop != null) mBackdrop.setMoving(moving || !mOpen);
        // Faded out is enough to tear down — deliberately not "and both channels have settled".
        // The height channel tracks a result count that can keep nudging it, and anything that
        // leaves it in motion would otherwise pin the blur pane open over the space bar, since
        // the pane is clipped to the collapsed frame and the seed frame is the space bar.
        if (!mOpen && mProgress.value < CommandPaletteShape.GONE_AT) {
            mProgress.reset(0f);
            mHeight.reset(mHeight.target);
            applyFrame();
            onCollapsed();
            return;
        }
        if (moving) kick();
    }

    /** Aims the height spring at what this content wants. */
    private void aimHeight() {
        // Nothing to measure before the view is made (a Back can collapse a palette marked open
        // whose view never came up): the height stays where it is.
        if (mView == null) return;
        mHeight.target = targetHeight();
    }

    /**
     * Settled shut. The host stays INVISIBLE rather than GONE so it keeps being measured — the
     * next sprout needs its width immediately — and the picture behind the glass is let go.
     */
    private void onCollapsed() {
        mGlass.setVisibility(View.INVISIBLE);
        if (mBackdrop != null) mBackdrop.close();
        releaseCardGlass();
        // Drop the full-screen frost bitmap while shut; the next show() rebuilds it.
        ImageView frost = mPaletteHost.findView(R.id.command_palette_wallpaper_backdrop);
        if (frost != null) {
            frost.setImageDrawable(null);
            frost.setVisibility(View.GONE);
        }
        mHost.setVisibility(View.INVISIBLE);
        com.termux.app.chrome.UnderGlass.gone(this);
        mPaletteHost.onPaletteSettledShut();
    }

    /**
     * Picks the glass backdrop for this open: over the system wallpaper (or where nothing can be
     * recorded) a pre-blurred wallpaper frost, since a recording there holds no wallpaper and
     * renders grey mud; otherwise the layered glass every surface wears
     * ({@link com.termux.app.chrome.PanelBackdrop}).
     */
    private void applyBackdropMaterial() {
        ImageView frost = mPaletteHost.findView(R.id.command_palette_wallpaper_backdrop);
        View blur = mPaletteHost.findView(R.id.command_palette_blur);
        CommandPaletteTrmxHost.Material trmx = trmxMaterial();
        // Shown before it is dressed: the glass service places what it is asked for.
        if (mCardGlass && mCardGlassView != null) mCardGlassView.setVisibility(View.VISIBLE);
        Drawable dock = mCardGlass && mCardGlassView != null && mCardGlassSource != null
            ? mCardGlassSource.cardGlass(mCardGlassView, mOpenRadiusPx) : null;
        if (mCardGlass && dock == null) {
            // No card glass to wear: the palette keeps its own, drawn whole.
            mCardGlass = false;
            mView.setOverHostGlass(false);
            releaseCardGlass();
        }
        if (dock != null) {
            // The card's glass is the palette's: no panel picture, no frost of its own.
            if (mBackdrop != null) mBackdrop.close();
            if (blur != null) blur.setVisibility(View.GONE);
            if (frost != null) {
                frost.setImageDrawable(null);
                frost.setVisibility(View.GONE);
            }
            mCardGlassBounds.setEmpty();
            mCardGlassView.setVisibility(View.VISIBLE);
            mCardGlassView.setBackground(dock);
            return;
        }
        releaseCardGlass();
        if (trmx != null) {
            applyTrmxBackdrop(trmx, frost, blur);
            return;
        }
        boolean frosted = frost != null && mPaletteHost.applyCommandPaletteWallpaperFrost(frost);
        if (blur == null) return;
        if (!frosted) blur.setVisibility(View.VISIBLE);
        // Not Live: the entry stays, so a policy event that grants Live puts the layers up; the
        // surface draws nothing over the stored frame until then.
        if (!frosted && mBackdrop != null) {
            mBackdrop.open(dp(Math.max(0, glassBlurDp())));
        } else {
            if (mBackdrop != null) mBackdrop.close();
            blur.setVisibility(View.GONE);
        }
    }

    /**
     * The glass this show wears: Global's material at the sheets' floor (ADR 0031 section 2), or
     * the keyboard's before the look is up.
     */
    private void applyGlassSource() {
        CommandPaletteTrmxHost.Material material = trmxMaterial();
        mView.setInkGround(material == null ? null : mTrmxHost.inkGround());
        mView.setRetroCase(material == null ? null : mTrmxHost.retroCase());
        mView.setGlassBaseSource(material == null ? mKeyboardGlass
            : new CommandPaletteView.GlassBaseSource() {
                @Override public int glassBaseColor() { return material.tintColor; }

                @Override public int glassBaseAlpha() { return material.tintAlpha; }
            });
    }

    /** Global's material for this show, or null before the look is up. */
    @Nullable
    private CommandPaletteTrmxHost.Material trmxMaterial() {
        return mTrmxMaterial;
    }

    /** The blur of what is beneath the glass: Global's, or the stored frame's before the look is up. */
    private int glassBlurDp() {
        CommandPaletteTrmxHost.Material material = trmxMaterial();
        return material != null ? material.blurDp : mPaletteHost.glassBlurDp();
    }

    /**
     * The glass is the glass service's panel, always: it opens at Global's blur and
     * keeps its entry whatever it is granted (a policy event that grants Live puts its layers up).
     * Not granted Live, the stored wallpaper frame stands beneath it at that same blur and
     * never closes the panel or brings its own radius.
     */
    private void applyTrmxBackdrop(@NonNull CommandPaletteTrmxHost.Material trmx,
                                   @Nullable ImageView frost, @Nullable View blur) {
        if (blur != null) blur.setVisibility(View.VISIBLE);
        boolean live = mBackdrop != null && mBackdrop.open(dp(Math.max(0, trmx.blurDp)));
        if (frost == null) return;
        if (live || !mPaletteHost.applyCommandPaletteWallpaperFrost(frost, Math.max(0, trmx.blurDp))) {
            frost.setImageDrawable(null);
            frost.setVisibility(View.GONE);
        }
    }

    private void applyFrame() {
        if (mView == null) return;
        float p = clamp01(mProgress.value);
        float hostWidth = mHost.getWidth();
        float openLeft = Float.isNaN(mOpenLeft) ? dp(SIDE_INSET) : mOpenLeft;
        float openRight = Float.isNaN(mOpenRight) ? hostWidth - dp(SIDE_INSET) : mOpenRight;
        // It ends at the anchor and grows upward. Arithmetic on the animated height only.
        float openBottom = mAnchorY;
        // The glass never reaches above its room, on any frame of its spring.
        float openTop = Float.isNaN(mBarRoomTop) ? openBottom - mHeight.value
            : Math.max(mBarRoomTop, openBottom - mHeight.value);
        // Out of the Dock's place: the card's own sides and foot from the first frame, and its top
        // rises from the Dock's height. Its glass stands still, and its words keep their places.
        boolean fromBar = !Float.isNaN(mSeedBarHeight);
        if (fromBar) {
            mSeed.set(openLeft, Math.max(openTop, openBottom - mSeedBarHeight), openRight, openBottom);
        }
        mFrame.set(
            lerp(mSeed.left, openLeft, p),
            lerp(mSeed.top, openTop, p),
            lerp(mSeed.right, openRight, p),
            lerp(mSeed.bottom, openBottom, p));
        // Open radius follows the Menus and dialogs surface's Corners, never past a pill.
        mCurrentRadius = CommandPaletteShape.radiusPx(
            fromBar ? mOpenRadiusPx : dp(CommandPaletteShape.SEED_RADIUS_DP), mOpenRadiusPx, p, mFrame.height());
        // No platform elevation shadow. The caster would be this full-screen glass pane, and the
        // shadow it produced was a flat 8dp band under the bottom edge with square ends that
        // ignored the rounded corners and cut off hard instead of falling off. CommandPaletteView
        // draws the shadow itself, outside the frame, following the same animated rounded rect.
        mGlass.setElevation(0f);
        // The glass and the words fade each by itself: together they would be drawn aside first, the
        // size of the screen. Where the palette draws its own glass, that is one with the words.
        float shown = CommandPaletteShape.shownAt(p);
        mGlass.setAlpha(shown);
        mView.setAlpha(mCardGlass ? 1f : shown);
        float body = fromBar ? 1f : ramp(p, BODY_FADE_START, BODY_FADE_END);
        mView.setFrame(mFrame, mCurrentRadius, mCardGlass ? Math.min(body, shown) : body, p);
        mGlass.invalidateOutline();
        if (mCardGlass) {
            mCardGlassRest.set(openLeft, Float.isNaN(mBarRoomTop) ? openBottom - mHeight.target
                : Math.max(mBarRoomTop, openBottom - mHeight.target), openRight, openBottom);
            boolean atRest = mOpen && Math.abs(mProgress.value - 1f) < 0.002f
                && Math.abs(mHeight.value - mHeight.target) < 0.5f;
            boolean sprouting = !mOpen || Math.abs(mProgress.value - 1f) >= 0.002f;
            if (CommandPaletteGlass.place(mCardGlassBounds, mFrame, mCardGlassRest, mSeed, sprouting,
                    atRest)) {
                placeCardGlass();
            }
        }
    }

    /**
     * Stands the card's glass view on {@link #mCardGlassBounds}: laid out for a new size, only moved
     * for a new place. The Dock rides the keyboard after the frame's layout, so a glass laid out for
     * each place came a frame late and left the card's last row bare (pong, 12-24).
     */
    private void placeCardGlass() {
        View view = mCardGlassView;
        if (view == null) return;
        int left = Math.round(mCardGlassBounds.left);
        int top = Math.round(mCardGlassBounds.top);
        int width = Math.max(1, Math.round(mCardGlassBounds.width()));
        int height = Math.max(1, Math.round(mCardGlassBounds.height()));
        if (view.getWidth() == width && view.getHeight() == height && !view.isLayoutRequested()) {
            view.setTranslationX(left - view.getLeft());
            view.setTranslationY(top - view.getTop());
            // It shows what is behind where it stands now.
            view.invalidate();
            return;
        }
        android.widget.FrameLayout.LayoutParams params =
            (android.widget.FrameLayout.LayoutParams) view.getLayoutParams();
        // Beside where it was moved to: put back to 0 now, it would jump until the layout has run.
        params.leftMargin = left - Math.round(view.getTranslationX());
        params.topMargin = top - Math.round(view.getTranslationY());
        params.width = width;
        params.height = height;
        view.setLayoutParams(params);
    }

    /** Takes the card's glass off the palette's view, letting its entry go. */
    private void releaseCardGlass() {
        View view = mCardGlassView;
        if (view == null || view.getVisibility() == View.GONE) return;
        view.setBackground(null);
        view.setVisibility(View.GONE);
        view.setTranslationX(0f);
        view.setTranslationY(0f);
        mCardGlassBounds.setEmpty();
        if (mCardGlassSource != null) mCardGlassSource.releaseCardGlass(view);
    }

    /**
     * Seed rect: the card's own foot as tall as a Dock in a row; else the rendered space bar when the in-app keyboard is
     * up; else a space bar-sized rect in a rail's middle, or at the bottom centre of the terminal area.
     */
    private void resolveSeed() {
        resolveSeed(false);
    }

    /**
     * {@link #resolveSeed()}; {@code again} reads the seed where its source now stands, keeping
     * the source the open chose: a palette that grew from the bar keeps growing from it as the
     * keyboard it raised lifts the bar, never from the space bar that came up under it.
     */
    private void resolveSeed(boolean again) {
        mHost.getLocationOnScreen(mLocation);
        // A Dock in a row steps aside and the palette stands in its place: it grows out of the
        // Dock and shuts back into it, never across the keys from the space bar under them. Keys
        // floating above the Dock are the room's foot instead; both are read where drawn.
        boolean barInARow = mTrmxHost.barOnScreen(mScratchRect)
            && CommandPaletteBarRoom.seedsFromBar(mScratchRect.width(), mHost.getWidth(),
                mScratchRect.bottom, floatingKeysTopOnScreen());
        mSeedBarHeight = barInARow ? mScratchRect.height() : Float.NaN;
        if (barInARow) {
            // Placed with the card, in applyFrame.
            mSeedFromSpaceBar = false;
            return;
        }
        if ((!again || mSeedFromSpaceBar)
            && mPaletteHost.inAppKeyboardSpaceBarRect(mScratchRect)) {
            mSeedFromSpaceBar = true;
            mSeed.set(mScratchRect.left - mLocation[0], mScratchRect.top - mLocation[1],
                mScratchRect.right - mLocation[0], mScratchRect.bottom - mLocation[1]);
            return;
        }
        if (!again) mSeedFromSpaceBar = false;
        float width = dp(SEED_WIDTH);
        float height = dp(SEED_HEIGHT);
        float centerX = mHost.getWidth() / 2f;
        float bottom = terminalBottom() - dp(4f);
        // From a rail: it sprouts from the rail's middle.
        if (mTrmxHost.barOnScreen(mScratchRect)) {
            centerX = mScratchRect.exactCenterX() - mLocation[0];
            bottom = mScratchRect.exactCenterY() - mLocation[1] + height / 2f;
        }
        mSeed.set(centerX - width / 2f, bottom - height, centerX + width / 2f, bottom);
    }

    /**
     * The bottom stack moved under an open palette: its place is read again once the pass is over;
     * inside it the rest of the window may not have its layout yet (round 6).
     */
    private void onStackLayoutChanged(boolean moved) {
        if (moved) askPlaceCheck();
    }

    /** Where the glass stands: in the room the bar and the keys leave free ({@link #resolveBarAnchor}). */
    private void resolveAnchor() {
        mOpenLeft = Float.NaN;
        mOpenRight = Float.NaN;
        mBarRoomTop = Float.NaN;
        resolveBarAnchor(barRoomTopPx(), mHost.getHeight());
    }

    /**
     * The glass stands in what the bar and the keyboards leave free
     * ({@link CommandPaletteBarRoom}): above a bar in a row, beside a rail, above the dock and the
     * keys with no bar, and grows up from just above them. Taps on the bar and the keys go through.
     */
    private void resolveBarAnchor(float top, float bottom) {
        float[] read = mBarRoomRead;
        readBarRoom(read, top, bottom);
        float sideInset = CommandPaletteBarRoom.sideInsetPx(mTrmxMarginPx, mHost.getWidth(),
            read[2], read[4], dp(SIDE_INSET));
        // A card of its own across the room, standing the side gap clear of the Dock under it.
        CommandPaletteBarRoom room = CommandPaletteBarRoom.of(mHost.getWidth(), read[0], read[1],
            read[2], read[3], read[4], read[6], read[5], sideInset, dp(SIDE_INSET), sideInset,
            mHost.getWidth());
        mOpenLeft = room.left;
        mOpenRight = room.right;
        mAnchorY = room.anchor;
        // No least height: a room shorter than it shrinks the glass to fit rather than clip it.
        mMaxHeightPx = Math.max(0f, Math.min(dp(BAR_MAX_HEIGHT), room.anchor - room.top));
        mModalBounds.set(room.freeLeft, top, room.freeRight, room.freeBottom);
        mBarRoomTop = room.top;
    }

    /**
     * The highest the glass may reach (its room's top, under the status bar), NaN before it is
     * placed. Its frame never draws above it, whatever height its spring holds
     * (review of round 6: a keyboard that shrank the room moved the anchor at once while the
     * height caught up on its spring, a frame with the search field above the screen).
     */
    private float mBarRoomTop = Float.NaN;

    /** The room the glass has between its top and its anchor; MAX_VALUE before it is placed. */
    private float barRoomHeight() {
        return Float.isNaN(mBarRoomTop) ? Float.MAX_VALUE : Math.max(0f, mAnchorY - mBarRoomTop);
    }

    /** Whether the keys are read as they settle or as they are drawn. */
    @NonNull private final CommandPaletteBarRoom.KeysUnder mKeysUnder = new CommandPaletteBarRoom.KeysUnder();

    /**
     * What the bar's placement was last read from ({@link #readBarRoom}): the room's top and
     * bottom, the bar's left, top and right, the keys' top and the place's rows' top, in host
     * coordinates (NaN for none).
     */
    private final float[] mBarRoomRead = new float[7];
    /** {@link #mBarRoomRead} read again before a frame is drawn, to compare. */
    private final float[] mBarRoomNow = new float[7];

    /**
     * Reads what the glass from the bar stands in ({@link CommandPaletteBarRoom}) into {@code out}:
     * the room from {@code top} to {@code bottom}, the bar where it is drawn now (NaN while it is
     * not shown) and the top of the keyboard or the extra keys (NaN when none stand up).
     */
    private void readBarRoom(@NonNull float[] out, float top, float bottom) {
        mHost.getLocationOnScreen(mLocation);
        int hostX = mLocation[0];
        int hostY = mLocation[1];
        float barLeft = Float.NaN, barTop = Float.NaN, barRight = Float.NaN, barBottom = Float.NaN;
        if (mTrmxHost.barOnScreen(mScratchRect)) {
            barLeft = mScratchRect.left - hostX;
            barTop = mScratchRect.top - hostY;
            barRight = mScratchRect.right - hostX;
            barBottom = mScratchRect.bottom - hostY;
        }
        float keysTop = Float.NaN;
        // With no bar shown the dock stands over the page's foot: the glass stays above it too.
        boolean noBar = Float.isNaN(barTop);
        // While the card opens the keys are read where the stack settles (the Home gesture raises
        // the keyboard and the palette is placed while it still slides in).
        View stack = mPaletteHost.findView(R.id.docked_keyboard_host);
        com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard keyboardNow =
            mPaletteHost.inAppKeyboard();
        boolean keyboardUp = keyboardNow != null && keyboardNow.isVisible();
        float stackTravel = stack == null ? 0f : mKeysUnder.aheadPx(mPaletteHost.dockedKeyboardTravelPx(),
            keyboardUp, mOpen && Math.abs(mProgress.value - 1f) < 0.002f);
        for (int id : BAR_ROOM_KEYS) {
            if (id == R.id.docked_keyboard_host && !noBar) continue;
            View keys = mPaletteHost.findView(id);
            if (keys == null || !keys.isShown() || keys.getHeight() <= 0) continue;
            keys.getLocationOnScreen(mLocation);
            // Only what rides on the stack travels with it: a floating keyboard's container is
            // reparented outside it and is read where it is drawn.
            float keyTop = CommandPaletteBarRoom.settledTopPx(mLocation[1] - hostY,
                stackTravel, keyboardUp && isInside(keys, stack));
            keysTop = Float.isNaN(keysTop) ? keyTop : Math.min(keysTop, keyTop);
        }
        out[0] = top;
        out[1] = bottom;
        out[2] = barLeft;
        out[3] = barTop;
        out[4] = barRight;
        out[5] = keysTop;
        out[6] = barBottom;
    }

    /**
     * The top of the room the glass from the bar stands in, in the palette host's own
     * coordinates: below the status bar and the camera's cutout as the window has them, never a
     * view's place in the pages. Round 6 (pong, build 25dc7048d): read off v1's terminal host,
     * which Trmx's stacked places carry up with Home while a Workspace is in front, the room began
     * far above the screen and the palette opened from a Workspace stood above the status bar.
     */
    private float barRoomTopPx() {
        androidx.core.view.WindowInsetsCompat insets =
            androidx.core.view.ViewCompat.getRootWindowInsets(mHost);
        int inset = insets == null ? 0 : insets.getInsets(
            androidx.core.view.WindowInsetsCompat.Type.statusBars()
                | androidx.core.view.WindowInsetsCompat.Type.displayCutout()).top;
        mHost.getLocationInWindow(mLocation);
        float underStatus = Math.max(0f, inset - mLocation[1]);
        float topBar = mTopRow.topRowBottomOnScreen();
        if (!Float.isNaN(topBar)) {
            mHost.getLocationOnScreen(mLocation);
            topBar -= mLocation[1];
        }
        return CommandPaletteBarRoom.roomTopPx(underStatus, topBar);
    }

    /**
     * The top on screen of the keys drawn outside the bottom stack (a floating keyboard), where
     * drawn, or NaN. Keys in the stack ride under the Dock and never stand above it; read where they
     * settle, mid-slide they would seem to.
     */
    private float floatingKeysTopOnScreen() {
        View stack = mPaletteHost.findView(R.id.docked_keyboard_host);
        float top = Float.NaN;
        for (int id : BAR_ROOM_KEYS) {
            if (id == R.id.docked_keyboard_host) continue;
            View keys = mPaletteHost.findView(id);
            if (keys == null || !keys.isShown() || keys.getHeight() <= 0 || isInside(keys, stack)) continue;
            keys.getLocationOnScreen(mKeysAt);
            top = Float.isNaN(top) ? mKeysAt[1] : Math.min(top, mKeysAt[1]);
        }
        return top;
    }

    /** Where {@link #floatingKeysTopOnScreen} reads keys, apart from the host's {@link #mLocation}. */
    private final int[] mKeysAt = new int[2];

    /** Whether {@code view} is {@code ancestor} or stands somewhere inside it. */
    static boolean isInside(@NonNull View view, @Nullable View ancestor) {
        if (ancestor == null) return false;
        Object parent = view;
        while (parent != null) {
            if (parent == ancestor) return true;
            parent = parent instanceof View ? ((View) parent).getParent() : null;
        }
        return false;
    }

    /** The keys the glass stays above; the docked keyboard's container only while no Dock is shown. */
    private static final int[] BAR_ROOM_KEYS = {R.id.inapp_keyboard_container,
        R.id.docked_keyboard_host};

    /**
     * The control bar moved (laid out again, or riding the stack): an open palette from the bar
     * checks where it stands once the window's pass is over ({@link #checkPlaceFromBar}). Riding a
     * keyboard the open card stands on, it is moved on the same frame: nothing is being laid out.
     */
    public void onBarMoved() {
        if (mOpen && mView != null && mKeysUnder.followed() && !mHost.isInLayout()) checkPlaceFromBar();
        else askPlaceCheck();
    }

    /** Books {@link #checkPlaceFromBar} after this pass, once, while the palette from the bar is open. */
    private void askPlaceCheck() {
        if (mPlaceCheckBooked || !mOpen) return;
        mPlaceCheckBooked = true;
        mHandler.post(mPlaceCheck);
    }

    private boolean mPlaceCheckBooked;
    private final Runnable mPlaceCheck = this::checkPlaceFromBar;

    /**
     * After a pass that moved the bar, the stack or the keyboard while the palette from the bar is
     * open: what it stands in is read again, and the glass placed again when any of it moved
     * since it was placed. Round 6 (emulator, 27): on the first open after an install the
     * keyboard the bar's search raised was still being laid out; the glass was placed on a
     * reading taken in the middle of that (inside the stack's layout, before the rest of the
     * window had its own), stood its whole height off the top of the screen, and nothing placed
     * it again. Read after the pass, every view has its layout and its translation.
     */
    private void checkPlaceFromBar() {
        mPlaceCheckBooked = false;
        if (!mOpen || mView == null) return;
        readBarRoom(mBarRoomNow, barRoomTopPx(), mHost.getHeight());
        if (java.util.Arrays.equals(mBarRoomNow, mBarRoomRead)) return;
        placeAgain();
    }

    /** The glass is placed again where it now stands, and moves there on its springs. */
    private void placeAgain() {
        resolveAnchor();
        // The Dock the card sprouts from rides up with the keyboard it raised: the sprout follows
        // it where it is now, so the card never grows from below the keys.
        resolveSeed(true);
        mView.setModalBounds(mModalBounds);
        mView.setOpenFrameWidth(openFrameWidth());
        // The height lands with the anchor: a room the keyboard shrank takes the glass down to it
        // on this frame, and it grows back on its spring.
        mHeight.value = Math.min(mHeight.value, barRoomHeight());
        aimHeight();
        applyFrame();
        kick();
    }

    /** The open glass's width, for the view's layout of its rows. */
    private float openFrameWidth() {
        return Float.isNaN(mOpenLeft) || Float.isNaN(mOpenRight)
            ? mHost.getWidth() - 2f * dp(SIDE_INSET) : mOpenRight - mOpenLeft;
    }

    /**
     * What takes its own touches even inside the modal bounds, in host coordinates: the in-app
     * keyboard wherever it stands (docked, on a side edge), the floating keyboard's frame with its
     * drag handle and resize grip, and the dock's rows. A floating keyboard lies over the page or
     * the terminal, so without these a key tap read as a tap outside and closed the palette.
     */
    @NonNull
    private float[] passThroughRects() {
        List<View> views = new ArrayList<>(4);
        views.add(mPaletteHost.findView(R.id.inapp_keyboard_container));
        views.add(mPaletteHost.findView(R.id.docked_keyboard_host));
        View floatingHost = mPaletteHost.findView(R.id.floating_keyboard_host);
        if (floatingHost instanceof ViewGroup && floatingHost.isShown()) {
            ViewGroup group = (ViewGroup) floatingHost;
            for (int i = 0; i < group.getChildCount(); i++) views.add(group.getChildAt(i));
        }
        mHost.getLocationOnScreen(mLocation);
        int hostX = mLocation[0];
        int hostY = mLocation[1];
        float[] out = new float[views.size() * 4];
        int n = 0;
        for (View view : views) {
            if (view == null || !view.isShown() || view.getWidth() <= 0 || view.getHeight() <= 0)
                continue;
            view.getLocationOnScreen(mLocation);
            out[n++] = mLocation[0] - hostX;
            out[n++] = mLocation[1] - hostY;
            out[n++] = mLocation[0] - hostX + view.getWidth();
            out[n++] = mLocation[1] - hostY + view.getHeight();
        }
        return n == out.length ? out : java.util.Arrays.copyOf(out, n);
    }

    private float terminalTop() {
        View terminal = mPaletteHost.findView(R.id.terminal_surface_host);
        if (terminal == null) return 0f;
        terminal.getLocationOnScreen(mLocation);
        int terminalTop = mLocation[1];
        mHost.getLocationOnScreen(mLocation);
        return terminalTop - mLocation[1];
    }

    private float terminalBottom() {
        View terminal = mPaletteHost.findView(R.id.terminal_surface_host);
        if (terminal == null) return mHost.getHeight();
        return terminalTop() + terminal.getHeight();
    }

    private float targetHeight() {
        // The results grow with their count up to the tiles' cap, then scroll inside; the room
        // above the bar and the keys still bounds it.
        return CommandPaletteBarRoom.heightFor(true, mView.chromeHeight(),
            mView.wantedResultsHeight(), mMaxHeightPx, barRoomHeight());
    }

    private boolean isReducedMotion() {
        return com.termux.app.ReducedMotion.isEnabled(mUiContext);
    }

    // ------------------------------------------------------------------ content

    private void rebuildRows() {
        List<CommandPaletteView.Row> rows = new ArrayList<>();
        mRowEntries.clear();
        mTapOnly.clear();
        mRowIcons.clear();
        mRowGlyphs.clear();
        switch (mMode) {
            case ARGUMENT:
                rows.add(CommandPaletteView.Row.notice(mUiContext
                    .getString(R.string.palette_argument_notice, upper(mCrumb))));
                mRowEntries.add(null);
                break;
            case CAPTURE:
                rows.add(CommandPaletteView.Row.notice(captureNotice()));
                mRowEntries.add(null);
                break;
            case CHOICES:
                buildChoiceRows(rows);
                break;
            case LIST:
            default:
                buildListRows(rows);
                break;
        }
        mRows = rows;
        clampFocus();
        applyGlance();
        mView.setRows(rows, mFocus);
        mView.setHeader(headerMeta(), mCrumb);
        mView.setQuery(mQuery, mUiContext.getString(R.string.palette_search_hint));
        mView.setQueryCursor(clampedQueryCursor());
        aimHeight();
        kick();
    }

    /** The capture row's single line of guidance: the dead end first, then a conflict warning. */
    @NonNull
    private String captureNotice() {
        if (mCaptureNeedsKeyEvent)
            return mUiContext.getString(R.string.palette_capture_needs_key_event);
        return mCaptureConflict == null
            ? mUiContext.getString(R.string.palette_capture_notice, mCrumb)
            : mUiContext.getString(R.string.palette_capture_conflict, mCaptureConflict);
    }

    private void buildChoiceRows(@NonNull List<CommandPaletteView.Row> rows) {
        CommandPaletteFilter.Entry pending = mPendingEntry;
        if (pending == null || pending.argumentChoices == null) return;
        rows.add(CommandPaletteView.Row.category(upper(mCrumb)));
        mRowEntries.add(null);
        String needle = mQuery.trim().toLowerCase(Locale.US);
        for (String choice : pending.argumentChoices) {
            if (!needle.isEmpty() && !choice.toLowerCase(Locale.US).contains(needle)) continue;
            rows.add(CommandPaletteView.Row.entry(choice, null, "⏎", true));
            mRowEntries.add(withArgument(pending, choice));
        }
    }

    private void buildListRows(@NonNull List<CommandPaletteView.Row> rows) {
        // A leading ">" limits the search to launcher actions; ">" alone browses them all.
        CommandPaletteRanking.Query query = CommandPaletteRanking.Query.parse(mQuery);
        if (query.shell) {
            buildShellRows(rows, query);
            return;
        }
        if (!query.actionsOnly) {
            buildBarRows(rows, query);
            return;
        }
        boolean searching = !query.text.isEmpty();
        List<CommandPaletteFilter.Entry> ranked = searching ? extend(rankRest(query), query)
            : new ArrayList<>(mEntries);
        if (ranked.isEmpty()) {
            rows.add(CommandPaletteView.Row.notice(
                mUiContext.getString(R.string.palette_no_action_match, upper(query.text))));
            mRowEntries.add(null);
            return;
        }
        // A ranked result is one flat list: grouping it would fight the ranking. Only the
        // unfiltered view carries the category rules.
        if (searching) {
            for (CommandPaletteFilter.Entry entry : ranked) addEntryRow(rows, entry);
            return;
        }
        Map<String, List<CommandPaletteFilter.Entry>> byCategory = new LinkedHashMap<>();
        for (CommandPaletteFilter.Entry entry : ranked) {
            List<CommandPaletteFilter.Entry> group = byCategory.get(entry.category);
            if (group == null) {
                group = new ArrayList<>();
                byCategory.put(entry.category, group);
            }
            group.add(entry);
        }
        for (Map.Entry<String, List<CommandPaletteFilter.Entry>> group : byCategory.entrySet()) {
            rows.add(CommandPaletteView.Row.category(
                upper(TerminalCommandPalette.categoryLabel(mUiContext, group.getKey()))));
            mRowEntries.add(null);
            for (CommandPaletteFilter.Entry entry : group.getValue()) addEntryRow(rows, entry);
        }
    }

    /**
     * The rows for a typed query that is not actions-only: one list, no headers, apps, actions,
     * sessions and contacts ranked together ({@link CommandPaletteTrmxSet#rankSearch}), the best
     * match first so the focused first row is what Enter runs. Nothing typed shows the most-used
     * tiles.
     */
    private void buildBarRows(@NonNull List<CommandPaletteView.Row> rows,
                              @NonNull CommandPaletteRanking.Query query) {
        if (query.text.isEmpty()) {
            buildMostUsedTiles(rows);
            return;
        }
        Map<String, com.termux.app.launcher.model.LauncherAppEntry> appsByKey = new java.util.HashMap<>();
        List<CommandPaletteFilter.Entry> found = CommandPaletteTrmxSet.rankSearch(mUiContext,
            mAppProvider.getAllApps(), query.text, restCandidates(query),
            mAppUsage, mRowUsage, mQueryMemory.picksFor(mQuery, System.currentTimeMillis()),
            mTrmxHost::windowOpen, mAppShortcuts, TerminalCommandPalette.SEARCH_ROWS, appsByKey);
        boolean direct = !found.isEmpty();
        found = extend(found, query);
        for (CommandPaletteFilter.Entry entry : found) {
            com.termux.app.launcher.model.LauncherAppEntry app = appsByKey.get(entry.iconKey);
            if (app != null) {
                putRowIcon(entry.iconKey, app);
            }
            addEntryRow(rows, entry);
        }
        if (!direct) {
            // No name matched: the shell is offered, never taken.
            if (offersShell()) {
                // With nothing else listed the keys reach it at once; under other rows, a tap.
                addEntryRow(rows, TerminalCommandPalette.buildShellEntry(mUiContext, query.text,
                    found.isEmpty() ? "↑ ⏎" : ""));
            } else if (found.isEmpty()) {
                rows.add(CommandPaletteView.Row.notice(
                    mUiContext.getString(R.string.palette_no_match, upper(mQuery))));
                mRowEntries.add(null);
            }
        }
        if (!mContactsAccess && !mContactsRequested)
            addEntryRow(rows, TerminalCommandPalette.buildContactsAllowEntry(mUiContext));
    }

    /**
     * {@code direct} with the synonym, settings and guide rows under it
     * ({@link CommandPaletteExtras}), once their index is in; alone until then.
     */
    @NonNull
    private List<CommandPaletteFilter.Entry> extend(
        @NonNull List<CommandPaletteFilter.Entry> direct,
        @NonNull CommandPaletteRanking.Query query) {
        CommandPaletteExtras.Index index = mExtras;
        if (index == null) {
            loadExtras();
            return direct;
        }
        List<CommandPaletteFilter.Entry> rows = CommandPaletteExtras.extend(direct, mEntries,
            index, query.text, query.actionsOnly, new CommandPaletteExtras.Labels(
                mUiContext.getString(R.string.palette_hint_settings),
                mUiContext.getString(R.string.palette_hint_edit_mode),
                mUiContext.getString(R.string.palette_hint_guide)),
            mQueryMemory.picksFor(mQuery, System.currentTimeMillis()));
        for (CommandPaletteFilter.Entry row : rows)
            if (!direct.contains(row) && CommandPaletteExtras.needsTap(row)) mTapOnly.add(row);
        return rows;
    }

    private void loadExtras() {
        if (mExtrasAsked || !mOpen) return;
        mExtrasAsked = true;
        int show = mExtrasShow;
        CommandPaletteExtraIndex.load(mUiContext, mSources, index -> {
            if (show != mExtrasShow || !mOpen) return;
            mExtras = index;
            if (mMode == Mode.LIST && !mQuery.trim().isEmpty()) rebuildAroundPick();
        });
    }

    /** New rows push the shell row down: a pick of it goes along, and none lands on what took its place. */
    private void rebuildAroundPick() {
        boolean shellPicked = mHeldRowPicked && mFocus >= 0 && mFocus < mRowEntries.size()
            && isShell(mRowEntries.get(mFocus));
        mHeldRowPicked = false;
        rebuildRows();
        for (int i = 0; shellPicked && i < mRowEntries.size(); i++) {
            CommandPaletteFilter.Entry row = mRowEntries.get(i);
            if (row == null || !isShell(row)) continue;
            mFocus = i;
            mHeldRowPicked = true;
            mView.setRows(mRows, mFocus);
            return;
        }
    }

    private void dropExtras() {
        mExtras = null;
        mExtrasAsked = false;
        mExtrasShow++;
    }

    /** A line starting with {@code !}: the command it holds, one Enter away. */
    private void buildShellRows(@NonNull List<CommandPaletteView.Row> rows,
                                @NonNull CommandPaletteRanking.Query query) {
        if (offersShell() && !query.text.isEmpty()) {
            addEntryRow(rows, TerminalCommandPalette.buildShellEntry(mUiContext, query.text, "⏎"));
            return;
        }
        rows.add(CommandPaletteView.Row.notice(mUiContext.getString(offersShell()
            ? R.string.palette_shell_empty : R.string.palette_shell_no_terminal)));
        mRowEntries.add(null);
    }

    /** With no terminal in front there is no shell to hand a command to. */
    private boolean offersShell() {
        return CommandPaletteDoor.offersTerminalRows(mTrmxHost.front());
    }

    /**
     * The empty query: the rows the user uses most (actions and contacts run here, apps opened
     * anywhere, by decayed use, {@link CommandPaletteStrip#pickTileKeys} ranking them), the apps in
     * reach behind the others, All apps as one tile among them and two people last. Typing replaces
     * them with the results.
     */
    private void buildMostUsedTiles(@NonNull List<CommandPaletteView.Row> rows) {
        TileResolver resolver = new TileResolver();
        List<String> starred = new ArrayList<>();
        if (mContactsAccess) {
            for (CommandPaletteContacts.Contact contact : mContacts) {
                if (contact.starred) starred.add(CommandPaletteStrip.contactKey(contact.contactId,
                    contact.lookupKey, contact.firstNumber()));
            }
        }
        List<String> keys = CommandPaletteStrip.pickTileKeys(
            CommandPaletteStrip.tileUsage(mRowUsage, mAppUsage), mAppsInReach,
            CommandPaletteStrip.people(mRowUsage, starred, resolver::canResolve), resolver::canResolve,
            DEFAULT_TILE_TOOLS, BAR_TILE_COUNT, CommandPaletteTrmxSet.TOOL_ALL_APPS);
        for (String key : keys) {
            CommandPaletteFilter.Entry entry = resolver.resolved.get(key);
            if (entry != null) addEntryRow(rows, entry);
        }
    }

    /**
     * The actions, contacts and sessions matching {@code query}, ordered by
     * {@link CommandPaletteRanking}; the apps have their own sections ({@link #buildBarRows}).
     */
    @NonNull
    private List<CommandPaletteFilter.Entry> rankRest(@NonNull CommandPaletteRanking.Query query) {
        return CommandPaletteRanking.rank(restCandidates(query), mAppUsage, mRowUsage,
            mQueryMemory.picksFor(mQuery, System.currentTimeMillis()));
    }

    /** The actions, sessions and (with access) contacts matching {@code query}, scored. */
    @NonNull
    private List<CommandPaletteRanking.Candidate> restCandidates(
        @NonNull CommandPaletteRanking.Query query) {
        List<CommandPaletteRanking.Candidate> candidates =
            CommandPaletteRanking.actionCandidates(mEntries, query.text);
        if (!query.actionsOnly) {
            CommandPaletteRanking.markWindows(candidates);
            if (mContactsAccess) {
                List<CommandPaletteContacts.Match> matches =
                    CommandPaletteContacts.filter(mContacts, query.text);
                // buildContactEntries projects the matches one to one, in order.
                List<CommandPaletteFilter.Entry> contacts =
                    TerminalCommandPalette.buildContactEntries(mUiContext, matches,
                        mContactShortcuts);
                for (int i = 0; i < contacts.size(); i++)
                    candidates.add(new CommandPaletteRanking.Candidate(contacts.get(i),
                        CommandPaletteRanking.Source.CONTACT, matches.get(i).score));
            }
        }
        return candidates;
    }

    private void addEntryRow(@NonNull List<CommandPaletteView.Row> rows,
                             @NonNull CommandPaletteFilter.Entry entry) {
        boolean contact = TerminalCommandPalette.CATEGORY_CONTACTS.equals(entry.category)
            && !isContactsAllow(entry);
        String description = entry.enabled ? entry.subtitle : entry.disabledReason;
        // Every row a hold can bind says so, the way app rows already do in their own subtitle.
        if (entry.enabled && !entry.isAppRow()
            && TerminalCommandPalette.isBindable(entry)) {
            description = description == null || description.isEmpty()
                ? mUiContext.getString(R.string.palette_row_hold_to_bind)
                : mUiContext.getString(R.string.palette_row_subtitle_hold_to_bind, description);
        }
        String shortcut = entry.shortcutLabel();
        Drawable callIcon = contact ? callIcon() : null;
        // An app's icon already says it is an app; the word stays for the screen reader.
        CommandPaletteView.Row row = CommandPaletteView.Row.entry(entry.title, description, shortcut,
            entry.isAppRow() && entry.hint == null ? "" : shortcut, entry.enabled,
            entry.iconKey != null ? mRowIcons.get(entry.iconKey)
                : CommandPalettePlaceRows.CATEGORY_WINDOWS.equals(entry.category)
                    ? windowIcon() : null,
            // A contact row carries its call button; no other row has one, the allow row included.
            // A search result and a most-used tile alike: the icon loads with the first one.
            callIcon != null ? new CommandPaletteView.Row.Action(callIcon) : null);
        if (contact) row = row.withInitials(CommandPaletteTiles.initials(entry.title));
        else if (entry.iconKey != null && mRowGlyphs.contains(entry.iconKey)) row = row.withGlyph();
        rows.add(row);
        mRowEntries.add(entry);
    }

    @NonNull
    private String headerMeta() {
        if (mMode == Mode.CAPTURE)
            return mUiContext.getString(R.string.palette_meta_awaiting_key);
        if (mMode == Mode.ARGUMENT)
            return mUiContext.getString(R.string.palette_meta_awaiting_value);
        // Nothing typed and nothing revealed: a "0 results" count would read as a failed search
        // rather than as a search box waiting for one.
        if (mMode == Mode.LIST && mQuery.trim().isEmpty())
            return mUiContext.getString(R.string.palette_meta_idle);
        boolean shell = CommandPaletteRanking.Query.parse(mQuery).shell;
        int count = 0;
        for (CommandPaletteFilter.Entry entry : mRowEntries)
            if (entry != null && !isContactsAllow(entry) && (shell || !isShell(entry))) count++;
        boolean actions = CommandPaletteTiles.countsActions(mQuery);
        return mUiContext.getResources().getQuantityString(
            actions ? R.plurals.palette_meta_actions : R.plurals.palette_meta_results,
            count, count);
    }

    private void clampFocus() {
        if (mRowEntries.isEmpty()) {
            mFocus = -1;
            return;
        }
        CommandPaletteFilter.Entry focused = mFocus < 0 || mFocus >= mRowEntries.size()
            ? null : mRowEntries.get(mFocus);
        // Rows can change under the selection (apps and contacts load late): it never slides onto
        // the shell's row by itself.
        if (focused == null || ((isShell(focused) || mTapOnly.contains(focused)) && !mHeldRowPicked))
            mFocus = firstSelectable();
    }

    /**
     * The row a fresh query focuses. Never the allow row, and the shell's only when the line asked
     * for the shell: an unmatched search leaves nothing for ⏎ to run. Nor anything when the best
     * row takes a tap: ⏎ does not fall through to the next one.
     */
    private int firstSelectable() {
        boolean shell = CommandPaletteRanking.Query.parse(mQuery).shell;
        for (int i = 0; i < mRowEntries.size(); i++) {
            CommandPaletteFilter.Entry entry = mRowEntries.get(i);
            if (entry != null && !isContactsAllow(entry) && (shell || !isShell(entry)))
                return mTapOnly.contains(entry) ? -1 : i;
        }
        return -1;
    }

    private static boolean isShell(@NonNull CommandPaletteFilter.Entry entry) {
        return TerminalCommandPalette.TOOL_RUN_IN_SHELL.equals(entry.toolName);
    }

    private static boolean isContactsAllow(@NonNull CommandPaletteFilter.Entry entry) {
        return TerminalCommandPalette.TOOL_CONTACTS_ALLOW.equals(entry.toolName);
    }

    /**
     * An arrow on the results: Up to the line above, a weaker match, and Down back toward the best
     * one beside the query line ({@link CommandPaletteTiles#step}). Stops at the ends.
     */
    private void moveFocus(@NonNull CommandPaletteTiles.Way way) {
        if (mView == null || mRowEntries.isEmpty()) return;
        mOnTiles = true;
        int next = mView.step(mFocus, way);
        if (next == mFocus) return;
        mFocus = next;
        CommandPaletteFilter.Entry picked = mRowEntries.get(next);
        mHeldRowPicked = picked != null && (isShell(picked) || mTapOnly.contains(picked));
        mView.setRows(mRows, mFocus);
        aimHeight();
        playTick();
        kick();
    }

    /**
     * Turns tile keys back into rows for one rebuild, reading each cache at most once: the app
     * cache by stable id and the actions by row key are indexed on first need.
     */
    private final class TileResolver {
        final Map<String, CommandPaletteFilter.Entry> resolved = new HashMap<>();
        @Nullable private Map<String, com.termux.app.launcher.model.LauncherAppEntry> mApps;
        @Nullable private Map<String, CommandPaletteFilter.Entry> mActions;

        boolean canResolve(@NonNull String key) {
            if (!resolved.containsKey(key)) resolved.put(key, resolve(key));
            return resolved.get(key) != null;
        }

        /**
         * The row a tile key names now, or null when it names nothing that can run: an app no
         * longer installed (or not in the warm cache yet), a contact without access or not
         * loaded, an action that is gone, disabled or asks for more. Built the way the palette
         * builds that row, so a tile runs exactly as its row would.
         */
        @Nullable
        private CommandPaletteFilter.Entry resolve(@NonNull String key) {
            String tool = CommandPaletteStrip.toolOf(key);
            if (LauncherToolRegistry.TOOL_APP_LAUNCH.equals(tool)) return resolveApp(key);
            if (LauncherToolRegistry.TOOL_CONTACT_OPEN.equals(tool)) return resolveContact(key);
            if (CommandPaletteTrmxSet.TOOL_ALL_APPS.equals(tool)) return resolveAllApps();
            if (mActions == null) {
                mActions = new HashMap<>();
                for (CommandPaletteFilter.Entry entry : mEntries) {
                    // A submenu or a prompt asks for more than a tap; a tile only runs.
                    if (!entry.enabled || entry.isSubmenu() || entry.isArgumentPrompt()) continue;
                    String rowKey = CommandPaletteActionStats.keyFor(entry);
                    if (!mActions.containsKey(rowKey)) mActions.put(rowKey, entry);
                }
            }
            return mActions.get(key);
        }

        /** The All apps row, a tile among the most used. */
        @NonNull
        private CommandPaletteFilter.Entry resolveAllApps() {
            CommandPaletteTrmxSet.Row row =
                new CommandPaletteTrmxSet.Row(CommandPaletteTrmxSet.Section.ALL_APPS, null);
            return CommandPaletteTrmxSet.entryFor(mUiContext, row,
                CommandPaletteTrmxSet.hintText(mUiContext,
                    CommandPaletteTrmxSet.hintOf(row, mTrmxHost::windowOpen)),
                java.util.Collections.<String, String>emptyMap());
        }

        @Nullable
        private CommandPaletteFilter.Entry resolveApp(@NonNull String key) {
            JSONObject arguments = CommandPaletteStrip.argumentsOf(key);
            String stableId = arguments == null ? "" : arguments.optString("query", "");
            if (stableId.isEmpty()) return null;
            // The warm cache only: a tile never waits on a PackageManager sweep.
            if (mApps == null) {
                mApps = new HashMap<>();
                for (com.termux.app.launcher.model.LauncherAppEntry app
                    : mAppProvider.getAllApps())
                    mApps.put(app.appRef.stableId(), app);
            }
            com.termux.app.launcher.model.LauncherAppEntry app = mApps.get(stableId);
            if (app == null || CommandPaletteTrmxSet.isLauncherItself(mUiContext, app)) return null;
            // A tile opens an app as the app rows do, ending in the same hint.
            CommandPaletteTrmxSet.Row row =
                new CommandPaletteTrmxSet.Row(CommandPaletteTrmxSet.sectionOf(app), app);
            CommandPaletteFilter.Entry entry = CommandPaletteTrmxSet.entryFor(mUiContext, row,
                CommandPaletteTrmxSet.hintText(mUiContext,
                    CommandPaletteTrmxSet.hintOf(row, mTrmxHost::windowOpen)), mAppShortcuts);
            if (entry.iconKey != null) putRowIcon(entry.iconKey, app);
            return entry;
        }

        @Nullable
        private CommandPaletteFilter.Entry resolveContact(@NonNull String key) {
            CommandPaletteContacts.Contact contact = tileContact(key);
            if (contact == null) return null;
            JSONObject arguments = CommandPaletteStrip.argumentsOf(key);
            String number = arguments == null ? "" : arguments.optString("number", "");
            List<CommandPaletteFilter.Entry> rows = TerminalCommandPalette.buildContactEntries(
                mUiContext, java.util.Collections.singletonList(
                    new CommandPaletteContacts.Match(contact, number)), mContactShortcuts);
            return rows.isEmpty() ? null : rows.get(0);
        }
    }

    /**
     * The contact a tile key names, from the contact cache; null before the first one has loaded
     * (the tiles fill in when it lands) and without contact access.
     */
    @Nullable
    private CommandPaletteContacts.Contact tileContact(@NonNull String key) {
        if (!mContactsAccess) return null;
        JSONObject arguments = CommandPaletteStrip.argumentsOf(key);
        long contactId = arguments == null ? -1 : arguments.optLong("contact_id", -1);
        if (contactId < 0) return null;
        for (CommandPaletteContacts.Contact contact : mContacts)
            if (contact.contactId == contactId) return contact;
        return null;
    }

    // ------------------------------------------------------------------ input

    /** Assigning a binding needs the raw chord, so capture is the one mode bindings wait out. */
    @Override
    public boolean yieldsToBindings() {
        return mMode != Mode.CAPTURE;
    }

    @Override
    public boolean interceptKeyValue(@NonNull KeyValue value, boolean ctrl, boolean alt,
                                     boolean shift) {
        if (!mOpen) return false;
        if (mMode == Mode.CAPTURE) return interceptCaptureKeyValue(value, ctrl, alt, shift);
        return mKeys.interceptKeyValue(value, ctrl, alt, shift);
    }

    /** Hardware and external-keyboard strokes, claimed before the terminal writes them. */
    public boolean handleHardwareKey(int keyCode, @NonNull KeyEvent event) {
        if (!mOpen) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        // Capture routes first, before handleKeyCode's Esc -> collapse(): in CAPTURE, Esc backs out
        // to the list rather than closing the palette, and routing first is also what guarantees
        // Esc, Enter and Backspace can never be captured as the bound key.
        if (mMode == Mode.CAPTURE) return handleCaptureKey(keyCode, event);
        // Ctrl/Alt+⏎ on the focused row starts a capture; ⏎ alone stays "run".
        if ((keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
            && (event.isCtrlPressed() || event.isAltPressed())) {
            beginCaptureFocused();
            return true;
        }
        return mKeys.handleKeyDown(keyCode, event);
    }

    /**
     * Text committed by a system IME, claimed before the terminal writes it. The twin of
     * {@link #handleHardwareKey}: a third-party keyboard sends the overlay no key events at all, so
     * without this the palette opens on a modifier chord and then ignores everything typed into it.
     */
    public boolean handleSoftKeyboardCodePoint(int codePoint, boolean ctrlDown) {
        if (!mOpen) return typedOnTheWayUp(codePoint, ctrlDown);
        if (mMode == Mode.CAPTURE) {
            // Committed text is a dead end for a capture: a binding needs a key code and a
            // modifier state, and neither survives the trip through the InputConnection. Swallowed
            // silently it would read as a broken palette, so the capture says so.
            noteCaptureNeedsKeyEvent();
            return true;
        }
        // Ctrl+⏎ starts a capture, as from a hardware keyboard, rather than running the row.
        if (ctrlDown && (codePoint == '\r' || codePoint == '\n')) {
            beginCaptureFocused();
            return true;
        }
        return mKeys.handleCodePoint(codePoint, ctrlDown);
    }

    /** What the query's keys do. Up and down walk the list; left and right walk the query. */
    private final class Keys implements com.termux.app.terminal.inappkeyboard.FieldIntake.Editor {
        @Override public boolean isActive() { return mOpen; }

        @Nullable
        @Override
        public com.termux.app.terminal.inappkeyboard.FieldEditor.Field editableField() {
            return mQueryField;
        }

        @Override public void onText(@NonNull String text, boolean ctrl, boolean alt) {
            appendText(text);
        }

        @Override public void onBackspace() { backspace(); }
        @Override public void onCommit() { commit(); }
        @Override public void onCursor(int delta) { moveAlong(delta); }
        @Override public void onLine(int delta) {
            moveFocus(delta > 0 ? CommandPaletteTiles.Way.DOWN : CommandPaletteTiles.Way.UP);
        }
        @Override public boolean onKeyCode(int keyCode) { return handleKeyCode(keyCode); }
    }

    private boolean handleKeyCode(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP: moveFocus(CommandPaletteTiles.Way.UP); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: moveFocus(CommandPaletteTiles.Way.DOWN); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: moveAlong(-1); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: moveAlong(1); return true;
            case KeyEvent.KEYCODE_DEL: backspace(); return true;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER: commit(); return true;
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_BACK: collapse(); return true;
            default: return false;
        }
    }


    private void appendText(@NonNull String text) {
        if (text.isEmpty()) return;
        // The space bar is also the palette's own gesture seat, so a trailing space from the
        // opening swipe must not become a filter that matches nothing.
        if (mQuery.isEmpty() && mMode != Mode.ARGUMENT && text.trim().isEmpty()) return;
        int cursor = clampedQueryCursor();
        mQuery = mQuery.substring(0, cursor) + text + mQuery.substring(cursor);
        mQueryCursor = cursor + text.length();
        onQueryChanged();
    }

    private void backspace() {
        if (mQuery.isEmpty()) {
            if (mMode != Mode.LIST) popMode();
            return;
        }
        int cursor = clampedQueryCursor();
        if (cursor <= 0) return;
        mQuery = mQuery.substring(0, cursor - 1) + mQuery.substring(cursor);
        mQueryCursor = cursor - 1;
        onQueryChanged();
    }

    private int clampedQueryCursor() {
        return Math.max(0, Math.min(mQueryCursor, mQuery.length()));
    }

    /**
     * Whether Up or Down walked onto the results: Left and Right then go along their lines, until
     * the query changes.
     */
    private boolean mOnTiles;

    /** Left or Right: along the results once an arrow walked onto them, or with nothing typed to edit; else the caret. */
    private void moveAlong(int delta) {
        if (delta != 0 && mMode != Mode.ARGUMENT && (mOnTiles || mQuery.isEmpty()))
            moveFocus(delta < 0 ? CommandPaletteTiles.Way.LEFT : CommandPaletteTiles.Way.RIGHT);
        else moveQueryCursor(delta);
    }

    private void moveQueryCursor(int delta) {
        if (mQuery.isEmpty()) return;
        int moved = Math.max(0, Math.min(clampedQueryCursor() + delta, mQuery.length()));
        if (moved == mQueryCursor) return;
        mQueryCursor = moved;
        if (mView != null) mView.setQueryCursor(mQueryCursor);
    }

    private void onQueryChanged() {
        mGlanceOffer = false;
        mOnTiles = false;
        if (mMode == Mode.ARGUMENT) {
            // Nothing is focusable in argument mode; the buffer itself is the target.
            mFocus = -1;
            mView.setQuery("", "");
            mView.setArgumentMode(true, argumentPlaceholder(), mQuery);
            mView.setQueryCursor(clampedQueryCursor());
            mView.setHeader(headerMeta(), mCrumb);
            return;
        }
        mFocus = -1;
        mHeldRowPicked = false;
        rebuildRows();
    }

    /**
     * The palette's own permission result: contact search goes live
     * from here, wherever the request was made from.
     */
    public void onContactsAccessChanged(boolean granted) {
        mContactsAccess = granted;
        if (!granted) return;
        CommandPaletteContacts.load(mUiContext, this::onContactsLoaded);
        if (mOpen && mMode == Mode.LIST && !mQuery.trim().isEmpty()) rebuildRows();
    }

    private void onContactsLoaded(@NonNull List<CommandPaletteContacts.Contact> contacts) {
        mContacts = contacts;
        // The tiles the empty query offers can hold a contact.
        if (mOpen && mMode == Mode.LIST) rebuildRows();
    }

    /** The icon {@code app}'s row wears; one of the launcher's own is a copy, for the view to ink. */
    private void putRowIcon(@NonNull String key, @NonNull com.termux.app.launcher.model.LauncherAppEntry app) {
        Drawable artwork = LauncherAppDataProvider.artworkFor(mUiContext, app, android.graphics.Color.WHITE);
        if (artwork == null) return;
        mRowIcons.put(key, artwork);
        if (com.termux.app.launcher.LauncherEntries.wearsGlyph(app)) mRowGlyphs.add(key);
    }

    /** The glyph a window jump row wears, so it is not a blank tile. */
    @Nullable
    private Drawable windowIcon() {
        if (mWindowIcon == null)
            mWindowIcon = ContextCompat.getDrawable(mUiContext, R.drawable.ic_ms_terminal);
        return mWindowIcon;
    }

    /** The phone inside a contact row's call chip; the view inks it for the chip. */
    @Nullable
    private Drawable callIcon() {
        if (mCallIcon == null) {
            Drawable icon = ContextCompat.getDrawable(mUiContext, R.drawable.ic_palette_dial);
            mCallIcon = icon == null ? null : icon.mutate();
        }
        return mCallIcon;
    }

    /**
     * The allow row, picked: asks for contact access once per show. The row
     * leaves with the ask, and a refusal keeps it away for the rest of the
     * show; the system keeps its own "ask no more" decision.
     */
    private void requestContactsAccess() {
        if (mContactsAccess || mContactsRequested) return;
        mContactsRequested = true;
        rebuildRows();
        mPaletteHost.requestContactsPermission();
    }

    private void popMode() {
        mMode = Mode.LIST;
        mCrumb = "";
        mPendingEntry = null;
        // Backing out abandons the pick that led here.
        mPickQuery = null;
        mPickKey = null;
        mQuery = "";
        mQueryCursor = 0;
        mCaptureStroke = "";
        mCaptureConflict = null;
        mFocus = 0;
        mView.setArgumentMode(false, "", "");
        rebuildRows();
    }

    // ------------------------------------------------------------------ key capture

    /** Head of the argument row while capturing, in place of the default "arg ❯". */
    private static final String CAPTURE_PROMPT = "key ❯";

    /**
     * Starts capturing a key for a row the binding file can address: an app, a contact, or an
     * action that runs as it stands ({@link TerminalCommandPalette#isBindable}).
     */
    private void beginCapture(@NonNull CommandPaletteFilter.Entry entry) {
        if (!TerminalCommandPalette.isBindable(entry)) return;
        mMode = Mode.CAPTURE;
        mPendingEntry = entry;
        mCrumb = entry.title;
        mQuery = "";
        mQueryCursor = 0;
        mCaptureStroke = "";
        mCaptureConflict = null;
        mCaptureNeedsKeyEvent = false;
        mFocus = -1;
        applyCaptureRow();
        rebuildRows();
        playTick();
    }

    /** Capture the focused row, if it is one that can be bound. */
    private void beginCaptureFocused() {
        if (mMode != Mode.LIST || mFocus < 0 || mFocus >= mRowEntries.size()) return;
        CommandPaletteFilter.Entry entry = mRowEntries.get(mFocus);
        if (entry != null) beginCapture(entry);
    }

    private void applyCaptureRow() {
        if (mView == null) return;
        mView.setQuery("", "");
        mView.setArgumentMode(true,
            mUiContext.getString(R.string.palette_capture_placeholder), mCaptureStroke,
            CAPTURE_PROMPT);
    }

    /** Hardware strokes while capturing. Every branch returns true: nothing may reach the shell. */
    private boolean handleCaptureKey(int keyCode, @NonNull KeyEvent event) {
        return handleCaptureKeyCode(keyCode, event.isCtrlPressed(), event.isAltPressed(),
            event.isShiftPressed());
    }

    /**
     * The in-app keyboard while capturing. It carries the modifier flags itself, which is what lets
     * the overlay work on a phone with no physical keyboard — hardware-only capture would be dead UI
     * on most devices.
     */
    private boolean interceptCaptureKeyValue(@NonNull KeyValue value, boolean ctrl, boolean alt,
                                            boolean shift) {
        switch (value.getKind()) {
            case Char:
                noteCapturedStroke(CommandPaletteCaptureModel.strokeForChar(
                    value.getChar(), ctrl, alt, shift));
                return true;
            case Editing:
                switch (value.getEditing()) {
                    case SPACE_BAR:
                        noteCapturedStroke(CommandPaletteCaptureModel.strokeForChar(
                            ' ', ctrl, alt, shift));
                        break;
                    case BACKSPACE:
                        clearCapture();
                        break;
                    default:
                        break;
                }
                return true;
            case Keyevent:
                return handleCaptureKeyCode(value.getKeyevent(), ctrl, alt, shift);
            case Event:
                if (value.getEvent() == KeyValue.Event.ACTION) commitCapture();
                return true;
            default:
                // Swallowed, like every other unhandled value while the palette owns the keyboard.
                return true;
        }
    }

    /**
     * ⏎ saves, ⌫ clears, Esc backs out to the list. Documented consequence: enter, escape and
     * backspace cannot themselves be bound from the overlay — the conf file stays the escape hatch
     * for those.
     */
    private boolean handleCaptureKeyCode(int keyCode, boolean ctrl, boolean alt, boolean shift) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_BACK:
                popMode();
                return true;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                commitCapture();
                return true;
            case KeyEvent.KEYCODE_DEL:
                clearCapture();
                return true;
            default:
                noteCapturedStroke(
                    CommandPaletteCaptureModel.strokeFor(keyCode, ctrl, alt, shift));
                return true;
        }
    }

    private void clearCapture() {
        mCaptureStroke = "";
        mCaptureConflict = null;
        mCaptureNeedsKeyEvent = false;
        applyCaptureRow();
        rebuildRows();
    }

    /**
     * Committed IME text reached a capture. Recorded on the notice row rather than as a toast: the
     * user is holding a keyboard that will repeat this on every keystroke, and the row says it once.
     */
    private void noteCaptureNeedsKeyEvent() {
        if (mCaptureNeedsKeyEvent) return;
        mCaptureNeedsKeyEvent = true;
        rebuildRows();
    }

    /** A modifier-only press or an unmappable key code arrives as null and simply does nothing. */
    private void noteCapturedStroke(@Nullable String stroke) {
        if (stroke == null || stroke.isEmpty()) return;
        mCaptureStroke = stroke;
        mCaptureConflict = conflictFor(stroke);
        mCaptureNeedsKeyEvent = false;
        applyCaptureRow();
        rebuildRows();
        playTick();
    }

    /**
     * The tool already holding {@code stroke}, or null. Shown as a warning, never as a refusal:
     * "mentioning a sequence replaces the defaults for it" is the documented file semantics, so
     * blocking the save here would contradict the config model.
     */
    @Nullable
    private String conflictFor(@NonNull String stroke) {
        List<TerminalKeyBindingResolver.Claim> claims =
            TerminalKeyBindingResolver.getInstance().getBindings().get(stroke);
        if (claims == null) return null;
        for (TerminalKeyBindingResolver.Claim claim : claims) {
            if (!"unmap".equals(claim.toolName)) return claim.toolName;
        }
        return null;
    }

    private void commitCapture() {
        CommandPaletteFilter.Entry pending = mPendingEntry;
        if (pending == null) {
            popMode();
            return;
        }
        if (!CommandPaletteCaptureModel.isBindable(mCaptureStroke)) {
            AppNotice.show(mUiContext, R.string.palette_capture_needs_modifier, false);
            return;
        }
        String tool;
        List<String> arguments;
        if (pending.isAppRow()) {
            String stableId = pending.arguments == null
                ? "" : pending.arguments.optString("query", "");
            tool = LauncherToolRegistry.TOOL_APP_LAUNCH;
            // Every Linux app shares one package, so its binding always names the app itself.
            boolean linux = TerminalCommandPalette.CATEGORY_LINUX_APPS.equals(pending.category);
            arguments = stableId.isEmpty() ? java.util.Collections.<String>emptyList()
                : java.util.Collections.singletonList(CommandPaletteAppShortcuts
                    .bindingArgumentFor(stableId,
                        linux ? null : defaultStableIdForPackage(stableId)));
        } else if (TerminalCommandPalette.CATEGORY_CONTACTS.equals(pending.category)) {
            tool = LauncherToolRegistry.TOOL_CONTACT_OPEN;
            arguments = TerminalCommandPalette.contactBindingArguments(pending.arguments);
        } else {
            tool = pending.toolName;
            arguments = java.util.Collections.emptyList();
        }
        // An app or contact row names its target in its arguments; without one there is nothing
        // to bind. An action row carries none and needs none.
        if (pending.arguments != null && arguments.isEmpty()) {
            popMode();
            return;
        }
        // The row's own title becomes the binding's --label, so the keybind legend names the app
        // or the contact instead of repeating "Launch app" for every chord captured this way.
        // The file keeps bindings leader-relative: a chord typed under a Custom leader is written
        // as the leader's binding, so it moves with the leader (ADR 0042).
        String error = TerminalBindingConfigWriter.bind(
            TerminalKeyBindingResolver.getInstance().leader().canonicalSequence(mCaptureStroke),
            tool, arguments, pending.title);
        if (error != null) {
            Logger.logWarn(LOG_TAG, "Could not write binding: " + error);
            AppNotice.show(mUiContext, mUiContext.getString(R.string.palette_capture_failed, error), false);
            return;
        }
        mAppShortcuts = TerminalCommandPalette.buildAppShortcuts(mAppProvider);
        mContactShortcuts = TerminalCommandPalette.buildContactShortcuts();
        String saved = mUiContext.getString(R.string.palette_capture_saved,
            CommandPaletteFilter.compactStroke(mCaptureStroke), pending.title);
        playTick();
        collapse();
        // A saved binding is news the screen cannot show, so it gets a real notice rather than the
        // fleeting read-out an action gets.
        AppNotice.success(mUiContext, saved);
    }

    /** Stable id of this package's default launch target, for choosing what to write. */
    @Nullable
    private String defaultStableIdForPackage(@NonNull String stableId) {
        String packageName = CommandPaletteAppShortcuts.packageOf(stableId);
        if (packageName.isEmpty()) return null;
        com.termux.app.launcher.model.LauncherAppEntry app =
            mAppProvider.findDefaultByPackage(packageName);
        return app == null ? null : app.appRef.stableId();
    }

    private void commit() {
        if (mMode == Mode.CAPTURE) {
            commitCapture();
            return;
        }
        if (mMode == Mode.ARGUMENT) {
            CommandPaletteFilter.Entry pending = mPendingEntry;
            if (pending != null) runEntry(withArgument(pending, mQuery));
            return;
        }
        if (mFocus < 0 || mFocus >= mRowEntries.size()) return;
        CommandPaletteFilter.Entry entry = mRowEntries.get(mFocus);
        if (entry != null) activate(entry);
    }

    private void activate(@NonNull CommandPaletteFilter.Entry entry) {
        if (!entry.enabled) {
            AppNotice.show(mUiContext, entry.disabledReason != null
                ? entry.disabledReason : mUiContext.getString(R.string.palette_empty), false);
            return;
        }
        if (isShell(entry)) {
            runInShell(CommandPaletteRanking.Query.parse(mQuery).text);
            return;
        }
        notePick(entry);
        // Contact rows carry their own outcome: the row opens the
        // contact, its chip dials, and the allow row asks for access.
        // None is a registry tool.
        if (TerminalCommandPalette.CATEGORY_CONTACTS.equals(entry.category)) {
            if (isContactsAllow(entry)) requestContactsAccess();
            else openContact(entry);
            return;
        }
        if (entry.isSubmenu()) {
            mMode = Mode.CHOICES;
            mPendingEntry = entry;
            mCrumb = entry.title;
            mQuery = "";
            mQueryCursor = 0;
            mFocus = 0;
            rebuildRows();
            return;
        }
        if (entry.isArgumentPrompt()) {
            mMode = Mode.ARGUMENT;
            mPendingEntry = entry;
            mCrumb = entry.title;
            mQuery = "";
            mQueryCursor = 0;
            mFocus = -1;
            mView.setArgumentMode(true, argumentPlaceholder(), "");
            rebuildRows();
            return;
        }
        runEntry(entry);
    }

    private void runEntry(@NonNull CommandPaletteFilter.Entry entry) {
        if (entry.isDestructive()) {
            confirmThenRun(entry);
            return;
        }
        run(entry);
    }

    /**
     * The palette is gone by the time this is asked, so the confirmation is a confirm card a layer
     * above rather than a dialog window: the palette exists to keep a destructive action off the
     * system IME's path, and confirming it in a focus-taking window would hand back exactly what
     * was avoided.
     */
    private void confirmThenRun(@NonNull CommandPaletteFilter.Entry entry) {
        collapse();
        mPaletteHost.confirm(mUiContext.getString(R.string.palette_confirm_title, entry.title),
            entry.subtitle, mUiContext.getString(R.string.palette_confirm_run), () -> run(entry));
    }

    /**
     * Runs the entry. What ran is not announced here: the dispatcher names every action it
     * completes on the notice pill, for the palette and every other way in alike, so a second
     * confirmation drawn by the palette itself was the same sentence twice.
     */
    private void run(@NonNull CommandPaletteFilter.Entry entry) {
        boolean place = CommandPaletteExtras.TOOL_OPEN_SETTING.equals(entry.toolName)
            || CommandPaletteExtras.TOOL_OPEN_GUIDE.equals(entry.toolName);
        // A setting or a guide page is no tile, so only the query remembers it.
        if (!place) mStats.recordRun(CommandPaletteActionStats.keyFor(entry));
        rememberPick();
        playTick();
        // The drawer's card is up over the keyboard from its first frame; a reversed sprout would
        // shrink the palette down across the keys under it (CommandPaletteShape.dismissesInPlace).
        collapse();
        if (CommandPaletteShape.dismissesInPlace(entry.toolName)) dismissImmediately();
        if (place) {
            openPlace(entry);
            return;
        }
        // The place's own rows (Home's, the windows') need the place, which the dispatcher does not
        // reach.
        if (CommandPalettePlaceRows.runHostRow(entry, mTrmxHost)) return;
        // An app opens as the place opens it (on the desktop, its open window, if any), and Edit
        // look and All apps are the place's own.
        if (CommandPaletteTrmxSet.runHostRow(entry, mTrmxHost, this::appByStableId)) return;
        JSONObject result = TerminalActionDispatcher.getInstance().execute(entry.toolName,
            entry.arguments == null ? new JSONObject() : entry.arguments);
        if (!result.optBoolean("ok", false)) {
            String message = result.optString("message",
                mUiContext.getString(R.string.palette_action_failed, entry.title));
            Logger.logWarn(LOG_TAG, "Palette action " + entry.toolName + " failed: " + message);
            AppNotice.show(mUiContext, message, false);
        }
    }

    /** A settings row opens its setting, a guide row its section on the Help screen. */
    private void openPlace(@NonNull CommandPaletteFilter.Entry entry) {
        String target = entry.arguments == null ? ""
            : entry.arguments.optString(CommandPaletteExtras.ARG_TARGET, "");
        Intent intent = CommandPaletteExtras.TOOL_OPEN_GUIDE.equals(entry.toolName)
            ? mSources.guideIntent(mUiContext, target)
            : mSources.settingIntent(mUiContext, target);
        if (intent == null) return;
        try {
            mPaletteHost.startActivity(intent);
        } catch (RuntimeException e) {
            // The home screen: a page that cannot open must not crash it.
            Logger.logStackTraceWithMessage(LOG_TAG, "Palette could not open " + target, e);
            AppNotice.show(mUiContext,
                mUiContext.getString(R.string.palette_action_failed, entry.title), false);
        }
    }

    /** The catalogue's app with {@code stableId}, from the warm cache; null when it is gone. */
    @Nullable
    private com.termux.app.launcher.model.LauncherAppEntry appByStableId(@NonNull String stableId) {
        for (com.termux.app.launcher.model.LauncherAppEntry app : mAppProvider.getAllApps())
            if (stableId.equals(app.appRef.stableId())) return app;
        return null;
    }

    /**
     * Notes the list row a search led to, so query memory can learn the pair once the row runs.
     * Only a top-level list pick counts: a choice or an argument belongs to the row that opened
     * it, and the allow row is not a destination.
     */
    private void notePick(@NonNull CommandPaletteFilter.Entry entry) {
        if (mMode != Mode.LIST) return;
        boolean searched = !CommandPaletteQueryMemory.normalize(mQuery).isEmpty();
        mPickQuery = searched && !isContactsAllow(entry) ? mQuery : null;
        mPickKey = mPickQuery == null ? null : CommandPaletteActionStats.keyFor(entry);
    }

    /** The noted pick ran: from now on that query puts its row first. */
    private void rememberPick() {
        if (mPickQuery != null && mPickKey != null) mQueryMemory.record(mPickQuery, mPickKey);
        mPickQuery = null;
        mPickKey = null;
    }

    /**
     * Contacts open outside the dispatcher, so their runs are counted here, for the search's
     * tie-breaks and the tiles alike.
     */
    private void recordContactRun(@NonNull CommandPaletteFilter.Entry entry) {
        mStats.recordRun(CommandPaletteActionStats.keyFor(entry));
        rememberPick();
    }

    /** Opens the contact's card in the Contacts app. */
    private void openContact(@NonNull CommandPaletteFilter.Entry entry) {
        JSONObject arguments = entry.arguments;
        long contactId = arguments == null ? -1 : arguments.optLong("contact_id", -1);
        String lookupKey = arguments == null
            ? "" : arguments.optString("lookup_key", "");
        if (contactId < 0 || lookupKey.isEmpty()) return;
        recordContactRun(entry);
        playTick();
        collapse();
        Intent intent = new Intent(Intent.ACTION_VIEW,
            CommandPaletteContacts.cardUri(contactId, lookupKey));
        try {
            mPaletteHost.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            AppNotice.show(mUiContext, R.string.palette_contact_open_failed, false);
        }
    }

    /** Hands the number the row carries to the dialer; the user places the call there. */
    private void callContact(@NonNull CommandPaletteFilter.Entry entry) {
        JSONObject arguments = entry.arguments;
        String number = arguments == null ? "" : arguments.optString("number", "");
        if (number.isEmpty()) return;
        recordContactRun(entry);
        playTick();
        collapse();
        Uri tel = Uri.parse("tel:" + Uri.encode(number));
        Intent intent = new Intent(Intent.ACTION_DIAL, tel);
        try {
            mPaletteHost.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            AppNotice.show(mUiContext, R.string.palette_contact_call_failed, false);
        }
    }

    /** Hands {@code command} to the shell in front, verbatim. */
    private void runInShell(@NonNull String command) {
        playTick();
        // The place may have changed under the row: nothing is written to a shell out of sight.
        boolean inFront = offersShell();
        collapse();
        if (command.isEmpty() || !inFront) return;
        com.termux.terminal.TerminalSession session = mPaletteHost.currentSession();
        if (session == null) {
            AppNotice.show(mUiContext, R.string.palette_unavailable_no_session, false);
            return;
        }
        com.termux.terminal.TerminalEmulator emulator = session.getEmulator();
        // As a paste: typed, a plugin of the user's that closes brackets and quotes would add its own.
        if (emulator == null) session.write(command);
        else emulator.paste(command);
        session.write("\r");
    }

    @NonNull
    private String argumentPlaceholder() {
        CommandPaletteFilter.Entry pending = mPendingEntry;
        if (pending == null || pending.argumentName == null) return "";
        return pending.argumentName;
    }

    /**
     * The typed value merged into whatever arguments the row already carries — which is what lets a
     * per-session rename row supply its own index and still be prompted for a name. Package-private
     * for the test that pins exactly that.
     */
    @NonNull
    static CommandPaletteFilter.Entry withArgument(
        @NonNull CommandPaletteFilter.Entry entry, @NonNull String value) {
        JSONObject arguments = new JSONObject();
        try {
            if (entry.arguments != null) {
                java.util.Iterator<String> keys = entry.arguments.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    arguments.put(key, entry.arguments.get(key));
                }
            }
            if (entry.argumentName != null) arguments.put(entry.argumentName, value);
        } catch (JSONException ignored) {
        }
        return new CommandPaletteFilter.Entry(entry.toolName, entry.title, entry.subtitle,
            entry.category, entry.bindings, entry.enabled, entry.disabledReason,
            entry.requiresConfirmation, entry.risk, arguments, null, null, entry.iconKey);
    }

    // ------------------------------------------------------------------ taps

    @Override
    public void onRowTapped(int index) {
        if (index < 0 || index >= mRowEntries.size()) return;
        CommandPaletteFilter.Entry entry = mRowEntries.get(index);
        if (entry == null) return;
        mFocus = index;
        activate(entry);
    }

    @Override
    public void onRowLongPressed(int index) {
        if (index < 0 || index >= mRowEntries.size()) return;
        CommandPaletteFilter.Entry entry = mRowEntries.get(index);
        if (entry == null) return;
        // The allow row asks for access and the shell's runs a typed line: no chord to bind.
        if (isContactsAllow(entry) || isShell(entry)) return;
        mFocus = index;
        beginCapture(entry);
    }

    /** A contact row's call chip: opens the dialer on the number the row carries. */
    @Override
    public void onRowActionTapped(int index) {
        if (index < 0 || index >= mRowEntries.size()) return;
        CommandPaletteFilter.Entry entry = mRowEntries.get(index);
        if (entry == null
            || !TerminalCommandPalette.CATEGORY_CONTACTS.equals(entry.category)) return;
        mFocus = index;
        notePick(entry);
        callContact(entry);
    }

    @Override
    public void onOutsideTapped() {
        collapse();
    }

    @Override
    public void onSwipedDown() {
        collapse();
    }

    // ----- the Glance line ------------------------------------------------------------------

    /** Takes the Glance reading for this show, when the line is on and there is a source. */
    private void startGlance() {
        mGlanceOffer = false;
        mGlance = com.termux.app.launcher.drawer.DrawerSettings.paletteGlance(mUiContext)
            ? mPaletteHost.glanceReading() : null;
        if (mGlance != null) mGlance.start(this::onGlanceChanged);
    }

    private void stopGlance() {
        mHandler.removeCallbacks(mGlanceOfferEnd);
        mGlanceOffer = false;
        if (mGlance != null) mGlance.stop();
        mGlance = null;
    }

    /** A source moved (the minute, the forecast, the calendar): the line is read again. */
    private void onGlanceChanged() {
        if (!mOpen || mView == null) return;
        applyGlance();
    }

    /**
     * The line stands over the most-used rows only: nothing typed, in the list. Showing or
     * hiding it changes the height the palette wants, so the height is aimed again.
     */
    private void applyGlance() {
        boolean shown = mGlance != null && mMode == Mode.LIST && mQuery.isEmpty();
        boolean was = mView.showsGlance();
        mView.setGlance(shown ? mGlance.line() : null, shown && mGlanceOffer,
            mUiContext.getString(R.string.palette_glance_hide));
        if (shown != was) {
            aimHeight();
            kick();
        }
    }

    private void setGlanceOffer(boolean offer) {
        mHandler.removeCallbacks(mGlanceOfferEnd);
        if (!mOpen || mView == null) return;
        // A second hold on a standing offer starts its time again.
        if (offer) mHandler.postDelayed(mGlanceOfferEnd, GLANCE_OFFER_MS);
        if (mGlanceOffer == offer) return;
        mGlanceOffer = offer;
        applyGlance();
    }

    /** A tap on the line opens what its item is about, or the calendar; on an offer, it withdraws it. */
    @Override
    public void onGlanceTapped(boolean item) {
        com.termux.app.launcher.widget.builtin.GlanceReading glance = mGlance;
        if (glance == null) return;
        if (mGlanceOffer) {
            setGlanceOffer(false);
            return;
        }
        playTick();
        collapse();
        if (item) glance.openItem();
        else glance.openCalendar();
    }

    /** A hold on the line offers to hide it. */
    @Override
    public void onGlanceLongPressed() {
        if (mGlance == null) return;
        playTick();
        setGlanceOffer(true);
    }

    /** The offer taken: the line goes, here and in Settings, which is where it comes back. */
    @Override
    public void onGlanceHideTapped() {
        if (mGlance == null) return;
        com.termux.app.launcher.drawer.DrawerSettings.setPaletteGlance(mUiContext, false);
        stopGlance();
        applyGlance();
        AppNotice.show(mUiContext, R.string.palette_glance_hidden);
    }

    /** Light tick on focus change and on run, under the same preference as the dock's rows. */
    private void playTick() {
        if (mView == null || !mPaletteHost.isRowHapticsEnabled()) return;
        Haptics.tick(mView, HapticFeedbackConstants.CLOCK_TICK);
    }

    @NonNull
    private static String upper(@NonNull String text) {
        return text.toUpperCase(Locale.getDefault());
    }

    private float dp(float value) {
        return value * mDensity;
    }

    private static float lerp(float from, float to, float t) {
        return from + (to - from) * t;
    }

    /** Normalized 0..1 ramp of {@code value} across {@code [start, end]}. */
    private static float ramp(float value, float start, float end) {
        if (value <= start) return 0f;
        if (value >= end) return 1f;
        return (value - start) / (end - start);
    }

    private static float clamp01(float value) {
        return value < 0f ? 0f : (value > 1f ? 1f : value);
    }
}
