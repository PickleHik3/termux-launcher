package com.termux.app;

import android.graphics.drawable.Drawable;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.notice.TerminalDress;
import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

/** What only the activity gives the sheets' controller (chrome.sheets.SheetsController). */
final class SheetsControllerHost
        implements com.termux.app.chrome.sheets.SheetsController.Host {
    @NonNull private final TermuxActivity mActivity;

    SheetsControllerHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    // -------------------------------------------------------------- window
    @Override public @NonNull android.app.Activity activity() { return mActivity; }
    @Override public boolean isActivityVisible() { return mActivity.mIsVisible; }
    @Override public boolean hasAppShelf() { return mActivity.mAppShelf != null; }
    @Override public boolean hasPreferences() { return mActivity.mPreferences != null; }
    // -------------------------------------------------------------- notices
    @Override public @NonNull TerminalDress.Source terminalDressSource() { return mActivity.terminalDressSource(); }
    @Override public boolean isWallpaperPickerOpen() { return mActivity.mPicker.isOpen(); }
    // -------------------------------------------------------------- folder rename
    @Override public @Nullable LauncherConfigRepository launcherConfigRepository() { return mActivity.mLauncherConfigRepository; }
    @Override public void restoreInAppKeyboardTypingClaim() { mActivity.restoreInAppKeyboardTypingClaim(); }
    // -------------------------------------------------------------- keyboards and focus
    @Override public @Nullable TermuxInAppKeyboard inAppKeyboard() { return mActivity.mInAppKeyboard; }
    @Override public boolean ensureInAppTypingKeyboard() { return mActivity.ensureInAppTypingKeyboard(); }
    @Override public boolean handKeysToActivePane() { return mActivity.handKeysToActivePane(); }
    @Override public @Nullable TerminalView terminalView() { return mActivity.mTerminalView; }
    @Override public void onSystemImeRequested() { mActivity.onSystemImeRequested(); }
    @Override public boolean isPointOnInAppKeyboard(float rawX, float rawY) { return mActivity.isPointOnInAppKeyboard(rawX, rawY); }
    @Override public boolean viewContainsScreenPoint(@Nullable View view, float x, float y) { return TermuxActivity.viewContainsScreenPoint(view, x, y); }
    // -------------------------------------------------------------- the display's keyboard frame
    @Override public boolean isDisplayTouchpadFrame() { return mActivity.mTouchpad.isDisplayTouchpadFrame(); }
    @Override public @NonNull com.termux.app.x11.DisplayFrameContentPolicy frameContent() { return mActivity.mFrameContent; }
    @Override public void applyDisplayFrameDecision(@NonNull com.termux.app.x11.DisplayFrameContentPolicy.Decision decision) { mActivity.mTouchpad.applyDisplayFrameDecision(decision); }
    // -------------------------------------------------------------- the sheets still built in the activity
    // -------------------------------------------------------------- the sheets' own Hosts (still the activity's)
    @Override public @NonNull com.termux.app.terminal.TerminalCommandPaletteController.Host newCommandPaletteHost() { return mActivity.new CommandPaletteActivityHost(); }
    @Override public @NonNull com.termux.app.terminal.CommandPaletteTrmxHost newPaletteTrmxHost() { return mActivity.new PalettePlaceHost(); }
    @Override public @NonNull com.termux.app.terminal.TerminalSheetController.Host newTerminalSheetHost() { return mActivity.new TerminalSheetHost(); }
    @Override public @NonNull com.termux.app.launcher.drawer.AppDrawerController.Host newAppDrawerHost() { return mActivity.new AppDrawerHost(); }
    // -------------------------------------------------------------- the stack and the typing slot
    @Override public void flushPendingAccessoryGeometry() { mActivity.flushPendingAccessoryGeometry(); }
    @Override public void applyInAppKeyboardTypingClaim(boolean palette, boolean sheet, boolean drawer) { mActivity.applyInAppKeyboardTypingClaim(palette, sheet, drawer); }
    // -------------------------------------------------------------- the actions sheet
    @Override public @Nullable TerminalSession currentSession() { return mActivity.typingShell(); }
    @Override public void onActionsSheetChanged() { mActivity.syncTrackpadSheet(); }
    @Override public boolean shouldUseWallpaperPassthroughMode() { return mActivity.shouldUseWallpaperPassthroughMode(); }
    @Override public boolean isTerminalStylingAvailable() { return mActivity.isTerminalStylingAvailable(); }
    @Override public void handleTerminalAction(@NonNull com.termux.app.launcher.home.TerminalActionsSheet.Action action) { mActivity.handleTerminalAction(TermuxActivity.terminalActionId(action)); }
    @Override public @Nullable TermuxAppSharedPreferences preferences() { return mActivity.mPreferences; }
    // -------------------------------------------------------------- glass and shape
    @Override public @NonNull com.termux.app.chrome.WallpaperFrostPainter chromeFrost() { return mActivity.mChrome.frost(); }
    @Override public @NonNull com.termux.app.chrome.GlassSurfaceFactory chromeGlass() { return mActivity.mChrome.glass(); }
    @Nullable @Override public Drawable trmxSheetSurface(float cornerRadiusPx) {
        if (mActivity.mPreferences == null) return null;
        com.termux.app.look.TrmxGlass.Worn worn = mActivity.trmxLooks().wear(com.termux.app.look.Wearer.SHEET);
        return mActivity.trmxTintSurface(worn, worn.opacityPercent, cornerRadiusPx);
    }
    @Override public float dpToPx(float dp) { return mActivity.dpToPx(dp); }
}
