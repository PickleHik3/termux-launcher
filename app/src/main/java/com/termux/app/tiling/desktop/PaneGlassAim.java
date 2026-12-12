package com.termux.app.tiling.desktop;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.glass.GlassEntry;
import com.termux.app.glass.GlassKind;
import com.termux.app.glass.GlassService;
import com.termux.app.window.WindowLayer;

/**
 * Keeps the panes' glass aimed where the panes are (ADR 0029 section 10), the one owner of it,
 * as {@code SlabAim} is for a pane slab. A window's glass reads its place on screen only when the
 * pane is drawn, and Terl's pages and strips move panes by a transform alone (a slide in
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
    @Nullable private GlassService mGlass;
    @Nullable private String mElement;

    PaneGlassAim(@NonNull View view, @NonNull Panes panes) {
        mView = view;
        mPanes = panes;
    }

    /** Registers with the pane's glass service; nothing when the pane has none (a test, a preview). */
    void attach() {
        if (mGlass != null) return;
        GlassService glass = GlassService.of(mView);
        if (glass == null) return;
        String element = "terl-windows@" + Integer.toHexString(System.identityHashCode(mView));
        // Wallpaper, behind widgets and Floats: it never takes a Live slot, it only asks each frame.
        if (glass.register(new GlassEntry(element, mView, GlassKind.WALLPAPER,
            GlassEntry.PRIORITY_WIDGET, WindowLayer.PAGES, this), null) == null) return;
        mGlass = glass;
        mElement = element;
    }

    void detach() {
        GlassService glass = mGlass;
        String element = mElement;
        mGlass = null;
        mElement = null;
        if (glass != null && element != null) glass.unregister(element);
    }

    @Override
    public void onFrame() {
        mPanes.aimGlass();
    }
}
