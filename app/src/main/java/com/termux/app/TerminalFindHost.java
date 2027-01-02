package com.termux.app;

import android.graphics.drawable.Drawable;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.terminal.ClipboardHistory;
import com.termux.app.terminal.TermuxTerminalViewClient;

/** Activity half of the find strip: where it hangs, what it is drawn in, and its keyboard. */
final class TerminalFindHost
        implements com.termux.app.terminal.find.TerminalFindCoordinator.Host {
    @NonNull private final TermuxActivity mActivity;

    TerminalFindHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Nullable
    @Override
    public ViewGroup findBarHost() {
        return mActivity.findViewById(R.id.terminal_find_bar_host);
    }

    @Override
    public void placeBar(@NonNull ViewGroup strip, int heightPx) {
        com.termux.app.look.TrmxGlass.Worn worn =
            mActivity.trmxLooks().wear(com.termux.app.look.Wearer.SHEET);
        float radius = Math.min(heightPx / 2f, mActivity.new ControlBarHost().cornerRadiusPx());
        Drawable glass = mActivity.trmxGlass(com.termux.app.look.Wearer.SHEET, radius, strip);
        strip.setBackground(glass != null ? glass
            : mActivity.trmxTintSurface(worn, worn.elementFillPercent(), radius));
        stepDockAside(true);
        if (mActivity.mControlBarLayout != null && mActivity.mPreferences != null)
            mActivity.mControlBarLayout.setSearch(strip, heightPx, Math.round(mActivity.dpToPx(
                com.termux.app.controlbar.ControlBarPlacement.marginDp(mActivity.mPreferences))));
    }

    @Override
    public void giveBackDock() {
        stepDockAside(false);
        if (mActivity.mControlBarLayout != null) mActivity.mControlBarLayout.setSearch(null, 0, 0);
    }

    @Override
    public void releaseBar(@NonNull ViewGroup strip) {
        strip.setBackground(null);
        mActivity.trmxGlassWear().letGo(strip);
    }

    /** As the palette has it ({@code PalettePlaceHost#paletteShown}). */
    private void stepDockAside(boolean shown) {
        if (mActivity.mControlBar == null) return;
        boolean aside = mActivity.mControlBar.steppedAside();
        mActivity.mControlBar.setSearchShown(shown, aside ? mActivity::redressKeysBesideDock : null);
        if (!aside && mActivity.mControlBar.steppedAside()) mActivity.redressKeysBesideDock();
    }

    @NonNull
    @Override
    public int[] barColors() {
        return new int[] {
            mActivity.getTermuxThemeColor(com.termux.shared.R.attr.termuxColorOnSurface,
                R.color.termux_on_surface),
            mActivity.getTermuxThemeColor(com.termux.shared.R.attr.termuxColorOnSurfaceVariant,
                R.color.termux_on_surface_variant),
            mActivity.getTermuxThemeColor(com.termux.shared.R.attr.termuxColorPrimary,
                R.color.termux_primary),
        };
    }

    @Override
    public boolean ensureTypingKeyboard() {
        return mActivity.ensureInAppTypingKeyboard();
    }

    @Override
    public void installFindInterceptor(
            @Nullable com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler
                .KeyValueInterceptor interceptor) {
        if (mActivity.mInAppKeyboard == null) return;
        if (interceptor != null) {
            mActivity.mInAppKeyboard.setKeyValueInterceptor(interceptor);
        } else {
            mActivity.restoreInAppKeyboardTypingClaim();
        }
    }

    @Override
    public void showFallbackSearch() {
        TermuxTerminalViewClient client = mActivity.getTermuxTerminalViewClient();
        if (client != null) client.showScrollbackSearchFallback();
    }

    @Override
    public void copyToClipboard(@NonNull String text) {
        // A yank in find mode is a copy made inside the launcher: clipboard and history.
        ClipboardHistory.copy(mActivity, text);
    }

    @Override
    public void onYanked(@NonNull String text) {
        mActivity.showToast(mActivity.getString(R.string.terminal_find_yanked), true);
    }

    @Override
    public boolean isReducedMotionEnabled() {
        return mActivity.isReducedMotionEnabled();
    }
}
