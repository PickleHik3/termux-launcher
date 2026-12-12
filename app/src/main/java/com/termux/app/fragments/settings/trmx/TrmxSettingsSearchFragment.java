package com.termux.app.fragments.settings.trmx;

import android.content.Context;
import android.os.Bundle;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;

import com.termux.R;
import com.termux.app.fragments.settings.SettingsSearchPreference;

/**
 * Trmx's search from any page (the toolbar's search action): the field, focused, over Trmx's
 * tree. A hit replaces this page with where it lives.
 */
@Keep
public final class TrmxSettingsSearchFragment extends PreferenceFragmentCompat {

    /** Words the field starts with, as the Assistant's "No matching setting" link hands them over. */
    public static final String ARG_QUERY = "settings_search_query";

    @Nullable private TrmxSearchResults mResults;

    @Override
    public void onCreatePreferences(@Nullable Bundle savedInstanceState, @Nullable String rootKey) {
        Context context = getPreferenceManager().getContext();
        PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(context);
        SettingsSearchPreference search = new SettingsSearchPreference(context, null);
        search.setKey("settings_search");
        search.setPersistent(false);
        search.setTitle(R.string.trmx_settings_search_hint);
        search.requestFocusOnBind();
        screen.addPreference(search);
        setPreferenceScreen(screen);
        mResults = TrmxSearchResults.attach(this, search);
        Bundle arguments = getArguments();
        String query = arguments == null ? null : arguments.getString(ARG_QUERY);
        if (query != null && !query.trim().isEmpty()) search.setQuery(query.trim());
    }

    @Override
    public void onViewCreated(@NonNull android.view.View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        TrmxRowMenu.attach(this, () -> { });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() != null) getActivity().setTitle(R.string.trmx_settings_search_hint);
    }

    @Override
    public void onDestroyView() {
        if (mResults != null) mResults.onViewDestroyed();
        super.onDestroyView();
    }
}
