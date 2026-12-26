package com.termux.app.page;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.google.android.material.color.MaterialColors;
import com.termux.R;

/** The accent each of the launcher's places wears: its help, its framing screen, its touchpad. */
public final class PageAccent {

    private PageAccent() {}

    /** The colour of {@code page}, from the theme's roles. */
    public static int of(@NonNull Context context, @NonNull PageKind page) {
        switch (page) {
            case HOME:
                return MaterialColors.getColor(context,
                    com.termux.shared.R.attr.termuxColorTertiary,
                    ContextCompat.getColor(context, R.color.termux_secondary));
            case DISPLAY:
                return MaterialColors.getColor(context,
                    com.termux.shared.R.attr.termuxColorSecondary,
                    ContextCompat.getColor(context, R.color.termux_secondary));
            default:
                return MaterialColors.getColor(context, com.termux.shared.R.attr.termuxColorPrimary,
                    ContextCompat.getColor(context, R.color.termux_primary));
        }
    }
}
