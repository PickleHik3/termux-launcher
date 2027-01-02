package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.DockLayoutKind;

/**
 * Tells when Home's A-Z strip changed place between two Dock layouts the store told, so Home's
 * arrangement is resolved again only then. It starts from the place the store holds when the
 * watch begins: the first move after a start is a change like any other.
 */
public final class AzPlaceWatch {

    @NonNull private String mSeen;

    public AzPlaceWatch(@NonNull DockLayouts now) {
        mSeen = AzEdgeMigration.placeOf(now.of(DockLayoutKind.HOME));
    }

    /** Whether {@code layouts} stand the strip somewhere other than the layouts told before. */
    public boolean moved(@NonNull DockLayouts layouts) {
        String place = AzEdgeMigration.placeOf(layouts.of(DockLayoutKind.HOME));
        if (place.equals(mSeen)) return false;
        mSeen = place;
        return true;
    }
}
