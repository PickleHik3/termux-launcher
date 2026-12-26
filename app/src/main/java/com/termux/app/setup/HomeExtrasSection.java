package com.termux.app.setup;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import com.termux.R;

/** Home extras: what Home can do once Android allows it. A layout without a Home page has none. */
final class HomeExtrasSection implements SetupSection {

    @NonNull private final AccessRows mAccess = new AccessRows();

    @Override
    public int nameRes() {
        return R.string.flow_extras_name;
    }

    /** How many are on, as a choice reads. */
    @NonNull
    static String value(@NonNull Context context, @NonNull SetupState state) {
        int on = HomeSleep.on(context, state.picks()) ? 1 : 0;
        for (PermissionRows.Id id : AccessRows.home(context, state.useAs()))
            if (AccessRows.granted(context, id)) on++;
        return on == 0 ? context.getString(R.string.flow_extras_none)
            : context.getResources().getQuantityString(R.plurals.flow_extras_count, on, on);
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        mAccess.begin(state);
        FlowPicks picks = state.picks();
        LinearLayout page = FlowRows.page(context);
        FlowRows.heading(page, R.string.flow_extras_name, R.string.flow_extras_line);
        LinearLayout rows = FlowRows.section(page, 0);
        FlowRows.Row sleep = FlowRows.row(rows, R.string.flow_extras_sleep, R.string.flow_extras_sleep_line);
        sleep.withSwitch(HomeSleep.on(context, picks), (button, on) -> picks.doubleTapSleep = on);
        sleep.onTap(() -> {
            if (sleep.toggle != null) sleep.toggle.toggle();
        });
        for (PermissionRows.Id id : AccessRows.home(context, state.useAs())) mAccess.add(context, rows, id);
        return page;
    }

    @Override
    public void onResumed() {
        mAccess.refresh();
    }
}
