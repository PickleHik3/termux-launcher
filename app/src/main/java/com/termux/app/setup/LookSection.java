package com.termux.app.setup;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxLooks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The flow's last step: pick a Look. It cannot be skipped. A tap wears the Look at once, so the
 * live launcher above the card shows it; the flow's finish then makes it the Look everywhere,
 * with every surface's own values and Global's corners, tint and grain back to what ships, so
 * everyone leaves the flow on a look the editor knows.
 */
final class LookSection implements SetupSection {

    @Nullable private String mPicked;

    @Override
    public int nameRes() {
        return R.string.first_launch_look_name;
    }

    @Override
    public boolean showsMiniature() {
        return true;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        SetupState.Actions actions = state.actions();
        TrmxLookStore looks = actions == null ? null : actions.looks();
        List<String> ids = shippedLooks(looks == null ? null : looks.lookIds());
        if (mPicked == null || !ids.contains(mPicked))
            mPicked = startLook(ids, looks == null ? null : looks.look());
        LinearLayout page = FlowRows.page(context);
        FlowRows.heading(page, R.string.first_launch_look_title, state.updater()
            ? R.string.first_launch_look_line_updater : R.string.first_launch_look_line);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Map<String, TextView> cells = new LinkedHashMap<>();
        for (String id : ids) {
            TextView cell = SetupUi.text(context, 13f, false, SetupUi.onSurface(page));
            cell.setText(lookName(context, id));
            cell.setGravity(Gravity.CENTER);
            cell.setSingleLine(true);
            cell.setMinHeight(SetupUi.dp(context, 56));
            androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(cell,
                9, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
            cell.setClickable(true);
            cell.setFocusable(true);
            cell.setOnClickListener(view -> {
                if (id.equals(mPicked)) return;
                mPicked = id;
                // Worn as it is, so the miniature shows it; own values go when the flow finishes.
                if (looks != null) looks.wear(id);
                for (Map.Entry<String, TextView> entry : cells.entrySet())
                    SetupUi.dressChoice(entry.getValue(), entry.getKey().equals(id));
            });
            SetupUi.dressChoice(cell, id.equals(mPicked));
            cells.put(id, cell);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (row.getChildCount() > 0) params.leftMargin = SetupUi.dp(context, 6);
            row.addView(cell, params);
        }
        page.addView(row, SetupUi.matchWrap(SetupUi.dp(context, 16)));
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
        state.setLookId(mPicked == null ? TrmxLooks.CLEAR : mPicked);
        return true;
    }

    /** The Looks the step offers: every shipped one, in filmstrip order. Custom is not a pick. */
    @NonNull
    static List<String> shippedLooks(@Nullable List<String> ids) {
        List<String> shipped = new ArrayList<>();
        if (ids != null) {
            for (String id : ids)
                if (!TrmxLookStore.CUSTOM.equals(id)) shipped.add(id);
        }
        if (shipped.isEmpty()) shipped.add(TrmxLooks.CLEAR);
        return shipped;
    }

    /** The Look the step starts on: the one worn now when it is a shipped Look, else the first. */
    @NonNull
    static String startLook(@NonNull List<String> shipped, @Nullable String worn) {
        return worn != null && shipped.contains(worn) ? worn : shipped.get(0);
    }

    @NonNull
    static String lookName(@NonNull Context context, @NonNull String id) {
        switch (id) {
            case TrmxLooks.CLEAR: return context.getString(R.string.termux_surface_preset_minimal);
            case TrmxLooks.FROSTED: return context.getString(R.string.termux_surface_preset_frost);
            case TrmxLooks.TINTED: return context.getString(R.string.termux_surface_preset_stock);
            case TrmxLooks.SOLID: return context.getString(R.string.termux_surface_preset_solid);
            case TrmxLooks.PRISM: return context.getString(R.string.edit_mode_look_prism);
            default: return id;
        }
    }
}
