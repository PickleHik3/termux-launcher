package com.termux.app.fragments.settings;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.TextView;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.ListPreference;
import androidx.preference.PreferenceViewHolder;

import com.termux.R;

/**
 * A choice whose few letters stand at the row's end, as a {@link SettingsValuePreference}'s do, so
 * its summary is free to say what it is for. A choice of several words is a plain list row, with the
 * choice as its summary.
 */
@Keep
public final class SettingsChoicePreference extends ListPreference {

    public SettingsChoicePreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        TextView view = (TextView) holder.findViewById(R.id.settings_row_value);
        if (view != null) view.setText(getEntry());
    }
}
