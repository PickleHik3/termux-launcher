package com.termux.app.setup;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.surfaces.AppearanceLooks;
import com.termux.app.surfaces.GlassReset;
import com.termux.app.surfaces.rows.PreviewTilesRow;

import java.util.ArrayList;
import java.util.List;

/**
 * The flow's last step: pick a Look. It cannot be skipped. The pick is held in the state; the
 * flow's finish puts the glass and colours back to what ships and applies it ({@link GlassReset}),
 * so everyone leaves the flow on a Look the Appearance editor knows.
 */
final class LookSection implements SetupSection {

    private int mPicked = -1;

    @Override
    public int nameRes() {
        return R.string.first_launch_look_name;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        if (mPicked < 0) mPicked = startStop(state.detected().tier);
        LinearLayout page = FlowRows.page(context);
        FlowRows.heading(page, R.string.first_launch_look_title, state.updater()
            ? R.string.first_launch_look_line_updater : R.string.first_launch_look_line);
        List<PreviewTilesRow.Tile> tiles = new ArrayList<>();
        for (int stop = 0; stop < AppearanceLooks.CUSTOM_STOP; stop++)
            tiles.add(new PreviewTilesRow.Tile(lookName(context, stop),
                GlassReset.lookPreview(context, stop)));
        PreviewTilesRow[] row = new PreviewTilesRow[1];
        row[0] = PreviewTilesRow.build(context, tiles, mPicked, index -> {
            mPicked = index;
            row[0].select(index);
        });
        page.addView(row[0].root, SetupUi.matchWrap(SetupUi.dp(context, 16)));
        FlowRows.body(page, context.getString(R.string.first_launch_look_foot), 14);
        return page;
    }

    @Override
    public boolean canSkip() {
        return false;
    }

    @Override
    public int continueRes() {
        return R.string.first_launch_look_apply;
    }

    @Override
    public boolean onContinue(@NonNull SetupState state) {
        state.setLookStop(Math.max(0, mPicked));
        return true;
    }

    /** The Look the step starts on: Clear, or a lighter one on a phone that would struggle. */
    static int startStop(@NonNull DeviceTier.Tier tier) {
        if (tier == DeviceTier.Tier.LOW) return AppearanceLooks.stopForPresetId(SetupState.LOOK_SOLID);
        if (tier == DeviceTier.Tier.MID) return AppearanceLooks.stopForPresetId(SetupState.LOOK_MIST);
        return GlassReset.DEFAULT_STOP;
    }

    @NonNull
    static String lookName(@NonNull Context context, int stop) {
        String id = AppearanceLooks.presetIdForStop(stop);
        if ("frost".equals(id)) return context.getString(R.string.termux_surface_preset_frost);
        if ("stock".equals(id)) return context.getString(R.string.termux_surface_preset_stock);
        if ("solid".equals(id)) return context.getString(R.string.termux_surface_preset_solid);
        if ("liquid".equals(id)) return context.getString(R.string.termux_surface_preset_liquid);
        return context.getString(R.string.termux_surface_preset_minimal);
    }
}
