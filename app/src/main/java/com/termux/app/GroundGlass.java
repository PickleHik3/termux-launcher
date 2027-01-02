package com.termux.app;

import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** The panes' own glass, for the screen round a bare window. */
final class GroundGlass implements com.termux.app.chrome.ScreenGround.Glass {
    @NonNull private final TermuxActivity mActivity;

    GroundGlass(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Override public boolean sampleable() { return mActivity.wallpaperSampleable(); }

    @Nullable @Override public com.termux.app.chrome.GlassStack.Spec spec(@NonNull com.termux.app.chrome.BareGround ground) {
        return mActivity.mPreferences == null || mActivity.mChrome == null ? null
            : mActivity.paneGlassSpec(0f, ground.blurDp, ground.glassTintPercent, false);
    }

    @Nullable @Override public Bitmap frame(int blurDp) { return mActivity.paneGlassFrame(blurDp); }

    @NonNull @Override public Drawable build(@NonNull com.termux.app.chrome.BareGround ground, @NonNull View anchor,
                                             @Nullable Bitmap frame) {
        return mActivity.storedPaneGlass(0f, anchor, ground.blurDp, ground.glassTintPercent, frame, false);
    }
}
