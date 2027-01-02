package com.termux.app;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.place.PlaceLayout;

/** What the A-Z engine borrows from the window: the views in use and the place they stand in. */
final class AzEngineHost implements AzEngine.Host {
    @NonNull private final TermuxActivity mActivity;

    AzEngineHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @Override public boolean indexEnabled() {
        return mActivity.isAzIndexEnabled();
    }

    @Override public boolean catalogEnabled() {
        return mActivity.isLauncherCatalogEnabled();
    }

    @Nullable @Override public AzScrubRowView row() {
        return mActivity.mAzScrubRowView;
    }

    @NonNull @Override public PlaceLayout.Edge barEdge() {
        return mActivity.mAzScrubEdge;
    }

    @Nullable @Override public com.termux.app.launcher.AppShelf appShelf() {
        return mActivity.mAppShelf;
    }

    @Nullable @Override public LauncherAzGestureFxView underlay() {
        return mActivity.mLauncherAzGestureFxUnderlayView;
    }

    @Nullable @Override public LauncherAzGestureFxView overlay() {
        return mActivity.mLauncherAzGestureFxOverlayView;
    }

    @Nullable @Override public LauncherAzGestureFxView labelOverlay() {
        return mActivity.mLauncherAzGestureFxLabelOverlayView;
    }

    @Override public void lockScreenFromAzDoubleTap() {
        mActivity.lockScreenFromAzDoubleTap();
    }

    @Override public void scrubBegan() {
        if (mActivity.mFirstRunTips != null) mActivity.mFirstRunTips.refresh();
    }

    @Override public boolean launchesHeld() {
        return mActivity.mEditMode.isOpen();
    }

    @Nullable @Override public com.termux.app.launcher.az.AzPinnedRow pinnedRow() {
        // The letters ride the Pinned apps row only as the Dock's own row; a side column
        // stands alone.
        if (mActivity.mControlBar == null || !mActivity.azJoinedRowServes()) return null;
        return mActivity.mControlBar.azPinnedRow(mActivity::azDeckTile, entry -> {
            if (mActivity.mAppShelf != null && !mActivity.mEditMode.isOpen()) mActivity.mAppShelf.launchAzStripEntry(entry);
        });
    }
}
