package com.termux.app.fragments.settings;

import android.content.Context;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.widget.TextView;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.termux.R;

/** A row that opens a page or a sheet, with its one-word value at the end beside the chevron. */
@Keep
public final class SettingsValuePreference extends Preference {

    @Nullable private CharSequence value;

    public SettingsValuePreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setPersistent(false);
    }

    public void setValue(@Nullable CharSequence value) {
        if (TextUtils.equals(value, this.value)) return;
        this.value = value;
        notifyChanged();
    }

    @VisibleForTesting
    @Nullable
    public CharSequence getValue() {
        return value;
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        TextView view = (TextView) holder.findViewById(R.id.settings_row_value);
        if (view != null) view.setText(value);
    }
}
