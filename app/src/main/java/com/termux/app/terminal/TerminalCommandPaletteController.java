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
import android.provider.Settings;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import juloo.keyboard2.KeyValue;

/**
 * The command palette: an in-activity glass overlay that sprouts from the in-app keyboard's
 * space bar, lands mid-terminal, and runs registry actions through
 * {@link TerminalActionDispatcher}.
 *
 * <p>It is deliberately not a {@code Dialog}. A dialog window takes focus, which summons the
 * system IME — the very thing the fork suppresses while the in-app keyboard is up. Instead the
 * palette is a view inside the activity and never asks for input focus: it reads typing by
 * claiming resolved key values in the keyboard's own pipeline
 * ({@link TerminalKeyEventHandler.KeyValueInterceptor}) before they reach the terminal, and
 * hardware strokes through {@link #handleHardwareKey}. No IME is ever involved.
 *
 * <p>Motion reuses {@link Spring} — the dock plank's integrator, constants and reduce-motion
 * rule — on two channels: one for the space bar → mid-terminal sprout, one for the
 * bottom-anchored height so result-count changes glide without the bottom edge drifting.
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

        /** The window's decor view, for a post that waits for the next layout. */
        @NonNull View decorView();

        // ---------------------------------------------------------- keyboard

        @Nullable com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard inAppKeyboard();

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

        /** The terminal sheet plane, for the palette's confirmation card. */
        @NonNull TerminalSheetController terminalSheet();

        // ---------------------------------------------------------- sessions

        @NonNull List<SessionBrowserModel.Session> sessionBrowserSessions();

        @Nullable com.termux.terminal.TerminalSession currentSession();

        // ---------------------------------------------------------- glass and shape

        /** Wallpaper frost for the palette's glass; true when the frost stands in for the blur. */
        boolean applyCommandPaletteWallpaperFrost(@NonNull ImageView frost);

        /**
         * The stored wallpaper frame for the palette's glass at {@code blurDp}, for a panel the
         * glass service has not granted Live; true when it was laid. Terl's: Global's blur.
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
    }

    private static final String LOG_TAG = "TerminalCommandPalette";

    // Geometry, in dp, from the handoff's reference frame.
    private static final float SIDE_INSET = 14f;
    /**
     * Floor for the anchor clamp only — enough room for a palette that has grown a few rows. The
     * height spring's own floor is {@link CommandPaletteView#chromeHeight()}, since the palette
     * opens as a bare search box.
     */
    private static final float MIN_HEIGHT = 120f;
    private static final float MAX_HEIGHT = 296f;
    /** From the control bar: the tallest and widest the glass grows (the Terl sheets' measure). */
    private static final float BAR_MAX_HEIGHT = 440f;
    /** Tiles the empty query offers: the most-used rows, All apps among them. */
    private static final int BAR_TILE_COUNT = 8;
    /** A close the bar's morph does not land within this collapses anyway. */
    private static final long BAR_CLOSE_BACKSTOP_MS = 700L;
    private static final float BAR_MAX_WIDTH = 480f;
    private static final float SEED_WIDTH = 161f;
    private static final float SEED_HEIGHT = 52f;
    private static final float STRIP_RESERVE = 46f;
    private static final float STRIP_RISE = 8f;
    /** Lift of the glass pane at full sprout; the platform casts the shadow from its outline. */
    private static final float SHADOW_ELEVATION = 10f;

    /** Bottom edge sits this far down the terminal area, then clamps clear of the strip. */
    private static final float ANCHOR_FRACTION = 0.71f;


    // Content reads well before the sprout settles: the rectangle is recognisable from about a
    // fifth of the way in, and an end of exactly 1 would leave the strip waiting on the spring's
    // last, invisible millimetres.
    private static final float BODY_FADE_START = 0.22f;
    private static final float BODY_FADE_END = 0.72f;
    private static final float STRIP_FADE_START = 0.50f;
    private static final float STRIP_FADE_END = 0.92f;

    private enum Mode { LIST, ARGUMENT, CHOICES, CAPTURE }

    /**
     * Fallback strip for the slots usage leaves empty, per the handoff's default six less
     * scrollback search, which {@link CommandPaletteStrip#EXCLUDED_TOOLS} keeps off the strip.
     */
    private static final String[][] DEFAULT_KEYCAPS = {
        {LauncherToolRegistry.TOOL_TERMINAL_TOGGLE_SOFT_KEYBOARD, "⌨", "kbd"},
        {LauncherToolRegistry.TOOL_TERMINAL_HINTS, "✎", "pick"},
        {LauncherToolRegistry.TOOL_PANE_SPLIT_VERTICAL, "⧉", "split"},
        {LauncherToolRegistry.TOOL_TERMINAL_FONT_SIZE_INCREASE, "A", "font"},
        {LauncherToolRegistry.TOOL_SESSION_NEW, "＋", "new"},
    };
    /** The Home palette's fallback strip: the terminal defaults are all terminal-only there. */
    private static final String[][] HOME_KEYCAPS = {
        {CommandPaletteHomeSet.TOOL_OPEN_TERMINAL_HERE, "❯", "term"},
        {CommandPaletteHomeSet.TOOL_GO_TO_TERMINAL, "→", "work"},
        {CommandPaletteHomeSet.TOOL_ADD_WIDGET, "＋", "widget"},
        {LauncherToolRegistry.TOOL_APPEARANCE_SET_WALLPAPER, "◩", "wall"},
        {LauncherToolRegistry.TOOL_APP_OPEN_SETTINGS, "⚙", "set"},
    };
    private static final List<String> DEFAULT_KEYCAP_TOOLS = toolsOf(DEFAULT_KEYCAPS);
    private static final List<String> HOME_KEYCAP_TOOLS = toolsOf(HOME_KEYCAPS);

    @NonNull
    private static List<String> toolsOf(@NonNull String[][] keycaps) {
        List<String> tools = new ArrayList<>(keycaps.length);
        for (String[] fallback : keycaps) tools.add(fallback[0]);
        return java.util.Collections.unmodifiableList(tools);
    }
    /** The glyph for the keyboard's own rows (its types and layouts), as the kbd default has. */
    private static final String KEYBOARD_GLYPH = "⌨";

    private final Host mPaletteHost;
    /** {@link Host#context()}, read once: the activity's context, for strings and stores. */
    private final Context mUiContext;
    private final CommandPaletteActionStats mStats;
    private final CommandPaletteQueryMemory.Store mQueryMemory;
    private final LauncherAppDataProvider mAppProvider;
    private final LauncherUsageStatsStore mAppUsageStats;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final float mDensity;
    /** The in-app keyboard's editing keys on the query (FieldKeys' rule). */
    private final com.termux.app.terminal.inappkeyboard.FieldEditor mFieldEditor;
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
     * Whether this show stands in the control bar's own glass: the bar's morph owns the height, the
     * palette draws content only, and the spring above does not run. Latched per show.
     */
    private boolean mBarGlass;
    /** Whether this show's room has been read; before it no height goes to the bar. */
    private boolean mBarPlaced;
    /** The bar's row in host coordinates, read when the glass is placed; the frame's base. */
    private float mBarRowLeft, mBarRowTop, mBarRowRight;
    /** How far the content stands inside the bar's outline (sides and top), px. */
    private float mBarInsetPx;
    /** The last height handed to the bar's morph while open, the divisor of the content's fade. */
    private float mBarFullPx;
    /** Uptime after which a close the bar's morph has not landed collapses anyway. */
    private long mBarCloseDeadlineMs;

    private final Rect mScratchRect = new Rect();
    private final int[] mLocation = new int[2];
    private final RectF mSeed = new RectF();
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
    /** Where the open glass ends in the Terminal; on Home, the lowest it may end. */
    private float mAnchorY;
    /**
     * On Home, the middle the glass grows about and the highest its top may rise, both in host
     * coordinates ({@link CommandPaletteHomeOverlay#glassBottomPx}); NaN in the Terminal, whose
     * glass ends at {@link #mAnchorY} and grows upward.
     */
    private float mHomeCenterY = Float.NaN;
    private float mHomeHighestTop = Float.NaN;
    /**
     * The tallest the glass may grow: unbounded in the Terminal, and on Home the room above the
     * dock ({@link CommandPaletteHomeOverlay#availableHeightPx}).
     */
    private float mMaxHeightPx = Float.MAX_VALUE;
    private float mCurrentRadius;
    /** The open radius, read once per open: the Menus and dialogs surface's Corners. */
    private float mOpenRadiusPx;

    private final List<CommandPaletteFilter.Entry> mEntries = new ArrayList<>();
    /** Parallel to {@link #mRows}: the entry a row runs, or null for a rule or notice. */
    private final List<CommandPaletteFilter.Entry> mRowEntries = new ArrayList<>();
    private final List<CommandPaletteFilter.Entry> mKeycapEntries = new ArrayList<>();
    /** Row keys of {@link #mKeycapEntries}, to tell whether a cache landing changed anything. */
    private final List<String> mKeycapKeys = new ArrayList<>();
    /** The chips the strip shows, parallel to {@link #mKeycapEntries}. */
    private final List<CommandPaletteView.Keycap> mKeycaps = new ArrayList<>();
    /**
     * The contacts the strip showed, by row key: the contact cache reloads on every show, and
     * without these a contact chip would pop in a beat after the rest of the strip. At most
     * {@link CommandPaletteView#KEYCAP_COUNT}, refreshed whenever the cache lands.
     */
    private final Map<String, CommandPaletteContacts.Contact> mStripContacts = new HashMap<>();
    /** The contact chips' photos, kept across shows so a reopened palette decodes nothing. */
    private final CommandPaletteContactPhotos mContactPhotos = new CommandPaletteContactPhotos();
    private List<CommandPaletteView.Row> mRows = new ArrayList<>();

    /**
     * Row artwork for the current row list, keyed by {@link CommandPaletteFilter.Entry#iconKey}.
     * Rebuilt with the rows so a stale icon can never outlive the app row it belonged to.
     */
    private final Map<String, Drawable> mRowIcons = new HashMap<>();
    /** The phone inside a contact row's call chip; white, so it reads on the glass. */
    @Nullable private Drawable mCallIcon;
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
    /** Whether {@link #mContacts} is this show's load, rather than the empty list it starts as. */
    private boolean mContactsLoaded;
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
     * The list row last picked from a search, and the query that found it. Query memory learns the
     * pair only once the row actually runs, which for a submenu, an argument row or a confirmed
     * action is a step or two later.
     */
    @Nullable private String mPickQuery;
    @Nullable private String mPickKey;

    private Mode mMode = Mode.LIST;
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
    private int mFocus = 0;
    /**
     * The palette opens as a search box: no rows until there is a query. ↓ opts into the full
     * catalogue for browsing, which is what this remembers.
     */
    private boolean mListRevealed;
    @Nullable private CommandPaletteFilter.Entry mPendingEntry;
    private String mCrumb = "";
    /** Where this show was summoned; decides the row set and what ⏎ with no match does. */
    @NonNull private CommandPaletteContext mContext = CommandPaletteContext.TERMINAL;
    /** Runs the Home actions that need the wall; does nothing until the wall installs one. */
    @NonNull private CommandPaletteHomeHost mHomeHost = CommandPaletteHomeHost.NONE;
    /** The palette gesture's pairing with the keyboard it raised on Home. */
    private final CommandPaletteHomeOverlay mHomeOverlay = new CommandPaletteHomeOverlay();
    /** What the control bar's search asks of the Terl desktop; does nothing until Terl installs one. */
    @NonNull private CommandPaletteTerlHost mTerlHost = CommandPaletteTerlHost.NONE;
    /** The control bar's search raised its keyboard, which goes down again with the palette. */
    private boolean mTerlRaisedKeyboard;
    /** What a door that opens the control bar's palette typed already, put in once it opens. */
    @Nullable private String mBarInitialQuery;
    /** Global's look for this show while the control bar's search is open under Terl, else null. */
    @Nullable private CommandPaletteTerlHost.Material mTerlMaterial;
    /** The keyboard's glass, the palette's own outside the control bar's search. */
    @Nullable private CommandPaletteView.GlassBaseSource mKeyboardGlass;
    /** The open glass's sides in host coordinates; NaN for the full width less the side insets. */
    private float mOpenLeft = Float.NaN;
    private float mOpenRight = Float.NaN;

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
        mFieldEditor = new com.termux.app.terminal.inappkeyboard.FieldEditor(clipboardSource);
    }

    public boolean isOpen() {
        return mOpen;
    }

    /**
     * The glass the palette is actually painting, in screen coordinates.
     *
     * <p>For the first-boot run, which stands its card against the palette. The host fills the
     * window and the palette is an animated rect inside it, so the host's own bounds would put the
     * card against the whole screen.
     *
     * @return false while the palette is shut or has never been built
     */
    public boolean frameOnScreen(@NonNull android.graphics.Rect out) {
        if (!mOpen || mHost == null || mFrame.isEmpty()) return false;
        mHost.getLocationOnScreen(mLocation);
        out.set(Math.round(mFrame.left) + mLocation[0], Math.round(mFrame.top) + mLocation[1],
            Math.round(mFrame.right) + mLocation[0], Math.round(mFrame.bottom) + mLocation[1]);
        return !out.isEmpty();
    }

    /** The query line as typed so far. */
    @VisibleForTesting
    @NonNull
    public String query() {
        return mQuery;
    }

    /** Opens the palette, or collapses it when the same invocation arrives while it is up. */
    public void toggle() {
        toggle(CommandPaletteContext.TERMINAL);
    }

    /**
     * As {@link #toggle()}, opening with the row set for {@code where}; under Terl the control
     * bar's palette, through its own door ({@link CommandPaletteDoor}).
     */
    public void toggle(@NonNull CommandPaletteContext where) {
        if (opensBarInstead(where)) {
            toggleFromBar();
            return;
        }
        if (mOpen) {
            collapse();
            return;
        }
        show(where);
    }

    /** Installs what runs the Home actions that need the wall; null puts back the no-op. */
    public void setHomeHost(@Nullable CommandPaletteHomeHost host) {
        mHomeHost = host == null ? CommandPaletteHomeHost.NONE : host;
    }

    /** Installs what the control bar's search asks of the Terl desktop; null puts back the no-op. */
    public void setTerlHost(@Nullable CommandPaletteTerlHost host) {
        mTerlHost = host == null ? CommandPaletteTerlHost.NONE : host;
    }

    /**
     * Whether a door asking for {@code where} opens the control bar's palette instead: under Terl
     * there is one palette ({@link CommandPaletteDoor#redirectsToBar}).
     */
    public boolean opensBarInstead(@NonNull CommandPaletteContext where) {
        return CommandPaletteDoor.redirectsToBar(mTerlHost.desktopOn(), where);
    }

    /** The control bar's search, its leader binding or the Super key: opens the palette, or puts it away. */
    public void toggleFromBar() {
        if (mOpen) {
            collapse();
            return;
        }
        openFromBar();
    }

    /**
     * Opens the palette from the control bar ({@link CommandPaletteContext#CONTROL_BAR}) with a
     * keyboard to type on: one already up, or one raised now that goes down again with the palette.
     * A keyboard raised now is laid out by the next frame; the palette sprouts from its space bar,
     * so it opens once the keyboard stands where it will be.
     */
    public void openFromBar() {
        openFromBar(null);
    }

    /** As {@link #openFromBar()}, with {@code initialQuery} already typed when there is one. */
    public void openFromBar(@Nullable String initialQuery) {
        // Open, or waiting a frame for the keyboard it raised: a second door changes nothing.
        if (mOpen || mTerlRaisedKeyboard) return;
        mBarInitialQuery = initialQuery;
        if (!mTerlHost.raiseKeyboard()) {
            showFromBar(false);
            return;
        }
        mTerlRaisedKeyboard = true;
        mHandler.post(() -> {
            if (mOpen || !mTerlRaisedKeyboard) return;
            showFromBar(true);
        });
    }

    private void showFromBar(boolean raised) {
        mTerlRaisedKeyboard = raised;
        String query = mBarInitialQuery;
        mBarInitialQuery = null;
        show(CommandPaletteContext.CONTROL_BAR);
        // A palette that could not open must not leave its keyboard behind.
        if (!mOpen) {
            endTerlOverlay();
            return;
        }
        if (query != null) appendText(query);
    }

    /** The palette closed: the keyboard the control bar's search raised goes down with it. */
    private void endTerlOverlay() {
        if (!mTerlRaisedKeyboard) return;
        mTerlRaisedKeyboard = false;
        mTerlHost.lowerKeyboard();
    }

    /**
     * A key typed on Home with the palette shut and the keyboard up, after the bound keys have had
     * their turn: opens the Home palette with {@code text} as its query.
     *
     * @return whether the palette took the text; false leaves it to the caller
     */
    public boolean openHomeWithTypedText(@NonNull String text) {
        if (!CommandPaletteHomeSet.opensOnTyped(mOpen, text)) return false;
        if (opensBarInstead(CommandPaletteContext.HOME)) {
            openFromBar(text);
            return true;
        }
        show(CommandPaletteContext.HOME);
        if (!mOpen) return false;
        appendText(text);
        return true;
    }

    /**
     * The typed-key door on Home: {@link #openHomeWithTypedText} when the Home rules let a key
     * open the palette (always on, nothing open, no Home float holding the typing). The caller
     * offers the key to the bound keys first.
     */
    public boolean offerHomeTypedText(@Nullable String text, boolean floatHasFocus) {
        if (!CommandPaletteHomeOverlay.typingOpens(mHomeHost.isOnHome(),
            mHomeHost.isKeyboardAlwaysOn(), mOpen, floatHasFocus, text)) return false;
        return openHomeWithTypedText(text);
    }

    /**
     * The palette gesture on Home: the Home palette opens with the keyboard as one overlay, and
     * the keyboard goes down again with the palette ({@link CommandPaletteHomeOverlay}). The
     * caller has raised the keyboard; {@code keyboardWasUp} says whether it was up before.
     */
    public void showHomeOverlay(boolean keyboardWasUp) {
        // Already up: the pairing it opened with stands.
        if (mOpen) return;
        if (opensBarInstead(CommandPaletteContext.HOME)) {
            openFromBar();
            return;
        }
        mHomeOverlay.opened(keyboardWasUp);
        show(CommandPaletteContext.HOME);
        // A palette that could not open must not leave its keyboard behind.
        if (!mOpen) endHomeOverlay();
    }

    /**
     * The door for a field that stands for the palette's search on Home (the dock's Prompt line):
     * the Home palette opens with the caret in its query line, {@code initialQuery} already typed
     * when there is one, and with {@code withKeyboard} the in-app keyboard raised as one overlay
     * with it, which goes down again with the palette ({@link #showHomeOverlay}). An open palette
     * is left as it is. Main thread only.
     */
    public void openFromField(@Nullable String initialQuery, boolean withKeyboard) {
        if (mOpen) return;
        if (opensBarInstead(CommandPaletteContext.HOME)) {
            openFromBar(initialQuery == null || initialQuery.isEmpty() ? null : initialQuery);
            return;
        }
        String query = initialQuery == null ? "" : initialQuery;
        CommandPaletteHomeOverlay.FieldOpen how = CommandPaletteHomeOverlay.fieldOpen(withKeyboard,
            mHomeHost.isKeyboardUp());
        if (how == CommandPaletteHomeOverlay.FieldOpen.NOW || !mHomeHost.raiseKeyboard()) {
            // Nothing raised here, so nothing for the palette's close to put down.
            showHomeOverlay(true);
            if (mOpen) appendText(query);
            return;
        }
        // A keyboard raised just now is laid out by the next frame; the palette sprouts from its
        // space bar, so it opens once the keyboard stands where it will be.
        mPaletteHost.decorView().post(() -> {
            if (mOpen) return;
            boolean onHome = mHomeHost.isOnHome();
            if (CommandPaletteHomeOverlay.lowersRaisedKeyboard(onHome,
                mHomeHost.isKeyboardAlwaysOn())) {
                // The wall moved away before the palette could open: nothing to pair with.
                mHomeHost.lowerKeyboard();
                return;
            }
            if (!onHome) return;
            showHomeOverlay(false);
            if (mOpen) appendText(query);
        });
    }

    /** The palette closed: the keyboard the Home overlay raised goes down with it. */
    private void endHomeOverlay() {
        if (mHomeOverlay.closed(mHomeHost.isOnHome(), mHomeHost.isKeyboardAlwaysOn()))
            mHomeHost.lowerKeyboard();
    }

    public void show() {
        show(CommandPaletteContext.TERMINAL);
    }

    public void show(@NonNull CommandPaletteContext where) {
        if (!bindViews()) return;
        // Two full-screen glass surfaces must never stack: the palette is transient and summonable
        // over anything, so the drawer is the one that yields. Immediate rather than animated —
        // a plane springing shut behind a palette sprouting open reads as a glitch, not a handoff.
        mPaletteHost.closeAppDrawerImmediate();
        // Same rule for the sheet plane, which owns the same interceptor slot: the palette is the
        // one surface summonable over anything, so the modal sheets are the ones that yield.
        mPaletteHost.dismissTerminalSheets();
        mContext = where;
        mBarGlass = where == CommandPaletteContext.CONTROL_BAR && mTerlHost.barHoldsPalette();
        mBarPlaced = false;
        mBarInsetPx = 0f;
        mBarFullPx = 0f;
        mBrowse.edited();
        // Read once per show: Global's look, worn whole (tint, blur, Corners) from the bar.
        mTerlMaterial = where == CommandPaletteContext.CONTROL_BAR ? mTerlHost.material() : null;
        mEntries.clear();
        if (where == CommandPaletteContext.CONTROL_BAR) {
            // The bar's search leads with the apps (CommandPaletteTerlSet, built per query); the
            // actions follow, the terminal's own only while a terminal is in front.
            mEntries.addAll(TerminalCommandPalette.buildToolEntries(mUiContext,
                !CommandPaletteDoor.offersTerminalRows(mTerlHost.front())));
            mEntries.addAll(TerminalCommandPalette.buildSessionEntries(mPaletteHost));
        } else if (where == CommandPaletteContext.HOME) {
            mEntries.addAll(CommandPaletteHomeSet.orderedForHome(
                TerminalCommandPalette.buildEntries(mUiContext, where),
                CommandPaletteHomeSet.jumpEntries(mUiContext,
                    mPaletteHost.sessionBrowserSessions(), mHomeHost),
                TerminalCommandPalette.buildSessionEntries(mPaletteHost)));
        } else {
            mEntries.addAll(TerminalCommandPalette.buildEntries(mUiContext));
            mEntries.addAll(TerminalCommandPalette.buildSessionEntries(mPaletteHost));
        }
        mEntries.addAll(TerminalCommandPalette.buildKeyboardLayoutEntries(mPaletteHost));
        mEntries.addAll(TerminalCommandPalette.buildKeyboardFormEntries(mPaletteHost));
        if (mEntries.isEmpty()) {
            AppNotice.show(mUiContext, R.string.palette_empty, false);
            return;
        }
        mMode = Mode.LIST;
        mQuery = "";
        mQueryCursor = 0;
        mFieldEditor.reset();
        mCrumb = "";
        mPendingEntry = null;
        mCaptureStroke = "";
        mCaptureConflict = null;
        mFocus = 0;
        // The bar's search opens on its list (All apps first), as the prototype's does.
        mListRevealed = where == CommandPaletteContext.CONTROL_BAR;
        mOpen = true;
        mPickQuery = null;
        mPickKey = null;
        long now = System.currentTimeMillis();
        mRowUsage = mStats.decayedScores(now);
        mAppUsage = mAppUsageStats.decayedScores(mAppProvider.getAllApps(), now);
        mAppShortcuts = TerminalCommandPalette.buildAppShortcuts(mAppProvider);
        mContactShortcuts = TerminalCommandPalette.buildContactShortcuts();
        // Contact search is live only with contact access; the cache warms
        // with the palette so a first query does not sweep the contacts itself.
        mContacts = java.util.Collections.emptyList();
        mContactsLoaded = false;
        mContactsAccess = ContextCompat.checkSelfPermission(mUiContext,
            Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
        mContactsRequested = false;
        if (mContactsAccess) {
            CommandPaletteContacts.load(mUiContext, this::onContactsLoaded);
        }

        applyGlassSource();
        // Tiles, the sans query line and the count chip are the control bar's alone.
        mView.setTiles(where == CommandPaletteContext.CONTROL_BAR);
        mView.refreshPalette();
        mOpenRadiusPx = mTerlMaterial != null ? mTerlMaterial.cornerRadiusPx
            : dp(CommandPaletteShape.openRadiusDp(mPaletteHost.commandPaletteCornersDp(),
                mPaletteHost.isFloatingStyle()));
        mView.setArgumentMode(false, "", "");
        mView.setQuery("", mUiContext.getString(R.string.palette_search_hint));
        // Under the control bar the strip is gone: the empty query fills the tiles instead.
        if (where != CommandPaletteContext.CONTROL_BAR) rebuildKeycaps(false);
        rebuildRows();
        // A cold app list arrives later; the palette opens now and grows its Apps section when
        // the load lands.
        if (!mAppProvider.hasLoadedApps())
            mAppProvider.warmAsync(() -> {
                // The chords could not resolve against a cold cache, so rebuild the index too.
                mAppShortcuts = TerminalCommandPalette.buildAppShortcuts(mAppProvider);
                mAppUsage = mAppUsageStats.decayedScores(mAppProvider.getAllApps(),
                    System.currentTimeMillis());
                // App chips could not resolve either; the strip fills in what it skipped.
                if (mOpen && mContext != CommandPaletteContext.CONTROL_BAR) rebuildKeycaps(true);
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
        // A bar that is not shown has no glass to stand in: the palette keeps its own, spring and all.
        if (mBarGlass && Float.isNaN(mBarRowTop)) {
            mBarGlass = false;
            resolveAnchor();
        }
        mBarPlaced = true;
        mView.setOverBarGlass(mBarGlass);
        resolveSeed();
        mView.setModalBounds(mModalBounds);
        mView.setOpenFrameWidth(openFrameWidth());
        mView.resetScroll();
        mProgress.reset(0f);
        mHeight.reset(targetHeight());
        mProgress.target = 1f;
        applyBackdropMaterial();
        mGlass.setVisibility(mBarGlass ? View.INVISIBLE : View.VISIBLE);
        mHost.setVisibility(View.VISIBLE);
        aimHeight();
        applyFrame();
        mPaletteHost.setCommandPaletteInterceptorActive(true);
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
        mPaletteHost.setCommandPaletteInterceptorActive(false);
        // Nothing of the palette's may keep ticking behind a closed palette.
        if (mView != null) mView.setCaretBlinking(false);
        mProgress.target = 0f;
        // Closing is the bar's morph back to its row: the same motion as opening.
        mBarCloseDeadlineMs = android.os.SystemClock.uptimeMillis() + BAR_CLOSE_BACKSTOP_MS;
        aimHeight();
        kick();
        endHomeOverlay();
        endTerlOverlay();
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
        mPaletteHost.setCommandPaletteInterceptorActive(false);
        if (mView != null) mView.setCaretBlinking(false);
        mProgress.reset(0f);
        if (mBarGlass) mTerlHost.setBarPalette(0f);
        if (mGlass != null) mGlass.setVisibility(View.INVISIBLE);
        if (mHost != null) mHost.setVisibility(View.INVISIBLE);
        mPaletteHost.onPaletteSettledShut();
        endHomeOverlay();
        endTerlOverlay();
    }

    /** Re-resolves roles after a theme, wallpaper-color or configuration change. */
    public void refreshAppearance() {
        if (mView != null) mView.refreshPalette();
    }

    private boolean bindViews() {
        if (mView != null) return true;
        mHost = mPaletteHost.findView(R.id.command_palette_host);
        mGlass = mPaletteHost.findView(R.id.command_palette_glass);
        View blur = mPaletteHost.findView(R.id.command_palette_blur);
        if (mHost == null || mGlass == null || blur == null) return false;
        mBackdrop = blur instanceof ImageView
            ? new com.termux.app.chrome.PanelBackdrop((ImageView) blur, blur, "palette") : null;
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
        // On Home the glass stands above the dock and the keyboard, so it follows them when the
        // stack settles or changes height under an open palette (a keyboard laid out late, a
        // rotation, the dock's rows coming or going).
        View stack = mPaletteHost.findView(R.id.accessory_stack_container);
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
        // A re-post from inside doFrame keeps the frame clock (see DockPlankController.kick).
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
        if (mBarGlass) {
            doBarFrame();
            return;
        }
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
        if (!mOpen && mProgress.value < 0.002f) {
            mProgress.reset(0f);
            mHeight.reset(mHeight.target);
            applyFrame();
            onCollapsed();
            return;
        }
        if (moving) kick();
    }

    /**
     * One frame under the bar's glass: the content follows the bar's outline as the morph moves it
     * (nothing here is a spring), and shuts once the outline is back on its row.
     */
    private void doBarFrame() {
        applyFrame();
        boolean morphing = mTerlHost.barMorphing();
        if (!mOpen && (mTerlHost.barPaletteDrawnPx() < 0.5f
            || android.os.SystemClock.uptimeMillis() > mBarCloseDeadlineMs)) {
            mProgress.reset(0f);
            mTerlHost.setBarPalette(0f);
            onCollapsed();
            return;
        }
        if (morphing || !mOpen) kick();
    }

    /**
     * Hands the height this content wants to whoever owns it: the bar's morph under its glass (it
     * retargets, nothing is laid out), else the palette's own spring.
     */
    private void aimHeight() {
        // Nothing to measure before the view is made (a Back can collapse a palette marked open
        // whose view never came up): the height stays where it is.
        if (mView == null) return;
        if (!mBarGlass) {
            mHeight.target = targetHeight();
            return;
        }
        if (mOpen && !mBarPlaced) return;
        // The outline is the content's height plus the inset above it.
        float px = CommandPaletteBarRoom.heightFor(mOpen, mView.chromeHeight() + mBarInsetPx,
            mView.wantedResultsHeight(), mMaxHeightPx, barRoomHeight());
        if (px > 0f) mBarFullPx = px;
        mTerlHost.setBarPalette(px);
    }

    /**
     * Settled shut. The host stays INVISIBLE rather than GONE so it keeps being measured — the
     * next sprout needs its width immediately — and the picture behind the glass is let go.
     */
    private void onCollapsed() {
        mGlass.setVisibility(View.INVISIBLE);
        if (mBackdrop != null) mBackdrop.close();
        // Drop the full-screen frost bitmap while shut; the next show() rebuilds it.
        ImageView frost = mPaletteHost.findView(R.id.command_palette_wallpaper_backdrop);
        if (frost != null) {
            frost.setImageDrawable(null);
            frost.setVisibility(View.GONE);
        }
        mHost.setVisibility(View.INVISIBLE);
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
        CommandPaletteTerlHost.Material terl = terlMaterial();
        if (mBarGlass) {
            // The bar's glass is the only glass: no blur, no frost, no picture of its own.
            if (mBackdrop != null) mBackdrop.close();
            if (blur != null) blur.setVisibility(View.GONE);
            if (frost != null) {
                frost.setImageDrawable(null);
                frost.setVisibility(View.GONE);
            }
            return;
        }
        if (terl != null) {
            applyTerlBackdrop(terl, frost, blur);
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
     * The glass this show wears: under Terl, from the control bar, Global's material at the
     * sheets' floor (ADR 0031 section 2); otherwise the keyboard's, as the palette always has.
     */
    private void applyGlassSource() {
        CommandPaletteTerlHost.Material material = terlMaterial();
        mView.setGlassBaseSource(material == null ? mKeyboardGlass
            : new CommandPaletteView.GlassBaseSource() {
                @Override public int glassBaseColor() { return material.tintColor; }

                @Override public int glassBaseAlpha() { return material.tintAlpha; }
            });
    }

    /** Global's material while the control bar's search is open under Terl, else null. */
    @Nullable
    private CommandPaletteTerlHost.Material terlMaterial() {
        return mContext == CommandPaletteContext.CONTROL_BAR ? mTerlMaterial : null;
    }

    /** The blur of what is beneath the glass: Global's under Terl, the stored frame's otherwise. */
    private int glassBlurDp() {
        CommandPaletteTerlHost.Material material = terlMaterial();
        return material != null ? material.blurDp : mPaletteHost.glassBlurDp();
    }

    /**
     * Under Terl the glass is the glass service's panel, always: it opens at Global's blur and
     * keeps its entry whatever it is granted (a policy event that grants Live puts its layers up).
     * Not granted Live, the stored wallpaper frame stands beneath it at that same blur; v1's frost
     * never closes the panel or brings its own radius.
     */
    private void applyTerlBackdrop(@NonNull CommandPaletteTerlHost.Material terl,
                                   @Nullable ImageView frost, @Nullable View blur) {
        if (blur != null) blur.setVisibility(View.VISIBLE);
        boolean live = mBackdrop != null && mBackdrop.open(dp(Math.max(0, terl.blurDp)));
        if (frost == null) return;
        if (live || !mPaletteHost.applyCommandPaletteWallpaperFrost(frost, Math.max(0, terl.blurDp))) {
            frost.setImageDrawable(null);
            frost.setVisibility(View.GONE);
        }
    }

    private void applyFrame() {
        if (mView == null) return;
        if (mBarGlass) {
            applyBarFrame();
            return;
        }
        float p = clamp01(mProgress.value);
        float hostWidth = mHost.getWidth();
        float openLeft = Float.isNaN(mOpenLeft) ? dp(SIDE_INSET) : mOpenLeft;
        float openRight = Float.isNaN(mOpenRight) ? hostWidth - dp(SIDE_INSET) : mOpenRight;
        // On Home the glass is centred and grows about its middle; in the Terminal it ends at the
        // anchor and grows upward. Arithmetic on the animated height only: nothing is laid out.
        float openBottom = Float.isNaN(mHomeCenterY) ? mAnchorY
            : CommandPaletteHomeOverlay.glassBottomPx(mHeight.value, mHomeCenterY,
                mHomeHighestTop, mAnchorY);
        // From the bar the glass never reaches above its room, on any frame of its spring.
        float openTop = Float.isNaN(mBarRoomTop) ? openBottom - mHeight.value
            : Math.max(mBarRoomTop, openBottom - mHeight.value);
        mFrame.set(
            lerp(mSeed.left, openLeft, p),
            lerp(mSeed.top, openTop, p),
            lerp(mSeed.right, openRight, p),
            lerp(mSeed.bottom, openBottom, p));
        // Open radius follows the Menus and dialogs surface's Corners, never past a pill.
        mCurrentRadius = CommandPaletteShape.radiusPx(dp(CommandPaletteShape.SEED_RADIUS_DP),
            mOpenRadiusPx, p, mFrame.height());
        // No platform elevation shadow. The caster would be this full-screen glass pane, and the
        // shadow it produced was a flat 8dp band under the bottom edge with square ends that
        // ignored the rounded corners and cut off hard instead of falling off. CommandPaletteView
        // draws the shadow itself, outside the frame, following the same animated rounded rect.
        mGlass.setElevation(0f);
        float bodyAlpha = ramp(p, BODY_FADE_START, BODY_FADE_END);
        float stripAlpha = ramp(p, STRIP_FADE_START, STRIP_FADE_END);
        mView.setFrame(mFrame, mCurrentRadius, bodyAlpha, stripAlpha,
            (1f - stripAlpha) * dp(STRIP_RISE), p);
        mGlass.invalidateOutline();
    }

    /**
     * Under the bar's glass the frame is the part of its outline above its row: the row's width,
     * ending at the row's top and as tall as the morph has drawn it. Arithmetic only.
     */
    private void applyBarFrame() {
        // The bar owns where its row stands: read it on every frame, never kept from the open.
        // Opened from a Workspace, the bar settles from its two rows into the one row after the
        // palette placed itself; a kept row top stood a row too high (pong, 2026-11-29).
        followBarRow();
        float drawn = mTerlHost.barPaletteDrawnPx();
        float p = mBarFullPx > 0f ? clamp01(drawn / mBarFullPx) : 0f;
        mFrame.set(mBarRowLeft + mBarInsetPx, Math.min(mBarRowTop, mBarRowTop - drawn + mBarInsetPx),
            mBarRowRight - mBarInsetPx, mBarRowTop);
        mCurrentRadius = 0f;
        mView.setFrame(mFrame, 0f, ramp(p, BODY_FADE_START, BODY_FADE_END), 0f, 0f, p);
    }

    /** The bar's row as it stands now, in the host's coordinates; kept as it was when unread. */
    private void followBarRow() {
        if (!mTerlHost.barOnScreen(mScratchRect)) return;
        mHost.getLocationOnScreen(mLocation);
        mBarRowLeft = mScratchRect.left - mLocation[0];
        mBarRowTop = mScratchRect.top - mLocation[1];
        mBarRowRight = mScratchRect.right - mLocation[0];
    }

    /**
     * Seed rect: the rendered space bar when the in-app keyboard is up, otherwise a space
     * bar-sized rect at the bottom centre of the terminal area.
     */
    private void resolveSeed() {
        mHost.getLocationOnScreen(mLocation);
        if (mPaletteHost.inAppKeyboardSpaceBarRect(mScratchRect)) {
            mSeed.set(mScratchRect.left - mLocation[0], mScratchRect.top - mLocation[1],
                mScratchRect.right - mLocation[0], mScratchRect.bottom - mLocation[1]);
            return;
        }
        float width = dp(SEED_WIDTH);
        float height = dp(SEED_HEIGHT);
        float centerX = mHost.getWidth() / 2f;
        float bottom = terminalBottom() - dp(4f);
        // From the control bar: it sprouts from the bar's middle.
        if (mContext == CommandPaletteContext.CONTROL_BAR && mTerlHost.barOnScreen(mScratchRect)) {
            centerX = mScratchRect.exactCenterX() - mLocation[0];
            bottom = mScratchRect.exactCenterY() - mLocation[1] + height / 2f;
        }
        mSeed.set(centerX - width / 2f, bottom - height, centerX + width / 2f, bottom);
    }

    /** The bottom stack moved under an open Home palette: the glass settles above it again. */
    private void onStackLayoutChanged(boolean moved) {
        if (!moved || !mOpen || mView == null || mContext == CommandPaletteContext.TERMINAL) return;
        // From the bar, read once the pass is over: inside it the rest of the window may not
        // have its layout yet (round 6).
        if (mContext == CommandPaletteContext.CONTROL_BAR) {
            askPlaceCheck();
            return;
        }
        placeAgain();
    }

    /**
     * Bottom edge lands mid-terminal and is clamped so the keycap strip below it never covers
     * the last prompt rows. On Home it stands in the screen's middle, clear of the dock and the
     * keyboard, instead.
     */
    private void resolveAnchor() {
        float top = terminalTop();
        float bottom = terminalBottom();
        mOpenLeft = Float.NaN;
        mOpenRight = Float.NaN;
        mBarRoomTop = Float.NaN;
        if (mContext == CommandPaletteContext.CONTROL_BAR) {
            resolveBarAnchor(barRoomTopPx(), mHost.getHeight());
            return;
        }
        if (mContext == CommandPaletteContext.HOME) {
            resolveHomeAnchor(top, bottom);
            return;
        }
        bottom = terminalRoomBottomPx(top, bottom, bottomStackTop());
        mMaxHeightPx = Float.MAX_VALUE;
        mHomeCenterY = Float.NaN;
        mHomeHighestTop = Float.NaN;
        float anchor = top + (bottom - top) * ANCHOR_FRACTION;
        float lowest = bottom - dp(STRIP_RESERVE);
        float highest = top + dp(MIN_HEIGHT);
        mAnchorY = Math.max(Math.min(anchor, lowest), Math.min(highest, lowest));
        // The overlay view fills the activity, but it may only claim touches over the terminal.
        // Below that sits the in-app keyboard, whose keys are how the palette is typed into: if
        // the overlay ate those taps, every keystroke would register as a dismissing outside tap.
        mModalBounds.set(0f, top, mHost.getWidth(), bottom);
    }

    /**
     * The bottom of the terminal's room for the palette: the terminal's column fills the window
     * and the bottom stack (dock rows and the in-app keyboard) stands over its foot, so the room
     * ends at the stack's top. A keyboard that is down stands below the screen and takes nothing.
     */
    static float terminalRoomBottomPx(float roomTopPx, float roomBottomPx, float stackTopPx) {
        return roomBottomPx
            - CommandPaletteHomeOverlay.stackHeightPx(roomTopPx, roomBottomPx, stackTopPx);
    }

    /**
     * On Home the glass stands in the screen's middle and grows about it as results arrive. The
     * page runs on under the dock and the keyboard, which overlay it (spec §5), so the glass and
     * its keycap strip never end lower than the top of the bottom stack: with the keyboard up the
     * room above it bounds the glass, which stands on that edge where the middle is too low.
     * Taps on the dock and the keyboard go through to them.
     */
    private void resolveHomeAnchor(float top, float bottom) {
        float stackHeight = CommandPaletteHomeOverlay.stackHeightPx(top, bottom, bottomStackTop());
        float room = bottom - top;
        float inset = CommandPaletteHomeOverlay.bottomInsetPx(room, stackHeight,
            dp(STRIP_RESERVE));
        mAnchorY = bottom - inset;
        mHomeCenterY = mHost.getHeight() / 2f;
        mHomeHighestTop = top + dp(SIDE_INSET);
        mMaxHeightPx = CommandPaletteHomeOverlay.availableHeightPx(room, inset, dp(SIDE_INSET),
            dp(MAX_HEIGHT));
        mModalBounds.set(0f, top, mHost.getWidth(), bottom - stackHeight);
    }

    /**
     * From the control bar the glass stands in what the bar and the keyboards leave free
     * ({@link CommandPaletteBarRoom}): above a bar in a row, beside a rail, and grows up from just
     * above them with its keycap strip under it. Taps on the bar and the keyboard go through.
     */
    private void resolveBarAnchor(float top, float bottom) {
        float[] read = mBarRoomRead;
        readBarRoom(read, top, bottom);
        CommandPaletteBarRoom room = CommandPaletteBarRoom.of(mHost.getWidth(), read[0], read[1],
            read[2], read[3], read[4], read[5], dp(SIDE_INSET), 0f, dp(BAR_MAX_WIDTH));
        mOpenLeft = room.left;
        mOpenRight = room.right;
        mAnchorY = room.anchor;
        mBarRowLeft = read[2];
        mBarRowTop = read[3];
        mBarRowRight = read[4];
        // In the bar's glass the content is the bar's row wide, as its outline is, and ends on it.
        if (mBarGlass && !Float.isNaN(read[3])) {
            mBarInsetPx = CommandPaletteBarRoom.contentInsetPx(
                dp(com.termux.app.controlbar.ControlBarPlacement.PAD_DP), mTerlHost.barCornerPx(),
                dp(CommandPaletteBarRoom.QUERY_PILL_DP));
            mOpenLeft = read[2] + mBarInsetPx;
            mOpenRight = read[4] - mBarInsetPx;
            mAnchorY = Math.min(room.anchor, read[3]);
        }
        mHomeCenterY = Float.NaN;
        mHomeHighestTop = Float.NaN;
        // No least height: a room shorter than it shrinks the glass to fit rather than clip it.
        mMaxHeightPx = Math.max(0f, Math.min(dp(BAR_MAX_HEIGHT), room.anchor - room.top));
        mModalBounds.set(room.freeLeft, top, room.freeRight, room.freeBottom);
        mBarRoomTop = room.top;
    }

    /**
     * The highest the glass from the bar may reach (its room's top, under the status bar), or NaN
     * in every other context. Its frame never draws above it, whatever height its spring holds
     * (review of round 6: a keyboard that shrank the room moved the anchor at once while the
     * height caught up on its spring, a frame with the search field above the screen).
     */
    private float mBarRoomTop = Float.NaN;

    /** The room the glass from the bar has between its top and its anchor; MAX_VALUE elsewhere. */
    private float barRoomHeight() {
        return Float.isNaN(mBarRoomTop) ? Float.MAX_VALUE : Math.max(0f, mAnchorY - mBarRoomTop);
    }

    /**
     * What the bar's placement was last read from ({@link #readBarRoom}): the room's top and
     * bottom, the bar's left, top and right, and the keys' top, in host coordinates (NaN for none).
     */
    private final float[] mBarRoomRead = new float[6];
    /** {@link #mBarRoomRead} read again before a frame is drawn, to compare. */
    private final float[] mBarRoomNow = new float[6];

    /**
     * Reads what the glass from the bar stands in ({@link CommandPaletteBarRoom}) into {@code out}:
     * the room from {@code top} to {@code bottom}, the bar where it is drawn now (NaN while it is
     * not shown) and the top of the keyboard or the extra keys (NaN when none stand up).
     */
    private void readBarRoom(@NonNull float[] out, float top, float bottom) {
        mHost.getLocationOnScreen(mLocation);
        int hostX = mLocation[0];
        int hostY = mLocation[1];
        float barLeft = Float.NaN, barTop = Float.NaN, barRight = Float.NaN;
        if (mTerlHost.barOnScreen(mScratchRect)) {
            barLeft = mScratchRect.left - hostX;
            barTop = mScratchRect.top - hostY;
            barRight = mScratchRect.right - hostX;
        }
        float keysTop = Float.NaN;
        for (int id : BAR_ROOM_KEYS) {
            View keys = mPaletteHost.findView(id);
            if (keys == null || !keys.isShown() || keys.getHeight() <= 0) continue;
            keys.getLocationOnScreen(mLocation);
            float keyTop = mLocation[1] - hostY;
            keysTop = Float.isNaN(keysTop) ? keyTop : Math.min(keysTop, keyTop);
        }
        out[0] = top;
        out[1] = bottom;
        out[2] = barLeft;
        out[3] = barTop;
        out[4] = barRight;
        out[5] = keysTop;
    }

    /**
     * The top of the room the glass from the bar stands in, in the palette host's own
     * coordinates: below the status bar and the camera's cutout as the window has them, never a
     * view's place in the pages. Round 6 (pong, build 25dc7048d): read off v1's terminal host,
     * which Terl's stacked places carry up with Home while a Workspace is in front, the room began
     * far above the screen and the palette opened from a Workspace stood above the status bar.
     */
    private float barRoomTopPx() {
        androidx.core.view.WindowInsetsCompat insets =
            androidx.core.view.ViewCompat.getRootWindowInsets(mHost);
        int inset = insets == null ? 0 : insets.getInsets(
            androidx.core.view.WindowInsetsCompat.Type.statusBars()
                | androidx.core.view.WindowInsetsCompat.Type.displayCutout()).top;
        mHost.getLocationInWindow(mLocation);
        return Math.max(0f, inset - mLocation[1]);
    }

    /** The keys the glass from the bar stays above. */
    private static final int[] BAR_ROOM_KEYS = {R.id.inapp_keyboard_container,
        R.id.terminal_toolbar_host};

    /**
     * The control bar moved (laid out again, or riding the stack): an open palette from the bar
     * checks where it stands once the window's pass is over ({@link #checkPlaceFromBar}).
     */
    public void onBarMoved() {
        askPlaceCheck();
    }

    /** Books {@link #checkPlaceFromBar} after this pass, once, while the palette from the bar is open. */
    private void askPlaceCheck() {
        if (mPlaceCheckBooked || !mOpen || mContext != CommandPaletteContext.CONTROL_BAR) return;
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
        if (!mOpen || mView == null || mContext != CommandPaletteContext.CONTROL_BAR) return;
        readBarRoom(mBarRoomNow, barRoomTopPx(), mHost.getHeight());
        if (java.util.Arrays.equals(mBarRoomNow, mBarRoomRead)) return;
        placeAgain();
    }

    /** The glass is placed again where it now stands, and moves there on its springs. */
    private void placeAgain() {
        resolveAnchor();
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
        // Covered Home with its keyboard up: the dock's rows stand under the keyboard and the band
        // above it is empty, so the keyboard alone takes its own touches (#309).
        if (Float.isNaN(coveringKeyboardTop())) {
            views.add(mPaletteHost.findView(R.id.accessory_stack_container));
        }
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

    /** The top of the bottom stack (dock rows and keyboard) in host coordinates, NaN if none. */
    private float bottomStackTop() {
        View stack = mPaletteHost.findView(R.id.accessory_stack_container);
        if (stack == null || stack.getVisibility() != View.VISIBLE || stack.getHeight() <= 0)
            return Float.NaN;
        stack.getLocationOnScreen(mLocation);
        int stackTop = mLocation[1];
        mHost.getLocationOnScreen(mLocation);
        return CommandPaletteHomeOverlay.lowerBoundTopPx(stackTop - mLocation[1],
            coveringKeyboardTop(), true);
    }

    /**
     * The in-app keyboard's top in host coordinates while it is up over a Home whose keyboard
     * covers the dock (raised on demand, #309); NaN otherwise.
     */
    private float coveringKeyboardTop() {
        if (mContext != CommandPaletteContext.HOME || !mHomeHost.isKeyboardUp()
            || com.termux.app.place.HomeKeyboardCover.liftsRows(com.termux.app.page.PageKind.HOME,
            mHomeHost.isKeyboardAlwaysOn())) return Float.NaN;
        View keyboard = mPaletteHost.findView(R.id.inapp_keyboard_container);
        if (keyboard == null || !keyboard.isShown() || keyboard.getHeight() <= 0) return Float.NaN;
        keyboard.getLocationOnScreen(mLocation);
        int keyboardTop = mLocation[1];
        mHost.getLocationOnScreen(mLocation);
        return keyboardTop - mLocation[1];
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
        // From the control bar the results grow with their count up to the tiles' cap, then
        // scroll inside; the room above the bar still bounds it.
        if (mContext == CommandPaletteContext.CONTROL_BAR) {
            float wanted = mView.chromeHeight() + mView.wantedResultsHeight();
            return Math.min(barRoomHeight(), Math.max(mView.chromeHeight(),
                Math.min(mMaxHeightPx, wanted)));
        }
        float content = mView.measuredContentHeight();
        return Math.max(mView.chromeHeight(),
            Math.min(Math.min(dp(MAX_HEIGHT), mMaxHeightPx), content));
    }

    private boolean isReducedMotion() {
        return Settings.Global.getFloat(mUiContext.getContentResolver(),
            Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
    }

    // ------------------------------------------------------------------ content

    private void rebuildRows() {
        List<CommandPaletteView.Row> rows = new ArrayList<>();
        mRowEntries.clear();
        mRowIcons.clear();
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
        // Search-first: with nothing typed the palette is only its search box and the keycap
        // strip, and it grows the ledger once there is something to narrow — or once ↓ asks for
        // the whole catalogue.
        if (!mListRevealed && mQuery.trim().isEmpty()) return;
        // A leading ">" limits the search to launcher actions; ">" alone browses them all.
        CommandPaletteRanking.Query query = CommandPaletteRanking.Query.parse(mQuery);
        if (mContext == CommandPaletteContext.CONTROL_BAR && !query.actionsOnly) {
            buildBarRows(rows, query);
            return;
        }
        boolean searching = !query.text.isEmpty();
        List<CommandPaletteFilter.Entry> ranked = searching ? rankSearch(query)
            : browseEntries(query.actionsOnly);
        // Without contact access a search offers it once per show, as the last row, so
        // the ask follows a choice rather than a keystroke.
        CommandPaletteFilter.Entry allow =
            searching && !query.actionsOnly && !mContactsAccess && !mContactsRequested
                ? TerminalCommandPalette.buildContactsAllowEntry(mUiContext) : null;
        if (ranked.isEmpty()) {
            rows.add(CommandPaletteView.Row.notice(query.actionsOnly
                ? mUiContext.getString(R.string.palette_no_action_match, upper(query.text))
                : mUiContext.getString(R.string.palette_no_match, upper(mQuery))));
            mRowEntries.add(null);
            if (allow != null) addEntryRow(rows, allow);
            return;
        }
        // A ranked result is one flat list: grouping it would fight the ranking. Only the
        // unfiltered view carries the category rules.
        if (searching) {
            for (CommandPaletteFilter.Entry entry : ranked) addEntryRow(rows, entry);
            if (allow != null) addEntryRow(rows, allow);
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
     * The control bar's rows ({@link CommandPaletteTerlSet}): Edit look or All apps, then the
     * Terminal, Linux apps and Android apps sections under their headers, each row ending in what
     * its tap does; then the actions, contacts and sessions, ranked against the query when there is
     * one and grouped under their own headers in that order. The sections are kept while typing
     * (the prototype's): an app is found by where it lives, and the ranking orders each section.
     */
    private void buildBarRows(@NonNull List<CommandPaletteView.Row> rows,
                              @NonNull CommandPaletteRanking.Query query) {
        boolean searching = !query.text.isEmpty();
        if (!searching) {
            buildMostUsedTiles(rows);
            return;
        }
        List<com.termux.app.launcher.model.LauncherAppEntry> apps = mAppProvider.getAllApps();
        // Each section keeps the palette's own order: what a query was picked for comes first.
        List<CommandPaletteTerlSet.Row> lead = CommandPaletteTerlSet.arrangeInOrder(
            searching ? CommandPaletteTerlSet.rankApps(mUiContext, apps, query.text, mAppUsage,
                mRowUsage, mQueryMemory.picksFor(mQuery, System.currentTimeMillis()))
                : mAppUsageStats.rankForAz(apps), query.text, true,
            searching ? TerminalCommandPalette.APP_ROWS_FILTERED
                : TerminalCommandPalette.APP_ROWS_UNFILTERED);
        CommandPaletteTerlSet.Section shown = null;
        for (CommandPaletteTerlSet.Row row : lead) {
            if (row.section.headed && row.section != shown) {
                rows.add(CommandPaletteView.Row.category(
                    upper(mUiContext.getString(CommandPaletteTerlSet.headerOf(row.section)))));
                mRowEntries.add(null);
            }
            shown = row.section;
            String hint = CommandPaletteTerlSet.hintText(mUiContext,
                CommandPaletteTerlSet.hintOf(row, mTerlHost::windowOpen));
            CommandPaletteFilter.Entry entry =
                CommandPaletteTerlSet.entryFor(mUiContext, row, hint, mAppShortcuts);
            if (row.entry != null && entry.iconKey != null) {
                Drawable artwork = LauncherAppDataProvider.artworkFor(mUiContext, row.entry);
                if (artwork != null) mRowIcons.put(entry.iconKey, artwork);
            }
            addEntryRow(rows, entry);
        }
        List<CommandPaletteFilter.Entry> rest = searching ? rankRest(query, false)
            : new ArrayList<>(mEntries);
        Map<String, List<CommandPaletteFilter.Entry>> byCategory = new LinkedHashMap<>();
        for (CommandPaletteFilter.Entry entry : rest) {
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
        if (searching && !mContactsAccess && !mContactsRequested)
            addEntryRow(rows, TerminalCommandPalette.buildContactsAllowEntry(mUiContext));
        if (lead.isEmpty() && rest.isEmpty()) {
            rows.add(0, CommandPaletteView.Row.notice(
                mUiContext.getString(R.string.palette_no_match, upper(mQuery))));
            mRowEntries.add(0, null);
        }
    }

    /**
     * The empty query under the control bar: the rows the user runs most (actions, apps, contacts,
     * by decayed use, {@link CommandPaletteStrip#pickTileKeys} ranking them), All apps as one tile
     * among them. Typing replaces them with the results.
     */
    private void buildMostUsedTiles(@NonNull List<CommandPaletteView.Row> rows) {
        StripResolver resolver = new StripResolver();
        List<String> keys = CommandPaletteStrip.pickTileKeys(mRowUsage, resolver::canResolve,
            DEFAULT_KEYCAP_TOOLS, BAR_TILE_COUNT, CommandPaletteTerlSet.TOOL_ALL_APPS);
        for (String key : keys) {
            StripCap cap = resolver.resolved.get(key);
            if (cap != null) addEntryRow(rows, cap.entry);
        }
    }

    /**
     * The unfiltered catalogue: every action, then the most-used apps unless only actions were
     * asked for.
     */
    @NonNull
    private List<CommandPaletteFilter.Entry> browseEntries(boolean actionsOnly) {
        if (mContext == CommandPaletteContext.HOME) {
            // Home reads Home actions, then Apps and Linux apps, then the jump rows and the rest.
            List<CommandPaletteFilter.Entry> entries = new ArrayList<>(mEntries.size() + 16);
            for (CommandPaletteFilter.Entry entry : mEntries)
                if (CommandPaletteHomeSet.CATEGORY_HOME.equals(entry.category)) entries.add(entry);
            if (!actionsOnly) {
                for (TerminalCommandPalette.AppSection section : HOME_APP_SECTIONS)
                    entries.addAll(TerminalCommandPalette.buildAppEntries(mUiContext, mAppProvider,
                        mAppUsageStats, "", mAppShortcuts, mRowIcons, null, section));
            }
            for (CommandPaletteFilter.Entry entry : mEntries)
                if (!CommandPaletteHomeSet.CATEGORY_HOME.equals(entry.category)) entries.add(entry);
            return entries;
        }
        List<CommandPaletteFilter.Entry> entries = new ArrayList<>(mEntries);
        if (!actionsOnly)
            entries.addAll(TerminalCommandPalette.buildAppEntries(mUiContext, mAppProvider,
                mAppUsageStats, "", mAppShortcuts, mRowIcons, null));
        return entries;
    }

    /** Home's two app sections; the terminal palette keeps one Apps section holding both. */
    private static final TerminalCommandPalette.AppSection[] HOME_APP_SECTIONS = {
        TerminalCommandPalette.AppSection.ANDROID, TerminalCommandPalette.AppSection.LINUX};
    private static final TerminalCommandPalette.AppSection[] TERMINAL_APP_SECTIONS = {
        TerminalCommandPalette.AppSection.ALL};
    private static final TerminalCommandPalette.AppSection[] NO_APP_SECTIONS = {};

    /**
     * One list for a search: the matching actions, apps and contacts gathered here, ordered by
     * {@link CommandPaletteRanking}.
     */
    @NonNull
    private List<CommandPaletteFilter.Entry> rankSearch(
        @NonNull CommandPaletteRanking.Query query) {
        return rankRest(query, true);
    }

    /** {@link #rankSearch}, with the apps left out unless {@code withApps} (the bar's have sections). */
    @NonNull
    private List<CommandPaletteFilter.Entry> rankRest(
        @NonNull CommandPaletteRanking.Query query, boolean withApps) {
        List<CommandPaletteRanking.Candidate> candidates =
            CommandPaletteRanking.actionCandidates(mEntries, query.text);
        if (!query.actionsOnly) {
            Map<String, Integer> appScores = new HashMap<>();
            for (TerminalCommandPalette.AppSection section : !withApps ? NO_APP_SECTIONS
                : mContext == CommandPaletteContext.HOME ? HOME_APP_SECTIONS : TERMINAL_APP_SECTIONS) {
                for (CommandPaletteFilter.Entry app : TerminalCommandPalette.buildAppEntries(
                    mUiContext, mAppProvider, mAppUsageStats, query.text, mAppShortcuts, mRowIcons,
                    appScores, section)) {
                    Integer score = app.iconKey == null ? null : appScores.get(app.iconKey);
                    if (score != null && score > 0) candidates.add(
                        new CommandPaletteRanking.Candidate(app, CommandPaletteRanking.Source.APP,
                            score));
                }
            }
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
                if (!matches.isEmpty()) ensureCallIcon();
            }
        }
        return CommandPaletteRanking.rank(candidates, mAppUsage, mRowUsage,
            mQueryMemory.picksFor(mQuery, System.currentTimeMillis()));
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
        rows.add(CommandPaletteView.Row.entry(entry.title, description,
            entry.shortcutLabel(), entry.enabled,
            entry.iconKey == null ? null : mRowIcons.get(entry.iconKey),
            // A contact row carries its call button; no other row has one, the allow row included.
            contact ? new CommandPaletteView.Row.Action(mCallIcon) : null));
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
        if (mMode == Mode.LIST && mQuery.trim().isEmpty()
            && (!mListRevealed || mContext == CommandPaletteContext.CONTROL_BAR))
            return mUiContext.getString(R.string.palette_meta_idle);
        int count = 0;
        for (CommandPaletteFilter.Entry entry : mRowEntries)
            if (entry != null && !isContactsAllow(entry)) count++;
        boolean actions = mContext == CommandPaletteContext.CONTROL_BAR
            && CommandPaletteTiles.countsActions(mQuery);
        return mUiContext.getResources().getQuantityString(
            actions ? R.plurals.palette_meta_actions : R.plurals.palette_meta_results,
            count, count);
    }

    private void clampFocus() {
        if (mRowEntries.isEmpty()) {
            mFocus = -1;
            return;
        }
        if (mFocus < 0 || mFocus >= mRowEntries.size() || mRowEntries.get(mFocus) == null)
            mFocus = firstSelectable();
    }

    /**
     * The row a fresh query focuses. Never the allow row: with nothing else
     * matched, ⏎ still hands the query to the shell rather than asking for access.
     */
    private int firstSelectable() {
        for (int i = 0; i < mRowEntries.size(); i++) {
            CommandPaletteFilter.Entry entry = mRowEntries.get(i);
            if (entry != null && !isContactsAllow(entry)) return i;
        }
        return -1;
    }

    private static boolean isContactsAllow(@NonNull CommandPaletteFilter.Entry entry) {
        return TerminalCommandPalette.TOOL_CONTACTS_ALLOW.equals(entry.toolName);
    }

    /**
     * Arrow keys in the control bar's two-column tiles: up and down a line, left and right one
     * tile ({@link CommandPaletteTiles#step}). False when the keys keep their one-column jobs.
     */
    private final CommandPaletteTiles.Browse mBrowse = new CommandPaletteTiles.Browse();

    private boolean moveFocusInTiles(int dir, boolean vertical) {
        if (mContext != CommandPaletteContext.CONTROL_BAR || mMode != Mode.LIST || mView == null)
            return false;
        int columns = mView.tileColumns();
        if (columns < 2 || mRowEntries.isEmpty()) return false;
        if (!mListRevealed && mQuery.trim().isEmpty()) return false;
        if (vertical) mBrowse.verticalStep();
        else if (!mBrowse.horizontalMovesTiles(columns)) return false;
        int count = mRowEntries.size();
        boolean[] selectable = new boolean[count];
        for (int i = 0; i < count; i++) selectable[i] = mRowEntries.get(i) != null;
        int next = CommandPaletteTiles.step(mFocus, dir, vertical, columns, selectable, count);
        if (next != mFocus) {
            mFocus = next;
            mView.setRows(mRows, mFocus);
            aimHeight();
            playTick();
            kick();
        }
        return true;
    }

    private void moveFocus(int delta) {
        if (moveFocusInTiles(delta, true)) return;
        // An arrow on the bare search box is a request to browse, not to move a focus there is
        // nothing to move.
        if (mMode == Mode.LIST && !mListRevealed && mQuery.trim().isEmpty()) {
            mListRevealed = true;
            mFocus = 0;
            rebuildRows();
            playTick();
            return;
        }
        if (mRowEntries.isEmpty()) return;
        int index = mFocus;
        for (int step = 0; step < mRowEntries.size(); step++) {
            index += delta;
            if (index < 0 || index >= mRowEntries.size()) return; // clamped, not wrapping
            if (mRowEntries.get(index) != null) {
                mFocus = index;
                mView.setRows(mRows, mFocus);
                // The focused row is the taller one, so moving focus re-targets the height.
                aimHeight();
                playTick();
                kick();
                return;
            }
        }
    }

    /**
     * Fills the strip from the usage snapshot this show took ({@link CommandPaletteStrip}): the
     * most-run rows of any kind, then the defaults. Runs when the palette opens, and again only
     * when a cold app or contact cache lands, so the strip never reorders under a finger.
     *
     * @param onlyIfChanged leave the strip alone when it would hold the same rows, so a landing
     *                      cache that resolves nothing new does not even invalidate it
     */
    private void rebuildKeycaps(boolean onlyIfChanged) {
        StripResolver resolver = new StripResolver();
        List<String> keys = CommandPaletteStrip.pickKeys(mRowUsage, resolver::canResolve,
            mContext == CommandPaletteContext.HOME ? HOME_KEYCAP_TOOLS : DEFAULT_KEYCAP_TOOLS,
            CommandPaletteView.KEYCAP_COUNT);
        if (mContactsLoaded) mStripContacts.clear();
        List<CommandPaletteView.Keycap> caps = new ArrayList<>(keys.size());
        List<CommandPaletteFilter.Entry> entries = new ArrayList<>(keys.size());
        for (String key : keys) {
            StripCap cap = resolver.resolved.get(key);
            if (cap == null) continue;
            entries.add(cap.entry);
            caps.add(cap.keycap);
            if (cap.contact == null) continue;
            if (mContactsLoaded) mStripContacts.put(key, cap.contact);
            // Shown as a monogram until the photo lands, which onContactPhoto swaps in.
            if (cap.keycap.drawsMonogram())
                mContactPhotos.request(mUiContext, cap.contact.contactId, cap.contact.photoUri(),
                    this::onContactPhoto);
        }
        if (onlyIfChanged && keys.equals(mKeycapKeys)) return;
        mKeycapKeys.clear();
        mKeycapKeys.addAll(keys);
        mKeycapEntries.clear();
        mKeycapEntries.addAll(entries);
        mKeycaps.clear();
        mKeycaps.addAll(caps);
        mView.setKeycaps(new ArrayList<>(mKeycaps));
    }

    /**
     * A contact's photo has decoded: its chip trades the monogram for it, if the palette is still
     * up and the contact still on the strip. The mark is the same size either way, so the strip
     * keeps its layout.
     */
    private void onContactPhoto(long contactId, @NonNull Drawable photo) {
        if (!mOpen || mView == null) return;
        boolean changed = false;
        for (int i = 0; i < mKeycapEntries.size(); i++) {
            CommandPaletteFilter.Entry entry = mKeycapEntries.get(i);
            if (!isContact(entry) || entry.arguments == null
                || entry.arguments.optLong("contact_id", -1) != contactId) continue;
            mKeycaps.set(i, mKeycaps.get(i).withPhoto(photo));
            changed = true;
        }
        if (changed) mView.setKeycaps(new ArrayList<>(mKeycaps));
    }

    /** A strip key turned back into the row it runs and the chip that shows it. */
    private static final class StripCap {
        final CommandPaletteFilter.Entry entry;
        final CommandPaletteView.Keycap keycap;
        /** The contact a contact chip opens, remembered for the next show; null otherwise. */
        @Nullable final CommandPaletteContacts.Contact contact;

        StripCap(@NonNull CommandPaletteFilter.Entry entry,
                 @NonNull CommandPaletteView.Keycap keycap,
                 @Nullable CommandPaletteContacts.Contact contact) {
            this.entry = entry;
            this.keycap = keycap;
            this.contact = contact;
        }
    }

    /**
     * Turns strip keys back into rows for one rebuild, reading each cache at most once: the app
     * cache by stable id and the actions by row key are indexed on first need.
     */
    private final class StripResolver {
        final Map<String, StripCap> resolved = new HashMap<>();
        @Nullable private Map<String, com.termux.app.launcher.model.LauncherAppEntry> mApps;
        @Nullable private Map<String, CommandPaletteFilter.Entry> mActions;

        boolean canResolve(@NonNull String key) {
            if (!resolved.containsKey(key)) resolved.put(key, resolve(key));
            return resolved.get(key) != null;
        }

        /**
         * The row a strip key names now, or null when it names nothing that can run: an app no
         * longer installed (or not in the warm cache yet), a contact without access or not
         * loaded, an action that is gone, disabled or asks for more. Built the way the palette
         * builds that row, so a chip runs exactly as its row would.
         */
        @Nullable
        private StripCap resolve(@NonNull String key) {
            String tool = CommandPaletteStrip.toolOf(key);
            if (LauncherToolRegistry.TOOL_APP_LAUNCH.equals(tool)) return resolveApp(key);
            if (LauncherToolRegistry.TOOL_CONTACT_OPEN.equals(tool)) return resolveContact(key);
            if (CommandPaletteTerlSet.TOOL_ALL_APPS.equals(tool)) return resolveAllApps();
            if (mActions == null) {
                mActions = new HashMap<>();
                for (CommandPaletteFilter.Entry entry : mEntries) {
                    // A submenu or a prompt asks for more than a tap; a chip only runs.
                    if (!entry.enabled || entry.isSubmenu() || entry.isArgumentPrompt()) continue;
                    String rowKey = CommandPaletteActionStats.keyFor(entry);
                    if (!mActions.containsKey(rowKey)) mActions.put(rowKey, entry);
                }
            }
            CommandPaletteFilter.Entry entry = mActions.get(key);
            if (entry == null) return null;
            return new StripCap(entry, new CommandPaletteView.Keycap(glyphFor(entry.toolName),
                CommandPaletteStrip.actionLabel(entry, bareLabel(entry.toolName))), null);
        }

        /** The bar's All apps row, a tile among the most used. */
        @NonNull
        private StripCap resolveAllApps() {
            CommandPaletteTerlSet.Row row =
                new CommandPaletteTerlSet.Row(CommandPaletteTerlSet.Section.ALL_APPS, null);
            CommandPaletteFilter.Entry entry = CommandPaletteTerlSet.entryFor(mUiContext, row,
                CommandPaletteTerlSet.hintText(mUiContext,
                    CommandPaletteTerlSet.hintOf(row, mTerlHost::windowOpen)),
                java.util.Collections.<String, String>emptyMap());
            return new StripCap(entry, new CommandPaletteView.Keycap("▦", entry.title), null);
        }

        @Nullable
        private StripCap resolveApp(@NonNull String key) {
            JSONObject arguments = CommandPaletteStrip.argumentsOf(key);
            String stableId = arguments == null ? "" : arguments.optString("query", "");
            if (stableId.isEmpty()) return null;
            // The warm cache only: a strip never waits on a PackageManager sweep.
            if (mApps == null) {
                mApps = new HashMap<>();
                for (com.termux.app.launcher.model.LauncherAppEntry app
                    : mAppProvider.getAllApps())
                    mApps.put(app.appRef.stableId(), app);
            }
            com.termux.app.launcher.model.LauncherAppEntry app = mApps.get(stableId);
            if (app == null) return null;
            Drawable artwork = LauncherAppDataProvider.artworkFor(mUiContext, app);
            CommandPaletteFilter.Entry entry;
            if (mContext == CommandPaletteContext.CONTROL_BAR) {
                // A tile opens an app as the bar's own app rows do, ending in the same hint.
                CommandPaletteTerlSet.Row row =
                    new CommandPaletteTerlSet.Row(CommandPaletteTerlSet.sectionOf(app), app);
                entry = CommandPaletteTerlSet.entryFor(mUiContext, row,
                    CommandPaletteTerlSet.hintText(mUiContext,
                        CommandPaletteTerlSet.hintOf(row, mTerlHost::windowOpen)), mAppShortcuts);
                if (artwork != null && entry.iconKey != null) mRowIcons.put(entry.iconKey, artwork);
            } else {
                entry = TerminalCommandPalette.appEntry(mUiContext, app, mAppShortcuts);
            }
            return new StripCap(entry, CommandPaletteView.Keycap.app(app.label, artwork), null);
        }

        @Nullable
        private StripCap resolveContact(@NonNull String key) {
            CommandPaletteContacts.Contact contact = stripContact(key);
            if (contact == null) return null;
            JSONObject arguments = CommandPaletteStrip.argumentsOf(key);
            String number = arguments == null ? "" : arguments.optString("number", "");
            List<CommandPaletteFilter.Entry> rows = TerminalCommandPalette.buildContactEntries(
                mUiContext, java.util.Collections.singletonList(
                    new CommandPaletteContacts.Match(contact, number)), mContactShortcuts);
            if (rows.isEmpty()) return null;
            return new StripCap(rows.get(0), CommandPaletteView.Keycap.contact(
                CommandPaletteStrip.firstName(contact.name), contact.name,
                mContactPhotos.cached(contact.contactId, contact.photoUri())), contact);
        }
    }

    /**
     * The contact a strip key names: from this show's contact cache once it has loaded, until
     * then the one the strip showed last time. Null without contact access.
     */
    @Nullable
    private CommandPaletteContacts.Contact stripContact(@NonNull String key) {
        if (!mContactsAccess) return null;
        JSONObject arguments = CommandPaletteStrip.argumentsOf(key);
        long contactId = arguments == null ? -1 : arguments.optLong("contact_id", -1);
        if (contactId < 0) return null;
        if (!mContactsLoaded) return mStripContacts.get(key);
        for (CommandPaletteContacts.Contact contact : mContacts)
            if (contact.contactId == contactId) return contact;
        return null;
    }

    private static boolean isContact(@NonNull CommandPaletteFilter.Entry entry) {
        return TerminalCommandPalette.CATEGORY_CONTACTS.equals(entry.category);
    }

    @NonNull
    private static String glyphFor(@NonNull String toolName) {
        String[] fallback = keycapFor(toolName);
        if (fallback != null) return fallback[1];
        if (toolName.startsWith("keyboard.")) return KEYBOARD_GLYPH;
        return "▸";
    }

    /** A bare tool's cap label: a default's own, else the tool's verb. */
    @NonNull
    private static String bareLabel(@NonNull String toolName) {
        String[] fallback = keycapFor(toolName);
        return fallback != null ? fallback[2] : shortLabel(toolName);
    }

    /** The fallback chip, terminal or Home, that names this tool, or null. */
    @Nullable
    private static String[] keycapFor(@NonNull String toolName) {
        for (String[] fallback : DEFAULT_KEYCAPS)
            if (fallback[0].equals(toolName)) return fallback;
        for (String[] fallback : HOME_KEYCAPS)
            if (fallback[0].equals(toolName)) return fallback;
        return null;
    }

    /** Short cap label: the tool's own verb, e.g. {@code pane.split_vertical} → {@code split}. */
    @NonNull
    private static String shortLabel(@NonNull String toolName) {
        int dot = toolName.indexOf('.');
        String tail = dot < 0 ? toolName : toolName.substring(dot + 1);
        int underscore = tail.indexOf('_');
        return underscore < 0 ? tail : tail.substring(0, underscore);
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
        // Edits, chords and tool keys follow the one field rule (FieldKeys); the keyboard's own
        // keys never get here. What is left is the query's and the list's.
        if (mFieldEditor.handle(mQueryField, value, ctrl, alt, shift)) return true;
        switch (value.getKind()) {
            case Char:
                if (!ctrl && !alt) appendText(String.valueOf(value.getChar()));
                return true;
            case String:
                if (!ctrl && !alt) appendText(value.getString());
                return true;
            case Editing:
                switch (value.getEditing()) {
                    case SPACE_BAR: appendText(" "); break;
                    case BACKSPACE: backspace(); break;
                    default: break;
                }
                return true;
            case Keyevent:
                handleKeyCode(value.getKeyevent());
                return true;
            case Event:
                if (value.getEvent() == KeyValue.Event.ACTION) commit();
                return true;
            case Slider:
                switch (value.getSlider()) {
                    case Cursor_up: moveFocus(-1); break;
                    case Cursor_down: moveFocus(1); break;
                    // Space-bar slider swipes walk the caret through the query.
                    case Cursor_left: moveQueryCursor(-Math.max(1, value.getSliderRepeat())); break;
                    case Cursor_right: moveQueryCursor(Math.max(1, value.getSliderRepeat())); break;
                    default: break;
                }
                return true;
            default:
                // Everything else is swallowed: while the palette owns the keyboard nothing
                // may leak into the shell.
                return true;
        }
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
        if (handleKeyCode(keyCode)) return true;
        if (event.isCtrlPressed() || event.isAltPressed()) return true;
        int unicode = event.getUnicodeChar();
        if (unicode >= ' ') appendText(String.valueOf((char) unicode));
        return true;
    }

    /**
     * Text committed by a system IME, claimed before the terminal writes it. The twin of
     * {@link #handleHardwareKey}: a third-party keyboard sends the overlay no key events at all, so
     * without this the palette opens on a modifier chord and then ignores everything typed into it.
     *
     * <p>The decision itself is in {@link CommandPaletteSoftKeyDecision}; only routing is here.
     */
    public boolean handleSoftKeyboardCodePoint(int codePoint, boolean ctrlDown) {
        CommandPaletteSoftKeyDecision.Action action = CommandPaletteSoftKeyDecision.decide(
            mOpen, mMode == Mode.CAPTURE, codePoint, ctrlDown);
        switch (action) {
            case IGNORE: return false;
            case APPEND: appendText(new String(Character.toChars(codePoint))); return true;
            case COMMIT: commit(); return true;
            case BACKSPACE: backspace(); return true;
            case COLLAPSE: collapse(); return true;
            case SWALLOW:
            default:
                // Capture is the one mode where swallowing silently would read as a broken palette.
                if (mMode == Mode.CAPTURE) noteCaptureNeedsKeyEvent();
                return true;
        }
    }

    private boolean handleKeyCode(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP: moveFocus(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: moveFocus(1); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (!moveFocusInTiles(-1, false)) moveQueryCursor(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (!moveFocusInTiles(1, false)) moveQueryCursor(1);
                return true;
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

    private void moveQueryCursor(int delta) {
        if (mQuery.isEmpty()) return;
        mBrowse.edited();
        int moved = Math.max(0, Math.min(clampedQueryCursor() + delta, mQuery.length()));
        if (moved == mQueryCursor) return;
        mQueryCursor = moved;
        if (mView != null) mView.setQueryCursor(mQueryCursor);
    }

    private void onQueryChanged() {
        mBrowse.edited();
        if (mMode == Mode.ARGUMENT) {
            // Nothing is focusable in argument mode; the buffer itself is the target.
            mFocus = -1;
            mView.setQuery("", "");
            mView.setArgumentMode(true, argumentPlaceholder(), mQuery);
            mView.setQueryCursor(clampedQueryCursor());
            mView.setHeader(headerMeta(), mCrumb);
            return;
        }
        mFocus = 0;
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
        mContactsLoaded = true;
        if (mOpen && mContext != CommandPaletteContext.CONTROL_BAR) rebuildKeycaps(true);
        // The tiles the empty query offers can hold a contact.
        if (mOpen && mMode == Mode.LIST
            && (!mQuery.trim().isEmpty() || mContext == CommandPaletteContext.CONTROL_BAR))
            rebuildRows();
    }

    /** The phone inside a contact row's call chip; white, so it reads on the glass. */
    private void ensureCallIcon() {
        if (mCallIcon != null) return;
        mCallIcon = ContextCompat.getDrawable(mUiContext, R.drawable.ic_palette_dial);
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
        // Backing out of a submenu lands on the list that was there, not on a bare box.
        mListRevealed = true;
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
            boolean linux = CommandPaletteHomeSet.CATEGORY_LINUX_APPS.equals(pending.category);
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
        if (mFocus < 0 || mFocus >= mRowEntries.size()) {
            runQueryInShell();
            return;
        }
        CommandPaletteFilter.Entry entry = mRowEntries.get(mFocus);
        if (entry == null) {
            runQueryInShell();
            return;
        }
        activate(entry);
    }

    private void activate(@NonNull CommandPaletteFilter.Entry entry) {
        if (!entry.enabled) {
            AppNotice.show(mUiContext, entry.disabledReason != null
                ? entry.disabledReason : mUiContext.getString(R.string.palette_empty), false);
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
     * The palette is gone by the time this is asked, so the confirmation is a sheet card rather than
     * a dialog window: the palette exists to keep a destructive action off the system IME's path,
     * and confirming it in a focus-taking window would hand back exactly what was avoided.
     */
    private void confirmThenRun(@NonNull CommandPaletteFilter.Entry entry) {
        collapse();
        TerminalSheetController sheet = mPaletteHost.terminalSheet();
        LinearLayout body = TerminalSheetViews.body(mUiContext);
        if (!entry.subtitle.isEmpty())
            TerminalSheetViews.addMessage(body, entry.subtitle);
        LinearLayout actions = TerminalSheetViews.addActionRow(body);
        TerminalSheetViews.addAction(actions, mUiContext.getString(android.R.string.cancel),
            sheet::dismiss);
        TerminalSheetViews.addAction(actions, mUiContext.getString(R.string.palette_confirm_run),
            () -> {
                sheet.dismiss();
                run(entry);
            });
        sheet.show(mUiContext.getString(R.string.palette_confirm_title, entry.title), body);
    }

    /**
     * Runs the entry. What ran is not announced here: the dispatcher names every action it
     * completes on the notice pill, for the palette and every other way in alike, so a second
     * confirmation drawn by the palette itself was the same sentence twice.
     */
    private void run(@NonNull CommandPaletteFilter.Entry entry) {
        mStats.recordRun(CommandPaletteActionStats.keyFor(entry));
        rememberPick();
        playTick();
        // The drawer's card is up over the keyboard from its first frame; a reversed sprout would
        // shrink the palette down across the keys under it (CommandPaletteShape.dismissesInPlace).
        collapse();
        if (CommandPaletteShape.dismissesInPlace(entry.toolName)) dismissImmediately();
        // Home's own rows need the wall, which the dispatcher does not reach.
        if (CommandPaletteHomeSet.runHostAction(entry, mHomeHost)) return;
        // From the control bar an app opens as the desktop opens it (its open window, if any),
        // and Edit look and All apps are the desktop's own.
        if (mContext == CommandPaletteContext.CONTROL_BAR
            && CommandPaletteTerlSet.runHostRow(entry, mTerlHost, this::appByStableId)) return;
        JSONObject result = TerminalActionDispatcher.getInstance().execute(entry.toolName,
            entry.arguments == null ? new JSONObject() : entry.arguments);
        if (!result.optBoolean("ok", false)) {
            String message = result.optString("message",
                mUiContext.getString(R.string.palette_action_failed, entry.title));
            Logger.logWarn(LOG_TAG, "Palette action " + entry.toolName + " failed: " + message);
            AppNotice.show(mUiContext, message, false);
            return;
        }
        // A window's jump row on Home switches to that window, then goes to it.
        if (mContext == CommandPaletteContext.HOME
            && CommandPaletteHomeSet.CATEGORY_WINDOWS.equals(entry.category))
            mHomeHost.goToTerminal();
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
     * tie-breaks and the keycap strip alike.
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

    /** No match: ⏎ hands the query to the shell verbatim. */
    private void runQueryInShell() {
        // An actions-only search never reaches the shell: ">name" there would truncate a file.
        if (mMode == Mode.LIST && CommandPaletteRanking.Query.parse(mQuery).actionsOnly) return;
        String command = mQuery.trim();
        collapse();
        // Home has no shell in front of the user to hand the query to, nor has the bar's search
        // with no terminal in front.
        if (mContext == CommandPaletteContext.HOME) return;
        if (mContext == CommandPaletteContext.CONTROL_BAR
            && !CommandPaletteDoor.offersTerminalRows(mTerlHost.front())) return;
        if (command.isEmpty()) return;
        com.termux.terminal.TerminalSession session = mPaletteHost.currentSession();
        if (session == null) {
            AppNotice.show(mUiContext, R.string.palette_unavailable_no_session, false);
            return;
        }
        session.write(command + "\r");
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
        // The allow row asks for access; it has no chord to bind.
        if (isContactsAllow(entry)) return;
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
    public void onKeycapTapped(int index) {
        if (index < 0 || index >= mKeycapEntries.size()) return;
        // A keycap is not an answer to whatever is typed above it.
        mPickQuery = null;
        mPickKey = null;
        CommandPaletteFilter.Entry entry = mKeycapEntries.get(index);
        // A contact is no registry tool: its chip opens the card, as its row does.
        if (isContact(entry)) {
            openContact(entry);
            return;
        }
        runEntry(entry);
    }

    @Override
    public void onOutsideTapped() {
        collapse();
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
