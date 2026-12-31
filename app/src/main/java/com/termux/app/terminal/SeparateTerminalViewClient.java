package com.termux.app.terminal;

import android.net.Uri;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;

import androidx.annotation.NonNull;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.terminal.extrakeys.ExtraKeyModifiers;
import com.termux.app.terminal.inappkeyboard.EditKeyPolicy;
import com.termux.app.terminal.inappkeyboard.FieldKeys;
import com.termux.shared.interact.ShareUtils;
import com.termux.shared.termux.extrakeys.SpecialButton;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.shared.termux.terminal.TermuxTerminalViewClientBase;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalLinks;
import com.termux.view.TerminalView;

import java.util.Locale;

/** Touch and keys in the terminal of a {@link SeparateTerminalActivity}: Android's keyboard, and no launcher chords. */
final class SeparateTerminalViewClient extends TermuxTerminalViewClientBase {

    @NonNull private final SeparateTerminalActivity mActivity;
    @NonNull private final SeparateTerminalScreen mScreen;
    @NonNull private final ExtraKeyModifiers mModifiers;

    SeparateTerminalViewClient(@NonNull SeparateTerminalActivity activity, @NonNull SeparateTerminalScreen screen,
                               @NonNull ExtraKeyModifiers modifiers) {
        mActivity = activity;
        mScreen = screen;
        mModifiers = modifiers;
    }

    @NonNull
    private static TermuxAppSharedProperties properties() {
        return TermuxAppSharedProperties.getProperties();
    }

    // --- Touch ---

    /** Pinching sizes this terminal's text, and no other's. */
    @Override public float onScale(float scale) {
        if (scale >= 0.9f && scale <= 1.1f) return scale;
        mActivity.changeTextSize(scale > 1f);
        return 1f;
    }

    /** Over a program that takes the taps itself, the keyboard comes with its own key. */
    @Override public void onSingleTapUp(MotionEvent e) {
        TerminalSession shell = mScreen.shellInFront();
        if (shell == null || shell.getEmulator() == null) return;
        if (!shell.getEmulator().isMouseTrackingActive() && !e.isFromSource(InputDevice.SOURCE_MOUSE))
            mActivity.showKeyboard();
    }

    @Override public void onLinkTap(TerminalLinks.Link link, MotionEvent e) {
        String scheme = Uri.parse(link.uri).getScheme();
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(mActivity).setMessage(link.uri)
            .setNegativeButton(R.string.action_hyperlink_copy, (d, which) -> {
                ShareUtils.copyTextToClipboard(mActivity, link.uri);
                ClipboardHistory.get(mActivity).record(link.uri);
            });
        if (scheme != null && TermuxTerminalViewClient.OPENABLE_HYPERLINK_SCHEMES.contains(scheme.toLowerCase(Locale.ROOT)))
            dialog.setPositiveButton(R.string.action_hyperlink_open, (d, which) -> ShareUtils.openUrl(mActivity, link.uri));
        dialog.show();
    }

    @Override public void onShowNotice(CharSequence text) {
        mScreen.notice(text);
    }

    @Override public void onPasteRequest(TerminalView view) {
        mScreen.paste();
    }

    @Override public boolean onCommitContent(TerminalView view, Uri uri, String mime, Runnable release) {
        if (view.mEmulator == null) return false;
        mScreen.pasteContent(uri, mime, release);
        return true;
    }

    // --- Keys ---

    @Override public boolean onKeyDown(int keyCode, KeyEvent e, TerminalSession session) {
        if (keyCode == KeyEvent.KEYCODE_ENTER && !session.isRunning()) {
            mScreen.closeEnded();
            return true;
        }
        if (e == null || e.getDeviceId() == KeyCharacterMap.VIRTUAL_KEYBOARD) return false;
        FieldKeys.Edit edit = EditKeyPolicy.terminalHardwareEdit(keyCode, e.isCtrlPressed(), e.isShiftPressed(), e.isAltPressed());
        if (edit == FieldKeys.Edit.PASTE) mScreen.paste();
        else if (edit != FieldKeys.Edit.NONE) mScreen.copySelected();
        return edit != FieldKeys.Edit.NONE;
    }

    @Override public boolean onCodePoint(int codePoint, boolean ctrlDown, TerminalSession session) {
        if (session.isRunning() || codePoint != '\r' && codePoint != '\n') return false;
        mScreen.closeEnded();
        return true;
    }

    @Override public boolean readControlKey() {
        return mModifiers.read(SpecialButton.CTRL, true);
    }

    @Override public boolean readAltKey() {
        return mModifiers.read(SpecialButton.ALT, true);
    }

    @Override public boolean shouldBackButtonBeMappedToEscape() {
        return properties().isBackKeyTheEscapeKey();
    }

    @Override public boolean shouldEnforceCharBasedInput() {
        return properties().isEnforcingCharBasedInput();
    }

    @Override public boolean shouldUseCtrlSpaceWorkaround() {
        return properties().isUsingCtrlSpaceWorkaround();
    }

    @Override public void onEmulatorSet() {
        mScreen.blink();
    }
}
