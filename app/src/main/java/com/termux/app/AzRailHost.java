package com.termux.app;

import android.graphics.drawable.Drawable;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/** The A–Z rail from the bar's search (#437): the search's catalogue, icons and open path. */
final class AzRailHost implements com.termux.app.azrail.AzRail.Host {
    @NonNull private final TermuxActivity mActivity;

    AzRailHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    @NonNull @Override public List<com.termux.app.launcher.model.LauncherAppEntry> catalogue() {
        return mActivity.desktopCatalogue();
    }
    @Override public void open(@NonNull com.termux.app.launcher.model.LauncherAppEntry entry) {
        // As a tap on its row in the bar's search: the palette, if open, goes first.
        com.termux.app.terminal.TerminalCommandPaletteController palette = mActivity.openPalette();
        if (palette != null) palette.collapse();
        mActivity.openOnDesktop(entry);
    }
    @Nullable @Override public Drawable icon(@NonNull com.termux.app.launcher.model.LauncherAppEntry entry) {
        return mActivity.desktopAppIcon(entry);
    }
    @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
        // A popup off the Dock: a raised sheet on the stored frame, as every popup's.
        return mActivity.trmxFramedSheetGlass(radiusPx, anchor);
    }
    @Override public float cornerRadiusPx() { return mActivity.new ControlBarHost().cornerRadiusPx(); }
    // The theme's ink, until the card stands somewhere: then the one that reads there.
    @Override public int ink() { return com.termux.app.surfaces.EditSurfaceLook.ink(mActivity); }
    @Override public int inkAt(@NonNull View card) { return mActivity.raisedInk(card); }
    @Override public int accent() { return mActivity.resolveAzGestureAccentColor(); }
    @Override public void closeSearch() {
        com.termux.app.terminal.TerminalCommandPaletteController palette = mActivity.openPalette();
        if (palette != null) palette.collapse();
    }
}
