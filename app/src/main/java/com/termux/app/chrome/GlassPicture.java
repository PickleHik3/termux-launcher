package com.termux.app.chrome;

import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;

/**
 * The picture a glass surface's backdrop shows: what the effect on that view bends and blurs.
 */
public interface GlassPicture {

    /** The drawable the backdrop view holds. The same instance for the picture's whole life. */
    @NonNull
    Drawable drawable();
}
