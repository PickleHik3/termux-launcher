package com.termux.app.statusbar;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.annotation.NonNull;

/**
 * The credit Open-Meteo's licence (CC BY 4.0) asks for wherever its forecast is shown: the words
 * {@code R.string.weather_attribution} and a link to its site, which every credit opens from here.
 */
public final class WeatherCredit {
    private WeatherCredit() { }

    public static final String URL = "https://open-meteo.com/";
    /** The place search's answers are GeoNames' data, under its own CC BY credit. */
    public static final String GEONAMES_URL = "https://www.geonames.org/";

    /** Opens {@link #URL}; with no browser to take it the credit still reads as text. */
    public static void open(@NonNull Context context) {
        open(context, URL);
    }

    public static void open(@NonNull Context context, @NonNull String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Exception ignored) {
            // No browser: nothing to open.
        }
    }
}
