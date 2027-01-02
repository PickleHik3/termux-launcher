package com.termux.app.terminal;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PointF;
import android.view.KeyEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.TermuxService;
import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.app.terminal.rename.TerminalRenameTarget;
import com.termux.app.terminal.extrakeys.ExtraKeyModifiers;
import com.termux.shared.termux.interact.TextInputDialogUtils;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;
import com.termux.shared.termux.settings.properties.TermuxSharedProperties;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A {@link TerminalHost} with no activity behind it: every call is recorded in {@link #calls} and
 * answered from a field a test can set.
 *
 * <p>Shared by the tests of all three terminal clients, so the surface only has to be stubbed once.
 * Nothing here reaches for a real view, service or pane controller — a tool that needs one is
 * exercised on its refusal path instead.
 */
class FakeTerminalHost implements TerminalHost {
    /** Every host method the client under test called, in order, by name. */
    final List<String> calls = new ArrayList<>();

    static Context testContext() {
        return RuntimeEnvironment.getApplication();
    }

    /** Properties parsed from {@code lines}, written to a throwaway file as the real loader wants. */
    static TermuxSharedProperties testProperties(String... lines) throws IOException {
        File file = File.createTempFile("termux-host", ".properties");
        Files.write(file.toPath(), String.join("\n", lines).getBytes(StandardCharsets.UTF_8));
        return new TermuxSharedProperties(testContext(), "test",
            Collections.singletonList(file.getAbsolutePath()),
            TermuxPropertyConstants.TERMUX_APP_PROPERTIES_LIST,
            new TermuxSharedProperties.SharedPropertiesParserClient()) {
        };
    }

    final Context context;
    final TermuxSharedProperties properties;
    final TermuxAppSharedPreferences preferences;
    final FakeSessions sessions = new FakeSessions();

    // Activity state
    boolean alive = true;
    boolean visible = true;
    boolean splitPanesEnabled = true;
    boolean activityRecreated;
    boolean onResumeAfterOnCreate;

    // Views and session
    @Nullable TerminalSession currentSession;
    @Nullable TerminalView focusedView;
    final List<TerminalView> paneViews = new ArrayList<>();
    /** Split panes: the view showing each session, consulted before {@link #focusedView}. */
    final Map<TerminalSession, TerminalView> sessionViews = new LinkedHashMap<>();
    boolean hasToolbar = true;
    boolean terminalViewSelected;
    int flushDockRequests;
    int paneFontSize;
    int paneCompactReturn = FontCompactPolicy.NOT_COMPACT;
    boolean overlaysConsume;
    /** Whether the shell's program gets its pane's sideways swipes; null while there is nothing to choose. */
    @Nullable Boolean swipesToProgram;
    /** A Terminal widget on Home holds focus (the Home terminal a tap raises the keyboard for). */
    boolean homeTerminalWidgetFocused;

    // Panes
    @Nullable Integer lastResizeKeyCode;
    @Nullable String lastLayout;
    @Nullable String lastEdge;
    @Nullable Boolean lastRotateClockwise;
    boolean resizeActivePaneResult = true;
    boolean applyPaneLayoutResult = true;
    boolean cyclePaneLayoutResult = true;
    @Nullable String lastWallPage;
    boolean goToWallPageResult = true;
    boolean equalizePaneLayoutResult = true;
    boolean rotatePaneLayoutResult = true;
    boolean moveFocusedPaneToEdgeResult = true;

    // Sessions and windows
    boolean cloneCurrentBrowserSessionResult = true;
    boolean resetCurrentSessionResult = true;
    boolean sessionsPanelShowing;
    boolean renameCurrentSessionToResult = true;
    boolean renameBrowserSessionResult = true;
    boolean renameCurrentWindowToResult = true;
    boolean promptCurrentWindowRenameResult = true;
    boolean promptCurrentSessionRenameResult = true;
    boolean beginTerminalRenameResult = true;
    @Nullable String sessionName = "session";
    @Nullable String windowName = "window";
    @Nullable String browserSessionName = "browser";
    @Nullable String lastRenamedSessionName;
    @Nullable String lastRenamedWindowName;
    @Nullable String lastRenamedBrowserName;
    int lastRenamedBrowserIndex = -1;
    @Nullable Integer lastSelectedWindow;
    @Nullable int[] lastMovedWindow;
    @Nullable Boolean lastConsumedFromLeft;
    @Nullable Boolean lastExpelledToLeft;
    boolean consumeWindowResult = true;
    boolean expelPaneResult = true;

    // Workspaces
    List<TerminalWorkspaceStore.Entry> workspaceEntries = Collections.emptyList();
    @Nullable TerminalWorkspace.WorkspaceException workspaceFailure;
    @Nullable String lastDeletedWorkspaceName;

    // Appearance and app surfaces
    boolean wallpaperEnabled;
    boolean cursorTrailEnabled;
    boolean toggleWallpaperModeResult = true;
    boolean toggleCursorTrailResult = true;
    boolean keyInspectorOpen = true;
    boolean showTerminalActionSheetResult = true;
    @Nullable PointF lastActionSheetAnchor;
    @Nullable String lastActionHint;
    final List<String> toasts = new ArrayList<>();
    final List<String> terminalNotices = new ArrayList<>();

    // Shells
    @Nullable TermuxService service;
    final List<TerminalSession> shellActivity = new ArrayList<>();
    final List<TerminalSession> shellAttention = new ArrayList<>();

    // Sibling clients
    @Nullable TermuxTerminalSessionActivityClient sessionClient;
    @Nullable TermuxTerminalViewClient viewClient;

    FakeTerminalHost(@NonNull Context context, @NonNull TermuxSharedProperties properties) {
        this.context = context;
        this.properties = properties;
        SharedPreferences sharedPreferences = context.getSharedPreferences(
            "fake-terminal-host-" + System.nanoTime(), Context.MODE_PRIVATE);
        this.preferences = new TermuxAppSharedPreferences(context, sharedPreferences, null);
    }

    private void record(@NonNull String name) {
        calls.add(name);
    }

    /** Whether {@code name} was called at least once. */
    boolean called(@NonNull String name) {
        return calls.contains(name);
    }

    /** The drawer-visible session list, backed by a plain list a test fills. */
    static final class FakeSessions implements Sessions {

        final List<TerminalSession> rows = new ArrayList<>();
        final Map<TerminalSession, Integer> numbers = new LinkedHashMap<>();
        final Map<TerminalSession, String> names = new LinkedHashMap<>();
        int currentNumber;

        @Override public int count() {
            return rows.size();
        }

        @Override @Nullable public TerminalSession at(int index) {
            return index < 0 || index >= rows.size() ? null : rows.get(index);
        }

        @Override public int indexOf(@Nullable TerminalSession session) {
            return session == null ? -1 : rows.indexOf(session);
        }

        @Override @Nullable public String nameOf(@Nullable TerminalSession shell) {
            return names.get(shell);
        }
    }

    // --- Views and session ---

    @Override @Nullable public TerminalView focusedView() {
        return focusedView;
    }

    @Override public boolean isHomeTerminalWidgetFocused() {
        return homeTerminalWidgetFocused;
    }

    /** A slide between Home and the Workspaces is under way ({@link #placesMove}). */
    boolean placesMove;

    @Override public boolean placesMove() {
        return placesMove;
    }

    /** The down time of the touch that moved focus to another pane ({@link #touchMovedFocus}); -1 for none. */
    long focusMovingTouch = -1L;

    @Override public boolean touchMovedFocus(long downTime) {
        return downTime == focusMovingTouch;
    }

    @Override @Nullable public TerminalSession currentSession() {
        return currentSession;
    }

    /** No terminal has the keys: Home, a Linux window. */
    boolean noneHasKeys;

    @Override @Nullable public TerminalSession typingShell() {
        return noneHasKeys ? null : currentSession;
    }

    private final ExtraKeyModifiers extraKeyModifiers = new ExtraKeyModifiers();

    @Override @NonNull public ExtraKeyModifiers extraKeyModifiers() {
        return extraKeyModifiers;
    }

    @Override public void setRootViewLoggingEnabled(boolean enabled) {
        record("setRootViewLoggingEnabled");
    }

    // --- Settings ---

    @Override public TermuxAppSharedPreferences preferences() {
        return preferences;
    }

    @Override public TermuxSharedProperties properties() {
        return properties;
    }

    // --- Activity state ---

    @Override public boolean isActivityRecreated() {
        return activityRecreated;
    }

    @Override public boolean isOnResumeAfterOnCreate() {
        return onResumeAfterOnCreate;
    }

    @Override public boolean isSplitPanesEnabled() {
        return splitPanesEnabled;
    }

    @Override public void finishActivityIfNotFinishing() {
        record("finishActivityIfNotFinishing");
    }

    boolean inAppKeyboardEnabled;
    String inAppKeyboardLayout = "main";

    @Override public boolean isInAppKeyboardEnabled() {
        return inAppKeyboardEnabled;
    }

    @Override public boolean cycleInAppKeyboardLayout(int delta) {
        record("cycleInAppKeyboardLayout:" + delta);
        return inAppKeyboardEnabled;
    }

    @Override public boolean selectInAppKeyboardLayout(@NonNull String layoutId) {
        record("selectInAppKeyboardLayout:" + layoutId);
        if (!inAppKeyboardEnabled) return false;
        inAppKeyboardLayout = layoutId;
        return true;
    }

    @NonNull
    @Override public String activeInAppKeyboardLayout() {
        return inAppKeyboardLayout;
    }

    /** The place's keyboard type, as a real store would hold it for one place and orientation. */
    KeyboardForm keyboardForm = KeyboardForm.DOCKED;
    /** False makes the write fail the way an activity with no preferences yet does. */
    boolean keyboardFormWritable = true;
    boolean inAppKeyboardShown;

    @NonNull
    @Override public KeyboardForm keyboardForm() {
        return keyboardForm;
    }

    @Override public boolean setKeyboardForm(@NonNull KeyboardForm form) {
        record("setKeyboardForm:" + form.storageValue());
        if (!keyboardFormWritable) return false;
        keyboardForm = form;
        return true;
    }

    boolean fieldsRaiseKeyboard = true;

    @Override public boolean isKeyboardUp() { return inAppKeyboardShown; }

    @Override public boolean fieldsRaiseKeyboard() { return fieldsRaiseKeyboard; }

    @Override public boolean showInAppKeyboard(boolean fromFocus) {
        record("showInAppKeyboard:" + (fromFocus ? "focus" : "manual"));
        if (!inAppKeyboardEnabled && !displayTakesSystemKeyboard) return false;
        inAppKeyboardShown = true;
        return true;
    }

    @Override public boolean hideInAppKeyboard(boolean fromFocus) {
        record("hideInAppKeyboard:" + (fromFocus ? "focus" : "manual"));
        if (!inAppKeyboardEnabled && !displayTakesSystemKeyboard) return false;
        inAppKeyboardShown = false;
        return true;
    }

    // --- Font size ---

    @Override public int activePaneFontSize() {
        return paneFontSize;
    }

    @Override public boolean setActivePaneFontSize(int size) {
        paneFontSize = size;
        paneCompactReturn = FontCompactPolicy.afterManualChange(paneCompactReturn);
        return true;
    }

    public boolean activePaneCompact() {
        return FontCompactPolicy.isCompact(paneCompactReturn);
    }

    @Override public boolean toggleActivePaneCompact(int compactSize) {
        FontCompactPolicy.Next next =
            FontCompactPolicy.toggle(paneFontSize, paneCompactReturn, compactSize);
        paneFontSize = next.pinnedSize;
        paneCompactReturn = next.returnSize;
        return true;
    }

    @Override public boolean refreshPaneFontSizes() {
        record("refreshPaneFontSizes");
        return true;
    }

    // --- Soft keyboard ---

    @Override public void onSystemImeRequested() {
        record("onSystemImeRequested");
    }

    @Override public boolean shouldDelaySoftKeyboardShowOnResume() {
        return false;
    }

    @Override public boolean areSoftKeyboardFlagsDisabled() {
        return false;
    }

    @Override public void disableSoftKeyboard(@Nullable View view) {
        record("disableSoftKeyboard");
    }

    @Override public void clearDisableSoftKeyboardFlags() {
        record("clearDisableSoftKeyboardFlags");
    }

    @Override public void setSoftKeyboardAlwaysHiddenFlags() {
        record("setSoftKeyboardAlwaysHiddenFlags");
    }

    @Override public void setSoftInputModeAdjustResize() {
        record("setSoftInputModeAdjustResize");
    }

    @Override public void setSoftKeyboardVisibility(@NonNull Runnable showSoftKeyboardRunnable,
                                                    @Nullable View view, boolean visible) {
        record("setSoftKeyboardVisibility");
        if (visible && view != null) view.postDelayed(showSoftKeyboardRunnable, 500);
    }

    // --- Keybind hints ---

    @Override public boolean isKeybindHintPopupVisible() {
        return false;
    }

    @Override public void onKeybindHintConsumed() {
        record("onKeybindHintConsumed");
    }

    @Override public void toggleKeybindHintFullPopup() {
        record("toggleKeybindHintFullPopup");
    }

    @Override public void setHardwareKeybindHintPrefix(@Nullable String prefix, boolean shift) {
        record("setHardwareKeybindHintPrefix");
    }

    @Override public void playKeyChordCancelledSound() {
        record("playKeyChordCancelledSound");
    }

    // --- Notices and surfaces ---

    @Override public void showToast(String text, boolean longDuration) {
        record("showToast");
        toasts.add(text);
    }

    @Override public boolean showTerminalActionSheet(@Nullable PointF anchor) {
        record("showTerminalActionSheet");
        lastActionSheetAnchor = anchor;
        return showTerminalActionSheetResult;
    }

    @Override @NonNull public TerminalSheetController sheetController() {
        throw new AssertionError("no sheet plane in this fake");
    }

    @Override public boolean beginScrollbackFind() {
        record("beginScrollbackFind");
        return false;
    }

    @Override public void onPaneResized() {}

    @Override public void showHintsOverlay(@NonNull com.termux.terminal.TerminalContent content) {
        record("showHintsOverlay");
    }

    @Override public void showScrollbackSearchOverlay(@NonNull TerminalView view) {
        record("showScrollbackSearchOverlay");
    }

    // --- Modal surfaces ---

    @Nullable @Override public Boolean swipesToProgram(@NonNull TerminalSession shell) {
        return swipesToProgram;
    }

    @Override public void setSwipesToProgram(@NonNull TerminalSession shell, boolean toProgram) {
        swipesToProgram = toProgram;
    }

    @Override public boolean overlaysConsumeKeyDown(int keyCode, @NonNull KeyEvent event) {
        return overlaysConsume;
    }

    @Override public boolean overlaysConsumeKeyUp(int keyCode) {
        return overlaysConsume;
    }

    /** The characters offered to what stands over the terminals; on Home the last of it opens Search. */
    final StringBuilder offered = new StringBuilder();

    /** What stands over the terminals takes a paste whole, as the Assistant's message field does. */
    boolean takesPastes;

    @Override public boolean overlaysConsumeCodePoint(int codePoint, boolean ctrlDown) {
        if (ctrlDown && codePoint == 'v') return overlaysConsume || takesPastes;
        offered.appendCodePoint(codePoint);
        return overlaysConsume;
    }

    // --- Suggestion bar ---

    @Override public boolean typedSearchTakesKey(int keyCode) {
        return false;
    }

    @Override public boolean typedSearchTakesCodePoint(int codePoint, boolean ctrlDown) {
        return false;
    }

    // --- Host identity ---

    @Override @NonNull public Context context() {
        return context;
    }

    @Override public boolean isHostAlive() {
        return alive;
    }

    @Override public boolean isVisible() {
        return visible;
    }

    @Override public void showTerminalActionHint(@NonNull String toolName) {
        record("showTerminalActionHint");
        lastActionHint = toolName;
    }

    // --- Panes and views ---

    @Override @Nullable public TerminalView viewForSession(@Nullable TerminalSession session) {
        if (session == null) return null;
        TerminalView mapped = sessionViews.get(session);
        if (mapped != null) return mapped;
        return session == currentSession ? focusedView : null;
    }

    @Override @NonNull public List<TerminalView> paneViews() {
        return paneViews;
    }

    @Override @Nullable public TerminalPaneController paneController() {
        return null;
    }

    @Override public boolean goToWallPage(@NonNull String page) {
        record("goToWallPage");
        lastWallPage = page;
        return goToWallPageResult;
    }

    // --- Shells ---

    @Override @Nullable public TermuxService service() {
        return service;
    }

    @Override public void noteShellActivity(@Nullable TerminalSession session) {
        record("noteShellActivity");
        shellActivity.add(session);
    }

    @Override public void noteShellAttention(@NonNull TerminalSession session) {
        record("noteShellAttention");
        shellAttention.add(session);
    }

    @Override public void showTerminalNotice(@Nullable String text,
            @NonNull com.termux.app.notice.AppNoticeItem.Hold hold) {
        record("showTerminalNotice");
        terminalNotices.add(text);
    }

    // --- Sessions, windows and the drawer ---

    @Override @NonNull public Sessions sessions() {
        return sessions;
    }

    @Override public void rebuildDrawerSessions() {
        record("rebuildDrawerSessions");
    }

    @Override public void notifySessionListUpdated() {
        record("notifySessionListUpdated");
    }

    @Override public boolean goToShell(@NonNull TerminalSession session) {
        record("goToShell");
        return true;
    }

    /** What the pane of every shell is called; null where none has a pane. */
    @Nullable String paneName;

    @Override @Nullable public String paneNameOf(@NonNull TerminalSession session) {
        return paneName;
    }

    @Override public boolean activateSessionInPanes(TerminalSession session) {
        record("activateSessionInPanes");
        return true;
    }

    @Override public boolean resetCurrentSession() {
        record("resetCurrentSession");
        return resetCurrentSessionResult;
    }

    @Override public void toggleOverview() {
        record("toggleOverview");
    }

    @Override public void createNewWindow() {
        record("createNewWindow");
    }

    /** The one tool the tiling desktop takes, or null while it is off. */
    @Nullable String tilingTakes;

    /** The stack's windows the window routes read; null for none. */
    @NonNull TrmxPanes trmxPanes = TrmxPanes.NONE;

    @Override @NonNull public TrmxPanes trmxPanes() {
        return trmxPanes;
    }

    /** Tools the tiling desktop takes besides {@link #tilingTakes}. */
    final java.util.Set<String> tilingAlsoTakes = new java.util.HashSet<>();

    @Override public boolean tilingDesktopRunsTool(@NonNull String toolName) {
        return toolName.equals(tilingTakes) || tilingAlsoTakes.contains(toolName);
    }

    @Override public boolean beginTerminalRename(@NonNull TerminalRenameTarget target) {
        record("beginTerminalRename");
        return beginTerminalRenameResult;
    }

    // --- Workspaces ---

    @Override @NonNull public List<TerminalWorkspaceStore.Entry> listWorkspaces()
            throws TerminalWorkspace.WorkspaceException {
        record("listWorkspaces");
        if (workspaceFailure != null) throw workspaceFailure;
        return workspaceEntries;
    }

    @Override public void deleteWorkspace(@NonNull String name)
            throws TerminalWorkspace.WorkspaceException {
        record("deleteWorkspace");
        lastDeletedWorkspaceName = name;
        if (workspaceFailure != null) throw workspaceFailure;
    }

    // --- Appearance ---

    @Override public void openWallpaperPicker() {
        record("openWallpaperPicker");
    }

    @Override public boolean toggleWallpaperMode() {
        record("toggleWallpaperMode");
        return toggleWallpaperModeResult;
    }

    @Override public boolean isWallpaperModeEnabled() {
        return wallpaperEnabled;
    }

    @Override public boolean toggleCursorTrail() {
        record("toggleCursorTrail");
        return toggleCursorTrailResult;
    }

    @Override public boolean isCursorTrailEnabled() {
        return cursorTrailEnabled;
    }

    @Override public void openSurfaceEditor() {
        record("openSurfaceEditor");
    }

    @Override public void updateWindowBackgroundForCurrentSession() {
        record("updateWindowBackgroundForCurrentSession");
    }

    // --- App surfaces ---

    @Override public void openSettings() {
        record("openSettings");
    }

    @Override public void showHelpOverlay() {
        record("showHelpOverlay");
    }

    @Override public void openLookAndFeel() {
        record("openLookAndFeel");
    }

    @Override public void openAppDrawer() {
        record("openAppDrawer");
    }

    @Override public void openAppsBar() {
        record("openAppsBar");
    }

    @Override public void showCommandPalette() {
        record("showCommandPalette");
    }

    @Override public void showExtraKeysRowEditor() {
        record("showExtraKeysRowEditor");
    }

    /** What the Trackpad action leaves on; null for Home, which has nothing to turn on. */
    Boolean trackpad;
    @Override public Boolean toggleMouseMode() {
        record("toggleMouseMode");
        return trackpad;
    }

    /** No Display place here, so the keyboard key is never the touchpad frame's. */
    @Override public boolean toggleDisplayFrameKeyboard() {
        return false;
    }

    /** Set when the Display place is standing there typed into with the phone's own keyboard. */
    boolean displayTakesSystemKeyboard;

    @Override public boolean displayTakesSystemKeyboard() {
        return displayTakesSystemKeyboard;
    }

    @Override public boolean toggleKeyInspector() {
        record("toggleKeyInspector");
        return keyInspectorOpen;
    }

    @Override public void showTextInputDialog(int titleRes, @Nullable String initialText,
                                              int confirmRes,
                                              @NonNull TextInputDialogUtils.TextSetListener onConfirm) {
        record("showTextInputDialog");
    }

    // --- Performance ---

    @Override public void resetTerminalPerformanceMetrics() {
        record("resetTerminalPerformanceMetrics");
    }

    @Override @NonNull public TerminalFrameMetricsMonitor.Snapshot frameMetricsSnapshot() {
        return new TerminalFrameMetricsMonitor.Snapshot(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L,
            0L, 0L, 0L, 0L, 0L, 0L);
    }

    // --- Sibling clients ---

    @Override @Nullable public TermuxTerminalSessionActivityClient sessionClient() {
        return sessionClient;
    }

    @Override @Nullable public TermuxTerminalViewClient viewClient() {
        return viewClient;
    }
}
