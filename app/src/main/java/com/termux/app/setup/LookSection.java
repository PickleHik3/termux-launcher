package com.termux.app.setup;

import android.Manifest;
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
    /** The offer to read the wallpaper, under a Look that blurs it; null when it can be read. */
    @Nullable private FlowRows.Row mWallpaper;
    @Nullable private View mWallpaperSection;
    /** The offer was made in this flow: once allowed it stays, with its tick. */
    private boolean mWallpaperOffered;
    /** Android's box was shown once; a second tap goes to the app's page, as it may not return. */
    private boolean mWallpaperAsked;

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
            cell.setPadding(SetupUi.dp(context, 4), 0, SetupUi.dp(context, 4), 0);
            cell.setMinHeight(SetupUi.dp(context, 56));
            com.termux.app.editmode.ChipFit.apply(cell, 9, 13);
            cell.setClickable(true);
            cell.setFocusable(true);
            cell.setOnClickListener(view -> {
                if (id.equals(mPicked)) return;
                mPicked = id;
                // Worn as it is, so the miniature shows it; own values go when the flow finishes.
                if (looks != null) looks.wear(id);
                for (Map.Entry<String, TextView> entry : cells.entrySet())
                    SetupUi.dressChoice(entry.getValue(), entry.getKey().equals(id));
                syncWallpaperOffer();
            });
            SetupUi.dressChoice(cell, id.equals(mPicked));
            cells.put(id, cell);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (row.getChildCount() > 0) params.leftMargin = SetupUi.dp(context, 6);
            row.addView(cell, params);
        }
        page.addView(row, SetupUi.matchWrap(SetupUi.dp(context, 16)));
        addWallpaperOffer(context, page, actions);
        if (mWallpaper != null) state.setWallpaperOffered();
        FlowRows.body(page, context.getString(R.string.first_launch_look_foot), 14);
        return page;
    }

    /** Whether {@code id} blurs the wallpaper, so it needs its picture. Solid covers it. */
    static boolean blursWallpaper(@NonNull String id) {
        return !TrmxLooks.SOLID.equals(id);
    }

    private void addWallpaperOffer(@NonNull Context context, @NonNull LinearLayout page,
                                   @Nullable SetupState.Actions actions) {
        mWallpaper = null;
        mWallpaperSection = null;
        if (actions == null) return;
        mWallpaperOffered |= actions.wallpaperRefused();
        if (!mWallpaperOffered) return;
        LinearLayout section = FlowRows.section(page, 0);
        mWallpaperSection = section;
        mWallpaper = FlowRows.row(section, R.string.first_launch_look_wallpaper,
            R.string.first_launch_look_wallpaper_line);
        mWallpaper.withTick(false);
        mWallpaper.onTap(() -> {
            if (PermissionActions.wallpaperGranted(context)) return;
            boolean asked = mWallpaperAsked;
            mWallpaperAsked = true;
            PermissionActions.askRuntime(actions.activity(),
                Manifest.permission.READ_EXTERNAL_STORAGE,
                PermissionActions.REQUEST_CODE_WALLPAPER, asked);
        });
        syncWallpaperOffer();
    }

    private void syncWallpaperOffer() {
        FlowRows.Row row = mWallpaper;
        View section = mWallpaperSection;
        if (row == null || section == null) return;
        row.setTicked(PermissionActions.wallpaperGranted(row.root.getContext()));
        section.setVisibility(mPicked != null && blursWallpaper(mPicked) ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onResumed() {
        syncWallpaperOffer();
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
