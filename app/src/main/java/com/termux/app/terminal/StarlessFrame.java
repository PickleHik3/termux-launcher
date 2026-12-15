package com.termux.app.terminal;

import android.graphics.BitmapShader;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.termux.shared.logger.Logger;

/**
 * A pane slab drawn plain (no refraction program) under the Starfield's one sky: its wallpaper
 * frame through {@link StarfieldSky#starlight}, so the wallpaper's blurred stars are taken off the
 * frame alone and the slab's rim, tint, veil and grain, drawn after, keep all of theirs. The
 * refraction program does the same in its own pass ({@code GlassRefraction.Program#setStarless}).
 * One program per slab, built on first use; a shader that fails to build is not tried again and
 * the slab draws its frame as it is.
 */
final class StarlessFrame {

    private static final String LOG_TAG = "StarlessFrame";

    static final String AGSL =
        "uniform shader frame;\n"
        + "uniform float uRing;\n"
        + "uniform float uSmooth;\n"
        // The frame's own box, in its px: every tap of the rule is held inside it.
        + "uniform float4 uBox;\n"
        + "float2 keepIn(float2 f) {\n"
        + "    return clamp(f, uBox.xy, uBox.zw);\n"
        + "}\n"
        + StarfieldSky.starlightAgsl("frame", "keepIn")
        + "half4 main(float2 p) {\n"
        + "    half4 c = frame.eval(p);\n"
        + "    c.rgb = max(c.rgb - starlight(p, c.rgb, uRing, uSmooth), half3(0.0));\n"
        + "    return c;\n"
        + "}\n";

    @Nullable private Object mShader;
    private boolean mFailed;
    @NonNull private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG);

    /**
     * The paint to draw {@code frame} with, aimed by {@code toSurface} as {@code base} draws it
     * (its filter and alpha), with the starlight taken off a ring {@code ringPx} and a step
     * {@code smoothPx} out in the frame's px, every tap held inside the frame's
     * {@code frameWidth} x {@code frameHeight}; null where it cannot be built. {@code frame}'s own
     * matrix is cleared while it is bound and set back to {@code toSurface} after, for anyone
     * else drawing it. Allocates nothing once built.
     */
    @Nullable
    Paint paint(@NonNull BitmapShader frame, float frameWidth, float frameHeight,
                @NonNull Matrix toSurface, float ringPx, float smoothPx, @NonNull Paint base) {
        if (mFailed || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null;
        try {
            Api33.bind(this, frame, frameWidth, frameHeight, toSurface, ringPx, smoothPx);
        } catch (RuntimeException e) {
            mFailed = true;
            Logger.logError(LOG_TAG, "starless frame shader failed, frame drawn as it is: " + e);
            return null;
        }
        mPaint.setColorFilter(base.getColorFilter());
        mPaint.setAlpha(base.getAlpha());
        return mPaint;
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private static final class Api33 {
        static void bind(@NonNull StarlessFrame owner, @NonNull BitmapShader frame,
                         float frameWidth, float frameHeight, @NonNull Matrix toSurface,
                         float ringPx, float smoothPx) {
            if (owner.mShader == null) owner.mShader = new RuntimeShader(AGSL);
            RuntimeShader shader = (RuntimeShader) owner.mShader;
            // The child is sampled in the frame's own px: the aim goes on the program instead.
            frame.setLocalMatrix(null);
            frame.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            shader.setInputShader("frame", frame);
            frame.setLocalMatrix(toSurface);
            shader.setFloatUniform("uRing", ringPx);
            shader.setFloatUniform("uSmooth", smoothPx);
            shader.setFloatUniform("uBox", 0f, 0f, frameWidth, frameHeight);
            shader.setLocalMatrix(toSurface);
            owner.mPaint.setShader(shader);
        }
    }
}
