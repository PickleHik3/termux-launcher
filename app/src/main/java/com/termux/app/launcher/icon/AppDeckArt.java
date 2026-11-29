package com.termux.app.launcher.icon;

import android.graphics.Bitmap;

import androidx.annotation.NonNull;

/**
 * One app's art on the App deck: the masked circle and its pre-rendered reflection, held together
 * so the cache charges, keeps and drops them as one.
 *
 * <p>{@link #icon} is exactly the circle's diameter square, with no shadow baked in (the shadow
 * is a shared bitmap, see {@link AppDeckArtRenderer#renderShadow}). {@link #reflection} is the
 * same width and half as tall, already mirrored, blurred and faded to transparent; draw it at
 * {@link AppDeckGeometry#REFLECTION_ALPHA} times whatever opacity the icon has.
 */
public final class AppDeckArt {
    @NonNull public final Bitmap icon;
    @NonNull public final Bitmap reflection;

    AppDeckArt(@NonNull Bitmap icon, @NonNull Bitmap reflection) {
        this.icon = icon;
        this.reflection = reflection;
    }

    /** Bytes the two bitmaps actually hold. */
    public int bytes() {
        long bytes = (long) icon.getAllocationByteCount() + reflection.getAllocationByteCount();
        return bytes > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) Math.max(1L, bytes);
    }
}
