package com.termux.app.setup;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.launcher.model.PinnedItem;

import java.util.List;

/**
 * Make it yours: the draft as it would look, and what it is made of, each a tap from the page that
 * changes it. Continue takes all of it as it stands.
 */
final class CustomizeSection implements SetupSection {

    @Override
    public int nameRes() {
        return R.string.first_launch_look_title;
    }

    @Override
    public boolean onWallpaper() {
        return true;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        LinearLayout page = FlowRows.page(context);
        SetupUi.headline(page, R.string.flow_customize_title, 38f);
        page.addView(new FlowPreview(context, state, FlowPreview.opensOn(state.useAs())),
            WelcomeSection.preview(context));
        addChoices(context, FlowRows.section(page, 0), state,
            FirstTimeSetupFacts.read(context, state.updater()));
        return page;
    }

    /** The four choices with what they are set to, each opening its page. Review shows the same. */
    static void addChoices(@NonNull Context context, @NonNull LinearLayout rows, @NonNull SetupState state,
                           @NonNull FirstTimeSetupPlan.Facts facts) {
        SetupState.Actions actions = state.actions();
        if (actions == null) return;
        FlowPicks picks = state.picks();
        FlowRows.choice(FlowRows.row(rows, R.string.first_launch_terminal_name, 0),
            TerminalSection.value(context, picks, facts), () -> actions.change(TerminalSection.class));
        FlowRows.choice(FlowRows.row(rows, R.string.first_launch_look_name, 0),
            LookSection.value(context, state), () -> actions.change(LookSection.class));
        if (FlowDock.holdsPins(context, state.useAs()))
            FlowRows.choice(FlowRows.row(rows, R.string.flow_dock_name, 0), pinned(context, picks.pins),
                () -> actions.change(DockSection.class));
        int extras = FirstTimeSetupSection.picked(picks);
        FlowRows.choice(FlowRows.row(rows, R.string.flow_extras_name, 0), extras == 0
            ? context.getString(R.string.flow_extras_none)
            : context.getResources().getQuantityString(R.plurals.flow_extras_count, extras, extras),
            () -> actions.change(FirstTimeSetupSection.class));
    }

    @NonNull
    private static String pinned(@NonNull Context context, @Nullable List<PinnedItem> pins) {
        int count = pins == null ? 0 : pins.size();
        return count == 0 ? context.getString(R.string.flow_dock_none)
            : context.getResources().getQuantityString(R.plurals.flow_dock_count, count, count);
    }
}
