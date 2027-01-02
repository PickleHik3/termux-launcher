package com.termux.app;

import android.graphics.drawable.Drawable;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

/** The hint strip's place, glass and chords: the sheets layer, resting on the bar and the keyboard. */
final class TrmxHintCardHost
        implements com.termux.app.terminal.keybind.TrmxHintCardView.Host {
    @NonNull private final TermuxActivity mActivity;

    TrmxHintCardHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Nullable @Override public ViewGroup sheetsHost() {
        return com.termux.app.window.WindowLayers.host(mActivity,
            com.termux.app.window.WindowLayer.SHEETS);
    }

    @Override public int floorPx(@NonNull ViewGroup host) {
        int[] at = new int[2];
        host.getLocationInWindow(at);
        int floor = host.getHeight() - host.getPaddingBottom();
        // Above the bar where it lies across the screen (it rides on the keyboard), else above
        // the keyboard: the card never covers what the second finger presses.
        View bar = mActivity.mControlBar == null ? null : mActivity.mControlBar.view();
        if (bar != null && bar.isShown() && !mActivity.mControlBar.form().isRail()) {
            int[] b = new int[2];
            bar.getLocationInWindow(b);
            floor = Math.min(floor, b[1] - at[1]);
        }
        View keys = mActivity.findViewById(R.id.inapp_keyboard_view_host);
        if (keys != null && keys.isShown() && keys.getHeight() > 0) {
            int[] k = new int[2];
            keys.getLocationInWindow(k);
            floor = Math.min(floor, k[1] - at[1]);
        }
        return floor;
    }

    @NonNull @Override public int[] sideClearPx(@NonNull ViewGroup host) {
        // The rail stands down a side: the card stands beside it (review of pong round 4).
        View bar = mActivity.mControlBar == null ? null : mActivity.mControlBar.view();
        if (bar == null || !bar.isShown() || !mActivity.mControlBar.form().isRail()) return new int[] {0, 0};
        int[] at = new int[2];
        int[] b = new int[2];
        host.getLocationInWindow(at);
        bar.getLocationInWindow(b);
        int left = b[0] - at[0];
        return com.termux.app.terminal.keybind.TrmxHintCardFit.sideClearPx(host.getWidth(), left,
            left + bar.getWidth());
    }

    @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
        // The hints stand over a terminal: a raised sheet on the stored frame.
        return mActivity.trmxFramedSheetGlass(radiusPx, anchor);
    }

    @Override public float cornerRadiusPx() {
        return mActivity.new ControlBarHost().cornerRadiusPx();
    }

    @Override public int ink() {
        // The theme's ink, until the card stands somewhere: then the one that reads there.
        return com.termux.app.surfaces.EditSurfaceLook.ink(mActivity);
    }

    @Override public int inkAt(@NonNull View card) {
        return mActivity.raisedInk(card);
    }

    @Override public int accent() {
        return mActivity.resolveAzGestureAccentColor();
    }

    @Nullable @Override public Boolean splitGoesBeside(boolean otherWay) {
        return mActivity.mTilingDesktop == null ? null : mActivity.mTilingDesktop.splitGoesBeside(otherWay);
    }

    @Override public boolean isReducedMotionEnabled() {
        return mActivity.isReducedMotionEnabled();
    }

    @Override public void fire(@NonNull String chord) {
        // As the key would: the Trmx key's chord, so the table (and its rebinds) decides.
        boolean shift = chord.startsWith("shift+");
        Integer keyCode = com.termux.app.leader.KeyTokens.keyCodeForToken(
            shift ? chord.substring("shift+".length()) : chord);
        if (keyCode == null || mActivity.mTermuxTerminalViewClient == null) return;
        mActivity.mTermuxTerminalViewClient.consumeTrmxKeyChord(new KeyEvent(0, 0, KeyEvent.ACTION_DOWN,
            keyCode, 0, shift ? KeyEvent.META_SHIFT_ON : 0));
    }
}
