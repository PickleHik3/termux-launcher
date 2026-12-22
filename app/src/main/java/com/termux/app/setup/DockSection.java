package com.termux.app.setup;

import android.content.Context;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedItem;

import java.util.ArrayList;
import java.util.List;

/**
 * The Dock's pinned apps, in their order, and on a new Home its clock. Every pin can go; none at
 * all is a Dock too.
 */
final class DockSection implements SetupSection {

    @Nullable private LinearLayout mList;
    @Nullable private FlowPreview mPreview;
    @Nullable private android.app.Dialog mApps;

    @Override
    public int nameRes() {
        return R.string.flow_dock_name;
    }

    @Override
    public boolean onWallpaper() {
        return true;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        FlowPicks picks = state.picks();
        LinearLayout page = FlowRows.page(context);
        SetupUi.headline(page, R.string.flow_dock_name, 32f);
        FlowPreview preview = new FlowPreview(context, state, state.useAs().showsHomePage()
            ? FlowPreview.Place.HOME : FlowPreview.Place.WORKSPACE);
        mPreview = preview;
        // As tall as it needs: filling the page, it would push the rows down under the finger as the
        // list gets shorter.
        page.addView(preview, SetupUi.matchWrap(SetupUi.dp(context, 16)));
        // Someone's own Home is theirs to arrange there; only a new one starts with the clock.
        if (state.newHome() && state.useAs().showsHomePage()) {
            FlowRows.Row clock = FlowRows.row(FlowRows.section(page, 0), R.string.flow_dock_clock,
                R.string.flow_dock_clock_line);
            clock.withSwitch(picks.homeClock, (button, on) -> {
                picks.homeClock = on;
                preview.refresh();
            });
            clock.onTap(() -> {
                if (clock.toggle != null) clock.toggle.toggle();
            });
        }
        LinearLayout list = FlowRows.section(page, R.string.flow_dock_pinned);
        mList = list;
        fill(context, state);
        FlowRows.body(page, context.getString(R.string.flow_dock_foot), 14);
        return page;
    }

    private void fill(@NonNull Context context, @NonNull SetupState state) {
        LinearLayout list = mList;
        List<PinnedItem> pins = state.picks().pins;
        if (list == null || pins == null) return;
        FlowPins.show(context, pins, shown -> {
            // Another change, or another page, came first.
            if (mList != list || state.picks().pins != pins) return;
            list.removeAllViews();
            for (int i = 0; i < shown.size(); i++) addPin(context, list, state, shown.get(i), i, shown.size());
            FlowRows.row(list, R.string.flow_dock_add, 0).onTap(() -> pickApp(context, state));
        });
    }

    private void addPin(@NonNull Context context, @NonNull LinearLayout list, @NonNull SetupState state,
                        @NonNull FlowPins.Shown pin, int at, int count) {
        FlowRows.Row row = FlowRows.row(list, pin.label, null);
        row.title.setSingleLine(true);
        row.title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        ImageView icon = new ImageView(context);
        pin.into(icon, SetupUi.onSurface(list));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(SetupUi.dp(context, 32),
            SetupUi.dp(context, 32));
        params.setMarginEnd(SetupUi.dp(context, 12));
        row.head.addView(icon, 0, params);
        FlowPicks picks = state.picks();
        button(context, row, R.drawable.ic_rl_arrow_up, R.string.flow_dock_earlier, pin, at > 0,
            () -> changed(context, state, FlowPins.move(picks, at, -1)));
        button(context, row, R.drawable.ic_rl_arrow_down, R.string.flow_dock_later, pin, at < count - 1,
            () -> changed(context, state, FlowPins.move(picks, at, 1)));
        button(context, row, R.drawable.ic_symbol_close, R.string.flow_dock_remove, pin, true, () -> {
            FlowPins.remove(picks, at);
            changed(context, state, true);
        });
    }

    private static void button(@NonNull Context context, @NonNull FlowRows.Row row, @DrawableRes int glyph,
                               @StringRes int words, @NonNull FlowPins.Shown pin, boolean enabled,
                               @NonNull Runnable tap) {
        ImageButton button = new ImageButton(context);
        button.setImageResource(glyph);
        button.setColorFilter(SetupUi.onSurfaceVariant(row.root));
        button.setBackgroundResource(SetupFlowView.selectable(context));
        button.setContentDescription(context.getString(words, pin.label));
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : 0.3f);
        button.setOnClickListener(view -> tap.run());
        row.end.addView(button, new LinearLayout.LayoutParams(SetupUi.dp(context, 48), SetupUi.dp(context, 48)));
    }

    private void changed(@NonNull Context context, @NonNull SetupState state, boolean moved) {
        if (!moved) return;
        fill(context, state);
        if (mPreview != null) mPreview.refresh();
    }

    private void pickApp(@NonNull Context context, @NonNull SetupState state) {
        FlowPins.apps(context, all -> {
            List<PinnedItem> pins = state.picks().pins;
            if (mList == null || pins == null || !mList.isAttachedToWindow()) return;
            List<LauncherAppEntry> free = new ArrayList<>();
            List<String> names = new ArrayList<>();
            for (LauncherAppEntry app : all) {
                if (FlowPins.holds(pins, app.appRef)) continue;
                free.add(app);
                names.add(app.label);
            }
            mApps = new MaterialAlertDialogBuilder(context).setTitle(R.string.flow_dock_add)
                .setAdapter(new ArrayAdapter<>(context, android.R.layout.simple_list_item_1, names),
                    (dialog, which) -> {
                        FlowPins.add(state.picks(), free.get(which).appRef);
                        changed(context, state, true);
                    })
                .setNegativeButton(android.R.string.cancel, null).show();
        });
    }

    @Override
    public void onHidden() {
        mList = null;
        mPreview = null;
        if (mApps != null) mApps.dismiss();
        mApps = null;
    }
}
