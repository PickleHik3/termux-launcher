package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.XmlRes;

import com.termux.ai.TaiFunction;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.SettingsLayoutUtils;

/**
 * A feature's page under Settings › AI. Every one has the same shape: a line saying what the
 * feature is, "Runs on" ({@link TaiRunsOn}), then the feature's own settings. A page with nothing
 * else to do is its XML and the three answers below.
 */
public abstract class TaiFeaturePageFragment extends MaterialPreferenceFragment {
    @Nullable private TaiRunsOn runsOn;

    @NonNull
    protected abstract TaiFunction feature();

    @XmlRes
    protected abstract int xml();

    /** The page's title, which is the feature's row title on Settings › AI. */
    @StringRes
    protected abstract int titleRes();

    /** A few rows under plain headings: nothing to jump between. */
    @Override
    protected boolean wantsSectionChips() {
        return false;
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null) return;
        setPreferencesFromResource(xml(), rootKey);
        bind(context);
        SettingsLayoutUtils.applyScreenLayout(this);
        runsOn = new TaiRunsOn(this, feature(), this::refreshPage);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() != null) getActivity().setTitle(titleRes());
        refreshPage();
        if (runsOn != null) runsOn.refresh();
    }

    /** For a page that just showed the list again: what stands under it is worked out with it. */
    protected final void refreshRunsOn() {
        if (runsOn != null) runsOn.refresh();
    }

    private void refreshPage() {
        Context context = getContext();
        if (context != null && isAdded()) refresh(context);
    }

    /** Wires the page's own rows, once. */
    protected void bind(@NonNull Context context) {
    }

    /** Redraws the page's own rows from what is stored: on every resume, and after a change under "Runs on". */
    protected void refresh(@NonNull Context context) {
    }
}
