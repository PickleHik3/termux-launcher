package com.termux.app.fragments.settings;

import android.content.Context;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.preference.PreferenceViewHolder;
import androidx.preference.SwitchPreferenceCompat;

/** {@link AppIconPreference} with a switch. */
public class AppSwitchPreference extends SwitchPreferenceCompat {

    public AppSwitchPreference(@NonNull Context context) {
        super(context);
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        View icon = holder.findViewById(android.R.id.icon);
        if (icon instanceof ImageView) ((ImageView) icon).setImageTintList(null);
    }
}
