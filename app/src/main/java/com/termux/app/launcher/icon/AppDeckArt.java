package com.termux.app.launcher.icon;

import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * One app's art on the App deck: its icon, a circle made of an adaptive icon's layers or an icon that
 * comes in a shape of its own (an icon pack's, a Linux app's), and its pre-rendered reflection, held together
 * so the cache charges, keeps and drops them as one.
 *
 * <p>{@link #icon} is exactly the circle's diameter square, with no shadow baked in: every circle
 * shares one ({@link AppDeckArtRenderer#renderShadow}), and an icon in its own shape has its own,
 * {@link #ownShadow}, drawn to the same place. {@link #reflection} is the
 * same width and half as tall, already mirrored, blurred and faded to transparent; draw it at
 * {@link AppDeckGeometry#REFLECTION_ALPHA} times whatever opacity the icon has.
 */
public final class AppDeckArt {
    @NonNull public final Bitmap icon;
    @NonNull public final Bitmap reflection;
    /** The shadow of an icon in its own shape: black where it is, at half size; null for a circle. */
    @Nullable public final Bitmap ownShadow;

    AppDeckArt(@NonNull Bitmap icon, @NonNull Bitmap reflection, @Nullable Bitmap ownShadow) {
        this.icon = icon;
        this.reflection = reflection;
        this.ownShadow = ownShadow;
    }

    /** Whether the icon is a circle. */
    public boolean isCircle() {
        return ownShadow == null;
    }

    /** Bytes the bitmaps actually hold. */
    public int bytes() {
        long bytes = (long) icon.getAllocationByteCount() + reflection.getAllocationByteCount()
            + (ownShadow == null ? 0 : ownShadow.getAllocationByteCount());
        return bytes > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) Math.max(1L, bytes);
    }
}
