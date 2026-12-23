package com.termux.app.terminal.inappkeyboard;

import android.app.Activity;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Trace;
import android.view.View;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.chrome.KeyboardLog;
import com.termux.app.chrome.MotionLog;
import com.termux.app.notice.AppNotice;
import com.termux.app.place.PlaceLayout;
import com.termux.app.terminal.TerminalClipboard;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants;
import com.termux.shared.view.KeyboardUtils;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

import juloo.keyboard2.Config;
import juloo.keyboard2.KeyValue;
import juloo.keyboard2.Keyboard2View;
import juloo.keyboard2.KeyboardData;
import juloo.keyboard2.LayoutModifier;

/** Activity-scoped controller for the embedded terminal keyboard. */
public final class TermuxInAppKeyboard {

    private static final String STATE_OWNER = "in_app_keyboard_owner";
    private static final String STATE_AWAY = "in_app_keyboard_away";
    private static final String STATE_SELECTED_LAYOUT =
        "com.termux.app.terminal.inappkeyboard.SELECTED_LAYOUT";
    static final String LAYOUT_MAIN = LauncherKeyboardLayouts.LAYOUT_MAIN;
    static final String LAYOUT_NUMERIC = "numeric";
    static final String LAYOUT_GREEK_MATH = "greekmath";

    public enum ShowReason {
        FIRST_ENABLE,
        TERMINAL_TAP,
        KEYBOARD_ACTION,
        HEIGHT_ADJUSTMENT,
        /** A person asked, through {@code keyboard.show} on a key, a chord or the palette. */
        TOOL,
        /** Something on screen took text focus and the keyboard was opened for it. */
        FOCUS,
        /**
         * A field that needs typing opened (a rename, the find strip, a sheet's field, a Home
         * float): the person asked for the field, not for this keyboard, so a hardware keyboard
         * serves it just as well and the setting keeps this one down.
         */
        TEXT_ENTRY,
        /**
         * The app drawer's search raised it. Nobody pinned it and it is not the Display frame's:
         * the drawer takes it down again on close. A person's ask, so the hardware setting does not
         * hold it back (the drawer's own route already stands aside for a physical keyboard).
         */
        DRAWER_SEARCH,
        /**
         * A keyboard you left up comes back with its place: a Workspace in front of Home again,
         * the drawer closing after its list scrolled it away ({@link KeyboardOwner.Away}).
         */
        RETURN
    }

    public enum HideReason {
        KEYBOARD_ACTION,
        USER_EVENT,
        PREFERENCE_DISABLED,
        DESTROYED,
        /** The pane wall left the terminal: there is nothing on the other pages to type into. */
        WALL_PAGE,
        /** A person asked, through {@code keyboard.hide}. */
        TOOL,
        /** Text focus went away, so what a focus signal opened is closed again. */
        FOCUS,
        /** A hardware keyboard was attached and the setting asks the on-screen one to step aside. */
        HARDWARE_KEYBOARD,
        /** The app drawer closed and puts down the keyboard its search raised. */
        DRAWER_SEARCH,
        /** A place put the keyboard away for now (Home, the drawer's list): its owner stays. */
        PARKED
    }

    public enum ToggleReason {
        KEYBOARD_ACTION
    }

    /**
     * Told whenever the keyboard goes up or down for any reason but {@code FOCUS} — every dock
     * button, key, tool, wall page and preference, all of which are the user's doing as far as a
     * policy that opens the keyboard for a text field is concerned. {@code FOCUS} is that policy's
     * own doing and is deliberately not reported back to it.
     */
    public interface VisibilityListener {
        void onKeyboardVisibilityChanged(boolean shown);
    }

    private InAppKeyboardHost mHost;

    /**
     * Runs a show or hide as the keyboard's one move (#490): asked before a show or hide whose
     * {@link KeyboardMoveRoute} way is a move; answering true takes it, and the mover calls
     * {@link #show}/{@link #hide} again with the same reason when the move lands (it answers
     * false then). Null: every show and hide happens at once.
     */
    public interface Mover {
        boolean move(boolean show, @NonNull Enum<?> reason);

        /**
         * Whether a move is running: the keyboard is still visible while it closes, so a show then
         * has to reach the mover to turn it round, and a hide during an opening move likewise.
         */
        default boolean moving() {
            return false;
        }

        /** Which way the running move heads: true up, false down. Read only while {@link #moving()}. */
        default boolean opening() {
            return false;
        }

        /**
         * Whether a person's hand holds the move: the handle's drag, from the finger's claim until
         * its settle lands. A show or hide asked meanwhile is refused (the owner records nothing),
         * and the landing, the person's own show or hide, decides.
         */
        default boolean held() {
            return false;
        }
    }

    @Nullable private Mover mMover;

    public void setMover(@Nullable Mover mover) {
        mMover = mover;
    }
    private TermuxAppSharedPreferences mPreferences;
    private final ExecutorService mLayoutExecutor;
    private final TapCorrectionController mTapCorrection;
    private TermuxInAppKeyboardLayoutLoader mLayoutLoader;
    /**
     * One loader per non-main text layout the keyboard has reached, keyed by id: the file in
     * {@code ~/.termux/keyboard/layouts/} over the bundled layout it edits, or a user's own.
     * Created on first use, so a layout never swapped to costs nothing.
     */
    private final Map<String, TermuxInAppKeyboardLayoutLoader> mFileLayoutLoaders = new HashMap<>();
    /** Tests' error sink for layout files; null shows the user-facing notice. */
    @Nullable private final TermuxInAppKeyboardLayoutLoader.ErrorReporter mLayoutErrorReporter;

    private TerminalKeyEventHandler mKeyEventHandler;
    private Keyboard2View mKeyboardView;
    @Nullable private KeyPopupController mKeyPopup;
    private TerminalSession mAttachedSession;
    private KeyboardData mMainKeyboardData;
    private KeyboardData mNumericKeyboardData;
    private KeyboardData mGreekMathKeyboardData;
    /** Parsed bundled text layouts, keyed by catalogue id. Dropped whenever extra keys move. */
    private final Map<String, KeyboardData> mTextLayoutCache = new HashMap<>();
    /** {@link #trmxLayoutStamp} when the layouts were last built. */
    private String mTrmxLayoutStamp = "";
    /** One-entry memo of the parted layout: what it was parted from, by how much, and the result. */
    @Nullable private KeyboardData mPartedSource;
    @Nullable private KeyboardData mPartedResult;
    private float mPartedGapUnits;
    /**
     * A floor under the parting while something stands in it — the mouse-mode touchpad — in the
     * view's own pixels. Zero is the user's own gap, which is what every other type gets.
     */
    private int mMinSplitGapPx;
    /** The smallest change in the parting worth relaying the halves out for, in key-width units. */
    private static final float MIN_SPLIT_GAP_STEP_UNITS = 0.01f;
    private View.OnFocusChangeListener mSystemImeFocusListener;
    private TerminalKeyEventHandler.KeyValueInterceptor mKeyValueInterceptor;

    /** Whether a hardware keyboard is attached; read fresh each time, injectable for tests. */
    private BooleanSupplier mHardwareKeyboardConnected;
    private boolean mEnabled;
    private boolean mVisible;
    private boolean mDestroyed;
    private boolean mHeightAdjusting;
    private boolean mExternalTextInputActive;
    /** Between onStop and onResume: the clipboard is not watched, whatever shows the keys. */
    private boolean mStopped;
    /** The clipboard watched while the keys are up, so paste can show a picture is waiting. */
    @Nullable private ClipboardManager mWatchedClipboard;
    /** Where the focus listener went; the clipboard can only be read while the window has focus. */
    @Nullable private ViewTreeObserver mWatchedFocusObserver;
    /** The last answer of {@link #clipboardHoldsPicture}. */
    private boolean mClipboardHoldsPicture;
    /** When the clip was set, wall clock, as last read; 0 for none or an unreadable clipboard. */
    private long mClipMillis;
    /** The newest screenshot while the keys are up and may read it; null otherwise. */
    @Nullable private RecentScreenshot.Shot mScreenshot;
    /** The screenshot a paste already took, so the key goes back to the clipboard; memory only. */
    private long mConsumedScreenshotId = PasteOffer.NONE_CONSUMED;
    /** What the paste key puts in now, handed to every keyboard view made. */
    @NonNull private PasteOffer mPasteOffer = PasteOffer.CLIPBOARD;
    private final RecentScreenshot mScreenshots;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    /** Puts the key back to the clipboard once the offered screenshot stops being fresh. */
    private final Runnable mPasteOfferExpiry = this::updatePasteOffer;
    private final ClipboardManager.OnPrimaryClipChangedListener mClipChangedListener =
        this::readClipboardPicture;
    private final ViewTreeObserver.OnWindowFocusChangeListener mWindowFocusListener = hasFocus -> {
        if (hasFocus)
            readClipboardPicture();
    };
    /** The place on screen carries its own text fields, so it holds the system IME while down. */
    private boolean mPlaceOwnsSystemIme;
    /** Whether that place keeps the IME even with this keyboard on screen for something else. */
    private boolean mPlaceKeepsSystemImeWhileVisible;
    /** Whether the place actually has it right now — what was last applied to the window. */
    private boolean mPlaceHoldsSystemIme;
    /** Up for the wall's travel, not yet landed: the IME stays where it was till the landing. */
    private boolean mShownForTravel;
    private float mHeightScale = 1f;
    /**
     * The extra row-height multiplier a floating keyboard carries, from the card's grip and the
     * Settings slider. Multiplies {@link #mHeightScale} rather than replacing it, and only while
     * the keyboard is floating — docked and split keep the height the user set for them.
     */
    private float mFloatingHeightScale = 1f;
    private float mKeyMarginScale = 1f;
    private float mKeyCornerRadiusDp = -1f;
    private int mKeyOpacity = TermuxPreferenceConstants.TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_KEY_OPACITY;
    private float mPreAdjustHeightScale = 1f;
    private float mPreAdjustKeyMarginScale = 1f;
    private float mPreAdjustKeyCornerRadiusDp = -1f;
    private String mSelectedLayoutId = LAYOUT_MAIN;
    /** The hot-swap ring, in cycle order. Never empty; {@code [main]} until preferences load. */
    @NonNull
    private List<String> mLayoutRing = java.util.Collections.singletonList(LAYOUT_MAIN);
    /** Where the ring stands. A modal pad can be on screen over it without moving it. */
    @NonNull
    private String mActiveTextLayoutId = LAYOUT_MAIN;
    private String mAppliedConfigSignature;
    /**
     * Material source-role signature the currently rendered palette was built from. Only ever
     * read while {@link #mKeyboardView} is non-null, which implies {@link #createPalette()} has
     * already recorded one.
     */
    private int mAppliedPaletteSignature;
    /** Inputs of the palette on the view, so a reload that moved none of them skips the rebuild. */
    @Nullable private String mAppliedPaletteInputs;
    private String mExtraKeysStoredValue;
    /** The user's edits to keys as stored when the layouts were last built ({@link KeyEdits}). */
    private String mKeyEditsStoredValue;
    private LayoutModifier.LayoutOptions mLayoutOptions;
    private final int[] mLaunchWaveLocation = new int[2];

    @Nullable private VisibilityListener mVisibilityListener;
    private ShowReason mLastShowReason;
    private HideReason mLastHideReason;
    /** The place's keyboard type as this keyboard last heard it. */
    @NonNull private PlaceLayout.KeyboardForm mForm = PlaceLayout.KeyboardForm.DOCKED;
    private ToggleReason mLastToggleReason;

    public TermuxInAppKeyboard(InAppKeyboardHost host,
                               TermuxAppSharedPreferences preferences) {
        this(host, preferences, Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "termux-inapp-keyboard-layout");
            thread.setDaemon(true);
            return thread;
        }), null, null);
    }

    TermuxInAppKeyboard(InAppKeyboardHost host, TermuxAppSharedPreferences preferences,
                        ExecutorService layoutExecutor, File layoutFile,
                        TermuxInAppKeyboardLayoutLoader.ErrorReporter errorReporter) {
        mHost = Objects.requireNonNull(host, "host");
        mPreferences = Objects.requireNonNull(preferences, "preferences");
        mLayoutExecutor = Objects.requireNonNull(layoutExecutor, "layoutExecutor");
        mLayoutErrorReporter = errorReporter;

        Context context = requireContainer().getContext();
        mHardwareKeyboardConnected = () -> KeyboardUtils.isHardKeyboardConnected(context);
        mTapCorrection = new TapCorrectionController(
            TapCorrectionController.modelFile(context), mLayoutExecutor,
            new Handler(Looper.getMainLooper()));
        mTapCorrection.setEnabled(mPreferences.isInAppKeyboardTapCorrectionEnabled());
        mScreenshots = new RecentScreenshot(context, mLayoutExecutor, mMainHandler, shot -> {
            mScreenshot = shot;
            updatePasteOffer();
        });
        mExtraKeysStoredValue = mPreferences.getInAppKeyboardExtraKeys();
        mKeyEditsStoredValue = mPreferences.getInAppKeyboardKeyEdits();
        mTrmxLayoutStamp = trmxLayoutStamp(context);
        mLayoutOptions = buildLayoutOptions(mExtraKeysStoredValue, mKeyEditsStoredValue);
        if (layoutFile == null) {
            mLayoutLoader = new TermuxInAppKeyboardLayoutLoader(
                context, mLayoutExecutor, host::runOnMain, mLayoutOptions);
        } else {
            mLayoutLoader = new TermuxInAppKeyboardLayoutLoader(
                context, layoutFile, mLayoutExecutor, host::runOnMain, mLayoutOptions,
                errorReporter);
        }
    }

    private static LayoutModifier.LayoutOptions buildLayoutOptions(String extraKeysStoredValue,
                                                                   String keyEditsStoredValue) {
        return InAppKeyboardLayoutSource.textLayoutOptions(extraKeysStoredValue, keyEditsStoredValue);
    }

    /**
     * The user's edits to keys changed (edit mode's key card stored them): every layout is built
     * again with them, and the shown one swapped at once. Stored edits equal to the ones in use
     * cost one comparison.
     */
    public void onKeyEditsChanged() {
        String keyEdits = mPreferences.getInAppKeyboardKeyEdits();
        if (Objects.equals(mKeyEditsStoredValue, keyEdits)) return;
        mKeyEditsStoredValue = keyEdits;
        onExtraKeysChanged();
        // A layout of the user's own parses off the main thread: it lands with the edits on it.
        recheckLayout();
    }

    public boolean isEnabled() {
        return mEnabled;
    }

    /** Replaces how a connected hardware keyboard is detected; for tests. */
    void setHardwareKeyboardDetector(@NonNull BooleanSupplier detector) {
        mHardwareKeyboardConnected = Objects.requireNonNull(detector, "detector");
    }

    /**
     * Whether this keyboard is standing aside for a physical one right now: the setting asks it to
     * stay away while one is attached, and one is. A person asking for it still raises it.
     */
    public boolean yieldsToHardwareKeyboard() {
        return mEnabled && shouldHideForHardwareKeyboard();
    }

    /** Whether the setting asks this keyboard to stay away while a hardware keyboard is attached. */
    private boolean shouldHideForHardwareKeyboard() {
        return mPreferences.isSoftKeyboardEnabledOnlyIfNoHardware()
            && mHardwareKeyboardConnected.getAsBoolean();
    }

    /**
     * Taps, focus, first enable and a field opening are the app's doing; the rest are a person
     * asking for the keyboard itself.
     */
    private static boolean isAutomaticShow(@Nullable ShowReason reason) {
        return reason == ShowReason.FIRST_ENABLE || reason == ShowReason.TERMINAL_TAP
            || reason == ShowReason.FOCUS || reason == ShowReason.TEXT_ENTRY
            || reason == ShowReason.RETURN;
    }

    /** Puts down a keyboard that an automatic show raised once the setting and hardware say so. */
    private void hideForHardwareKeyboardIfNeeded() {
        if (!mVisible || !shouldHideForHardwareKeyboard() || !isAutomaticShow(mLastShowReason))
            return;
        // A park (KeyboardOwner.Away.HARDWARE): back as its raiser's when the keyboard goes.
        hide(HideReason.HARDWARE_KEYBOARD);
    }

    /** Brings back what the hardware keyboard parked, once it or the setting is gone. */
    private void restoreAfterHardwareKeyboardIfNeeded() {
        if (mOwner.away() != KeyboardOwner.Away.HARDWARE || shouldHideForHardwareKeyboard())
            return;
        // At once, as the first enable: nothing to watch, the keyboard was never on screen here.
        if (mOwner.on(KeyboardOwner.Event.HARDWARE_KEYBOARD_GONE) == KeyboardOwner.Do.SHOW)
            show(ShowReason.FIRST_ENABLE, null);
        rememberOwner();
    }

    public boolean isVisible() {
        return mEnabled && mVisible && !mExternalTextInputActive;
    }

    /**
     * Where the keyboard is going: up while a move opens it, down while one closes it, else
     * {@link #isVisible()}. A show-or-hide choice reads this, so an ask during a move turns it round.
     */
    public boolean isHeadingUp() {
        if (mMover != null && mMover.moving()) return mEnabled && mMover.opening();
        return isVisible();
    }

    /**
     * Whether a move is taking it down on its own: closing, with no hand on it. A held drag is
     * never going down here, whichever way the finger moves, until its settle lands.
     */
    public boolean isGoingDown() {
        return isVisible() && mMover != null && mMover.moving() && !mMover.held()
            && !mMover.opening();
    }

    public boolean isSystemImeSuppressed() {
        return mEnabled && !mExternalTextInputActive;
    }

    public void onCreate(Bundle state) {
        if (mDestroyed)
            return;
        mEnabled = mPreferences.isInAppKeyboardEnabled();
        mHeightScale = mPreferences.getInAppKeyboardHeightScale();
        mFloatingHeightScale = mPreferences.getInAppKeyboardFloatingHeightScale();
        mKeyMarginScale = mPreferences.getInAppKeyboardKeyMarginScale();
        mKeyCornerRadiusDp = storedKeyCornerRadiusDp();
        mKeyOpacity = mPreferences.getInAppKeyboardKeyOpacity();
        reloadLayoutRing(false);
        mSelectedLayoutId = mActiveTextLayoutId;
        if (state != null) {
            String saved = normalizeLayoutId(
                state.getString(STATE_SELECTED_LAYOUT, mActiveTextLayoutId));
            // The modal pads are not ring entries; every text layout answers to the ring.
            mSelectedLayoutId = LAYOUT_NUMERIC.equals(saved) || LAYOUT_GREEK_MATH.equals(saved)
                ? saved
                : InAppKeyboardLayoutSource.restoredTextLayoutId(mLayoutRing, saved,
                    mActiveTextLayoutId);
            if (mEnabled) {
                // Who raised it, and where it is away, ride the instance state by name; only a
                // keyboard you raised comes back (the store is for a restart of the process). No
                // owner (mid-hide, an older bundle) is down.
                mOwner.restoreState(
                    enumNamed(KeyboardOwner.Raiser.values(), state.getString(STATE_OWNER), null),
                    enumNamed(KeyboardOwner.Away.values(), state.getString(STATE_AWAY),
                        KeyboardOwner.Away.NONE));
            }
        } else if (mEnabled) {
            // A cold start brings back what the last run left (the keyboard model: a restart
            // remembers up or down); one that never wrote anything starts up, as it always did.
            mOwner.restore(mOwnerStore == null ? null : mOwnerStore.read());
            mLastShowReason = ShowReason.FIRST_ENABLE;
        }
        // Switched off, the keyboard starts down whatever the last instance left it as; up with a
        // hardware keyboard the setting yields to, it starts parked for it.
        if (mEnabled)
            mVisible = mOwner.started(mPreferences.isKeyboardTurnedOff(), shouldHideForHardwareKeyboard());
        if (mEnabled) {
            suppressSystemIme();
            if (mVisible)
                showInternal();
        } else {
            setContainerVisible(false);
        }
        // Down, the keyboard is still laid out: put the container there now, not at the first hide.
        if (mEnabled && !mVisible)
            setContainerVisible(false);
        if (mEnabled)
            rememberOwner();
    }

    /** The constant of {@code all} called {@code name}, or {@code fallback} for none. */
    @Nullable
    private static <E extends Enum<E>> E enumNamed(@NonNull E[] all, @Nullable String name, @Nullable E fallback) {
        if (name != null) {
            for (E e : all) if (e.name().equals(name)) return e;
        }
        return fallback;
    }

    public void onStart() {
        recheckLayout();
    }

    public void onResume() {
        mStopped = false;
        if (!mEnabled || mDestroyed)
            return;
        if (!mExternalTextInputActive)
            suppressSystemIme();
        recheckLayout();
        hideForHardwareKeyboardIfNeeded();
        restoreAfterHardwareKeyboardIfNeeded();
        if (mVisible && !mExternalTextInputActive)
            showInternal();
    }

    /** Cancels gesture and macro state without changing activity-instance visibility. */
    public void onStop() {
        mStopped = true;
        unwatchClipboard();
        unwatchScreenshots();
        resetInputPipeline();
        mTapCorrection.flush();
    }

    public void onDestroy() {
        if (mDestroyed)
            return;
        mDestroyed = true;
        mLastHideReason = HideReason.DESTROYED;
        unwatchClipboard();
        unwatchScreenshots();
        resetInputPipeline();
        TerminalView terminalView = mHost == null ? null : mHost.getTerminalView();
        if (terminalView != null && mSystemImeFocusListener != null)
            terminalView.setOnFocusChangeListener(null);
        if (mHost != null)
            mHost.setKeyboardHeightAdjustmentVisible(false);
        if (mHost != null)
            mHost.detachKeyboardView();
        if (mLayoutLoader != null)
            mLayoutLoader.close();
        for (TermuxInAppKeyboardLayoutLoader loader : mFileLayoutLoaders.values())
            loader.close();
        mFileLayoutLoaders.clear();
        mTapCorrection.flush();
        mLayoutExecutor.shutdown();
        destroyKeyPopup();
        mKeyboardView = null;
        mKeyEventHandler = null;
        mMainKeyboardData = null;
        mNumericKeyboardData = null;
        mGreekMathKeyboardData = null;
        mTextLayoutCache.clear();
        mSystemImeFocusListener = null;
        mAttachedSession = null;
        mLayoutLoader = null;
        mPreferences = null;
        mHost = null;
        mVisible = false;
        mEnabled = false;
        mHeightAdjusting = false;
        mExternalTextInputActive = false;
    }

    public void onSaveInstanceState(Bundle out) {
        if (out == null)
            return;
        // Up or down follows from these two (KeyboardOwner, invariant A).
        if (mOwner.owner() != null) out.putString(STATE_OWNER, mOwner.owner().name());
        out.putString(STATE_AWAY, mOwner.away().name());
        out.putString(STATE_SELECTED_LAYOUT, mSelectedLayoutId);
    }

    /**
     * What the touch engine files a layout's taps under. Grids are named by key structure, not
     * pixel size, so portrait and landscape would share one; thumbs land differently in each.
     */
    private String tapLayoutKey(String layoutId) {
        View container = mHost.getKeyboardContainer();
        boolean landscape = container != null && container.getResources().getConfiguration()
            .orientation == Configuration.ORIENTATION_LANDSCAPE;
        return landscape ? layoutId + "|landscape" : layoutId;
    }

    /** Rebuilds immutable density metrics while retaining the parsed layout. */
    public void onConfigurationChanged(Configuration configuration) {
        if (!mEnabled || mDestroyed)
            return;
        // Height scale is stored per orientation; rotation must swap to the new orientation's value
        // before the keyboard view is rebuilt below.
        if (!mHeightAdjusting)
            mHeightScale = mPreferences.getInAppKeyboardHeightScale();
        mFloatingHeightScale = mPreferences.getInAppKeyboardFloatingHeightScale();
        hideForHardwareKeyboardIfNeeded();
        resetInputPipeline();
        if (mKeyboardView != null) {
            mHost.detachKeyboardView();
            destroyKeyPopup();
        mKeyboardView = null;
        }
        if (mVisible)
            showInternal();
        restoreAfterHardwareKeyboardIfNeeded();
        // The overlay controls sample colors from the keyboard view, which was just recreated.
        if (mHeightAdjusting)
            mHost.setKeyboardHeightAdjustmentVisible(true);
        mHost.requestAccessoryGeometrySync();
    }

    /**
     * The row heights a place layout decides, applied directly: the docked height scale and the
     * floating multiplier, both kept per orientation. For the launcher's size pass — a turn of
     * the screen, a grip dragged in the Layout editor — which only moves these; the full
     * {@link #onPreferencesReloaded} stays for a real preference reload, since it also re-reads
     * the tap-correction model from disk, the palette, the layout ring and the extra keys.
     * Applied the way that reload applies them, so a height the grip is still dragging is left to
     * the grip.
     */
    public void setPlaceSizes(float heightScale, float floatingHeightScale) {
        if (mDestroyed || !mEnabled)
            return;
        applyFloatingHeightScale(floatingHeightScale, false);
        if (!mHeightAdjusting)
            applyHeightScale(heightScale);
    }

    public void onPreferencesReloaded() {
        Trace.beginSection("Keyboard.onPreferencesReloaded");
        try {
            doOnPreferencesReloaded();
        } finally {
            Trace.endSection();
        }
    }

    private void doOnPreferencesReloaded() {
        if (mDestroyed)
            return;
        boolean enabled = mPreferences.isInAppKeyboardEnabled();
        if (mEnabled && !enabled) {
            disable();
            return;
        }
        if (!mEnabled && enabled) {
            mHeightScale = mPreferences.getInAppKeyboardHeightScale();
            mFloatingHeightScale = mPreferences.getInAppKeyboardFloatingHeightScale();
            mKeyMarginScale = mPreferences.getInAppKeyboardKeyMarginScale();
            mKeyCornerRadiusDp = storedKeyCornerRadiusDp();
            mKeyOpacity = mPreferences.getInAppKeyboardKeyOpacity();
            mEnabled = true;
            mLastShowReason = ShowReason.FIRST_ENABLE;
            // Disabling ended a keyboard up and kept a parked one: a park for Home or the drawer
            // stays; otherwise it comes up, down if switched off or parked for a hardware keyboard.
            mVisible = mOwner.enabledAgain(mPreferences.isKeyboardTurnedOff(),
                shouldHideForHardwareKeyboard());
            // The ring may have been edited while the keyboard was off; render the layout it
            // ends on rather than the one this instance was created with.
            reloadLayoutRing(false);
            mSelectedLayoutId = mActiveTextLayoutId;
            suppressSystemIme();
            if (mVisible)
                showInternal();
            else
                setContainerVisible(false);
            rememberOwner();
        } else if (enabled) {
            hideForHardwareKeyboardIfNeeded();
            restoreAfterHardwareKeyboardIfNeeded();
            // Settings may have toggled the feature or forgotten the learned taps.
            mTapCorrection.reload();
            mTapCorrection.setEnabled(mPreferences.isInAppKeyboardTapCorrectionEnabled());
            if (mKeyPopup != null)
                mKeyPopup.setEnabled(mPreferences.isInAppKeyboardKeyPopupEnabled());
            String extraKeys = mPreferences.getInAppKeyboardExtraKeys();
            // Trmx's layout choice re-reads the launcher layout like extra keys do.
            String trmxLayout = trmxLayoutStamp(requireContainer().getContext());
            boolean trmxLayoutChanged = !Objects.equals(mTrmxLayoutStamp, trmxLayout);
            mTrmxLayoutStamp = trmxLayout;
            String keyEdits = mPreferences.getInAppKeyboardKeyEdits();
            if (trmxLayoutChanged || !Objects.equals(mExtraKeysStoredValue, extraKeys)
                || !Objects.equals(mKeyEditsStoredValue, keyEdits)) {
                mExtraKeysStoredValue = extraKeys;
                mKeyEditsStoredValue = keyEdits;
                onExtraKeysChanged();
            }
            refreshPalette();
            reloadLayoutRing(true);
            applyFloatingHeightScale(mPreferences.getInAppKeyboardFloatingHeightScale(), false);
            if (!mHeightAdjusting) {
                applyHeightScale(mPreferences.getInAppKeyboardHeightScale());
                applyKeyMarginScale(mPreferences.getInAppKeyboardKeyMarginScale());
                applyKeyCornerRadiusDp(storedKeyCornerRadiusDp());
                applyKeyOpacity(mPreferences.getInAppKeyboardKeyOpacity());
                // The gap slider is global and lands on the next resume, like the rows above.
                if (mForm == PlaceLayout.KeyboardForm.SPLIT)
                    applyKeyboardForm();
            }
        }
        recheckLayout();
    }

    /** Who raised the keyboard, and so who lowers it (the keyboard model, 2026-12-03). */
    @NonNull private final KeyboardOwner mOwner = new KeyboardOwner();
    /** Where who raised it is kept across a restart; null keeps it in this instance only. */
    @Nullable private KeyboardOwner.Store mOwnerStore;
    /** What {@link #mOwnerStore} was last given, so an unchanged state writes nothing. */
    @Nullable private KeyboardOwner.Memory mOwnerWritten;

    /** Where who raised the keyboard is kept across a restart; set before {@link #onCreate}. */
    public void setOwnerStore(@Nullable KeyboardOwner.Store store) {
        mOwnerStore = store;
        mOwnerWritten = store == null ? null : store.read();
    }

    /** Who raised the keyboard now up (or away for now). */
    @NonNull
    public KeyboardOwner owner() {
        return mOwner;
    }

    /**
     * {@code event} happened: the owner answers ({@link KeyboardOwner#on}) and the keyboard goes up
     * or down as it says, as the one move ({@code showReason}, {@code hideReason}); the show or
     * hide confirms what actually happened. Returns the answer.
     */
    @NonNull
    public KeyboardOwner.Do onOwnerEvent(@NonNull KeyboardOwner.Event event,
                                         @NonNull ShowReason showReason, @NonNull HideReason hideReason) {
        if (mDestroyed) return KeyboardOwner.Do.NOTHING;
        if (!mEnabled) {
            // Disabled, the keyboard is down and stays down, but the owner follows the places:
            // a park whose place came back is forgotten, so switching it on there brings it up.
            mOwner.onWhileDisabled(event);
            rememberOwner();
            return KeyboardOwner.Do.NOTHING;
        }
        KeyboardOwner.Do answer = mOwner.on(event);
        if (answer == KeyboardOwner.Do.NOTHING && event == KeyboardOwner.Event.DRAWER_SCROLLED
                && isShownForTravel()) {
            // Up only as a travel's preview (the owner has it down): the list scrolling drops the
            // preview. Its hide confirms to an owner that has nothing to change.
            mParkingTo = KeyboardOwner.Away.NONE;
            hide(HideReason.PARKED);
        } else if (answer == KeyboardOwner.Do.SHOW) {
            show(showReason, KeyboardOwner.raiserOf(event));
        } else if (answer == KeyboardOwner.Do.HIDE) {
            KeyboardOwner.Away place = KeyboardOwner.parksAt(event);
            if (place != KeyboardOwner.Away.NONE) {
                mParkingTo = place;
                hide(HideReason.PARKED);
            } else {
                hide(hideReason);
            }
        }
        rememberOwner();
        return answer;
    }

    /** Where a raise belongs ({@link KeyboardOwner.PlaceSource}); set before the first show. */
    public void setPlaceSource(@NonNull KeyboardOwner.PlaceSource places) {
        mOwner.setPlaceSource(places);
    }

    /** The wall came to rest on {@code place} ({@link KeyboardOwner#onWallSettled}). */
    public void onWallSettled(@NonNull Object place) {
        if (!mDestroyed) mOwner.onWallSettled(place);
    }

    /**
     * The wall committed to {@code arrived} from {@code left} ({@link KeyboardOwner#onPageCommitted}).
     * Returns true when the keyboard is the arriving page's raiser's and stays up whatever the
     * place's rest says; otherwise the rest puts it where it wants, which ends a raiser of the page
     * left that it does not want up.
     */
    public boolean onWallPageCommitted(@NonNull Object left, @NonNull Object arrived,
                                       boolean arrivingWantsKeyboard) {
        if (mDestroyed) return false;
        KeyboardOwner.PageChange change = mOwner.onPageCommitted(left, arrived, arrivingWantsKeyboard);
        if (change == KeyboardOwner.PageChange.HANDOVER) rememberOwner();
        return change == KeyboardOwner.PageChange.ARRIVING;
    }

    /**
     * Where a {@link HideReason#PARKED} hide parks the keyboard: the place whose event last asked
     * for one. A move's landing repeats that hide later, by when the owner has it parked already.
     */
    @NonNull private KeyboardOwner.Away mParkingTo = KeyboardOwner.Away.NONE;

    /** Writes what a restart brings back, when it changed. */
    private void rememberOwner() {
        KeyboardOwner.Store store = mOwnerStore;
        if (store == null || mDestroyed) return;
        KeyboardOwner.Memory memory = mOwner.memory();
        if (memory == mOwnerWritten) return;
        mOwnerWritten = memory;
        store.write(memory);
    }

    /** The owner's state for a {@link KeyboardLog} line. */
    @NonNull
    private String ownerFields() {
        return "owner=" + mOwner.owner() + " away=" + mOwner.away() + " up=" + mOwner.up() + " shown=" + mVisible;
    }

    /** Tells the owner how a show naming {@code raiser} for {@code reason} came out. */
    private void confirmShow(@Nullable KeyboardOwner.Raiser raiser, @Nullable ShowReason reason,
                             @NonNull KeyboardOwner.Outcome outcome) {
        confirmShow(raiser, reason, claimsFor(raiser, reason), outcome);
    }

    /** As above with the claim already decided; {@code reason} is only for the log's line. */
    private void confirmShow(@Nullable KeyboardOwner.Raiser raiser, @Nullable ShowReason reason, boolean claims,
                             @NonNull KeyboardOwner.Outcome outcome) {
        mOwner.showDone(raiser, claims, outcome);
        if (MotionLog.enabled) {
            KeyboardLog.log("show", "reason=" + reason + " raiser=" + raiser + " claims=" + claims
                + " out=" + outcome + " " + ownerFields());
        }
        rememberOwner();
    }

    /** Whether a show naming {@code raiser} for {@code reason} is you claiming a keyboard already up. */
    private static boolean claimsFor(@Nullable KeyboardOwner.Raiser raiser, @Nullable ShowReason reason) {
        return raiser == KeyboardOwner.Raiser.USER && reason != null && KeyboardOwner.claims(reason);
    }

    /*
     * The show the mover took and has not landed yet (its reason, raiser and claim). The move's
     * landing (show again with the same reason, later or inside Mover#move) names this show's
     * raiser, not its own reason's: a field's keyboard is the field's from its ask to its landing
     * (the pre-roll between is a preview the owner never hears of). Cleared by the landing and by
     * any hide.
     */
    private boolean mMoveShowPending;
    @Nullable private ShowReason mMoveShowReason;
    @Nullable private KeyboardOwner.Raiser mMoveShowRaiser;
    private boolean mMoveShowClaims;

    private void forgetMoveShow() {
        mMoveShowPending = false;
        mMoveShowReason = null;
        mMoveShowRaiser = null;
        mMoveShowClaims = false;
    }

    /** Tells the owner how a hide for {@code reason} came out. */
    private void confirmHide(@NonNull HideReason reason, @NonNull KeyboardOwner.Outcome outcome) {
        KeyboardOwner.Away parkTo = reason == HideReason.PARKED ? mParkingTo
            : reason == HideReason.HARDWARE_KEYBOARD ? KeyboardOwner.Away.HARDWARE
            : KeyboardOwner.Away.NONE;
        mOwner.hideDone(reason, parkTo, outcome);
        if (MotionLog.enabled) {
            KeyboardLog.log("hide", "reason=" + reason + " park=" + parkTo + " out=" + outcome + " " + ownerFields());
        }
        rememberOwner();
    }

    public void show(ShowReason reason) {
        show(reason, reason == null ? null : KeyboardOwner.raiserFor(reason));
    }

    /** {@link #show}, naming {@code raiser} to the owner (null: a parked keyboard's own return). */
    private void show(ShowReason reason, @Nullable KeyboardOwner.Raiser raiser) {
        if (!mEnabled || mDestroyed)
            return;
        Objects.requireNonNull(reason, "reason");
        // Switched off, nothing raises it — not a tap, not a focus signal, not a key that meant
        // to. Whoever turns it back on goes through setTurnedOff first. The height editor is the
        // one exception: it has to show the rows it is resizing. Under a hand on the handle,
        // nothing either (not even a hardware park): the drag's landing decides.
        if ((mPreferences.isKeyboardTurnedOff() || isHeldByHand(false))
                && reason != ShowReason.HEIGHT_ADJUSTMENT) {
            confirmShow(raiser, reason, KeyboardOwner.Outcome.REFUSED);
            return;
        }
        if (!mayShowBesideHardwareKeyboard(reason)) {
            confirmShow(raiser, reason, KeyboardOwner.Outcome.REFUSED_FOR_HARDWARE);
            return;
        }
        boolean claims = claimsFor(raiser, reason);
        if (mMover != null && (!isVisible() || mMover.moving())) {
            // Recorded before the mover runs: a landing inside move() reads it.
            boolean wasPending = mMoveShowPending;
            ShowReason wasReason = mMoveShowReason;
            KeyboardOwner.Raiser wasRaiser = mMoveShowRaiser;
            boolean wasClaims = mMoveShowClaims;
            mMoveShowPending = true;
            mMoveShowReason = reason;
            mMoveShowRaiser = raiser;
            mMoveShowClaims = claims;
            if (mMover.move(true, reason)) {
                confirmShow(raiser, reason, claims, KeyboardOwner.Outcome.DEFERRED);
                return;
            }
            // Not taken: this is at once, or the landing of the show recorded before it.
            if (mMoveShowPending && mMoveShowReason == reason && mMoveShowRaiser == raiser
                    && mMoveShowClaims == claims) {
                mMoveShowPending = wasPending;
                mMoveShowReason = wasReason;
                mMoveShowRaiser = wasRaiser;
                mMoveShowClaims = wasClaims;
            }
        }
        if (mMoveShowPending && mMoveShowReason == reason) {
            // The landing: the show the mover took names who raised it.
            raiser = mMoveShowRaiser;
            claims = mMoveShowClaims;
            forgetMoveShow();
        }
        Trace.beginSection("Keyboard.show");
        try {
            boolean wasVisible = mVisible;
            View container = mHost == null ? null : mHost.getKeyboardContainer();
            boolean repeatsTravelShow = showRepeatsTravelShow(wasVisible, mShownForTravel,
                container != null && container.getVisibility() == View.VISIBLE,
                mExternalTextInputActive);
            mLastShowReason = reason;
            mVisible = true;
            mShownForTravel = false;
            // Shown, this keyboard is the one typing: the place gives the IME back — unless the
            // place keeps it while this keyboard is up, in which case the suppression below is a
            // no-op.
            if (!(mPlaceOwnsSystemIme && mPlaceKeepsSystemImeWhileVisible))
                mPlaceHoldsSystemIme = false;
            suppressSystemIme();
            // The travel show already put the keys up, laid out and watched; the landing only
            // takes over typing, so it does not run the show's view and geometry work again.
            if (!repeatsTravelShow) showInternal();
            // Confirmed before anyone hears of it, so a listener asking the owner reads it up.
            confirmShow(raiser, reason, claims, KeyboardOwner.Outcome.APPLIED);
            if (!wasVisible && reason != ShowReason.FOCUS) notifyVisibilityChanged(true);
        } finally {
            Trace.endSection();
        }
    }

    /**
     * Whether a person's hand holds the keyboard's move ({@link Mover#held}), so a show or hide
     * asked now is refused, not deferred: the drag would throw it away, and its landing is the
     * person's own show or hide. {@code exempt}: the height editor's show and the feature switched
     * off go through whatever holds it.
     */
    private boolean isHeldByHand(boolean exempt) {
        return !exempt && mMover != null && mMover.held();
    }

    /** Whether the keyboard is up only as a travel's preview, which the owner has not been told of. */
    public boolean isShownForTravel() {
        return mVisible && mShownForTravel;
    }

    /**
     * Whether a {@link #show} only repeats the {@link #showForTravel} that raised the keyboard:
     * it is up for travel, its container is on screen and no outside field has taken the keys.
     */
    static boolean showRepeatsTravelShow(boolean wasVisible, boolean shownForTravel,
                                         boolean containerVisible, boolean externalTextInput) {
        return wasVisible && shownForTravel && containerVisible && !externalTextInput;
    }

    /**
     * {@link #show}, for the wall's slide bringing the keyboard up below the screen ahead of the
     * place that wants it (TermuxActivity#preRollTravelKeyboard). Nothing can be typed on a
     * keyboard that has not been revealed yet, so the place keeps the system IME until the wall
     * lands and settles who owns it ({@link #setPlaceOwnsSystemIme}): changing the window's IME
     * flags relayouts the whole window, which the first frame of a slide cannot afford.
     */
    public void showForTravel(ShowReason reason) {
        if (!mEnabled || mDestroyed)
            return;
        Objects.requireNonNull(reason, "reason");
        // A preview, not a destination: the owner is told nothing, so neither the instance state
        // nor the restart store changes. What lands confirms it: the show the travel stood in for
        // (the move's landing, the place's own show at the wall's settle), or the hide that takes
        // a preview that came back away again.
        if (mPreferences.isKeyboardTurnedOff() || !mayShowBesideHardwareKeyboard(reason))
            return;
        Trace.beginSection("Keyboard.showForTravel");
        try {
            boolean wasVisible = mVisible;
            mLastShowReason = reason;
            mVisible = true;
            if (!wasVisible) mShownForTravel = true;
            showInternal();
            if (!wasVisible && reason != ShowReason.FOCUS) notifyVisibilityChanged(true);
        } finally {
            Trace.endSection();
        }
    }

    /**
     * Whether a show may go ahead. With the hardware keyboard setting on and one attached, the
     * automatic reasons are kept out (the owner parks them for the hardware keyboard); a person
     * asking goes through.
     */
    private boolean mayShowBesideHardwareKeyboard(@NonNull ShowReason reason) {
        return !isAutomaticShow(reason) || !shouldHideForHardwareKeyboard();
    }

    public void hide(HideReason reason) {
        if (!mEnabled || mDestroyed)
            return;
        Objects.requireNonNull(reason, "reason");
        // The height editor holds the keyboard up; only the feature switched off takes it down.
        if (mHeightAdjusting && reason != HideReason.PREFERENCE_DISABLED) {
            confirmHide(reason, KeyboardOwner.Outcome.SKIPPED);
            return;
        }
        // Disabling or switching it off goes through a hand on the handle: a drag that then
        // settles up has nothing left to land on (its show is refused while switched off).
        if (isHeldByHand(reason == HideReason.PREFERENCE_DISABLED || mPreferences.isKeyboardTurnedOff())) {
            confirmHide(reason, KeyboardOwner.Outcome.REFUSED);
            return;
        }
        if (mMover != null && (isVisible() || mMover.moving()) && mMover.move(false, reason)) {
            // A hide turns a pending show's move round: that show will not land.
            forgetMoveShow();
            confirmHide(reason, KeyboardOwner.Outcome.DEFERRED);
            return;
        }
        Trace.beginSection("Keyboard.hide");
        try {
            boolean wasVisible = mVisible;
            mLastHideReason = reason;
            mVisible = false;
            mShownForTravel = false;
            resetInputPipeline();
            // The panel stands over the keys, so it goes down with them; the next show is the keys.
            mHost.hideClipboardPanel();
            setContainerVisible(false);
            mHost.requestAccessoryGeometrySync();
            // Down on a place that has its own fields, the IME goes back to the place.
            syncPlaceSystemIme();
            // Confirmed before anyone hears of it, so a listener asking the owner reads it down.
            forgetMoveShow();
            confirmHide(reason, KeyboardOwner.Outcome.APPLIED);
            if (wasVisible && reason != HideReason.FOCUS) notifyVisibilityChanged(false);
        } finally {
            Trace.endSection();
        }
    }

    /** Whether the user has switched the keyboard off, so nothing but turning it on raises it. */
    public boolean isTurnedOff() {
        return mPreferences.isKeyboardTurnedOff();
    }

    /**
     * Switches the keyboard off or back on. Off puts it down now and keeps it down; on raises it,
     * since whoever turned it on is about to type.
     */
    public void setTurnedOff(boolean off) {
        if (mDestroyed)
            return;
        mPreferences.setKeyboardTurnedOff(off);
        if (!mEnabled)
            return;
        if (off)
            hide(HideReason.KEYBOARD_ACTION);
        else
            show(ShowReason.KEYBOARD_ACTION);
    }

    /**
     * Switches the keyboard back on for {@code reason}'s show, which names who raised it: the
     * drawer's search turning it on raises the search's keyboard, which goes with the search, not
     * yours. {@link #setTurnedOff}(false) is the keyboard key's: yours.
     */
    public void turnOnFor(@NonNull ShowReason reason) {
        if (mDestroyed)
            return;
        mPreferences.setKeyboardTurnedOff(false);
        if (!mEnabled)
            return;
        show(reason);
    }

    /** Watch every show and hide that is not a focus signal; pass null to stop. */
    public void setVisibilityListener(@Nullable VisibilityListener listener) {
        mVisibilityListener = listener;
    }

    private void notifyVisibilityChanged(boolean shown) {
        VisibilityListener listener = mVisibilityListener;
        if (listener != null) listener.onKeyboardVisibilityChanged(shown);
    }

    public void toggle(ToggleReason reason) {
        if (!mEnabled || mDestroyed)
            return;
        mLastToggleReason = Objects.requireNonNull(reason, "reason");
        // During a move, the way it heads: a toggle within a close brings the keyboard back.
        if (mMover != null && mMover.moving() ? mMover.opening() : mVisible)
            hide(HideReason.KEYBOARD_ACTION);
        else
            show(ShowReason.KEYBOARD_ACTION);
    }

    /**
     * The keyboard type the place on screen resolves to, as last handed in. The keyboard is the
     * observer here, not the owner: the value lives in {@code PlaceLayoutStore} and reaches this
     * from the activity's arrangement pass, so the cycle key, the Layout page, a rotation and a
     * move to another place all arrive the same way.
     */
    @NonNull
    public PlaceLayout.KeyboardForm getForm() {
        return mForm;
    }

    /**
     * Hears that the place's keyboard type moved. Split re-parts the layout on screen and docked
     * puts it back together; the floating frame hangs off this callback too.
     */
    public void onKeyboardFormChanged(@NonNull PlaceLayout.KeyboardForm form) {
        if (mDestroyed || mForm == form)
            return;
        mForm = form;
        if (!mEnabled)
            return;
        applyKeyboardForm();
    }

    public void attachSession(TerminalSession session) {
        if (mAttachedSession == session)
            return;
        resetInputPipeline();
        mAttachedSession = session;
    }

    /** Enters activity-owned keyboard geometry adjustment in the terminal foreground. */
    public void beginHeightAdjustment() {
        if (!mEnabled || mDestroyed)
            return;
        if (!mHeightAdjusting) {
            mPreAdjustHeightScale = mHeightScale;
            mPreAdjustKeyMarginScale = mKeyMarginScale;
            mPreAdjustKeyCornerRadiusDp = mKeyCornerRadiusDp;
            mHeightAdjusting = true;
        }
        show(ShowReason.HEIGHT_ADJUSTMENT);
        mHost.setKeyboardHeightAdjustmentVisible(true);
        mHost.requestAccessoryGeometrySync();
    }

    /** Applies one drag-frame preview without writing preferences. */
    public void previewHeightScale(float heightScale) {
        if (!mHeightAdjusting || mDestroyed)
            return;
        applyHeightScale(heightScale, true);
    }

    /** Applies one key-spacing slider preview without writing preferences. */
    public void previewKeyMarginScale(float keyMarginScale) {
        if (!mHeightAdjusting || mDestroyed)
            return;
        applyKeyMarginScale(keyMarginScale, true);
    }

    /** Applies one corner-radius slider preview without writing preferences. */
    public void previewKeyCornerRadiusDp(float radiusDp) {
        if (!mHeightAdjusting || mDestroyed)
            return;
        applyKeyCornerRadiusDp(radiusDp, true);
    }

    /** Lightweight live previews used by the unified surface editor. */
    public void previewSurfaceEditorHeightScale(float heightScale) {
        if (!mEnabled || mDestroyed)
            return;
        applyHeightScale(heightScale, true);
    }

    public void previewSurfaceEditorKeyMarginScale(float keyMarginScale) {
        if (!mEnabled || mDestroyed)
            return;
        applyKeyMarginScale(keyMarginScale, true);
    }

    public void previewSurfaceEditorKeyCornerRadiusDp(float radiusDp) {
        if (!mEnabled || mDestroyed)
            return;
        applyKeyCornerRadiusDp(radiusDp, true);
    }

    /**
     * Key-cap opacity preview (Look › Custom's Keys). Deliberately cheap: it repaints only the
     * keyboard view itself — no geometry sync, no accessory glass re-render — and re-chooses
     * the legends on the caps as drawn, handing the view a palette only when one moved.
     */
    public void previewSurfaceEditorKeyOpacity(int opacityPercent) {
        if (!mEnabled || mDestroyed)
            return;
        applyKeyOpacity(opacityPercent);
    }

    public void confirmHeightAdjustment() {
        if (!mHeightAdjusting || mDestroyed)
            return;
        mPreferences.setInAppKeyboardHeightScale(mHeightScale);
        mPreferences.setInAppKeyboardKeyMarginScale(mKeyMarginScale);
        // A radius moved here becomes the keys' own, as the Keyboard card's slider makes it; one
        // left alone keeps following whatever the keys follow.
        KeyCorners corners = mKeyCorners;
        if (corners == null)
            mPreferences.setInAppKeyboardKeyCornerRadiusDp(mKeyCornerRadiusDp);
        else if (Float.compare(mKeyCornerRadiusDp, mPreAdjustKeyCornerRadiusDp) != 0)
            corners.keep(mKeyCornerRadiusDp);
        finishHeightAdjustment();
    }

    public void cancelHeightAdjustment() {
        if (!mHeightAdjusting || mDestroyed)
            return;
        applyHeightScale(mPreAdjustHeightScale);
        applyKeyMarginScale(mPreAdjustKeyMarginScale);
        applyKeyCornerRadiusDp(mPreAdjustKeyCornerRadiusDp);
        finishHeightAdjustment();
    }

    private void finishHeightAdjustment() {
        mHeightAdjusting = false;
        mHost.setKeyboardHeightAdjustmentVisible(false);
        mHost.requestAccessoryGeometrySync();
    }

    private void applyHeightScale(float heightScale) {
        applyHeightScale(heightScale, false);
    }

    private void applyHeightScale(float heightScale, boolean livePreview) {
        float clamped = TermuxAppSharedPreferences.clampInAppKeyboardHeightScale(heightScale);
        if (Float.compare(mHeightScale, clamped) == 0)
            return;
        mHeightScale = clamped;
        pushHeightScaleToView();
        requestIntrinsicSizeGeometrySync(livePreview);
    }

    /** One drag-frame preview of the floating row height, with nothing written. */
    public void previewFloatingHeightScale(float floatingHeightScale) {
        applyFloatingHeightScale(floatingHeightScale, true);
    }

    /** The stored floating row height, after the grip drag lifted or the slider landed. */
    public void setFloatingHeightScale(float floatingHeightScale) {
        applyFloatingHeightScale(floatingHeightScale, false);
    }

    /** The floating multiplier the keyboard is currently sized by. */
    public float getFloatingHeightScale() {
        return mFloatingHeightScale;
    }

    private void applyFloatingHeightScale(float floatingHeightScale, boolean livePreview) {
        if (!mEnabled || mDestroyed)
            return;
        float clamped = TermuxAppSharedPreferences.clampInAppKeyboardFloatingHeightScale(
            floatingHeightScale);
        if (Float.compare(mFloatingHeightScale, clamped) == 0)
            return;
        mFloatingHeightScale = clamped;
        // Docked and split are sized by the height scale alone, so the new multiplier is only
        // remembered until the keyboard floats again — which re-applies it through the form.
        if (mForm != PlaceLayout.KeyboardForm.FLOATING)
            return;
        pushHeightScaleToView();
        requestIntrinsicSizeGeometrySync(livePreview);
    }

    /**
     * The row height the keyboard is actually laid out at: the user's height, times the floating
     * multiplier while it is floating. {@link KeyboardGeometryChoreographer}'s frame cap still
     * applies on top — this only asks for a height, it does not get to keep it.
     */
    private float effectiveHeightScale() {
        return mForm == PlaceLayout.KeyboardForm.FLOATING
            ? mHeightScale * mFloatingHeightScale : mHeightScale;
    }

    private void pushHeightScaleToView() {
        if (mKeyboardView != null)
            mKeyboardView.setHeightScale(effectiveHeightScale());
    }

    private void applyKeyMarginScale(float keyMarginScale) {
        applyKeyMarginScale(keyMarginScale, false);
    }


    private void applyKeyMarginScale(float keyMarginScale, boolean livePreview) {
        float clamped = TermuxAppSharedPreferences.clampInAppKeyboardKeyMarginScale(
            keyMarginScale);
        if (Float.compare(mKeyMarginScale, clamped) == 0)
            return;
        mKeyMarginScale = clamped;
        if (mKeyboardView != null)
            mKeyboardView.setKeyMarginScale(mKeyMarginScale);
        requestIntrinsicSizeGeometrySync(livePreview);
    }

    private void applyKeyOpacity(int opacityPercent) {
        int clamped = TermuxAppSharedPreferences.clampInAppKeyboardKeyOpacity(opacityPercent);
        if (mKeyOpacity == clamped)
            return;
        mKeyOpacity = clamped;
        if (mKeyboardView == null || mDestroyed)
            return;
        mKeyboardView.setKeyOpacity(mKeyOpacity < 0 ? -1f : mKeyOpacity / 100f);
        // The legends are chosen on the caps as drawn at this opacity: repaint them only when
        // that moved a colour the keyboard draws.
        juloo.keyboard2.Theme.Palette next = createPalette();
        if (mAppliedPalette != null && sameInks(mAppliedPalette, next))
            return;
        mKeyboardView.setPalette(next);
        mAppliedPalette = next;
        applyCustomColorScheme();
        if (mKeyPopup != null) mKeyPopup.refresh(mScreenColours);
    }

    /** Configured absolute key opacity, or the theme's current effective one when unset. */
    public int getEffectiveKeyOpacityPercent() {
        if (mKeyOpacity >= 0)
            return mKeyOpacity;
        if (mKeyboardView != null)
            return mKeyboardView.getEffectiveKeyFillOpacityPercent();
        return 100;
    }

    /**
     * What a letter key's label is drawn in and the cap it stands on, then the same for a function
     * key (Ctrl, Alt, Fn, the arrows), for the keyboard's legibility band:
     * {@code {label, cap, functionLabel, functionCap}}, each cap in its key colour at its live
     * fill alpha (the user's key opacity, or the theme's own; a function chip lets through as much
     * more glass as the palette gives it). Null while there is no keyboard view. The band measures
     * them and veils the host where no legend tone the palette can choose reads.
     */
    @Nullable
    public int[] letterKeyLegibilityInks() {
        if (mDestroyed || mKeyboardView == null)
            return null;
        juloo.keyboard2.Theme.Palette palette = createPalette();
        int alpha = Math.max(0, Math.min(255,
            Math.round(255f * getEffectiveKeyOpacityPercent() / 100f)));
        int cap = (alpha << 24) | (palette.keyBackground & 0x00FFFFFF);
        // A host-set key opacity fills every cap alike; the theme's own scales each role's alpha.
        int keyAlpha = android.graphics.Color.alpha(palette.keyBackground);
        int functionAlpha = mKeyOpacity >= 0 || keyAlpha == 0 ? alpha : Math.max(0, Math.min(255,
            Math.round(alpha * android.graphics.Color.alpha(palette.functionKeyBackground)
                / (float) keyAlpha)));
        int functionCap = (functionAlpha << 24) | (palette.functionKeyBackground & 0x00FFFFFF);
        // The function legends are drawn secondary (Ctrl, Alt, Fn, Shift, the arrows, 123+), the
        // tone moved toward mid grey, so the veil is bought for that rendition.
        return new int[] {palette.labelColor | 0xFF000000, cap,
            InAppKeyboardPaletteFactory.secondaryOf(palette.functionLabelColor), functionCap};
    }

    private void applyKeyCornerRadiusDp(float radiusDp) {
        applyKeyCornerRadiusDp(radiusDp, false);
    }

    private void applyKeyCornerRadiusDp(float radiusDp, boolean livePreview) {
        float clamped = TermuxAppSharedPreferences.clampInAppKeyboardKeyCornerRadiusDp(radiusDp);
        if (Float.compare(mKeyCornerRadiusDp, clamped) == 0)
            return;
        mKeyCornerRadiusDp = clamped;
        if (mKeyboardView != null)
            mKeyboardView.setKeyCornerRadiusOverride(radiusDpToPx(mKeyCornerRadiusDp));
        requestIntrinsicSizeGeometrySync(livePreview);
    }

    /**
     * Invalidates the activity-owned measurement before recomputing accessory geometry. The
     * keyboard view can change intrinsic height without changing the available root bounds (for
     * example when the async custom layout replaces the bundled fallback), so a plain layout
     * request is not enough to invalidate the activity's width/height-keyed measurement cache.
     */
    private void requestIntrinsicSizeGeometrySync(boolean livePreview) {
        if (livePreview) {
            mHost.requestAccessoryGeometryPreviewSync();
        } else {
            mHost.invalidateKeyboardMeasurement();
            mHost.requestAccessoryGeometrySync();
        }
    }

    private void requestIntrinsicSizeGeometrySync() {
        requestIntrinsicSizeGeometrySync(false);
    }

    private float radiusDpToPx(float radiusDp) {
        if (radiusDp < 0f)
            return -1f;
        return radiusDp * requireContainer().getResources().getDisplayMetrics().density;
    }

    public static float calculateHeightScaleForDrag(float startScale, float dragDeltaY,
                                                     float unscaledKeyboardHeight) {
        if (unscaledKeyboardHeight <= 0f || Float.isNaN(unscaledKeyboardHeight)
            || Float.isInfinite(unscaledKeyboardHeight))
            return TermuxAppSharedPreferences.clampInAppKeyboardHeightScale(startScale);
        return TermuxAppSharedPreferences.clampInAppKeyboardHeightScale(
            startScale - dragDeltaY / unscaledKeyboardHeight);
    }

    public boolean isHeightAdjusting() {
        return mHeightAdjusting;
    }

    public float getHeightScale() {
        return mHeightScale;
    }

    public float getKeyMarginScale() {
        return mKeyMarginScale;
    }

    /** Returns the stored override in dp, or -1 when the active palette owns the radius. */
    public float getKeyCornerRadiusDp() {
        return mKeyCornerRadiusDp;
    }

    /** Returns the radius currently rendered, including palette fallback, in dp. */
    public float getEffectiveKeyCornerRadiusDp() {
        if (mKeyboardView == null)
            return Math.max(0f, mKeyCornerRadiusDp);
        float density = requireContainer().getResources().getDisplayMetrics().density;
        return mKeyboardView.getEffectiveKeyCornerRadiusPx() / Math.max(0.0001f, density);
    }

    /** Returns from a modal pad to the text layout the ring is on. */
    public void requestTextLayout() {
        selectLayout(mActiveTextLayoutId);
    }

    public void requestNumericLayout() {
        selectLayout(LAYOUT_NUMERIC);
    }

    public void requestGreekMathLayout() {
        selectLayout(LAYOUT_GREEK_MATH);
    }

    /**
     * The next text layout in the user's ring. Upstream's {@code switch_forward} key means this,
     * and so does the {@code keyboard.cycle_layout} action.
     */
    public void requestForwardLayout() {
        cycleTextLayout(1);
    }

    public void requestBackwardLayout() {
        cycleTextLayout(-1);
    }

    /** The ring in cycle order, for the palette's per-layout rows and the Settings picker. */
    @NonNull
    public List<String> getLayoutRing() {
        return mLayoutRing;
    }

    /** The text layout the ring is on, even while a modal pad is the one on screen. */
    @NonNull
    public String getActiveTextLayoutId() {
        return mActiveTextLayoutId;
    }

    /**
     * Steps the ring and swaps the keyboard under the user's thumbs, announcing where it landed.
     *
     * <p>A ring of one is the unconfigured default, and a key bound to cycling would otherwise
     * look broken on it, so that case says where to add layouts instead of doing nothing.
     *
     * @return whether the layout actually changed
     */
    public boolean cycleTextLayout(int delta) {
        if (!mEnabled || mDestroyed)
            return false;
        if (mLayoutRing.size() < 2) {
            AppNotice.show(requireContainer().getContext(), R.drawable.ic_rl_keyboard,
                requireContainer().getContext().getString(R.string.keyboard_layout_ring_single),
                false);
            return false;
        }
        String next = LauncherKeyboardLayouts.cycle(mLayoutRing, mActiveTextLayoutId, delta);
        boolean moved = !next.equals(mActiveTextLayoutId);
        selectTextLayout(next, true);
        return moved;
    }

    /**
     * Moves the ring onto {@code layoutId} and renders it. Any catalogued layout is accepted,
     * not just a ring member: a binding or a palette row may name a layout the ring does not
     * carry, and refusing it would be a dead key with no way to see why.
     *
     * @return false when nothing in the catalogue answers to that id, so a caller can say so
     */
    public boolean selectTextLayout(@NonNull String layoutId, boolean announce) {
        if (!mEnabled || mDestroyed)
            return false;
        if (!LAYOUT_MAIN.equals(layoutId) && LauncherKeyboardLayouts.find(
                requireContainer().getResources(), layoutId) == null)
            return false;
        boolean moved = !layoutId.equals(mActiveTextLayoutId)
            || !layoutId.equals(mSelectedLayoutId);
        mActiveTextLayoutId = layoutId;
        mPreferences.setInAppKeyboardActiveLayout(layoutId);
        selectLayout(layoutId);
        if (announce && moved) {
            AppNotice.show(requireContainer().getContext(), R.drawable.ic_rl_keyboard,
                LauncherKeyboardLayouts.labelFor(
                    requireContainer().getResources(), layoutId), false);
        }
        return true;
    }

    /**
     * Routes resolved key values to an in-activity overlay before the terminal sees them.
     * Held here rather than on the handler because the renderer — and with it the handler —
     * is rebuilt whenever the layout or theme changes.
     */
    public void setKeyValueInterceptor(
        @Nullable TerminalKeyEventHandler.KeyValueInterceptor interceptor) {
        mKeyValueInterceptor = interceptor;
        if (mKeyEventHandler != null)
            mKeyEventHandler.setKeyValueInterceptor(interceptor);
    }

    /**
     * Input reached the terminal from somewhere other than a tap on these keys — a hardware key,
     * a paste from outside the keyboard — so the touch engine reads no take-back across it.
     */
    public void onOtherInput() {
        mTapCorrection.interrupt();
    }

    /**
     * Paste where the keyboard's own paste key pastes.
     *
     * <p>The extra-keys row carries the same key for when the keyboard is down, and it used to
     * write straight into the terminal — so on the Display place it pasted behind the display
     * the user was looking at. Sending the value through the keyboard puts both keys on the one
     * route: whatever is intercepting values takes it, and with nothing intercepting it is the
     * terminal paste it always was.
     *
     * @return false when there is no keyboard to route through and the caller should paste itself
     */
    public boolean pasteThroughKeyboard() {
        onOtherInput();
        KeyValue paste = KeyValue.getKeyByName("paste");
        if (paste == null)
            return false;
        TerminalKeyEventHandler handler = mKeyEventHandler;
        if (handler != null) {
            handler.dispatchKeyValue(paste);
            return true;
        }
        // The keyboard has never been shown, so there is no handler — but an overlay or the
        // Display place may still have claimed the slot, and the paste is theirs.
        TerminalKeyEventHandler.KeyValueInterceptor interceptor = mKeyValueInterceptor;
        return interceptor != null && interceptor.interceptKeyValue(paste, false, false, false);
    }

    /**
     * Offer a value to whatever has claimed typing — the Display place, an overlay — without
     * touching the terminal. False means nothing claimed it and the caller types it itself.
     */
    public boolean offerToInterceptor(@NonNull KeyValue value, boolean ctrl, boolean alt,
                                      boolean shift) {
        TerminalKeyEventHandler handler = mKeyEventHandler;
        if (handler != null)
            return handler.offerToInterceptor(value, ctrl, alt, shift);
        TerminalKeyEventHandler.KeyValueInterceptor interceptor = mKeyValueInterceptor;
        return interceptor != null && interceptor.interceptKeyValue(value, ctrl, alt, shift);
    }

    /**
     * Whether something other than the terminal — the Display place, an overlay — has claimed
     * typing. Voice input cleans transcripts for a shell only when nothing has.
     */
    public boolean hasKeyValueInterceptor() {
        return mKeyValueInterceptor != null;
    }

    /**
     * Act on a value as though a key of the keyboard had produced it, under Ctrl when asked: the
     * interceptor gets first refusal, then the terminal. Spoken "enter" and "control c" land where
     * the keyboard's own keys would. False when the keyboard has never been shown, so there is no
     * handler to route through.
     */
    public boolean dispatchKeyValue(@NonNull KeyValue value, boolean ctrl) {
        TerminalKeyEventHandler handler = mKeyEventHandler;
        if (handler == null)
            return false;
        handler.dispatchKeyValue(value, ctrl);
        return true;
    }

    /** Draws the voice key as pressed while voice input is listening. */
    public void setVoiceTypingActive(boolean active) {
        Keyboard2View view = mKeyboardView;
        if (view != null)
            view.setVoiceTypingActive(active);
    }

    /** On-screen bounds of the rendered space bar, or false when there is none to seed from. */
    public boolean getSpaceBarRectOnScreen(@NonNull Rect out) {
        return getKeyRectOnScreen("space", out);
    }

    /**
     * On-screen bounds of one key of the rendered layout, named the way a layout file names it
     * ("ctrl", "alt", "shift", "enter", "c"). False while the keyboard is down, and false for a
     * layout that does not carry that key at all — a tour card glowing the key it is naming has
     * to be able to tell the difference between "there" and "not there", and both are normal.
     */
    public boolean getKeyRectOnScreen(@NonNull String keyName, @NonNull Rect out) {
        return mKeyboardView != null && isVisible()
            && mKeyboardView.getKeyRectOnScreen(keyName, out);
    }

    /**
     * On-screen bounds of the glyph one of a key's corner values is drawn as, named the way a
     * layout file names it ("config"). False while the keyboard is down and for a layout that puts
     * that value on no corner at all, which help reads as "nothing to point at here".
     */
    public boolean getKeyCornerRectOnScreen(@NonNull String valueName, @NonNull Rect out) {
        return mKeyboardView != null && isVisible()
            && mKeyboardView.getKeyCornerRectOnScreen(valueName, out);
    }

    /**
     * The whole keyboard container's bounds on screen, for overlays that must let touches through
     * to the keys they type with; false while the keyboard is hidden.
     */
    public boolean getKeyboardRectOnScreen(@NonNull Rect out) {
        if (!isVisible())
            return false;
        View container = mHost.getKeyboardContainer();
        if (container == null || container.getWidth() <= 0 || !container.isShown())
            return false;
        int[] location = new int[2];
        container.getLocationOnScreen(location);
        out.set(location[0], location[1],
            location[0] + container.getWidth(), location[1] + container.getHeight());
        return true;
    }

    /** Forwards the default-dock launch wave into the embedded key renderer. */
    public void animateLaunchWave(int color, float originXOnScreen, float originYOnScreen) {
        if (mKeyboardView == null || !isVisible()) return;
        mKeyboardView.getLocationOnScreen(mLaunchWaveLocation);
        mKeyboardView.animateLaunchWave(color, originXOnScreen - mLaunchWaveLocation[0],
            originYOnScreen - mLaunchWaveLocation[1]);
    }

    /** Fades a launch modulation before keyboard or dock geometry is replaced. */
    public void fadeOutLaunchWave() {
        if (mKeyboardView != null)
            mKeyboardView.fadeOutLaunchWave();
    }

    private static void hideSystemImeViaInsets(Activity activity) {
        if (activity.getWindow() == null) return;
        androidx.core.view.WindowCompat.getInsetsController(activity.getWindow(),
                activity.getWindow().getDecorView())
            .hide(androidx.core.view.WindowInsetsCompat.Type.ime());
    }

    /**
     * Whether the place on screen owns the system IME. The home place does: its widgets carry
     * their own text fields, and a tap in one has to reach a keyboard. While it is on screen and
     * this keyboard is down, the suppression is lifted so the IME can open over the place — the
     * window is never given room for it, so the widget field keeps its cell. Showing this
     * keyboard, from the extra keys or anywhere else, takes the IME straight back.
     */
    public void setPlaceOwnsSystemIme(boolean owns) {
        setPlaceOwnsSystemIme(owns, false);
    }

    /**
     * The same, for a place that keeps the IME even while this keyboard is on screen. The Display
     * place does when it is typed into with the phone's own keyboard: mouse mode's touchpad
     * stands in this keyboard's frame, so the keyboard is up for the pad's sake and not because
     * anything is being typed on it.
     */
    public void setPlaceOwnsSystemIme(boolean owns, boolean keptWhileVisible) {
        mPlaceOwnsSystemIme = owns;
        mPlaceKeepsSystemImeWhileVisible = keptWhileVisible;
        syncPlaceSystemIme();
    }

    /**
     * Hands the IME to the place or takes it back, from the place on screen and this keyboard's own
     * visibility. Cheap to call on every pass: it acts only when the answer changes.
     */
    private void syncPlaceSystemIme() {
        boolean holds = placeHoldsSystemIme(mPlaceHoldsSystemIme, mShownForTravel,
            mPlaceOwnsSystemIme, mExternalTextInputActive, mPlaceKeepsSystemImeWhileVisible,
            mVisible);
        if (mPlaceHoldsSystemIme == holds) return;
        mPlaceHoldsSystemIme = holds;
        if (holds) releaseSystemImeToPlace();
        else suppressSystemIme();
    }

    /**
     * Whether the place holds the system IME, from what it {@code held}: the place that owns it
     * holds it while this keyboard is down, or up for something else. A keyboard the travel brought
     * up ({@code shownForTravel}) changes nothing until the wall has landed
     * ({@link #landTravelShow}): the hand-over sets the window's IME flags, which relayouts the
     * whole window, and neither the slide's frames nor the landed frame can afford it.
     */
    static boolean placeHoldsSystemIme(boolean held, boolean shownForTravel, boolean owns,
                                       boolean externalInput, boolean keptWhileVisible,
                                       boolean visible) {
        if (shownForTravel) return held;
        return owns && !externalInput && (keptWhileVisible || !visible);
    }

    /**
     * The wall has landed with the keyboard a travel brought up: who holds the IME is settled now,
     * after the landed frame (TermuxActivity#settlePlaceChrome).
     */
    public void landTravelShow() {
        if (!mShownForTravel) return;
        mShownForTravel = false;
        syncPlaceSystemIme();
    }

    private volatile boolean mTextFieldHoldsFocus;

    /**
     * Whether a text field on screen is being typed into with this keyboard. While it is, the
     * suppression of the system IME leaves focus where it is instead of handing it to the terminal.
     */
    public void setTextFieldHoldsFocus(boolean holds) {
        mTextFieldHoldsFocus = holds;
    }

    /** Applies strict activity-wide system-IME suppression while embedded mode is enabled. */
    public void suppressSystemIme() {
        if (!mEnabled || mDestroyed || mHost == null || mExternalTextInputActive)
            return;
        // The place on screen has the IME while this keyboard is down; it is taken back the
        // moment the keyboard is shown.
        if (mPlaceHoldsSystemIme)
            return;
        mHost.runOnMain(() -> {
            if (!mEnabled || mDestroyed || mHost == null || mExternalTextInputActive)
                return;
            TerminalView terminalView = mHost.getTerminalView();
            Activity activity = findActivity(requireContainer().getContext());
            if (terminalView == null || activity == null)
                return;

            // Changing the window's IME flags or soft-input mode relayouts the whole window, so
            // this shows up in a trace as its own section when it lands in a frame.
            Trace.beginSection("Keyboard.suppressSystemIme");
            try {
                // Hide through the insets API first: it works at the window level, so it still
                // lands when no view is served — the IMM hide alone fails there, and setting
                // ALT_FOCUSABLE_IM before a successful hide strands the IME on screen for good.
                Trace.beginSection("Keyboard.suppress.hide");
                hideSystemImeViaInsets(activity);
                KeyboardUtils.hideSoftKeyboard(activity, terminalView);
                Trace.endSection();
                // Each written only when it differs: a window already suppressed (every show on a
                // place that never held the IME, every return to the launcher) is not relayouted.
                Trace.beginSection("Keyboard.suppress.window");
                SystemImeWindowMode.applyAltFocusable(activity.getWindow(), true);
                SystemImeWindowMode.applyMode(activity.getWindow(), SystemImeWindowMode.suppressed(
                    activity.getWindow().getAttributes().softInputMode));
                Trace.endSection();
                if (mSystemImeFocusListener == null) {
                    mSystemImeFocusListener = (view, hasFocus) -> {
                        if (hasFocus) {
                            hideSystemImeViaInsets(activity);
                            KeyboardUtils.hideSoftKeyboard(activity, terminalView);
                            SystemImeWindowMode.applyAltFocusable(activity.getWindow(), true);
                        }
                    };
                    terminalView.setOnFocusChangeListener(mSystemImeFocusListener);
                }
                // A text field of the place that is typed into with this keyboard (the Assistant's)
                // keeps the focus it has: taking it back would end the typing it was shown for.
                Trace.beginSection("Keyboard.suppress.focus");
                if (!mTextFieldHoldsFocus) terminalView.requestFocus();
                Trace.endSection();
            } finally {
                Trace.endSection();
            }
        });
    }

    /**
     * Hands the system IME to the place on screen: the disable flags come off so a field in it can
     * open the IME, and the window still refuses to be resized for it, so nothing in the place
     * moves. Unlike {@link #beginExternalTextInput()} this is not a mode — the keyboard has not
     * yielded to one known field, it is simply down on a place that has its own.
     */
    private void releaseSystemImeToPlace() {
        if (!mEnabled || mDestroyed || mHost == null || mExternalTextInputActive)
            return;
        mHost.runOnMain(() -> {
            if (!mEnabled || mDestroyed || mHost == null || !mPlaceHoldsSystemIme)
                return;
            Activity activity = findActivity(requireContainer().getContext());
            if (activity == null) return;
            Trace.beginSection("Keyboard.releaseSystemIme");
            try {
                TerminalView terminalView = mHost.getTerminalView();
                if (terminalView != null && mSystemImeFocusListener != null)
                    terminalView.setOnFocusChangeListener(null);
                mSystemImeFocusListener = null;
                SystemImeWindowMode.applyAltFocusable(activity.getWindow(), false);
                SystemImeWindowMode.applyMode(activity.getWindow(),
                    SystemImeWindowMode.releasedToPlace(
                        activity.getWindow().getAttributes().softInputMode));
            } finally {
                Trace.endSection();
            }
        });
    }

    /** Temporarily yields to a real text field such as a notification RemoteInput reply. */
    public void beginExternalTextInput() {
        beginExternalTextInput(false);
    }

    /**
     * Yields to a real text field.
     *
     * @param keepKeyboardInPlace leave the embedded keyboard's container where it is instead of
     *                            hiding it and relayouting the accessory stack — for a field under a
     *                            surface that already covers the keyboard and holds the stack's
     *                            geometry frozen, such as the open app drawer
     */
    public void beginExternalTextInput(boolean keepKeyboardInPlace) {
        if (!mEnabled || mDestroyed || mHost == null || mExternalTextInputActive)
            return;
        mExternalTextInputActive = true;
        if (MotionLog.enabled) {
            KeyboardLog.log("field-begin", "by=" + MotionLog.callers(3) + " keepInPlace=" + keepKeyboardInPlace
                + " shown=" + mVisible);
        }
        mHost.onExternalTextInputStarted();
        resetInputPipeline();
        if (!keepKeyboardInPlace) {
            setContainerVisible(false);
            mHost.requestAccessoryGeometrySync();
        }
        mHost.runOnMain(() -> {
            if (!mEnabled || mDestroyed || mHost == null || !mExternalTextInputActive)
                return;
            TerminalView terminalView = mHost.getTerminalView();
            if (terminalView != null && mSystemImeFocusListener != null)
                terminalView.setOnFocusChangeListener(null);
            mSystemImeFocusListener = null;
            Activity activity = findActivity(requireContainer().getContext());
            if (activity == null) return;
            SystemImeWindowMode.applyAltFocusable(activity.getWindow(), false);
            SystemImeWindowMode.applyMode(activity.getWindow(), SystemImeWindowMode.externalInput(
                activity.getWindow().getAttributes().softInputMode));
        });
    }

    /** Returns whether an explicit launcher-owned text field currently owns the system IME. */
    public boolean isExternalTextInputActive() {
        return mExternalTextInputActive;
    }

    /** Restore the embedded keyboard and its terminal-wide IME suppression after external input. */
    public void endExternalTextInput() {
        if (!mEnabled || mDestroyed || mHost == null || !mExternalTextInputActive)
            return;
        mExternalTextInputActive = false;
        if (MotionLog.enabled) {
            KeyboardLog.log("field-end", "by=" + MotionLog.callers(3) + " shown=" + mVisible);
        }
        mHost.onExternalTextInputEnded();
        if (mVisible)
            showInternal();
        suppressSystemIme();
    }

    private void disable() {
        // Disable is a transition, so this restoration path can run only once per preference flip.
        hide(HideReason.PREFERENCE_DISABLED);
        mEnabled = false;
        mVisible = false;
        mHeightAdjusting = false;
        mHost.setKeyboardHeightAdjustmentVisible(false);
        resetInputPipeline();

        mHost.detachKeyboardView();
        destroyKeyPopup();
        mKeyboardView = null;
        mKeyEventHandler = null;
        // Off, the container is put away as it always was (the hide above ran while it was on).
        setContainerVisible(false);

        TerminalView terminalView = mHost.getTerminalView();
        if (terminalView != null)
            terminalView.setOnFocusChangeListener(null);
        mSystemImeFocusListener = null;
        Activity activity = findActivity(requireContainer().getContext());
        if (activity != null)
            KeyboardUtils.clearDisableSoftKeyboardFlags(activity);
        mHost.restoreLegacySoftKeyboardState();
    }

    private void showInternal() {
        if (mExternalTextInputActive) {
            setContainerVisible(false);
            return;
        }
        Trace.beginSection("Keyboard.showInternal");
        try {
            traced("Keyboard.ensureView", this::ensureKeyboardView);
            // Hiding keeps the renderer alive, so a theme or wallpaper change that arrived while
            // the keyboard was off screen is applied on the way back on.
            traced("Keyboard.refreshPalette", this::refreshMaterialPaletteIfSignatureMoved);
            traced("Keyboard.setContainerVisible", () -> setContainerVisible(true));
            traced("Keyboard.watch", () -> {
                watchClipboard();
                watchScreenshots();
            });
            traced("Keyboard.geometrySync", mHost::requestAccessoryGeometrySync);
            traced("Keyboard.recheckLayout", this::recheckLayout);
        } finally {
            Trace.endSection();
        }
    }

    /** Runs {@code step} inside a trace section, so a trace shows which part of a show is slow. */
    private static void traced(@NonNull String section, @NonNull Runnable step) {
        Trace.beginSection(section);
        try {
            step.run();
        } finally {
            Trace.endSection();
        }
    }

    /**
     * While the keyboard is put away, measures it for the bounds it will be shown at, so the
     * show a swipe starts with lays nothing out from scratch. The keyboard stays GONE: it takes
     * no room, touches, insets or focus, and every other view lays out as without it.
     */
    public void prewarm() {
        if (!mEnabled || mDestroyed || mVisible || mExternalTextInputActive || mHost == null
            || mHost.getKeyboardContainer() == null) {
            return;
        }
        ensureKeyboardView();
        mHost.prewarmKeyboardMeasure();
    }

    private void ensureKeyboardView() {
        if (mKeyboardView != null)
            return;
        Objects.requireNonNull(mHost.getTerminalView(), "terminalView");
        // Supplier so the handler always targets the currently focused pane.
        mKeyEventHandler = new TerminalKeyEventHandler(mHost::getTerminalView,
            () -> mAttachedSession != null ? mAttachedSession : mHost.getCurrentSession(),
            mHost, new Handler(Looper.getMainLooper()));
        mKeyEventHandler.setKeyValueInterceptor(mKeyValueInterceptor);
        Config.Builder configBuilder = new Config.Builder(
            requireContainer().getResources(), mKeyEventHandler);
        configBuilder.hapticEnabled = mPreferences.isInAppKeyboardHapticsEnabled()
            && mPreferences.isAppHapticsEnabled();
        configBuilder.keySoundEnabled = mPreferences.isInAppKeyboardKeySoundEnabled();
        configBuilder.labelFont = loadCustomLabelFont();
        // Nerd Font icons (the space bar's swipe glyphs, tool keys) stay in the bundled symbols
        // font whatever face the user picked for labels; a picked font rarely has them.
        configBuilder.symbolFont = bundledSymbolsLabelFont();
        configBuilder.symbolIcons = new KeyboardSymbolIcons(requireContainer().getContext());
        mAppliedConfigSignature = configPreferenceSignature();
        mKeyboardView = new Keyboard2View(requireContainer().getContext(),
            configBuilder.build(), recordedPalette());
        mAppliedPaletteInputs = paletteInputsSignature();
        mAppliedPaletteSignature = InAppKeyboardPaletteFactory.signature(
            requireContainer().getContext());
        mKeyboardView.setHeightScale(effectiveHeightScale());
        mKeyboardView.setKeyMarginScale(mKeyMarginScale);
        mKeyboardView.setKeyCornerRadiusOverride(radiusDpToPx(mKeyCornerRadiusDp));
        mKeyboardView.setKeyOpacity(mKeyOpacity < 0 ? -1f : mKeyOpacity / 100f);
        mTapCorrection.setLayoutId(tapLayoutKey(mSelectedLayoutId));
        mKeyboardView.setTapResolver(mTapCorrection);
        mKeyboardView.setPasteShowsPicture(mPasteOffer.showsPicture());
        applyKeyboardToView(getSelectedLayoutData());
        applyCustomColorScheme();
        mHost.attachKeyboardView(mKeyboardView);
        ensureKeyPopup();
    }

    /**
     * The pressed-key popup floats in the window's content view rather than in the keyboard's own
     * container, so it is never clipped by it and its veil reaches the terminal output above.
     */
    private void ensureKeyPopup() {
        if (mKeyPopup != null || mKeyboardView == null)
            return;
        android.view.ViewGroup host = KeyPopupController.findPopupHost(requireContainer());
        if (host == null)
            return;
        mKeyPopup = new KeyPopupController(host, mKeyboardView);
        mKeyPopup.setEnabled(mPreferences.isInAppKeyboardKeyPopupEnabled());
    }

    private void destroyKeyPopup() {
        if (mKeyPopup == null)
            return;
        mKeyPopup.destroy();
        mKeyPopup = null;
    }

    /**
     * Extra keys are merged into layouts by {@code LayoutModifier.modify}, so every cached
     * layout is stale once the selection changes: rebuild the options, drop the caches, point
     * the loader at the new options, and re-render the current layout.
     */
    /** The layout choice as stored now, to tell when it moved. */
    private static String trmxLayoutStamp(android.content.Context context) {
        return TrmxKeyboardLayout.choice(context) + "/" + TrmxKeyboardLayout.base(context);
    }

    private void onExtraKeysChanged() {
        mTextLayoutCache.clear();
        mLayoutOptions = buildLayoutOptions(mExtraKeysStoredValue, mKeyEditsStoredValue);
        mMainKeyboardData = null;
        mNumericKeyboardData = null;
        mGreekMathKeyboardData = null;
        if (mLayoutLoader != null)
            mLayoutLoader.setLayoutOptions(mLayoutOptions);
        for (TermuxInAppKeyboardLayoutLoader loader : mFileLayoutLoaders.values())
            loader.setLayoutOptions(mLayoutOptions);
        if (mKeyboardView != null) {
            resetInputPipeline();
            applyKeyboardToView(getSelectedLayoutData());
        }
    }

    /**
     * The glass faces the keys stand on, one per row top to bottom, as the launcher measured them
     * ({@link #setGlassFaces}); empty until it has, and the palette checks its legends against the
     * theme's base.
     */
    @NonNull private int[] mGlassFaces = new int[0];
    /** The legend tone the launcher chose ({@link #setGlassFaces(int[], int)}); any until told. */
    private int mGlassTone = InAppKeyboardPaletteFactory.TONE_ANY;

    /**
     * The faces under the keys moved (an opacity, Shade, Tint, hue or Glass change, a new
     * wallpaper, the veil): the legends are re-chosen so they read on every row's face, and the
     * live keyboard is repainted only when that changed a colour it draws. Called from the
     * launcher's dress pass, never per frame of drawing; faces that did not move cost one
     * comparison.
     */
    public void setGlassFaces(@NonNull int[] faces) {
        setGlassFaces(faces, InAppKeyboardPaletteFactory.TONE_ANY);
    }

    /**
     * {@link #setGlassFaces(int[])} with the legend tone the launcher chose on the bare face
     * ({@code ChromeInk#bandTone}): the letters and function legends are held to it.
     */
    public void setGlassFaces(@NonNull int[] faces, int tone) {
        if (java.util.Arrays.equals(faces, mGlassFaces) && tone == mGlassTone)
            return;
        mGlassFaces = faces.clone();
        mGlassTone = tone;
        if (mDestroyed || mKeyboardView == null)
            return;
        juloo.keyboard2.Theme.Palette next = createPalette();
        if (mAppliedPalette != null && sameInks(mAppliedPalette, next))
            return;
        mKeyboardView.setPalette(next);
        mAppliedPalette = next;
        applyCustomColorScheme();
        if (mKeyPopup != null) mKeyPopup.refresh(mScreenColours);
    }

    /** The palettes a crossing blends between ({@link #beginGlassBlend}); null while none runs. */
    @Nullable private juloo.keyboard2.Theme.Palette mBlendFrom;
    @Nullable private juloo.keyboard2.Theme.Palette mBlendTo;

    /**
     * A look-only crossing begins: the legends drift from the palette the page being left wears to
     * the one the arriving page will ({@link #setGlassBlend}), each built from the faces and tone
     * rest kept for that page, so nothing is measured. Both palettes come from the memo of glass
     * palettes, built at most once each.
     */
    public void beginGlassBlend(@NonNull int[] fromFaces, int fromTone, @NonNull int[] toFaces,
                                int toTone) {
        if (mDestroyed || mKeyboardView == null) return;
        mBlendFrom = createPalette(fromFaces, fromTone);
        mBlendTo = createPalette(toFaces, toTone);
    }

    /**
     * The legends {@code share} of the way from the leaving page's inks to the arriving page's.
     * Called at the crossing's look steps, never per frame; the keys repaint and nothing is laid
     * out, and a step that moves no colour paints nothing.
     */
    public void setGlassBlend(float share) {
        juloo.keyboard2.Theme.Palette from = mBlendFrom;
        juloo.keyboard2.Theme.Palette to = mBlendTo;
        if (from == null || to == null || mDestroyed || mKeyboardView == null) return;
        juloo.keyboard2.Theme.Palette next = juloo.keyboard2.Theme.Palette.blend(from, to, share);
        if (mAppliedPalette != null && sameInks(mAppliedPalette, next)) return;
        mKeyboardView.setPaletteColors(next);
        mAppliedPalette = next;
    }

    /** The blend is over; the landing's apply chooses the legends for the page it lands on. */
    public void endGlassBlend() {
        mBlendFrom = null;
        mBlendTo = null;
    }

    /** The colours of the Linux window the keyboard types into ({@link KeyboardColours}); null for its own. */
    @Nullable private ScreenColours mScreenColours;

    /**
     * The keys take {@code colours}, read from the window they type into, or their own again (null).
     * They show with {@link #applyScreenColours}; with {@code fades} the caller steps them there
     * first ({@link #setGlassBlend}).
     */
    public void setScreenColours(@Nullable ScreenColours colours, boolean fades) {
        if (colours == mScreenColours) return;
        mScreenColours = colours;
        if (mDestroyed || mKeyboardView == null) return;
        mBlendFrom = fades ? mAppliedPalette : null;
        mBlendTo = fades ? createPalette() : null;
    }

    /** The keys stand in the colours {@link #setScreenColours} gave them last. */
    public void applyScreenColours() {
        endGlassBlend();
        if (mDestroyed || mKeyboardView == null) return;
        mKeyboardView.setPaletteColors(recordedPalette());
        if (mKeyPopup != null) mKeyPopup.refresh(mScreenColours);
    }

    /**
     * Whether the user coloured the keyboard themselves (an imported palette, a background or
     * keys of their own): then no window's colours take their place.
     */
    public boolean hasOwnColours() {
        if (mPreferences == null || mHost.getKeyboardContainer() == null) return false;
        InAppKeyboardColorScheme scheme = parsedColorScheme(requireContainer().getContext(),
            mPreferences.getInAppKeyboardColorScheme());
        return scheme.shouldApplyImportedPalette(mPreferences.getInAppKeyboardTheme())
            || scheme.resolvedKeyboardBackground() != null || !scheme.resolvedOverrides().isEmpty();
    }

    /** The last palette handed to the view, for {@link #setGlassFace} to compare against. */
    @Nullable private juloo.keyboard2.Theme.Palette mAppliedPalette;

    /** Whether two palettes draw the same legends and caps, all that a face can move. */
    static boolean sameInks(@NonNull juloo.keyboard2.Theme.Palette a,
                            @NonNull juloo.keyboard2.Theme.Palette b) {
        return a.labelColor == b.labelColor && a.subLabelColor == b.subLabelColor
            && a.functionLabelColor == b.functionLabelColor
            // A function chip whose fill was raised for its legend (see
            // InAppKeyboardPaletteFactory#createGlass) is a move too.
            && a.functionKeyBackground == b.functionKeyBackground
            && a.actionLabelColor == b.actionLabelColor
            && a.actionSubLabelColor == b.actionSubLabelColor
            && a.activatedLabelColor == b.activatedLabelColor
            && a.pressedLabelColor == b.pressedLabelColor
            && a.lockedModifierColor == b.lockedModifierColor
            && a.borderColor == b.borderColor
            && a.keyGradientTopOverlay == b.keyGradientTopOverlay
            && a.keyGradientBottomOverlay == b.keyGradientBottomOverlay;
    }

    /** {@link #createPalette()} for the view, remembered as the one it draws. */
    @NonNull
    private juloo.keyboard2.Theme.Palette recordedPalette() {
        mAppliedPalette = createPalette();
        return mAppliedPalette;
    }

    /** Glass palettes already built, by everything they were built from. */
    private final InAppKeyboardPaletteFactory.GlassMemo mGlassMemo =
        new InAppKeyboardPaletteFactory.GlassMemo(4);

    /** Names the accent the glass tint mixes in, in place of the stored one; given the stored one. */
    public interface TintHue {
        @NonNull
        String hue(@NonNull String stored);
    }

    @Nullable private TintHue mTintHue;

    /** Has the keyboard's glass take its tint accent from {@code hue} (Trmx's Tint colour); null keeps the stored one. */
    public void setTintHue(@Nullable TintHue hue) {
        mTintHue = hue;
    }

    /** Names the keys' corner radius in place of the stored one, in dp; given the stored one. */
    public interface KeyCorners {
        float radiusDp(float stored);

        /** Keeps {@code radiusDp}, set by hand on the keyboard, as the keys' own radius. */
        void keep(float radiusDp);
    }

    @Nullable private KeyCorners mKeyCorners;

    /** Has the keys' corners follow the look's (null: the stored radius). */
    public void setKeyCorners(@Nullable KeyCorners corners) {
        mKeyCorners = corners;
    }

    /** The keys' corner radius as stored, through {@link #setKeyCorners}. */
    private float storedKeyCornerRadiusDp() {
        float stored = mPreferences.getInAppKeyboardKeyCornerRadiusDp();
        KeyCorners corners = mKeyCorners;
        return corners == null ? stored : corners.radiusDp(stored);
    }

    /** The radius {@link #setKeyCorners} answers moved: the keys are drawn at it. */
    public void onKeyCornersChanged() {
        if (!mEnabled || mDestroyed || mHeightAdjusting)
            return;
        applyKeyCornerRadiusDp(storedKeyCornerRadiusDp());
    }

    /** The tint accent {@link #setTintHue} answers moved: the palette is rebuilt in its colour. */
    public void onTintHueChanged() {
        if (!mEnabled || mDestroyed)
            return;
        refreshPalette();
    }

    @NonNull
    private com.termux.app.chrome.GlassLook glassLook() {
        TintHue override = mTintHue;
        if (override == null || mPreferences == null) return com.termux.app.chrome.GlassLook.of(mPreferences);
        return com.termux.app.chrome.GlassLook.of(mPreferences.getSurfaceGlassTint(),
            mPreferences.getSurfaceGlassRim(), override.hue(mPreferences.getSurfaceGlassTintHue()));
    }

    private juloo.keyboard2.Theme.Palette createPalette() {
        return createPalette(mGlassFaces, mGlassTone);
    }

    private juloo.keyboard2.Theme.Palette createPalette(@NonNull int[] glassFaces, int glassTone) {
        Context context = requireContainer().getContext();
        String theme = mPreferences.getInAppKeyboardTheme();
        // Every chrome apply with the keyboard up asks for the palette (the legend inks, the
        // faces, the glass base), and building it cost several ms an apply: it is built once per
        // distinct set of inputs. "Keyboard.palette.glass.build" in a trace is a miss.
        android.os.Trace.beginSection("Keyboard.palette.glass");
        juloo.keyboard2.Theme.Palette palette;
        ScreenColours screen = mScreenColours;
        try {
            InAppKeyboardPaletteFactory.GlassInputs inputs = screen != null
                ? screen.inputs(mKeyOpacity, context.getResources().getDisplayMetrics().density)
                : InAppKeyboardPaletteFactory.glassInputs(context, theme,
                    glassLook(), glassFaces, mKeyOpacity,
                    glassTone);
            palette = mGlassMemo.get(inputs);
            if (palette == null) {
                android.os.Trace.beginSection("Keyboard.palette.glass.build");
                try {
                    palette = InAppKeyboardPaletteFactory.createGlass(inputs);
                } finally {
                    android.os.Trace.endSection();
                }
                mGlassMemo.put(inputs, palette);
            }
        } finally {
            android.os.Trace.endSection();
        }
        android.os.Trace.beginSection("Keyboard.palette.scheme");
        InAppKeyboardColorScheme scheme = parsedColorScheme(context,
            mPreferences.getInAppKeyboardColorScheme());
        android.os.Trace.endSection();
        if (scheme.shouldApplyImportedPalette(theme))
            palette = scheme.applyToPalette(palette);
        return palette;
    }

    /**
     * The glass the keyboard draws on, from the palette it builds ({@link #createPalette()}): the
     * theme's glass under the Look, with the colour scheme's bed over it. What a sheet
     * over the keyboard takes for its own glass, so the two always match.
     */
    @androidx.annotation.ColorInt
    public int glassBaseColor(@NonNull Context fallback) {
        // Not laid into the window yet: the dock's glass, which the keyboard's starts from.
        if (mHost.getKeyboardContainer() == null)
            return InAppKeyboardPaletteFactory.resolveDockGlassBaseColor(fallback);
        if (mScreenColours != null) return mScreenColours.bed;
        Context context = requireContainer().getContext();
        int base = InAppKeyboardPaletteFactory.resolveGlassBase(context,
            glassLook());
        int bed = createPalette().keyboardBackground;
        return android.graphics.Color.alpha(bed) == 0 ? base
            : androidx.core.graphics.ColorUtils.compositeColors(bed, base);
    }

    /** The colour scheme last parsed, the JSON and the Material defaults it was parsed from. */
    @Nullable private InAppKeyboardColorScheme mParsedScheme;
    @Nullable private String mParsedSchemeJson;
    @Nullable private int[] mParsedSchemeDefaults;

    /**
     * The colour scheme for {@code json}, parsed again only when the JSON or the theme's Material
     * defaults it seeds from moved ({@link InAppKeyboardColorScheme#sameSource}): every chrome
     * apply with the keyboard up asks for the palette, and a parse per apply cost the swipe.
     */
    @NonNull
    private InAppKeyboardColorScheme parsedColorScheme(@NonNull Context context,
                                                      @Nullable String json) {
        int[] defaults = InAppKeyboardPaletteFactory.defaultEditorSwatches(context);
        InAppKeyboardColorScheme held = mParsedScheme;
        if (held != null && InAppKeyboardColorScheme.sameSource(mParsedSchemeJson,
                mParsedSchemeDefaults, json, defaults)) return held;
        InAppKeyboardColorScheme scheme = InAppKeyboardColorScheme.fromJson(defaults, json);
        mParsedScheme = scheme;
        mParsedSchemeJson = json;
        mParsedSchemeDefaults = defaults;
        return scheme;
    }

    /** Immutable-Config inputs; a change forces a renderer rebuild on preference reload. */
    private String configPreferenceSignature() {
        return mPreferences.isInAppKeyboardHapticsEnabled() + "|"
            + mPreferences.isAppHapticsEnabled() + "|"
            + mPreferences.isInAppKeyboardKeySoundEnabled() + "|"
            + mPreferences.getInAppKeyboardFontPath();
    }

    @Nullable
    private android.graphics.Typeface loadCustomLabelFont() {
        String fontPath = mPreferences.getInAppKeyboardFontPath();
        if (fontPath == null || fontPath.isEmpty())
            return bundledSymbolsLabelFont();
        File fontFile = new File(fontPath);
        if (!fontFile.isFile())
            return bundledSymbolsLabelFont();
        try {
            android.graphics.Typeface typeface =
                com.termux.shared.termux.font.FileTypefaces.load(fontFile);
            return android.graphics.Typeface.DEFAULT.equals(typeface)
                ? bundledSymbolsLabelFont() : typeface;
        } catch (RuntimeException e) {
            mHost.debugLog("Failed to load in-app keyboard font " + fontPath + ": " + e);
            return bundledSymbolsLabelFont();
        }
    }

    /**
     * The default label face when no user font is picked: the bundled symbols-only Nerd Font, so
     * icon code points on custom keys render instead of showing tofu. It has no Latin glyphs, so
     * ordinary labels fall through to the very system font a null labelFont would have used.
     */
    @Nullable
    private android.graphics.Typeface bundledSymbolsLabelFont() {
        return com.termux.shared.termux.font.NerdFontSpans.typeface(
            requireContainer().getContext());
    }

    private void refreshPalette() {
        if (mKeyboardView == null)
            return;
        if (!Objects.equals(mAppliedConfigSignature, configPreferenceSignature())) {
            // Config is immutable by design; rebuild the renderer for haptics/sound/font changes.
            resetInputPipeline();
            mHost.detachKeyboardView();
            destroyKeyPopup();
        mKeyboardView = null;
            mKeyEventHandler = null;
            if (mVisible)
                showInternal();
            return;
        }
        resetInputPipeline();
        // A preference reload that changed nothing the palette is built from — every wall page
        // change with a per-place look arrives here — keeps the palette it has. The geometry sync
        // this used to request unconditionally cost ~150 ms on Pong per page change, most of the
        // place-look re-read; the callers that do move the keyboard's geometry request it
        // themselves.
        String paletteInputs = paletteInputsSignature();
        if (paletteInputs.equals(mAppliedPaletteInputs)) {
            if (mHeightAdjusting)
                mHost.setKeyboardHeightAdjustmentVisible(true);
            return;
        }
        mAppliedPaletteInputs = paletteInputs;
        mKeyboardView.setPalette(recordedPalette());
        if (mKeyPopup != null) mKeyPopup.refresh(mScreenColours);
        mAppliedPaletteSignature = InAppKeyboardPaletteFactory.signature(
            requireContainer().getContext());
        applyCustomColorScheme();
        if (mHeightAdjusting)
            mHost.setKeyboardHeightAdjustmentVisible(true);
        mHost.requestAccessoryGeometrySync();
    }

    /** Everything {@link #createPalette()} reads, plus the Material roles behind its dynamic slots. */
    @NonNull
    private String paletteInputsSignature() {
        return mPreferences.getInAppKeyboardTheme() + "|" + mPreferences.getInAppKeyboardColorScheme()
            + "|" + mPreferences.getSurfaceGlassTint() + "|" + glassLook().hue
            + "|" + InAppKeyboardPaletteFactory.signature(requireContainer().getContext());
    }

    /**
     * Re-resolves the Material-driven half of the keyboard's appearance — the theme palette and
     * the per-key color scheme — and repaints the live keyboard in place, so a wallpaper or
     * system-theme change is visible without hiding and reshowing the keyboard.
     *
     * <p>The stored scheme is reloaded, which re-resolves its dynamic slots against the fresh
     * Material roles while pinned swatches and imported palettes keep their stored colors
     * exactly: only dynamic slots move.
     *
     * <p>The Material source-role signature is compared first, so a wallpaper change that does
     * not move the palette costs one role resolve and nothing else. Must be called on the main
     * thread. No-op while the keyboard is disabled, destroyed, or not currently on screen — a
     * keyboard that is hidden picks the change up in {@link #showInternal()} when it returns.
     *
     * @return true when the palette had moved and the live keyboard was repainted
     */
    public boolean refreshMaterialPalette() {
        if (!mEnabled || mDestroyed || !isVisible())
            return false;
        return refreshMaterialPaletteIfSignatureMoved();
    }

    /** Cheap signature check first, palette rebuild only when the Material roles actually moved. */
    private boolean refreshMaterialPaletteIfSignatureMoved() {
        if (mKeyboardView == null)
            return false;
        int signature = InAppKeyboardPaletteFactory.signature(requireContainer().getContext());
        if (signature == mAppliedPaletteSignature)
            return false;
        mAppliedPaletteSignature = signature;
        mAppliedPaletteInputs = paletteInputsSignature();
        // Both of these reload the stored scheme, so dynamic slots re-resolve against the new
        // Material roles while pinned and imported swatches keep their persisted colors.
        mKeyboardView.setPalette(recordedPalette());
        applyCustomColorScheme();
        if (mKeyPopup != null) mKeyPopup.refresh(mScreenColours);
        return true;
    }

    private void applyCustomColorScheme() {
        if (mKeyboardView == null)
            return;
        Context context = requireContainer().getContext();
        InAppKeyboardColorScheme scheme = InAppKeyboardColorScheme.fromJson(context,
            mPreferences.getInAppKeyboardColorScheme());
        mKeyboardView.setKeyColorOverrides(scheme.resolvedOverrides());
    }

    /**
     * Re-reads the ring from preferences. When the layout in use is no longer in it — the user
     * removed it in Settings — the ring restarts at its first entry, so the keyboard is never
     * left on a layout its own list no longer carries.
     *
     * @param applyToView whether a moved ring should also swap what is on screen; false while
     *        the keyboard is still being built, where the caller renders once at the end
     */
    private void reloadLayoutRing(boolean applyToView) {
        android.content.res.Resources resources = requireContainer().getResources();
        mLayoutRing = LauncherKeyboardLayouts.parseSelection(resources,
            mPreferences.getInAppKeyboardLayouts());
        String stored = mPreferences.getInAppKeyboardActiveLayout();
        String active = InAppKeyboardLayoutSource.activeId(mLayoutRing, stored);
        if (active.equals(mActiveTextLayoutId))
            return;
        mActiveTextLayoutId = active;
        // A modal pad keeps its place; it picks the new ring position up when it returns to text.
        if (applyToView && !LAYOUT_NUMERIC.equals(mSelectedLayoutId)
            && !LAYOUT_GREEK_MATH.equals(mSelectedLayoutId))
            selectLayout(active);
    }

    private void recheckLayout() {
        if (!mEnabled || mDestroyed || mLayoutLoader == null)
            return;
        mLayoutLoader.recheck(data -> {
            if (mDestroyed || !mEnabled)
                return;
            mMainKeyboardData = data;
            if (LAYOUT_MAIN.equals(mSelectedLayoutId)) {
                resetInputPipeline();
                applyKeyboardToView(formed(data));
            }
            requestIntrinsicSizeGeometrySync();
        });
        // Every ring layout, and the one on screen, rechecks its file too: an edit made in
        // Settings or in a terminal lands on the same return as the ring itself.
        for (String id : mLayoutRing)
            recheckLayoutFile(id);
        recheckLayoutFile(mActiveTextLayoutId);
    }

    /**
     * Rechecks {@code layoutId}'s file — a stat, and a background parse only when it changed —
     * creating its loader on first use. The launcher layout and the modal pads have their own.
     */
    private void recheckLayoutFile(String layoutId) {
        if (!mEnabled || mDestroyed || layoutId == null || LAYOUT_MAIN.equals(layoutId)
            || LAYOUT_NUMERIC.equals(layoutId) || LAYOUT_GREEK_MATH.equals(layoutId))
            return;
        TermuxInAppKeyboardLayoutLoader loader = mFileLayoutLoaders.get(layoutId);
        if (loader == null) {
            LauncherKeyboardLayouts.Layout layout = LauncherKeyboardLayouts.find(
                requireContainer().getResources(), layoutId);
            File file = KeyboardLayoutFiles.overrideFile(KeyboardLayoutFiles.defaultHome(),
                layoutId);
            if (layout == null || file == null)
                return;
            // A user layout has no bundled original; a broken one falls back as layout.xml does.
            int fallbackResId = layout.xmlResId != 0 ? layout.xmlResId
                : juloo.keyboard2.R.xml.termux_launcher_qwerty;
            loader = new TermuxInAppKeyboardLayoutLoader(requireContainer().getContext(), file,
                fallbackResId, mLayoutExecutor, mHost::runOnMain, mLayoutOptions,
                mLayoutErrorReporter);
            mFileLayoutLoaders.put(layoutId, loader);
        }
        loader.recheck(data -> {
            if (mDestroyed || !mEnabled)
                return;
            if (LauncherKeyboardLayouts.isUserLayout(layoutId))
                LauncherKeyboardLayouts.rememberUserLabel(layoutId, data.name);
            if (layoutId.equals(mSelectedLayoutId)) {
                resetInputPipeline();
                applyKeyboardToView(formed(data));
                requestIntrinsicSizeGeometrySync();
            }
        });
    }

    private void selectLayout(String layoutId) {
        if (!mEnabled || mDestroyed)
            return;
        String normalizedId = normalizeLayoutId(layoutId);
        // A layout reached for the first time — a palette row or a binding outside the ring —
        // gets its loader now, so an edited file replaces the bundled one a frame later.
        if (!mFileLayoutLoaders.containsKey(normalizedId))
            recheckLayoutFile(normalizedId);
        KeyboardData data = getLayoutData(normalizedId);
        if (data == null)
            return;
        mSelectedLayoutId = normalizedId;
        mTapCorrection.setLayoutId(tapLayoutKey(normalizedId));
        resetInputPipeline();
        applyKeyboardToView(data);
        requestIntrinsicSizeGeometrySync();
    }

    private KeyboardData getSelectedLayoutData() {
        return getLayoutData(mSelectedLayoutId);
    }

    /** A layout as the resolved keyboard type renders it, which is where the parting happens. */
    @Nullable
    private KeyboardData getLayoutData(String layoutId) {
        return formed(getParsedLayoutData(layoutId));
    }

    /**
     * [data] parted into two halves while the type is split, and [data] itself otherwise.
     * Memoised on the layout and gap it was built from: the whole host reads the layout through
     * here, so the view and every index-keyed override describe the same keys.
     */
    @Nullable
    private KeyboardData formed(@Nullable KeyboardData data) {
        if (data == null)
            return null;
        float gapUnits = splitGapUnits(data);
        if (gapUnits <= 0f)
            return data;
        if (mPartedSource != data || Float.compare(mPartedGapUnits, gapUnits) != 0) {
            mPartedSource = data;
            mPartedGapUnits = gapUnits;
            mPartedResult = LayoutModifier.split(data, gapUnits);
        }
        return mPartedResult;
    }

    /**
     * The parting [data] asks for, in key-width units; zero for any type but split. Never
     * narrower than {@link #setMinimumSplitGapPx}'s floor once the view has been measured: the
     * floor is pixels, and the units that buy them depend on how wide the keys are drawn. The
     * floor is the strip between the two key runs, as the view reports it.
     */
    private float splitGapUnits(@Nullable KeyboardData data) {
        if (data == null || mForm != PlaceLayout.KeyboardForm.SPLIT)
            return 0f;
        float units = LayoutModifier.gapUnits(data,
            mPreferences.getInAppKeyboardSplitGapFraction());
        if (mMinSplitGapPx <= 0 || mKeyboardView == null)
            return units;
        return Math.max(units, LayoutModifier.gapUnitsForPx(data,
            mKeyboardView.getKeyContentWidthPx(), mMinSplitGapPx));
    }

    /**
     * Asks the split keyboard to leave a strip at least [px] wide between its key runs, so a
     * host can stand something in the gap; zero gives the user's own parting back.
     * Idempotent, and re-read on every call: the floor is in pixels, so the same floor asks for
     * different units once the view has been measured. Returns whether the halves moved, which
     * is a relayout the caller can wait for.
     */
    public boolean setMinimumSplitGapPx(int px) {
        mMinSplitGapPx = Math.max(0, px);
        if (mDestroyed || mKeyboardView == null || mForm != PlaceLayout.KeyboardForm.SPLIT)
            return false;
        float applied = mKeyboardView.getSplitGapUnits();
        float wanted = appliedSplitGapUnits();
        // A parting that moved by less than this is not worth re-parting the whole layout for,
        // and stops a measure that feeds back into the ask from oscillating.
        if (Math.abs(applied - wanted) < MIN_SPLIT_GAP_STEP_UNITS)
            return false;
        applyKeyboardForm();
        return true;
    }

    /** The parting for the layout on screen, read fresh: the gap is stored per orientation. */
    private float appliedSplitGapUnits() {
        return splitGapUnits(getParsedLayoutData(mSelectedLayoutId));
    }

    /**
     * Hands the view a layout together with the parting it was built with. The two travel
     * together: the view sizes its keys from the layout, and the gap tells it where the strip
     * between the key runs is.
     */
    private void applyKeyboardToView(@Nullable KeyboardData data) {
        if (mKeyboardView == null)
            return;
        mKeyboardView.setSplitGapUnits(appliedSplitGapUnits());
        if (data != null)
            mKeyboardView.setKeyboard(data);
    }

    /** Re-parts, or un-parts, what is on screen after the keyboard type or the gap moved. */
    private void applyKeyboardForm() {
        // The floating multiplier is only in force while floating, so the form moving is what
        // puts it on or takes it off. It has to land before the geometry sync below.
        pushHeightScaleToView();
        if (mKeyboardView != null) {
            resetInputPipeline();
            applyKeyboardToView(getSelectedLayoutData());
        }
        requestIntrinsicSizeGeometrySync();
    }

    /**
     * Lights the keys bound under the latched Ctrl+Alt(+Shift) prefix directly on the visible
     * keyboard, each in its legend group's colour: a bound primary key takes the group colour
     * as its chip tint and border, a key whose corner/edge slot is bound takes a faint tint
     * with just that slot's label group set alight. Null or empty clears the lighting.
     *
     * <p>The overrides ride {@link Keyboard2View#setKeybindHintOverrides}'s transient layer,
     * so the user's color scheme underneath is never touched and returns untouched on clear.
     *
     * @param litTokens binding suffix token (see
     *        {@link com.termux.app.terminal.TerminalKeyBindingResolver#keyToken}) to colour
     */
    public void setKeybindHintHighlights(@Nullable java.util.Map<String, Integer> litTokens) {
        if (mDestroyed || mKeyboardView == null)
            return;
        KeyboardData layout = getSelectedLayoutData();
        if (litTokens == null || litTokens.isEmpty() || layout == null) {
            mKeyboardView.setKeybindHintOverrides(null);
            return;
        }
        juloo.keyboard2.Theme.Palette palette = createPalette();
        java.util.Map<String, Keyboard2View.KeyColorOverride> overrides =
            new java.util.HashMap<>();
        for (int rowIndex = 0; rowIndex < layout.rows.size(); rowIndex++) {
            KeyboardData.Row row = layout.rows.get(rowIndex);
            for (int keyIndex = 0; keyIndex < row.keys.size(); keyIndex++) {
                Keyboard2View.KeyColorOverride override =
                    hintOverrideForKey(row.keys.get(keyIndex), litTokens, palette);
                if (override != null)
                    overrides.put(rowIndex + ":" + keyIndex, override);
            }
        }
        mKeyboardView.setKeybindHintOverrides(overrides);
    }

    /**
     * Marks the cap that carries {@code token} — the {@code ?} that opens the full keymap — as the
     * invitation, so it breathes harder than the bound caps lit around it. Null clears it.
     *
     * <p>Resolved here rather than in the view for the same reason the lighting is: only this side
     * knows which position on the live layout a binding token sits on.
     */
    public void setKeybindHintPulse(@Nullable String token) {
        if (mDestroyed || mKeyboardView == null)
            return;
        KeyboardData layout = getSelectedLayoutData();
        if (token == null || layout == null) {
            mKeyboardView.setKeybindHintPulseToken(null);
            return;
        }
        for (int rowIndex = 0; rowIndex < layout.rows.size(); rowIndex++) {
            KeyboardData.Row row = layout.rows.get(rowIndex);
            for (int keyIndex = 0; keyIndex < row.keys.size(); keyIndex++) {
                if (!keyCarriesToken(row.keys.get(keyIndex), token))
                    continue;
                mKeyboardView.setKeybindHintPulseToken(rowIndex + ":" + keyIndex);
                return;
            }
        }
        mKeyboardView.setKeybindHintPulseToken(null);
    }

    /** Whether any of a key's nine slots sends {@code token}. */
    private static boolean keyCarriesToken(KeyboardData.Key key, @NonNull String token) {
        for (int slot = 0; slot < 9; slot++) {
            juloo.keyboard2.KeyValue value = key.getKeyValue(slot);
            if (value != null && token.equals(keybindHintToken(value)))
                return true;
        }
        return false;
    }

    @Nullable
    private static Keyboard2View.KeyColorOverride hintOverrideForKey(
            KeyboardData.Key key, java.util.Map<String, Integer> litTokens,
            juloo.keyboard2.Theme.Palette palette) {
        juloo.keyboard2.KeyValue center = key.getKeyValue(0);
        String centerToken = center == null ? null : keybindHintToken(center);
        Integer primary = centerToken == null ? null : litTokens.get(centerToken);
        if (primary != null) {
            int glyph = InAppKeyboardPaletteFactory.ensureContrast(0xFF14171A, primary);
            int slotGlyph = androidx.core.graphics.ColorUtils.setAlphaComponent(glyph, 153);
            return new Keyboard2View.KeyColorOverride(primary, glyph, slotGlyph, slotGlyph,
                primary);
        }
        Integer slotColor = null;
        boolean bottomHit = false;
        boolean otherHit = false;
        for (int slot = 1; slot < 9; slot++) {
            juloo.keyboard2.KeyValue value = key.getKeyValue(slot);
            if (value == null)
                continue;
            String token = keybindHintToken(value);
            Integer color = token == null ? null : litTokens.get(token);
            if (color == null)
                continue;
            slotColor = color;
            // Sublabel overrides come in two groups: sw/se (bottom) and the rest.
            if (slot == 3 || slot == 4) bottomHit = true;
            else otherHit = true;
        }
        if (slotColor == null)
            return null;
        // The fill override only keeps the hue (the glass chip's own alpha and gradient stay),
        // so a light blend toward the group colour reads as a faint tint of the cap.
        int tint = androidx.core.graphics.ColorUtils.blendARGB(
            palette.keyBackground | 0xFF000000, slotColor | 0xFF000000, 0.35f);
        return new Keyboard2View.KeyColorOverride(tint, null,
            otherHit ? slotColor : null, bottomHit ? slotColor : null,
            androidx.core.graphics.ColorUtils.setAlphaComponent(slotColor, 128));
    }

    /**
     * The stroke token a root-keymap binding would use for this key value, mirroring
     * {@link com.termux.app.terminal.TerminalKeyBindingResolver#keyToken}; null for values a
     * binding cannot name.
     */
    @Nullable
    private static String keybindHintToken(juloo.keyboard2.KeyValue value) {
        switch (value.getKind()) {
            case Char:
                return com.termux.app.terminal.TerminalKeyBindingResolver
                    .tokenForChar(value.getChar());
            case Keyevent:
                return com.termux.app.terminal.TerminalKeyBindingResolver
                    .keyToken(value.getKeyevent());
            case Editing:
                if (value.getEditing() == juloo.keyboard2.KeyValue.Editing.SPACE_BAR)
                    return "space";
                if (value.getEditing() == juloo.keyboard2.KeyValue.Editing.BACKSPACE)
                    return "backspace";
                return null;
            default:
                return null;
        }
    }

    private KeyboardData getParsedLayoutData(String layoutId) {
        switch (layoutId) {
            case LAYOUT_NUMERIC:
                if (mNumericKeyboardData == null)
                    mNumericKeyboardData = loadBundledLayout(juloo.keyboard2.R.xml.numeric);
                return mNumericKeyboardData;
            case LAYOUT_GREEK_MATH:
                if (mGreekMathKeyboardData == null)
                    mGreekMathKeyboardData = loadBundledLayout(juloo.keyboard2.R.xml.greekmath);
                return mGreekMathKeyboardData;
            case LAYOUT_MAIN:
                if (mMainKeyboardData == null && mLayoutLoader != null)
                    mMainKeyboardData = mLayoutLoader.getLastKnownGood();
                if (mMainKeyboardData == null)
                    mMainKeyboardData = loadBundledLayout(juloo.keyboard2.R.xml.termux_launcher_qwerty);
                return mMainKeyboardData;
            default:
                TermuxInAppKeyboardLayoutLoader loader = mFileLayoutLoaders.get(layoutId);
                KeyboardData fromFile = loader == null ? null : loader.getLastKnownGood();
                // Reached before its background parse landed: read the file now rather than
                // flash the layout it falls back to.
                if (fromFile == null && loader != null) {
                    fromFile = loader.loadFileNow();
                    if (fromFile != null && LauncherKeyboardLayouts.isUserLayout(layoutId))
                        LauncherKeyboardLayouts.rememberUserLabel(layoutId, fromFile.name);
                }
                if (fromFile != null)
                    return fromFile;
                return getBundledTextLayoutData(layoutId);
        }
    }

    /**
     * A catalogued layout, parsed once and kept. Parsing is a small bundled XML resource on the
     * main thread — the same cost the numeric and Greek/math pads already pay when first shown —
     * so a swap lands in the frame it was asked for instead of a frame later.
     */
    @Nullable
    private KeyboardData getBundledTextLayoutData(String layoutId) {
        KeyboardData cached = mTextLayoutCache.get(layoutId);
        if (cached != null)
            return cached;
        LauncherKeyboardLayouts.Layout layout = LauncherKeyboardLayouts.find(
            requireContainer().getResources(), layoutId);
        if (layout == null || layout.xmlResId == 0)
            return getParsedLayoutData(LAYOUT_MAIN);
        KeyboardData data = loadBundledLayout(layout.xmlResId);
        if (data == null)
            return getParsedLayoutData(LAYOUT_MAIN);
        mTextLayoutCache.put(layoutId, data);
        return data;
    }

    private KeyboardData loadBundledLayout(int resourceId) {
        KeyboardData keyboard = InAppKeyboardLayoutSource.loadBundled(
            requireContainer().getResources(),
            TrmxKeyboardLayout.forTrmx(resourceId, requireContainer().getContext()),
            mLayoutOptions);
        if (keyboard == null)
            mHost.debugLog("Failed to load bundled in-app keyboard layout " + resourceId);
        return keyboard;
    }

    /** Any modal pad, any catalogued text layout, or — for anything else — where the ring is. */
    @NonNull
    private String normalizeLayoutId(@Nullable String layoutId) {
        if (LAYOUT_NUMERIC.equals(layoutId) || LAYOUT_GREEK_MATH.equals(layoutId)
            || LAYOUT_MAIN.equals(layoutId))
            return layoutId;
        if (layoutId != null && LauncherKeyboardLayouts.find(
                requireContainer().getResources(), layoutId) != null)
            return layoutId;
        return mActiveTextLayoutId;
    }

    private void resetInputPipeline() {
        mTapCorrection.interrupt();
        if (mKeyboardView != null)
            mKeyboardView.resetInputState();
        if (mKeyEventHandler != null)
            mKeyEventHandler.resetInputState();
    }

    private void setContainerVisible(boolean visible) {
        if (!visible) {
            unwatchClipboard();
            unwatchScreenshots();
        }
        if (mHost != null) {
            mHost.setKeyboardContainerVisible(visible);
        }
    }

    /**
     * Watches the clipboard while the keys are up, so the paste glyph says when a paste will
     * insert a picture. The clipboard is only readable while the window has focus, and coming
     * back to the launcher resumes it before focus returns, so focus coming back reads it again.
     */
    private void watchClipboard() {
        if (mWatchedClipboard != null || mStopped || mHost == null)
            return;
        View container = requireContainer();
        ClipboardManager clipboard =
            (ClipboardManager) container.getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null)
            return;
        clipboard.addPrimaryClipChangedListener(mClipChangedListener);
        mWatchedClipboard = clipboard;
        ViewTreeObserver observer = container.getViewTreeObserver();
        observer.addOnWindowFocusChangeListener(mWindowFocusListener);
        mWatchedFocusObserver = observer;
        readClipboardPicture();
    }

    private void unwatchClipboard() {
        if (mWatchedClipboard != null) {
            mWatchedClipboard.removePrimaryClipChangedListener(mClipChangedListener);
            mWatchedClipboard = null;
        }
        if (mWatchedFocusObserver != null) {
            // An observer taken before the container was attached is merged into the window's on
            // attach and dies, so the listener is looked for in the container's current one too.
            if (mWatchedFocusObserver.isAlive())
                mWatchedFocusObserver.removeOnWindowFocusChangeListener(mWindowFocusListener);
            View container = mHost == null ? null : mHost.getKeyboardContainer();
            ViewTreeObserver current = container == null ? null : container.getViewTreeObserver();
            if (current != null && current != mWatchedFocusObserver && current.isAlive())
                current.removeOnWindowFocusChangeListener(mWindowFocusListener);
            mWatchedFocusObserver = null;
        }
    }

    private void readClipboardPicture() {
        ClipboardManager clipboard = mWatchedClipboard;
        if (clipboard == null)
            return;
        ClipDescription description;
        try {
            description = clipboard.getPrimaryClipDescription();
        } catch (RuntimeException e) {
            // A clipboard service that throws is no reason for the home screen to fall over.
            description = null;
        }
        mClipboardHoldsPicture = clipboardHoldsPicture(description);
        mClipMillis = description == null ? 0 : description.getTimestamp();
        updatePasteOffer();
    }

    /**
     * Follows the newest screenshot while the keys are up, so paste can offer one taken after the
     * last copy. Down, the paste key is the clipboard's alone.
     */
    private void watchScreenshots() {
        if (mStopped || mHost == null)
            return;
        mScreenshots.start();
    }

    private void unwatchScreenshots() {
        mScreenshots.stop();
        if (mScreenshot != null) {
            mScreenshot = null;
            updatePasteOffer();
        }
    }

    /** Settles what paste puts in from what is known now, and shows it on the key. */
    private void updatePasteOffer() {
        long now = System.currentTimeMillis();
        mPasteOffer = PasteOffer.decide(mClipMillis, mClipboardHoldsPicture, mScreenshot,
            mConsumedScreenshotId, now);
        mMainHandler.removeCallbacks(mPasteOfferExpiry);
        if (mPasteOffer == PasteOffer.SCREENSHOT && mScreenshot != null)
            mMainHandler.postDelayed(mPasteOfferExpiry, PasteOffer.millisUntilStale(mScreenshot, now));
        Keyboard2View view = mKeyboardView;
        if (view != null)
            view.setPasteShowsPicture(mPasteOffer.showsPicture());
    }

    /**
     * The screenshot the keyboard's paste puts in instead of the clipboard, or null to paste the
     * clipboard. A screenshot is taken once: the key then goes back to the clipboard until a newer
     * one is taken. The clipboard is read again first, as a copy made just before this paste (the
     * clipboard panel's) has not been heard of yet and must win.
     */
    @Nullable
    public RecentScreenshot.Shot takeScreenshotToPaste() {
        if (!isVisible())
            return null;
        readClipboardPicture();
        RecentScreenshot.Shot shot = mScreenshot;
        if (mPasteOffer != PasteOffer.SCREENSHOT || shot == null)
            return null;
        mConsumedScreenshotId = shot.id;
        updatePasteOffer();
        return shot;
    }

    /** What the paste key puts in now; for tests. */
    @NonNull
    PasteOffer getPasteOffer() {
        return mPasteOffer;
    }

    /**
     * Whether the clip [description] describes pastes as a picture, from the description alone:
     * reading the clip itself shows the system's "pasted" notice. Any concrete picture type counts,
     * as it does for paste, which takes the picture even when a caption rides along as text. Null,
     * which is what an unfocused launcher is given, holds nothing.
     */
    static boolean clipboardHoldsPicture(@Nullable ClipDescription description) {
        if (description == null)
            return false;
        int count = description.getMimeTypeCount();
        List<String> types = new ArrayList<>(count);
        for (int i = 0; i < count; i++)
            types.add(description.getMimeType(i));
        return TerminalClipboard.pictureType(types) != null;
    }

    private View requireContainer() {
        return Objects.requireNonNull(mHost.getKeyboardContainer(), "keyboardContainer");
    }

    private static Activity findActivity(Context context) {
        Context current = context;
        while (current instanceof ContextWrapper) {
            if (current instanceof Activity)
                return (Activity) current;
            Context next = ((ContextWrapper) current).getBaseContext();
            if (next == current)
                break;
            current = next;
        }
        return current instanceof Activity ? (Activity) current : null;
    }

    ShowReason getLastShowReason() {
        return mLastShowReason;
    }

    HideReason getLastHideReason() {
        return mLastHideReason;
    }

    ToggleReason getLastToggleReason() {
        return mLastToggleReason;
    }

    String getSelectedLayoutId() {
        return mSelectedLayoutId;
    }
}
