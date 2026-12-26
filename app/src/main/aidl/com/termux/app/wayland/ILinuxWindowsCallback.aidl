package com.termux.app.wayland;

/**
 * What the Linux windows host tells the launcher (ILinuxWindows has the contract). Oneway, so a
 * slow or gone launcher never blocks the host. Arrives on binder threads, in the host's order.
 */
oneway interface ILinuxWindowsCallback {
    /** First on every addCallback: the host's ILinuxWindows.VERSION and its process id. */
    void onAttached(int interfaceVersion, int hostPid);
    /** state: an ILinuxWindows.STATE_*. message: one line for the screen, may be empty. */
    void onHostState(int state, String message);
    /**
     * A window to show. clientPid: the app's process id, 0 when unknown. flags: ILinuxWindows.WINDOW_*.
     * parentId: the window this one is a dialog of (xdg parent, X11 transient-for), as it stood
     * when the window was announced; 0 for a window of its own (since VERSION 5).
     * A window the app hides and shows again comes back as a new window with a new id.
     */
    void onWindowCreated(long id, String title, String appId, int clientPid, int flags, long parentId);
    /** Title, app id or the drawn size (pixels, 0 before the first frame) changed. */
    void onWindowChanged(long id, String title, String appId, int width, int height);
    void onWindowDestroyed(long id);
    /**
     * The X display Xwayland got, such as ":0" (the value for DISPLAY), once it is ready; empty
     * when there is none: Xwayland was not asked for, failed to start, is gone, or the host
     * stopped. Every report is sent, an empty one after an empty one too. Replayed on addCallback
     * after onHostState.
     */
    void onXDisplay(String display);
    /**
     * The window asked to be full screen (xdg set_fullscreen, _NET_WM_STATE_FULLSCREEN), or to
     * leave it. The launcher decides and answers with setFullscreen. A window that asked before
     * it was announced is heard right after onWindowCreated.
     */
    void onFullscreenRequest(long id, boolean fullscreen);
    /**
     * The window asked to be moved (xdg_toplevel.move, _NET_WM_MOVERESIZE move: a drag on its own
     * title bar) while a finger or button is down on it. Resize requests are not passed on.
     */
    void onMoveRequest(long id);
    /** The window asked for its window menu (xdg show_window_menu: a right-click on its title bar). */
    void onWindowMenuRequest(long id);
    /**
     * A text field in the window took keyboard focus (active: the app enabled zwp_text_input_v3)
     * or lost it. contentHint and contentPurpose: the protocol's content_hint bits and
     * content_purpose value, 0 when not active (since VERSION 7). Only the window with keyboard
     * focus (setFocus) has a field; X11 apps never report one.
     */
    void onTextInput(long id, boolean active, int contentHint, int contentPurpose);
    /**
     * An app asked for the window to come in front (xdg_activation_v1) with a token the host
     * honours: one made by an app the user was just using (since VERSION 8). The launcher shows
     * the window as a tap on its chip does.
     */
    void onActivationRequest(long id);
    /**
     * The window holds an idle inhibitor (zwp_idle_inhibit_v1) on any of its surfaces, or no
     * longer does (since VERSION 9). The launcher keeps the screen on while an inhibiting window
     * is in front.
     */
    void onIdleInhibit(long id, boolean inhibited);
    /**
     * The window asks for the user without being brought forward (since VERSION 11): an
     * xdg_activation_v1 request the host does not honour, or X11's urgency hint (WM_HINTS) set
     * ({@code on}) or cleared. The host never raises the window; the launcher marks it until the
     * user goes to it. A cleared hint is told only for a window the host last told was urgent.
     */
    void onAttention(long id, boolean on);
    /**
     * The icon the window's app set at run time (xdg_toplevel_icon_v1), or took away (since
     * VERSION 12). name: a theme icon name, empty for none. edge and argb: a square of edge x edge
     * straight-alpha 0xAARRGGBB pixels, at most 192 on a side; edge 0 and an empty array for none.
     * Both empty: the app's icon is the desktop entry's again. Sent after onWindowCreated and
     * whenever the icon changes; replayed with the window.
     */
    void onWindowIcon(long id, String name, int edge, in int[] argb);
    /**
     * Where a layer surface (flags WINDOW_LAYER) stands, once, right after its onWindowCreated
     * (since VERSION 13; replayed with the window). anchor: ILinuxWindows.LAYER_ANCHOR_* bits;
     * keyboard: ILinuxWindows.LAYER_KEYBOARD_*; margins in px from the page's edges; width and
     * height: the px the surface was configured with, until its first frame says its drawn size.
     * Exclusive zones are not passed on: nothing reserves room in the launcher.
     */
    void onWindowLayer(long id, int anchor, int keyboard, int marginTop, int marginRight,
            int marginBottom, int marginLeft, int width, int height);
    /** Plain text a Linux app copied, for Android's clipboard. Never longer than the host's cap. */
    void onClipboardText(String text);

    /**
     * A process ILinuxWindows.runApp started is running as pid (since VERSION 10); replayed for
     * every live one to a new listener, which may not be the launcher process that started it.
     */
    void onAppStarted(long token, String tag, int pid);
    /** That process ended with exitCode (128 + n for signal n), or could not start (-1). */
    void onAppExited(long token, String tag, int exitCode);
    /** The note kept for window id (ILinuxWindows.setWindowNote), replayed after the window. */
    void onWindowNote(long id, String note);
    /** The replay that follows addCallback is over: state, windows, notes and processes. */
    void onReplayEnd();

    /** The first frame reached the Surface handed over with ILinuxWindows.setSurfaceTagged (since VERSION 14). */
    void onSurfacePresented(long id, int token);
    /**
     * The window's posted pixels became all opaque, or no longer are (since VERSION 14): told on
     * a change, and replayed with the window once it is known. From VERSION 19 "all opaque" holds
     * but for the four corner squares {@link #onWindowClearCorner} names (a client's rounded
     * corners); the pixels it shows beside its shadow are not asked about.
     */
    void onWindowOpaque(long id, boolean opaque);
    /**
     * The side, in the launcher view's pixels, of the corner squares the window's posted pixels
     * leave see-through (since VERSION 19); 0 for none. Told before onWindowOpaque whenever it
     * changes (a window that never had one tells nothing), and replayed with the window when not 0.
     * Only meaningful while the window is opaque.
     */
    void onWindowClearCorner(long id, int px);
    /**
     * The first and the last row of what the window shows are each one solid opaque colour
     * (0xFFRRGGBB), or not (0), as last told (since VERSION 16): a titlebar facing the row wears
     * it. Told on a change, and replayed with the window once it is known.
     */
    void onWindowEdgeRows(long id, int top, int bottom);
    /**
     * The least size the window's app says it can draw itself at, 0 on an axis it says nothing of
     * (since VERSION 21): in the app's own units for a Wayland window (px / scale), px for an X11
     * one. Told, and replayed, before onWindowCreated when the app says one, so the window can be
     * given a place it fits in; then on a change.
     */
    void onWindowLeastSize(long id, int width, int height);
    /** ILinuxWindows.stopIfIdle left the host running: a window is open or opening (since VERSION 15). */
    void onIdleStopRefused();
    /** The window's own layer holds this many bytes of buffers now, 0 when none (since VERSION 17). */
    void onLayerBytes(long id, long bytes);
    /** The window's own layer could not be made or failed; its frames are on its view again (since VERSION 17). */
    void onLayerLost(long id);
    /**
     * The pointer over the window should look like Android's pointer icon {@code icon}, a
     * PointerIcon.TYPE_* (0 for none), as the app under it asked (since VERSION 18). Told on a
     * change, and replayed with the window when it is not the arrow.
     */
    void onPointerIcon(long id, int icon);
    /**
     * What the followed window shows, drawn width x height pixels small, 0xAARRGGBB row by row
     * (since VERSION 20): see ILinuxWindows.followPicture. Never replayed.
     */
    void onWindowPicture(long id, int width, int height, in int[] argb);
}
