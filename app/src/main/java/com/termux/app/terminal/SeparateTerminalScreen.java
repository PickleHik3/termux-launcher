package com.termux.app.terminal;

import android.content.Context;
import android.graphics.Color;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.app.TermuxService;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.shared.termux.terminal.TermuxTerminalSessionClientBase;
import com.termux.terminal.ClipboardReadRequest;
import com.termux.terminal.KittyClipboard;
import com.termux.terminal.KittyNotification;
import com.termux.terminal.ProgramStatus;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/** What the one shell of a {@link SeparateTerminalActivity} says, and what the activity answers. */
final class SeparateTerminalScreen extends TermuxTerminalSessionClientBase
    implements ShellScreen, TerminalPalette.Wearer, ShellSignals.Screen {

    @NonNull private final SeparateTerminalActivity mActivity;
    @NonNull private final TerminalView mView;
    @NonNull private final TermuxAppSharedPreferences mPreferences;
    @NonNull private final ShellSignals mSignals;
    @NonNull private final TerminalClipboard mClipboard;
    @NonNull private final TerminalBell mBell;
    @NonNull private final TerminalFonts mFonts;
    @NonNull private final ClipboardReadConsent mConsent;
    @NonNull private final FailedCommandNotice mFailedCommand;
    @Nullable private TerminalSession mShell;
    @Nullable private AlertDialog mQuestion;
    private boolean mVisible;

    SeparateTerminalScreen(@NonNull SeparateTerminalActivity activity, @NonNull TerminalView view,
                           @NonNull TermuxAppSharedPreferences preferences) {
        mActivity = activity;
        mView = view;
        mPreferences = preferences;
        mSignals = new ShellSignals(activity, this);
        mClipboard = TerminalClipboard.create(activity, mSignals);
        mBell = new TerminalBell(activity);
        mFonts = new TerminalFonts(activity, new TerminalFonts.Host() {
            @Override public void onFontConfig(@NonNull TerminalFontConfig.Result config) { }

            @Override public void showFontErrors(@NonNull String text) {
                notice(text);
            }
        });
        mConsent = ClipboardReadQuestion.consent(activity, new Question());
        // A closing window takes no notice: it would go to the launcher, whose terminal this is not.
        mFailedCommand = new FailedCommandNotice(activity, () -> activity.isFinishing() ? null : shellInFront());
        TerminalPalette.shared().open(this);
        TerminalPalette.shared().apply(this);
    }

    /** {@code shell} is the one this shows, from now. */
    void onShell(@NonNull TerminalSession shell) {
        mShell = shell;
        TerminalEmulator emulator = shell.getEmulator();
        if (emulator != null) mView.setRequestedPointerShape(emulator.getPointerShape());
        showName(shell);
        mActivity.wear(colors());
        mSignals.frontMaybeChanged();
    }

    /** What the user or its program calls a terminal; empty for neither. */
    @NonNull
    static String nameOf(@NonNull TerminalSession shell) {
        String name = SeparateTerminals.shared().paneNameOf(shell.mHandle);
        if (name == null || name.trim().isEmpty()) name = shell.mSessionName;
        if (name == null || name.trim().isEmpty()) name = shell.getTitle();
        return name == null ? "" : name.trim();
    }

    /** What the terminal's card says: its name, or the folder it is in. */
    private void showName(@NonNull TerminalSession shell) {
        String name = nameOf(shell);
        mActivity.showName(name.isEmpty() ? folderOf(shell) : name);
    }

    /** The folder it is in, home written the way a shell writes it. */
    @NonNull
    static String folderOf(@NonNull TerminalSession shell) {
        return written(shell.getCwd());
    }

    @NonNull
    static String written(@Nullable String folder) {
        String home = com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH;
        if (folder == null || folder.equals(home)) return "~";
        return folder.startsWith(home + "/") ? "~" + folder.substring(home.length()) : folder;
    }

    // --- The activity's moments ---

    void onStart() {
        mVisible = true;
        TermuxAppSharedProperties properties = TermuxAppSharedProperties.getProperties();
        TerminalPalette.shared().refresh(this);
        mView.setContrastFloor(TerminalPalette.contrastFloor(mPreferences));
        TerminalViewLook.trail(mActivity, mPreferences, mView);
        TerminalViewLook.paddingFill(mPreferences, mView);
        TerminalViewLook.links(mActivity, properties, mView);
        mFonts.apply(Collections.singletonList(mView), true);
        mBell.load();
        mActivity.wear(colors());
        mView.onScreenUpdated();
        blink();
        mSignals.frontMaybeChanged();
        // A program that asked for the clipboard meanwhile has waited for this.
        mConsent.onFrontMaybeChanged();
    }

    void onStop() {
        mVisible = false;
        TerminalViewLook.blink(mActivity, TermuxAppSharedProperties.getProperties(), mView, false);
        mBell.release();
        if (mActivity.service() != null) OpenTerminalsWidget.changed(mActivity.service());
    }

    void onDestroy() {
        if (mQuestion != null) mQuestion.dismiss();
        if (mShell != null) mConsent.onSessionFinished(mShell);
        TerminalPalette.shared().close(this);
    }

    /** The cursor blinks once the view has a terminal to blink in. */
    void blink() {
        if (mVisible) TerminalViewLook.blink(mActivity, TermuxAppSharedProperties.getProperties(), mView, true);
    }

    // --- What it is to the reports, the palette and the signals ---

    @Override public boolean isVisible() {
        return mVisible;
    }

    @Override public boolean showsShell(@NonNull TerminalSession session) {
        return session == mShell;
    }

    @Override public boolean takesLooseShells() {
        return false;
    }

    @NonNull @Override public Context context() {
        return mActivity;
    }

    @NonNull @Override public TermuxAppSharedPreferences preferences() {
        return mPreferences;
    }

    /** Transparent: the text stands on the palette's own background, with no wallpaper behind it. */
    @Override public int textGround() {
        return Color.TRANSPARENT;
    }

    @Override public boolean isLauncher() {
        return false;
    }

    @Override public void onPaletteChanged() {
        mActivity.wear(colors());
        mView.onScreenUpdated();
    }

    @Nullable @Override public TerminalSession shellInFront() {
        return mVisible ? mShell : null;
    }

    @Nullable @Override public String windowKey(@NonNull TerminalSession session) {
        return null;
    }

    @Override public void noteAttention(@NonNull TerminalSession session) { }

    @Override public void refreshHeaders() { }

    @Nullable @Override public String describe(@NonNull TerminalSession session) {
        TermuxService service = mActivity.service();
        return service == null ? null : ShellTag.of(service, session, null);
    }

    @Override public void bringToFront(@NonNull TerminalSession session) {
        SeparateTerminals.shared().show(mActivity, session.mHandle);
    }

    @NonNull
    private int[] colors() {
        TerminalEmulator emulator = mShell == null ? null : mShell.getEmulator();
        return emulator == null ? com.termux.terminal.TerminalColors.COLOR_SCHEME.mDefaultColors
            : emulator.mColors.mCurrentColors;
    }

    // --- What the shell says ---

    @Override public void onTextChanged(@NonNull TerminalSession session) {
        if (mVisible) mView.onScreenUpdated();
        else mView.noteScreenMissed();
    }

    @Override public void onTitleChanged(@NonNull TerminalSession session) {
        showName(session);
    }

    @Override public void onColorsChanged(@NonNull TerminalSession session) {
        mActivity.wear(colors());
    }

    @Override public void onPointerShapeChanged(@NonNull TerminalSession session, @Nullable String shape) {
        mView.setRequestedPointerShape(shape);
    }

    /** Whether what the shell left stays to be read until Enter: it was killed, or never started. */
    private boolean stays(@NonNull TerminalSession session) {
        TermuxService service = mActivity.service();
        return KilledShellNotice.keepsPane(session.getExitStatus(), session.isFinishRequested())
            || service != null && TermuxTerminalSessionActivityClient.neverStarted(service, session);
    }

    @Override public boolean showsExitLine(@NonNull TerminalSession session) {
        return stays(session);
    }

    @Override public void onSessionFinished(@NonNull TerminalSession session) {
        mConsent.onSessionFinished(session);
        if (!stays(session)) closeEnded();
    }

    /** The shell has ended and was read: it goes, and its terminal with it. */
    void closeEnded() {
        TermuxService service = mActivity.service();
        if (service != null && mShell != null && !service.wantsToStop()) service.killTermuxSession(mShell);
        mActivity.leave();
    }

    @Override public void onBell(@NonNull TerminalSession session) {
        mSignals.bell(session);
        if (mVisible) mBell.ring(TermuxAppSharedProperties.getProperties());
    }

    @Override public void onNotification(@NonNull TerminalSession session, String title, String body) {
        mSignals.terminalMessage(session, title, body);
    }

    @Override public void onKittyNotification(@NonNull TerminalSession session, @NonNull KittyNotification notification) {
        mSignals.notify(session, notification);
    }

    @Override public void onKittyNotificationClose(@NonNull TerminalSession session, @NonNull String id) {
        mSignals.notifyClose(session, id);
    }

    @Override public void onProgramStatusChanged(@NonNull TerminalSession session, @NonNull List<ProgramStatus> raised) {
        TerminalEmulator emulator = session.getEmulator();
        if (emulator != null) mSignals.programStatus(session, raised, emulator.getProgramStatus());
    }

    @Override public void onCommandFinished(@NonNull TerminalSession session, int exitCode) {
        mFailedCommand.onCommandFinished(session, exitCode);
    }

    // --- The clipboard ---

    /** The key press ended the selection before this, so the view is asked for what it held. */
    void copySelected() {
        String held = mView.getSelectedTextAtKeyDown();
        if (held == null || held.isEmpty()) held = mView.getSelectedText();
        if (held == null || held.isEmpty()) held = mView.getStoredSelectedText();
        if (held != null && !held.isEmpty()) ClipboardHistory.copy(mActivity, held);
    }

    void paste() {
        if (mVisible && mView.mEmulator != null) mClipboard.paste(mView.mEmulator);
    }

    void pasteContent(@NonNull Uri uri, @NonNull String mime, @NonNull Runnable release) {
        if (mView.mEmulator != null) mClipboard.pasteContent(mView.mEmulator, uri, mime, release);
    }

    @Override public void onCopyTextToClipboard(@NonNull TerminalSession session, String text) {
        if (text != null) mSignals.clipboardWrite(text);
    }

    @Override public void onPasteTextFromClipboard(@Nullable TerminalSession session) {
        paste();
    }

    @Nullable @Override public String onReadTextFromClipboard(@NonNull TerminalSession session) {
        return mSignals.clipboardReadRefusal() != null ? null
            : com.termux.shared.interact.ShareUtils.getTextStringFromClipboardIfSet(mActivity, true);
    }

    @Override public void onClipboardReadRequest(@NonNull TerminalSession session, @NonNull ClipboardReadRequest request) {
        mConsent.onRequest(session, ClipboardReadQuestion.request(request));
    }

    @Override public void onReadClipboard(@NonNull TerminalSession session, boolean pasted,
                                          @NonNull KittyClipboard.ReadCallback callback) {
        mClipboard.read(session.getEmulator(), pasted, callback);
    }

    @Override public void onWriteClipboard(@NonNull TerminalSession session, @NonNull Map<String, byte[]> images,
                                           @Nullable String text) {
        mClipboard.write(images, text);
    }

    /** The question whether a program may read the clipboard, as a dialog. */
    private final class Question implements ClipboardReadQuestion {
        @Nullable @Override public TerminalSession frontShell() {
            return shellInFront();
        }

        @Override public boolean show(@NonNull String title, @NonNull List<Answer> answers, @NonNull Runnable gone) {
            if (!mVisible || mActivity.isFinishing()) return false;
            CharSequence[] labels = new CharSequence[answers.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = answers.get(i).label;
            mQuestion = new MaterialAlertDialogBuilder(mActivity).setTitle(title)
                .setItems(labels, (dialog, which) -> answers.get(which).give.run())
                .setOnDismissListener(dialog -> {
                    if (mQuestion == dialog) mQuestion = null;
                    gone.run();
                }).show();
            return true;
        }

        @Override public void close() {
            if (mQuestion != null) mQuestion.dismiss();
        }
    }

    void notice(@NonNull CharSequence text) {
        com.termux.app.notice.AppNotice.show(mActivity, text);
    }
}
