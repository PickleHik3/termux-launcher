package com.termux.app.surfaces;

import android.content.Context;

import androidx.annotation.AttrRes;
import androidx.annotation.NonNull;

/**
 * The fill of edit mode's card and strip, which follows light, dark, black, Material You and the
 * launcher's scheme.
 */
public final class EditorSheetFill {

    private EditorSheetFill() { }

    /** Whether the theme's surface is dark. */
    public static boolean dark(@NonNull Context context) {
        return !com.google.android.material.color.MaterialColors.isColorLight(
            EditorViews.color(context, com.google.android.material.R.attr.colorSurface));
    }

    /** The sheet's fill role for that theme: low in light themes, lowest in dark ones. */
    @AttrRes
    public static int fill(boolean dark) {
        return dark ? com.google.android.material.R.attr.colorSurfaceContainerLowest
            : com.google.android.material.R.attr.colorSurfaceContainerLow;
    }
}
