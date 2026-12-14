package com.termux.app.setup;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import com.termux.R;

/** Placeholder for the card; its owner replaces this file. */
final class PermissionsSection implements SetupSection {

    @Override
    public int nameRes() {
        return R.string.first_launch_permissions_name;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        LinearLayout page = FlowRows.page(context);
        FlowRows.heading(page, R.string.first_launch_permissions_name, 0);
        return page;
    }
}
