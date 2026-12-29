package com.termux.app.fragments.settings;

import android.content.Context;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.widget.TextView;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.termux.R;

/** A row that opens a page or a sheet, with its one-word value at the end beside the chevron. */
@Keep
public final class SettingsValuePreference extends Preference {

    @Nullable private CharSequence value;
    private boolean waiting;

    public SettingsValuePreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setPersistent(false);
    }

    public void setValue(@Nullable CharSequence value) {
        setValue(value, false);
    }

    /**
     * @param waiting the value is what the row waits for ("Needs a model"), not where it stands, and
     *                is drawn in the warning colour
     */
    public void setValue(@Nullable CharSequence value, boolean waiting) {
        if (TextUtils.equals(value, this.value) && waiting == this.waiting) return;
        this.value = value;
        this.waiting = waiting;
        notifyChanged();
    }

    @VisibleForTesting
    public boolean isWaiting() {
        return waiting;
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
        if (view == null) return;
        view.setText(value);
        // Set both ways: the list hands a row's views on to the next row.
        view.setTextColor(ContextCompat.getColorStateList(view.getContext(),
            waiting ? R.color.tai_chip_fg_warn : R.color.settings_row_summary));
    }
}
