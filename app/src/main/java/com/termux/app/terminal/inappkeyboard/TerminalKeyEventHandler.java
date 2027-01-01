package com.termux.app.terminal.inappkeyboard;

import android.os.Handler;
import android.os.Message;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.Supplier;

import juloo.keyboard2.Config;
import juloo.keyboard2.KeyModifier;
import juloo.keyboard2.KeyValue;
import juloo.keyboard2.Pointers;

/** Translates already-modified embedded-keyboard values into terminal operations. */
public final class TerminalKeyEventHandler implements Config.IKeyEventHandler {

    static final long MACRO_DELAY_MS = 1000L / 30L;
    static final int MAX_MACRO_DEPTH = 8;
    static final int MAX_EXPANDED_MACRO_KEYS = 256;

    // Android marks virtual keyboards by device id; there is no SOURCE_VIRTUAL input-source bit.
    private static final int VIRTUAL_KEY_SOURCE = InputDevice.SOURCE_KEYBOARD;

    private final TerminalSink mTerminalSink;
    private final HostActions mHostActions;
    private final Handler mMainHandler;

    private TerminalModifiers mModifiers = TerminalModifiers.NONE;
    private MacroTask mMacroTask;
    private boolean mLoggedSelectionSlider;
    private KeyValueInterceptor mInterceptor;

    public TerminalKeyEventHandler(Supplier<TerminalView> terminalView,
                                   Supplier<TerminalSession> currentSession,
                                   HostActions hostActions,
                                   Handler mainHandler) {
        this(new ViewTerminalSink(terminalView, currentSession), hostActions, mainHandler);
    }

    TerminalKeyEventHandler(TerminalSink terminalSink, HostActions hostActions, Handler mainHandler) {
        mTerminalSink = Objects.requireNonNull(terminalSink, "terminalSink");
        mHostActions = Objects.requireNonNull(hostActions, "hostActions");
        mMainHandler = Objects.requireNonNull(mainHandler, "mainHandler");
    }

    @Override
    public void key_down(KeyValue value, boolean isSwipe) {
        // Only a new press of Enter itself ends the claim of an Enter that opened a terminal; a
        // second finger on another key leaves it be.
        if (value != null && (isEnterKey(value)))
            mEnterClaimedUntil = 0;
        // Pointers legitimately delivers null for valueless gestures (e.g. a swipe that
        // resolves to an empty corner); upstream's handler tolerates null the same way.
        if (value == null)
            return;
        if (value.getKind() != KeyValue.Kind.Slider)
            return;
        // The slider's first tick is offered to the interceptor like every later one, or the
        // display's text field would move by the rest of the swipe while the shell behind it
        // took the first step.
        KeyValueInterceptor interceptor = mInterceptor;
        if (interceptor != null && interceptor.interceptKeyValue(
            KeyValue.sliderKey(value.getSlider(), 1),
            mModifiers.isCtrl(), mModifiers.isAlt(), mModifiers.isShift()))
            return;
        dispatchSlider(value.getSlider(), 1, mModifiers, true);
    }

    @Override
    public void key_up(KeyValue value, Pointers.Modifiers modifiers) {
        if (value == null)
            return;
        com.termux.terminal.LatencyProbe.commit();
        com.termux.app.terminal.InputQuiet.noteKey();
        dispatch(value, TerminalModifiers.from(modifiers));
    }

    @Override
    public void mods_changed(Pointers.Modifiers modifiers) {
        mModifiers = TerminalModifiers.from(modifiers);
        mHostActions.onKeyboardModifiersChanged(mModifiers);
    }

    @Override
    public void leader_held(boolean held) {
        mHostActions.onTrmxKeyHeld(held);
    }

    @Override
    public void suggestion_entered(String text) {
        mHostActions.onSuggestionEntered(text);
    }

    /**
     * Claims resolved key values before they reach the terminal.
     *
     * <p>This is how an in-activity overlay — the command palette — types from the in-app
     * keyboard without the system IME: the keyboard's own pipeline stays intact and the
     * overlay only decides, per value, whether the terminal ever sees it.
     *
     * <p>The keyboard's own keys ({@link FieldKeys#isKeyboardOwned}) are not offered from the
     * keyboard's keys: they act on the keyboard whatever has it. A text field edits by
     * {@link FieldKeys}' rule, through {@link FieldEditor} unless it is a real {@code EditText}.
     */
    public interface KeyValueInterceptor {

        /** @return true when the value was consumed and must not reach the terminal. */
        boolean interceptKeyValue(@NonNull KeyValue value, boolean ctrl, boolean alt, boolean shift);

        /**
         * Whether a Ctrl/Alt chord (or the next stroke of a pending sequence) is offered to the
         * user's key bindings before this interceptor sees it. A surface that needs the raw
         * chord, such as binding capture or X11 forwarding, answers false.
         */
        default boolean yieldsToBindings() {
            return true;
        }

        /**
         * {@link #yieldsToBindings()} for one chord, as the key event the bindings would read: a
         * surface that keeps the raw chords (an app window) still yields the strokes that are the
         * launcher's.
         */
        default boolean yieldsToBindings(@NonNull KeyEvent chord) {
            return yieldsToBindings();
        }
    }

    /** Installs the overlay interceptor, or clears it with {@code null}. */
    public void setKeyValueInterceptor(@Nullable KeyValueInterceptor interceptor) {
        mInterceptor = interceptor;
    }

    /**
     * Act on one value as though a key of the keyboard had produced it, held modifiers and all:
     * the interceptor gets first refusal, then the terminal. It is how a control outside the
     * keyboard — the extra-keys row's paste key — lands where the keyboard's own key would.
     */
    public void dispatchKeyValue(@NonNull KeyValue value) {
        dispatch(value, mModifiers);
    }

    /**
     * {@link #dispatchKeyValue(KeyValue)} with Ctrl added to the held modifiers when {@code ctrl}:
     * the "c" character key under Ctrl is exactly what the keyboard sends for Ctrl+C, so a spoken
     * "control c" takes the same route through the interceptor and the terminal.
     */
    public void dispatchKeyValue(@NonNull KeyValue value, boolean ctrl) {
        dispatch(value, ctrl ? mModifiers.withCtrl() : mModifiers);
    }

    /**
     * Offer a value to whatever is intercepting typing — the Display place, an overlay — and
     * say whether it was claimed. Nothing reaches the terminal from here: a caller with its own
     * terminal path (the extra-keys column, voice typing) keeps it for the unclaimed case.
     *
     * <p>The keyboard's own keys ({@link FieldKeys#isKeyboardOwned}) are never offered: they act on
     * the keyboard here, as from its own keys, and count as taken.
     */
    public boolean offerToInterceptor(@NonNull KeyValue value, boolean ctrl, boolean alt,
                                      boolean shift) {
        if (FieldKeys.isKeyboardOwned(value)) {
            dispatch(value, mModifiers);
            return true;
        }
        KeyValueInterceptor interceptor = mInterceptor;
        return interceptor != null && interceptor.interceptKeyValue(value, ctrl, alt, shift);
    }

    /** Cancel asynchronous macro output, for hide, detach, layout, or session lifecycle changes. */
    public void cancelPendingMacros() {
        MacroTask task = mMacroTask;
        if (task == null)
            return;
        task.mCancelled = true;
        mMainHandler.removeCallbacksAndMessages(task.mToken);
        mMacroTask = null;
    }

    /** Clear all handler-owned state when the keyboard input pipeline is reset. */
    public void resetInputState() {
        cancelPendingMacros();
        mModifiers = TerminalModifiers.NONE;
        mHostActions.onKeyboardModifiersChanged(mModifiers);
        mHostActions.setComposePending(false);
    }

    TerminalModifiers currentModifiers() {
        return mModifiers;
    }

    /**
     * Offer a Ctrl/Alt chord, or any stroke continuing a pending sequence, to the user's key
     * bindings. Plain keys are not offered, so letters still type into a search or palette.
     */
    private boolean offerToBindings(KeyValue value, TerminalModifiers modifiers,
                                    KeyValueInterceptor interceptor) {
        boolean chord = modifiers.isCtrl() || modifiers.isAlt();
        if (!chord && !mHostActions.isBindingSequencePending())
            return false;
        int keyCode;
        TerminalModifiers stroke = modifiers;
        switch (value.getKind()) {
            case Char: {
                char c = value.getChar();
                if (c == '?') {
                    keyCode = KeyEvent.KEYCODE_SLASH;
                    stroke = modifiers.withShift();
                    break;
                }
                Integer code = com.termux.app.terminal.TerminalKeyBindingResolver.keyCodeForToken(
                    com.termux.app.terminal.TerminalKeyBindingResolver.tokenForChar(c));
                if (code == null)
                    return false;
                keyCode = code;
                if (Character.isUpperCase(c))
                    stroke = modifiers.withShift();
                break;
            }
            case Keyevent:
                keyCode = value.getKeyevent();
                break;
            case Editing:
                // The space bar and Backspace are editing keys on this keyboard, but to a binding
                // they are the Space and Backspace strokes (a pending Ctrl+B, Space, P).
                if (value.getEditing() == KeyValue.Editing.SPACE_BAR)
                    keyCode = KeyEvent.KEYCODE_SPACE;
                else if (value.getEditing() == KeyValue.Editing.BACKSPACE)
                    keyCode = KeyEvent.KEYCODE_DEL;
                else
                    return false;
                break;
            default:
                return false;
        }
        long now = SystemClock.uptimeMillis();
        KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0,
            stroke.toKeyEventMetaState(), KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0,
            VIRTUAL_KEY_SOURCE);
        if (interceptor != null && !interceptor.yieldsToBindings(down))
            return false;
        return mHostActions.offerBindingChord(down);
    }

    /**
     * A key under the Trmx key goes to the leader's bindings first: the key a cap types becomes
     * the key event the resolver reads, with Shift kept and the leader's own modifiers left out.
     * True when a binding took it. A key nothing is bound to, and values that are not keys (the
     * keyboard's own events, launcher tools), return false and act as they always do, without the
     * Trmx key.
     */
    private boolean offerToLeader(KeyValue value, TerminalModifiers modifiers) {
        int keyCode;
        TerminalModifiers stroke = modifiers;
        switch (value.getKind()) {
            case Char: {
                char c = value.getChar();
                if (c == '?') {
                    keyCode = KeyEvent.KEYCODE_SLASH;
                    stroke = modifiers.withShift();
                    break;
                }
                Integer code = com.termux.app.terminal.TerminalKeyBindingResolver.keyCodeForToken(
                    com.termux.app.terminal.TerminalKeyBindingResolver.tokenForChar(c));
                keyCode = code == null ? KeyEvent.KEYCODE_UNKNOWN : code;
                if (Character.isUpperCase(c))
                    stroke = modifiers.withShift();
                break;
            }
            case Keyevent:
                keyCode = value.getKeyevent();
                break;
            case Editing:
                if (value.getEditing() == KeyValue.Editing.SPACE_BAR)
                    keyCode = KeyEvent.KEYCODE_SPACE;
                else if (value.getEditing() == KeyValue.Editing.BACKSPACE)
                    keyCode = KeyEvent.KEYCODE_DEL;
                else
                    return false;
                break;
            case String:
                keyCode = KeyEvent.KEYCODE_UNKNOWN;
                break;
            case Event:
                if (value.getEvent() != KeyValue.Event.ACTION)
                    return false;
                keyCode = KeyEvent.KEYCODE_ENTER;
                break;
            default:
                return false;
        }
        int metaState = stroke.isShift() ? KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON : 0;
        long now = SystemClock.uptimeMillis();
        return mHostActions.offerLeaderKey(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0,
            metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, VIRTUAL_KEY_SOURCE));
    }

    private void dispatch(KeyValue value, TerminalModifiers modifiers) {
        KeyValueInterceptor interceptor = mInterceptor;
        if (modifiers.isTrmx()) {
            if (offerToLeader(value, modifiers))
                return;
            modifiers = modifiers.withoutTrmx();
        }
        if (offerToBindings(value, modifiers, interceptor))
            return;
        // The keyboard's own keys (settings, the clipboard pane, layout switches, hide, …) act
        // here whatever has the keyboard, so no field can swallow them (FieldKeys).
        if (interceptor != null && !FieldKeys.isKeyboardOwned(value)
            && interceptor.interceptKeyValue(value,
            modifiers.isCtrl(), modifiers.isAlt(), modifiers.isShift()))
            return;
        switch (value.getKind()) {
            case Char: {
                // A character cap under a latched Ctrl+Alt is a binding press, not text: the hint
                // overlay lights exactly these caps in their action's colour, and sending the code
                // point instead would write an escape-prefixed control byte to the shell while the
                // cap claimed to run an action. Routing it as a key event puts soft and hardware
                // keyboards on the one resolver, so termux-launcher-bindings.conf governs both.
                // '?' has no stroke token of its own — it is Shift+/ on every board — but under
                // the prefix it is the ask-for-help key, so it rides out as exactly that stroke
                // and the hardware and soft paths meet at one interception point.
                if (modifiers.isCtrl() && modifiers.isAlt() && value.getChar() == '?') {
                    dispatchKeyEvent(KeyEvent.KEYCODE_SLASH, modifiers.withShift());
                    break;
                }
                Integer keyCode = modifiers.isCtrl() && modifiers.isAlt()
                    ? com.termux.app.terminal.TerminalKeyBindingResolver.keyCodeForToken(
                        com.termux.app.terminal.TerminalKeyBindingResolver.tokenForChar(
                            value.getChar()))
                    : null;
                if (keyCode != null)
                    dispatchKeyEvent(keyCode, modifiers);
                else
                    inputCodePoint(value.getChar(), modifiers);
                break;
            }
            case Keyevent:
                dispatchKeyEvent(value.getKeyevent(), modifiers);
                break;
            case Event:
                dispatchEvent(value.getEvent(), modifiers);
                break;
            case Compose_pending:
                mHostActions.setComposePending(true);
                break;
            case Hangul_initial:
            case Hangul_medial:
            case Modifier:
                break;
            case Editing:
                dispatchEditing(value.getEditing(), modifiers);
                break;
            case Placeholder:
                if (value.getPlaceholder() == KeyValue.Placeholder.COMPOSE_CANCEL)
                    mHostActions.setComposePending(false);
                break;
            case String:
                dispatchString(value.getString(), modifiers);
                break;
            case Slider:
                dispatchSlider(value.getSlider(), value.getSliderRepeat(), modifiers, false);
                break;
            case Macro:
                startMacro(value.getMacro());
                break;
            case Launcher_tool:
                mHostActions.runLauncherTool(value.getLauncherTool().toolId);
                break;
            case Stateful:
                break;
        }
    }

    private void dispatchString(String text, TerminalModifiers modifiers) {
        // With no terminal in front it is typed like letters, which open Search on Home.
        if (!modifiers.isCtrl() && !modifiers.isAlt() && mTerminalSink.terminalInFront()) {
            mTerminalSink.write(text);
            return;
        }
        for (int offset = 0; offset < text.length();) {
            int codePoint = Character.codePointAt(text, offset);
            inputCodePoint(codePoint, modifiers);
            offset += Character.charCount(codePoint);
        }
    }

    private void inputCodePoint(int codePoint, TerminalModifiers modifiers) {
        // A view with no session drops the character before its client sees it, so the overlays
        // (typing on Home opens the palette) would never get it from this keyboard.
        if (!mTerminalSink.reachesClient()
            && mHostActions.offerCodePointToOverlays(codePoint, modifiers.isCtrl()))
            return;
        mTerminalSink.inputCodePoint(TerminalView.KEY_EVENT_SOURCE_VIRTUAL_KEYBOARD,
            codePoint, modifiers.isCtrl(), modifiers.isAlt());
    }

    /** How long an Enter's claim outlives its last call: more than the keyboard's repeat gap. */
    private static final long ENTER_CLAIM_QUIET_MS = 300L;

    /**
     * Uptime until which the Enter that opened a terminal on an empty Workspace is still claimed.
     * The keyboard calls key_up for each repeat of a held key and for its release, and cannot say
     * which, so each Enter call inside the claim is spent here (and extends it) and the claim
     * lapses after a quiet gap, or when Enter is pressed again. Other keys never touch it.
     */
    private long mEnterClaimedUntil;

    private static boolean isEnterKey(KeyValue value) {
        return (value.getKind() == KeyValue.Kind.Keyevent
            && value.getKeyevent() == KeyEvent.KEYCODE_ENTER)
            || (value.getKind() == KeyValue.Kind.Event && value.getEvent() == KeyValue.Event.ACTION);
    }

    private void dispatchKeyEvent(int keyCode, TerminalModifiers modifiers) {
        if (keyCode == KeyEvent.KEYCODE_ENTER && mEnterClaimedUntil != 0) {
            long now = SystemClock.uptimeMillis();
            if (now < mEnterClaimedUntil) {
                mEnterClaimedUntil = now + ENTER_CLAIM_QUIET_MS;
                return;
            }
            mEnterClaimedUntil = 0;
        }
        long eventTime = SystemClock.uptimeMillis();
        int metaState = modifiers.toKeyEventMetaState();
        KeyEvent down = new KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0,
            metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, VIRTUAL_KEY_SOURCE);
        KeyEvent up = new KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0,
            metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, VIRTUAL_KEY_SOURCE);
        if (keyCode == KeyEvent.KEYCODE_ESCAPE && mHostActions.offerTrackpadKey(down)) {
            mHostActions.offerTrackpadKey(up);
            return;
        }
        if (keyCode == KeyEvent.KEYCODE_ENTER && mHostActions.offerEnterToEmptyWorkspace(down)) {
            mHostActions.offerEnterToEmptyWorkspace(up);
            mEnterClaimedUntil = SystemClock.uptimeMillis() + ENTER_CLAIM_QUIET_MS;
            return;
        }
        mTerminalSink.dispatchKeyEvent(keyCode, down, up);
    }

    private void dispatchEditing(KeyValue.Editing editing, TerminalModifiers modifiers) {
        EditKeyPolicy.Plan plan = EditKeyPolicy.plan(EditKeyPolicy.Target.TERMINAL, editing,
            modifiers.isShift(), false);
        if (plan != null) {
            switch (plan.action) {
                case COPY:
                    mHostActions.copySelection();
                    break;
                case PASTE:
                    mHostActions.paste();
                    break;
                case CUT:
                    if (mHostActions.prepareCut())
                        inputCodePoint('u', modifiers.withCtrl());
                    break;
                case SELECT_ALL:
                    mHostActions.selectAll();
                    break;
                default:
                    break;
            }
            return;
        }
        switch (editing) {
            case PASTE_PLAIN:
                mHostActions.pasteClipboard();
                break;
            case UNDO:
                // Readline/zsh line-editing undo.
                inputCodePoint('_', modifiers.withCtrl());
                break;
            case REDO:
            case REPLACE:
            case SHARE:
            case ASSIST:
            case AUTOFILL:
                mHostActions.debugLog("Unsupported terminal editing action: " + editing);
                break;
            case DELETE_WORD:
                dispatchKeyEvent(KeyEvent.KEYCODE_DEL, withCtrl(modifiers));
                break;
            case FORWARD_DELETE_WORD:
                dispatchKeyEvent(KeyEvent.KEYCODE_FORWARD_DEL, withCtrl(modifiers));
                break;
            case SELECTION_CANCEL:
                if (mTerminalSink.isSelectingText())
                    mTerminalSink.stopTextSelectionMode();
                break;
            case SPACE_BAR:
                inputCodePoint(' ', modifiers);
                break;
            case BACKSPACE:
                dispatchKeyEvent(KeyEvent.KEYCODE_DEL, modifiers);
                break;
        }
    }

    private TerminalModifiers withCtrl(TerminalModifiers modifiers) {
        return modifiers.withCtrl();
    }

    private void dispatchEvent(KeyValue.Event event, TerminalModifiers modifiers) {
        switch (event) {
            case CONFIG:
                mHostActions.openLauncherSettings();
                break;
            case SWITCH_TEXT:
                mHostActions.requestTextLayout();
                break;
            case SWITCH_NUMERIC:
                mHostActions.requestNumericLayout();
                break;
            case SWITCH_EMOJI:
            case SWITCH_BACK_EMOJI:
                mHostActions.debugLog("Unsupported in-app keyboard pane event: " + event);
                break;
            case SWITCH_CLIPBOARD:
                mHostActions.showClipboardPanel();
                break;
            case SWITCH_BACK_CLIPBOARD:
                mHostActions.hideClipboardPanel();
                break;
            case SWITCH_VOICE_TYPING:
                mHostActions.requestVoiceTyping(false);
                break;
            case SWITCH_VOICE_TYPING_CHOOSER:
                mHostActions.requestVoiceTyping(true);
                break;
            case CHANGE_METHOD_PICKER:
            case CHANGE_METHOD_PREV:
            case CHANGE_METHOD_NEXT:
            case HIDE_SELF:
                cancelPendingMacros();
                mHostActions.hideKeyboard();
                break;
            case ACTION:
                dispatchKeyEvent(KeyEvent.KEYCODE_ENTER, modifiers);
                break;
            case SWITCH_FORWARD:
                mHostActions.requestForwardLayout();
                break;
            case SWITCH_BACKWARD:
                mHostActions.requestBackwardLayout();
                break;
            case SWITCH_GREEKMATH:
                mHostActions.requestGreekMathLayout();
                break;
            case CAPS_LOCK:
                mHostActions.toggleCapsLock();
                break;
        }
    }

    private void dispatchSlider(KeyValue.Slider slider, int repeat, TerminalModifiers modifiers,
                                boolean initial) {
        if (repeat == 0)
            return;
        boolean reverse = !initial && repeat < 0;
        int keyCode;
        switch (slider) {
            case Cursor_left:
                keyCode = reverse ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
                break;
            case Cursor_right:
                keyCode = reverse ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
                break;
            case Cursor_up:
                keyCode = reverse ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP;
                break;
            case Cursor_down:
                keyCode = reverse ? KeyEvent.KEYCODE_DPAD_UP : KeyEvent.KEYCODE_DPAD_DOWN;
                break;
            case Selection_cursor_left:
                keyCode = KeyEvent.KEYCODE_DPAD_LEFT;
                break;
            case Selection_cursor_right:
                keyCode = KeyEvent.KEYCODE_DPAD_RIGHT;
                break;
            default:
                throw new AssertionError("Unhandled slider " + slider);
        }
        if ((slider == KeyValue.Slider.Selection_cursor_left ||
            slider == KeyValue.Slider.Selection_cursor_right) && !mLoggedSelectionSlider) {
            mLoggedSelectionSlider = true;
            mHostActions.debugLog("Selection slider reduced to plain terminal cursor movement");
        }
        int count = initial ? 1 : Math.abs(repeat);
        for (int i = 0; i < count; i++)
            dispatchKeyEvent(keyCode, modifiers);
    }

    private void startMacro(KeyValue[] keys) {
        cancelPendingMacros();
        if (keys.length == 0)
            return;
        MacroTask task = new MacroTask(Arrays.copyOf(keys, keys.length),
            mTerminalSink.currentSessionIdentity());
        mMacroTask = task;
        postMacro(task, 0L);
    }

    private void postMacro(MacroTask task, long delayMs) {
        Message message = Message.obtain(mMainHandler, task);
        message.obj = task.mToken;
        mMainHandler.sendMessageDelayed(message, delayMs);
    }

    private boolean shouldDelayAfterMacroKey(KeyValue value) {
        switch (value.getKind()) {
            case Keyevent:
            case Editing:
            case Event:
            case Launcher_tool:
                return true;
            default:
                return false;
        }
    }

    interface TerminalSink {

        void inputCodePoint(int eventSource, int codePoint, boolean ctrl, boolean alt);

        /** Whether {@link #inputCodePoint} reaches the terminal's client (a view with a session). */
        default boolean reachesClient() {
            return true;
        }

        void dispatchKeyEvent(int keyCode, KeyEvent down, KeyEvent up);

        void write(String text);

        boolean isSelectingText();

        void stopTextSelectionMode();

        /** Whether a terminal has the keys; on Home and over a Linux window none does. */
        boolean terminalInFront();

        /**
         * The terminal used last, which stays over a change of place: a macro that goes to another
         * place and types on is one macro, and only a terminal replaced under it ends it.
         */
        Object currentSessionIdentity();
    }

    private static final class ViewTerminalSink implements TerminalSink {

        // Resolved dynamically so in-app keyboard input follows the focused split pane.
        private final Supplier<TerminalView> mTerminalView;
        private final Supplier<TerminalSession> mCurrentSession;

        private ViewTerminalSink(Supplier<TerminalView> terminalView, Supplier<TerminalSession> currentSession) {
            mTerminalView = Objects.requireNonNull(terminalView, "terminalView");
            mCurrentSession = Objects.requireNonNull(currentSession, "currentSession");
        }

        @Override
        public void inputCodePoint(int eventSource, int codePoint, boolean ctrl, boolean alt) {
            TerminalView view = mTerminalView.get();
            if (view != null)
                view.inputCodePoint(eventSource, codePoint, ctrl, alt);
        }

        @Override
        public boolean reachesClient() {
            TerminalView view = mTerminalView.get();
            return view != null && view.getCurrentSession() != null;
        }

        @Override
        public void dispatchKeyEvent(int keyCode, KeyEvent down, KeyEvent up) {
            TerminalView view = mTerminalView.get();
            if (view == null)
                return;
            view.onKeyDown(keyCode, down);
            view.onKeyUp(keyCode, up);
        }

        @Override
        public void write(String text) {
            // Through the view when there is one, so a string key ends a selection and snaps the
            // scrolled view to the bottom like a typed character; the session alone cannot.
            TerminalView view = mTerminalView.get();
            if (view != null && view.getCurrentSession() == mCurrentSession.get()) {
                view.inputText(text);
                return;
            }
            TerminalSession session = mCurrentSession.get();
            if (session != null)
                session.write(text);
        }

        @Override
        public boolean isSelectingText() {
            TerminalView view = mTerminalView.get();
            return view != null && view.isSelectingText();
        }

        @Override
        public void stopTextSelectionMode() {
            TerminalView view = mTerminalView.get();
            if (view != null)
                view.stopTextSelectionMode();
        }

        @Override
        public boolean terminalInFront() {
            return mCurrentSession.get() != null;
        }

        @Override
        public Object currentSessionIdentity() {
            TerminalView view = mTerminalView.get();
            return view == null ? null : view.getCurrentSession();
        }
    }

    private static final class MacroFrame {

        private final KeyValue[] mKeys;
        private int mIndex;
        private Pointers.Modifiers mModifiers = Pointers.Modifiers.EMPTY;

        private MacroFrame(KeyValue[] keys) {
            mKeys = keys;
        }
    }

    private final class MacroTask implements Runnable {

        private final Object mToken = new Object();
        private final Object mSessionIdentity;
        private final ArrayDeque<MacroFrame> mFrames = new ArrayDeque<>();
        private int mExpandedKeys;
        private boolean mCancelled;

        private MacroTask(KeyValue[] keys, Object sessionIdentity) {
            mFrames.push(new MacroFrame(keys));
            mSessionIdentity = sessionIdentity;
        }

        @Override
        public void run() {
            if (!isCurrent())
                return;
            while (!mFrames.isEmpty()) {
                MacroFrame frame = mFrames.peek();
                if (frame.mIndex >= frame.mKeys.length) {
                    mFrames.pop();
                    continue;
                }
                if (++mExpandedKeys > MAX_EXPANDED_MACRO_KEYS) {
                    abort("Macro expansion exceeded " + MAX_EXPANDED_MACRO_KEYS + " keys");
                    return;
                }

                KeyValue value = KeyModifier.modify_no_modmap(
                    frame.mKeys[frame.mIndex++], frame.mModifiers);
                if (value == null)
                    continue;
                if (value.hasFlagsAny(KeyValue.FLAG_LATCH)) {
                    if (!value.hasFlagsAny(KeyValue.FLAG_SPECIAL))
                        frame.mModifiers = Pointers.Modifiers.EMPTY;
                    frame.mModifiers = frame.mModifiers.with_extra_mod(value);
                    continue;
                }

                Pointers.Modifiers valueModifiers = frame.mModifiers;
                frame.mModifiers = Pointers.Modifiers.EMPTY;
                if (value.getKind() == KeyValue.Kind.Macro) {
                    if (mFrames.size() >= MAX_MACRO_DEPTH) {
                        abort("Macro nesting exceeded depth " + MAX_MACRO_DEPTH);
                        return;
                    }
                    mFrames.push(new MacroFrame(Arrays.copyOf(value.getMacro(), value.getMacro().length)));
                    continue;
                }

                // Macro values have no pointer lifecycle. In particular, dispatching a Slider as
                // both key-down and key-up would move it twice.
                if (value.getKind() != KeyValue.Kind.Slider)
                    key_down(value, false);
                dispatch(value, TerminalModifiers.from(valueModifiers));
                if (!isCurrent())
                    return;
                if (shouldDelayAfterMacroKey(value)) {
                    postMacro(this, MACRO_DELAY_MS);
                    return;
                }
            }
            if (mMacroTask == this)
                mMacroTask = null;
        }

        private boolean isCurrent() {
            if (mCancelled || mMacroTask != this)
                return false;
            if (mTerminalSink.currentSessionIdentity() != mSessionIdentity) {
                abort("Macro cancelled after terminal session replacement");
                return false;
            }
            return true;
        }

        private void abort(String reason) {
            mHostActions.debugLog(reason);
            cancelPendingMacros();
        }
    }
}
