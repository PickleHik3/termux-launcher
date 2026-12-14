package com.termux.app.fragments.settings;

import android.content.Context;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

/**
 * A row that leads with an app's own icon in its own colours: the settings rows tint their icon
 * as a glyph, which turns a colour icon into a flat shape. Its class gives it view holders of its
 * own, so clearing the tint here never reaches a glyph row.
 */
public class AppIconPreference extends Preference {

    public AppIconPreference(@NonNull Context context) {
        super(context);
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        View icon = holder.findViewById(android.R.id.icon);
        if (icon instanceof ImageView) ((ImageView) icon).setImageTintList(null);
    }
}
