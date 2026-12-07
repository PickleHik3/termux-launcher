package com.termux.app.tiling.desktop;

import android.content.Context;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;

import java.util.Locale;

/**
 * The focused window's rim colour as the setting stores it: one text, either a Material role
 * ({@link #PRIMARY}, {@link #SECONDARY}, {@link #TERTIARY}: the theme's colours, so light, dark and
 * the launcher's scheme all follow) or a custom colour {@code #RRGGBBAA}. The alpha is the rim's
 * opacity: {@code 00} draws nothing. The rim is always drawn; there is no switch.
 *
 * <p>Before this format the setting held {@code accent} or one of five names, and a separate switch
 * held the rim on or off. {@link #migrate} brings such a pair to one value that looks the same.</p>
 */
public final class RimColour {

    private RimColour() {}

    public static final String PRIMARY = "primary";
    public static final String SECONDARY = "secondary";
    public static final String TERTIARY = "tertiary";
    /** The earlier format's name for the accent: it is {@link #PRIMARY}. */
    public static final String LEGACY_ACCENT = "accent";

    /** The earlier format's five named colours, by name. */
    private static final String[] LEGACY_NAMES = {"white", "red", "orange", "green", "blue"};
    private static final int[] LEGACY_COLOURS = {0xFFFFFFFF, 0xFFEF5350, 0xFFFFA726, 0xFF66BB6A, 0xFF42A5F5};

    /** Whether {@code stored} names one of the three Material roles. */
    public static boolean isRole(@Nullable String stored) {
        return PRIMARY.equals(stored) || SECONDARY.equals(stored) || TERTIARY.equals(stored);
    }

    /**
     * The ARGB a custom colour {@code text} names: {@code #RRGGBB} (opaque) or {@code #RRGGBBAA}
     * (the last pair is the opacity), either case, the {@code #} optional; null for anything else.
     */
    @Nullable
    public static Integer parseHex(@Nullable String text) {
        if (text == null) return null;
        String hex = text.trim();
        if (hex.startsWith("#")) hex = hex.substring(1);
        if (hex.length() != 6 && hex.length() != 8) return null;
        long value = 0;
        for (int i = 0; i < hex.length(); i++) {
            int digit = Character.digit(hex.charAt(i), 16);
            if (digit < 0) return null;
            value = (value << 4) | digit;
        }
        if (hex.length() == 6) return (int) (0xFF000000L | value);
        int rgb = (int) (value >>> 8);
        int alpha = (int) (value & 0xFF);
        return (alpha << 24) | (rgb & 0xFFFFFF);
    }

    /** {@code argb} as it is stored and shown: {@code #RRGGBBAA}. */
    @NonNull
    public static String formatHex(@ColorInt int argb) {
        return String.format(Locale.ROOT, "#%06X%02X", argb & 0xFFFFFF, argb >>> 24);
    }

    /** The stored text for the custom colour {@code text} names, or null when it names none. */
    @Nullable
    public static String storedForHex(@Nullable String text) {
        Integer argb = parseHex(text);
        return argb == null ? null : formatHex(argb);
    }

    /**
     * The ARGB {@code stored} draws: a role's colour, a custom colour as stored, or (a store the
     * migration has not reached) the earlier format's accent or named colour. Anything else is the
     * primary.
     */
    @ColorInt
    public static int resolve(@Nullable String stored, @ColorInt int primary, @ColorInt int secondary,
                              @ColorInt int tertiary) {
        if (stored == null) return primary;
        if (SECONDARY.equals(stored)) return secondary;
        if (TERTIARY.equals(stored)) return tertiary;
        if (PRIMARY.equals(stored) || LEGACY_ACCENT.equals(stored)) return primary;
        for (int i = 0; i < LEGACY_NAMES.length; i++) {
            if (LEGACY_NAMES[i].equals(stored)) return LEGACY_COLOURS[i];
        }
        Integer custom = parseHex(stored);
        return custom == null ? primary : custom;
    }

    /** {@link #resolve(String, int, int, int)} with the theme's own three colours. */
    @ColorInt
    public static int resolve(@NonNull Context context, @Nullable String stored) {
        return resolve(stored, role(context, androidx.appcompat.R.attr.colorPrimary, 0xFF8AB4F8),
            role(context, com.google.android.material.R.attr.colorSecondary, 0xFF8A93A8),
            role(context, com.google.android.material.R.attr.colorTertiary, 0xFFA88A93));
    }

    @ColorInt
    private static int role(@NonNull Context context, int attr, @ColorInt int fallback) {
        return MaterialColors.getColor(context, attr, fallback);
    }

    /** The opacity of {@code argb}'s alpha, 0 to 1: what the rim's strength is scaled by. */
    public static float opacity(@ColorInt int argb) {
        return (argb >>> 24) / 255f;
    }

    /**
     * The one stored value an install holding {@code rimOn} and the earlier format's {@code stored}
     * colour moves to, once. A rim that was on keeps its colour: {@code accent} becomes the primary
     * role, a named colour the same colour as a custom one. A rim that was off keeps its colour at
     * zero opacity (a custom colour whose alpha is {@code 00}), so nothing shows. A value already in
     * the new format is kept (its alpha made {@code 00} when the rim was off), so running it again
     * changes nothing. {@code primaryArgb} stands for the accent where it has to be written as a colour.
     */
    @NonNull
    public static String migrate(boolean rimOn, @Nullable String stored, @ColorInt int primaryArgb) {
        String value = stored == null ? LEGACY_ACCENT : stored;
        boolean named = false;
        for (String name : LEGACY_NAMES) named |= name.equals(value);
        boolean accent = LEGACY_ACCENT.equals(value);
        if (rimOn) {
            if (accent) return PRIMARY;
            if (named) return formatHex(resolve(value, 0, 0, 0));
            return keep(value);
        }
        int argb = (accent || isRole(value)) ? primaryArgb : named ? resolve(value, 0, 0, 0)
            : orPrimary(parseHex(value), primaryArgb);
        return formatHex(argb & 0x00FFFFFF);
    }

    @NonNull
    private static String keep(@NonNull String value) {
        if (isRole(value)) return value;
        String hex = storedForHex(value);
        return hex == null ? PRIMARY : hex;
    }

    private static int orPrimary(@Nullable Integer argb, int primary) {
        return argb == null ? primary : argb;
    }
}
