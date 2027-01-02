package com.termux.app;

import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import juloo.keyboard2.Keyboard2View;

/** What edit mode's key card needs: the keyboard as it shows, and the stored key edits. */
final class KeyThingsHost implements com.termux.app.controlbar.dock.editor.keys.KeyThings.Host {
    @NonNull private final TermuxActivity mActivity;

    KeyThingsHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Nullable @Override public Keyboard2View keyboard() {
        View view = mActivity.mAttachedInAppKeyboardView;
        return view instanceof Keyboard2View && view.isShown() ? (Keyboard2View) view : null;
    }

    @NonNull @Override public com.termux.app.terminal.inappkeyboard.KeyEdits storedEdits() {
        return com.termux.app.terminal.inappkeyboard.KeyEdits.parse(
            mActivity.mPreferences == null ? null : mActivity.mPreferences.getInAppKeyboardKeyEdits());
    }

    @Override public void storeEdits(@NonNull com.termux.app.terminal.inappkeyboard.KeyEdits edits) {
        if (mActivity.mPreferences == null) return;
        mActivity.mPreferences.setInAppKeyboardKeyEdits(edits.stored());
        if (mActivity.mInAppKeyboard != null) mActivity.mInAppKeyboard.onKeyEditsChanged();
    }
}
