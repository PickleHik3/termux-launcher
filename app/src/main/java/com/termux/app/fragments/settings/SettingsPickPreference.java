package com.termux.app.fragments.settings;

import android.content.Context;
import android.view.View;
import android.widget.RadioButton;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.termux.R;

/**
 * One choice of a list that stands on the page itself: a tick stands before the one in use, and a
 * tap picks another. A choice of two or three short words is a {@link SegmentedPillPreference}; a
 * longer list that needs no explaining is a list row with its dialog. This is for the list whose
 * choices each need a line saying what they are (the models a feature can run on).
 *
 * <p>{@link #asLink} makes the row one that opens a page from the same list ("Add a model"): no
 * tick, a chevron, and its title in line with the choices.
 */
public final class SettingsPickPreference extends Preference {
    private boolean picked;
    private boolean link;

    public SettingsPickPreference(@NonNull Context context) {
        super(context);
        setLayoutResource(R.layout.preference_settings_pick_row);
        setPersistent(false);
        setIconSpaceReserved(false);
    }

    /** Whether this is the choice in use. */
    public void setPicked(boolean picked) {
        if (this.picked == picked) return;
        this.picked = picked;
        notifyChanged();
    }

    @VisibleForTesting
    public boolean isPicked() {
        return picked;
    }

    /** The row opens a page; it is not one of the choices. */
    @NonNull
    public SettingsPickPreference asLink() {
        link = true;
        setWidgetLayoutResource(R.layout.preference_widget_chevron);
        return this;
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        View tick = holder.findViewById(R.id.settings_pick_tick);
        if (tick != null) tick.setVisibility(picked && !link ? View.VISIBLE : View.INVISIBLE);
        final boolean choice = !link;
        final boolean checked = picked;
        // A screen reader hears a choice as one of a set, and which one is in use.
        ViewCompat.setAccessibilityDelegate(holder.itemView, new AccessibilityDelegateCompat() {
            @Override
            public void onInitializeAccessibilityNodeInfo(@NonNull View host, @NonNull AccessibilityNodeInfoCompat info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                if (!choice) return;
                info.setClassName(RadioButton.class.getName());
                info.setCheckable(true);
                info.setChecked(checked);
            }
        });
    }
}
