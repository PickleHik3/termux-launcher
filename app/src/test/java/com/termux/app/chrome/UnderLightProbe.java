package com.termux.app.chrome;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.LayerDrawable;

import androidx.annotation.Nullable;

/** Tests' read of the light beneath a glass: the strength its stored frame carries, 0 for none. */
public final class UnderLightProbe {

    private UnderLightProbe() {}

    public static float strength(@Nullable Drawable glass) {
        if (glass instanceof SharedFrameDrawable) return ((SharedFrameDrawable) glass).underLightStrength();
        if (glass instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) glass;
            float most = 0f;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) most = Math.max(most, strength(layers.getDrawable(i)));
            return most;
        }
        if (glass instanceof DrawableWrapper) return strength(((DrawableWrapper) glass).getDrawable());
        return 0f;
    }
}
