package com.termux.app.chrome;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The window's ground layer host ({@code window_layer_ground}): the wallpaper, the ground strip and
 * the chrome drawn behind the pages. Live blur counts its children as the root's own, in its place
 * ({@link LiveBackdrop.Flattened}), so it still knows the wallpaper as the ground and the strip as
 * the pages' ground; a frozen pages layer is then drawn over them, never under them. Lays out and
 * draws exactly as a {@link LiveBackdropFrameLayout}.
 */
public class GroundLayerLayout extends LiveBackdropFrameLayout implements LiveBackdrop.Flattened {

    public GroundLayerLayout(@NonNull Context context) {
        super(context);
    }

    public GroundLayerLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public GroundLayerLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }
}
