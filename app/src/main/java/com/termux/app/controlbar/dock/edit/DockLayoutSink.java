package com.termux.app.controlbar.dock.edit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.controlbar.dock.DockLayouts;

/** Saves each editing step through {@link DockLayoutStore#update}. */
public final class DockLayoutSink implements DockEditSession.Sink {

    @NonNull private final DockLayoutStore mStore;
    @Nullable private String mRefusal;

    public DockLayoutSink(@NonNull DockLayoutStore store) {
        mStore = store;
    }

    @Override
    public boolean save(@NonNull DockLayouts layouts) {
        mRefusal = mStore.update(layouts);
        return mRefusal == null;
    }

    @NonNull
    @Override
    public DockLayouts live() {
        return mStore.current();
    }

    /** Why the last save was refused, or null when it was saved. */
    @Nullable
    public String lastRefusal() {
        return mRefusal;
    }
}
