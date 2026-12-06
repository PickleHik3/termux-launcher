package com.termux.app.chrome;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

/**
 * A solid under a sheet's glass, so what the card shows never depends on what lies beneath it:
 * where the wallpaper frame is transparent (a launcher-only PNG with alpha) or there is no frame,
 * the backing stands in. Under an opaque frame it is covered whole, so the glass reads as before.
 */
public final class OpaqueBacking {

    private OpaqueBacking() { }

    /** {@code glass} over a solid of {@code color}, forced opaque. */
    @NonNull
    public static Drawable under(@ColorInt int color, @NonNull Drawable glass) {
        return new LayerDrawable(new Drawable[] {new ColorDrawable(color | 0xFF000000), glass});
    }
}
