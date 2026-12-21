package com.termux.app.chrome;

import android.graphics.Shader;

import androidx.annotation.NonNull;

/**
 * Where a glass program writes its uniforms and inputs: the compiled shader on a phone, a record
 * in a test. One overload per count of floats, as the shader takes them, so a write allocates
 * nothing.
 */
interface GlassUniforms {

    void set(@NonNull String name, float a);

    void set(@NonNull String name, float a, float b);

    void set(@NonNull String name, float a, float b, float c);

    void set(@NonNull String name, float a, float b, float c, float d);

    void input(@NonNull String name, @NonNull Shader shader);
}
