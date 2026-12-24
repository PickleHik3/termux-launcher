package com.termux.app.surfaces;

import android.content.Context;

import androidx.annotation.AttrRes;
import androidx.annotation.NonNull;

import com.google.android.material.color.MaterialColors;

/** Small view helpers the editor bar and the cards share. */
final class EditorViews {

    private EditorViews() {}

    /** A colour role of {@code context}'s theme. */
    static int color(@NonNull Context context, @AttrRes int attr) {
        return MaterialColors.getColor(context, attr, 0);
    }

}
