package com.termux.app;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat.Type;

import com.termux.R;
import com.termux.app.terminal.inappkeyboard.voice.VoiceCardEdit;
import com.termux.app.terminal.inappkeyboard.voice.VoiceDictation;
import com.termux.app.terminal.inappkeyboard.voice.VoiceInputSession;
import com.termux.app.terminal.inappkeyboard.voice.VoiceListeningIndicator;
import com.termux.app.terminal.inappkeyboard.voice.VoiceSessionCleanup;
import com.termux.shared.view.KeyboardUtils;

/** The activity's half of editing the dictation card's text: the microphone, the cleanup, the keyboards. */
final class VoiceCardEditHost implements VoiceCardEdit.Host {
    @NonNull private final TermuxActivity mActivity;

    VoiceCardEditHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Nullable
    @Override
    public VoiceCardEdit.Card card() {
        VoiceListeningIndicator indicator = mActivity.mVoiceIndicator;
        return indicator != null && indicator.isShowing() ? indicator : null;
    }

    @Override
    public void stopListening() {
        VoiceInputSession session = mActivity.mVoiceInput;
        if (session != null && !session.isStopRequested()) session.stop(VoiceInputSession.EndReason.USER);
    }

    @Override
    public void dropCleanup() {
        VoiceSessionCleanup cleanup = mActivity.mVoiceCleanup;
        mActivity.mVoiceCleanup = null;
        if (cleanup != null) cleanup.cancel();
        mActivity.refreshVoiceWarmUp();
        VoiceListeningIndicator indicator = mActivity.mVoiceIndicator;
        // The session had ended and only the cleanup was left: nothing else settles the text.
        if (mActivity.mVoiceInput == null && mActivity.mVoiceDictation.phase() == VoiceDictation.Phase.FINISHING
            && indicator != null && indicator.isShowing()) {
            indicator.showAsHeard(R.string.voice_input_ready);
            mActivity.settleVoiceDictation(mActivity.mVoiceDictation.raw().trim(), false);
        }
    }

    @Override
    public boolean ensureTypingKeyboard() {
        return mActivity.ensureInAppTypingKeyboard();
    }

    @Override
    public void showSystemKeyboard() {
        if (!mActivity.isImeVisible()) mActivity.mVoiceEditRaisedIme = true;
        // Focus stays on the terminal view, which owns the input connection; committed text
        // reaches the editor through the overlay channel.
        mActivity.onSystemImeRequested();
        KeyboardUtils.showSoftKeyboard(mActivity, mActivity.mTerminalView);
    }

    @Override
    public void releaseSystemKeyboard() {
        if (!mActivity.mVoiceEditRaisedIme) return;
        mActivity.mVoiceEditRaisedIme = false;
        if (mActivity.getWindow() == null) return;
        WindowCompat.getInsetsController(mActivity.getWindow(), mActivity.getWindow().getDecorView()).hide(Type.ime());
    }

    @Override
    public void claimTyping(@Nullable com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler
                                .KeyValueInterceptor interceptor) {
        if (mActivity.mInAppKeyboard == null) return;
        if (interceptor != null) {
            mActivity.mInAppKeyboard.setKeyValueInterceptor(interceptor);
        } else {
            mActivity.restoreInAppKeyboardTypingClaim();
        }
    }

    @Override
    public boolean isOnTypingKeyboard(float rawX, float rawY) {
        return mActivity.isPointOnInAppKeyboard(rawX, rawY)
            || TermuxActivity.viewContainsScreenPoint(mActivity.findViewById(R.id.inapp_keyboard_container), rawX, rawY);
    }
}
