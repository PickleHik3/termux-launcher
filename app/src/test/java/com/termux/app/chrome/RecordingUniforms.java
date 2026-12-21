package com.termux.app.chrome;

import android.graphics.Shader;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * What a glass program writes ({@link GlassRefraction.Program#recording}): the last value of every
 * uniform, and which inputs are bound.
 */
final class RecordingUniforms implements GlassUniforms {
    private final Map<String, float[]> mValues = new TreeMap<>();
    private final Map<String, Integer> mInputs = new TreeMap<>();

    @Override public void set(@NonNull String name, float a) {
        mValues.put(name, new float[] {a});
    }

    @Override public void set(@NonNull String name, float a, float b) {
        mValues.put(name, new float[] {a, b});
    }

    @Override public void set(@NonNull String name, float a, float b, float c) {
        mValues.put(name, new float[] {a, b, c});
    }

    @Override public void set(@NonNull String name, float a, float b, float c, float d) {
        mValues.put(name, new float[] {a, b, c, d});
    }

    @Override public void input(@NonNull String name, @NonNull Shader shader) {
        mInputs.merge(name, 1, Integer::sum);
    }

    /** The last value written to {@code name}; null when it was never written. */
    @Nullable
    float[] get(@NonNull String name) {
        return mValues.get(name);
    }

    /** Whether {@code name} was bound as an input shader. */
    boolean bound(@NonNull String name) {
        return mInputs.containsKey(name);
    }

    /** Every name written, uniforms and inputs. */
    @NonNull
    java.util.Set<String> names() {
        java.util.Set<String> names = new java.util.TreeSet<>(mValues.keySet());
        names.addAll(mInputs.keySet());
        return names;
    }

    @NonNull
    @Override public String toString() {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, float[]> value : mValues.entrySet()) {
            out.append(value.getKey()).append(" =");
            for (float f : value.getValue()) {
                out.append(' ').append(String.format(Locale.ROOT, "%.6g", f));
            }
            out.append('\n');
        }
        for (Map.Entry<String, Integer> input : mInputs.entrySet()) {
            out.append("input ").append(input.getKey()).append(" bound ")
                .append(input.getValue()).append('\n');
        }
        return out.toString();
    }
}
