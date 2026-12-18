package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Depth effects' look: what stands behind the subject and where, Tilt, its strength and Lock
 * screen. It is the launcher's, not one photo's, so it carries from one Layered photo to the next
 * (spec {@code project-docs/active/depth-redesign-2026-12-19.md}); a photo keeps only its front
 * ({@code LayeredStore.Choices}). Stored by {@link DepthLookStore}. Immutable.
 */
public final class DepthLook {
    /**
     * Tilt's strength when nothing set it, 0..1 of the most it moves: the subject moves 0.4 of the
     * whole, which shows little of the filled background.
     */
    public static final float DEFAULT_STRENGTH = 0.4f;

    /** The look before the user set anything: the clock on, Tilt and Lock screen off. */
    public static final DepthLook FIRST = new DepthLook(WallpaperClock.FIRST, false, DEFAULT_STRENGTH, false);

    @NonNull public final WallpaperClock clock;
    /** Tilt: the layers move as the phone is tilted. */
    public final boolean tilt;
    /** How far Tilt moves the layers, 0..1 of its most. */
    public final float strength;
    /** The layered picture goes on the lock screen too. */
    public final boolean lock;

    public DepthLook(@NonNull WallpaperClock clock, boolean tilt, float strength, boolean lock) {
        this.clock = clock;
        this.tilt = tilt;
        this.strength = Float.isNaN(strength) || Float.isInfinite(strength) ? DEFAULT_STRENGTH
            : Math.max(0f, Math.min(1f, strength));
        this.lock = lock;
    }

    @NonNull public DepthLook withClock(@NonNull WallpaperClock value) {
        return new DepthLook(value, tilt, strength, lock);
    }

    @NonNull public DepthLook withTilt(boolean value) {
        return new DepthLook(clock, value, strength, lock);
    }

    @NonNull public DepthLook withStrength(float value) {
        return new DepthLook(clock, tilt, value, lock);
    }

    @NonNull public DepthLook withLock(boolean value) {
        return new DepthLook(clock, tilt, strength, value);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof DepthLook)) return false;
        DepthLook that = (DepthLook) o;
        return clock.equals(that.clock) && tilt == that.tilt && Float.compare(strength, that.strength) == 0
            && lock == that.lock;
    }

    @Override
    public int hashCode() {
        return ((clock.hashCode() * 31 + (tilt ? 1 : 0)) * 31 + Float.floatToIntBits(strength)) * 2 + (lock ? 1 : 0);
    }

    @NonNull
    String toJson() {
        try {
            return new JSONObject().put("clock", clock.toJson()).put("tilt", tilt)
                .put("strength", (double) strength).put("lock", lock).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The look {@code text} holds; null when it is not one. */
    @Nullable
    static DepthLook parse(@Nullable String text) {
        if (text == null || text.isEmpty()) return null;
        try {
            JSONObject json = new JSONObject(text);
            return new DepthLook(WallpaperClock.parse(json.optJSONObject("clock"), FIRST.clock),
                json.optBoolean("tilt", FIRST.tilt), (float) json.optDouble("strength", DEFAULT_STRENGTH),
                json.optBoolean("lock", FIRST.lock));
        } catch (JSONException e) {
            return null;
        }
    }

    /**
     * The look a Layered photo's choices kept before it moved to the launcher: the keys
     * {@code clock}, {@code tilt}, {@code parallax} and {@code lock}, read as that schema read them
     * (no clock is off, no lock key is on). Null when {@code choices} is null.
     */
    @Nullable
    static DepthLook ofOldChoices(@Nullable JSONObject choices) {
        if (choices == null) return null;
        return new DepthLook(WallpaperClock.parse(choices.optJSONObject("clock"), WallpaperClock.OFF),
            choices.optBoolean("tilt", false), (float) choices.optDouble("parallax", DEFAULT_STRENGTH),
            choices.optBoolean("lock", true));
    }
}
