package com.termux.app.terminal;

import android.content.Context;
import android.graphics.PointF;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.TermuxService;
import com.termux.app.notice.AppNoticeItem;
import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.app.terminal.rename.TerminalRenameTarget;
import com.termux.app.terminal.extrakeys.ExtraKeyModifiers;
import com.termux.shared.termux.interact.TextInputDialogUtils;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.properties.TermuxSharedProperties;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

import java.util.List;

/**
 * The activity surface the terminal clients — {@link TermuxTerminalViewClient},
 * {@link TermuxTerminalSessionActivityClient} and {@link TerminalActionDispatcher} — are allowed to
 * reach for.
 *
 * <p>Everything a client needs of its host is named here, so the clients depend on a written-down
 * surface rather than on whatever the activity happens to expose. Pure {@code Context} needs —
 * strings, resources, system services — are not part of it: a client holds a {@code Context} for
 * those, and the one client that cannot (the dispatcher is a process-wide singleton) borrows the
 * host's through {@link #context()}.
 */
public interface TerminalHost extends SoftKeyboardPolicy {

    // --- Views and session ---

    /** The terminal view the client's callbacks act on, i.e. the focused pane; null before one exists. */
    @Nullable TerminalView focusedView();

    /** The shell behind {@link #focusedView()}, or null when no pane holds one. */
    @Nullable TerminalSession currentSession();

    /** The one modifier state every extra-keys page shares; the terminal reads CTRL, ALT, SHIFT and FN from it. */
    @NonNull ExtraKeyModifiers extraKeyModifiers();

    /** The toolbar's text input, or null while the toolbar is not inflated. */
    @Nullable EditText toolbarTextInput();

    /** Whether a terminal toolbar pager exists at all; false in layouts that have none. */
    boolean hasTerminalToolbar();

    /** Whether the toolbar pager is showing the terminal page rather than a keys page. */
    boolean isTerminalViewSelected();

    /** Mirrors the terminal view key logging toggle onto the activity root view. */
    void setRootViewLoggingEnabled(boolean enabled);

    /**
     * Shows the legend for a modal terminal mode on the terminal's top-trailing corner, or takes it
     * down with {@code null}. Copy mode and search repurpose every key, and a mode nobody can see
     * the rules of is a mode people leave rather than use.
     */
    void showTerminalModeHint(@Nullable TerminalModeHintCard.Mode mode);

    /** Shows or hides the terminal toolbar, as the fn+q/fn+k writing mode keys do. */
    void toggleTerminalToolbar();

    /** Asks the flush dock to re-measure after anything that changes terminal geometry. */
    void requestFlushDockGeometryUpdate();

    // --- Settings ---

    TermuxAppSharedPreferences preferences();

    TermuxSharedProperties properties();

    // --- Activity state ---

    boolean isActivityRecreated();

    boolean isOnResumeAfterOnCreate();

    /** Whether split panes are on, which decides who owns a rename prompt. */
    boolean isSplitPanesEnabled();

    void finishActivityIfNotFinishing();

    /**
     * Whether Home stays on screen once the Terminal's last shell has closed, and so whether the
     * terminal service keeps running with no shell
     * ({@link com.termux.app.wall.WallRow#lastShellClosedShowsHome}). False, plain Termux's end,
     * for a host with no Home.
     */
    default boolean staysWhenTerminalEmpty() {
        return false;
    }

    void runOnUiThread(@NonNull Runnable runnable);

    // --- Font size ---

    /** The focused pane's pinned size, or 0 while it follows the app-wide default. */
    int activePaneFontSize();

    /** Pins a size on the focused pane; false when there is no pane controller to pin it on. */
    boolean setActivePaneFontSize(int size);

    /** Whether the focused pane is at the Compact size the font toggle gave it. */
    boolean activePaneCompact();

    /** The font toggle on the focused pane; false when there is no pane to toggle. */
    boolean toggleActivePaneCompact(int compactSize);

    /**
     * Re-stamps every attached pane's size — its pinned zoom, the scratchpad's own, or else the
     * app-wide default; false when there is no pane controller to do it.
     */
    boolean refreshPaneFontSizes();

    // --- Soft keyboard ---

    /** The client is about to ask for the system IME, so inset handling may allow it. */
    void onSystemImeRequested();

    // The soft-input flag group lives in SoftKeyboardPolicy.

    void setSoftKeyboardVisibility(@NonNull Runnable showSoftKeyboardRunnable, @Nullable View view,
                                   boolean visible);

    /** Whether the launcher's embedded keyboard — not the system IME — is the input method. */
    boolean isInAppKeyboardEnabled();

    /** Whether a Terminal widget on Home holds the focus (a tap on its terminal put it there). */
    default boolean isHomeTerminalWidgetFocused() { return false; }

    /**
     * Steps the in-app keyboard's layout ring, answering whether it actually moved. A ring of
     * one says so on screen rather than moving.
     */
    boolean cycleInAppKeyboardLayout(int delta);

    /** Switches the in-app keyboard to a catalogued layout; false when no such layout exists. */
    boolean selectInAppKeyboardLayout(@NonNull String layoutId);

    /** The layout id the ring stands on, or {@code main} while there is no keyboard. */
    @NonNull String activeInAppKeyboardLayout();

    /**
     * The keyboard type the place on screen resolves to in the orientation it is being held in.
     * Docked while nothing has been stored, which is also the answer before the wall exists.
     */
    @NonNull KeyboardForm keyboardForm();

    /**
     * Stores a keyboard type for the place and orientation on screen and re-runs the geometry that
     * depends on it. False when there are no preferences to store it in yet.
     */
    boolean setKeyboardForm(@NonNull KeyboardForm form);

    /**
     * Raises the in-app keyboard. {@code fromFocus} separates a text field that took focus from a
     * person asking, so a policy that opened the keyboard itself can tell its own doing from the
     * user's; false when there is no keyboard to raise.
     */
    boolean showInAppKeyboard(boolean fromFocus);

    /** Whether the user's keyboard is up now. */
    default boolean isKeyboardUp() { return false; }

    /** The "Auto keyboard" setting: whether a text field taking focus raises the keyboard. */
    default boolean fieldsRaiseKeyboard() { return true; }

    /** Puts the in-app keyboard down, with the same distinction. */
    boolean hideInAppKeyboard(boolean fromFocus);

    /**
     * A pane program's text field that raised the keyboard ended (blurred, off screen): whoever
     * raised the keyboard lowers it, so it goes only if that field raised it and nobody claimed it
     * since. False when it stayed.
     */
    default boolean fieldLetKeyboardGo() { return hideInAppKeyboard(true); }

    // --- Keybind hints ---

    boolean isKeybindHintPopupVisible();

    /** A stroke ended the pending sequence, so the hint legend can retire. */
    void onKeybindHintConsumed();

    void toggleKeybindHintFullPopup();

    /** What the hint slab documents right now: a held or latched prefix, or null for nothing. */
    void setHardwareKeybindHintPrefix(@Nullable String prefix, boolean shift);

    /** The click a cancelled chord plays. */
    void playKeyChordCancelledSound();

    // --- Notices and surfaces ---

    void showToast(String text, boolean longDuration);

    /** Opens the terminal action sheet at a long press, if one can be shown. */
    boolean showTerminalActionSheet(@Nullable PointF anchor);

    /** The sheet plane the client puts its own cards on. */
    @NonNull TerminalSheetController sheetController();

    /** Raises the scrollback find strip. */
    boolean beginScrollbackFind();

    void showHintsOverlay(@NonNull String transcript);

    void showScrollbackSearchOverlay(@NonNull TerminalView view);

    /** Renames the current session, which only the activity owns while split panes are on. */
    boolean promptCurrentSessionRename();

    /**
     * Reads {@code text} aloud with the reading card up (the dictation card's shell: the sentence
     * being heard marked, Pause, the voice and Stop). False when there is nowhere to show the card,
     * and the caller reads without it.
     */
    default boolean showReadAloudCard(@NonNull String text) {
        return false;
    }

    /** Stops the reading the card shows, if any, and closes the card; no-op when it is down. */
    default void closeReadAloudCard() {}

    // --- Modal surfaces ---

    /**
     * Gives every modal surface — rename chip, find strip, widget and status panes, command
     * palette, sheet plane, app drawer, app search — first refusal on a key press, in the order
     * their claims outrank each other. True when one consumed the stroke and the terminal must
     * not see it.
     */
    boolean overlaysConsumeKeyDown(int keyCode, @NonNull KeyEvent event);

    /**
     * The release half of {@link #overlaysConsumeKeyDown}: a stroke a surface claimed on the way
     * down must not reach the shell behind it on the way up.
     */
    boolean overlaysConsumeKeyUp(int keyCode);

    /**
     * The text half of {@link #overlaysConsumeKeyDown}, for the surfaces a system IME reaches
     * only through committed text rather than key events.
     */
    boolean overlaysConsumeCodePoint(int codePoint, boolean ctrlDown);

    // --- Suggestion bar ---

    boolean shouldProcessSuggestionBarKeyEvent(int keyCode);

    boolean shouldProcessSuggestionBarCodePoint(int codePoint, boolean ctrlDown);

    // --- Host identity ---

    /**
     * The host as a plain {@code Context}, for strings, resources, system services and plain
     * {@code startActivity} calls. Only for a client that cannot hold a {@code Context} field of
     * its own: {@link TerminalActionDispatcher} is a singleton that attaches and detaches, so a
     * field there would outlive the activity it came from.
     */
    @NonNull Context context();

    /** Whether the host is still able to act, i.e. neither finishing nor destroyed. */
    boolean isHostAlive();

    /** Whether the host is in the foreground, i.e. between onStart and onStop. */
    boolean isVisible();

    /**
     * Re-dresses every glass surface (status bar, dock, keyboard, terminal, Home's widgets, sheets)
     * from the stored Look, as the Appearance editor does on Done. Main thread only.
     */
    default void redressChrome() {
    }

    /**
     * Whether the terminal place's pixels can be on screen: the wall rests on the terminal, or it
     * is moving and the terminal may be sliding into or out of the frame. False only while another
     * place — Widgets, Display — is at rest in front of it.
     *
     * <p>Coarser than {@link #isVisible()}, which is the activity's own foreground state: the
     * activity can be fully in the foreground with the terminal a whole page away.
     */
    default boolean isTerminalPlaceOnScreen() {
        return true;
    }

    /**
     * Whether the terminal is the page on screen, at rest: the wall is not moving and a terminal
     * window is the place the user is on. Stricter than {@link #isTerminalPlaceOnScreen()}. The
     * default is true so a host that does not model pages behaves as before.
     */
    default boolean isTerminalShowing() {
        return true;
    }

    /** Says which action just ran, once it has run. */
    void showTerminalActionHint(@NonNull String toolName);

    // --- Panes and views ---

    /** The view showing {@code session}, which may be a pane other than the focused one. */
    @Nullable TerminalView viewForSession(@Nullable TerminalSession session);

    /** Every pane view currently on screen, focused or not. */
    @NonNull List<TerminalView> paneViews();

    /** The split-pane model, or null before one exists. */
    @Nullable TerminalPaneController paneController();

    void splitCurrentPane(int orientation);
    /** Split the focused pane along its longer side, no direction asked. */
    default void splitCurrentPaneAuto() {}

    boolean focusPaneDirection(int keyCode);

    boolean resizeActivePane(int keyCode);

    boolean killFocusedPane();

    boolean applyPaneLayout(@NonNull String layout);

    boolean cyclePaneLayout();

    /**
     * Show one of the pane wall's places. Accepts a name (widgets, terminal, display) or a
     * direction (left, right); false when this install does not have that place.
     */
    boolean goToWallPage(@NonNull String page);

    /** The retained automatic layout, or null when the window is manually managed. */
    @Nullable String activePaneLayoutPolicy();

    boolean equalizePaneLayout();

    boolean rotatePaneLayout(boolean clockwise);

    boolean moveFocusedPaneToEdge(@NonNull String edge);

    // --- Panes opened through the local API ---

    /**
     * Open a new pane in the current window running {@code command} (argv; empty for a plain
     * shell) through the user's login shell, or null when no pane can be added (no session,
     * terminal limit reached, service not ready). The shell stays behind once the command exits.
     */
    @Nullable default TerminalSession openCommandPane(@NonNull List<String> command,
                                                      @Nullable String cwd, @Nullable String title,
                                                      boolean focus) {
        return null;
    }

    /**
     * {@link #openCommandPane(List, String, String, boolean)}, split off the pane {@code placement}
     * names, on the side and at the size it asks for (see
     * {@link TerminalPaneController#addPaneAt}); a null {@code placement} is the plain call. With
     * {@code focus}, a pane placed in a window that is not on screen brings that window up.
     */
    @Nullable default TerminalSession openCommandPane(@NonNull List<String> command,
                                                      @Nullable String cwd, @Nullable String title,
                                                      boolean focus,
                                                      @Nullable TerminalPaneController.PlacementRequest placement) {
        return placement == null ? openCommandPane(command, cwd, title, focus) : null;
    }

    /**
     * Open a NEW full-size window (not a split) running {@code command} through the user's login
     * shell, the way tapping the window strip's + does — or null when none can be opened (no
     * session, terminal limit reached, service not ready, split panes disabled by compatibility
     * mode, or the window could never actually start; see the implementation's own doc). Unlike
     * {@link #openCommandPane}, the window is the command's: it closes when the command exits
     * (unless it is the last window, which becomes the empty home as any last window does).
     * {@code title} names the window, i.e. its chip. {@code focus} switches the window strip to
     * it; false leaves whichever window is on screen alone, with the new one still running behind
     * it.
     */
    @Nullable default TerminalSession openCommandWindow(@NonNull List<String> command,
                                                         @Nullable String cwd, @Nullable String title,
                                                         boolean focus) {
        return null;
    }

    /** The windows of the current session, in tab order. */
    @NonNull default List<TerminalPaneController.Window> currentSessionWindows() {
        return java.util.Collections.emptyList();
    }

    /** The shell whose {@link TerminalSession#mHandle} is {@code id}, in any session, or null. */
    @Nullable default TerminalSession findPaneById(@NonNull String id) {
        return null;
    }

    /**
     * An AI coding agent's own report about the pane it runs in, from {@code launcherctl agent}.
     * {@code state} null clears the pane and hands it back to the screen rules.
     */
    default void reportAgentStatus(@NonNull TerminalSession pane, @Nullable String agent,
                                   @Nullable AgentStatus.State state) {}

    /**
     * The conversation id an agent's session hook reported for its pane. Kept on the pane and
     * saved with the arrangement, so a restored pane resumes the same conversation.
     */
    default void reportAgentSession(@NonNull TerminalSession pane, @NonNull String agent,
                                    @NonNull String sessionId) {}

    // --- Shells ---

    /** The service holding every live shell, or null while it is not bound. */
    @Nullable TermuxService service();

    /** Marks output activity on a shell, which is tmux's monitor-activity. */
    void noteShellActivity(@Nullable TerminalSession session);

    /** Asks for one coalesced repaint of the window chips, without counting anything as activity. */
    default void scheduleWindowBarRefresh() {}

    /** Marks a shell as wanting attention, e.g. after a bell. */
    void noteShellAttention(@NonNull TerminalSession session);

    void clearShellAttention(int shellPid);

    /**
     * A shell has ended, told before its pane or session is taken down, while its exit status is
     * readable and it is still the current shell if it was on screen. For a feature that started
     * a shell and wants to know how it went.
     */
    default void onShellFinished(@NonNull TerminalSession session) {}

    /** The corner chip that reports a session switch, an exit, or a refused split. */
    /**
     * Raises a notice the terminal is the subject of, held for as long as its kind is worth
     * reading. Goes quiet inside {@code runWithoutNotices}, so an operation that is visible in
     * itself does not narrate itself as well.
     */
    void showTerminalNotice(@Nullable String text, @NonNull AppNoticeItem.Hold hold);

    /** Re-reads the standing rows for shells running in the background. */
    void syncBackgroundProcessStack();

    // --- Sessions, windows and the drawer ---

    /** The drawer-visible session list. */
    @NonNull Sessions sessions();

    /**
     * The drawer-visible session list, i.e. the tab strip: one row per session, with the secondary
     * shells of split panes filtered out.
     */
    interface Sessions {

        /** How many rows the drawer shows. */
        int count();

        /** The shell behind the row at {@code index}, or null when there is none. */
        @Nullable TerminalSession at(int index);

        /** Where {@code session} sits in the list, or -1 when it is not a row of its own. */
        int indexOf(@Nullable TerminalSession session);

        /** The primary shell of the visible tab, which is what the drawer keys off. */
        @Nullable TerminalSession currentTabPrimary();

        /** The launcher's tmux-style number of the focused session, or 0 when there is none. */
        int currentNumber();

        /** The launcher's tmux-style number of {@code shell}'s session, or 0 when untracked. */
        int numberOf(@Nullable TerminalSession shell);

        /** The name of {@code shell}'s session, or null when it is unnamed. */
        @Nullable String nameOf(@Nullable TerminalSession shell);
    }

    /** Rebuilds the visible session list from the live session/window/pane topology. */
    void rebuildDrawerSessions();

    /** Tells the window bar and the sessions browser their rows changed. */
    void notifySessionListUpdated();

    /** Shows the session's tab and focuses the pane displaying it. */
    boolean activateSessionInPanes(TerminalSession session);

    /** Snapshots the outgoing terminal so an arrival has something to slide away. */
    void captureTerminalDeparture();

    /** The horizontal session-travel arrival, in the direction the list was walked. */
    void animateSessionArrival(int direction);

    /** The vertical arrival a created or closed session gets. */
    void animateSessionLifecycleArrival(int direction);

    /** The window's last pane closed, so drop the window from its session. */
    void onWindowEmptied(TerminalPaneController.Window window);

    void closeCurrentSession();

    boolean cloneCurrentBrowserSession();

    boolean resetCurrentSession();

    void showSessionBrowser();

    void toggleSessionsPanel();

    boolean isSessionsPanelShowing();

    boolean renameCurrentSessionTo(@Nullable String name);

    @Nullable String currentSessionName();

    /** Renames by browser index, which skips no session and so differs from the drawer index. */
    boolean renameBrowserSession(int index, @Nullable String name);

    @Nullable String browserSessionName(int index);

    void createNewWindow();

    /**
     * The tiling desktop (#418, behind the Terl switch) runs window and session tools itself while
     * it is on: true when it took {@code toolName}, which then goes no further. Always false while
     * the switch is off.
     */
    default boolean tilingDesktopRunsTool(@NonNull String toolName) { return false; }

    /**
     * Under the tiling desktop, whether the window showing {@code session} is a Float (a tile is
     * not); null when no tiling window shows it. Every Terl window is a hosted float to the pane
     * controller, so its own float mark says nothing of the window's.
     */
    @Nullable
    default Boolean tilingWindowFloats(@NonNull TerminalSession session) { return null; }

    /** Whether the Terl desktop switch is on: the tools only it runs are unavailable otherwise. */
    default boolean isTerlDesktopOn() { return false; }

    /** Terl's windows for the window routes while its desktop runs; null otherwise (v1's row answers). */
    @Nullable default TerlWindows terlWindows() { return null; }

    /**
     * A new terminal asked for while Home is in front opens as a Home float on the page in view,
     * the first one too, never as a window that takes the screen. True when it was handled so
     * (shell named {@code sessionName}, null for unnamed); false leaves the launch to the caller.
     */
    default boolean openNewTerminalOnHome(@Nullable String sessionName) { return false; }

    /**
     * The next brand-new shell joins the Workspace place on screen as a new session in front of
     * it ({@code true}, the New session key binding) rather than becoming a Workspace of its own
     * (#357, {@link NewShellPlacement}). Set around one {@code addNewSession} call and cleared.
     */
    default void setNextShellJoinsPlace(boolean join) { }

    /**
     * The next/previous session keys: the session after (or before) the one in front of the
     * Workspace place on screen comes in front. True when the keys were handled so, also when the
     * place holds one session and nothing moved; false leaves them to the old session list.
     */
    default boolean cycleSessionInPlace(boolean forward) { return false; }

    void closeCurrentWindow();

    void switchWindow(boolean forward);

    /**
     * Brings the row's window at place {@code index} in front, counted from 0 along the row as
     * the window chips stand — the display window's place included while it is in the row.
     */
    boolean selectWindow(int index);

    /**
     * Moves the window at {@code from} to {@code to} in the current session's row, both row
     * places counted from 0 as {@link #selectWindow} counts them; the window in front stays in
     * front. False when either is outside the row.
     */
    boolean moveWindow(int from, int to);

    /**
     * Consume ({@link ColumnPolicy}): the current window's neighbour in the row, on the left when
     * {@code fromLeft} and on the right otherwise, joins it as panes beside its focused pane and
     * leaves the row; the current window stays current. False when there is no such neighbour.
     */
    boolean consumeWindow(boolean fromLeft);

    /**
     * Expel ({@link ColumnPolicy}): the current window's focused pane leaves into a new window of
     * its own, right after the current one (right before it when {@code toLeft}), which becomes
     * current. False for a window of one pane, or while a Home float has the focus.
     */
    boolean expelPane(boolean toLeft);

    /** How many windows the current row has, the display window's included. */
    int currentWindowCount();

    /** The row place of the window in front, as {@link #selectWindow} counts it, or -1. */
    int currentWindowIndex();

    /**
     * The row place of the session's terminal window {@code window}, as
     * {@link #currentSessionWindows()} and {@code pane.list} count them: the same number unless
     * the display window stands before it in the row.
     */
    default int rowIndexOf(int window) { return window; }

    /**
     * Whether the window in front of the current row is the display window, which has no panes:
     * the pane and window-content actions answer that plainly rather than acting behind it.
     */
    default boolean isDisplayWindowInFront() { return false; }

    boolean promptCurrentWindowRename();

    boolean renameCurrentWindowTo(@Nullable String name);

    @Nullable String currentWindowName();

    /** Opens the rename editor for {@code target}. */
    boolean beginTerminalRename(@NonNull TerminalRenameTarget target);

    // --- Workspaces ---

    @NonNull TerminalWorkspace saveWorkspace(@NonNull String requestedName, boolean overwrite)
        throws TerminalWorkspace.WorkspaceException;

    @NonNull TerminalWorkspace.LoadResult loadWorkspace(@NonNull String name, boolean replace)
        throws TerminalWorkspace.WorkspaceException;

    @NonNull List<TerminalWorkspaceStore.Entry> listWorkspaces()
        throws TerminalWorkspace.WorkspaceException;

    void deleteWorkspace(@NonNull String name) throws TerminalWorkspace.WorkspaceException;

    void showWorkspacePicker();

    void promptSaveWorkspace();

    // --- Appearance ---

    /**
     * appearance.set_wallpaper: the Appearance editor on its Appearance card, whose Wallpaper row
     * is in view; its Change raises the picker. The picker is no door of its own.
     */
    void openWallpaperPicker();

    boolean toggleWallpaperMode();

    boolean isWallpaperModeEnabled();

    /**
     * What the terminal's default text stands on, which the palette's contrast is measured
     * against: {@link android.graphics.Color#TRANSPARENT} while the terminal stands on its own
     * opaque background, otherwise the opaque composite a translucent pane shows — wallpaper, the
     * launcher's dim, the pane's tint — averaged over the panes, one palette serving them all.
     * Cheap: it reads what the chrome last measured and never samples.
     */
    default int terminalTextGround() {
        return android.graphics.Color.TRANSPARENT;
    }

    /**
     * The ink the pane band decided on for {@link #terminalTextGround()}, weighing both inks
     * against every pane; null while the terminal is opaque, before a pane is measured, or with
     * the even-out stage off, when the palette judges the ground itself. The ground is the band's
     * worst end for this ink, so the palette wears it as decided rather than judging it there.
     */
    @androidx.annotation.Nullable
    default com.termux.app.chrome.ChromeInk.Polarity terminalBandPolarity() {
        return null;
    }

    /**
     * What the terminal's default text really stands on, which its contrast floor is held against
     * ({@code TerminalView#setContrastBackdrop}): {@link android.graphics.Color#TRANSPARENT} while
     * the terminal stands on its own opaque background, otherwise {@link #terminalTextGround()}
     * with the panes' legibility veil over it. Cheap: it reads what the chrome last measured.
     */
    default int terminalTextSurface() {
        return android.graphics.Color.TRANSPARENT;
    }

    /**
     * Runs {@code listener} whenever {@link #terminalTextGround()} or
     * {@link #terminalTextSurface()} may have moved: a wallpaper,
     * opacity or tint change, a pane resized by the keyboard or a split. It can run from inside a
     * draw, so it must only post. Null removes it.
     */
    default void setTerminalTextGroundListener(@Nullable Runnable listener) {}

    /**
     * The ground a previous run measured, for {@link #terminalTextGround()} to answer until a pane
     * is measured in this one; transparent when none ever was, and the nominal glass stands in.
     */
    default void seedTerminalTextGround(int ground) {}

    boolean toggleCursorTrail();

    boolean isCursorTrailEnabled();

    void openSurfaceEditor();

    /** Repaints the window ground for whichever session is now current. */
    void updateWindowBackgroundForCurrentSession();

    // --- App surfaces ---

    void openSettings();

    /** Opens help for the place the wall is resting on — the same help the corner tabs open. */
    void showHelpOverlay();

    /**
     * Opens the help centre on its own screen, the way Settings does. A host that has no such
     * screen falls back to the overlay.
     */
    default void openHelpScreen() { showHelpOverlay(); }

    void openLookAndFeel();

    void openAppsBar();

    /** Opens the launcher's app drawer, the apps grid the pinned apps row pulls down. */
    void openAppDrawer();

    void showCommandPalette();

    /** Opens the page switcher above the key row, as a tap on its key would. */
    void showPageSwitcher();

    void showExtraKeysRowEditor();

    /** Flip mouse mode; returns the new state. */

    boolean toggleMouseMode();

    /**
     * The keyboard key while mouse mode's touchpad holds the keyboard frame on the Display place:
     * it swaps the frame's content — touchpad or keyboard — instead of putting the frame away.
     * True when it was taken and the keyboard should be left alone.
     */
    boolean toggleDisplayFrameKeyboard();

    /**
     * True while the Display place is typed into with the phone's own keyboard. That keyboard
     * answers a request there whether or not the launcher's own keyboard is switched on.
     */
    default boolean displayTakesSystemKeyboard() {
        return false;
    }

    /**
     * Flips the in-app keyboard's clipboard panel, answering whether it is now up. False when
     * there is no keyboard on screen to stand it over.
     */
    default boolean toggleKeyboardClipboard() {
        return false;
    }

    /**
     * Starts a dictation when none is listening, on whichever place is on screen, or stops the
     * one that is; the text waits in the dictation panel either way. Answers whether a dictation
     * is listening now.
     */
    default boolean toggleVoiceDictation() {
        return false;
    }

    /**
     * Turns minimal mode on or off, as the corner tab's minimal button does, from any page.
     * Answers whether minimal mode is on now.
     */
    default boolean toggleMinimalMode() {
        return false;
    }

    /** Toggles the key inspector, answering whether it is now open. */
    boolean toggleKeyInspector();

    /** The legacy text-input dialog, which needs a themed activity window to be shown in. */
    void showTextInputDialog(int titleRes, @Nullable String initialText, int confirmRes,
                             @NonNull TextInputDialogUtils.TextSetListener onConfirm);

    // --- Performance ---

    void resetTerminalPerformanceMetrics();

    @NonNull TerminalFrameMetricsMonitor.Snapshot frameMetricsSnapshot();

    // --- Sibling clients ---

    @Nullable TermuxTerminalSessionActivityClient sessionClient();

    @Nullable TermuxTerminalViewClient viewClient();
}
