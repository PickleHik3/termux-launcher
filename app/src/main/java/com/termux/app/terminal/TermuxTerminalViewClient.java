package com.termux.app.terminal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Environment;
import android.graphics.PointF;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.termux.ai.TaiReadAloud;
import com.termux.app.notice.AppNotice;
import com.termux.app.notice.AppNoticeItem;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.R;
import com.termux.app.SuggestionBarCallback;
import com.termux.shared.file.FileUtils;
import com.termux.shared.interact.MessageDialogUtils;
import com.termux.shared.interact.ShareUtils;
import com.termux.shared.shell.ShellUtils;
import com.termux.shared.termux.TermuxBootstrap;
import com.termux.shared.termux.terminal.TermuxTerminalViewClientBase;
import com.termux.shared.termux.extrakeys.SpecialButton;
import com.termux.shared.android.AndroidUtils;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.activities.ReportActivity;
import com.termux.shared.models.ReportInfo;
import com.termux.app.models.UserAction;
import com.termux.app.terminal.io.KeyboardShortcut;
import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard;
import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.ShowReason;
import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.ToggleReason;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;
import com.termux.shared.data.DataUtils;
import com.termux.launcherctl.LauncherToolRegistry;
import com.termux.shared.logger.Logger;

import org.json.JSONObject;

import juloo.keyboard2.KeyValue;
import com.termux.shared.markdown.MarkdownUtils;
import com.termux.shared.termux.TermuxUtils;
import com.termux.shared.view.KeyboardUtils;
import com.termux.shared.view.ViewUtils;
import com.termux.terminal.GhosttyKeys;
import com.termux.terminal.KeyHandler;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalLinks;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.UrlDetector;
import com.termux.view.TerminalView;
import com.termux.app.terminal.inappkeyboard.EditKeyPolicy;
import com.termux.app.terminal.inappkeyboard.FieldKeys;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class TermuxTerminalViewClient extends TermuxTerminalViewClientBase {

    final Context mContext;

    final TerminalHost mHost;

    final TermuxTerminalSessionActivityClient mTermuxTerminalSessionActivityClient;

    /**
     * Keeping track of the special keys acting as Ctrl and Fn for the soft keyboard and other hardware keys.
     */
    boolean mVirtualControlKeyDown, mVirtualFnKeyDown;

    private Runnable mShowSoftKeyboardRunnable;

    // WP4 installs the activity-owned controller. Null intentionally preserves legacy IME policy.
    private TermuxInAppKeyboard mInAppKeyboardController;

    private boolean mShowSoftKeyboardIgnoreOnce;

    private boolean mShowSoftKeyboardWithDelayOnce;

    private boolean mTerminalCursorBlinkerStateAlreadySet;

    private List<KeyboardShortcut> mSessionShortcuts;

    private static final String LOG_TAG = "TermuxTerminalViewClient";
    /** Retry after a toggle-startup race has had time to restore terminal focus. */
    private static final long KEYBOARD_TOGGLE_RETRY_DELAY_MS = 500L;
    /** First retry while a resumed activity is still completing its window transition. */
    private static final long KEYBOARD_RESUME_FIRST_RETRY_DELAY_MS = 140L;
    /** Normal fallback retry after an immediate keyboard show request. */
    private static final long KEYBOARD_STANDARD_RETRY_DELAY_MS = 300L;
    /** Second retry for devices whose resumed window becomes IME-ready later. */
    private static final long KEYBOARD_RESUME_SECOND_RETRY_DELAY_MS = 320L;
    /** Matches kitty's default multi-key mapping timeout. */
    /**
     * How long a pending sequence waits for its next stroke. Generous on purpose: the hint legend
     * that a prefix raises is meant to be read, and a prefix is most useful exactly on the
     * keyboards where the next key takes a moment to find.
     */
    private static final long KEY_CHORD_TIMEOUT_MS = 4_000L;
    private static final ExecutorService REPORT_EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "termux-report-builder");
        thread.setDaemon(true);
        return thread;
    });
    private SuggestionBarCallback mSuggestionBarCallback;
    private final View.OnFocusChangeListener mTerminalFocusChangeListener;
    private final Handler mKeyChordHandler = new Handler(Looper.getMainLooper());
    private final Runnable mKeyChordTimeout = this::cancelPendingKeyChord;
    private final Runnable mKeyModeTimeout = this::expireKeyMode;
    /** Modifiers a physical keyboard is holding, for the keybind hint slab. */
    private final HardwareModifierTracker mHardwareModifiers = new HardwareModifierTracker();
    /** Prefix of a latched leader sequence, e.g. {@code "ctrl+space>"}, else null. */
    @Nullable private String mPendingSequencePrefix;

    public TermuxTerminalViewClient(@NonNull Context context, @NonNull TerminalHost host,
                                    TermuxTerminalSessionActivityClient termuxTerminalSessionActivityClient) {
        this.mContext = context;
        this.mHost = host;
        this.mTermuxTerminalSessionActivityClient = termuxTerminalSessionActivityClient;
        this.mTerminalFocusChangeListener = this::onTerminalFocusChanged;
    }

    public void setInAppKeyboardController(TermuxInAppKeyboard controller) {
        mInAppKeyboardController = controller;
    }

    public void setSuggestionBarCallback(SuggestionBarCallback callback) {
        mSuggestionBarCallback = callback;
    }

    /**
     * Should be called when the activity's onCreate() is called
     */
    public void onCreate() {
        onReloadProperties();
        TaiReadAloud.prewarmAvailability(mContext);
        // Panes are created lazily by TerminalPaneController (each configured in PaneHost), so
        // there may be no active pane yet at activity onCreate. Guard the initial font/keep-on setup.
        TerminalView view = mHost.focusedView();
        if (view != null)
            view.setTextSize(
                mHost.preferences().getFontSize());
        mHost.requestFlushDockGeometryUpdate();
        if (view != null) {
            view.setKeepScreenOn(mHost.preferences().shouldKeepScreenOn());
            applyCursorTrailPolicy(view);
            applyUrlUnderlinePolicy(view);
            applyPaddingFillPolicy(view);
        }
    }

    /**
     * Decide whether a terminal view animates its cursor. The view itself has no opinion: the
     * preference and the device's power state are policy, and both are re-read on resume because the
     * user can change either while the activity is stopped.
     */
    public void applyCursorTrailPolicy(TerminalView view) {
        if (view == null)
            return;
        boolean enabled = mHost.preferences().isTerminalCursorTrailEnabled();
        if (enabled) {
            PowerManager powerManager = (PowerManager) mContext.getSystemService(Context.POWER_SERVICE);
            if (powerManager != null && powerManager.isPowerSaveMode())
                enabled = false;
        }
        view.setCursorTrailEnabled(enabled);
    }

    /**
     * Whether a pane paints the empty band around its text grid with the background colour of the
     * nearest edge cell (Ghostty's {@code window-padding-color = extend}). It follows the Wallpaper
     * colors switch and nothing else, unlike the cursor trail: nothing about the device's power
     * state should turn this back off.
     */
    public void applyPaddingFillPolicy(TerminalView view) {
        if (view == null)
            return;
        view.setPaddingFillEnabled(mHost.preferences().isTerminalDynamicColorsEnabled());
    }

    /**
     * Mark the URLs a tap would open. Touch has no hover, so the mark is the tap target's only
     * affordance; it follows the same preference as the tap, and takes the theme's accent so it
     * reads as interactive against any text colour.
     */
    public void applyUrlUnderlinePolicy(TerminalView view) {
        if (view == null)
            return;
        int color = 0;
        if (mHost.properties().shouldOpenTerminalTranscriptURLOnClick()) {
            color = com.google.android.material.color.MaterialColors.getColor(mContext,
                androidx.appcompat.R.attr.colorPrimary, 0);
        }
        view.setUrlUnderlineColor(color);
        view.setUrlTapEnabled(color != 0);
    }

    /**
     * Should be called when the activity's onStart() is called
     */
    public void onStart() {
        // Set {@link TerminalView#TERMINAL_VIEW_KEY_LOGGING_ENABLED} value
        // Also required if user changed the preference from {@link TermuxSettings} activity and returns
        boolean isTerminalViewKeyLoggingEnabled = mHost.preferences().isTerminalViewKeyLoggingEnabled();
        mHost.focusedView().setIsTerminalViewKeyLoggingEnabled(isTerminalViewKeyLoggingEnabled);
        // Piggyback on the terminal view key logging toggle for now, should add a separate toggle in future
        mHost.setRootViewLoggingEnabled(isTerminalViewKeyLoggingEnabled);
        ViewUtils.setIsViewUtilsLoggingEnabled(isTerminalViewKeyLoggingEnabled);
    }

    /**
     * Should be called when the activity's onResume() is called
     */
    public void onResume() {
        setSoftKeyboardState(true, mHost.isActivityRecreated());
        applyCursorTrailPolicy(mHost.focusedView());
        applyUrlUnderlinePolicy(mHost.focusedView());
        applyPaddingFillPolicy(mHost.focusedView());
        applyGlobalFontSize();
        mTerminalCursorBlinkerStateAlreadySet = false;
        if (mHost.focusedView().mEmulator != null) {
            // Start terminal cursor blinking if enabled
            // If emulator is already set, then start blinker now, otherwise wait for onEmulatorSet()
            // event to start it. This is needed since onEmulatorSet() may not be called after
            // TermuxActivity is started after device display timeout with double tap and not power button.
            setTerminalCursorBlinkerState(true);
            mTerminalCursorBlinkerStateAlreadySet = true;
        }
    }

    /**
     * Should be called when the activity's onStop() is called
     */
    public void onStop() {
        // Stop terminal cursor blinking if enabled
        setTerminalCursorBlinkerState(false);
        cancelPendingSoftKeyboardShow();
        cancelPendingKeyChord();
        TerminalKeyBindingResolver.getInstance().clearModes();
        mKeyChordHandler.removeCallbacks(mKeyModeTimeout);
        mHardwareModifiers.clear();
        refreshKeybindHints();
    }

    /**
     * Should be called when the activity's reloadProperties() is called
     */
    public void onReloadProperties() {
        setSessionShortcuts();
        cancelPendingKeyChord();
        mKeyChordHandler.removeCallbacks(mKeyModeTimeout);
        TerminalKeyBindingResolver resolver = TerminalKeyBindingResolver.reloadUserBindings();
        if (!resolver.getConfigErrors().isEmpty()) {
            for (String error : resolver.getConfigErrors())
                Logger.logError(LOG_TAG, "Binding config: " + error);
            mHost.showToast(mContext.getResources().getQuantityString(
                R.plurals.terminal_binding_config_errors, resolver.getConfigErrors().size(),
                resolver.getConfigErrors().size()), true);
        }
    }

    /**
     * Should be called when the activity's reloadActivityStyling() is called
     */
    public void onReloadActivityStyling() {
        // Show the soft keyboard if required
        setSoftKeyboardState(false, true);
        // Start terminal cursor blinking if enabled
        setTerminalCursorBlinkerState(true);
    }

    /**
     * Should be called when {@link com.termux.view.TerminalView#mEmulator} is set
     */
    @Override
    public void onEmulatorSet() {
        mHost.requestFlushDockGeometryUpdate();
        if (!mTerminalCursorBlinkerStateAlreadySet) {
            // Start terminal cursor blinking if enabled
            // We need to wait for the first session to be attached that's set in
            // TermuxActivity.onServiceConnected() and then the multiple calls to TerminalView.updateSize()
            // where the final one eventually sets the mEmulator when width/height is not 0. Otherwise
            // blinker will not start again if TermuxActivity is started again after exiting it with
            // double back press. Check TerminalView.setTerminalCursorBlinkerState().
            setTerminalCursorBlinkerState(true);
            mTerminalCursorBlinkerStateAlreadySet = true;
        }
    }

    @Override
    public float onScale(float scale) {
        if (scale < 0.9f || scale > 1.1f) {
            boolean increase = scale > 1.f;
            changeFontSize(increase);
            return 1.0f;
        }
        return scale;
    }

    @Override
    public void onSingleTapUp(MotionEvent e) {
        // The Terminal may be empty (no shell at all); a tap then has nothing to reach.
        TerminalSession session = mHost.currentSession();
        TerminalEmulator term = session == null ? null : session.getEmulator();
        if (term == null) return;
        if (!term.isMouseTrackingActive() && !e.isFromSource(InputDevice.SOURCE_MOUSE)) {
            // Switched off, a tap is only a tap: the keyboard waits for its own key.
            if (isKeyboardTurnedOff()) return;
            if (tapOnlyFocuses(e)) return;
            if (isInAppKeyboardEnabled()) {
                showInAppKeyboardForTap();
                return;
            }
            if (!mHost.areSoftKeyboardFlagsDisabled())
                showSystemSoftKeyboard(mHost.focusedView());
            else
                Logger.logVerbose(LOG_TAG, "Not showing soft keyboard onSingleTapUp since its disabled");
        }
    }

    /**
     * A tapped link, OSC 8 or an address in the text, asks with a strip above the line before
     * anything opens: the same offer wherever the tap lands, in a shell or over a TUI that got the
     * tap as its click too.
     */
    @Override
    public void onLinkTap(TerminalLinks.Link link, MotionEvent e) {
        showLinkStrip(link.uri, linkStripAnchor(e));
    }

    /**
     * Once the keyboard key has put the launcher's keyboard down, a tap on a full-screen TUI that
     * tracks the mouse brings it back the way a tap on a shell does; the program still gets the
     * tap as its click. A scroll or a hold never lands here, so reading back does not raise it.
     */
    @Override
    public void onMouseTrackingTap(MotionEvent e) {
        if (isInAppKeyboardEnabled() && !isKeyboardTurnedOff() && !tapOnlyFocuses(e)) showInAppKeyboardForTap();
    }

    /**
     * A tap that moved focus to another pane only focuses it: a keyboard you put away stays down
     * until a tap on the pane now focused, or a pull-up. One still up is claimed as a tap claims it.
     */
    private boolean tapOnlyFocuses(@NonNull MotionEvent e) {
        if (!mHost.touchMovedFocus(e.getDownTime())) return false;
        return !(isInAppKeyboardEnabled() && mInAppKeyboardController.isHeadingUp());
    }

    private void showInAppKeyboardForTap() {
        // A tap is you raising the keyboard (the keyboard model, 2026-12-03): it comes back from
        // "away for now", and one a field raised becomes yours, so the field's end leaves it up.
        // A Home terminal widget tapped is the typing target: a stale external-field flag would
        // keep the keyboard's container hidden on Home (#178).
        if (com.termux.app.place.PlaceKeyboard.tapReclaimsFromExternalInput(
                mInAppKeyboardController.isExternalTextInputActive(),
                mHost.isHomeTerminalWidgetFocused())) {
            mInAppKeyboardController.endExternalTextInput();
        }
        mInAppKeyboardController.show(ShowReason.TERMINAL_TAP);
        suppressSystemImeForInAppKeyboard();
    }

    @Override
    public boolean shouldBackButtonBeMappedToEscape() {
        return mHost.properties().isBackKeyTheEscapeKey();
    }

    @Override
    public boolean shouldEnforceCharBasedInput() {
        return mHost.properties().isEnforcingCharBasedInput();
    }

    @Override
    public boolean shouldUseCtrlSpaceWorkaround() {
        return mHost.properties().isUsingCtrlSpaceWorkaround();
    }

    @Override
    public boolean shouldPassCtrlSpaceToAndroid() {
        return mHost.preferences().isPassCtrlSpaceToAndroidEnabled();
    }

    @Override
    public boolean isTerminalViewSelected() {
        return !mHost.hasTerminalToolbar() || mHost.isTerminalViewSelected() || mHost.focusedView().hasFocus();
    }

    @Override
    public void copyModeChanged(boolean copyMode) {
        // Selection handles and a floating Copy button are the whole interface, and neither says
        // what the keys do or how to get out; the legend does.
        mHost.showTerminalModeHint(copyMode ? TerminalModeHintCard.Mode.SELECTION : null);
    }

    @SuppressLint("RtlHardcoded")
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent e, TerminalSession currentSession) {
        TerminalKeyInspector inspector = TerminalKeyInspector.active();
        if (inspector != null)
            inspector.recordEvent(e, true);
        if (mHardwareModifiers.track(e))
            refreshKeybindHints();
        // A key from a real keyboard breaks any take-back the in-app keys' touch engine is
        // reading; the in-app keys' own events are virtual.
        if (mInAppKeyboardController != null && e != null
            && e.getDeviceId() != KeyCharacterMap.VIRTUAL_KEYBOARD)
            mInAppKeyboardController.onOtherInput();
        // Every modal surface gets first refusal, in the order their claims outrank each other:
        // while one is up the stroke belongs to it and not to the shell behind it.
        if (mHost.overlaysConsumeKeyDown(keyCode, e))
            return true;
        if (mSuggestionBarCallback != null && mHost.shouldProcessSuggestionBarKeyEvent(keyCode)) {
            if (keyCode == KeyEvent.KEYCODE_DEL) {
                // TerminalView invokes the client before writing the backspace; refresh from the
                // emulator on the next main-loop turn so deleting '%' removes focus immediately.
                TerminalView terminalView = mHost.focusedView();
                if (terminalView != null)
                    terminalView.post(() ->
                        mSuggestionBarCallback.reloadSuggestionBar(true, false));
            } else {
                mSuggestionBarCallback.reloadSuggestionBar(false, keyCode == KeyEvent.KEYCODE_ENTER);
            }
        }
        if (handleVirtualKeys(keyCode, e, true))
            return true;
        if (handleHardwareEditKey(keyCode, e))
            return true;
        if (keyCode == KeyEvent.KEYCODE_ENTER && !currentSession.isRunning()) {
            mTermuxTerminalSessionActivityClient.removeFinishedSession(currentSession);
            return true;
        }
        return handleRegistryKeybinds(e);
    }

    /**
     * Resolves a {@code Ctrl+Alt(+Shift)} stroke through the registry and runs the
     * matching action.
     *
     * <p>This replaced two separate chains: the multiplexer {@code switch} and the
     * legacy {@code Ctrl+Alt}+character sequence. Both are now expressed as
     * {@code defaultBindings} in {@link LauncherToolRegistry}, with
     * {@link LauncherToolRegistry.BindingCondition} covering the strokes that meant
     * different things depending on whether split panes were on.
     *
     * <p>Two behaviors are preserved on purpose:
     *
     * <ul>
     *   <li>Every {@code Ctrl+Alt} combination is swallowed while hardware
     *       shortcuts are enabled, matched or not, exactly as the legacy chain did.
     *       Letting unmatched combinations through to the shell would be a
     *       user-visible change.
     *   <li>Pane focus and resize still report whether they consumed the stroke, so
     *       an unconsumed arrow is not silently eaten.
     * </ul>
     *
     * <p>One intentional change: matching is now on key code rather than
     * {@code getUnicodeChar}, so the binds keep working on non-Latin layouts where
     * the legacy chain quietly did nothing.
     *
     * <p>Known limitation, deliberately not worked around: this needs a real key
     * code and metaState, so it is reachable from the hardware route only. An IME
     * that emits Ctrl combinations as raw control characters lands in
     * {@link #onCodePoint} instead, where only the legacy session shortcuts match;
     * Alt is not recoverable from text at all. Synthesizing key events from
     * committed text would be guesswork, so the registry binds simply do not fire
     * from such a keyboard.
     */
    /**
     * The launcher's own chord space, for a surface that has taken the keyboard away from the
     * terminal — the display window, where an X client owns every ordinary key.
     *
     * <p>The rule is deliberately narrow: only a stroke holding <em>both</em> Ctrl and Alt is
     * the launcher's, and only when it resolves to a binding. Every default binding lives in
     * that space, so the ways back out of the display always work, while X keeps the whole
     * ordinary keyboard — Ctrl+C, Alt+Tab, the function keys — and its own Ctrl+Alt chords too:
     * a desktop's Ctrl+Alt+T or Ctrl+Alt+arrow is not the launcher's to swallow just because the
     * terminal historically swallowed unbound Ctrl+Alt strokes.
     */
    public boolean consumeLauncherChord(@NonNull KeyEvent e) {
        return consumeLauncherChord(e, false);
    }

    /**
     * {@link #consumeLauncherChord(KeyEvent)}; {@code overAppWindow} while the Display or a Linux
     * window has the keys, where a stroke the user bound in their own file is the launcher's too,
     * whatever its shape ({@link com.termux.app.leader.AppWindowStrokes}).
     */
    public boolean consumeLauncherChord(@NonNull KeyEvent e, boolean overAppWindow) {
        TerminalKeyBindingResolver resolver = TerminalKeyBindingResolver.getInstance();
        // The leader's chords, whatever the leader is typed as (Ctrl+Alt unless a Custom leader
        // says otherwise, ADR 0042), and over an app window the user's own bindings.
        boolean leader = resolver.isLeaderStroke(e);
        boolean userBound = !leader && overAppWindow
            && resolver.userBinds(e, TerminalActionDispatcher.getInstance().actionContext());
        if (!com.termux.app.leader.AppWindowStrokes.offeredToLauncher(leader, overAppWindow, userBound))
            return false;
        return handleRegistryKeybinds(e, false);
    }

    /**
     * A hardware key seen by the activity before any screen: a held leader shows the hint card
     * whichever screen is in front, not only over a terminal (ADR 0042).
     */
    public void trackLeaderHold(@NonNull KeyEvent e) {
        if (mHardwareModifiers.track(e)) refreshKeybindHints();
    }

    /**
     * A key pressed under the in-app keyboard's Trmx key (ADR 0042). The Trmx key is the leader
     * whatever the leader setting says. Trmx takes the chord only when it is bound: false for a
     * key nothing is bound to, which the caller then sends on without the Trmx key.
     */
    public boolean consumeTrmxKeyChord(@NonNull KeyEvent e) {
        TerminalKeyBindingResolver resolver = TerminalKeyBindingResolver.getInstance();
        // '?' asks what the leader can do, as it does under a held Ctrl+Alt.
        if (e.getKeyCode() == KeyEvent.KEYCODE_SLASH && e.isShiftPressed()) {
            mHost.toggleKeybindHintFullPopup();
            return true;
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_ESCAPE) {
            resolver.cancelPendingSequence();
            clearPendingKeyChordNotice();
            mHost.onKeybindHintConsumed();
            return true;
        }
        TerminalActionDispatcher dispatcher = TerminalActionDispatcher.getInstance();
        TerminalKeyBindingResolver.Step step =
            resolver.advanceLeaderKey(e, dispatcher.actionContext());
        if (step.kind == TerminalKeyBindingResolver.Step.Kind.NONE) {
            mHost.onKeybindHintConsumed();
            return false;
        }
        handleStep(resolver, dispatcher, step, e, false);
        return true;
    }

    /**
     * A chord from the in-app keyboard, offered to the user's bindings before whatever surface
     * is typing gets it. Unlike a terminal stroke an unbound chord is never swallowed here: it
     * goes on to the field or the shell exactly as it would have.
     */
    public boolean consumeInAppKeyboardChord(@NonNull KeyEvent e) {
        return handleRegistryKeybinds(e, false);
    }

    private boolean handleRegistryKeybinds(KeyEvent e) {
        return handleRegistryKeybinds(e, true);
    }

    /**
     * @param swallowUnbound whether an unbound Ctrl+Alt stroke is consumed anyway — the terminal's
     *                       historical contract — or left to whoever is behind the launcher
     */
    private boolean handleRegistryKeybinds(KeyEvent e, boolean swallowUnbound) {
        TerminalKeyBindingResolver resolver = TerminalKeyBindingResolver.getInstance();
        if (mHost.properties().areHardwareKeyboardShortcutsDisabled()) {
            if (resolver.cancelPendingSequence()) clearPendingKeyChordNotice();
            return false;
        }

        // Escape closes an open hint surface the way it closes everything else. Consumed only
        // while one is up, so it never costs the shell an Escape it was waiting for.
        if (e.getKeyCode() == KeyEvent.KEYCODE_ESCAPE && mHost.isKeybindHintPopupVisible()) {
            if (e.getAction() == KeyEvent.ACTION_DOWN)
                mHost.onKeybindHintConsumed();
            return true;
        }

        // '?' under the held prefix asks what the prefix can do instead of resolving a stroke:
        // it toggles the full hint table on the top card. Both keyboards arrive here — hardware
        // types it as Ctrl+Alt+Shift+/ and the in-app keyboard routes its '?' cap the same way.
        if (e.getKeyCode() == KeyEvent.KEYCODE_SLASH && e.isShiftPressed()
            && holdsLeader(resolver, e)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN)
                mHost.toggleKeybindHintFullPopup();
            return true;
        }

        // '?' under a latched leader asks the same question, tmux-style: it swaps the strip for
        // the full table instead of resolving (and cancelling) the pending chord. A config that
        // really binds '?' under this prefix keeps its own meaning.
        if (mPendingSequencePrefix != null && e.getKeyCode() == KeyEvent.KEYCODE_SLASH
            && e.isShiftPressed() && !e.isCtrlPressed() && !e.isAltPressed()) {
            java.util.Map<String, TerminalKeyBindingResolver.Hint> pendingHints =
                resolver.hintsForPrefix(mPendingSequencePrefix,
                    TerminalActionDispatcher.getInstance().actionContext());
            if (!pendingHints.containsKey("?") && !pendingHints.containsKey("shift+/")) {
                if (e.getAction() == KeyEvent.ACTION_DOWN) {
                    // Reading the table is taking the prefix up again, so the chord gets its
                    // full timeout back.
                    mKeyChordHandler.removeCallbacks(mKeyChordTimeout);
                    mKeyChordHandler.postDelayed(mKeyChordTimeout, KEY_CHORD_TIMEOUT_MS);
                    mHost.toggleKeybindHintFullPopup();
                }
                return true;
            }
        }

        TerminalActionDispatcher dispatcher = TerminalActionDispatcher.getInstance();
        return handleStep(resolver, dispatcher, resolver.advance(e, dispatcher.actionContext()), e,
            swallowUnbound);
    }

    /** Whether {@code e} holds the leader down (Ctrl+Alt unless a Custom leader says otherwise). */
    private static boolean holdsLeader(@NonNull TerminalKeyBindingResolver resolver,
                                       @NonNull KeyEvent e) {
        return resolver.leader().held(e.isCtrlPressed(), e.isAltPressed(), e.isShiftPressed())
            != null;
    }

    /** Acts on one step of the binding state machine; true when the stroke was the launcher's. */
    private boolean handleStep(@NonNull TerminalKeyBindingResolver resolver,
                               @NonNull TerminalActionDispatcher dispatcher,
                               @NonNull TerminalKeyBindingResolver.Step step, @NonNull KeyEvent e,
                               boolean swallowUnbound) {
        if (step.kind == TerminalKeyBindingResolver.Step.Kind.NONE) {
            // v1's contract: unmatched Ctrl+Alt strokes are swallowed while hardware shortcuts are
            // enabled. Under Trmx an unbound leader chord goes to whatever is in front (ADR 0042).
            return swallowUnbound && holdsLeader(resolver, e)
                && TerminalKeyBindingResolver.swallowsUnboundLeaderChords();
        }
        if (step.kind == TerminalKeyBindingResolver.Step.Kind.PASSTHROUGH)
            return false;
        if (step.kind == TerminalKeyBindingResolver.Step.Kind.IGNORED) {
            refreshKeyModeUi(resolver);
            return true;
        }
        if (step.kind == TerminalKeyBindingResolver.Step.Kind.PENDING) {
            mKeyChordHandler.removeCallbacks(mKeyChordTimeout);
            mKeyChordHandler.postDelayed(mKeyChordTimeout, KEY_CHORD_TIMEOUT_MS);
            mPendingSequencePrefix = step.pendingSequence + ">";
            refreshKeybindHints();
            // The hint legend already names the pending prefix and every key it accepts, so the
            // "waiting for key" chip would be a second, smaller copy of it. It stays only as the
            // fallback for when the legend cannot be shown at all.
            if (!mHost.isKeybindHintPopupVisible())
                AppNotice.sticky(mContext, mContext.getString(R.string.terminal_key_chord_pending,
                    TerminalKeyBindingResolver.displaySequence(step.pendingSequence)));
            return true;
        }
        clearPendingKeyChordNotice();
        // Both endings retire the legend at once: a stroke that ran, and a stroke that turned out
        // not to be bound. Only letting the prefix go keeps the lingering fade.
        if (step.kind != TerminalKeyBindingResolver.Step.Kind.CANCELLED && step.match != null) {
            // The hint shows what ran before it goes.
            String token = com.termux.app.leader.KeyTokens.keyToken(e.getKeyCode());
            if (token != null) mHost.onLeaderChordFired(e.isShiftPressed() ? "shift+" + token : token);
        }
        mHost.onKeybindHintConsumed();
        if (step.kind == TerminalKeyBindingResolver.Step.Kind.CANCELLED) {
            mHost.playKeyChordCancelledSound();
            refreshKeyModeUi(resolver);
            return true;
        }

        TerminalKeyBindingResolver.Match match = step.match;
        if (match == null) return true;
        TerminalKeyInspector inspector = TerminalKeyInspector.active();
        if (inspector != null)
            inspector.recordBinding(match == null ? null : match.stroke, match == null ? null : match.toolName);
        if (match == null)
            return swallowUnbound; // unbound Ctrl+Alt stroke: swallowed, as before

        boolean handled = runMatch(resolver, dispatcher, match);
        // Several actions change nothing visible on their own - a rename prompt on a pane already
        // named, a layout cycle between two similar layouts - and without the read-out the stroke
        // and a dead key look the same.
        if (handled)
            AppNotice.readout(mContext, mContext.getString(R.string.terminal_key_binding_ran,
                TerminalKeyBindingResolver.displaySequence(match.stroke),
                bindingDisplayName(match)));
        resolver.afterMatch(match);
        refreshKeyModeUi(resolver);
        return handled;
    }

    /**
     * Runs a {@code tool:<id>} key from the in-app keyboard layout.
     *
     * <p>The layout file names the registry tool directly, so a key slot reaches the same
     * dispatcher a keybind and a palette row do — there is no keyboard-side table of
     * supported actions to extend.
     */
    public void runLauncherTool(@NonNull String toolId) {
        if (com.termux.launcherctl.LauncherToolRegistry.isPaletteOnly(toolId)) {
            Logger.logWarn(LOG_TAG, "Keyboard tool " + toolId + " is palette-only");
            return;
        }
        TerminalActionDispatcher dispatcher = TerminalActionDispatcher.getInstance();
        TerminalKeyInspector inspector = TerminalKeyInspector.active();
        if (inspector != null)
            inspector.recordBinding(KeyValue.LAUNCHER_TOOL_PREFIX + toolId, toolId);
        JSONObject result = dispatcher.execute(toolId, new JSONObject());
        if (!result.optBoolean("ok", false))
            Logger.logWarn(LOG_TAG, "Keyboard tool " + toolId + " failed: "
                + result.optString("message"));
    }

    /** What to call the binding that just ran: its own label, else the action's title. */
    @NonNull
    private String bindingDisplayName(@NonNull TerminalKeyBindingResolver.Match match) {
        if (match.label != null && !match.label.isEmpty()) return match.label;
        LauncherToolRegistry.ToolMetadata tool =
            LauncherToolRegistry.getInstance().getTool(match.toolName);
        if (tool != null && tool.titleRes != 0) return mContext.getString(tool.titleRes);
        return match.toolName;
    }

    /** Runs every action of a resolved binding, in the order the config declared them. */
    private boolean runMatch(@NonNull TerminalKeyBindingResolver resolver,
                             @NonNull TerminalActionDispatcher dispatcher,
                             @NonNull TerminalKeyBindingResolver.Match match) {
        boolean handled = false;
        for (TerminalBindingConfig.Action action : match.actions) {
            if (action.type == TerminalBindingConfig.ActionType.PUSH_MODE) {
                handled |= resolver.pushMode(action.value);
                continue;
            }
            if (action.type == TerminalBindingConfig.ActionType.POP_MODE) {
                handled |= resolver.popMode();
                continue;
            }
            if (action.type == TerminalBindingConfig.ActionType.SEND_TEXT) {
                TerminalSession session = mHost.currentSession();
                if (session == null) {
                    Logger.logWarn(LOG_TAG, "Binding " + match.stroke + " cannot send text: no session");
                } else {
                    session.write(action.value);
                }
                handled = true;
                continue;
            }
            if (action.type == TerminalBindingConfig.ActionType.SEND_KEY) {
                TerminalSession session = mHost.currentSession();
                // The Fast engine's library encoder writes the key itself; Standard goes on to the Java one.
                if (session != null && TerminalBindingKeyEncoder.sendOnLibrary(action.value, session.getEmulator()) >= 0) {
                    handled = true;
                    continue;
                }
                String encoded = session == null ? null
                    : TerminalBindingKeyEncoder.encode(action.value, session.getEmulator());
                if (encoded == null) {
                    Logger.logWarn(LOG_TAG, "Binding " + match.stroke
                        + " cannot encode send-key " + action.value);
                } else {
                    session.write(encoded);
                }
                handled = true;
                continue;
            }

            if (com.termux.launcherctl.LauncherToolRegistry.isPaletteOnly(action.value)) {
                Logger.logWarn(LOG_TAG, "Binding " + match.stroke + " -> " + action.value
                    + " is palette-only");
                continue;
            }
            JSONObject arguments = mergeArguments(action.arguments, match.arguments);
            JSONObject result = dispatcher.execute(action.value, arguments);
            if (!result.optBoolean("ok", false)) {
                String message = result.optString("message");
                Logger.logWarn(LOG_TAG, "Binding " + match.stroke + " -> " + action.value
                    + " failed: " + message);
                // Say so on screen too: a swallowed stroke that logs and shows nothing is how a
                // broken binding passes for an unbound one.
                AppNotice.refusal(mContext, mContext.getString(R.string.terminal_key_binding_failed,
                    TerminalKeyBindingResolver.displaySequence(match.stroke),
                    message.isEmpty() ? action.value : message));
                handled = true;
                continue;
            }
            handled |= result.optBoolean("handled", true);
        }
        return handled;
    }

    /** Arguments the stroke implies, overridden by the ones the config spelled out. */
    @NonNull
    private static JSONObject mergeArguments(@NonNull JSONObject configured,
                                             @NonNull JSONObject derived) {
        JSONObject result = new JSONObject();
        copyJson(derived, result);
        copyJson(configured, result);
        return result;
    }

    private static void copyJson(@NonNull JSONObject source, @NonNull JSONObject target) {
        Iterator<String> keys = source.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            try {
                target.put(key, source.get(key));
            } catch (Exception ignored) {
            }
        }
    }

    private void cancelPendingKeyChord() {
        TerminalKeyBindingResolver.getInstance().cancelPendingSequence();
        clearPendingKeyChordNotice();
    }

    private void clearPendingKeyChordNotice() {
        mKeyChordHandler.removeCallbacks(mKeyChordTimeout);
        AppNotice.clearSticky(mContext);
        if (mPendingSequencePrefix != null) {
            mPendingSequencePrefix = null;
            refreshKeybindHints();
        }
    }

    /**
     * Pushes what the hint slab should be documenting right now. A latched leader sequence wins
     * over a held Ctrl+Alt, since the sequence is the thing waiting for its next key; both are
     * dead while hardware shortcuts are turned off, because no stroke would fire.
     */
    private void refreshKeybindHints() {
        com.termux.app.leader.Leader.Held held = TerminalKeyBindingResolver.getInstance()
            .leader().held(mHardwareModifiers.isCtrlHeld(), mHardwareModifiers.isAltHeld(),
                mHardwareModifiers.isShiftHeld());
        String prefix = mPendingSequencePrefix != null ? mPendingSequencePrefix
            : (held != null ? held.prefix : null);
        if (prefix != null && mHost.properties().areHardwareKeyboardShortcutsDisabled())
            prefix = null;
        boolean shift = mPendingSequencePrefix != null || held == null
            ? mHardwareModifiers.isShiftHeld() : held.shift;
        mHost.setHardwareKeybindHintPrefix(prefix, shift);
    }

    private void refreshKeyModeUi(@NonNull TerminalKeyBindingResolver resolver) {
        mKeyChordHandler.removeCallbacks(mKeyModeTimeout);
        String mode = resolver.getCurrentMode();
        if (mode.isEmpty()) {
            AppNotice.clearSticky(mContext);
            return;
        }
        AppNotice.sticky(mContext, mContext.getString(R.string.terminal_key_mode_active, mode));
        long timeout = resolver.getCurrentModeTimeoutMillis();
        if (timeout > 0) mKeyChordHandler.postDelayed(mKeyModeTimeout, timeout);
    }

    private void expireKeyMode() {
        TerminalKeyBindingResolver resolver = TerminalKeyBindingResolver.getInstance();
        resolver.popCurrentModeOnTimeout();
        refreshKeyModeUi(resolver);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent e) {
        TerminalKeyInspector inspector = TerminalKeyInspector.active();
        if (inspector != null)
            inspector.recordEvent(e, false);
        if (mHardwareModifiers.track(e))
            refreshKeybindHints();
        // Swallow the release of a stroke a modal surface claimed on the way down: a release let
        // through on its own would reach the shell behind that surface.
        if (mHost.overlaysConsumeKeyUp(keyCode))
            return true;
        if (keyCode == mEditKeyUpPending && keyCode != 0) {
            mEditKeyUpPending = 0;
            return true;
        }
        // Back's release is never spent here, emulator or not: it goes on to the activity, whose
        // Back order closes what is open. Upstream finished the activity on a Back release with
        // no emulator; in a launcher that is a restart, and it ran ahead of the Back order.
        return handleVirtualKeys(keyCode, e, false);
    }

    /**
     * Handle dedicated volume buttons as virtual keys if applicable.
     */
    private boolean handleVirtualKeys(int keyCode, KeyEvent event, boolean down) {
        InputDevice inputDevice = event.getDevice();
        if (mHost.properties().areVirtualVolumeKeysDisabled()) {
            return false;
        } else if (inputDevice != null && inputDevice.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC) {
            // Do not steal dedicated buttons from a full external keyboard.
            return false;
        } else if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            mVirtualControlKeyDown = down;
            return true;
        } else if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            mVirtualFnKeyDown = down;
            return true;
        }
        return false;
    }

    @Override
    public boolean readControlKey() {
        return readExtraKeysSpecialButton(SpecialButton.CTRL) || mVirtualControlKeyDown;
    }

    @Override
    public boolean readAltKey() {
        return readExtraKeysSpecialButton(SpecialButton.ALT);
    }

    @Override
    public boolean readShiftKey() {
        return readExtraKeysSpecialButton(SpecialButton.SHIFT);
    }

    @Override
    public boolean readFnKey() {
        return readExtraKeysSpecialButton(SpecialButton.FN);
    }

    public boolean readExtraKeysSpecialButton(SpecialButton specialButton) {
        return mHost.extraKeyModifiers().read(specialButton, true);
    }

    /**
     * Where the long press that started this interaction landed, in screen coordinates.
     *
     * <p>The action menu opens at the finger, but it is not the long press that opens it: the press
     * starts text selection, and the menu arrives one step later from the selection toolbar's
     * More button, which carries no coordinates of its own. So the point is kept here.
     */
    @androidx.annotation.Nullable private PointF mLastLongPressOnScreen;

    @Override
    public boolean onLongPress(MotionEvent event) {
        mLastLongPressOnScreen = new PointF(event.getRawX(), event.getRawY());
        return false;
    }

    @Override
    public boolean onShowContextMenu(TerminalView view) {
        return mHost.showTerminalActionSheet(mLastLongPressOnScreen);
    }

    @Override
    public void onShowNotice(CharSequence text) {
        AppNotice.confirm(mContext, R.drawable.ic_rl_copy, text);
    }

    @Override
    public boolean isReadAloudAvailable() {
        return TaiReadAloud.isAvailable(mContext);
    }

    @Override
    public boolean isReadingAloud() {
        return TaiReadAloud.isSpeaking();
    }

    /**
     * Reads the selection with the voice model on the reading card, or stops the reading already
     * under way ("Stop reading", or an empty selection) and closes the card with it.
     */
    @Override
    public void onReadAloud(String text) {
        if (text == null || text.trim().isEmpty() || TaiReadAloud.isSpeaking()) {
            if (TaiReadAloud.isSpeaking()) TaiReadAloud.stop(mContext);
            mHost.closeReadAloudCard();
            return;
        }
        if (mHost.showReadAloudCard(text)) return;
        // No card to show: read without one, as before it existed.
        TaiReadAloud.toggle(mContext, text, error -> {
            if (error != null) AppNotice.show(mContext, error, true);
        });
    }

    @Override
    public boolean onCodePoint(final int codePoint, boolean ctrlDown, TerminalSession session) {
        TerminalKeyInspector inspector = TerminalKeyInspector.active();
        if (inspector != null)
            inspector.recordCodePoint(codePoint, ctrlDown);
        // The text twin of the onKeyDown chain, in the same order. A system IME commits ordinary
        // characters through the input connection without ever sending a key event, so this is the
        // only route by which typing reaches those surfaces from one.
        if (mHost.overlaysConsumeCodePoint(codePoint, ctrlDown))
            return true;
        if (mVirtualFnKeyDown) {
            int resultingKeyCode = -1;
            int resultingCodePoint = -1;
            boolean altDown = false;
            int lowerCase = Character.toLowerCase(codePoint);
            switch(lowerCase) {
                // Arrow keys.
                case 'w':
                    resultingKeyCode = KeyEvent.KEYCODE_DPAD_UP;
                    break;
                case 'a':
                    resultingKeyCode = KeyEvent.KEYCODE_DPAD_LEFT;
                    break;
                case 's':
                    resultingKeyCode = KeyEvent.KEYCODE_DPAD_DOWN;
                    break;
                case 'd':
                    resultingKeyCode = KeyEvent.KEYCODE_DPAD_RIGHT;
                    break;
                // Page up and down.
                case 'p':
                    resultingKeyCode = KeyEvent.KEYCODE_PAGE_UP;
                    break;
                case 'n':
                    resultingKeyCode = KeyEvent.KEYCODE_PAGE_DOWN;
                    break;
                // Some special keys:
                case 't':
                    resultingKeyCode = KeyEvent.KEYCODE_TAB;
                    break;
                case 'i':
                    resultingKeyCode = KeyEvent.KEYCODE_INSERT;
                    break;
                case 'h':
                    resultingCodePoint = '~';
                    break;
                // Special characters to input.
                case 'u':
                    resultingCodePoint = '_';
                    break;
                case 'l':
                    resultingCodePoint = '|';
                    break;
                // Function keys.
                case '1':
                case '2':
                case '3':
                case '4':
                case '5':
                case '6':
                case '7':
                case '8':
                case '9':
                    resultingKeyCode = (codePoint - '1') + KeyEvent.KEYCODE_F1;
                    break;
                case '0':
                    resultingKeyCode = KeyEvent.KEYCODE_F10;
                    break;
                // Other special keys.
                case 'e':
                    resultingCodePoint = /*Escape*/
                    27;
                    break;
                case '.':
                    resultingCodePoint = /*^.*/
                    28;
                    break;
                // alt+b, jumping backward in readline.
                case 'b':
                // alf+f, jumping forward in readline.
                case 'f':
                case // alt+x, common in emacs.
                'x':
                    resultingCodePoint = lowerCase;
                    altDown = true;
                    break;
                // Volume control.
                case 'v':
                    resultingCodePoint = -1;
                    AudioManager audio = (AudioManager) mContext.getSystemService(Context.AUDIO_SERVICE);
                    audio.adjustSuggestedStreamVolume(AudioManager.ADJUST_SAME, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI);
                    break;
                // Writing mode:
                case 'q':
                case 'k':
                    mHost.toggleTerminalToolbar();
                    // force disable fn key down to restore keyboard input into terminal view, fixes termux/termux-app#1420
                    mVirtualFnKeyDown = false;
                    break;
            }
            if (resultingKeyCode != -1) {
                TerminalEmulator term = session.getEmulator();
                // The Fast engine's library encoder takes the key; Standard writes the Java sequence.
                boolean sent = term.usesLibraryInputEncoders() && term.sendLibraryKey(
                    GhosttyKeys.fromAndroidKeyCode(resultingKeyCode), GhosttyKeys.ACTION_PRESS, 0, 0, 0, "", false) >= 0;
                if (!sent)
                    session.write(KeyHandler.getCode(resultingKeyCode, 0, term.isCursorKeysApplicationMode(), term.isKeypadApplicationMode()));
            } else if (resultingCodePoint != -1) {
                if (TerminalBindingKeyEncoder.sendCodePointOnLibrary(session.getEmulator(), resultingCodePoint, altDown) < 0)
                    session.writeCodePoint(altDown, resultingCodePoint);
            }
            return true;
        } else if (ctrlDown) {
            if (codePoint == 106 && /* Ctrl+j or \n */
            !session.isRunning()) {
                mTermuxTerminalSessionActivityClient.removeFinishedSession(session);
                return true;
            }
            List<KeyboardShortcut> shortcuts = mSessionShortcuts;
            if (shortcuts != null && !shortcuts.isEmpty()) {
                int codePointLowerCase = Character.toLowerCase(codePoint);
                for (int i = shortcuts.size() - 1; i >= 0; i--) {
                    KeyboardShortcut shortcut = shortcuts.get(i);
                    if (codePointLowerCase == shortcut.codePoint) {
                        switch(shortcut.shortcutAction) {
                            case TermuxPropertyConstants.ACTION_SHORTCUT_CREATE_SESSION:
                                if (!mHost.openNewTerminalOnHome(null))
                                    mTermuxTerminalSessionActivityClient.addNewSessionInPlace(false, null);
                                return true;
                            case TermuxPropertyConstants.ACTION_SHORTCUT_NEXT_SESSION:
                                mTermuxTerminalSessionActivityClient.switchToSession(true);
                                return true;
                            case TermuxPropertyConstants.ACTION_SHORTCUT_PREVIOUS_SESSION:
                                mTermuxTerminalSessionActivityClient.switchToSession(false);
                                return true;
                            case TermuxPropertyConstants.ACTION_SHORTCUT_RENAME_SESSION:
                                if (!mHost.isSplitPanesEnabled())
                                    mTermuxTerminalSessionActivityClient.promptCurrentPaneRename();
                                return true;
                        }
                    }
                }
            }
        }
        if (mSuggestionBarCallback != null && mHost.shouldProcessSuggestionBarCodePoint(codePoint, ctrlDown)) {
            char[] chars = Character.toChars(codePoint);
            if (chars.length == 1) {
                mSuggestionBarCallback.reloadSuggestionBar(chars[0]);
            }
        }
        return false;
    }

    /**
     * Set the terminal sessions shortcuts.
     */
    private void setSessionShortcuts() {
        mSessionShortcuts = new ArrayList<>();
        // The {@link TermuxPropertyConstants#MAP_SESSION_SHORTCUTS} stores the session shortcut key and action pair
        for (Map.Entry<String, Integer> entry : TermuxPropertyConstants.MAP_SESSION_SHORTCUTS.entrySet()) {
            // The mMap stores the code points for the session shortcuts while loading properties
            Integer codePoint = (Integer) mHost.properties().getInternalPropertyValue(entry.getKey(), true);
            // If codePoint is null, then session shortcut did not exist in properties or was invalid
            // as parsed by {@link #getCodePointForSessionShortcuts(String,String)}
            // If codePoint is not null, then get the action for the MAP_SESSION_SHORTCUTS key and
            // add the code point to sessionShortcuts
            if (codePoint != null)
                mSessionShortcuts.add(new KeyboardShortcut(codePoint, entry.getValue()));
        }
    }

    /**
     * A size set in Settings reaches an open pane here: the settings screen
     * runs in its own activity, so this resume is the first moment the change
     * can land, the way the other re-read policies do. Every pane on screen
     * is re-stamped, not just the focused one: a pane that zoomed keeps its
     * pinned size, the scratchpad keeps its own, and the rest follow the new
     * default.
     */
    public void applyGlobalFontSize() {
        if (!mHost.refreshPaneFontSizes()) {
            // No pane controller (compatibility mode): the single view follows the default.
            TerminalSession current = mHost.currentSession();
            if (current != null && TerminalPaneController.isScratchpadShellName(current.mSessionName))
                return;
            TerminalView view = mHost.focusedView();
            if (view == null) return;
            view.setTextSize(
                mHost.preferences().getFontSize());
        }
        mHost.requestFlushDockGeometryUpdate();
    }

    public void changeFontSize(boolean increase) {
        TerminalSession current = mHost.currentSession();
        boolean scratchpad = current != null && TerminalPaneController
            .isScratchpadShellName(current.mSessionName);
        if (scratchpad) {
            mHost.preferences().changeScratchpadFontSize(increase);
            TerminalView view = mHost.focusedView();
            if (view != null) view.setTextSize(
                mHost.preferences().getScratchpadFontSize());
        } else {
            // Zoom pins a per-pane size on the focused pane instead of moving the app-wide
            // default, so no other pane — in this window or any other — changes with it. Panes
            // that were never zoomed keep following the default from settings.
            int size = mHost.activePaneFontSize();
            if (size <= 0) size = mHost.preferences().getFontSize();
            size = mHost.preferences().stepFontSize(size, increase);
            if (!mHost.setActivePaneFontSize(size)) {
                // No pane controller (compatibility mode): the single view follows the default.
                mHost.preferences().setFontSize(size);
                TerminalView view = mHost.focusedView();
                if (view != null) view.setTextSize(size);
            }
        }
        mHost.requestFlushDockGeometryUpdate();
    }

    /**
     * The font toggle: the focused pane switches between its own size and the Compact size, and
     * the next tap restores the size it had ({@link FontCompactPolicy}).
     */
    public void toggleCompactFontSize() {
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs =
            mHost.preferences();
        int compact = FontCompactPolicy.compactSize(prefs.getStoredCompactFontSize(),
            prefs.getFontSize(), prefs.getMinFontSize(), prefs.getMaxFontSize());
        if (mHost.toggleActivePaneCompact(compact)) mHost.requestFlushDockGeometryUpdate();
    }

    /**
     * Called when user requests the soft keyboard to be toggled via "KEYBOARD" toggle button in
     * drawer or extra keys, or with ctrl+alt+k hardware keyboard shortcut.
     */
    public void onToggleSoftKeyboardRequest() {
        // On the Display place with mouse mode on, the keyboard and the touchpad share one frame:
        // this key swaps which of them holds it rather than taking the frame away.
        if (mHost.toggleDisplayFrameKeyboard()) return;
        // The keyboard key is the way back from "off": it turns the keyboard on and raises it.
        if (isKeyboardTurnedOff()) {
            setKeyboardTurnedOff(false);
            return;
        }
        if (isInAppKeyboardEnabled()) {
            mInAppKeyboardController.toggle(ToggleReason.KEYBOARD_ACTION);
            suppressSystemImeForInAppKeyboard();
            return;
        }
        // If soft keyboard toggle behaviour is enable/disabled
        if (mHost.properties().shouldEnableDisableSoftKeyboardOnToggle()) {
            // If soft keyboard is visible
            if (!mHost.areSoftKeyboardFlagsDisabled()) {
                Logger.logVerbose(LOG_TAG, "Disabling soft keyboard on toggle");
                mHost.preferences().setSoftKeyboardEnabled(false);
                mHost.disableSoftKeyboard(mHost.focusedView());
            } else {
                // Show with a delay, otherwise pressing keyboard toggle won't show the keyboard after
                // switching back from another app if keyboard was previously disabled by user.
                // Also request focus, since it wouldn't have been requested at startup by
                // setSoftKeyboardState if keyboard was disabled. #2112
                Logger.logVerbose(LOG_TAG, "Enabling soft keyboard on toggle");
                mHost.preferences().setSoftKeyboardEnabled(true);
                mHost.clearDisableSoftKeyboardFlags();
                if (mShowSoftKeyboardWithDelayOnce) {
                    mShowSoftKeyboardWithDelayOnce = false;
                    mHost.focusedView().postDelayed(getShowSoftKeyboardRunnable(),
                        KEYBOARD_TOGGLE_RETRY_DELAY_MS);
                    mHost.focusedView().requestFocus();
                } else
                    showSystemSoftKeyboard(mHost.focusedView());
            }
        } else // If soft keyboard toggle behaviour is show/hide
        {
            // If soft keyboard is disabled by user for Termux
            if (!mHost.preferences().isSoftKeyboardEnabled()) {
                Logger.logVerbose(LOG_TAG, "Maintaining disabled soft keyboard on toggle");
                mHost.disableSoftKeyboard(mHost.focusedView());
            } else {
                Logger.logVerbose(LOG_TAG, "Showing/Hiding soft keyboard on toggle");
                mHost.clearDisableSoftKeyboardFlags();
                mHost.onSystemImeRequested();
                KeyboardUtils.toggleSoftKeyboard(mContext);
            }
        }
    }

    public void setSoftKeyboardState(boolean isStartup, boolean isReloadTermuxProperties) {
        if (isInAppKeyboardEnabled()) {
            suppressSystemImeForInAppKeyboard();
            return;
        }
        boolean noShowKeyboard = false;
        // Requesting terminal view focus is necessary regardless of if soft keyboard is to be
        // disabled or hidden at startup, otherwise if hardware keyboard is attached and user
        // starts typing on hardware keyboard without tapping on the terminal first, then a colour
        // tint will be added to the terminal as highlight for the focussed view. Test with a light
        // theme. For android 8.+, the "defaultFocusHighlightEnabled" attribute is also set to false
        // in TerminalView layout to fix the issue.
        // If soft keyboard is disabled by user for Termux (check function docs for Termux behaviour info)
        if (isKeyboardTurnedOff() || KeyboardUtils.shouldSoftKeyboardBeDisabled(mContext, mHost.preferences().isSoftKeyboardEnabled(), mHost.preferences().isSoftKeyboardEnabledOnlyIfNoHardware())) {
            Logger.logVerbose(LOG_TAG, "Maintaining disabled soft keyboard");
            mHost.disableSoftKeyboard(mHost.focusedView());
            mHost.focusedView().requestFocus();
            noShowKeyboard = true;
            // Delay is only required if onCreate() is called like when Termux app is exited with
            // double back press, not when Termux app is switched back from another app and keyboard
            // toggle is pressed to enable keyboard
            if (isStartup && mHost.isOnResumeAfterOnCreate())
                mShowSoftKeyboardWithDelayOnce = true;
        } else {
            // Set flag to automatically push up TerminalView when keyboard is opened instead of showing over it
            mHost.setSoftInputModeAdjustResize();
            // Clear any previous flags to disable soft keyboard in case setting updated
            mHost.clearDisableSoftKeyboardFlags();
            // If soft keyboard is to be hidden on startup
            if (isStartup && mHost.properties().shouldSoftKeyboardBeHiddenOnStartup()) {
                Logger.logVerbose(LOG_TAG, "Hiding soft keyboard on startup");
                // Required to keep keyboard hidden when Termux app is switched back from another app
                mHost.setSoftKeyboardAlwaysHiddenFlags();
                KeyboardUtils.hideSoftKeyboard(mContext, mHost.focusedView());
                mHost.focusedView().requestFocus();
                noShowKeyboard = true;
                // Required to keep keyboard hidden on app startup
                mShowSoftKeyboardIgnoreOnce = true;
            }
        }
        mHost.focusedView().setOnFocusChangeListener(mTerminalFocusChangeListener);
        // A resume with no keyboard to bring back (none was up when the user left, or a transient
        // field's went down with the leave) takes the focus without the keyboard.
        if (isStartup && !noShowKeyboard && !mHost.showsSystemImeOnResume()) {
            TerminalView view = mHost.focusedView();
            if (view != null && !view.hasFocus()) {
                // The focus change would post the keyboard's show: it is skipped once.
                mShowSoftKeyboardIgnoreOnce = true;
                view.requestFocus();
                if (!view.hasFocus()) mShowSoftKeyboardIgnoreOnce = false;
            }
            noShowKeyboard = true;
        }
        // Do not force show soft keyboard if termux-reload-settings command was run with hardware keyboard
        // or soft keyboard is to be hidden or is disabled
        if (!isReloadTermuxProperties && !noShowKeyboard) {
            // Request focus for TerminalView
            // Also show the keyboard, since onFocusChange will not be called if TerminalView already
            // had focus on startup to show the keyboard, like when opening url with context menu
            // "Select URL" long press and returning to Termux app with back button. This
            // will also show keyboard even if it was closed before opening url. #2111
            Logger.logVerbose(LOG_TAG, "Requesting TerminalView focus and showing soft keyboard");
            mHost.focusedView().requestFocus();
            if (mHost.shouldDelaySoftKeyboardShowOnResume()) {
                mHost.focusedView().postDelayed(getShowSoftKeyboardRunnable(),
                    KEYBOARD_RESUME_FIRST_RETRY_DELAY_MS);
                mHost.focusedView().postDelayed(getShowSoftKeyboardRunnable(),
                    KEYBOARD_RESUME_SECOND_RETRY_DELAY_MS);
            } else {
                showSystemSoftKeyboard(mHost.focusedView());
                mHost.focusedView().postDelayed(getShowSoftKeyboardRunnable(),
                    KEYBOARD_STANDARD_RETRY_DELAY_MS);
            }
        }
    }

    private void onTerminalFocusChanged(View view, boolean hasFocus) {
        // Force show soft keyboard if TerminalView or toolbar text input view has
        // focus and close it if they don't.
        boolean textInputViewHasFocus = false;
        final EditText textInputView = mHost.toolbarTextInput();
        if (textInputView != null)
            textInputViewHasFocus = textInputView.hasFocus();
        if (textInputViewHasFocus) {
            if (mShowSoftKeyboardIgnoreOnce) {
                mShowSoftKeyboardIgnoreOnce = false;
                return;
            }
            Logger.logVerbose(LOG_TAG, "Showing soft keyboard for toolbar text input on focus change");
            showSystemSoftKeyboard(textInputView);
            return;
        }
        if (hasFocus) {
            if (mShowSoftKeyboardIgnoreOnce) {
                mShowSoftKeyboardIgnoreOnce = false;
                return;
            }
            Logger.logVerbose(LOG_TAG, "Showing soft keyboard on focus change");
        } else {
            Logger.logVerbose(LOG_TAG, "Hiding soft keyboard on focus change");
        }
        mHost.setSoftKeyboardVisibility(getShowSoftKeyboardRunnable(), mHost.focusedView(),
            hasFocus);
    }

    /** Drops a keyboard show still posted (a focus change's, a resume's retries). */
    public void cancelPendingSoftKeyboardShow() {
        TerminalView view = mHost.focusedView();
        if (mShowSoftKeyboardRunnable != null && view != null) {
            view.removeCallbacks(mShowSoftKeyboardRunnable);
        }
    }

    private Runnable getShowSoftKeyboardRunnable() {
        if (mShowSoftKeyboardRunnable == null) {
            mShowSoftKeyboardRunnable = () -> {
                // A runnable posted before embedded mode was enabled must never leak the system IME.
                if (isInAppKeyboardEnabled()) {
                    suppressSystemImeForInAppKeyboard();
                    return;
                }
                showSystemSoftKeyboard(mHost.focusedView());
            };
        }
        return mShowSoftKeyboardRunnable;
    }

    private void showSystemSoftKeyboard(@NonNull View target) {
        mHost.onSystemImeRequested();
        KeyboardUtils.showSoftKeyboard(mContext, target);
    }

    /** Whether the user switched the keyboard off, from the palette or its extra key. */
    public boolean isKeyboardTurnedOff() {
        TermuxAppSharedPreferences preferences = mHost.preferences();
        return preferences != null && preferences.isKeyboardTurnedOff();
    }

    /**
     * Flips the keyboard off or on, answering whether it is now on. Off holds whichever keyboard
     * is in use down until it is turned on again; a tap on the terminal no longer raises it.
     */
    public boolean toggleKeyboardTurnedOff() {
        boolean off = !isKeyboardTurnedOff();
        setKeyboardTurnedOff(off);
        AppNotice.show(mContext, R.drawable.ic_rl_keyboard, mContext.getString(off
            ? R.string.notice_keyboard_turned_off : R.string.notice_keyboard_turned_on), false);
        return !off;
    }

    private void setKeyboardTurnedOff(boolean off) {
        if (isInAppKeyboardEnabled()) {
            mInAppKeyboardController.setTurnedOff(off);
            suppressSystemImeForInAppKeyboard();
            return;
        }
        mHost.preferences().setKeyboardTurnedOff(off);
        View view = mHost.focusedView();
        if (view == null) return;
        if (off) {
            mHost.disableSoftKeyboard(view);
        } else {
            mHost.clearDisableSoftKeyboardFlags();
            // Android's keyboard switched off in Settings stays off; this only undoes our own.
            if (mHost.preferences().isSoftKeyboardEnabled()) {
                view.requestFocus();
                showSystemSoftKeyboard(view);
            }
        }
    }

    private boolean isInAppKeyboardEnabled() {
        return mInAppKeyboardController != null && mInAppKeyboardController.isEnabled();
    }

    private void suppressSystemImeForInAppKeyboard() {
        TermuxInAppKeyboard controller = mInAppKeyboardController;
        if (controller == null || !controller.isEnabled())
            return;

        if (mShowSoftKeyboardRunnable != null)
            mHost.focusedView().removeCallbacks(mShowSoftKeyboardRunnable);
        mShowSoftKeyboardIgnoreOnce = false;
        mShowSoftKeyboardWithDelayOnce = false;

        // The controller applies the same policy for lifecycle calls made directly by WP4.
        controller.suppressSystemIme();
    }

    public void setTerminalCursorBlinkerState(boolean start) {
        if (start) {
            // If set/update the cursor blinking rate is successful, then enable cursor blinker
            if (mHost.focusedView().setTerminalCursorBlinkerRate(mHost.properties().getTerminalCursorBlinkRate()))
                mHost.focusedView().setTerminalCursorBlinkerState(true, true);
            else
                Logger.logError(LOG_TAG, "Failed to start cursor blinker");
        } else {
            // Disable cursor blinker
            mHost.focusedView().setTerminalCursorBlinkerState(false, true);
        }
    }

    public void shareSessionTranscript() {
        TerminalSession session = mHost.currentSession();
        if (session == null)
            return;
        String transcriptText = ShellUtils.getTerminalSessionTranscriptText(session, false, true);
        if (transcriptText == null)
            return;
        // See https://github.com/termux/termux-app/issues/1166.
        transcriptText = DataUtils.getTruncatedCommandOutput(transcriptText, DataUtils.TRANSACTION_SIZE_LIMIT_IN_BYTES, false, true, false).trim();
        ShareUtils.shareText(mContext, mContext.getString(R.string.title_share_transcript), transcriptText, mContext.getString(R.string.title_share_transcript_with));
    }

    public void shareSelectedText() {
        String selectedText = mHost.focusedView().getStoredSelectedText();
        if (DataUtils.isNullOrEmpty(selectedText))
            return;
        ShareUtils.shareText(mContext, mContext.getString(R.string.title_share_selected_text), selectedText, mContext.getString(R.string.title_share_selected_text_with));
    }

    /**
     * The URI schemes an OSC 8 hyperlink may be handed to another app with. Anything else - and in
     * particular {@code file:}, which either leaks an app private path or throws
     * {@code FileUriExposedException} - can only be copied to the clipboard.
     */
    private static final Set<String> OPENABLE_HYPERLINK_SCHEMES = new HashSet<>(Arrays.asList(
        "http", "https", "mailto", "tel", "sms", "geo", "ftp", "ftps"));

    /**
     * Where the link strip's bottom edge should land: one text row above the tap, so the strip
     * sits over the line above and the tapped link itself stays visible under it.
     */
    @Nullable
    private PointF linkStripAnchor(@NonNull MotionEvent e) {
        TerminalView view = mHost.focusedView();
        if (view == null) return null;
        int[] onScreen = new int[2];
        view.getLocationOnScreen(onScreen);
        return new PointF(onScreen[0] + e.getX(),
            onScreen[1] + e.getY() - view.getFontLineSpacing());
    }

    /**
     * Ask what to do with a tapped link. A thin two-action strip above the tapped line rather than
     * a page: an outside tap is the cancel, and the transcript — including the link itself — stays
     * readable behind it, which is also what shows what is about to be opened. An OSC 8 target is
     * chosen by the program and need not resemble the text that was tapped, so it is never opened
     * unasked; a plain address gets the same strip so one tap means one thing.
     */
    private void showLinkStrip(String uri, @Nullable PointF anchor) {
        String scheme = Uri.parse(uri).getScheme();
        boolean openable = scheme != null && OPENABLE_HYPERLINK_SCHEMES.contains(scheme.toLowerCase(Locale.ROOT));
        TerminalSheetController sheet = mHost.sheetController();
        LinearLayout strip = new LinearLayout(mContext);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(android.view.Gravity.CENTER_VERTICAL);
        addLinkStripAction(strip, mContext.getString(R.string.action_hyperlink_copy), () -> {
            sheet.dismiss();
            ShareUtils.copyTextToClipboard(mContext, uri,
                mContext.getString(R.string.msg_select_url_copied_to_clipboard));
            ClipboardHistory.get(mContext).record(uri);
        });
        if (openable) {
            addLinkStripAction(strip, mContext.getString(R.string.action_hyperlink_open),
                () -> {
                    sheet.dismiss();
                    ShareUtils.openUrl(mContext, uri);
                });
        }
        sheet.show("", strip, false, null, null, false,
            TerminalSheetController.Placement.stripAbove(anchor));
    }

    private void addLinkStripAction(@NonNull LinearLayout strip, @NonNull CharSequence label,
                                         @NonNull Runnable action) {
        int density = Math.round(mContext.getResources().getDisplayMetrics().density);
        TextView button = new TextView(mContext);
        button.setText(label);
        button.setTextSize(14f);
        button.setTypeface(null, android.graphics.Typeface.BOLD);
        // Material text-button ink: the accent says "action", which the borderless pill no longer
        // says with an outline.
        button.setTextColor(com.google.android.material.color.MaterialColors.getColor(mContext,
            androidx.appcompat.R.attr.colorPrimary, button.getCurrentTextColor()));
        button.setSingleLine(true);
        button.setGravity(android.view.Gravity.CENTER);
        // The 40dp is the strip's whole height budget: a thinner row than this stops being tappable.
        button.setMinHeight(40 * density);
        button.setPadding(14 * density, 0, 14 * density, 0);
        button.setOnClickListener(v -> action.run());
        strip.addView(button, new LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    public void showUrlSelection() {
        TerminalSession session = mHost.currentSession();
        if (session == null)
            return;
        TerminalEmulator emulator = session.getEmulator();
        if (emulator == null)
            return;
        com.termux.terminal.TerminalContent screen = emulator.getContent();
        LinkedHashSet<CharSequence> urlSet = new LinkedHashSet<>();
        for (UrlDetector.UrlSpan span : UrlDetector.find(screen, -screen.historyRows(), emulator.mRows - 1))
            urlSet.add(span.url);
        TerminalSheetController sheet = mHost.sheetController();
        String title = mContext.getString(R.string.action_select_url);
        if (urlSet.isEmpty()) {
            LinearLayout notice = TerminalSheetViews.body(mContext);
            TerminalSheetViews.addMessage(notice,
                mContext.getString(R.string.title_select_url_none_found));
            sheet.show(title, notice);
            return;
        }
        final CharSequence[] urls = urlSet.toArray(new CharSequence[0]);
        // Latest first.
        Collections.reverse(Arrays.asList(urls));
        LinearLayout body = TerminalSheetViews.body(mContext);
        // The instruction was the dialog's title; on a card it is the message, because the title
        // line is a single ellipsized row and this sentence is what tells the two gestures apart.
        TerminalSheetViews.addMessage(body, mContext.getString(R.string.title_select_url_dialog));
        for (CharSequence entry : urls) {
            final String url = entry.toString();
            // Tap copies, long press opens — the same split the list dialog had.
            TextView row = TerminalSheetViews.addMenuRow(body, url, () -> {
                sheet.dismiss();
                ShareUtils.copyTextToClipboard(mContext, url,
                    mContext.getString(R.string.msg_select_url_copied_to_clipboard));
                ClipboardHistory.get(mContext).record(url);
            });
            row.setOnLongClickListener(view -> {
                sheet.dismiss();
                ShareUtils.openUrl(mContext, url);
                return true;
            });
        }
        sheet.show(title, TerminalSheetViews.wrapScrolling(body));
    }

    /** Show the keyboard-addressable URL/path/hash/line-reference hint picker. */
    public void showHintsOverlay() {
        TerminalSession session = mHost.currentSession();
        if (session == null) return;
        String text = ShellUtils.getTerminalSessionTranscriptText(session, true, true);
        mHost.showHintsOverlay(text == null ? "" : text);
    }

    /**
     * Scrollback search: the strip above the dock, which leaves the transcript on screen with its
     * matches lit. It falls back to {@link #showScrollbackSearchFallback()} by itself when there is
     * no keyboard to type a query with.
     */
    public void showScrollbackSearch() {
        mHost.beginScrollbackFind();
    }

    /** The compact sheet search, for when no keyboard can be raised to type into the strip. */
    public void showScrollbackSearchFallback() {
        TerminalView view = mHost.focusedView();
        if (view != null) mHost.showScrollbackSearchOverlay(view);
    }

    public void reportIssueFromTranscript() {
        TerminalSession session = mHost.currentSession();
        if (session == null)
            return;
        final String transcriptText = ShellUtils.getTerminalSessionTranscriptText(session, false, true);
        if (transcriptText == null) return;

        MessageDialogUtils.showMessage(mContext, TermuxConstants.TERMUX_LAUNCHER_APP_DISPLAY_NAME + " Report Issue",
            mContext.getString(R.string.msg_add_termux_debug_info),
            mContext.getString(com.termux.shared.R.string.action_yes), (dialog, which) -> reportIssueFromTranscript(transcriptText, true),
            mContext.getString(com.termux.shared.R.string.action_no), (dialog, which) -> reportIssueFromTranscript(transcriptText, false),
            null);
    }

    private void reportIssueFromTranscript(String transcriptText, boolean addTermuxDebugInfo) {
        com.termux.app.notice.AppNotice.show(mContext, mContext.getString(R.string.msg_generating_report), true);
        REPORT_EXECUTOR.execute(() -> {
            StringBuilder reportString = new StringBuilder();
            String title = TermuxConstants.TERMUX_LAUNCHER_APP_DISPLAY_NAME + " Report Issue";
            reportString.append("## Transcript\n");
            reportString.append("\n").append(MarkdownUtils.getMarkdownCodeForString(transcriptText, true));
            reportString.append("\n##\n");
            if (addTermuxDebugInfo) {
                reportString.append("\n\n").append(TermuxUtils.getAppInfoMarkdownString(mContext, TermuxUtils.AppInfoMode.TERMUX_AND_PLUGIN_PACKAGES));
            } else {
                reportString.append("\n\n").append(TermuxUtils.getAppInfoMarkdownString(mContext, TermuxUtils.AppInfoMode.TERMUX_PACKAGE));
            }
            reportString.append("\n\n").append(AndroidUtils.getDeviceInfoMarkdownString(mContext, true));
            if (TermuxBootstrap.isAppPackageManagerAPT()) {
                String termuxAptInfo = TermuxUtils.geAPTInfoMarkdownString(mContext);
                if (termuxAptInfo != null)
                    reportString.append("\n\n").append(termuxAptInfo);
            }
            if (addTermuxDebugInfo) {
                String termuxDebugInfo = TermuxUtils.getTermuxDebugMarkdownString(mContext);
                if (termuxDebugInfo != null)
                    reportString.append("\n\n").append(termuxDebugInfo);
            }
            String userActionName = UserAction.REPORT_ISSUE_FROM_TRANSCRIPT.getName();
            ReportInfo reportInfo = new ReportInfo(userActionName, TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY_NAME, title);
            reportInfo.setReportString(reportString.toString());
            reportInfo.setReportStringSuffix("\n\n" + TermuxUtils.getReportIssueMarkdownString(mContext));
            reportInfo.setReportSaveFileLabelAndPath(userActionName, Environment.getExternalStorageDirectory() + "/" + FileUtils.sanitizeFileName(TermuxConstants.TERMUX_APP_NAME + "-" + userActionName + ".log", true, true));
            mHost.runOnUiThread(() -> ReportActivity.startReportActivity(mContext, reportInfo));
        });
    }

    /**
     * A hardware keyboard's Ctrl+Shift+C and Ctrl+Shift+V copy the selection and paste, as Linux
     * terminals do ({@link EditKeyPolicy}); plain Ctrl+C is left to the program.
     */
    private boolean handleHardwareEditKey(int keyCode, @Nullable KeyEvent e) {
        if (e == null || e.getDeviceId() == KeyCharacterMap.VIRTUAL_KEYBOARD) return false;
        FieldKeys.Edit edit = EditKeyPolicy.terminalHardwareEdit(keyCode, e.isCtrlPressed(),
            e.isShiftPressed(), e.isAltPressed());
        if (edit == FieldKeys.Edit.NONE) return false;
        // A binding the user gave this chord wins over the terminal's own meaning for it, and so
        // does a leader that starts with it (a Custom Ctrl+Shift+C prefix) or a pending sequence.
        if (TerminalKeyBindingResolver.getInstance().claims(e,
            TerminalActionDispatcher.getInstance().actionContext()))
            return false;
        mEditKeyUpPending = keyCode;
        if (edit == FieldKeys.Edit.PASTE) {
            doPaste();
            return true;
        }
        TerminalView view = mHost.focusedView();
        // The press ended the selection before it got here; the view kept what it held.
        String selected = view == null ? null : view.getSelectedTextAtKeyDown();
        if (selected == null || selected.isEmpty())
            selected = view == null ? null : view.getSelectedText();
        if (selected == null || selected.isEmpty())
            selected = view == null ? null : view.getStoredSelectedText();
        if (selected != null && !selected.isEmpty())
            ClipboardHistory.copy(mContext, selected);
        return true;
    }

    /** The key whose press a hardware edit chord took, until its release is taken too; 0 for none. */
    private int mEditKeyUpPending;

    /** Ctrl+Alt+V, the palette's and the local API's {@code clipboard.paste}: into the current pane. */
    public void doPaste() {
        TerminalSession session = mHost.currentSession();
        if (session == null)
            return;
        if (!session.isRunning())
            return;
        TerminalEmulator emulator = session.getEmulator();
        if (emulator != null)
            mTermuxTerminalSessionActivityClient.pasteClipboard(emulator);
    }

    /** A middle click or the accessibility paste on {@code view}: into that pane. */
    @Override
    public void onPasteRequest(TerminalView view) {
        if (view.mEmulator != null)
            mTermuxTerminalSessionActivityClient.pasteClipboard(view.mEmulator);
    }

    /** A picture the system keyboard inserted: pasted the way a picture on the clipboard is. */
    @Override
    public boolean onCommitContent(TerminalView view, Uri uri, String mime, Runnable release) {
        if (view.mEmulator == null)
            return false;
        mTermuxTerminalSessionActivityClient.pasteContent(view.mEmulator, uri, mime, release);
        return true;
    }
}
