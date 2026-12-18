package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * The wallpaper clock as the user set it: on or off, its face, size and place, colour and date
 * line. Part of {@link DepthLook}, so it belongs to the launcher and carries from one Layered photo
 * to the next. Size and place are shares of the home view ({@code WallpaperClockPolicy} owns their
 * meaning and range); the face is a Clock face key; colour 0 means "from the photo", measured
 * afresh wherever the clock is loaded ({@link WallpaperClockScene#load}). Immutable.
 */
public final class WallpaperClock {
    /** The face a clock starts on: Minimal, the thin large digits. */
    public static final String DEFAULT_FACE = "minimal";
    public static final float DEFAULT_SIZE = 0.72f;
    public static final float DEFAULT_HEIGHT = 0.2f;
    /** Where a clock stands across the home view when nothing moved it: the middle. */
    public static final float DEFAULT_ACROSS = 0.5f;

    /** No clock. */
    public static final WallpaperClock OFF = new WallpaperClock(false, DEFAULT_FACE, DEFAULT_SIZE, DEFAULT_HEIGHT,
        DEFAULT_ACROSS, 0, false);
    /** The clock before the user set anything: on, coloured from the photo, no date. */
    public static final WallpaperClock FIRST = OFF.withOn(true);

    public final boolean on;
    @NonNull public final String face;
    /** The clock's width as a share of the home view's, 0..1. */
    public final float size;
    /** Where the clock's centre stands, as a share of the home view's height from its top, 0..1. */
    public final float height;
    /** Where the clock's centre stands, as a share of the home view's width from its left, 0..1. */
    public final float across;
    /** The colour the user picked (opaque ARGB), or 0 for the colour measured from the photo. */
    public final int colour;
    /** A date line under the time. */
    public final boolean date;

    public WallpaperClock(boolean on, @NonNull String face, float size, float height, float across, int colour,
                          boolean date) {
        this.on = on;
        this.face = face.isEmpty() ? DEFAULT_FACE : face;
        this.size = unit(size, DEFAULT_SIZE);
        this.height = unit(height, DEFAULT_HEIGHT);
        this.across = unit(across, DEFAULT_ACROSS);
        this.colour = colour == 0 ? 0 : colour | 0xFF000000;
        this.date = date;
    }

    /** True when the colour is measured from the photo. */
    public boolean fromPhoto() {
        return colour == 0;
    }

    @NonNull public WallpaperClock withOn(boolean value) {
        return new WallpaperClock(value, face, size, height, across, colour, date);
    }

    @NonNull public WallpaperClock withFace(@NonNull String value) {
        return new WallpaperClock(on, value, size, height, across, colour, date);
    }

    /** This clock at size {@code value} (0..1). */
    @NonNull public WallpaperClock withSize(float value) {
        return new WallpaperClock(on, face, value, height, across, colour, date);
    }

    /** This clock with its centre at ({@code acrossValue}, {@code heightValue}) of the home view. */
    @NonNull public WallpaperClock withPlace(float acrossValue, float heightValue) {
        return new WallpaperClock(on, face, size, heightValue, acrossValue, colour, date);
    }

    /** This clock at size {@code sizeValue} with its centre at ({@code acrossValue}, {@code heightValue}). */
    @NonNull public WallpaperClock withBox(float sizeValue, float acrossValue, float heightValue) {
        return new WallpaperClock(on, face, sizeValue, heightValue, acrossValue, colour, date);
    }

    /** This clock in colour {@code value} (0: from the photo). */
    @NonNull public WallpaperClock withColour(int value) {
        return new WallpaperClock(on, face, size, height, across, value, date);
    }

    @NonNull public WallpaperClock withDate(boolean value) {
        return new WallpaperClock(on, face, size, height, across, colour, value);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof WallpaperClock)) return false;
        WallpaperClock that = (WallpaperClock) o;
        return on == that.on && face.equals(that.face) && size == that.size && height == that.height
            && across == that.across && colour == that.colour && date == that.date;
    }

    @Override
    public int hashCode() {
        return java.util.Arrays.hashCode(new Object[] {on, face, size, height, across, colour, date});
    }

    @NonNull
    JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject().put("on", on).put("face", face).put("size", (double) size)
            .put("height", (double) height).put("across", (double) across).put("date", date);
        if (colour != 0) json.put("colour", colour);
        return json;
    }

    /**
     * The clock {@code json} holds, in the keys a Layered photo's choices once kept it under too;
     * {@code missing} for none.
     */
    @NonNull
    static WallpaperClock parse(@Nullable JSONObject json, @NonNull WallpaperClock missing) {
        if (json == null) return missing;
        return new WallpaperClock(json.optBoolean("on", false), json.optString("face", DEFAULT_FACE),
            (float) json.optDouble("size", DEFAULT_SIZE), (float) json.optDouble("height", DEFAULT_HEIGHT),
            (float) json.optDouble("across", DEFAULT_ACROSS), json.optInt("colour", 0),
            json.optBoolean("date", false));
    }

    private static float unit(float value, float fallback) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return fallback;
        return Math.max(0f, Math.min(1f, value));
    }
}
