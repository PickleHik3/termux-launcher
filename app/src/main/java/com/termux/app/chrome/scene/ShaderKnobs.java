package com.termux.app.chrome.scene;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/**
 * The knobs a shader wallpaper is tuned with (ADR 0066, spec §4): Speed (its clock's pace),
 * Intensity ({@code tlIntensity}), Colours (the Look's three, or three picked) and the values of
 * its own knobs ({@link ShaderParams}). Immutable; every value is held to its range, so a value read
 * from a file is safe to draw with. Kept in the shader's {@code meta.json}, written only where it
 * differs from the default, so a shader saved before knobs reads as the defaults.
 */
public final class ShaderKnobs {

    public static final float SPEED_MIN = 0.25f;
    public static final float SPEED_MAX = 2f;
    public static final float SPEED_DEFAULT = 1f;
    public static final float INTENSITY_DEFAULT = 0.5f;

    @NonNull public static final ShaderKnobs DEFAULT =
        new ShaderKnobs(SPEED_DEFAULT, INTENSITY_DEFAULT, null, Collections.emptyMap());

    public final float speed;
    public final float intensity;
    /** Accent, surface and on-surface as RGB, or null to follow the Look. */
    @Nullable private final int[] mColors;
    /** Own knob name to value, in name order. */
    @NonNull public final Map<String, Float> params;

    private ShaderKnobs(float speed, float intensity, @Nullable int[] colors,
                        @NonNull Map<String, Float> params) {
        this.speed = clamp(speed, SPEED_MIN, SPEED_MAX, SPEED_DEFAULT);
        this.intensity = clamp(intensity, 0f, 1f, INTENSITY_DEFAULT);
        int[] c = null;
        if (colors != null && colors.length == 3) {
            c = new int[3];
            for (int i = 0; i < 3; i++) c[i] = colors[i] & 0xffffff;
        }
        mColors = c;
        TreeMap<String, Float> p = new TreeMap<>();
        for (Map.Entry<String, Float> e : params.entrySet()) {
            Float v = e.getValue();
            if (e.getKey() != null && v != null && !v.isNaN() && !v.isInfinite()) p.put(e.getKey(), v);
        }
        this.params = Collections.unmodifiableMap(p);
    }

    private static float clamp(float v, float min, float max, float fallback) {
        if (Float.isNaN(v)) return fallback;
        return Math.max(min, Math.min(max, v));
    }

    /** Whether the three colours are the Look's. */
    public boolean followsLook() {
        return mColors == null;
    }

    /** Picked colour {@code index} (0 accent, 1 surface, 2 on-surface) as RGB; only when not {@link #followsLook}. */
    public int color(int index) {
        if (mColors == null) throw new IllegalStateException("follows the Look");
        return mColors[index];
    }

    /** Own knob {@code name}'s value, or {@code fallback} (its declared default) when unset. */
    public float param(@NonNull String name, float fallback) {
        Float v = params.get(name);
        return v == null ? fallback : v;
    }

    @NonNull
    public ShaderKnobs withSpeed(float v) {
        return new ShaderKnobs(v, intensity, mColors, params);
    }

    @NonNull
    public ShaderKnobs withIntensity(float v) {
        return new ShaderKnobs(speed, v, mColors, params);
    }

    /** {@code colors} three RGB values, or null to follow the Look. */
    @NonNull
    public ShaderKnobs withColors(@Nullable int[] colors) {
        return new ShaderKnobs(speed, intensity, colors, params);
    }

    @NonNull
    public ShaderKnobs withParam(@NonNull String name, float value) {
        TreeMap<String, Float> p = new TreeMap<>(params);
        p.put(name, value);
        return new ShaderKnobs(speed, intensity, mColors, p);
    }

    /** Reads the knob fields of a {@code meta.json} object; absent or unreadable ones are the defaults. */
    @NonNull
    public static ShaderKnobs read(@NonNull JSONObject o) {
        float speed = (float) o.optDouble("speed", SPEED_DEFAULT);
        float intensity = (float) o.optDouble("intensity", INTENSITY_DEFAULT);
        int[] colors = null;
        JSONArray a = o.optJSONArray("colors");
        if (a != null && a.length() == 3) {
            colors = new int[3];
            for (int i = 0; i < 3 && colors != null; i++) {
                Integer rgb = parseHex(a.optString(i, ""));
                if (rgb == null) colors = null;
                else colors[i] = rgb;
            }
        }
        TreeMap<String, Float> params = new TreeMap<>();
        JSONObject p = o.optJSONObject("params");
        if (p != null) {
            for (java.util.Iterator<String> it = p.keys(); it.hasNext(); ) {
                String k = it.next();
                double v = p.optDouble(k, Double.NaN);
                if (!Double.isNaN(v)) params.put(k, (float) v);
            }
        }
        return new ShaderKnobs(speed, intensity, colors, params);
    }

    /** Writes the fields that differ from the defaults into {@code o}. */
    public void write(@NonNull JSONObject o) throws JSONException {
        if (speed != SPEED_DEFAULT) o.put("speed", json(speed));
        if (intensity != INTENSITY_DEFAULT) o.put("intensity", json(intensity));
        if (mColors != null) {
            JSONArray a = new JSONArray();
            for (int c : mColors) a.put(hex(c));
            o.put("colors", a);
        }
        if (!params.isEmpty()) {
            JSONObject p = new JSONObject();
            for (Map.Entry<String, Float> e : params.entrySet()) p.put(e.getKey(), json(e.getValue()));
            o.put("params", p);
        }
    }

    /** A float as JSON writes it short: 1.6, not 1.600000023841858. */
    private static double json(float v) {
        return Double.parseDouble(Float.toString(v));
    }

    /** {@code #rrggbb}. */
    @NonNull
    public static String hex(int rgb) {
        return String.format(java.util.Locale.ROOT, "#%06x", rgb & 0xffffff);
    }

    /** {@code #rrggbb} or {@code rrggbb} to RGB; null when it is not one. */
    @Nullable
    public static Integer parseHex(@Nullable String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.startsWith("#")) t = t.substring(1);
        if (t.length() != 6) return null;
        try {
            return Integer.parseInt(t, 16);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof ShaderKnobs)) return false;
        ShaderKnobs k = (ShaderKnobs) other;
        return speed == k.speed && intensity == k.intensity && Arrays.equals(mColors, k.mColors)
            && params.equals(k.params);
    }

    @Override
    public int hashCode() {
        return ((Float.hashCode(speed) * 31 + Float.hashCode(intensity)) * 31 + Arrays.hashCode(mColors)) * 31
            + params.hashCode();
    }
}
