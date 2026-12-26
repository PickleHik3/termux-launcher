package com.termux.app.launcher.icon;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The adaptive icons flattened to pixels through the phone's own mask ({@link DrawablePixels#shrink}).
 * Such an outline is the mask's, not the app's, so the App deck still draws the icon as a circle,
 * where one that comes as a picture keeps its shape ({@link AppDeckArtRenderer}). The bitmap is
 * what is remembered, for as long as it lives: every copy of the drawable shares it.
 */
final class MaskedArtwork {

    private static final Set<Bitmap> BITMAPS =
        Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private MaskedArtwork() {
    }

    /** {@code bitmap} as a drawable, known from here on as an icon cut by the phone's mask. */
    @NonNull
    static Drawable of(@NonNull Resources resources, @NonNull Bitmap bitmap) {
        BITMAPS.add(bitmap);
        return new BitmapDrawable(resources, bitmap);
    }

    static boolean is(@Nullable Drawable icon) {
        Bitmap bitmap = icon instanceof BitmapDrawable ? ((BitmapDrawable) icon).getBitmap() : null;
        return bitmap != null && BITMAPS.contains(bitmap);
    }
}
