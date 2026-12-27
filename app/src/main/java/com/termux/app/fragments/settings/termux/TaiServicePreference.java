package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.termux.R;
import com.termux.ai.TaiRemotePresets;
import com.termux.app.fragments.settings.SettingsSectionChips;

/** Online model: one chip per service, and the shown one's plan in a line under them. */
@Keep
public final class TaiServicePreference extends Preference {

    /** Told when another service is tapped. */
    public interface Listener {
        void onServicePicked(@NonNull TaiRemotePresets.Preset service);
    }

    @NonNull private TaiRemotePresets.Preset shown = TaiRemotePresets.ALL.get(0);
    @Nullable private CharSequence note;
    @Nullable private Listener listener;

    public TaiServicePreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.preference_tai_remote_service);
        setIconSpaceReserved(false);
        setSelectable(false);
        setPersistent(false);
    }

    void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    void show(@NonNull TaiRemotePresets.Preset service, @Nullable CharSequence note) {
        if (service == shown && android.text.TextUtils.equals(note, this.note)) return;
        shown = service;
        this.note = note;
        notifyChanged();
    }

    /** The service's name as its chip has it. */
    @NonNull
    static CharSequence label(@NonNull Context context, @NonNull TaiRemotePresets.Preset service) {
        return service.isCustom() ? context.getString(R.string.tai_remote_provider_custom) : service.displayName;
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        ChipGroup group = (ChipGroup) holder.findViewById(R.id.tai_remote_service_chips);
        if (group.getChildCount() == 0) {
            for (TaiRemotePresets.Preset service : TaiRemotePresets.ALL) {
                Chip chip = SettingsSectionChips.createChip(group, label(getContext(), service), false, () -> {
                    if (service != shown && listener != null) listener.onServicePicked(service);
                });
                chip.setTag(service);
                group.addView(chip);
            }
        }
        Chip chip = group.findViewWithTag(shown);
        if (chip != null) group.check(chip.getId());
        TextView text = (TextView) holder.findViewById(R.id.tai_remote_service_note);
        text.setText(note);
        text.setVisibility(note == null ? View.GONE : View.VISIBLE);
    }
}
