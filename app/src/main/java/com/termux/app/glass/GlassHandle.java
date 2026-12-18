package com.termux.app.glass;

import androidx.annotation.NonNull;

/**
 * A surface's place in the Glass service, handed out by {@link GlassService#join} (ADR 0063): the
 * surface names its view and its wearer, and the service decides its element, its layer, its place
 * in the commit and the kind it is granted. The surface keeps the handle while it is attached and
 * lets it go with {@link #release}.
 */
public final class GlassHandle {

    @NonNull private final GlassService mService;
    @NonNull private final String mElement;
    private boolean mReleased;

    GlassHandle(@NonNull GlassService service, @NonNull String element) {
        mService = service;
        mElement = element;
    }

    /** The kind granted now; Wallpaper once released. */
    @NonNull
    public GlassKind kind() {
        GlassKind granted = mReleased ? null : mService.granted(mElement);
        return granted != null ? granted : GlassKind.WALLPAPER;
    }

    /** Leaves the service. Safe to call twice. */
    public void release() {
        if (mReleased) return;
        mReleased = true;
        mService.unregister(mElement);
    }

    /** The registry's key for this surface, for the service's own tests. */
    @NonNull
    String element() {
        return mElement;
    }
}
