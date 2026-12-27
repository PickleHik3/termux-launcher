package com.termux.app.fragments.settings;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;

import com.termux.R;

/** A line of text under a page's rows, outside every card; its summary is the text. */
@Keep
public final class SettingsFootnotePreference extends Preference {

    public SettingsFootnotePreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.preference_settings_footnote);
        setIconSpaceReserved(false);
        setSelectable(false);
        setPersistent(false);
    }
}
