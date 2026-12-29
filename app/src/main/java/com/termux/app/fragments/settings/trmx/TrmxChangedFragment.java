package com.termux.app.fragments.settings.trmx;

import android.content.Context;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import androidx.preference.PreferenceViewHolder;

import com.termux.R;
import com.termux.app.fragments.settings.SettingsLayoutUtils;

import java.util.List;

/**
 * The Changed filter: every setting of Trmx's Settings that differs from its default, with its
 * value and default, a Reset beside each, and the row's menu on a hold. A tap opens the setting
 * where it lives.
 */
@Keep
public final class TrmxChangedFragment extends PreferenceFragmentCompat {

    private static final String KEY_LIST = "terl_changed";

    @Override
    public void onCreatePreferences(@Nullable Bundle savedInstanceState, @Nullable String rootKey) {
        build();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        TrmxRowMenu.attach(this, this::build);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() != null) getActivity().setTitle(R.string.trmx_settings_changed_row_title);
        build();
    }

    void build() {
        Context context = getPreferenceManager().getContext();
        PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(context);
        List<TrmxChanged.Setting> changed = TrmxChanged.changed(TrmxSettings.registry(context),
            id -> TrmxSettings.shows(context, id));
        PreferenceCategory list = new PreferenceCategory(context);
        list.setKey(KEY_LIST);
        list.setPersistent(false);
        list.setTitle(changed.isEmpty() ? context.getString(R.string.trmx_settings_changed_none)
            : context.getResources().getQuantityString(R.plurals.trmx_settings_changed_count,
                changed.size(), changed.size()));
        screen.addPreference(list);
        for (TrmxChanged.Setting setting : changed) {
            list.addPreference(new Row(context, setting, this::build));
        }
        setPreferenceScreen(screen);
        SettingsLayoutUtils.applyScreenLayout(this);
    }

    /** One changed setting: its value and default, Reset at its end. */
    static final class Row extends Preference {
        @NonNull private final String mId;
        @NonNull private final Runnable mAfterReset;

        Row(@NonNull Context context, @NonNull TrmxChanged.Setting setting, @NonNull Runnable afterReset) {
            super(context);
            mId = setting.declaration.id;
            mAfterReset = afterReset;
            setKey(mId);
            setPersistent(false);
            setTitle(TrmxSettingWords.name(context, setting.declaration));
            setSummary(context.getString(R.string.trmx_settings_changed_value,
                TrmxSettings.label(context, setting.declaration, setting.value),
                TrmxSettings.label(context, setting.declaration, setting.declaration.defaultValue())));
            super.setWidgetLayoutResource(R.layout.preference_widget_trmx_reset);
            TrmxSettingsTree.Item item = TrmxSettingsTree.setting(mId);
            setOnPreferenceClickListener(row -> {
                if (item != null && getContext() instanceof androidx.fragment.app.FragmentActivity) {
                    androidx.fragment.app.FragmentActivity activity =
                        (androidx.fragment.app.FragmentActivity) getContext();
                    // A setting whose row is on one of its group's older pages opens there.
                    if (item.page != null) TrmxSettingsNavigator.openPage(activity, item.page, TrmxSettingsTree.rowKey(item));
                    else TrmxSettingsNavigator.openGroup(activity, item.group, mId);
                }
                return true;
            });
        }

        /** Settings' row styling gives every row a chevron; this row's end is its Reset. */
        @Override
        public void setWidgetLayoutResource(int widgetLayoutResId) {
            // Kept: preference_widget_terl_reset.
        }

        @Override
        public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
            super.onBindViewHolder(holder);
            // The button's 48dp holds the glyph's own air: the glyph stands in the chevrons' column.
            View row = holder.itemView;
            row.setPaddingRelative(row.getPaddingStart(), row.getPaddingTop(),
                row.getResources().getDimensionPixelSize(R.dimen.settings_space_xs), row.getPaddingBottom());
            View reset = holder.findViewById(R.id.trmx_settings_reset);
            if (reset != null) reset.setOnClickListener(button -> {
                if (TrmxSettings.reset(button.getContext(), mId)) mAfterReset.run();
            });
        }
    }
}
