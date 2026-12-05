package com.termux.app.x11;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wayland.LinuxWindowsEnv;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.x11.ICmdEntryInterface;
import com.termux.x11.LorieHost;
import com.termux.x11.LorieView;

/**
 * Owns the connection to a running display server: the Binder it announced itself with, the X
 * socket handed to the view, its logcat pipe, and the fact of whether it is running at all.
 *
 * <p>The server is a separate process on purpose — it is what power users expect from
 * {@code termux-x11}, and it keeps an X server crash away from the home screen. Nothing here
 * starts one: a display exists because someone typed {@code termux-x11 :0}, or because the user
 * turned on the opt-in that runs that command at start-up.
 *
 * <p>One controller exists per activity and is {@link #destroy() destroyed} with it. The server
 * outlives both; its announcement is handed across through {@link X11DisplayReceiver}, so the
 * next activity's controller starts with the Binder rather than waiting for the server to knock.
 */
public final class X11DisplayHostController {

    private static final String LOG_TAG = "X11DisplayHost";
    /** Where the text-focus policy's decisions go, so a device run can be read from logcat. */
    private static final String TEXT_FOCUS_LOG_TAG = "X11TextFocus";
    /** How long to wait before asking the server for its socket again. */
    private static final long CONNECT_RETRY_MS = 250L;

    /** What the display window and the status-bar tile want to know. */
    public interface Listener {
        /** A server came up, or the one that was there has gone. */
        void onDisplayRunningChanged(boolean running);
    }

    @NonNull private final Handler handler = new Handler(Looper.getMainLooper());
    @NonNull private final LorieHost host;
    /** The server's Binder and the one death link on it. */
    @NonNull private final X11ServerLink link = new X11ServerLink();

    /** Whether the keyboard should follow the text fields inside the X session, and when. */
    @NonNull private final DisplayTextFocusPolicy textFocus;
    /** The launcher's end of the policy, handed in by the activity that owns the keyboard. */
    @Nullable private DisplayTextFocusPolicy.Keyboard keyboard;
    /** The tap window's pending decision, so it can be dropped. */
    @Nullable private Runnable tapWindow;

    /** Whether the view is announcing Android's clipboard to X, and when it starts and stops. */
    @NonNull private final DisplayClipboardPolicy clipboardSync = new DisplayClipboardPolicy(
        new DisplayClipboardPolicy.Sync() {
            @Override public void activate() { setViewClipboardSync(true); }
            @Override public void deactivate() { setViewClipboardSync(false); }
        });

    @Nullable private LorieView view;
    @Nullable private Listener listener;
    /** The announcement, kept so a page that attaches later can still reach the server. */
    @Nullable private Bundle announcement;
    private boolean running;
    private boolean destroyed;

    private final Runnable connectRetry = this::tryConnect;

    /** The front app's touch mode override, kept so a handler attached later gets it too. */
    @Nullable private String touchModeOverride;
    /** The front app's paste shortcut override, read when the keyboard's paste key is pressed. */
    @Nullable private String pasteShortcutOverride;
    @Nullable private X11AppSettingsStore pasteStore;
    @NonNull private final DisplayFrontAppTouchMode frontTouchMode;

    /** A preference changed — from the settings page or {@code termux-x11-preference}. */
    private final android.content.BroadcastReceiver preferencesReceiver =
        new android.content.BroadcastReceiver() {
            @Override public void onReceive(Context context, android.content.Intent intent) {
                if (!destroyed) reloadPreferences();
            }
        };
    @NonNull private final Context appContext;

    public X11DisplayHostController(@NonNull Context context,
                                    @NonNull LorieHost.Callbacks callbacks) {
        this.appContext = context.getApplicationContext();
        this.host = new LorieHost(appContext, callbacks);
        this.frontTouchMode = new DisplayFrontAppTouchMode(appContext,
            new DisplayFrontAppTouchMode.Callback() {
                @Override public void onTouchModeOverride(@Nullable String mode) {
                    touchModeOverride = mode;
                    applyTouchModeOverride();
                }

                @Override public void onPasteShortcutOverride(@Nullable String shortcut) {
                    pasteShortcutOverride = shortcut;
                }
            });
        this.textFocus = new DisplayTextFocusPolicy(
            new DisplayTextFocusPolicy.Keyboard() {
                @Override public void showKeyboardForTextFocus() {
                    if (keyboard != null) keyboard.showKeyboardForTextFocus();
                }
                @Override public void hideKeyboardForTextFocus() {
                    if (keyboard != null) keyboard.hideKeyboardForTextFocus();
                }
                @Override public boolean isKeyboardUp() {
                    return keyboard != null && keyboard.isKeyboardUp();
                }
            },
            new DisplayTextFocusPolicy.Scheduler() {
                @Override public void schedule(long delayMs, @NonNull Runnable action) {
                    tapWindow = action;
                    handler.postDelayed(action, delayMs);
                }
                @Override public void cancel() {
                    if (tapWindow != null) handler.removeCallbacks(tapWindow);
                    tapWindow = null;
                }
            },
            message -> android.util.Log.d(TEXT_FOCUS_LOG_TAG, message));
        // The broadcast is sent to this package only, and the app targets sdk 28, so the plain
        // registration is right below Android 13; from 13 on the flag says the same thing.
        android.content.IntentFilter filter = new android.content.IntentFilter(
            com.termux.x11.LoriePreferences.ACTION_PREFERENCES_CHANGED);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            appContext.registerReceiver(preferencesReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            appContext.registerReceiver(preferencesReceiver, filter);
        }
        X11DisplayReceiver.register(this);
        // A server that announced itself while no activity was up — or to the activity this one
        // replaces — is taken straight away; the view connects to it when the page attaches.
        Bundle kept = X11DisplayReceiver.takeAnnouncement();
        if (kept != null) onServerAnnounced(kept);
    }

    /**
     * Who hears the display start and stop. A listener set while a server already runs is told
     * so: a relaunched activity's controller takes the kept announcement in its constructor,
     * before the activity can hand it a listener, so the change to running happened with nobody
     * listening — and the page would stay on its empty state, the surface hidden, over a display
     * that never stopped. The replay is posted, so the activity finishes building the chrome it
     * syncs first, and it is dropped if the listener was replaced or the display stopped (which
     * that listener then hears on its own) in the meantime.
     */
    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
        if (listener == null || !running) return;
        handler.post(() -> {
            if (destroyed || this.listener != listener || !running) return;
            listener.onDisplayRunningChanged(true);
        });
    }

    /** True while a display server is up — announced and alive — attached to the page or not. */
    public boolean isRunning() {
        return running;
    }

    @NonNull
    public LorieHost host() {
        return host;
    }

    /**
     * The page's surface is available: take the view and connect it. Called every time the wall
     * settles on the display window, because a hidden page detaches its surface.
     */
    public void attachView(@NonNull LorieView view) {
        // A view that has left a window has dropped its clipboard listener with it, so every
        // attach starts from off and the connection below arms it again.
        clipboardSync.deactivate();
        this.view = view;
        host.setLorieView(view);
        // The host built a fresh input handler, which knows nothing of the front app.
        applyTouchModeOverride();
        // The server repeats the current cursor name when a host attaches, so the policy starts
        // with the name the pointer is actually showing rather than with nothing.
        view.setCursorNameListener(name -> handler.post(() -> textFocus.onCursorName(name)));
        // Re-announce to ourselves: a server that came up while the page was elsewhere already
        // handed us its Binder, and this is the point at which it can be used.
        if (announcement != null) connect(announcement);
        else tryConnect();
    }

    /** The page has gone: drop the view but leave the server and its clients alone. */
    public void detachView() {
        handler.removeCallbacks(connectRetry);
        // Before the view goes, or the listener is left on Android's clipboard manager.
        clipboardSync.deactivate();
        LorieView attached = view;
        if (attached != null) attached.setCursorNameListener(null);
        // The surface goes with the page (SurfaceView tears it down on its own) and so does the
        // view's native context, which closes its connection to the server when the view leaves
        // its window. The server and its clients stay up: the next attached view takes a fresh
        // X socket from the server (getXConnection) once it holds a new context.
        view = null;
        warnedNoContext = false;
        host.setLorieView(null);
    }

    /**
     * Let go of everything. The server keeps running; it is not ours to stop — and its
     * announcement is left with the receiver for the controller that comes after this one.
     */
    public void destroy() {
        destroyed = true;
        frontTouchMode.release();
        handler.removeCallbacks(connectRetry);
        try {
            appContext.unregisterReceiver(preferencesReceiver);
        } catch (IllegalArgumentException ignored) {
            // Never registered, or already gone with the process.
        }
        X11DisplayReceiver.unregister(this);
        clipboardSync.deactivate();
        LorieView attached = view;
        if (attached != null) attached.setCursorNameListener(null);
        textFocus.onPlaceLeft();
        if (announcement != null && link.isLinked()) X11DisplayReceiver.keepAnnouncement(announcement);
        link.release();
        announcement = null;
        view = null;
        warnedNoContext = false;
        host.release();
        setRunning(false);
    }

    // ---- The server's announcement ----------------------------------------------------------

    /** Called by {@link X11DisplayReceiver} for every {@code ACTION_START} broadcast. */
    void onServerAnnounced(@NonNull Bundle bundle) {
        if (destroyed || bundle.getBinder(null) == null) return;
        announcement = bundle;
        connect(bundle);
    }

    private void connect(@NonNull Bundle bundle) {
        IBinder binder = bundle.getBinder(null);
        if (binder == null) return;
        boolean known = link.holds(binder);
        if (!link.accept(binder, () -> handler.post(this::onServerDied))) {
            // Dead on arrival: a stale announcement from a server that has already gone.
            if (announcement == bundle) announcement = null;
            scheduleConnect();
            return;
        }
        if (!known) startLogcat();
        // A live Binder is a running display, whether or not a page is attached to it yet: the
        // place switch's dot and the stop control must not wait for the page to be looked at.
        setRunning(true);
        tryConnect();
    }

    /**
     * The server exited (`pkill termux-x11`, a crash, the user's own kill). The page falls back
     * to its empty state; it never sees a dead socket.
     */
    private void onServerDied() {
        if (destroyed) return;
        link.release();
        announcement = null;
        clipboardSync.deactivate();
        LorieView live = view;
        if (live != null) live.connect(-1);
        X11DisplayServerState.onServerDied();
        setRunning(false);
    }

    /**
     * The server's own log, but only for someone who has asked to see logs: taking this pipe
     * makes Android ask the user for access to all device logs, and a home screen must not put
     * that dialog in front of anyone who merely started a display.
     */
    private void startLogcat() {
        if (Logger.getLogLevel() < Logger.LOG_LEVEL_VERBOSE) return;
        ICmdEntryInterface server = link.service();
        LorieView live = view;
        if (server == null || live == null) return;
        try {
            ParcelFileDescriptor logcat = server.getLogcatOutput();
            if (logcat != null) live.startLogcat(logcat.detachFd());
        } catch (Exception e) {
            Logger.logVerbose(LOG_TAG, "No log pipe from the display server: " + e.getMessage());
        }
    }

    /** Said once per view that cannot take a connection; reset when the view goes or connects. */
    private boolean warnedNoContext;

    /**
     * Ask the server for the X socket and give it to the view. Upstream retries this on a timer
     * because the server opens its port before it is ready to hand the descriptor over.
     */
    private void tryConnect() {
        LorieView live = view;
        if (live == null) return;
        if (live.connected()) {
            handler.removeCallbacks(connectRetry);
            syncClipboard();
            setRunning(true);
            return;
        }
        if (!live.canTakeConnection()) {
            // A descriptor detached into a view with no native context goes nowhere and leaks;
            // the view makes its context when it attaches to a window, and the retry waits for that.
            if (!warnedNoContext) {
                warnedNoContext = true;
                Logger.logWarn(LOG_TAG, "The display view has no native context yet; not taking an X socket");
            }
            scheduleConnect();
            return;
        }
        warnedNoContext = false;
        ICmdEntryInterface server = link.service();
        if (server == null) {
            // No announcement yet: knock on the port so a server that is already up broadcasts.
            live.requestConnection();
            scheduleConnect();
            return;
        }
        try {
            ParcelFileDescriptor fd = server.getXConnection();
            if (fd == null) {
                scheduleConnect();
                return;
            }
            live.connect(fd.detachFd());
            live.triggerCallback();
            live.reloadPreferences(LorieHost.getPrefs());
            // The view is only now worth announcing a clip to, and arming re-reads the clipboard
            // so whatever was copied while the display was off screen reaches X.
            syncClipboard();
            setRunning(true);
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "Failed to take the X socket: " + e.getMessage());
            link.release();
            scheduleConnect();
        }
    }

    private void scheduleConnect() {
        handler.removeCallbacks(connectRetry);
        handler.postDelayed(connectRetry, CONNECT_RETRY_MS);
    }

    private void setRunning(boolean value) {
        if (running == value) return;
        running = value;
        Listener current = listener;
        if (current != null) current.onDisplayRunningChanged(value);
    }

    /**
     * Re-read the display preferences into the live view: filtering and the clipboard on the view,
     * the touch mode on the input handler, and a fresh layout pass so a new resolution mode is
     * applied to the X screen.
     */
    public void reloadPreferences() {
        reloadTextFocusPreferences();
        // The per-app store may have changed with this broadcast; the answer arrives later.
        frontTouchMode.onPreferencesReloaded();
        LorieView live = view;
        if (live == null) return;
        com.termux.x11.Prefs prefs = LorieHost.getPrefs();
        live.reloadPreferences(prefs);
        if (host.mInputHandler != null) host.mInputHandler.reloadPreferences(prefs);
        // Clipboard sharing can be switched off and on while the page is showing.
        syncClipboard();
        live.requestLayout();
    }

    /** The window class in front on the display (null or empty for none): its app's touch mode applies. */
    public void setFrontWindowClass(@Nullable String wmClass) {
        if (destroyed) return;
        frontTouchMode.onFrontWindowClass(wmClass);
    }

    /**
     * Whether the keyboard's paste key presses Ctrl+Shift+V now: the front app's own shortcut, or
     * the display's, which also rules while a desktop session runs.
     */
    public boolean pasteWithShift() {
        try {
            X11AppSettingsStore store = pasteStore;
            if (store == null) pasteStore = store = new X11AppSettingsStore(appContext);
            return X11AppSettingsResolver.pasteWithShift(store.globalPasteShortcut(),
                pasteShortcutOverride, X11LinuxAppRunner.isDesktopRunning());
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void applyTouchModeOverride() {
        com.termux.x11.input.TouchInputHandler input = host.mInputHandler;
        com.termux.x11.Prefs prefs = LorieHost.getPrefs();
        if (input != null && prefs != null) input.setTouchModeOverride(touchModeOverride, prefs);
    }

    /**
     * Re-decide whether the view announces Android's clipboard to X: it does while the page is
     * attached to a connected display and clipboard sharing is on. Only the transitions reach the
     * view, so a preference broadcast on an unchanged answer announces nothing.
     */
    private void syncClipboard() {
        LorieView live = view;
        if (live == null || !live.connected()) {
            clipboardSync.deactivate();
            return;
        }
        clipboardSync.apply(true, true, LorieHost.getPrefs().clipboardEnable.get());
    }

    /** The sync's two ends, applied to whatever view is attached. */
    private void setViewClipboardSync(boolean active) {
        LorieView live = view;
        if (live != null) live.setClipboardSyncActive(active);
    }

    /** A test's stand-in for the live sockets; null in the app. */
    @androidx.annotation.VisibleForTesting
    static volatile java.util.List<Integer> liveDisplaysForTest;

    /**
     * The display the launcher's own X server answers on, as {@code DISPLAY} wants it — read from
     * the X socket it opened and answers on (a dead socket file is ignored and removed), never the
     * Wayland host's Xwayland, {@code :0} when there is nothing better to go on.
     */
    @NonNull
    public static String displayName() {
        java.util.List<Integer> live = liveDisplaysForTest != null ? liveDisplaysForTest
            : X11Sockets.liveDisplays(X11Sockets.socketDir(), X11Sockets.LOCAL_SOCKET);
        return ":" + X11Sockets.serverDisplay(live,
            LinuxWindowsEnv.displayNumber(X11DisplayServerState.xwaylandTaken()));
    }

    // ---- The keyboard that follows text fields ------------------------------------------------

    /** The launcher's end of the policy: what raises and lowers the in-app keyboard. */
    public void setTextFocusKeyboard(@Nullable DisplayTextFocusPolicy.Keyboard keyboard) {
        this.keyboard = keyboard;
    }

    /**
     * The wall rests on the Display place. {@code keyboardRaisedOnEnter} says the place asked for
     * the keyboard as it arrived, which pins it. A page that re-attaches while the wall has not
     * moved is not a fresh arrival and leaves the policy as it stands.
     */
    public void onDisplayPlaceEntered(boolean keyboardRaisedOnEnter) {
        reloadTextFocusPreferences();
        if (textFocus.isOnPlace()) return;
        textFocus.onPlaceEntered(keyboardRaisedOnEnter);
    }

    /** The wall left the Display place. */
    public void onDisplayPlaceLeft() {
        if (textFocus.isOnPlace()) textFocus.onPlaceLeft();
    }

    /** A tap landed on the display's own picture, or on mouse mode's touchpad. */
    public void onDisplayTap() {
        textFocus.onDisplayTap();
    }

    /** A touch on the display's picture became a scroll, a swipe or a pinch. */
    public void onDisplayDrag() {
        textFocus.onDisplayDrag();
    }

    /**
     * The user put the keyboard up or down themselves. Up is theirs and pins the policy off; down
     * hands the keyboard back to it.
     */
    public void onUserKeyboardIntent(boolean shown) {
        textFocus.onUserKeyboardIntent(shown);
    }

    /**
     * An input method on the Linux side says a text field took focus, or lost it — signal B, from
     * {@code keyboard.show --source focus}. False when the policy is inert and the caller should
     * do the plain thing itself.
     */
    public boolean onTextFocusSignal(boolean focused) {
        return textFocus.onTextFocusSignal(focused);
    }

    /** For tests and for anyone reading the state in a debugger. */
    @NonNull
    public DisplayTextFocusPolicy textFocusPolicy() {
        return textFocus;
    }

    /** The setting, which can move while the place is on screen. */
    private void reloadTextFocusPreferences() {
        TermuxAppSharedPreferences launcher = TermuxAppSharedPreferences.build(appContext);
        // Auto Keyboard needs fcitx5, so a stored "on" counts only once Linux apps are set up.
        textFocus.setEnabled(GuiAppsSetupGuide.isSetUp(appContext)
            && (launcher == null || launcher.isX11KeyboardFollowsTextEnabled()));
    }

    /** Hardware keys the page routes into X; true when X took the key. */
    public boolean sendKeyEvent(@NonNull KeyEvent event) {
        LorieView live = view;
        return live != null && live.dispatchKeyEvent(event);
    }

    /**
     * The key an X client reads as "go back": Linux {@code KEY_BACK}, evdev 158, which XKB's
     * evdev map publishes as {@code XF86Back} — the key a mouse's back button sends and the one
     * browsers bind Back to. It goes in as a scancode because that is the number the server uses
     * as it stands; an Android keycode would have to find the same key in the server's own table.
     */
    private static final int KEY_BACK_SCANCODE = 158;

    /**
     * Send Alt+Left instead, the other Back chord every browser takes. Here to be flipped if a
     * client on the phone turns out to ignore {@code XF86Back}; there is no setting for it
     * because a user cannot be asked which of two keys their browser listens to.
     */
    private static final boolean ALT_LEFT_INSTEAD = false;

    /**
     * Android's Back, as the app on the display would receive it from a mouse or a keyboard.
     * True when there was a live display to send it to.
     */
    public boolean sendBackKey() {
        LorieView live = view;
        if (live == null || !live.connected()) return false;
        if (ALT_LEFT_INSTEAD) {
            // The modifier wraps the key so none is left held, as the touchpad's chords do.
            live.sendKeyEvent(0, KeyEvent.KEYCODE_ALT_LEFT, true);
            live.sendKeyEvent(0, KeyEvent.KEYCODE_DPAD_LEFT, true);
            live.sendKeyEvent(0, KeyEvent.KEYCODE_DPAD_LEFT, false);
            live.sendKeyEvent(0, KeyEvent.KEYCODE_ALT_LEFT, false);
            return true;
        }
        live.sendKeyEvent(KEY_BACK_SCANCODE, 0, true);
        live.sendKeyEvent(KEY_BACK_SCANCODE, 0, false);
        return true;
    }
}
