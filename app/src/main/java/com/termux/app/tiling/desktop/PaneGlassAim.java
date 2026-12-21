package com.termux.app.tiling.desktop;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.glass.GlassEntry;
import com.termux.app.glass.GlassHandle;
import com.termux.app.glass.GlassService;
import com.termux.app.look.Wearer;

/**
 * Keeps the panes' glass aimed where the panes are (ADR 0029 section 10), the one owner of it,
 * as {@code SlabAim} is for a pane slab. A window's glass reads its place on screen only when the
 * pane is drawn, and Trmx's pages and strips move panes by a transform alone (a slide in
 * navigation mode, its settle, a focus that scrolls the strip, the move through places), which
 * draws nothing. Registered with the pane's glass service while the desktop is attached, the
 * glass commit (the frame table's last step, on every frame that draws) asks the desktop to draw
 * again each pane that moved since it was drawn ({@link TilingDesktopView#aimGlass}). At rest
 * nothing draws, so nothing runs; nothing is pushed from where a transform is written.
 */
final class PaneGlassAim implements GlassEntry.Frame {

    /** What the commit asks: draw again what moved; how many panes were drawn. */
    interface Panes {
        int aimGlass();
    }

    @NonNull private final View mView;
    @NonNull private final Panes mPanes;
    @Nullable private GlassHandle mHandle;

    PaneGlassAim(@NonNull View view, @NonNull Panes panes) {
        mView = view;
        mPanes = panes;
    }

    /**
     * Joins the pane's glass service as the windows' frame follower; nothing when the pane has
     * none (a test, a preview).
     */
    void attach() {
        if (mHandle != null) return;
        GlassService glass = GlassService.of(mView);
        if (glass == null) return;
        mHandle = glass.join(mView, Wearer.TILED_WINDOW.seat(), this);
    }

    void detach() {
        GlassHandle handle = mHandle;
        mHandle = null;
        if (handle != null) handle.release();
    }

    @Override
    public void onFrame() {
        mPanes.aimGlass();
    }
}
