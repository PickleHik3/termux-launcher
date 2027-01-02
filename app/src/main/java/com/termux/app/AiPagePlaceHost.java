package com.termux.app;

import androidx.annotation.NonNull;

import com.termux.R;

/** The wall, the setting and the asks behind {@link TermuxActivity#aiPagePlace()}. */
final class AiPagePlaceHost implements com.termux.app.wall.AiPagePlace.Host {
    @NonNull private final TermuxActivity mActivity;

    AiPagePlaceHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Override public boolean settingOn() {
        return mActivity.mPreferences != null && mActivity.mPreferences.isTrmxAiPageEnabled();
    }
    @Override public boolean opensFirst() {
        return com.termux.app.assistant.AssistantFirstStart.isFirst(mActivity);
    }
    @Override public void turnSettingOn() {
        if (mActivity.mPreferences != null) mActivity.mPreferences.setTrmxAiPageEnabled(true);
    }
    @Override public boolean laidOut() {
        return mActivity.mPaneWallController != null && mActivity.mPaneWallController.laysOutAssistant();
    }
    @Override public boolean inFront() { return mActivity.mInFront.assistant(); }
    @Override public boolean behind() {
        return mActivity.mInFront.behind() == com.termux.app.page.PageKind.ASSISTANT;
    }
    @Override public boolean besideWorkspace() {
        return mActivity.mTilingDesktop != null && mActivity.mTilingDesktop.assistantStandsBy() > 0;
    }
    @Override public boolean goToPage(boolean animate) {
        if (mActivity.mPaneWallController == null || mActivity.mTilingDesktop == null) return false;
        mActivity.mPaneWallController.refreshPages();
        if (mActivity.mTilingDesktop.goToAssistant()) return true;
        // From Home's own row, or a Workspace beside Home: the row comes forward and turns.
        mActivity.mTilingDesktop.home();
        return mActivity.mPaneWallController.goToAssistantPage(animate && mActivity.isVisible());
    }
    @Override public void offerToTurnOn(@NonNull Runnable turnOn) {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(mActivity)
            .setTitle(R.string.trmx_ai_page_offer_title)
            .setMessage(R.string.trmx_ai_page_offer_message)
            .setPositiveButton(R.string.trmx_ai_page_offer_turn_on, (dialog, which) -> turnOn.run())
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }
}
