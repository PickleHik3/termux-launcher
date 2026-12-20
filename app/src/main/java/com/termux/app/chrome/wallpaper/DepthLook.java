package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Depth effects' look: the widget behind the subject and where it stands, Tilt, its strength and
 * Lock screen. It is the launcher's, not one photo's, so it carries from one Layered photo to the
 * next (spec {@code project-docs/active/depth-redesign-2026-12-19.md}); a photo keeps only its front
 * ({@code LayeredStore.Choices}). Stored by {@link DepthLookStore}. Immutable.
 */
public final class DepthLook {
    /**
     * Tilt's strength when nothing set it, 0..1 of the most it moves: the subject moves 0.4 of the
     * whole, which shows little of the filled background.
     */
    public static final float DEFAULT_STRENGTH = 0.4f;

    /** The kind of the launcher's Clock widget ({@code BuiltinWidgetKind#CLOCK}). */
    public static final String CLOCK_KIND = "clock";

    /** The Clock widget a first look stands behind the subject: Minimal, no date, where the old clock stood. */
    public static final BehindWidget FIRST_CLOCK = retiredClock(true, "minimal", 0.72f, 0.5f, 0.2f, false);

    /** The look before the user set anything: the Clock behind the subject, Tilt and Lock screen off. */
    public static final DepthLook FIRST = new DepthLook(FIRST_CLOCK, false, DEFAULT_STRENGTH, false);

    /** What stands behind the subject, or null for nothing (ADR 0064). */
    @Nullable public final BehindWidget behind;
    /** Tilt: the layers move as the phone is tilted. */
    public final boolean tilt;
    /** How far Tilt moves the layers, 0..1 of its most. */
    public final float strength;
    /** The layered picture goes on the lock screen too. */
    public final boolean lock;

    public DepthLook(@Nullable BehindWidget behind, boolean tilt, float strength, boolean lock) {
        this.behind = behind;
        this.tilt = tilt;
        this.strength = Float.isNaN(strength) || Float.isInfinite(strength) ? DEFAULT_STRENGTH
            : Math.max(0f, Math.min(1f, strength));
        this.lock = lock;
    }

    @NonNull public DepthLook withBehind(@Nullable BehindWidget value) {
        return new DepthLook(value, tilt, strength, lock);
    }

    @NonNull public DepthLook withTilt(boolean value) {
        return new DepthLook(behind, value, strength, lock);
    }

    @NonNull public DepthLook withStrength(float value) {
        return new DepthLook(behind, tilt, value, lock);
    }

    @NonNull public DepthLook withLock(boolean value) {
        return new DepthLook(behind, tilt, strength, value);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof DepthLook)) return false;
        DepthLook that = (DepthLook) o;
        return java.util.Objects.equals(behind, that.behind) && tilt == that.tilt
            && Float.compare(strength, that.strength) == 0 && lock == that.lock;
    }

    @Override
    public int hashCode() {
        return ((java.util.Objects.hashCode(behind) * 31 + (tilt ? 1 : 0)) * 31
            + Float.floatToIntBits(strength)) * 2 + (lock ? 1 : 0);
    }

    @NonNull
    String toJson() {
        try {
            JSONObject json = new JSONObject().put("tilt", tilt).put("strength", (double) strength)
                .put("lock", lock);
            // "behind" is always written, so a look stored with nothing there never reads as an old one.
            json.put("behind", behind == null ? JSONObject.NULL : behind.toJson());
            return json.toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The look {@code text} holds; null when it is not one. A look stored with the old clock gets the Clock widget. */
    @Nullable
    static DepthLook parse(@Nullable String text) {
        if (text == null || text.isEmpty()) return null;
        try {
            JSONObject json = new JSONObject(text);
            BehindWidget behind = json.has("behind") ? BehindWidget.parse(json.optJSONObject("behind"))
                : clockOf(json.optJSONObject("clock"), true);
            return new DepthLook(behind, json.optBoolean("tilt", FIRST.tilt),
                (float) json.optDouble("strength", DEFAULT_STRENGTH), json.optBoolean("lock", FIRST.lock));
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
        return new DepthLook(clockOf(choices.optJSONObject("clock"), false), choices.optBoolean("tilt", false),
            (float) choices.optDouble("parallax", DEFAULT_STRENGTH), choices.optBoolean("lock", true));
    }

    // ---- The retired wallpaper clock (ADR 0064) -------------------------------------------------

    /** The retired clock's narrowest and widest, as shares of the home view's width, by its size 0..1. */
    private static final float OLD_SIZE_MIN = 0.35f;
    private static final float OLD_SIZE_MAX = 0.95f;
    /** Its box's shape, and how much taller its date line made it. */
    private static final float OLD_SHAPE = 0.42f;
    private static final float OLD_DATE_GROWTH = 1.22f;

    /**
     * The Clock widget a stored wallpaper clock moves to: its face and date line, where it stood and
     * as wide; null for a clock that was off. {@code missingIsOn} is how a look with no clock reads
     * (the look's first value had it on; a photo's old choices had it off).
     */
    @Nullable
    private static BehindWidget clockOf(@Nullable JSONObject clock, boolean missingIsOn) {
        if (clock == null) return missingIsOn ? FIRST_CLOCK : null;
        return retiredClock(clock.optBoolean("on", false), clock.optString("face", "minimal"),
            (float) clock.optDouble("size", 0.72), (float) clock.optDouble("across", 0.5),
            (float) clock.optDouble("height", 0.2), clock.optBoolean("date", false));
    }

    @Nullable
    private static BehindWidget retiredClock(boolean on, @NonNull String face, float size, float across,
                                             float height, boolean date) {
        if (!on) return null;
        float s = Float.isNaN(size) ? 0.72f : Math.max(0f, Math.min(1f, size));
        Map<String, String> settings = new LinkedHashMap<>();
        settings.put("face", face.isEmpty() ? "minimal" : face);
        settings.put("show_date", date ? "on" : "off");
        settings.put("show_alarm", "off");
        settings.put("seconds", "off");
        return BehindWidget.builtin(CLOCK_KIND, settings, across, height,
            OLD_SIZE_MIN + (OLD_SIZE_MAX - OLD_SIZE_MIN) * s, date ? OLD_SHAPE * OLD_DATE_GROWTH : OLD_SHAPE);
    }
}
