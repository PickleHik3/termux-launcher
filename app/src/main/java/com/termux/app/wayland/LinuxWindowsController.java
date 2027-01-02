package com.termux.app.wayland;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.Trace;
import android.util.Log;
import android.util.LongSparseArray;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.R;
import com.termux.app.glass.GlassService;
import com.termux.app.notice.AppNotice;
import com.termux.app.notice.AppNoticeHostView;
import com.termux.app.page.PageHost;
import com.termux.app.page.PageKind;
import com.termux.app.terminal.PaneAttention;
import com.termux.app.terminal.PaneSurfaceStyle;
import com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler;
import com.termux.app.tiling.desktop.LinuxFullScreen;
import com.termux.app.wall.WallLinux;
import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;
import com.termux.app.x11.X11AppSettings;

import java.util.HashMap;
import java.util.Map;

/**
 * The Linux windows (spec #384, "The window contract"), in the launcher process: it listens to the
 * Linux windows host ({@link LinuxWindowsService}), hands each app window to the tiling desktop,
 * and fills the {@link LinuxWindowPageView} of each window a tile takes ({@link #takeIntoPane}).
 * Dialogs with a parent draw centred over the parent's window. Only a window in a tile holds a
 * surface; others give their buffers back and the host repaints their last frame when they return.
 *
 * <p>It binds the host without creating it (the runner's launch does), so a launcher that opens
 * no Linux app never starts the host's process. A host that ends on its own (idle, stopped) kills
 * that binding for good ({@link ServiceConnection#onBindingDied}), so the controller then binds
 * afresh and hears the next host the runner starts. When the host dies its windows leave their
 * tiles with a notice; shells are untouched. Main thread only.
 */
public final class LinuxWindowsController implements WallLinux, WaylandAppRunner.WindowsSurface {

    private static final String LOG_TAG = "TLWayland";
    private static final int MAX_POINTS = ILinuxWindows.MAX_TOUCH_POINTERS;
    /** Trackpad: a finger moving this far (dp) in one event moves the pointer twice as far. */
    private static final float POINTER_ACCEL_DP = 16f;

    /** What the controller asks of the activity: the tiling desktop and its notices. */
    public interface Host {
        /** Window {@code id} of app {@code appId} wants a tile, if it has none; {@code goTo}: the user opened it now. */
        void addWindow(long id, boolean goTo, @Nullable String appId, @Nullable String name);
        /**
         * Window {@code id}, whose app the user opened before they went elsewhere: it takes the tile
         * {@link #addWindow} would give it, and the place in front stays. {@code outOfSight} runs when
         * that tile is not in it.
         */
        void addWindowAside(long id, @Nullable String appId, @Nullable String name, @NonNull Runnable outOfSight);
        /** How many times the place in front has changed. */
        int moves();
        /** Window {@code id} is gone, and its tile with it. */
        void removeWindow(long id);
        /** Every Linux window is gone (a host met again replays its windows; a dead one has none). */
        void removeAllWindows();
        /** Goes to window {@code id}'s tile. */
        void goToWindow(long id);
        /** Where a tile is given the whole screen; null while there are no tiles. */
        @Nullable default LinuxFullScreen fullScreen() { return null; }
        void notice(@NonNull String text);
        /** A window opened or went, or one's app or icon changed. */
        void windowsChanged();
        /** A Linux window started or stopped asking for the user. */
        default void attentionChanged() {}
        /**
         * Window {@code appName}'s app did not close when asked: offers Force close, which runs
         * {@code forceClose} when the user takes it.
         */
        default void offerForceClose(@NonNull String appName, @NonNull Runnable forceClose) {}
        /** The app's name from its desktop entry, for an app id (the X11 class); null when unknown. */
        @Nullable String appName(@NonNull String appId);
        /** Where a window's icon falls back on: the desktop entry's icon for an app id, or by theme name. */
        @NonNull default LinuxWindowIcons.Lookup iconLookup() { return LinuxWindowIcons.Lookup.NONE; }
        /**
         * The page host that raises and lowers the launcher's keyboard for a text field, as it
         * does for any page's field: a Linux app's field focused in the window with the keys raises it.
         */
        @NonNull default PageHost pageHost() { return PageHost.NONE; }
        /**
         * The activity window keeps the screen on ({@code on}) while a Linux window on screen holds
         * an idle inhibitor (a video playing), and lets it sleep again.
         */
        default void keepScreenOn(boolean on) {}
    }

    /** What promoting a window to its own layer asks of the activity ({@link LinuxLayers}). */
    public interface LayerStage {
        /**
         * Something moves or composes the pages right now: the wall (drag, slide, Overview
         * settle), the keyboard's reveal swipe, a geometry transition or a layout session. A
         * Linux window then stays on its TextureView.
         */
        boolean motionInFlight();
        /** Calls {@link #beforeDraw} before every drawn frame while {@code on}; never asks for a frame. */
        void armBeforeDraw(boolean on);
    }

    /** Without a stage nothing ever moves to its own layer. */
    private static final LayerStage NO_STAGE = new LayerStage() {
        @Override public boolean motionInFlight() { return true; }
        @Override public void armBeforeDraw(boolean on) {}
    };
    @NonNull private LayerStage layerStage = NO_STAGE;

    /** What names one Linux window: its app. */
    public static final class App {
        /** The app's name from its desktop entry, else its app id. */
        @NonNull public final String label;
        /** The app id (the X11 class), for its desktop entry's icon; may be empty. */
        @NonNull public final String appId;

        App(@NonNull String label, @NonNull String appId) {
            this.label = label;
            this.appId = appId;
        }
    }

    /** One app window the host reported. */
    private final class Win implements TextureView.SurfaceTextureListener {
        final long id;
        /** Frames the TextureView picked up, for the trace counter. */
        private long texFrames;
        String title = "";
        /** Started by the launcher as a Wayland desktop (its launch tag); false for everything else. */
        boolean waylandDesktop;
        String appId = "";
        int flags;
        long parentId;
        /** The parent the app named, before a dialog of a dialog was moved up to the placed window. */
        long openedOver;
        /** The app's process id, 0 when unknown ({@link LinuxForceClosePolicy}). */
        int clientPid;
        /** {@link LinuxWindowRow#windowClass}: 0 Main, 1 Dialog, 2 Fixed, 3 Transient. */
        int windowClass;
        /**
         * A Dialog without an open parent, or a Transient: no tile of its own, drawn over the page
         * in front while {@link #overShown}.
         */
        boolean floating;
        boolean overShown;
        /**
         * A layer surface (overlay or top layer: a launcher, a notification bubble): over the page in
         * front like a Transient, but never a window with a tile or a mark.
         */
        boolean layer;
        int layerAnchor;
        int layerKeyboard;
        /** Margins in px: top, right, bottom, left. */
        final int[] layerMargins = new int[4];
        /** The size the host configured it with, in px, until its first frame says its drawn size. */
        int layerWidth;
        int layerHeight;
        /** The page it was shown over; it hides when another comes in front. */
        @Nullable PageKind overKind;
        int overPageId;
        int width;
        int height;
        /** When it opened while the launcher was up (uptime ms); 0 for one that was open before. */
        long openedAt;
        /** A window of its own that no tile shows now: just opened, or its tile is out of sight. */
        boolean inRow;
        /** A tile shows it, in {@link #paneFrame}. */
        boolean inPane;
        /** It asked for the whole screen and has it: told so, and told when that ends. */
        boolean fullScreen;
        /** Its tile had the whole screen before it asked, and keeps it when it asks no more. */
        boolean fullScreenBefore;
        /** It had the whole screen before the activity was built again; its tile is not back yet. */
        boolean fullScreenAwaited;
        /** It asked for the whole screen as it opened, before its tile was the one in use. */
        boolean wantsFullScreen;
        /** When the user took the whole screen back from it (uptime ms); 0 for never. */
        long fullScreenEndedAt;
        /** Its tile's frame is on screen. */
        boolean paneShown;
        @Nullable LinuxWindowPageView paneFrame;
        /** The colour its app's last row had when it was last one colour, 0 for none or a window shown at its own size. */
        int bottomRow;
        /** Its TextureView; while promoted a SurfaceView stands below it ({@link LinuxLayers}). */
        @Nullable View view;
        /** The TextureView's Surface, kept while its texture lives (the swap re-points the host at it). */
        @Nullable Surface surface;
        /** The host told that this window's posted pixels are all opaque ({@code onWindowOpaque}). */
        boolean opaque;
        /** The corner squares it leaves see-through, view px ({@code onWindowClearCorner}); 0 for none. */
        int clearCorner;
        int sentWidth;
        int sentHeight;
        float sentScale;
        /** The scale it was fitted with in a tile of {@link #fitSlotW} x {@link #fitSlotH}, where its own is {@link #fitOwn}. */
        float fitKept;
        float fitOwn;
        int fitSlotW;
        int fitSlotH;
        /** The scale in force when it last reported its drawn size: the one that size is in px of. */
        float drawnScale;
        /** The button a mouse holds down in it, 0 for none. */
        int mouseButton;
        final int[] slots = new int[MAX_POINTS];
        final float[] xs = new float[MAX_POINTS];
        final float[] ys = new float[MAX_POINTS];
        /** The touch mode this gesture took at its first finger ({@link LinuxTouchModes}). */
        @NonNull String touchMode = X11AppSettings.TOUCH_TOUCH;
        /** Direct and Trackpad: the fingers as a mouse, and their positions in view pixels. */
        @Nullable LinuxTouchPointer touchPointer;
        @Nullable LinuxTouchPointer.Sink pointerSink;
        @Nullable LinuxPointerCursor cursor;
        /** The own-layer view that takes this window's input while it stands ({@code dressLayer}). */
        @Nullable View layerView;
        /** The mouse pointer's look over this window, as the app asked ({@code PointerIcon.TYPE_*}). */
        int pointerIcon = PointerIcon.TYPE_ARROW;
        final float[] viewXs = new float[MAX_POINTS];
        final float[] viewYs = new float[MAX_POINTS];

        Win(long id) {
            this.id = id;
        }

        /** Its view is laid out at its drawn size by {@link #placeFixed}, not filling the slot. */
        boolean isFixed() {
            return windowClass == ILinuxWindows.WINDOW_CLASS_FIXED;
        }

        /** Its view is laid out bigger than its slot and shown smaller ({@link #placeMain}). */
        boolean fitted;

        /**
         * Its view is laid out at a size of its own, not its slot's: {@link #isFixed}, {@link #fitted}, or a
         * dialog over its parent or over the page in front ({@link #placeDialog}). Its scale is
         * chosen for that slot's width ({@link LinuxWindowRow#scaleWidth}).
         */
        boolean atOwnSizeInSlot() {
            return isFixed() || fitted || !layer && !inRow && !inPane;
        }

        /** A dialog drawn in its parent's slot: no window of its own, nor over the page in front. */
        boolean overParent() {
            return parentId != 0 && !inRow && !inPane && !floating && !layer;
        }

        boolean scales() {
            return (flags & ILinuxWindows.WINDOW_X11) == 0;
        }

        /**
         * A Wayland desktop's window, by its launch tag ({@link WaylandAppRunner#isWaylandDesktopWindow}).
         * Asked late rather than at creation: the runner matches the window to its launch in its
         * own callback, which may come after this controller's. Once known it stays.
         */
        boolean isWaylandDesktop() {
            if (!waylandDesktop) {
                waylandDesktop = WaylandAppRunner.shared(context).isWaylandDesktopWindow(id);
            }
            return waylandDesktop;
        }

        @NonNull
        View view() {
            View v = view;
            if (v == null) {
                LinuxWindowTexture t = new LinuxWindowTexture(context);
                t.setLayer(new LinuxWindowTexture.Layer() {
                    @Override public boolean onLayer() {
                        return LinuxWindowsController.this.layer.onLayer(id);
                    }

                    @Override public void demote() {
                        LinuxWindowsController.this.layer.demoteFor(id);
                    }
                });
                t.setOpaque(false);
                t.setSurfaceTextureListener(this);
                v = t;
                v.setOnTouchListener((tv, e) -> onTouch(tv, this, e));
                v.setOnGenericMotionListener((tv, e) -> onGenericMotion(this, e));
                wearPointerIcon(v, pointerIcon);
                view = v;
            }
            return v;
        }

        @Override
        public void onSurfaceTextureAvailable(@NonNull SurfaceTexture texture, int w, int h) {
            surface = new Surface(texture);
            if (service == null) return;
            try {
                sendConfigure(this, w, h);
                service.setSurface(id, surface);
                service.setVisible(id, drawsNow(this));
                if (drawsNow(this)) outputScaleIs(this);
            } catch (RemoteException ignored) {
            }
        }

        @Override
        public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture texture, int w, int h) {
            View sized = view;
            if (com.termux.app.window.AtOnce.on() && sized != null) {
                // A look at another place: the app hears of the size it has once that is over, which is mostly the one it had.
                sized.post(() -> configure(sized.getWidth(), sized.getHeight()));
            } else {
                configure(w, h);
            }
        }

        private void configure(int w, int h) {
            try {
                sendConfigure(this, w, h);
            } catch (RemoteException ignored) {
            }
        }

        @Override
        public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture texture) {
            if (service != null) {
                try {
                    service.setSurface(id, null);
                } catch (RemoteException ignored) {
                }
            }
            if (surface != null) {
                surface.release();
                surface = null;
            }
            // Its buffers go with the texture; the host keeps the last frame.
            return true;
        }

        @Override
        public void onSurfaceTextureUpdated(@NonNull SurfaceTexture texture) {
            // The frames the TextureView picked up, for a perfetto trace; same id as the host's counters.
            if (Build.VERSION.SDK_INT >= 29 && Trace.isEnabled()) {
                Trace.setCounter("Wl.texFrames:" + id, ++texFrames);
            }
            LinuxWindowsController.this.layer.onTextureFrame(id);
            refresh.onFrame();
        }
    }

    @NonNull private final Context context;
    @NonNull private final Host host;
    /**
     * Keeps every Linux window drawn in its own view while {@code held} (edit mode's miniature: a
     * window on its own surface would not scale with the desktop); released, they may be promoted again.
     */
    public void holdInViews(boolean held) {
        layer.hold(held);
    }

    @NonNull private final LinuxLayers layer;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** The compositor's process id (onAttached), 0 before it said. */
    private int hostPid;
    /** Which windows ask for the user; keyed by window id. */
    private final PaneAttention attention = new PaneAttention();
    /** Close asked and not yet answered, per window: the offer of Force close waits on it. */
    private final LongSparseArray<Runnable> forceCloseDue = new LongSparseArray<>();
    private final LongSparseArray<Win> windows = new LongSparseArray<>();
    /** The least size each window's app says it can draw at ({@code onWindowLeastSize}); told before its window is. */
    private final LongSparseArray<int[]> leastSizes = new LongSparseArray<>();
    @Nullable private ILinuxWindows service;
    @Nullable private IBinder binder;
    /** The live binding to the host; null when not listening. A dead one is replaced, never reused. */
    @Nullable private HostConnection connection;
    @Nullable private PaneSurfaceStyle paneStyle;
    private long focusedId;
    @Nullable private com.termux.app.x11.X11AppSettingsStore appSettings;
    @Nullable private LinuxTouchModes touchModes;
    @Nullable private android.content.SharedPreferences.OnSharedPreferenceChangeListener touchModesListener;
    private final LinuxClipboardBridge clipboard;
    /** The screen stays on while a window that holds an idle inhibitor is on it. */
    private final LinuxIdleInhibit idle;
    /** The faster refresh while a window's frames flow. */
    private final LinuxRefreshVote refresh;
    private final int[] dialogFrame = new int[4];
    private final int[] fixedFrame = new int[4];
    private final int[] fitSize = new int[2];
    /** The scale of the host's output ({@link #outputScaleIs}); 0 before any window gave it one. */
    private float outputScale;
    /** The page in front, as the wall last told ({@link #setFrontPage}). */
    @Nullable private PageKind frontKind;
    private int frontPageId = -1;
    private boolean overlayWatched;
    private boolean replacePosted;
    /** Re-places the windows whose frame follows their slot, once per layout pass of it. */
    private final Runnable replaceAll = () -> {
        replacePosted = false;
        for (int i = 0; i < windows.size(); i++) {
            Win w = windows.valueAt(i);
            if (w.floating && w.overShown || w.overParent()) placeDialog(w);
            else placeInSlot(w);
        }
    };
    private final View.OnLayoutChangeListener slotWatcher = (v, l, t, r, b, ol, ot, or, ob) -> {
        if (r - l == or - ol && b - t == ob - ot) return;
        // Posted: a layout pass must not ask for another.
        if (!replacePosted) {
            replacePosted = true;
            main.post(replaceAll);
        }
    };
    /** The icons Linux apps set at run time, and the one answer for a window's icon ({@link #windowIcon}). */
    private final LinuxWindowIcons icons = new LinuxWindowIcons();
    /** A page's size as the wall last told ({@link #setPageSize}); 0 before. */
    private int pageWidth;
    private int pageHeight;
    /** The page size last sent to the host; reset on every attach. */
    private int sentPageWidth;
    private int sentPageHeight;
    private float sentPageScale;

    /** Which window's text field has focus, and whether a field raised the keyboard. */
    private final LinuxTextFieldPolicy textFields = new LinuxTextFieldPolicy();
    private final Runnable lowerDue = this::lowerKeyboardIfDue;
    /** The focused field's content hint and purpose, for the phone keyboard's input type. */
    private int fieldHint;
    private int fieldPurpose;
    /** The view serving the phone keyboard's connection to the focused field; null for none. */
    @Nullable private View phoneView;

    private final LinuxWindowKeys.Sink keySink = (keyCode, down) -> sendKey(keyCode, down);
    private final TerminalKeyEventHandler.KeyValueInterceptor keys =
        new TerminalKeyEventHandler.KeyValueInterceptor() {
            @Override
            public boolean interceptKeyValue(@NonNull juloo.keyboard2.KeyValue value, boolean ctrl,
                                             boolean alt, boolean shift) {
                if (!focusedIsPane() && !focusedIsFloating()) return false;
                // The launcher's keys (a tool: key such as the space bar's palette swipe, the
                // keyboard's own) go on to the host, as over the Display.
                if (com.termux.app.terminal.inappkeyboard.FieldKeys.isLauncherSide(value)) return false;
                // In a text field typed text goes as text, so any character reaches it; keys and
                // chords stay key presses.
                String text = textFields.typesText(focusedId) ? LinuxWindowKeys.typedText(value, ctrl, alt) : null;
                if (text != null) sendText(text);
                else LinuxWindowKeys.send(value, ctrl, alt, shift, false, focusedPasteWithShift(), keySink);
                return true;
            }

            /** Chords go to the app whole, as X11 forwarding does. */
            @Override
            public boolean yieldsToBindings() {
                return false;
            }

            /** But for the launcher's: a leader chord, or one the user bound (AppWindowStrokes). */
            @Override
            public boolean yieldsToBindings(@NonNull android.view.KeyEvent chord) {
                return com.termux.app.terminal.TerminalKeyBindingResolver.offersKeyboardChordOverAppWindow(chord);
            }
        };

    private final IBinder.DeathRecipient death = () -> main.post(this::hostGone);

    /**
     * One binding to the host. Android delivers a host that is created again to a binding only
     * while that binding lives; a host destroyed in the ordinary way (stopped, then unbound by the
     * runner) ends it with {@link #onBindingDied}, so each binding gets its own object and a late
     * call from a dead one is ignored.
     */
    private final class HostConnection implements ServiceConnection {
        @Override
        public void onServiceConnected(ComponentName name, IBinder b) {
            if (this != connection || b == null) return;
            unlink();
            binder = b;
            service = ILinuxWindows.Stub.asInterface(b);
            Log.i(LOG_TAG, "launcher attached to the Linux windows host");
            try {
                b.linkToDeath(death, 0);
                sentPageWidth = 0;
                sendPageSize();
                service.addCallback(callback);
            } catch (RemoteException e) {
                hostGone();
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            if (this != connection) return;
            hostGone();
        }

        @Override
        public void onBindingDied(ComponentName name) {
            if (this != connection) return;
            Log.i(LOG_TAG, "the Linux windows host ended; listening for the next one");
            if (service != null) hostGone();
            unbind();
            bind();
        }
    }

    /** Host events arrive on binder threads; everything is handled on the main thread. */
    private final ILinuxWindowsCallback.Stub callback = new ILinuxWindowsCallback.Stub() {
        @Override
        public void onAttached(int interfaceVersion, int hostPid) {
            main.post(() -> {
                LinuxWindowsController.this.hostPid = hostPid;
                if (interfaceVersion == ILinuxWindows.VERSION) return;
                Log.w(LOG_TAG, "host speaks version " + interfaceVersion + ", the launcher " + ILinuxWindows.VERSION);
                hostGone();
            });
        }

        @Override
        public void onHostState(int state, String message) {
            main.post(() -> {
                if (state == ILinuxWindows.STATE_RUNNING) clipboard.pushCurrent();
                if (state == ILinuxWindows.STATE_DIED || state == ILinuxWindows.STATE_STOPPED) dropWindows(state == ILinuxWindows.STATE_DIED);
            });
        }

        @Override
        public void onWindowCreated(long id, String title, String appId, int clientPid, int flags, long parentId) {
            main.post(() -> windowCreated(id, title, appId, clientPid, flags, parentId));
        }

        @Override
        public void onWindowChanged(long id, String title, String appId, int width, int height) {
            main.post(() -> windowChanged(id, title, appId, width, height));
        }

        @Override
        public void onWindowDestroyed(long id) {
            main.post(() -> windowDestroyed(id));
        }

        @Override
        public void onSurfacePresented(long id, int token) {
            main.post(() -> layer.onPresented(id, token));
        }

        @Override
        public void onLayerBytes(long id, long bytes) {
            main.post(() -> layer.onLayerBytes(id, bytes));
        }

        @Override
        public void onLayerLost(long id) {
            main.post(() -> layer.onLayerLost(id));
        }

        @Override
        public void onPointerIcon(long id, int icon) {
            main.post(() -> {
                Win w = windows.get(id);
                if (w == null || w.pointerIcon == icon) return;
                w.pointerIcon = icon;
                wearPointerIcon(w.view, icon);
                wearPointerIcon(w.layerView, icon);
            });
        }

        @Override
        public void onWindowPicture(long id, int width, int height, int[] argb) {
            main.post(() -> {
                PictureListener listener = pictureListener;
                if (listener != null && windows.get(id) != null) listener.pictureChanged(id, width, height, argb);
            });
        }

        @Override
        public void onIdleStopRefused() {}

        @Override
        public void onWindowOpaque(long id, boolean opaque) {
            main.post(() -> {
                Win w = windows.get(id);
                if (w == null || w.opaque == opaque) return;
                w.opaque = opaque;
                layer.recheck();
            });
        }

        @Override
        public void onWindowClearCorner(long id, int px) {
            main.post(() -> {
                Win w = windows.get(id);
                if (w == null || w.clearCorner == px) return;
                w.clearCorner = px;
                layer.recheck();
            });
        }

        @Override
        public void onWindowLeastSize(long id, int width, int height) {
            main.post(() -> {
                leastSizes.put(id, new int[] {width, height});
                Win w = windows.get(id);
                if (w != null) rescale(w);
            });
        }

        @Override
        public void onWindowEdgeRows(long id, int top, int bottom) {
            main.post(() -> {
                Win w = windows.get(id);
                if (w == null) return;
                // A window shown at its own size leaves its glass round it. A row that is not one
                // colour (a cursor on a terminal's last line) leaves the colour it had.
                if (w.isFixed()) w.bottomRow = 0;
                else if (bottom != 0) w.bottomRow = bottom;
                if (w.paneFrame != null) w.paneFrame.setBottomRow(w.bottomRow);
                EdgeRowListener listener = edgeRowListener;
                if (listener != null) listener.edgeRowsChanged(id, top, bottom);
            });
        }

        @Override
        public void onXDisplay(String display) {}

        @Override
        public void onFullscreenRequest(long id, boolean fullscreen) {
            main.post(() -> fullScreenAsked(id, fullscreen, SystemClock.uptimeMillis()));
        }

        // Moving and the window's menu are the desktop's own: an app's request for one is not taken.
        @Override
        public void onMoveRequest(long id) {}

        @Override
        public void onWindowMenuRequest(long id) {}

        @Override
        public void onTextInput(long id, boolean active, int contentHint, int contentPurpose) {
            main.post(() -> textFieldChanged(id, active, contentHint, contentPurpose));
        }

        @Override
        public void onActivationRequest(long id) {
            // An app asked for its window (a second `firefox URL`, a file opened in a running
            // app): the same as opening it again.
            main.post(() -> activationAsked(id));
        }

        @Override
        public void onIdleInhibit(long id, boolean inhibited) {
            main.post(() -> {
                if (windows.get(id) == null) return;
                idle.inhibit(id, inhibited);
                syncIdle();
            });
        }

        @Override
        public void onAttention(long id, boolean on) {
            main.post(() -> attentionAsked(id, on));
        }

        @Override
        public void onWindowIcon(long id, String name, int edge, int[] argb) {
            main.post(() -> windowIconSet(id, name, edge, argb));
        }

        @Override
        public void onWindowLayer(long id, int anchor, int keyboard, int marginTop, int marginRight,
                                  int marginBottom, int marginLeft, int width, int height) {
            main.post(() -> windowLayer(id, anchor, keyboard,
                new int[] {marginTop, marginRight, marginBottom, marginLeft}, width, height));
        }

        @Override
        public void onClipboardText(String text) {
            main.post(() -> clipboard.fromLinux(text));
        }

        // Processes and notes are the runner's (WaylandAppRunner), which tells this controller
        // when a window's app comes back (windowAppRestored).
        @Override
        public void onAppStarted(long token, String tag, int pid) {}

        @Override
        public void onAppExited(long token, String tag, int exitCode) {}

        @Override
        public void onWindowNote(long id, String note) {}

        @Override
        public void onReplayEnd() {
            main.post(() -> {
                Runnable listener = replayEnded;
                if (listener != null) listener.run();
                // Every window met again has its tile now, or has none.
                for (int i = 0; i < windows.size(); i++) windows.valueAt(i).fullScreenAwaited = false;
                onTilesLaidOut();
            });
        }
    };

    /**
     * A launcher that restarted while window {@code id}'s app ran has learnt the app, or the scale
     * kept for the window, from the host: the window draws at that scale again.
     */
    private void windowAppRestored(long id) {
        Win w = windows.get(id);
        if (w != null) rescale(w);
    }

    private final WaylandAppRunner.WindowAppListener windowAppListener = this::windowAppRestored;

    /**
     * Whether the Paste key presses Ctrl+Shift+V in a window of {@code appId} (the window's class,
     * as X11 reads it): the app's own Paste shortcut, else the display's.
     */
    public interface PasteShortcuts {
        boolean withShift(@NonNull String appId);
    }

    @NonNull private PasteShortcuts pasteShortcuts = appId -> false;

    /** Who asks the display for its faster refresh while a window animates ({@link #setRefreshListener}). */
    public interface RefreshListener {
        /**
         * Ask for the display's faster refresh ({@code on}) while a Linux window animates, and
         * let the system choose again ({@link LinuxRefreshVote}).
         */
        void wantTopRefresh(boolean on);
    }

    @Nullable private RefreshListener refreshListener;

    public void setRefreshListener(@Nullable RefreshListener listener) {
        refreshListener = listener;
    }

    /** Where the solid colours of a window's first and last row go ({@link #setEdgeRowListener}). */
    public interface EdgeRowListener {
        /**
         * Window {@code id}'s first and last row are each one solid opaque colour ({@code 0xFFRRGGBB})
         * or not (0), as the host last read them: a titlebar facing the row wears it.
         */
        void edgeRowsChanged(long id, int top, int bottom);
    }

    @Nullable private EdgeRowListener edgeRowListener;

    public void setEdgeRowListener(@Nullable EdgeRowListener listener) {
        edgeRowListener = listener;
    }

    /** Where the small picture of the window {@link #followPicture} names goes. */
    public interface PictureListener {
        /** Window {@code id} shows {@code argb} now, {@code width} x {@code height} pixels small, row by row. */
        void pictureChanged(long id, int width, int height, @NonNull int[] argb);

        /** Window {@code id} is gone; another may take its number. */
        void pictureGone(long id);
    }

    @Nullable private PictureListener pictureListener;

    public void setPictureListener(@Nullable PictureListener listener) {
        pictureListener = listener;
    }

    /** The followed window and whether it is followed as it changes; none once that window is gone. */
    private long followedId;
    private boolean followedLive;

    /**
     * Asks the host for a small picture of window {@code id} (0: of none), and for another after
     * each change while {@code live}: {@link PictureListener} hears them.
     */
    public void followPicture(long id, boolean live) {
        if (id == followedId && live == followedLive) return;
        ILinuxWindows s = service;
        if (s == null) return;
        followedId = id;
        followedLive = live;
        try {
            s.followPicture(id, live);
        } catch (RemoteException ignored) {
        }
    }

    private void dropPicture(long id) {
        if (followedId == id) {
            followedId = 0L;
            followedLive = false;
        }
        if (pictureListener != null) pictureListener.pictureGone(id);
    }

    /** The Paste key follows each app's Paste shortcut through {@code shortcuts}; null is Ctrl+V. */
    public void setPasteShortcuts(@Nullable PasteShortcuts shortcuts) {
        pasteShortcuts = shortcuts != null ? shortcuts : appId -> false;
    }

    /**
     * Told when the host finished replaying the windows it ran before this launcher registered:
     * every one of them has been through {@link Host#addWindow} by then. The tiling desktop
     * (#419) slots them back into their saved windows. Null tells nobody.
     */
    @Nullable private Runnable replayEnded;

    public void setReplayEndedListener(@Nullable Runnable listener) {
        replayEnded = listener;
    }

    public LinuxWindowsController(@NonNull Context context, @NonNull Host host) {
        this.context = context;
        this.host = host;
        this.clipboard = new LinuxClipboardBridge(context, this::sendClipboardText);
        this.idle = new LinuxIdleInhibit(on -> host.keepScreenOn(on));
        this.refresh = new LinuxRefreshVote(on -> {
            RefreshListener l = refreshListener;
            if (l != null) l.wantTopRefresh(on);
        }, new LinuxRefreshVote.Clock() {
            @Override public long nowMs() { return SystemClock.uptimeMillis(); }
            @Override public void postDelayed(@NonNull Runnable r, long delayMs) { main.postDelayed(r, delayMs); }
            @Override public void cancel(@NonNull Runnable r) { main.removeCallbacks(r); }
        });
        attention.setListener(id -> {
            windowsChanged();
            host.attentionChanged();
        });
        this.layer = new LinuxLayers(context, layerHost);
    }

    /**
     * Listens to the host from now on, without starting it. Places left by an earlier launcher
     * process go first; a running host replays its windows, which get theirs back.
     */
    public void start() {
        host.removeAllWindows();
        WaylandAppRunner.shared(context).setWindowAppListener(windowAppListener);
        if (connection != null) return;
        bind();
    }

    /**
     * How the activity binds the host: without creating it (no {@code BIND_AUTO_CREATE}: the binding
     * waits for the runner to start one), and important, so the host's process takes the launcher's
     * scheduling group while the launcher is in front. Bound plainly it ran in the foreground group,
     * on the little cores of a big.LITTLE phone: on pong its thread spent 99% of a scroll on cpu0-3,
     * and a touch waited behind its frame copy (p90 7 ms between the launcher and the host).
     */
    static final int HOST_BIND_FLAGS = Context.BIND_IMPORTANT;

    /** Binds the host with {@link #HOST_BIND_FLAGS}. */
    private void bind() {
        HostConnection c = new HostConnection();
        connection = c;
        boolean bound;
        try {
            bound = context.bindService(new Intent(context, LinuxWindowsService.class), c, HOST_BIND_FLAGS);
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "cannot reach the Linux windows host: " + e);
            bound = false;
        }
        if (!bound) {
            connection = null;
            unbindQuietly(c);
        }
    }

    private void unbind() {
        HostConnection c = connection;
        connection = null;
        if (c != null) unbindQuietly(c);
    }

    private void unbindQuietly(@NonNull ServiceConnection c) {
        try {
            context.unbindService(c);
        } catch (IllegalArgumentException ignored) {
        }
    }

    /** Stops listening; the apps keep running in the host. */
    public void stop() {
        WaylandAppRunner.shared(context).clearWindowAppListener(windowAppListener);
        applyTextField(textFields.dropped());
        idle.clear();
        refresh.stop();
        for (int i = forceCloseDue.size() - 1; i >= 0; i--) main.removeCallbacks(forceCloseDue.valueAt(i));
        forceCloseDue.clear();
        attention.retain(java.util.Collections.emptySet());
        for (int i = 0; i < windows.size(); i++) detachViews(windows.valueAt(i));
        if (service != null) {
            try {
                service.removeCallback(callback);
            } catch (RemoteException ignored) {
            }
        }
        unlink();
        unbind();
        service = null;
        clipboard.setInFront(false);
        windows.clear();
        leastSizes.clear();
        outputScale = 0f;
        icons.clear();
        windowsChanged();
    }

    /** The apps the user opened whose windows are still coming up. */
    private final LinuxOpenings openings = new LinuxOpenings();

    @Override public void appOpening(@NonNull String app, @Nullable String name) {
        openings.opened(app, name, host.moves(), SystemClock.uptimeMillis());
    }

    /**
     * An app asked for its window. Some ask several times as they start (Firefox), for a window that
     * was shown as it opened, or opened aside: such a request says nothing new, and would take back
     * a user who has left it since.
     */
    private void activationAsked(long id) {
        Win w = windows.get(id);
        Win parent = w == null || w.parentId == 0 ? null : windows.get(w.parentId);
        if (parent != null) w = parent;
        if (w != null && w.openedAt > 0L && LinuxOpenings.isOpening(w.openedAt, SystemClock.uptimeMillis())) {
            Log.i(LOG_TAG, "Linux window " + id + " asks to come in front as it starts: left where it is");
            return;
        }
        showWindow(id);
    }

    // ---- full screen: what an app asks (a video's own button, a game as it starts) --------------

    /** How long after the user ends an app's full screen another ask of it is not taken, ms. */
    static final long FULL_SCREEN_AGAIN_MS = 1000L;

    /**
     * The windows whose apps have the whole screen, with {@link Win#fullScreenBefore}. Of the
     * process, as the desktop's tiles are: an activity built again (a switch to dark, another
     * font size) meets them as they were.
     */
    private static final Map<Long, Boolean> sFullScreen = new HashMap<>();

    @VisibleForTesting
    static void forgetFullScreen() {
        sFullScreen.clear();
    }

    /**
     * Window {@code id}'s app asks for the whole screen, or to give it back. The window in use gets
     * it, a Float too; one that is just opening gets it once it is ({@link #setPaneFocus}); any
     * other keeps its place. A dialog and a desktop (which draws its own windows) never do. The app
     * is told what it has each time: the host leaves the answer to the launcher.
     */
    private void fullScreenAsked(long id, boolean on, long nowMs) {
        Win w = windows.get(id);
        if (w == null) return;
        if (!on) {
            w.wantsFullScreen = false;
            if (!w.fullScreen) {
                tellFullScreen(w);
                return;
            }
            boolean back = !w.fullScreenBefore;
            endFullScreen(w);
            if (back) giveTheScreen(id, false);
            return;
        }
        if (w.fullScreen) {
            tellFullScreen(w);
            return;
        }
        // An app that asks again as it hears its full screen ended would never let the user out.
        boolean again = w.fullScreenEndedAt > 0L && nowMs - w.fullScreenEndedAt < FULL_SCREEN_AGAIN_MS;
        boolean may = !again && !w.floating && !w.overParent() && !w.isWaylandDesktop()
            && !WaylandDesktopServer.isRootfulTitle(w.title);
        boolean before = may && hasTheScreen(id);
        if (!before && !(may && giveTheScreen(id, true))) {
            w.wantsFullScreen = may && w.openedAt > 0L && LinuxOpenings.isOpening(w.openedAt, nowMs);
            tellFullScreen(w);
            return;
        }
        w.wantsFullScreen = false;
        w.fullScreen = true;
        w.fullScreenBefore = before;
        sFullScreen.put(id, before);
        tellFullScreen(w);
    }

    /** The desktop laid its tiles out again: an app whose tile gave the whole screen back hears it. */
    public void onTilesLaidOut() {
        for (int i = 0; i < windows.size(); i++) {
            Win w = windows.valueAt(i);
            if (!w.fullScreen || w.fullScreenAwaited || hasTheScreen(w.id)) continue;
            w.fullScreenEndedAt = SystemClock.uptimeMillis();
            endFullScreen(w);
        }
    }

    private boolean giveTheScreen(long id, boolean on) {
        LinuxFullScreen tiles = host.fullScreen();
        return tiles != null && tiles.setLinuxFullScreen(id, on);
    }

    private boolean hasTheScreen(long id) {
        LinuxFullScreen tiles = host.fullScreen();
        return tiles != null && tiles.isLinuxFullScreen(id);
    }

    private void endFullScreen(@NonNull Win w) {
        w.fullScreen = false;
        w.fullScreenBefore = false;
        sFullScreen.remove(w.id);
        tellFullScreen(w);
    }

    private void tellFullScreen(@NonNull Win w) {
        if (service == null) return;
        try {
            service.setFullscreen(w.id, w.fullScreen);
        } catch (RemoteException e) {
            Log.w(LOG_TAG, "Linux window " + w.id + " did not hear of its full screen", e);
        }
    }

    /** Opening an app that is already open goes to its window; false when it has none here. */
    @Override public boolean showWindow(long id) {
        Win w = windows.get(id);
        if (w == null) return false;
        if (w.floating) {
            showOver(w);
            return true;
        }
        if (w.parentId != 0 && windows.get(w.parentId) != null) w = windows.get(w.parentId);
        host.goToWindow(w.id);
        return true;
    }

    /** Window {@code id}'s app; null for a window that is gone, and for a layer surface, which is none. */
    @Nullable
    public App appOf(long id) {
        Win w = windows.get(id);
        return w == null || w.layer ? null : new App(labelOf(w), w.appId);
    }

    /** What window {@code w} is called: its app's name, else its app id. */
    @NonNull
    private String labelOf(@NonNull Win w) {
        String name = w.appId.isEmpty() ? null : host.appName(w.appId);
        return LinuxWindowRow.chipLabel(name, w.appId, context.getString(R.string.linux_window_app));
    }

    // ---- closing ----------------------------------------------------------------------------

    /**
     * Asks window {@code id}'s app to close, and watches for it not to: {@link
     * LinuxForceClosePolicy#OFFER_AFTER_MS} later a window still open with no dialog of its own
     * is offered Force close. A second Close starts the wait again.
     */
    public void askClose(long id) {
        Win w = windows.get(id);
        if (service == null || w == null) return;
        try {
            service.close(id);
        } catch (RemoteException ignored) {
            return;
        }
        cancelForceClose(id);
        Runnable due = () -> {
            forceCloseDue.remove(id);
            Win still = windows.get(id);
            if (!LinuxForceClosePolicy.shouldOffer(still != null, still != null && hasOwnDialog(id),
                    still == null ? 0 : still.clientPid, android.os.Process.myPid(), hostPid)) return;
            host.offerForceClose(labelOf(still), () -> forceClose(id));
        };
        forceCloseDue.put(id, due);
        main.postDelayed(due, LinuxForceClosePolicy.OFFER_AFTER_MS);
    }

    private void cancelForceClose(long id) {
        Runnable due = forceCloseDue.get(id);
        if (due == null) return;
        main.removeCallbacks(due);
        forceCloseDue.remove(id);
    }

    /** The app shows a toplevel of its own over this window: it is asking the user, not hanging. */
    private boolean hasOwnDialog(long id) {
        for (int i = 0; i < windows.size(); i++) if (windows.valueAt(i).parentId == id) return true;
        return false;
    }

    /** Ends the process of window {@code id}'s app; the compositor then sees the window go. */
    private void forceClose(long id) {
        Win w = windows.get(id);
        if (w == null || !LinuxForceClosePolicy.canKill(w.clientPid, android.os.Process.myPid(), hostPid)) return;
        try {
            android.os.Process.killProcess(w.clientPid);
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "force close of window " + id + " failed", e);
        }
    }

    /** An app asks for the user without being brought forward; nothing happens for the window the user is on. */
    private void attentionAsked(long id, boolean on) {
        if (windows.get(id) == null) return;
        if (on && focusedId == id) return;
        attention.set((int) id, PaneAttention.Cause.URGENT, on);
    }

    /** Whether Linux window {@code id} asks for the user (its mark says so). */
    public boolean asksForUser(long id) {
        return attention.isSet((int) id);
    }

    /**
     * The screen stays on while a window with an idle inhibitor draws. Asked wherever that may
     * change (a tile shown or hidden, a window opening or going), so a window leaving the screen or
     * closing lets go; nothing is touched unless the answer changed.
     */
    private void syncIdle() {
        if (!idle.any() && !idle.isOn()) return;
        idle.update(id -> {
            Win w = windows.get(id);
            return w != null && drawsNow(w);
        });
    }

    /** A window opened or went, moved in or out of a tile, or its app, icon or attention changed. */
    private void windowsChanged() {
        syncIdle();
        host.windowsChanged();
    }

    // ---- host events --------------------------------------------------------------------------

    /** How many dialogs deep {@link #placedParent} looks; a chain is never this long. */
    private static final int MAX_DIALOG_DEPTH = 8;

    /**
     * The window whose place a dialog of {@code parentId} is drawn in: {@code parentId} itself,
     * or, while that is a dialog drawn over its own parent, the window up the chain that is not.
     */
    private long placedParent(long parentId) {
        long id = parentId;
        for (int depth = 0; depth < MAX_DIALOG_DEPTH; depth++) {
            Win p = windows.get(id);
            if (p == null || !p.overParent()) break;
            id = p.parentId;
        }
        return id;
    }

    private void windowCreated(long id, String title, String appId, int clientPid, int flags, long parentId) {
        if (windows.get(id) != null) return;
        // A dialog of a dialog is drawn in the same place as the first, over the window that has
        // one: a dialog has no place of its own for another to wait for.
        long namedParent = parentId;
        parentId = placedParent(parentId);
        Win w = new Win(id);
        w.openedOver = namedParent;
        w.title = title == null ? "" : title;
        w.appId = appId == null ? "" : appId;
        w.flags = flags;
        w.clientPid = clientPid;
        w.parentId = parentId;
        w.windowClass = LinuxWindowRow.windowClass(flags);
        windows.put(id, w);
        outputScaleIs(w);
        // Starts the class's Paste shortcut resolving, so the first Paste key finds it kept.
        if (!w.appId.isEmpty()) pasteShortcuts.withShift(w.appId);
        if (LinuxWindowRow.isLayer(flags)) {
            // Shown when the host says where it stands (windowLayer); it never joins the row.
            w.layer = true;
            w.floating = true;
            Log.i(LOG_TAG, "Linux layer surface " + id + " (" + w.appId + ") opens");
            return;
        }
        int placement = LinuxWindowRow.placement(w.windowClass, parentId, windows.get(parentId) != null);
        if (placement == LinuxWindowRow.PLACE_OVER_PARENT) {
            // A dialog: drawn over its parent's window, which shows it while in a tile; until then
            // it waits, and the parent's attachViews brings it.
            Win parent = windows.get(parentId);
            if (parent != null && parent.inPane) attachViews(parent);
            boolean shown = dialogShown(w);
            Log.i(LOG_TAG, "Linux window " + id + " (" + w.appId + ") opens over its parent " + parentId
                + (shown ? ", shown now" : ", waits for its parent's place"));
            // The dialog is what the user is in now, when they were in its window.
            Win focused = focusedId == 0 ? null : windows.get(focusedId);
            // A dialog nobody can see (its parent is off screen) takes no keys.
            if (parent != null && shown && LinuxWindowRow.dialogTakesFocus(focusedId, parentId,
                focused != null && focused.overParent() && focused.parentId == parentId)) {
                focus(id);
            }
            return;
        }
        if (placement == LinuxWindowRow.PLACE_OVER_FRONT) {
            // A parentless dialog or a transient: over the page in front.
            w.parentId = 0;
            w.floating = true;
            Log.i(LOG_TAG, "Linux window " + id + " (" + w.appId + ") opens over the page in front");
            showOver(w);
            return;
        }
        // A window that was open before this launcher registered gets its place back without the
        // desktop moving to it; one that opens now is gone to, however soon after the host started.
        boolean replayed = LinuxWindowRow.replayed(flags);
        if (!replayed) w.openedAt = SystemClock.uptimeMillis();
        w.inRow = true;
        windowsChanged();
        Log.i(LOG_TAG, "Linux window " + id + " (" + w.appId + ") opens" + (replayed ? ", replayed" : ""));
        if (replayed) {
            Boolean before = sFullScreen.get(w.id);
            w.fullScreen = w.fullScreenAwaited = before != null;
            w.fullScreenBefore = before != null && before;
            // After a restart nothing has the whole screen, whatever the app was last told; and what
            // it asked while no launcher listened is answered.
            tellFullScreen(w);
            addWindow(w.id, false);
        } else {
            openWindow(w, false);
        }
    }

    /** {@link Host#addWindow}, saying which app it is. */
    private void addWindow(long id, boolean goTo) {
        App app = appOf(id);
        host.addWindow(id, goTo, app == null ? null : app.appId, app == null ? null : app.label);
    }

    /** Window {@code w} just opened: the user is taken to it, unless they went elsewhere after opening its app. */
    private void openWindow(@NonNull Win w, boolean asked) {
        WaylandAppRunner runner = WaylandAppRunner.shared(context);
        String app = runner.appFor(w.id);
        if (app == null) app = runner.appOfProcess(w.clientPid);
        if (app == null && !asked && openings.any()) {
            // The runner may hear of the window just after this does: ask again after it.
            main.post(() -> {
                if (windows.get(w.id) == w) openWindow(w, true);
            });
            return;
        }
        int before = host.moves();
        if (!openings.wentOn(app, before, SystemClock.uptimeMillis())) {
            addWindow(w.id, true);
            openings.movedBy(before, host.moves());
            return;
        }
        String tapped = openings.nameOf(app);
        String name = tapped == null ? labelOf(w) : tapped;
        host.addWindowAside(w.id, w.appId, labelOf(w), () -> {
            attention.set((int) w.id, PaneAttention.Cause.URGENT, true);
            AppNotice.undoable(context, context.getString(R.string.linux_window_opened_title, name),
                context.getString(R.string.linux_window_opened_hint), () -> showWindow(w.id),
                AppNoticeHostView.HOLD_LONG_MS, R.drawable.ic_ms_open_in_new);
        });
    }

    /**
     * Where layer surface {@code id} stands (once, after it was created): it is shown over the page
     * in front, placed by its anchors, size and margins ({@link LinuxWindowRow#layerFrame}), and a
     * surface that takes the keyboard (on demand or exclusive) gets it, as a touch on it would.
     */
    private void windowLayer(long id, int anchor, int keyboard, @NonNull int[] margins, int width, int height) {
        Win w = windows.get(id);
        if (w == null || !w.layer) return;
        w.layerAnchor = anchor;
        w.layerKeyboard = keyboard;
        System.arraycopy(margins, 0, w.layerMargins, 0, 4);
        w.layerWidth = width;
        w.layerHeight = height;
        showOver(w);
        if (keyboard != ILinuxWindows.LAYER_KEYBOARD_NONE) focus(w.id);
    }

    private void windowChanged(long id, String title, String appId, int width, int height) {
        Win w = windows.get(id);
        if (w == null) return;
        boolean wasDesktop = WaylandDesktopServer.isRootfulTitle(w.title);
        w.title = title == null ? "" : title;
        // A title that names the window a desktop late changes the scale it is configured at.
        if (wasDesktop != WaylandDesktopServer.isRootfulTitle(w.title)) rescale(w);
        boolean appChanged = !w.appId.equals(appId == null ? "" : appId);
        w.appId = appId == null ? "" : appId;
        boolean sized = w.width != width || w.height != height;
        w.width = width;
        w.height = height;
        w.drawnScale = w.sentScale;
        if (sized && (isDialogOfTile(w) || w.floating && w.overShown)) placeDialog(w);
        if (sized && w.isFixed()) placeFixed(w);
        if (sized && w.paneFrame != null) w.paneFrame.appDrew();
        if (appChanged) {
            if (!w.appId.isEmpty()) pasteShortcuts.withShift(w.appId);
            windowsChanged();
        }
    }

    /** The app set window {@code id}'s icon at run time, or took it away; the bars redress. */
    private void windowIconSet(long id, @Nullable String name, int edge, @Nullable int[] argb) {
        if (windows.get(id) == null) return;
        Bitmap pixels = null;
        if (edge > 0 && edge <= LINUX_ICON_MAX_EDGE_PX && argb != null && argb.length >= edge * edge) {
            try {
                pixels = Bitmap.createBitmap(argb, edge, edge, Bitmap.Config.ARGB_8888);
            } catch (RuntimeException | OutOfMemoryError e) {
                // Decoration: a bad icon is the entry's icon.
                pixels = null;
            }
        }
        // The store keeps it in colour, cut to 96 px, and derives the silhouette.
        icons.set(id, name == null || name.isEmpty() ? null : name, pixels);
        windowsChanged();
    }

    /** The most a run-time icon is read at, as the host hands it over. */
    private static final int LINUX_ICON_MAX_EDGE_PX = 192;

    /**
     * The one answer to "the icon of Linux window {@code id}": the icon its app set at run time,
     * else its desktop entry's by app id, else null (also while one is still resolving; the bars
     * redress when it lands). {@code form}: the silhouette or the colour icon;
     * the order is the same for both.
     */
    @Nullable
    public Bitmap windowIcon(long id, @NonNull LinuxWindowIcons.Form form) {
        Win w = windows.get(id);
        return w == null ? null : icons.iconOf(id, w.appId, form, host.iconLookup());
    }

    private void windowDestroyed(long id) {
        Win w = windows.get(id);
        if (w == null) return;
        boolean wasOverParent = w.overParent();
        layer.windowGone(id);
        detachViews(w);
        if (w.cursor != null) w.cursor.hide();
        windows.remove(id);
        sFullScreen.remove(id);
        leastSizes.remove(id);
        dropPicture(id);
        cancelForceClose(id);
        attention.clear((int) id);
        icons.drop(id);
        idle.forget(id);
        applyTextField(textFields.left(id, LinuxTextFieldPolicy.Cause.WINDOW_GONE));
        boolean wasFocused = focusedId == id;
        if (wasFocused) {
            focusedId = 0;
            clipboard.setInFront(false);
        }
        if (w.inRow || w.inPane) host.removeWindow(id);
        // A parent's dialogs lose their parent: each gets a place of its own.
        for (int i = 0; i < windows.size(); i++) {
            Win d = windows.valueAt(i);
            if (d.parentId != id) continue;
            d.parentId = 0;
            detachViews(d);
            if (LinuxWindowRow.placement(d.windowClass, 0L, false) == LinuxWindowRow.PLACE_OVER_FRONT) {
                d.floating = true;
                showOver(d);
                continue;
            }
            d.inRow = true;
            addWindow(d.id, false);
        }
        windowsChanged();
        // A dialog the user was in closes: the window it was over gets the keys back.
        if (wasFocused && wasOverParent) {
            long back = windows.get(w.openedOver) != null ? w.openedOver : w.parentId;
            if (windows.get(back) != null) focus(focusTarget(back));
        }
    }

    /** The host stopped or died: its windows leave their tiles, with a notice when it died. */
    private void dropWindows(boolean died) {
        boolean had = windows.size() > 0;
        applyTextField(textFields.dropped());
        idle.clear();
        refresh.stop();
        for (int i = 0; i < windows.size(); i++) {
            detachViews(windows.valueAt(i));
            dropPicture(windows.keyAt(i));
        }
        windows.clear();
        sFullScreen.clear();
        leastSizes.clear();
        outputScale = 0f;
        icons.clear();
        focusedId = 0;
        clipboard.hostGone();
        host.removeAllWindows();
        windowsChanged();
        if (died && had) host.notice(context.getString(R.string.linux_windows_stopped));
    }

    private void hostGone() {
        boolean had = windows.size() > 0;
        layer.reset();
        unlink();
        service = null;
        dropWindows(false);
        if (had) host.notice(context.getString(R.string.linux_windows_stopped));
    }

    private void unlink() {
        if (binder == null) return;
        try {
            binder.unlinkToDeath(death, 0);
        } catch (RuntimeException ignored) {
        }
        binder = null;
    }

    // ---- promote at rest ------------------------------------------------------------------------

    /** Where the layer swap hears of motion and checks each frame; null: never promote. */
    public void setLayerStage(@Nullable LayerStage stage) {
        if (stage == null) layer.reset();
        layerStage = stage != null ? stage : NO_STAGE;
    }

    /** The frame pipeline's armed step: a promoted window leaves its layer before a frame that moves it. */
    public void beforeDraw() {
        layer.beforeDraw();
    }

    /** Memory is short: a promoted window goes back to its TextureView and its layer's buffers go. */
    public void onTrimMemory() {
        layer.onTrimMemory();
    }

    /** The facts {@link LinuxLayerPolicy} decides on, from their owners; no allocation. */
    private final LinuxLayers.Host layerHost = new LinuxLayers.Host() {
        @Override
        public boolean facts(long id, @NonNull LinuxLayerPolicy.Inputs out) {
            Win w = windows.get(id);
            View v = w == null ? null : w.view;
            if (v == null) return false;
            LinuxWindowPageView page = w.inPane ? w.paneFrame : null;
            LinuxLayerFrame frame = page == null ? null : frameOf(page);
            // Only a window in a tile's frame stands on its own layer.
            if (frame == null) return false;
            out.shown = service != null && w.surface != null && w.paneShown
                && v.getParent() == page.slot() && v.isAttachedToWindow() && page.slot().isShown();
            out.onScreen = wholeOnScreen(v, out.pose);
            out.mainWindow = (w.windowClass == ILinuxWindows.WINDOW_CLASS_MAIN || w.isFixed())
                && !w.floating && !w.layer && w.parentId == 0;
            out.alone = aloneOnScreen(w);
            GlassService glass = GlassService.of(v);
            out.underGlass = glass != null && glass.recordsOver(v);
            out.opaque = w.opaque;
            out.clearCornerPx = w.clearCorner;
            out.plainTransform = v.getScaleX() == 1f && v.getScaleY() == 1f
                && v.getTranslationX() == 0f && v.getTranslationY() == 0f && v.getRotation() == 0f
                && v.getRotationX() == 0f && v.getRotationY() == 0f && v.getAlpha() == 1f
                && opaqueAncestors(v);
            out.cornersClear = tileCornersClear(v, frame);
            String no = frame.layerCornerMaskRefusal();
            if (no == null) no = page.frameCornerMaskNo();
            out.cornerMaskReady = no == null;
            out.cornersNo = no;
            out.frameAtRest = frame.layerAtRest();
            out.cornerPx = frame.layerCornerRadiusPx();
            out.fillsCorners = tileFillsCorners(v, frame);
            out.motion = layerStage.motionInFlight();
            return true;
        }

        @Nullable
        @Override
        public TextureView textureOf(long id) {
            Win w = windows.get(id);
            return w != null && w.view instanceof TextureView ? (TextureView) w.view : null;
        }

        @Override
        public void setLayer(long id, @Nullable Surface surface, int token) {
            ILinuxWindows s = service;
            if (s == null) return;
            try {
                s.setLayer(id, surface, token);
            } catch (RemoteException ignored) {
            }
        }

        @Override
        public void useView(long id) {
            ILinuxWindows s = service;
            if (s == null) return;
            try {
                s.useView(id);
            } catch (RemoteException ignored) {
            }
        }

        @Override
        public void dressLayer(long id, @NonNull View layerView) {
            Win w = windows.get(id);
            if (w == null) return;
            layerView.setOnTouchListener((lv, e) -> onTouch(lv, w, e));
            layerView.setOnGenericMotionListener((lv, e) -> onGenericMotion(w, e));
            w.layerView = layerView;
            wearPointerIcon(layerView, w.pointerIcon);
        }

        @Override
        public void armBeforeDraw(boolean on) {
            layerStage.armBeforeDraw(on);
        }

        @Override
        public long focusedId() {
            return focusedId;
        }

        @Override
        public void cornerMask(long id, boolean on) {
            // Off: the frame that wears this window's mask lets it go, wherever the window has gone since.
            LinuxLayerFrame masked = maskedFrames.get(id);
            if (masked != null && !on) {
                maskedFrames.remove(id);
                masked.setLayerCornerMask(null);
            }
            Win w = windows.get(id);
            LinuxWindowPageView page = w != null && w.inPane ? w.paneFrame : null;
            LinuxLayerFrame frame = page == null ? null : frameOf(page);
            // The tile's frame paints the wall into its corners, when it can. A square frame (a
            // bare window) has none to paint: a mask of radius 0 is a whole glass slab.
            if (on && frame != null && frame.layerCornerRadiusPx() > 0f
                && frame.layerCornerMaskRefusal() == null && page.frameCornerMaskNo() == null) {
                maskedFrames.put(id, frame);
                frame.setLayerCornerMask(page.frameCornerMask(frame.layerCornerRadiusPx()));
            }
        }
    };

    /** The tile frames wearing a promoted window's corner mask, by window. */
    private final android.util.LongSparseArray<LinuxLayerFrame> maskedFrames = new android.util.LongSparseArray<>();

    /** The frame that rounds {@code tilePage} (a Trmx tile's window frame), among its ancestors; null for none. */
    @Nullable
    private static LinuxLayerFrame frameOf(@NonNull View tilePage) {
        for (android.view.ViewParent p = tilePage.getParent(); p != null; p = p.getParent()) {
            if (p instanceof LinuxLayerFrame) return (LinuxLayerFrame) p;
        }
        return null;
    }

    private final android.graphics.Rect onScreenRect = new android.graphics.Rect();

    /**
     * True when all of {@code v} shows, unclipped and unscaled, in the window; {@code pose} gets its
     * rect there (any move of it or its ancestors changes it). No allocation.
     */
    private boolean wholeOnScreen(@NonNull View v, @NonNull int[] pose) {
        android.graphics.Rect r = onScreenRect;
        boolean any = v.isAttachedToWindow() && v.getGlobalVisibleRect(r);
        pose[0] = any ? r.left : 0;
        pose[1] = any ? r.top : 0;
        pose[2] = any ? r.right : 0;
        pose[3] = any ? r.bottom : 0;
        return any && r.width() == v.getWidth() && r.height() == v.getHeight();
    }

    /** Every ancestor of {@code v} draws at full alpha (a tile's Linux opacity fades its content). */
    private static boolean opaqueAncestors(@NonNull View v) {
        for (android.view.ViewParent p = v.getParent(); p instanceof View; p = p.getParent()) {
            if (((View) p).getAlpha() != 1f) return false;
        }
        return true;
    }

    private final int[] tileXy = new int[2];
    private final int[] frameXy = new int[2];

    /** The tile's view meets none of its frame's rounded corners. */
    private boolean tileCornersClear(@NonNull View v, @NonNull LinuxLayerFrame frame) {
        View f = frame.layerFrameView();
        v.getLocationInWindow(tileXy);
        f.getLocationInWindow(frameXy);
        int l = tileXy[0] - frameXy[0];
        int t = tileXy[1] - frameXy[1];
        return LinuxLayerPolicy.clearOfCorners(l, t, l + v.getWidth(), t + v.getHeight(),
            f.getWidth(), f.getHeight(), frame.layerCornerRadiusPx());
    }

    /** The tile's view reaches all four corners of its frame, where the corner mask is painted. */
    private boolean tileFillsCorners(@NonNull View v, @NonNull LinuxLayerFrame frame) {
        View f = frame.layerFrameView();
        v.getLocationInWindow(tileXy);
        f.getLocationInWindow(frameXy);
        int l = tileXy[0] - frameXy[0];
        int t = tileXy[1] - frameXy[1];
        return LinuxLayerPolicy.reachesCorners(l, t, l + v.getWidth(), t + v.getHeight(), f.getWidth(), f.getHeight(), 1);
    }

    /** No dialog, floating window or layer surface of the host shows beside {@code w}. */
    private boolean aloneOnScreen(@NonNull Win w) {
        for (int i = 0; i < windows.size(); i++) {
            Win o = windows.valueAt(i);
            if (o == w) continue;
            if ((o.floating || o.layer) && o.overShown) return false;
            if (o.parentId == w.id && o.view != null && o.view.getParent() != null) return false;
        }
        return true;
    }

    // ---- WallLinux ------------------------------------------------------------------------------

    @Override
    public void setPageSize(int width, int height) {
        pageWidth = width;
        pageHeight = height;
        sendPageSize();
    }

    /** Tells the host the size a new window opens at, with the scale it would draw at; compares first. */
    private void sendPageSize() {
        ILinuxWindows s = service;
        if (s == null) return;
        int width = pageWidth;
        int height = pageHeight;
        if (width <= 0 || height <= 0) return;
        float scale = LinuxDisplayScale.windowScale(null, context.getResources().getDisplayMetrics().density, width);
        if (width == sentPageWidth && height == sentPageHeight && scale == sentPageScale) return;
        try {
            s.setPageSize(width, height, scale);
        } catch (RemoteException e) {
            return;
        }
        sentPageWidth = width;
        sentPageHeight = height;
        sentPageScale = scale;
    }

    @Override
    public void applyStyle(@Nullable PaneSurfaceStyle style) {
        paneStyle = style;
        for (int i = 0; i < windows.size(); i++) {
            Win w = windows.valueAt(i);
            if (w.paneFrame != null) w.paneFrame.applyStyle(style);
        }
    }

    // ---- views ----------------------------------------------------------------------------------

    /**
     * Whether {@code w} draws now, as the host is told when its texture comes: over the page in
     * front while shown there, a window in a tile while the tile is on screen, a dialog over its
     * parent while the parent does.
     */
    private boolean drawsNow(@NonNull Win w) {
        Win owner = w;
        if (w.overParent()) {
            Win parent = windows.get(w.parentId);
            if (parent != null) owner = parent;
        }
        return owner.floating ? owner.overShown : owner.inPane && owner.paneShown;
    }

    /** Puts {@code w}'s view, then its dialogs' centred over it, in its tile's slot. */
    private void attachViews(@NonNull Win w) {
        FrameLayout slot = slotOf(w);
        if (slot == null) return;
        View v = w.view();
        if (v.getParent() != slot) {
            layer.demoteNow(w.id);
            if (w.isFixed()) {
                // Laid out at its drawn size by placeFixed.
                slot.addView(v, 0, new FrameLayout.LayoutParams(0, 0, Gravity.CENTER));
            } else {
                slot.addView(v, 0, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));
            }
        }
        placeInSlot(w);
        for (int i = 0; i < windows.size(); i++) {
            Win d = windows.valueAt(i);
            if (d.parentId != w.id || d.inRow || d.floating) continue;
            if (d.view().getParent() != slot) {
                slot.addView(d.view(), new FrameLayout.LayoutParams(0, 0, Gravity.CENTER));
            }
            placeDialog(d);
        }
        // A dialog that waited for this window's place takes the keys the window held.
        if (focusedId == w.id) focus(focusTarget(w.id));
    }

    /** Takes {@code w}'s views (and its dialogs') out: their textures, and so their buffers, go. */
    private void detachViews(@NonNull Win w) {
        layer.demoteNow(w.id);
        removeView(w.view);
        for (int i = 0; i < windows.size(); i++) {
            Win d = windows.valueAt(i);
            if (d.parentId == w.id && !d.inRow && !d.floating) removeView(d.view);
        }
    }

    private static void removeView(@Nullable View v) {
        if (v != null && v.getParent() instanceof FrameLayout) ((FrameLayout) v.getParent()).removeView(v);
    }

    /**
     * Lays a dialog out over its parent's slot: at its drawn size, centred, and scaled down whole
     * about its centre when it is bigger on either axis ({@link LinuxWindowRow#fixedFrame}), never
     * squeezed on one. It is still told the size that fits ({@link LinuxWindowRow#dialogFrame}),
     * so a dialog that can resize draws at that size next and needs no scaling. Compares first.
     */
    private void placeDialog(@NonNull Win d) {
        if (d.layer) {
            placeLayer(d);
            return;
        }
        View v = d.view;
        Win parent = windows.get(d.parentId);
        FrameLayout slot = d.floating && v != null && v.getParent() instanceof FrameLayout
            ? (FrameLayout) v.getParent() : parent == null ? null : slotOf(parent);
        if (v == null || slot == null || v.getParent() != slot) return;
        // Not laid out yet: the slot's layout change places it (replaceAll).
        if (slot.getWidth() <= 0 || slot.getHeight() <= 0) return;
        boolean drawn = d.width > 0 && d.height > 0;
        float scale = LinuxWindowRow.fixedFrame(slot.getWidth(), slot.getHeight(), d.width, d.height, fixedFrame);
        int lw = drawn ? d.width : slot.getWidth();
        int lh = drawn ? d.height : slot.getHeight();
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
        if (lp.width != lw || lp.height != lh || lp.gravity != Gravity.CENTER) {
            lp.width = lw;
            lp.height = lh;
            lp.gravity = Gravity.CENTER;
            v.setLayoutParams(lp);
        }
        if (v.getScaleX() != scale) v.setScaleX(scale);
        if (v.getScaleY() != scale) v.setScaleY(scale);
        // Its view keeps its size when only the slot changes, so the slot's scale and the size
        // that fits are told here. Compares first.
        if (drawn && d.scales()) {
            // A slot that crossed a scale stop keeps the dialog's logical size: its drawn px are
            // restated at the scale it is now told, then fitted to the slot.
            float told = configuredScale(d, slot.getWidth());
            LinuxWindowRow.dialogFrame(slot.getWidth(), slot.getHeight(),
                LinuxWindowRow.rescaledPx(d.width, d.drawnScale, told),
                LinuxWindowRow.rescaledPx(d.height, d.drawnScale, told), dialogFrame);
            try {
                sendConfigure(d, dialogFrame[2], dialogFrame[3]);
            } catch (RemoteException ignored) {
            }
            // Its size came before any configure: it is in px of the scale it was first told.
            if (d.drawnScale <= 0f) d.drawnScale = d.sentScale;
        }
    }

    /** Places a layer surface from its anchors, margins and size ({@link LinuxWindowRow#layerFrame}); compares first. */
    private void placeLayer(@NonNull Win d) {
        View v = d.view;
        if (v == null || !(v.getParent() instanceof FrameLayout)) return;
        FrameLayout slot = (FrameLayout) v.getParent();
        // Not laid out yet: the slot's layout change places it (replaceAll).
        if (slot.getWidth() <= 0 || slot.getHeight() <= 0) return;
        int w = d.width > 0 ? d.width : d.layerWidth;
        int h = d.height > 0 ? d.height : d.layerHeight;
        LinuxWindowRow.layerFrame(slot.getWidth(), slot.getHeight(), w, h, d.layerAnchor, d.layerMargins, dialogFrame);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
        int gravity = Gravity.TOP | Gravity.START;
        if (lp.width == dialogFrame[2] && lp.height == dialogFrame[3] && lp.leftMargin == dialogFrame[0]
            && lp.topMargin == dialogFrame[1] && lp.gravity == gravity) return;
        lp.width = dialogFrame[2];
        lp.height = dialogFrame[3];
        lp.leftMargin = dialogFrame[0];
        lp.topMargin = dialogFrame[1];
        lp.gravity = gravity;
        v.setLayoutParams(lp);
    }

    /**
     * Lays a Fixed window out at its drawn size, centred in its slot, scaled down about its centre
     * when it is bigger ({@link LinuxWindowRow#fixedFrame}). The view's own transform maps a touch
     * into the app's coordinates, and a touch outside the frame never reaches the view. Compares
     * first.
     */
    private void placeFixed(@NonNull Win w) {
        View v = w.view;
        if (v == null || !(v.getParent() instanceof FrameLayout)) return;
        FrameLayout slot = (FrameLayout) v.getParent();
        if (slot.getWidth() <= 0 || slot.getHeight() <= 0) return;
        float scale = LinuxWindowRow.fixedFrame(slot.getWidth(), slot.getHeight(), w.width, w.height, fixedFrame);
        boolean drawn = w.width > 0 && w.height > 0;
        int lw = drawn ? w.width : slot.getWidth();
        int lh = drawn ? w.height : slot.getHeight();
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
        if (lp.width != lw || lp.height != lh || lp.gravity != Gravity.CENTER) {
            lp.width = lw;
            lp.height = lh;
            lp.gravity = Gravity.CENTER;
            v.setLayoutParams(lp);
        }
        if (v.getScaleX() != scale) v.setScaleX(scale);
        if (v.getScaleY() != scale) v.setScaleY(scale);
        // A view at its drawn size does not follow its slot, so the scale a slot change gives it is
        // told here, at the size its view is being laid out at, not the one it still has. Compares first.
        if (drawn && w.scales()) {
            try {
                sendConfigure(w, lw, lh);
            } catch (RemoteException ignored) {
            }
        }
    }

    /** Lays {@code w}'s view out in the tile it stands in; nothing for one that stands elsewhere. */
    private void placeInSlot(@NonNull Win w) {
        if (w.isFixed()) placeFixed(w);
        else placeMain(w);
    }

    /**
     * Lays a Main window out in its tile. It fills it; a tile smaller than its app can draw itself
     * gives it a finer scale first ({@link #configuredScale}), and where that is not enough its view
     * is laid out bigger and shown smaller ({@link LinuxWindowRow#fitFrame}), so the app is never
     * squeezed on one axis. The view's own transform maps a touch. Compares first.
     */
    private void placeMain(@NonNull Win w) {
        View v = w.view;
        if (v == null || !w.inPane || !(v.getParent() instanceof FrameLayout)) return;
        FrameLayout slot = (FrameLayout) v.getParent();
        int slotW = slot.getWidth();
        int slotH = slot.getHeight();
        // Not laid out yet: the slot's layout change places it (replaceAll).
        if (slotW <= 0 || slotH <= 0) return;
        int[] least = leastOf(w);
        float show = 1f;
        fitSize[0] = slotW;
        fitSize[1] = slotH;
        if (least != null) {
            float px = w.scales() ? fitScale(w, scale(w, slotW), slotW, slotH) : 1f;
            show = LinuxWindowRow.fitFrame(slotW, slotH, least[0] * px, least[1] * px, largestSide(w), fitSize);
        }
        w.fitted = show != 1f;
        int lw = w.fitted ? fitSize[0] : FrameLayout.LayoutParams.MATCH_PARENT;
        int lh = w.fitted ? fitSize[1] : FrameLayout.LayoutParams.MATCH_PARENT;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
        if (lp.width != lw || lp.height != lh || lp.gravity != Gravity.CENTER) {
            lp.width = lw;
            lp.height = lh;
            lp.gravity = Gravity.CENTER;
            v.setLayoutParams(lp);
        }
        if (v.getScaleX() != show) v.setScaleX(show);
        if (v.getScaleY() != show) v.setScaleY(show);
    }

    /**
     * The longest side {@code w}'s view may have for its frame to come whole. A shrunk window is told
     * scale 1, but a client that reads only the output's scale (GTK 3) draws at that one, whichever
     * window it is from ({@link #outputScaleIs}).
     */
    private int largestSide(@NonNull Win w) {
        return w.scales() ? ILinuxWindows.MAX_FRAME_SIDE / outputFactor() : ILinuxWindows.MAX_FRAME_SIDE;
    }

    /** The output's scale as the host tells it, a whole number. */
    private int outputFactor() {
        return Math.max(1, (int) Math.ceil(outputScale));
    }

    /**
     * The host's one output has the scale of the Wayland window that was opened, told a new scale or
     * shown last, and keeps it when that window closes. Shrunk windows are laid out again for it.
     */
    private void outputScaleIs(@NonNull Win w) {
        // The host opens a window at the page's scale until it is told one.
        float scale = w.sentScale > 0f ? w.sentScale : sentPageScale;
        if (!w.scales() || scale <= 0f) return;
        int before = outputFactor();
        outputScale = scale;
        if (outputFactor() != before) main.post(replaceAll);
    }

    /** What {@code w}'s app says it cannot draw itself smaller than; null when it says nothing, and for a desktop, which takes any size. */
    @Nullable
    private int[] leastOf(@NonNull Win w) {
        return w.isWaylandDesktop() || WaylandDesktopServer.isRootfulTitle(w.title) ? null : leastSizes.get(w.id);
    }

    /** The scale {@code w} draws at in a tile of {@code slotW} x {@code slotH}, where {@code scale} is its own. */
    private float fitScale(@NonNull Win w, float scale, int slotW, int slotH) {
        int[] least = leastOf(w);
        if (least == null || !w.scales()) return scale;
        if (w.fitSlotW != slotW || w.fitSlotH != slotH || w.fitOwn != scale) w.fitKept = 0f;
        w.fitSlotW = slotW;
        w.fitSlotH = slotH;
        w.fitOwn = scale;
        w.fitKept = LinuxWindowRow.settledScale(w.fitKept,
            LinuxWindowRow.fitScale(scale, least[0], least[1], slotW, slotH));
        return w.fitKept;
    }

    /**
     * The least width, in px, window {@code id}'s app can be shown in with its text at a size to
     * read: what it says it needs at the finest scale a window takes on its own; 0 when it says
     * nothing.
     */
    public float leastWidthPx(long id) {
        Win w = windows.get(id);
        int[] least = w == null ? null : leastOf(w);
        if (least == null) return 0f;
        if (!w.scales()) return least[0];
        // A window opening now may not be matched to its app yet: its process says which it is.
        WaylandAppRunner runner = WaylandAppRunner.shared(context);
        String app = runner.appFor(id);
        return least[0] * scale(w, 1, app == null ? runner.appOfProcess(w.clientPid) : app);
    }

    // ---- windows over the page in front -------------------------------------------------------

    /** The wall told which page is in front (every landing): a window over another page hides. */
    @Override
    public void setFrontPage(@NonNull PageKind kind, int pageId) {
        frontKind = kind;
        frontPageId = pageId;
        hideOverElsewhere();
    }

    @Nullable
    private ViewGroup overlayHost() {
        if (!(context instanceof Activity)) return null;
        return WindowLayers.host((Activity) context, WindowLayer.SHEETS);
    }

    /** Shows {@code w} centred over the page in front, in its layer's host; nothing without one. */
    private void showOver(@NonNull Win w) {
        ViewGroup layer = overlayHost();
        if (!(layer instanceof FrameLayout)) return;
        FrameLayout hostView = (FrameLayout) layer;
        w.overKind = frontKind;
        w.overPageId = frontPageId;
        if (!overlayWatched) {
            overlayWatched = true;
            hostView.addOnLayoutChangeListener(slotWatcher);
        }
        View v = w.view();
        if (v.getParent() != hostView) {
            removeView(v);
            hostView.addView(v, new FrameLayout.LayoutParams(0, 0, Gravity.CENTER));
        } else {
            WindowLayers.raiseWithin(v);
        }
        w.overShown = true;
        placeDialog(w);
        setVisible(w, true);
        windowsChanged();
    }

    /** Takes {@code w} off the page it covered: its texture, and so its buffers, go; the window stays. */
    private void hideOver(@NonNull Win w) {
        if (!w.overShown) return;
        w.overShown = false;
        removeView(w.view);
        setVisible(w, false);
        if (focusedId == w.id) focus(0);
        windowsChanged();
    }

    private void hideOverElsewhere() {
        for (int i = 0; i < windows.size(); i++) {
            Win w = windows.valueAt(i);
            if (!w.floating || !w.overShown) continue;
            if (w.overKind != frontKind || w.overPageId != frontPageId) hideOver(w);
        }
    }

    private boolean focusedIsFloating() {
        Win w = placedWindow(focusedId == 0 ? null : windows.get(focusedId));
        return w != null && w.floating && w.overShown;
    }

    private boolean isDialogOfTile(@NonNull Win w) {
        Win parent = w.parentId == 0 ? null : windows.get(w.parentId);
        return parent != null && parent.inPane;
    }

    /** Where {@code w}'s views go: its tile's slot; null while no tile shows it. */
    @Nullable
    private FrameLayout slotOf(@NonNull Win w) {
        return w.inPane && w.paneFrame != null ? w.paneFrame.slot() : null;
    }

    // ---- keys and scale ---------------------------------------------------------------------------

    /**
     * A hardware keyboard's key for the focused window: the app takes it as a key press. False for
     * a key the host does not map, or while no window in a tile holds the keys; the key goes on as
     * usual then.
     */
    public boolean hardwareKey(@Nullable KeyEvent event) {
        if (event == null || !focusedIsPane()) return false;
        switch (LinuxWindowKeys.hardware(event.getKeyCode(), event.getAction(), event.getRepeatCount())) {
            case DOWN:
                sendKey(event.getKeyCode(), true);
                return true;
            case UP:
                sendKey(event.getKeyCode(), false);
                return true;
            case SWALLOW:
                return true;
            default:
                return false;
        }
    }

    private int scaleStepOf(@Nullable Win w) {
        return w == null || w.view == null ? 0 : LinuxDisplayScale.railStep(scale(w, w.view.getWidth()));
    }

    private void chooseScale(@Nullable Win w, int step) {
        if (w == null || !w.scales() || w.isWaylandDesktop()) return;
        String app = WaylandAppRunner.shared(context).appFor(w.id);
        if (app == null) {
            WaylandAppRunner.shared(context).setWindowScale(w.id, LinuxDisplayScale.stepScale(step));
            rescale(w);
            return;
        }
        // A stop is the app's own Scale: the per-app page shows it, and every window of the app takes it.
        appSettings().setScale(app, com.termux.app.x11.DisplayScaleSteps.scaleValue(step));
        for (int i = 0; i < windows.size(); i++) {
            Win other = windows.valueAt(i);
            if (other == w || app.equals(WaylandAppRunner.shared(context).appFor(other.id))) rescale(other);
        }
    }

    // ---- tiles ------------------------------------------------------------------------------------

    /** What a tile's frame asks, for the one window it shows. */
    private final class PaneHost implements LinuxWindowPageView.Host {
        final Win w;

        PaneHost(@NonNull Win w) {
            this.w = w;
        }

        @Override public boolean hasWindow() { return w.inPane && windows.get(w.id) == w; }
        @Override public boolean windowScales() { return w.scales(); }
        @Override public boolean fillsSlot() { return !w.isFixed(); }
        @Override public void shownChanged(boolean shown) {
            if (!w.inPane || w.paneShown == shown || windows.get(w.id) != w) return;
            w.paneShown = shown;
            setVisible(w, shown);
            syncIdle();
        }
        @NonNull @Override public TerminalKeyEventHandler.KeyValueInterceptor keys() { return keys; }
        @Override public int currentScaleStep() { return scaleStepOf(w); }
        @Override public void onScaleStepChosen(int step) { chooseScale(w, step); }
        @Override public void onScaleRailUsed() {
            if (w.paneFrame != null) w.paneFrame.dismissRail();
        }
        @Nullable @Override public InputConnection textInput(@NonNull View view, @NonNull EditorInfo out) {
            return textInputFor(view, out);
        }
    }

    /**
     * A tile shows window {@code id}: the frame it stands in (one per window, kept until {@link
     * #releasePane}). Null when the window is gone.
     */
    @Nullable
    public LinuxWindowPageView takeIntoPane(long id) {
        Win w = windows.get(id);
        if (w == null) return null;
        if (w.inPane && w.paneFrame != null) return w.paneFrame;
        detachViews(w);
        w.inRow = false;
        w.inPane = true;
        w.paneShown = false;
        LinuxWindowPageView frame = new LinuxWindowPageView(context, new PaneHost(w));
        frame.slot().addOnLayoutChangeListener(slotWatcher);
        frame.applyStyle(paneStyle);
        frame.setBottomRow(w.bottomRow);
        w.paneFrame = frame;
        attachViews(w);
        setVisible(w, false);
        windowsChanged();
        return frame;
    }

    /**
     * Window {@code id}'s tile shows it no more: its app keeps running, undrawn, and the desktop is
     * told of a window again in case its tile is gone for good.
     */
    public void releasePane(long id) {
        Win w = windows.get(id);
        if (w == null || !w.inPane) return;
        detachViews(w);
        w.inPane = false;
        w.paneShown = false;
        w.paneFrame = null;
        if (focusedIsOwnedBy(id)) focus(0);
        w.inRow = true;
        addWindow(id, false);
        windowsChanged();
    }

    /**
     * The desktop's focus is on window {@code id}'s tile (0: on another): the app takes the keys,
     * or gives them up. True when the key owner changed.
     */
    public boolean setPaneFocus(long id) {
        if (id != 0) {
            Win w = windows.get(id);
            if (w != null && w.wantsFullScreen) {
                // Not from inside the pass that moves the focus: the whole screen lays the tiles out again.
                main.post(() -> {
                    if (w.wantsFullScreen) fullScreenAsked(id, true, SystemClock.uptimeMillis());
                });
            }
            if (w == null || !w.inPane || focusedId == focusTarget(id)) return false;
        } else if (!focusedIsPane()) {
            return false;
        }
        focus(focusTarget(id));
        return true;
    }

    /** Whether the Paste key is Ctrl+Shift+V for the app that holds the keys. */
    private boolean focusedPasteWithShift() {
        Win w = focusedId == 0 ? null : windows.get(focusedId);
        return w != null && !w.appId.isEmpty() && pasteShortcuts.withShift(w.appId);
    }

    /** Whether the app that holds the keys is in a tile, or is a dialog over one that is. */
    private boolean focusedIsPane() {
        Win w = placedWindow(focusedId == 0 ? null : windows.get(focusedId));
        return w != null && w.inPane;
    }

    /**
     * The window whose place {@code w} is drawn in: its parent for a dialog over one, else
     * {@code w}. The dialog stays the input target; its tile is its parent's.
     */
    @Nullable
    private Win placedWindow(@Nullable Win w) {
        if (w == null || !w.overParent()) return w;
        Win parent = windows.get(w.parentId);
        return parent != null ? parent : w;
    }

    /**
     * Whether dialog {@code d} is on screen: its view is in its parent's slot and the place that
     * slot is in draws ({@link #drawsNow}). Only a shown dialog is a focus target.
     */
    private boolean dialogShown(@NonNull Win d) {
        return d.view != null && d.view.getParent() != null && drawsNow(d);
    }

    /** Whether the keys are with window {@code id} or a dialog drawn over it. */
    private boolean focusedIsOwnedBy(long id) {
        Win w = placedWindow(focusedId == 0 ? null : windows.get(focusedId));
        return w != null && w.id == id;
    }

    /** The window that takes the keys when {@code id} is gone to: its topmost dialog, else itself. */
    private long focusTarget(long id) {
        long top = id;
        for (int i = 0; i < windows.size(); i++) {
            Win d = windows.valueAt(i);
            if (d.parentId == id && d.overParent() && d.id > top && dialogShown(d)) top = d.id;
        }
        return top;
    }

    /** A finger went down on {@code w}: its app takes the focus. */
    private void tapped(@NonNull Win w) {
        // A touch beside a dialog lands on the window under it, but the dialog is what is in use.
        focus(focusTarget(w.id));
    }

    /** The frame window {@code id}'s tile shows; null while no tile does. */
    @Nullable
    public LinuxWindowPageView paneFrame(long id) {
        Win w = windows.get(id);
        return w != null && w.inPane ? w.paneFrame : null;
    }

    /**
     * Whether window {@code id} takes a scale of its own, so its controls offer Scale: not an X
     * window, which shares the server's, and not a Wayland desktop's, which takes its own from its
     * config.
     */
    public boolean windowTakesScale(long id) {
        Win w = windows.get(id);
        return w != null && w.scales() && !w.isWaylandDesktop();
    }

    /**
     * Window {@code id}'s Scale control: the scale rail comes out on its tile's frame. False for a
     * window that is gone, in no tile, or takes no scale of its own.
     */
    public boolean showScaleRail(long id) {
        Win w = windows.get(id);
        if (w == null || !w.scales() || !w.inPane || w.paneFrame == null) {
            Log.i(LOG_TAG, "scale rail refused id=" + id + " window=" + (w != null));
            return false;
        }
        w.paneFrame.showRail();
        return true;
    }

    // ---- to the host --------------------------------------------------------------------------

    @NonNull
    private com.termux.app.x11.X11AppSettingsStore appSettings() {
        com.termux.app.x11.X11AppSettingsStore store = appSettings;
        if (store == null) appSettings = store = new com.termux.app.x11.X11AppSettingsStore(context);
        return store;
    }

    /** The scale {@code w} draws at: its app's Scale, the rail's stop kept for it, else the screen's. */
    private float scale(@NonNull Win w, int widthPx) {
        if (!w.scales()) return LinuxDisplayScale.current(context);
        return scale(w, widthPx, WaylandAppRunner.shared(context).appFor(w.id));
    }

    /** {@link #scale(Win, int)} of a window of app {@code app} (null: not known). */
    private float scale(@NonNull Win w, int widthPx, @Nullable String app) {
        float density = context.getResources().getDisplayMetrics().density;
        if (app != null) return LinuxDisplayScale.windowScale(appSettings().scale(app), density, widthPx);
        float kept = WaylandAppRunner.shared(context).windowScale(w.id);
        return kept > 0f ? kept : LinuxDisplayScale.windowScale(null, density, widthPx);
    }

    /** Tells the host the size a window draws at, its view's, and the scale; compares first. */
    private void sendConfigure(@NonNull Win w, int width, int height) throws RemoteException {
        if (service == null || width <= 0 || height <= 0) return;
        float scale = configuredScale(w, width);
        if (width == w.sentWidth && height == w.sentHeight && scale == w.sentScale) return;
        service.configure(w.id, width, height, scale);
        w.sentWidth = width;
        w.sentHeight = height;
        boolean rescaled = scale != w.sentScale;
        w.sentScale = scale;
        if (rescaled) outputScaleIs(w);
    }

    /** The scale {@link #sendConfigure} tells the host for a window sent {@code width} px. */
    private float configuredScale(@NonNull Win w, int width) {
        // A window laid out at its drawn size takes the scale its slot would give it, not one
        // chosen for its own narrower width (which would shrink its text, and its width again).
        int slotWidth = w.view != null && w.view.getParent() instanceof FrameLayout
            ? ((FrameLayout) w.view.getParent()).getWidth() : 0;
        float scale = scale(w, LinuxWindowRow.scaleWidth(w.atOwnSizeInSlot(), width, slotWidth));
        if (w.inPane && !w.isFixed()) {
            FrameLayout slot = slotOf(w);
            if (slot != null) scale = fitScale(w, scale, slot.getWidth(), slot.getHeight());
        }
        // A desktop draws at a whole factor and its view shows it scaled down to the stop.
        if (WaylandDesktopServer.isRootfulTitle(w.title)) scale = WaylandDesktopServer.hostScale(scale);
        // A Wayland desktop ignores the host's scale and sets its own from its config: its window
        // is told its size in real pixels.
        if (w.isWaylandDesktop()) scale = 1f;
        return scale;
    }

    /** Window {@code w}'s own scale, or the least its app draws at, changed: what fits its tile did too. */
    private void rescale(@NonNull Win w) {
        if (w.inPane && !w.isFixed()) placeMain(w);
        reconfigure(w);
    }

    private void reconfigure(@NonNull Win w) {
        if (w.view == null) return;
        try {
            sendConfigure(w, w.view.getWidth(), w.view.getHeight());
        } catch (RemoteException ignored) {
        }
    }

    private void setVisible(@NonNull Win w, boolean visible) {
        if (service == null) return;
        try {
            service.setVisible(w.id, visible);
            if (visible) outputScaleIs(w);
            for (int i = 0; i < windows.size(); i++) {
                Win d = windows.valueAt(i);
                if (d.parentId != w.id || d.inRow || d.floating) continue;
                service.setVisible(d.id, visible);
                if (visible) outputScaleIs(d);
            }
        } catch (RemoteException ignored) {
        }
    }

    private void focus(long id) {
        // Going to the window answers what it asked.
        if (id != 0) attention.clear((int) id);
        if (focusedId == id) return;
        focusedId = id;
        clipboard.setInFront(id != 0);
        if (service == null) return;
        try {
            service.setFocus(id);
        } catch (RemoteException ignored) {
        }
    }

    private void sendKey(int keyCode, boolean down) {
        if (service == null || focusedId == 0 || windows.get(focusedId) == null) return;
        try {
            service.key(focusedId, keyCode, down, SystemClock.uptimeMillis());
        } catch (RemoteException ignored) {
        }
    }

    /** Typed text for the focused window's text field. */
    private void sendText(@NonNull String text) {
        if (service == null || focusedId == 0 || windows.get(focusedId) == null) return;
        try {
            service.commitText(focusedId, text);
        } catch (RemoteException ignored) {
        }
    }

    /** The host told that window {@code id}'s text field took focus or lost it. */
    private void textFieldChanged(long id, boolean active, int hint, int purpose) {
        if (windows.get(id) == null) return;
        if (active) {
            fieldHint = hint;
            fieldPurpose = purpose;
        }
        if (!active) {
            // Focus moved on (to a terminal or another window) before the app said so: the
            // field goes with its window, not with the user's keyboard.
            applyTextField(textFields.left(id, holdsKeys(id)
                ? LinuxTextFieldPolicy.Cause.FIELD_DEACTIVATED
                : LinuxTextFieldPolicy.Cause.WINDOW_LOST_FOCUS));
            return;
        }
        PageHost pages = host.pageHost();
        applyTextField(textFields.focused(id, holdsKeys(id), pages.launcherKeyboard(), pages.keyboardUp(),
            pages.fieldsRaiseKeyboard()));
    }

    /** Whether window {@code id} takes the launcher's keys now: the interceptor's own test. */
    private boolean holdsKeys(long id) {
        if (id == 0 || id != focusedId) return false;
        return focusedIsPane() || focusedIsFloating();
    }

    private void lowerKeyboardIfDue() {
        applyTextField(textFields.lowerDue(host.pageHost().keyboardUp()));
    }

    private void applyTextField(@NonNull LinuxTextFieldPolicy.Action action) {
        switch (action) {
            case RAISE:
                main.removeCallbacks(lowerDue);
                host.pageHost().fieldFocusChanged(true);
                break;
            case RAISE_PHONE: {
                main.removeCallbacks(lowerDue);
                View v = takePhoneFocus();
                if (v != null) host.pageHost().showPhoneKeyboard(v);
                break;
            }
            case FOCUS_PHONE:
                main.removeCallbacks(lowerDue);
                takePhoneFocus();
                break;
            case LOWER_SOON:
                main.removeCallbacks(lowerDue);
                main.post(lowerDue);
                break;
            case LOWER:
                host.pageHost().fieldLetKeyboardGo();
                break;
            case LOWER_PHONE:
                if (phoneView != null) host.pageHost().hidePhoneKeyboard(phoneView);
                releasePhoneFocus();
                break;
            case RELEASE_PHONE:
                releasePhoneFocus();
                break;
            default:
                break;
        }
    }

    /**
     * The view that serves the phone keyboard's connection to the focused window's field takes
     * focus: the frame its tile shows. Already focused, its input restarts so the keyboard reads
     * the field's new content type. Null when no tile on screen shows the window.
     */
    @Nullable
    private View takePhoneFocus() {
        Win w = placedWindow(focusedId == 0 ? null : windows.get(focusedId));
        View v = w != null && w.inPane ? w.paneFrame : null;
        if (v == null || !v.isAttachedToWindow()) return null;
        if (phoneView != null && phoneView != v) releasePhoneFocus();
        phoneView = v;
        if (!v.isFocusable()) {
            v.setFocusable(true);
            v.setFocusableInTouchMode(true);
        }
        if (v.hasFocus()) {
            InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.restartInput(v);
        } else {
            v.requestFocus();
        }
        return v;
    }

    /** The phone keyboard's connection goes back: the view gives up focus and stops being an editor. */
    private void releasePhoneFocus() {
        View v = phoneView;
        phoneView = null;
        if (v == null) return;
        v.clearFocus();
        v.setFocusableInTouchMode(false);
        v.setFocusable(false);
    }

    /** The phone keyboard's connection to the focused window's field, for {@code view}; null when it serves none. */
    @Nullable
    private InputConnection textInputFor(@NonNull View view, @NonNull EditorInfo out) {
        if (view != phoneView || !textFields.servesPhone(focusedId)) return null;
        out.inputType = LinuxTextFieldPolicy.inputType(fieldHint, fieldPurpose);
        out.imeOptions = LinuxTextFieldPolicy.imeOptions();
        return new LinuxTextInputConnection(view, phoneSink);
    }

    /** Where the phone keyboard's edits go: the focused window's field, its keys as today's keys. */
    private final LinuxTextInputConnection.Sink phoneSink = new LinuxTextInputConnection.Sink() {
        @Override public void commit(@NonNull String text) { sendText(text); }

        @Override public void preedit(@NonNull String text, int cursor) {
            if (service == null || focusedId == 0) return;
            try {
                service.setPreeditText(focusedId, text, cursor);
            } catch (RemoteException ignored) {
            }
        }

        @Override public void delete(int before, int after) {
            if (service == null || focusedId == 0) return;
            try {
                service.deleteSurroundingText(focusedId, before, after);
            } catch (RemoteException ignored) {
            }
        }

        @Override public void key(int keyCode, boolean down) { sendKey(keyCode, down); }
    };

    /** The launcher's window has the focus again: text copied in another app meanwhile crosses now. */
    public void onWindowFocusGained() {
        clipboard.pushCurrent();
    }

    private void sendClipboardText(String text) {
        ILinuxWindows s = service;
        if (s == null) return;
        try {
            s.setClipboardText(text);
        } catch (RemoteException ignored) {
        }
    }

    private void sendPointer(@NonNull Win w, int action, int button, float x, float y, long time) {
        if (service == null) return;
        if (action != ILinuxWindows.POINTER_SCROLL) {
            x = LinuxWindowRow.toConfigured(x, viewWidth(w), w.sentWidth);
            y = LinuxWindowRow.toConfigured(y, viewHeight(w), w.sentHeight);
        }
        try {
            service.pointer(w.id, action, button, x, y, time);
        } catch (RemoteException ignored) {
        }
    }

    private static int viewWidth(@NonNull Win w) {
        return w.view == null ? 0 : w.view.getWidth();
    }

    private static int viewHeight(@NonNull Win w) {
        return w.view == null ? 0 : w.view.getHeight();
    }

    private boolean onTouch(@NonNull View v, @NonNull Win w, @NonNull MotionEvent e) {
        unbufferGesture(v::requestUnbufferedDispatch, e);
        return onTouch(w, e);
    }

    /**
     * A gesture on a window reaches it as the fingers move, not batched to the launcher's next
     * frame: the app draws on its own clock, and a Linux compositor hands it every event as it
     * comes. Asked once, as the gesture starts.
     */
    @androidx.annotation.VisibleForTesting
    static void unbufferGesture(@NonNull java.util.function.Consumer<MotionEvent> unbuffer,
                                @NonNull MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) unbuffer.accept(e);
    }

    /** The whole MotionEvent in one call: a second finger going down is one wl_touch frame. */
    private boolean onTouch(@NonNull Win w, @NonNull MotionEvent e) {
        // A view that leaves the screen mid-touch gets a cancel Android makes up, which does not say that a mouse held it.
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE || w.mouseButton != 0 && e.getActionMasked() == MotionEvent.ACTION_CANCEL)
            return onMouse(w, e);
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            tapped(w);
            w.touchMode = touchModeOf(w);
        }
        if (!X11AppSettings.TOUCH_TOUCH.equals(w.touchMode)) return touchAsPointer(w, e, action);
        int n = Math.min(e.getPointerCount(), MAX_POINTS);
        for (int i = 0; i < n; i++) {
            w.slots[i] = e.getPointerId(i);
            w.xs[i] = LinuxWindowRow.toConfigured(e.getX(i), viewWidth(w), w.sentWidth);
            w.ys[i] = LinuxWindowRow.toConfigured(e.getY(i), viewHeight(w), w.sentHeight);
        }
        if (service == null) return true;
        try {
            service.touch(w.id, action, e.getActionIndex(), e.getEventTime(), n, w.slots, w.xs, w.ys);
        } catch (RemoteException ignored) {
        }
        return true;
    }

    /** Direct and Trackpad: the fingers drive the pointer and never reach the window as touches. */
    private boolean touchAsPointer(@NonNull Win w, @NonNull MotionEvent e, int action) {
        LinuxTouchPointer p = w.touchPointer;
        if (p == null) {
            p = w.touchPointer = new LinuxTouchPointer();
            float density = context.getResources().getDisplayMetrics().density;
            p.configure(android.view.ViewConfiguration.get(context).getScaledTouchSlop(), POINTER_ACCEL_DP * density);
            final Win win = w;
            w.pointerSink = (a, button, x, y, time) -> sendPointer(win, a, button, x, y, time);
        }
        boolean trackpad = X11AppSettings.TOUCH_TRACKPAD.equals(w.touchMode);
        if (action == MotionEvent.ACTION_DOWN) {
            p.setTrackpad(trackpad);
            p.setBounds(viewWidth(w), viewHeight(w));
            if (!trackpad && w.cursor != null) w.cursor.hide();
        }
        int n = Math.min(e.getPointerCount(), MAX_POINTS);
        for (int i = 0; i < n; i++) {
            w.viewXs[i] = e.getX(i);
            w.viewYs[i] = e.getY(i);
        }
        p.event(action, e.getActionIndex(), n, w.viewXs, w.viewYs, e.getEventTime(), w.pointerSink);
        if (p.pointerShown() && w.view != null) {
            if (w.cursor == null) w.cursor = new LinuxPointerCursor(context);
            w.cursor.show(w.view, p.pointerX(), p.pointerY());
        }
        return true;
    }

    /** The touch mode window {@code w} takes now: its app's, else the display's; Touch if unknown. */
    @NonNull
    private String touchModeOf(@NonNull Win w) {
        try {
            return touchModes().modeFor(WaylandAppRunner.shared(context).appFor(w.id), w.appId);
        } catch (RuntimeException e) {
            return X11AppSettings.TOUCH_TOUCH;
        }
    }

    @NonNull
    private LinuxTouchModes touchModes() {
        LinuxTouchModes modes = touchModes;
        if (modes == null) {
            final LinuxTouchModes created = LinuxTouchModes.over(context, appSettings());
            // Held by the field: the preferences keep a listener only weakly.
            touchModesListener = (prefs, key) -> created.invalidate();
            context.getSharedPreferences(
                com.termux.shared.termux.TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
                Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(touchModesListener);
            touchModes = modes = created;
        }
        return modes;
    }

    private boolean onMouse(@NonNull Win w, @NonNull MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                tapped(w);
                w.mouseButton = linuxButton(e.getButtonState());
                sendPointer(w, ILinuxWindows.POINTER_MOTION, 0, e.getX(), e.getY(), e.getEventTime());
                sendPointer(w, ILinuxWindows.POINTER_BUTTON_DOWN, w.mouseButton, e.getX(), e.getY(), e.getEventTime());
                return true;
            case MotionEvent.ACTION_MOVE:
                sendPointer(w, ILinuxWindows.POINTER_MOTION, 0, e.getX(), e.getY(), e.getEventTime());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (w.mouseButton != 0) sendPointer(w, ILinuxWindows.POINTER_BUTTON_UP, w.mouseButton, e.getX(), e.getY(), e.getEventTime());
                w.mouseButton = 0;
                return true;
            default:
                return true;
        }
    }

    private boolean onGenericMotion(@NonNull Win w, @NonNull MotionEvent e) {
        if (!e.isFromSource(InputDevice.SOURCE_CLASS_POINTER)) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
                sendPointer(w, ILinuxWindows.POINTER_MOTION, 0, e.getX(), e.getY(), e.getEventTime());
                return true;
            case MotionEvent.ACTION_HOVER_EXIT:
                sendPointer(w, ILinuxWindows.POINTER_LEAVE, 0, 0f, 0f, e.getEventTime());
                return true;
            case MotionEvent.ACTION_SCROLL:
                sendPointer(w, ILinuxWindows.POINTER_SCROLL, 0,
                    e.getAxisValue(MotionEvent.AXIS_HSCROLL) * 15f, -e.getAxisValue(MotionEvent.AXIS_VSCROLL) * 15f,
                    e.getEventTime());
                return true;
            default:
                return false;
        }
    }

    /** A mouse over {@code v} shows Android's pointer icon {@code icon} ({@code TYPE_NULL}: none). */
    private void wearPointerIcon(@Nullable View v, int icon) {
        if (v == null) return;
        try {
            v.setPointerIcon(PointerIcon.getSystemIcon(context, icon));
        } catch (RuntimeException e) {
            // A type this Android does not know: the arrow, never a crash on the home screen.
            v.setPointerIcon(null);
        }
    }

    private static int linuxButton(int buttonState) {
        if ((buttonState & MotionEvent.BUTTON_SECONDARY) != 0) return ILinuxWindows.BTN_RIGHT;
        if ((buttonState & MotionEvent.BUTTON_TERTIARY) != 0) return ILinuxWindows.BTN_MIDDLE;
        return ILinuxWindows.BTN_LEFT;
    }
}
