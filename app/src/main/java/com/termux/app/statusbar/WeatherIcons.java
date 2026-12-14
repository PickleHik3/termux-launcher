package com.termux.app.statusbar;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import java.util.HashMap;
import java.util.Map;

/**
 * The one owner of which weather picture a sky wears: a (WMO code, is-day) pair maps to an
 * {@link Icon}, drawn twice ({@link Set}) from the same shapes by {@code scripts/weather-icons.py}
 * and split into one vector per colour role (cloud and fog are {@link #NEUTRAL}; the sun, moon,
 * bolt, rain, snow and ice each have their own). Every WMO code has its own picture. What colour
 * a role is drawn in is {@link WeatherPalette}'s to say; the vectors are white.
 *
 * <p>Pure and allocation-free after class load: every icon is a constant, so the status bar, the
 * card and the widgets share the same few objects. A daily code has no is_day flag, so callers
 * pass {@code true} for the week's rows.
 */
public final class WeatherIcons {
    /** Prefix of an icon's {@link Icon#key}, so a widget plan can carry one in a glyph's text. */
    public static final String KEY_PREFIX = "wx:";

    /** The colour roles of a picture; an index into an icon's layers. */
    public static final int NEUTRAL = 0;
    public static final int SUN = 1;
    public static final int MOON = 2;
    public static final int BOLT = 3;
    public static final int RAIN = 4;
    public static final int SNOW = 5;
    public static final int ICE = 6;
    public static final int ROLE_COUNT = 7;

    /**
     * The two drawings of every picture, made from the same shapes: {@link #LINE} is outlines in
     * one stroke, for small chrome and a quiet palette; {@link #FILLED} is solid shapes, for a
     * picture shown in its colours.
     */
    public enum Set { LINE, FILLED }

    /** One weather picture: its name and the vector of each role it has, 0 for a role it lacks. */
    public static final class Icon {
        @NonNull public final String name;
        /** Indexed by role, one array per {@link Set}; never mutated. */
        @NonNull private final int[] layers;
        @NonNull private final int[] filled;
        /** {@link #KEY_PREFIX} plus the name; what a plan's glyph text holds. */
        @NonNull public final String key;

        Icon(@NonNull String name, @NonNull int[] layers, @NonNull int[] filled) {
            this.name = name; this.layers = layers; this.filled = filled;
            this.key = KEY_PREFIX + name;
        }

        /** The {@link Set#LINE} vector for {@code role}, 0 when the picture has none. */
        @DrawableRes public int layer(int role) { return layers[role]; }

        /** The vector for {@code role} in {@code set}, 0 when the picture has none. */
        @DrawableRes public int layer(@NonNull Set set, int role) {
            return (set == Set.FILLED ? filled : layers)[role];
        }
    }

    private static final Map<String, Icon> BY_KEY = new HashMap<>();

    /** An icon from (role, line drawable, filled drawable) triples; a role not named has no layer. */
    private static Icon icon(@NonNull String name, int... roleAndRes) {
        int[] layers = new int[ROLE_COUNT];
        int[] filled = new int[ROLE_COUNT];
        for (int i = 0; i < roleAndRes.length; i += 3) {
            layers[roleAndRes[i]] = roleAndRes[i + 1];
            filled[roleAndRes[i]] = roleAndRes[i + 2];
        }
        Icon icon = new Icon(name, layers, filled);
        BY_KEY.put(icon.key, icon);
        return icon;
    }

    public static final Icon CLEAR_DAY = icon("clear_day",
        SUN, R.drawable.ic_wx_clear_day_sun, R.drawable.ic_wxf_clear_day_sun);
    public static final Icon CLEAR_NIGHT = icon("clear_night",
        MOON, R.drawable.ic_wx_clear_night_moon, R.drawable.ic_wxf_clear_night_moon);
    public static final Icon MAINLY_CLEAR_DAY = icon("mainly_clear_day",
        NEUTRAL, R.drawable.ic_wx_mainly_clear_day_neutral, R.drawable.ic_wxf_mainly_clear_day_neutral,
        SUN, R.drawable.ic_wx_mainly_clear_day_sun, R.drawable.ic_wxf_mainly_clear_day_sun);
    public static final Icon MAINLY_CLEAR_NIGHT = icon("mainly_clear_night",
        NEUTRAL, R.drawable.ic_wx_mainly_clear_night_neutral, R.drawable.ic_wxf_mainly_clear_night_neutral,
        MOON, R.drawable.ic_wx_mainly_clear_night_moon, R.drawable.ic_wxf_mainly_clear_night_moon);
    public static final Icon PARTLY_CLOUDY_DAY = icon("partly_cloudy_day",
        NEUTRAL, R.drawable.ic_wx_partly_cloudy_day_neutral, R.drawable.ic_wxf_partly_cloudy_day_neutral,
        SUN, R.drawable.ic_wx_partly_cloudy_day_sun, R.drawable.ic_wxf_partly_cloudy_day_sun);
    public static final Icon PARTLY_CLOUDY_NIGHT = icon("partly_cloudy_night",
        NEUTRAL, R.drawable.ic_wx_partly_cloudy_night_neutral, R.drawable.ic_wxf_partly_cloudy_night_neutral,
        MOON, R.drawable.ic_wx_partly_cloudy_night_moon, R.drawable.ic_wxf_partly_cloudy_night_moon);
    public static final Icon OVERCAST_DAY = icon("overcast_day",
        NEUTRAL, R.drawable.ic_wx_overcast_day_neutral, R.drawable.ic_wxf_overcast_day_neutral);
    public static final Icon OVERCAST_NIGHT = icon("overcast_night",
        NEUTRAL, R.drawable.ic_wx_overcast_night_neutral, R.drawable.ic_wxf_overcast_night_neutral);
    public static final Icon FOG_DAY = icon("fog_day",
        NEUTRAL, R.drawable.ic_wx_fog_day_neutral, R.drawable.ic_wxf_fog_day_neutral,
        SUN, R.drawable.ic_wx_fog_day_sun, R.drawable.ic_wxf_fog_day_sun);
    public static final Icon FOG_NIGHT = icon("fog_night",
        NEUTRAL, R.drawable.ic_wx_fog_night_neutral, R.drawable.ic_wxf_fog_night_neutral,
        MOON, R.drawable.ic_wx_fog_night_moon, R.drawable.ic_wxf_fog_night_moon);
    public static final Icon RIME_FOG_DAY = icon("rime_fog_day",
        NEUTRAL, R.drawable.ic_wx_rime_fog_day_neutral, R.drawable.ic_wxf_rime_fog_day_neutral,
        SUN, R.drawable.ic_wx_rime_fog_day_sun, R.drawable.ic_wxf_rime_fog_day_sun,
        ICE, R.drawable.ic_wx_rime_fog_day_ice, R.drawable.ic_wxf_rime_fog_day_ice);
    public static final Icon RIME_FOG_NIGHT = icon("rime_fog_night",
        NEUTRAL, R.drawable.ic_wx_rime_fog_night_neutral, R.drawable.ic_wxf_rime_fog_night_neutral,
        MOON, R.drawable.ic_wx_rime_fog_night_moon, R.drawable.ic_wxf_rime_fog_night_moon,
        ICE, R.drawable.ic_wx_rime_fog_night_ice, R.drawable.ic_wxf_rime_fog_night_ice);
    public static final Icon LIGHT_DRIZZLE_DAY = icon("light_drizzle_day",
        NEUTRAL, R.drawable.ic_wx_light_drizzle_day_neutral, R.drawable.ic_wxf_light_drizzle_day_neutral,
        SUN, R.drawable.ic_wx_light_drizzle_day_sun, R.drawable.ic_wxf_light_drizzle_day_sun,
        RAIN, R.drawable.ic_wx_light_drizzle_day_rain, R.drawable.ic_wxf_light_drizzle_day_rain);
    public static final Icon LIGHT_DRIZZLE_NIGHT = icon("light_drizzle_night",
        NEUTRAL, R.drawable.ic_wx_light_drizzle_night_neutral, R.drawable.ic_wxf_light_drizzle_night_neutral,
        MOON, R.drawable.ic_wx_light_drizzle_night_moon, R.drawable.ic_wxf_light_drizzle_night_moon,
        RAIN, R.drawable.ic_wx_light_drizzle_night_rain, R.drawable.ic_wxf_light_drizzle_night_rain);
    public static final Icon MODERATE_DRIZZLE_DAY = icon("moderate_drizzle_day",
        NEUTRAL, R.drawable.ic_wx_moderate_drizzle_day_neutral, R.drawable.ic_wxf_moderate_drizzle_day_neutral,
        SUN, R.drawable.ic_wx_moderate_drizzle_day_sun, R.drawable.ic_wxf_moderate_drizzle_day_sun,
        RAIN, R.drawable.ic_wx_moderate_drizzle_day_rain, R.drawable.ic_wxf_moderate_drizzle_day_rain);
    public static final Icon MODERATE_DRIZZLE_NIGHT = icon("moderate_drizzle_night",
        NEUTRAL, R.drawable.ic_wx_moderate_drizzle_night_neutral, R.drawable.ic_wxf_moderate_drizzle_night_neutral,
        MOON, R.drawable.ic_wx_moderate_drizzle_night_moon, R.drawable.ic_wxf_moderate_drizzle_night_moon,
        RAIN, R.drawable.ic_wx_moderate_drizzle_night_rain, R.drawable.ic_wxf_moderate_drizzle_night_rain);
    public static final Icon DENSE_DRIZZLE_DAY = icon("dense_drizzle_day",
        NEUTRAL, R.drawable.ic_wx_dense_drizzle_day_neutral, R.drawable.ic_wxf_dense_drizzle_day_neutral,
        SUN, R.drawable.ic_wx_dense_drizzle_day_sun, R.drawable.ic_wxf_dense_drizzle_day_sun,
        RAIN, R.drawable.ic_wx_dense_drizzle_day_rain, R.drawable.ic_wxf_dense_drizzle_day_rain);
    public static final Icon DENSE_DRIZZLE_NIGHT = icon("dense_drizzle_night",
        NEUTRAL, R.drawable.ic_wx_dense_drizzle_night_neutral, R.drawable.ic_wxf_dense_drizzle_night_neutral,
        MOON, R.drawable.ic_wx_dense_drizzle_night_moon, R.drawable.ic_wxf_dense_drizzle_night_moon,
        RAIN, R.drawable.ic_wx_dense_drizzle_night_rain, R.drawable.ic_wxf_dense_drizzle_night_rain);
    public static final Icon LIGHT_FREEZING_DRIZZLE_DAY = icon("light_freezing_drizzle_day",
        NEUTRAL, R.drawable.ic_wx_light_freezing_drizzle_day_neutral, R.drawable.ic_wxf_light_freezing_drizzle_day_neutral,
        SUN, R.drawable.ic_wx_light_freezing_drizzle_day_sun, R.drawable.ic_wxf_light_freezing_drizzle_day_sun,
        RAIN, R.drawable.ic_wx_light_freezing_drizzle_day_rain, R.drawable.ic_wxf_light_freezing_drizzle_day_rain,
        ICE, R.drawable.ic_wx_light_freezing_drizzle_day_ice, R.drawable.ic_wxf_light_freezing_drizzle_day_ice);
    public static final Icon LIGHT_FREEZING_DRIZZLE_NIGHT = icon("light_freezing_drizzle_night",
        NEUTRAL, R.drawable.ic_wx_light_freezing_drizzle_night_neutral, R.drawable.ic_wxf_light_freezing_drizzle_night_neutral,
        MOON, R.drawable.ic_wx_light_freezing_drizzle_night_moon, R.drawable.ic_wxf_light_freezing_drizzle_night_moon,
        RAIN, R.drawable.ic_wx_light_freezing_drizzle_night_rain, R.drawable.ic_wxf_light_freezing_drizzle_night_rain,
        ICE, R.drawable.ic_wx_light_freezing_drizzle_night_ice, R.drawable.ic_wxf_light_freezing_drizzle_night_ice);
    public static final Icon DENSE_FREEZING_DRIZZLE_DAY = icon("dense_freezing_drizzle_day",
        NEUTRAL, R.drawable.ic_wx_dense_freezing_drizzle_day_neutral, R.drawable.ic_wxf_dense_freezing_drizzle_day_neutral,
        SUN, R.drawable.ic_wx_dense_freezing_drizzle_day_sun, R.drawable.ic_wxf_dense_freezing_drizzle_day_sun,
        RAIN, R.drawable.ic_wx_dense_freezing_drizzle_day_rain, R.drawable.ic_wxf_dense_freezing_drizzle_day_rain,
        ICE, R.drawable.ic_wx_dense_freezing_drizzle_day_ice, R.drawable.ic_wxf_dense_freezing_drizzle_day_ice);
    public static final Icon DENSE_FREEZING_DRIZZLE_NIGHT = icon("dense_freezing_drizzle_night",
        NEUTRAL, R.drawable.ic_wx_dense_freezing_drizzle_night_neutral, R.drawable.ic_wxf_dense_freezing_drizzle_night_neutral,
        MOON, R.drawable.ic_wx_dense_freezing_drizzle_night_moon, R.drawable.ic_wxf_dense_freezing_drizzle_night_moon,
        RAIN, R.drawable.ic_wx_dense_freezing_drizzle_night_rain, R.drawable.ic_wxf_dense_freezing_drizzle_night_rain,
        ICE, R.drawable.ic_wx_dense_freezing_drizzle_night_ice, R.drawable.ic_wxf_dense_freezing_drizzle_night_ice);
    public static final Icon SLIGHT_RAIN_DAY = icon("slight_rain_day",
        NEUTRAL, R.drawable.ic_wx_slight_rain_day_neutral, R.drawable.ic_wxf_slight_rain_day_neutral,
        SUN, R.drawable.ic_wx_slight_rain_day_sun, R.drawable.ic_wxf_slight_rain_day_sun,
        RAIN, R.drawable.ic_wx_slight_rain_day_rain, R.drawable.ic_wxf_slight_rain_day_rain);
    public static final Icon SLIGHT_RAIN_NIGHT = icon("slight_rain_night",
        NEUTRAL, R.drawable.ic_wx_slight_rain_night_neutral, R.drawable.ic_wxf_slight_rain_night_neutral,
        MOON, R.drawable.ic_wx_slight_rain_night_moon, R.drawable.ic_wxf_slight_rain_night_moon,
        RAIN, R.drawable.ic_wx_slight_rain_night_rain, R.drawable.ic_wxf_slight_rain_night_rain);
    public static final Icon MODERATE_RAIN_DAY = icon("moderate_rain_day",
        NEUTRAL, R.drawable.ic_wx_moderate_rain_day_neutral, R.drawable.ic_wxf_moderate_rain_day_neutral,
        SUN, R.drawable.ic_wx_moderate_rain_day_sun, R.drawable.ic_wxf_moderate_rain_day_sun,
        RAIN, R.drawable.ic_wx_moderate_rain_day_rain, R.drawable.ic_wxf_moderate_rain_day_rain);
    public static final Icon MODERATE_RAIN_NIGHT = icon("moderate_rain_night",
        NEUTRAL, R.drawable.ic_wx_moderate_rain_night_neutral, R.drawable.ic_wxf_moderate_rain_night_neutral,
        MOON, R.drawable.ic_wx_moderate_rain_night_moon, R.drawable.ic_wxf_moderate_rain_night_moon,
        RAIN, R.drawable.ic_wx_moderate_rain_night_rain, R.drawable.ic_wxf_moderate_rain_night_rain);
    public static final Icon HEAVY_RAIN_DAY = icon("heavy_rain_day",
        NEUTRAL, R.drawable.ic_wx_heavy_rain_day_neutral, R.drawable.ic_wxf_heavy_rain_day_neutral,
        SUN, R.drawable.ic_wx_heavy_rain_day_sun, R.drawable.ic_wxf_heavy_rain_day_sun,
        RAIN, R.drawable.ic_wx_heavy_rain_day_rain, R.drawable.ic_wxf_heavy_rain_day_rain);
    public static final Icon HEAVY_RAIN_NIGHT = icon("heavy_rain_night",
        NEUTRAL, R.drawable.ic_wx_heavy_rain_night_neutral, R.drawable.ic_wxf_heavy_rain_night_neutral,
        MOON, R.drawable.ic_wx_heavy_rain_night_moon, R.drawable.ic_wxf_heavy_rain_night_moon,
        RAIN, R.drawable.ic_wx_heavy_rain_night_rain, R.drawable.ic_wxf_heavy_rain_night_rain);
    public static final Icon LIGHT_FREEZING_RAIN_DAY = icon("light_freezing_rain_day",
        NEUTRAL, R.drawable.ic_wx_light_freezing_rain_day_neutral, R.drawable.ic_wxf_light_freezing_rain_day_neutral,
        SUN, R.drawable.ic_wx_light_freezing_rain_day_sun, R.drawable.ic_wxf_light_freezing_rain_day_sun,
        RAIN, R.drawable.ic_wx_light_freezing_rain_day_rain, R.drawable.ic_wxf_light_freezing_rain_day_rain,
        ICE, R.drawable.ic_wx_light_freezing_rain_day_ice, R.drawable.ic_wxf_light_freezing_rain_day_ice);
    public static final Icon LIGHT_FREEZING_RAIN_NIGHT = icon("light_freezing_rain_night",
        NEUTRAL, R.drawable.ic_wx_light_freezing_rain_night_neutral, R.drawable.ic_wxf_light_freezing_rain_night_neutral,
        MOON, R.drawable.ic_wx_light_freezing_rain_night_moon, R.drawable.ic_wxf_light_freezing_rain_night_moon,
        RAIN, R.drawable.ic_wx_light_freezing_rain_night_rain, R.drawable.ic_wxf_light_freezing_rain_night_rain,
        ICE, R.drawable.ic_wx_light_freezing_rain_night_ice, R.drawable.ic_wxf_light_freezing_rain_night_ice);
    public static final Icon HEAVY_FREEZING_RAIN_DAY = icon("heavy_freezing_rain_day",
        NEUTRAL, R.drawable.ic_wx_heavy_freezing_rain_day_neutral, R.drawable.ic_wxf_heavy_freezing_rain_day_neutral,
        SUN, R.drawable.ic_wx_heavy_freezing_rain_day_sun, R.drawable.ic_wxf_heavy_freezing_rain_day_sun,
        RAIN, R.drawable.ic_wx_heavy_freezing_rain_day_rain, R.drawable.ic_wxf_heavy_freezing_rain_day_rain,
        ICE, R.drawable.ic_wx_heavy_freezing_rain_day_ice, R.drawable.ic_wxf_heavy_freezing_rain_day_ice);
    public static final Icon HEAVY_FREEZING_RAIN_NIGHT = icon("heavy_freezing_rain_night",
        NEUTRAL, R.drawable.ic_wx_heavy_freezing_rain_night_neutral, R.drawable.ic_wxf_heavy_freezing_rain_night_neutral,
        MOON, R.drawable.ic_wx_heavy_freezing_rain_night_moon, R.drawable.ic_wxf_heavy_freezing_rain_night_moon,
        RAIN, R.drawable.ic_wx_heavy_freezing_rain_night_rain, R.drawable.ic_wxf_heavy_freezing_rain_night_rain,
        ICE, R.drawable.ic_wx_heavy_freezing_rain_night_ice, R.drawable.ic_wxf_heavy_freezing_rain_night_ice);
    public static final Icon SLIGHT_SNOW_DAY = icon("slight_snow_day",
        NEUTRAL, R.drawable.ic_wx_slight_snow_day_neutral, R.drawable.ic_wxf_slight_snow_day_neutral,
        SUN, R.drawable.ic_wx_slight_snow_day_sun, R.drawable.ic_wxf_slight_snow_day_sun,
        SNOW, R.drawable.ic_wx_slight_snow_day_snow, R.drawable.ic_wxf_slight_snow_day_snow);
    public static final Icon SLIGHT_SNOW_NIGHT = icon("slight_snow_night",
        NEUTRAL, R.drawable.ic_wx_slight_snow_night_neutral, R.drawable.ic_wxf_slight_snow_night_neutral,
        MOON, R.drawable.ic_wx_slight_snow_night_moon, R.drawable.ic_wxf_slight_snow_night_moon,
        SNOW, R.drawable.ic_wx_slight_snow_night_snow, R.drawable.ic_wxf_slight_snow_night_snow);
    public static final Icon MODERATE_SNOW_DAY = icon("moderate_snow_day",
        NEUTRAL, R.drawable.ic_wx_moderate_snow_day_neutral, R.drawable.ic_wxf_moderate_snow_day_neutral,
        SUN, R.drawable.ic_wx_moderate_snow_day_sun, R.drawable.ic_wxf_moderate_snow_day_sun,
        SNOW, R.drawable.ic_wx_moderate_snow_day_snow, R.drawable.ic_wxf_moderate_snow_day_snow);
    public static final Icon MODERATE_SNOW_NIGHT = icon("moderate_snow_night",
        NEUTRAL, R.drawable.ic_wx_moderate_snow_night_neutral, R.drawable.ic_wxf_moderate_snow_night_neutral,
        MOON, R.drawable.ic_wx_moderate_snow_night_moon, R.drawable.ic_wxf_moderate_snow_night_moon,
        SNOW, R.drawable.ic_wx_moderate_snow_night_snow, R.drawable.ic_wxf_moderate_snow_night_snow);
    public static final Icon HEAVY_SNOW_DAY = icon("heavy_snow_day",
        NEUTRAL, R.drawable.ic_wx_heavy_snow_day_neutral, R.drawable.ic_wxf_heavy_snow_day_neutral,
        SUN, R.drawable.ic_wx_heavy_snow_day_sun, R.drawable.ic_wxf_heavy_snow_day_sun,
        SNOW, R.drawable.ic_wx_heavy_snow_day_snow, R.drawable.ic_wxf_heavy_snow_day_snow);
    public static final Icon HEAVY_SNOW_NIGHT = icon("heavy_snow_night",
        NEUTRAL, R.drawable.ic_wx_heavy_snow_night_neutral, R.drawable.ic_wxf_heavy_snow_night_neutral,
        MOON, R.drawable.ic_wx_heavy_snow_night_moon, R.drawable.ic_wxf_heavy_snow_night_moon,
        SNOW, R.drawable.ic_wx_heavy_snow_night_snow, R.drawable.ic_wxf_heavy_snow_night_snow);
    public static final Icon SNOW_GRAINS_DAY = icon("snow_grains_day",
        NEUTRAL, R.drawable.ic_wx_snow_grains_day_neutral, R.drawable.ic_wxf_snow_grains_day_neutral,
        SUN, R.drawable.ic_wx_snow_grains_day_sun, R.drawable.ic_wxf_snow_grains_day_sun,
        SNOW, R.drawable.ic_wx_snow_grains_day_snow, R.drawable.ic_wxf_snow_grains_day_snow);
    public static final Icon SNOW_GRAINS_NIGHT = icon("snow_grains_night",
        NEUTRAL, R.drawable.ic_wx_snow_grains_night_neutral, R.drawable.ic_wxf_snow_grains_night_neutral,
        MOON, R.drawable.ic_wx_snow_grains_night_moon, R.drawable.ic_wxf_snow_grains_night_moon,
        SNOW, R.drawable.ic_wx_snow_grains_night_snow, R.drawable.ic_wxf_snow_grains_night_snow);
    public static final Icon SLIGHT_RAIN_SHOWERS_DAY = icon("slight_rain_showers_day",
        NEUTRAL, R.drawable.ic_wx_slight_rain_showers_day_neutral, R.drawable.ic_wxf_slight_rain_showers_day_neutral,
        SUN, R.drawable.ic_wx_slight_rain_showers_day_sun, R.drawable.ic_wxf_slight_rain_showers_day_sun,
        RAIN, R.drawable.ic_wx_slight_rain_showers_day_rain, R.drawable.ic_wxf_slight_rain_showers_day_rain);
    public static final Icon SLIGHT_RAIN_SHOWERS_NIGHT = icon("slight_rain_showers_night",
        NEUTRAL, R.drawable.ic_wx_slight_rain_showers_night_neutral, R.drawable.ic_wxf_slight_rain_showers_night_neutral,
        MOON, R.drawable.ic_wx_slight_rain_showers_night_moon, R.drawable.ic_wxf_slight_rain_showers_night_moon,
        RAIN, R.drawable.ic_wx_slight_rain_showers_night_rain, R.drawable.ic_wxf_slight_rain_showers_night_rain);
    public static final Icon MODERATE_RAIN_SHOWERS_DAY = icon("moderate_rain_showers_day",
        NEUTRAL, R.drawable.ic_wx_moderate_rain_showers_day_neutral, R.drawable.ic_wxf_moderate_rain_showers_day_neutral,
        SUN, R.drawable.ic_wx_moderate_rain_showers_day_sun, R.drawable.ic_wxf_moderate_rain_showers_day_sun,
        RAIN, R.drawable.ic_wx_moderate_rain_showers_day_rain, R.drawable.ic_wxf_moderate_rain_showers_day_rain);
    public static final Icon MODERATE_RAIN_SHOWERS_NIGHT = icon("moderate_rain_showers_night",
        NEUTRAL, R.drawable.ic_wx_moderate_rain_showers_night_neutral, R.drawable.ic_wxf_moderate_rain_showers_night_neutral,
        MOON, R.drawable.ic_wx_moderate_rain_showers_night_moon, R.drawable.ic_wxf_moderate_rain_showers_night_moon,
        RAIN, R.drawable.ic_wx_moderate_rain_showers_night_rain, R.drawable.ic_wxf_moderate_rain_showers_night_rain);
    public static final Icon VIOLENT_RAIN_SHOWERS_DAY = icon("violent_rain_showers_day",
        NEUTRAL, R.drawable.ic_wx_violent_rain_showers_day_neutral, R.drawable.ic_wxf_violent_rain_showers_day_neutral,
        SUN, R.drawable.ic_wx_violent_rain_showers_day_sun, R.drawable.ic_wxf_violent_rain_showers_day_sun,
        RAIN, R.drawable.ic_wx_violent_rain_showers_day_rain, R.drawable.ic_wxf_violent_rain_showers_day_rain);
    public static final Icon VIOLENT_RAIN_SHOWERS_NIGHT = icon("violent_rain_showers_night",
        NEUTRAL, R.drawable.ic_wx_violent_rain_showers_night_neutral, R.drawable.ic_wxf_violent_rain_showers_night_neutral,
        MOON, R.drawable.ic_wx_violent_rain_showers_night_moon, R.drawable.ic_wxf_violent_rain_showers_night_moon,
        RAIN, R.drawable.ic_wx_violent_rain_showers_night_rain, R.drawable.ic_wxf_violent_rain_showers_night_rain);
    public static final Icon SLIGHT_SNOW_SHOWERS_DAY = icon("slight_snow_showers_day",
        NEUTRAL, R.drawable.ic_wx_slight_snow_showers_day_neutral, R.drawable.ic_wxf_slight_snow_showers_day_neutral,
        SUN, R.drawable.ic_wx_slight_snow_showers_day_sun, R.drawable.ic_wxf_slight_snow_showers_day_sun,
        SNOW, R.drawable.ic_wx_slight_snow_showers_day_snow, R.drawable.ic_wxf_slight_snow_showers_day_snow);
    public static final Icon SLIGHT_SNOW_SHOWERS_NIGHT = icon("slight_snow_showers_night",
        NEUTRAL, R.drawable.ic_wx_slight_snow_showers_night_neutral, R.drawable.ic_wxf_slight_snow_showers_night_neutral,
        MOON, R.drawable.ic_wx_slight_snow_showers_night_moon, R.drawable.ic_wxf_slight_snow_showers_night_moon,
        SNOW, R.drawable.ic_wx_slight_snow_showers_night_snow, R.drawable.ic_wxf_slight_snow_showers_night_snow);
    public static final Icon HEAVY_SNOW_SHOWERS_DAY = icon("heavy_snow_showers_day",
        NEUTRAL, R.drawable.ic_wx_heavy_snow_showers_day_neutral, R.drawable.ic_wxf_heavy_snow_showers_day_neutral,
        SUN, R.drawable.ic_wx_heavy_snow_showers_day_sun, R.drawable.ic_wxf_heavy_snow_showers_day_sun,
        SNOW, R.drawable.ic_wx_heavy_snow_showers_day_snow, R.drawable.ic_wxf_heavy_snow_showers_day_snow);
    public static final Icon HEAVY_SNOW_SHOWERS_NIGHT = icon("heavy_snow_showers_night",
        NEUTRAL, R.drawable.ic_wx_heavy_snow_showers_night_neutral, R.drawable.ic_wxf_heavy_snow_showers_night_neutral,
        MOON, R.drawable.ic_wx_heavy_snow_showers_night_moon, R.drawable.ic_wxf_heavy_snow_showers_night_moon,
        SNOW, R.drawable.ic_wx_heavy_snow_showers_night_snow, R.drawable.ic_wxf_heavy_snow_showers_night_snow);
    public static final Icon THUNDERSTORM_DAY = icon("thunderstorm_day",
        NEUTRAL, R.drawable.ic_wx_thunderstorm_day_neutral, R.drawable.ic_wxf_thunderstorm_day_neutral,
        SUN, R.drawable.ic_wx_thunderstorm_day_sun, R.drawable.ic_wxf_thunderstorm_day_sun,
        BOLT, R.drawable.ic_wx_thunderstorm_day_bolt, R.drawable.ic_wxf_thunderstorm_day_bolt,
        RAIN, R.drawable.ic_wx_thunderstorm_day_rain, R.drawable.ic_wxf_thunderstorm_day_rain);
    public static final Icon THUNDERSTORM_NIGHT = icon("thunderstorm_night",
        NEUTRAL, R.drawable.ic_wx_thunderstorm_night_neutral, R.drawable.ic_wxf_thunderstorm_night_neutral,
        MOON, R.drawable.ic_wx_thunderstorm_night_moon, R.drawable.ic_wxf_thunderstorm_night_moon,
        BOLT, R.drawable.ic_wx_thunderstorm_night_bolt, R.drawable.ic_wxf_thunderstorm_night_bolt,
        RAIN, R.drawable.ic_wx_thunderstorm_night_rain, R.drawable.ic_wxf_thunderstorm_night_rain);
    public static final Icon THUNDERSTORM_SLIGHT_HAIL_DAY = icon("thunderstorm_slight_hail_day",
        NEUTRAL, R.drawable.ic_wx_thunderstorm_slight_hail_day_neutral, R.drawable.ic_wxf_thunderstorm_slight_hail_day_neutral,
        SUN, R.drawable.ic_wx_thunderstorm_slight_hail_day_sun, R.drawable.ic_wxf_thunderstorm_slight_hail_day_sun,
        BOLT, R.drawable.ic_wx_thunderstorm_slight_hail_day_bolt, R.drawable.ic_wxf_thunderstorm_slight_hail_day_bolt,
        RAIN, R.drawable.ic_wx_thunderstorm_slight_hail_day_rain, R.drawable.ic_wxf_thunderstorm_slight_hail_day_rain,
        ICE, R.drawable.ic_wx_thunderstorm_slight_hail_day_ice, R.drawable.ic_wxf_thunderstorm_slight_hail_day_ice);
    public static final Icon THUNDERSTORM_SLIGHT_HAIL_NIGHT = icon("thunderstorm_slight_hail_night",
        NEUTRAL, R.drawable.ic_wx_thunderstorm_slight_hail_night_neutral, R.drawable.ic_wxf_thunderstorm_slight_hail_night_neutral,
        MOON, R.drawable.ic_wx_thunderstorm_slight_hail_night_moon, R.drawable.ic_wxf_thunderstorm_slight_hail_night_moon,
        BOLT, R.drawable.ic_wx_thunderstorm_slight_hail_night_bolt, R.drawable.ic_wxf_thunderstorm_slight_hail_night_bolt,
        RAIN, R.drawable.ic_wx_thunderstorm_slight_hail_night_rain, R.drawable.ic_wxf_thunderstorm_slight_hail_night_rain,
        ICE, R.drawable.ic_wx_thunderstorm_slight_hail_night_ice, R.drawable.ic_wxf_thunderstorm_slight_hail_night_ice);
    public static final Icon THUNDERSTORM_HEAVY_HAIL_DAY = icon("thunderstorm_heavy_hail_day",
        NEUTRAL, R.drawable.ic_wx_thunderstorm_heavy_hail_day_neutral, R.drawable.ic_wxf_thunderstorm_heavy_hail_day_neutral,
        SUN, R.drawable.ic_wx_thunderstorm_heavy_hail_day_sun, R.drawable.ic_wxf_thunderstorm_heavy_hail_day_sun,
        BOLT, R.drawable.ic_wx_thunderstorm_heavy_hail_day_bolt, R.drawable.ic_wxf_thunderstorm_heavy_hail_day_bolt,
        ICE, R.drawable.ic_wx_thunderstorm_heavy_hail_day_ice, R.drawable.ic_wxf_thunderstorm_heavy_hail_day_ice);
    public static final Icon THUNDERSTORM_HEAVY_HAIL_NIGHT = icon("thunderstorm_heavy_hail_night",
        NEUTRAL, R.drawable.ic_wx_thunderstorm_heavy_hail_night_neutral, R.drawable.ic_wxf_thunderstorm_heavy_hail_night_neutral,
        MOON, R.drawable.ic_wx_thunderstorm_heavy_hail_night_moon, R.drawable.ic_wxf_thunderstorm_heavy_hail_night_moon,
        BOLT, R.drawable.ic_wx_thunderstorm_heavy_hail_night_bolt, R.drawable.ic_wxf_thunderstorm_heavy_hail_night_bolt,
        ICE, R.drawable.ic_wx_thunderstorm_heavy_hail_night_ice, R.drawable.ic_wxf_thunderstorm_heavy_hail_night_ice);
    public static final Icon UNAVAILABLE_DAY = icon("unavailable_day",
        NEUTRAL, R.drawable.ic_wx_unavailable_day_neutral, R.drawable.ic_wxf_unavailable_day_neutral);
    public static final Icon UNAVAILABLE_NIGHT = icon("unavailable_night",
        NEUTRAL, R.drawable.ic_wx_unavailable_night_neutral, R.drawable.ic_wxf_unavailable_night_neutral);

    // The stat icons of the weather card: one neutral layer each, tinted by the card.
    public static final Icon DROP = icon("drop", NEUTRAL, R.drawable.ic_rl_wx_drop_base, R.drawable.ic_rl_wx_drop_base);
    public static final Icon HUMIDITY = icon("humidity", NEUTRAL, R.drawable.ic_rl_wx_humidity_base, R.drawable.ic_rl_wx_humidity_base);
    public static final Icon UV = icon("uv", NEUTRAL, R.drawable.ic_rl_wx_uv_base, R.drawable.ic_rl_wx_uv_base);
    public static final Icon WIND = icon("wind", NEUTRAL, R.drawable.ic_rl_wx_wind_base, R.drawable.ic_rl_wx_wind_base);

    /** The picture for a missing sky, where no is-day flag is at hand: the day's unavailable. */
    public static final Icon NOT_AVAILABLE = UNAVAILABLE_DAY;

    private WeatherIcons() {}

    /** The icon a plan's glyph text names, null when the text is not an icon's key. */
    @Nullable
    public static Icon forKey(@NonNull String key) {
        return key.startsWith(KEY_PREFIX) ? BY_KEY.get(key) : null;
    }

    /**
     * The icon for a WMO weather code, one picture per code, as scripts/weather-icons.py draws them. An
     * unknown code is not "cloudy": it gets the unavailable picture.
     *
     * @param isDay from the provider's own is_day flag, not from the device clock
     */
    @NonNull
    public static Icon forCode(int code, boolean isDay) {
        switch (code) {
            case 0: return isDay ? CLEAR_DAY : CLEAR_NIGHT;
            case 1: return isDay ? MAINLY_CLEAR_DAY : MAINLY_CLEAR_NIGHT;
            case 2: return isDay ? PARTLY_CLOUDY_DAY : PARTLY_CLOUDY_NIGHT;
            case 3: return isDay ? OVERCAST_DAY : OVERCAST_NIGHT;
            case 45: return isDay ? FOG_DAY : FOG_NIGHT;
            case 48: return isDay ? RIME_FOG_DAY : RIME_FOG_NIGHT;
            case 51: return isDay ? LIGHT_DRIZZLE_DAY : LIGHT_DRIZZLE_NIGHT;
            case 53: return isDay ? MODERATE_DRIZZLE_DAY : MODERATE_DRIZZLE_NIGHT;
            case 55: return isDay ? DENSE_DRIZZLE_DAY : DENSE_DRIZZLE_NIGHT;
            case 56: return isDay ? LIGHT_FREEZING_DRIZZLE_DAY : LIGHT_FREEZING_DRIZZLE_NIGHT;
            case 57: return isDay ? DENSE_FREEZING_DRIZZLE_DAY : DENSE_FREEZING_DRIZZLE_NIGHT;
            case 61: return isDay ? SLIGHT_RAIN_DAY : SLIGHT_RAIN_NIGHT;
            case 63: return isDay ? MODERATE_RAIN_DAY : MODERATE_RAIN_NIGHT;
            case 65: return isDay ? HEAVY_RAIN_DAY : HEAVY_RAIN_NIGHT;
            case 66: return isDay ? LIGHT_FREEZING_RAIN_DAY : LIGHT_FREEZING_RAIN_NIGHT;
            case 67: return isDay ? HEAVY_FREEZING_RAIN_DAY : HEAVY_FREEZING_RAIN_NIGHT;
            case 71: return isDay ? SLIGHT_SNOW_DAY : SLIGHT_SNOW_NIGHT;
            case 73: return isDay ? MODERATE_SNOW_DAY : MODERATE_SNOW_NIGHT;
            case 75: return isDay ? HEAVY_SNOW_DAY : HEAVY_SNOW_NIGHT;
            case 77: return isDay ? SNOW_GRAINS_DAY : SNOW_GRAINS_NIGHT;
            case 80: return isDay ? SLIGHT_RAIN_SHOWERS_DAY : SLIGHT_RAIN_SHOWERS_NIGHT;
            case 81: return isDay ? MODERATE_RAIN_SHOWERS_DAY : MODERATE_RAIN_SHOWERS_NIGHT;
            case 82: return isDay ? VIOLENT_RAIN_SHOWERS_DAY : VIOLENT_RAIN_SHOWERS_NIGHT;
            case 85: return isDay ? SLIGHT_SNOW_SHOWERS_DAY : SLIGHT_SNOW_SHOWERS_NIGHT;
            case 86: return isDay ? HEAVY_SNOW_SHOWERS_DAY : HEAVY_SNOW_SHOWERS_NIGHT;
            case 95: return isDay ? THUNDERSTORM_DAY : THUNDERSTORM_NIGHT;
            case 96: return isDay ? THUNDERSTORM_SLIGHT_HAIL_DAY : THUNDERSTORM_SLIGHT_HAIL_NIGHT;
            case 99: return isDay ? THUNDERSTORM_HEAVY_HAIL_DAY : THUNDERSTORM_HEAVY_HAIL_NIGHT;
            default: return isDay ? UNAVAILABLE_DAY : UNAVAILABLE_NIGHT;
        }
    }
}
