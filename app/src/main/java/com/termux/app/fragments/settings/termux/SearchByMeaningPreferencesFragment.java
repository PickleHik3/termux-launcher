package com.termux.app.fragments.settings.termux;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.ai.TaiFunction;

/** Settings › AI › Search by meaning: the model the Assistant finds settings with. */
@Keep
public class SearchByMeaningPreferencesFragment extends TaiFeaturePageFragment {
    @NonNull
    @Override
    protected TaiFunction feature() {
        return TaiFunction.EMBEDDINGS;
    }

    @Override
    protected int xml() {
        return R.xml.tai_search_by_meaning_preferences;
    }

    @Override
    protected int titleRes() {
        return R.string.tai_fn_name_embeddings;
    }
}
