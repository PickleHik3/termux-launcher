package com.termux.app.fragments.settings.termux;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.ai.TaiFunction;

/** Settings › AI › App categories: what sorts the app drawer into categories. */
@Keep
public class AppCategoriesAiPreferencesFragment extends TaiFeaturePageFragment {
    @NonNull
    @Override
    protected TaiFunction feature() {
        return TaiFunction.APP_CATEGORIES;
    }

    @Override
    protected int xml() {
        return R.xml.tai_app_categories_preferences;
    }

    @Override
    protected int titleRes() {
        return R.string.tai_fn_name_app_categories;
    }
}
