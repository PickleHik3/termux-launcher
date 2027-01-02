package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.TermuxService;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.shared.termux.terminal.TermuxTerminalSessionClientBase;
import com.termux.terminal.ClipboardReadRequest;
import com.termux.terminal.KittyClipboard;
import com.termux.terminal.KittyNotification;
import com.termux.terminal.ProgramStatus;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalEngine;
import com.termux.terminal.TerminalSession;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * The one client every shell has for its whole life. It belongs to the service, as the shells do,
 * so a shell is heard whether or not an activity is open.
 *
 * <p>What needs no activity is done here: the shell's pid, its engine, what ends with it, and a
 * message, a bell or a status for the phone's notification shade. The rest goes to the
 * {@link ShellScreen} that shows the shell. Android can run several at once (a launch on a second
 * display), and each hears its own shells only: output reaches every one that shows the shell, a
 * question reaches the one in sight. A shell shown nowhere belongs to the launcher opened last.
 */
public final class SessionReports extends TermuxTerminalSessionClientBase {

    @NonNull private final TermuxService mService;
    @NonNull private final Consumer<TerminalSession> mListing;

    /** The activities open now, the last opened at the end. Copied on write: a report may close one. */
    private final List<ShellScreen> mScreens = new CopyOnWriteArrayList<>();

    /** Speaks for a shell while no activity is open; built at the first need. */
    @Nullable private ShellSignals mSignals;

    /** @param listing told of a shell whose name changed or that ended, for a list that names it */
    public SessionReports(@NonNull TermuxService service, @NonNull Consumer<TerminalSession> listing) {
        mService = service;
        mListing = listing;
    }

    // --- Activities ---

    /** {@code screen} opened, or is on top again. */
    public void attach(@NonNull ShellScreen screen) {
        mScreens.remove(screen);
        mScreens.add(screen);
    }

    /** {@code screen} is going; the others keep theirs. */
    public void detach(@NonNull ShellScreen screen) {
        mScreens.remove(screen);
    }

    public void detachAll() {
        mScreens.clear();
    }

    /** The launcher opened last, or null while none is. */
    @Nullable
    public TermuxTerminalSessionActivityClient launcher() {
        ShellScreen last = lastTakingLooseShells();
        return last instanceof TermuxTerminalSessionActivityClient ? (TermuxTerminalSessionActivityClient) last : null;
    }

    @Nullable
    private ShellScreen lastTakingLooseShells() {
        ShellScreen last = null;
        for (ShellScreen screen : mScreens) if (screen.takesLooseShells()) last = screen;
        return last;
    }

    /** Tells every activity that shows {@code session}; with none, the launcher. False when nobody was told. */
    private boolean tell(@NonNull TerminalSession session, @NonNull Consumer<ShellScreen> report) {
        boolean told = false;
        for (ShellScreen screen : mScreens) {
            if (!screen.showsShell(session)) continue;
            report.accept(screen);
            told = true;
        }
        if (told) return true;
        ShellScreen launcher = lastTakingLooseShells();
        if (launcher == null) return false;
        report.accept(launcher);
        return true;
    }

    /**
     * The one activity that answers for {@code session}: of those that show it one in sight, the
     * last opened first; with none, the launcher. Null while no activity is open for it.
     */
    @Nullable
    private ShellScreen screenOf(@NonNull TerminalSession session) {
        ShellScreen found = null;
        for (ShellScreen screen : mScreens)
            if (screen.showsShell(session) && (found == null || screen.isVisible() || !found.isVisible())) found = screen;
        return found != null ? found : lastTakingLooseShells();
    }

    @NonNull
    private ShellSignals signals() {
        if (mSignals == null) mSignals = new ShellSignals(mService, new Nowhere());
        return mSignals;
    }

    /** What {@link ShellSignals} is told while no activity is open. */
    private final class Nowhere implements ShellSignals.Screen {
        @Override public boolean isVisible() {
            return false;
        }

        @Nullable @Override public TerminalSession shellInFront() {
            return null;
        }

        @Nullable @Override public String windowKey(@NonNull TerminalSession session) {
            return null;
        }

        @Override public void noteAttention(@NonNull TerminalSession session) { }

        @Override public void refreshHeaders() { }

        @Nullable @Override public String describe(@NonNull TerminalSession session) {
            return ShellTag.of(mService, session, null);
        }

        @Override public void bringToFront(@NonNull TerminalSession session) { }
    }

    // --- What an activity draws ---

    @Override
    public void onTextChanged(@NonNull TerminalSession session) {
        tell(session, screen -> screen.onTextChanged(session));
    }

    @Override
    public void onTitleChanged(@NonNull TerminalSession session) {
        tell(session, screen -> screen.onTitleChanged(session));
        OpenTerminalsWidget.changed(mService);
        // The Assistant's list of shared terminals names them by their titles; it is the launcher's.
        ShellScreen launcher = lastTakingLooseShells();
        if (launcher != null && launcher.isVisible()) mListing.accept(session);
    }

    @Override
    public void onColorsChanged(@NonNull TerminalSession session) {
        tell(session, screen -> screen.onColorsChanged(session));
    }

    @Override
    public void onPointerShapeChanged(@NonNull TerminalSession session, @Nullable String shape) {
        tell(session, screen -> screen.onPointerShapeChanged(session, shape));
    }

    // --- The shell itself ---

    @Override
    public void setTerminalShellPid(@NonNull TerminalSession session, int pid) {
        TermuxSession started = mService.getTermuxSessionForTerminalSession(session);
        if (started != null) started.getExecutionCommand().mPid = pid;
    }

    @Override
    public boolean prefersGhosttyEngine() {
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(mService, false);
        return preferences != null && TerminalEngine.isGhosttyPreference(preferences.getTerminalEngine());
    }

    @Override
    public Integer getTerminalCursorStyle() {
        return mService.terminalCursorStyle();
    }

    @Override
    public boolean showsExitLine(@NonNull TerminalSession session) {
        ShellScreen screen = screenOf(session);
        return screen == null || screen.showsExitLine(session);
    }

    @Nullable
    @Override
    public String exitLine(@NonNull TerminalSession session) {
        ShellScreen screen = screenOf(session);
        return screen == null ? null : screen.exitLine(session);
    }

    /**
     * What a shell held goes with it, open activity or not: the in-app keyboard it kept down
     * (tlstore-ui's {@code keyboard.hide --hold}) and its notification. Its place is the
     * activity's to close.
     */
    @Override
    public void onSessionFinished(@NonNull TerminalSession session) {
        TerminalActionDispatcher.getInstance().onSessionFinished(session);
        signals().sessionFinished(session);
        mListing.accept(session);
        tell(session, screen -> screen.onSessionFinished(session));
    }

    // --- What a program says to the user ---

    @Override
    public void onBell(@NonNull TerminalSession session) {
        ShellScreen screen = screenOf(session);
        if (screen != null) screen.onBell(session);
        else signals().bell(session);
    }

    @Override
    public void onNotification(@NonNull TerminalSession session, String title, String body) {
        ShellScreen screen = screenOf(session);
        if (screen != null) screen.onNotification(session, title, body);
        else signals().terminalMessage(session, title, body);
    }

    @Override
    public void onKittyNotification(@NonNull TerminalSession session, @NonNull KittyNotification notification) {
        ShellScreen screen = screenOf(session);
        if (screen != null) screen.onKittyNotification(session, notification);
        else signals().notify(session, notification);
    }

    @Override
    public void onKittyNotificationClose(@NonNull TerminalSession session, @NonNull String id) {
        ShellScreen screen = screenOf(session);
        if (screen != null) screen.onKittyNotificationClose(session, id);
        else signals().notifyClose(session, id);
    }

    @Override
    public void onProgramStatusChanged(@NonNull TerminalSession session, @NonNull List<ProgramStatus> raised) {
        ShellScreen screen = screenOf(session);
        TerminalEmulator emulator = session.getEmulator();
        if (screen != null) screen.onProgramStatusChanged(session, raised);
        else if (emulator != null) signals().programStatus(session, raised, emulator.getProgramStatus());
    }

    @Override
    public void onCommandFinished(@NonNull TerminalSession session, int exitCode) {
        ShellScreen screen = screenOf(session);
        if (screen != null) screen.onCommandFinished(session, exitCode);
    }

    // --- The clipboard: only through an activity, so never while none is open ---

    @Override
    public void onCopyTextToClipboard(@NonNull TerminalSession session, String text) {
        ShellScreen screen = screenOf(session);
        if (screen != null) screen.onCopyTextToClipboard(session, text);
    }

    @Override
    public void onPasteTextFromClipboard(@Nullable TerminalSession session) {
        ShellScreen screen = session == null ? lastTakingLooseShells() : screenOf(session);
        if (screen != null) screen.onPasteTextFromClipboard(session);
    }

    @Override
    public String onReadTextFromClipboard(@NonNull TerminalSession session) {
        ShellScreen screen = screenOf(session);
        return screen == null ? null : screen.onReadTextFromClipboard(session);
    }

    @Override
    public void onClipboardReadRequest(@NonNull TerminalSession session, @NonNull ClipboardReadRequest request) {
        ShellScreen screen = screenOf(session);
        if (screen != null) screen.onClipboardReadRequest(session, request);
        else super.onClipboardReadRequest(session, request);
    }

    @Override
    public void onReadClipboard(@NonNull TerminalSession session, boolean pasted,
                                @NonNull KittyClipboard.ReadCallback callback) {
        ShellScreen screen = screenOf(session);
        if (screen != null) screen.onReadClipboard(session, pasted, callback);
        else super.onReadClipboard(session, pasted, callback);
    }

    @Override
    public void onWriteClipboard(@NonNull TerminalSession session, @NonNull Map<String, byte[]> images,
                                 @Nullable String text) {
        ShellScreen screen = screenOf(session);
        if (screen != null) screen.onWriteClipboard(session, images, text);
    }
}
