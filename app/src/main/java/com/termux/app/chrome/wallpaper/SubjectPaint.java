package com.termux.app.chrome.wallpaper;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.ComposeShader;
import android.graphics.Matrix;
import android.graphics.PorterDuff;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.termux.app.wall.SubjectUnmix;

/**
 * The shader a Layered photo's subject is drawn with on the live screen: the frame through the
 * matte, with the old background taken out of its edge ({@link SubjectUnmix}) on Android 13 and
 * later, where an AGSL shader can do it per pixel. Below that, or when the shader cannot be made,
 * the frame through the matte as it is (DST_IN keeps the frame's colour at the matte's alpha).
 * One per view: the program is compiled once and given new pictures as they change.
 */
public final class SubjectPaint {
    /** Null until first asked for, and on an Android without AGSL or where it failed to compile. */
    @Nullable private Object mProgram;
    private boolean mProgramFailed;

    /**
     * The subject's shader: {@code frame} through {@code matte}, each placed by its matrix in the
     * coordinates the subject is drawn in, with {@code plate} (placed likewise, nothing past its
     * edge) taken out of the edge where it can be. Allocates the child shaders; called only when
     * the frame, the pictures or the rect change.
     */
    @NonNull
    public Shader shaderFor(@NonNull Bitmap frame, @NonNull Matrix frameMatrix, @NonNull Bitmap matte,
                            @NonNull Matrix matteMatrix, @Nullable Bitmap plate, @Nullable Matrix plateMatrix) {
        BitmapShader frameShader = new BitmapShader(frame, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        frameShader.setLocalMatrix(frameMatrix);
        BitmapShader matteShader = new BitmapShader(matte, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        matteShader.setLocalMatrix(matteMatrix);
        if (plate != null && plateMatrix != null && !plate.isRecycled()
            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Shader unmixed = unmixed(frameShader, matteShader, plate, plateMatrix);
            if (unmixed != null) return unmixed;
        }
        return new ComposeShader(frameShader, matteShader, PorterDuff.Mode.DST_IN);
    }

    /** True when the subject is drawn with its edge unmixed: the program is made, or can be. For tests and logs. */
    public boolean unmixes() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !mProgramFailed;
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    @Nullable
    private Shader unmixed(@NonNull Shader frame, @NonNull Shader matte, @NonNull Bitmap plate,
                           @NonNull Matrix plateMatrix) {
        if (mProgramFailed) return null;
        try {
            RuntimeShader program = (RuntimeShader) mProgram;
            if (program == null) {
                program = new RuntimeShader(SubjectUnmix.AGSL);
                mProgram = program;
            }
            BitmapShader plateShader = new BitmapShader(plate, Shader.TileMode.DECAL, Shader.TileMode.DECAL);
            plateShader.setLocalMatrix(plateMatrix);
            program.setInputShader("frame", frame);
            program.setInputShader("matte", matte);
            program.setInputShader("plate", plateShader);
            return program;
        } catch (RuntimeException failed) {
            // A driver that will not take the program draws the plain subject from now on.
            mProgramFailed = true;
            mProgram = null;
            return null;
        }
    }
}
