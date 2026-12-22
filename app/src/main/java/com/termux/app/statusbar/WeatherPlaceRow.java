package com.termux.app.statusbar;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.chrome.wallpaper.CardRows;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * The Location row on the card of anything that shows the weather: Automatic, or the city picked
 * from a search. There is one place for the whole launcher, so the Home widget's card and the
 * Dock item's show, and change, the same one.
 */
public final class WeatherPlaceRow {

    /** Opens the search for a city; {@code changed} runs once one is picked. */
    public interface Picker {
        void open(@NonNull Runnable changed);
    }

    /** The credit's start, dp: where the rows' labels stand in their capsules. */
    private static final int CREDIT_START_DP = 16;
    private static final int TOUCH_DP = 40;

    @NonNull private final CardRows mKit;
    @NonNull private final TextView mAutomatic;
    @NonNull private final TextView mCity;

    private WeatherPlaceRow(@NonNull CardRows kit, @NonNull TextView automatic, @NonNull TextView city) {
        mKit = kit;
        mAutomatic = automatic;
        mCity = city;
    }

    /**
     * Adds the row to {@code group}, a run of capsule rows built of {@code kit}, and the weather's
     * credit under the group in {@code column}.
     */
    @NonNull
    public static WeatherPlaceRow add(@NonNull Context context, @NonNull CardRows kit, @NonNull LinearLayout column,
                                      @NonNull LinearLayout group, @NonNull Picker picker) {
        LinearLayout controls = new LinearLayout(context);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        WeatherPlaceRow[] row = new WeatherPlaceRow[1];
        TextView automatic = kit.chip(context, controls,
            context.getString(R.string.weather_place_automatic), view -> {
                TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
                if (prefs == null || prefs.getStatusWidgetWeatherLocation().isEmpty()) return;
                prefs.clearStatusWidgetWeatherPlace();
                WeatherController.placeChanged();
                row[0].show();
            });
        TextView city = kit.chip(context, controls, context.getString(R.string.weather_place_choose),
            view -> picker.open(() -> row[0].show()));
        ((LinearLayout.LayoutParams) city.getLayoutParams()).rightMargin = 0;
        row[0] = new WeatherPlaceRow(kit, automatic, city);
        kit.choiceRow(context, group, R.string.settings_weather_location_title, controls);
        TextView credit = kit.note(context);
        credit.setText(R.string.weather_attribution);
        credit.setGravity(Gravity.CENTER_VERTICAL);
        credit.setMinHeight(dp(context, TOUCH_DP));
        credit.setPaddingRelative(dp(context, CREDIT_START_DP), 0, 0, 0);
        credit.setPaintFlags(credit.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        credit.setOnClickListener(view -> WeatherCredit.open(view.getContext()));
        column.addView(credit, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        row[0].show();
        return row[0];
    }

    /** Reads the place again: the city by its own name, without its region and country. */
    public void show() {
        Context context = mCity.getContext();
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        String place = prefs == null ? "" : prefs.getStatusWidgetWeatherLocation();
        int comma = place.indexOf(',');
        String name = place.isEmpty() ? context.getString(R.string.weather_place_choose)
            : comma > 0 ? place.substring(0, comma) : place;
        mKit.nameChip(mCity, name);
        mCity.setContentDescription(place.isEmpty() ? name : place);
        mKit.showChip(mAutomatic, place.isEmpty());
        mKit.showChip(mCity, !place.isEmpty());
    }

    private static int dp(@NonNull Context context, int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
            context.getResources().getDisplayMetrics()));
    }
}
