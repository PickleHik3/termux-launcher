package com.termux.app.setup;

import android.Manifest;
import android.content.Context;
import android.content.res.ColorStateList;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.TextViewCompat;

import com.google.android.material.slider.LabelFormatter;
import com.google.android.material.slider.Slider;
import com.termux.R;
import com.termux.app.fonts.FontCatalog;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxLooks;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Appearance: the Look and the wallpaper, which shows behind the page as it is picked. A pick is the draft's; the launcher wears it when the
 * flow ends, and a look nobody touched here stays as it is with everything set on it.
 */
final class LookSection implements SetupSection {

    /** The offer to read the phone's wallpaper, shown while a Look that blurs is over it and Android refuses. */
    @Nullable private FlowRows.Row mWallpaper;
    @Nullable private View mWallpaperSection;
    /** The Look the page shows as picked: the draft's, or the one worn. */
    @Nullable private String mShown;
    @Nullable private SetupState mState;
    /** Android's box was shown once; a second tap goes to the app's page, as it may not return. */
    private boolean mWallpaperAsked;

    @Override
    public int nameRes() {
        return R.string.first_launch_look_name;
    }

    @Override
    public boolean onWallpaper() {
        return true;
    }

    /** Seeds the Look once: Frosted on a fresh install, else the one there is. */
    static void seed(@NonNull SetupState state) {
        FlowPicks picks = state.picks();
        if (picks.lookSeeded) return;
        picks.lookSeeded = true;
        if (state.newHome()) picks.lookId = TrmxLooks.FROSTED;
    }

    /** The Look by name, as a choice reads. */
    @NonNull
    static String value(@NonNull Context context, @NonNull SetupState state) {
        String id = state.picks().lookId;
        TrmxLookStore looks = looks(state);
        if (id == null && looks != null) id = looks.look();
        return id == null || TrmxLookStore.CUSTOM.equals(id) ? context.getString(R.string.flow_look_own)
            : lookName(context, id);
    }

    @Nullable
    private static TrmxLookStore looks(@NonNull SetupState state) {
        SetupState.Actions actions = state.actions();
        return actions == null ? null : actions.looks();
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        SetupState.Actions actions = state.actions();
        TrmxLookStore looks = looks(state);
        FlowPicks picks = state.picks();
        List<String> ids = shippedLooks(looks == null ? null : looks.lookIds());
        mShown = picks.lookId != null ? picks.lookId : looks == null ? null : looks.look();
        LinearLayout page = FlowRows.page(context);
        SetupUi.headline(page, R.string.first_launch_look_name, 32f);
        TextView replaces = SetupUi.text(context, 13f, false, SetupUi.onSurfaceVariant(page));
        Map<String, LinearLayout> cells = new LinkedHashMap<>();
        // Three to a row: each picture large enough to tell one Look from the next.
        LinearLayout row = null;
        for (String id : ids) {
            if (row == null || row.getChildCount() == 3) {
                row = new LinearLayout(context);
                row.setBaselineAligned(false);
                com.termux.app.editmode.ChipFit.even(row, false);
                page.addView(row, SetupUi.matchWrap(SetupUi.dp(context, cells.isEmpty() ? 14 : 8)));
            }
            LinearLayout cell = new LinearLayout(context);
            cell.setOrientation(LinearLayout.VERTICAL);
            int pad = SetupUi.dp(context, 6);
            cell.setPadding(pad, pad, pad, pad);
            View swatch = new View(context);
            swatch.setBackground(new LookSwatch(swatch, TrmxLooks.shipped().find(id)));
            cell.addView(swatch, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                SetupUi.dp(context, 72)));
            TextView name = SetupUi.text(context, 13f, false, SetupUi.onSurface(page));
            name.setText(lookName(context, id));
            name.setGravity(Gravity.CENTER);
            name.setSingleLine(true);
            com.termux.app.editmode.ChipFit.apply(name, 9, 13);
            cell.addView(name, SetupUi.matchWrap(SetupUi.dp(context, 4)));
            cell.setFocusable(true);
            cell.setOnClickListener(view -> {
                if (id.equals(picks.lookId)) return;
                picks.lookId = id;
                mShown = id;
                for (Map.Entry<String, LinearLayout> entry : cells.entrySet())
                    dress(entry.getValue(), entry.getKey().equals(id));
                replaces.setVisibility(state.newHome() ? View.GONE : View.VISIBLE);
                syncWallpaperOffer();
            });
            dress(cell, id.equals(mShown));
            cells.put(id, cell);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (row.getChildCount() > 0) params.setMarginStart(SetupUi.dp(context, 8));
            row.addView(cell, params);
        }
        // A last row that is not full keeps its Looks the size of the others.
        while (row != null && row.getChildCount() < 3) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, 0, 1f);
            params.setMarginStart(SetupUi.dp(context, 8));
            row.addView(new android.widget.Space(context), params);
        }
        // Said once it is true: only a pick replaces a look someone made.
        replaces.setText(R.string.first_launch_look_line_updater);
        replaces.setVisibility(!state.newHome() && picks.lookId != null ? View.VISIBLE : View.GONE);
        page.addView(replaces, SetupUi.matchWrap(SetupUi.dp(context, 10)));
        FlowWallpaper.add(context, page, state, SetupUi.dp(context, 14), this::syncWallpaperOffer);
        addWallpaperOffer(context, page, state);
        FlowRows.body(page, context.getString(R.string.first_launch_look_foot), 14);
        return page;
    }

    private static void dress(@NonNull View cell, boolean chosen) {
        SetupUi.dressChoice(cell, chosen);
        SetupUi.asRadio(cell, chosen);
    }

    // ---- the wallpaper ------------------------------------------------------------------------

    /** Whether {@code id} blurs the wallpaper, so it needs its picture. Solid covers it. */
    static boolean blursWallpaper(@NonNull String id) {
        return !TrmxLooks.isOpaque(id);
    }

    private void addWallpaperOffer(@NonNull Context context, @NonNull LinearLayout page,
                                   @NonNull SetupState state) {
        mState = state;
        mWallpaper = null;
        mWallpaperSection = null;
        SetupState.Actions actions = state.actions();
        if (actions == null) return;
        LinearLayout section = FlowRows.section(page, 0);
        mWallpaperSection = section;
        mWallpaper = FlowRows.row(section, R.string.first_launch_look_wallpaper,
            R.string.first_launch_look_wallpaper_line);
        mWallpaper.withTick(false);
        mWallpaper.opens(() -> {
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
        SetupState state = mState;
        if (row == null || section == null || state == null || state.actions() == null) return;
        FlowPicks picks = state.picks();
        row.setTicked(PermissionActions.wallpaperGranted(row.root.getContext()));
        // Once offered in this flow it stays, with its tick when allowed.
        boolean offers = mShown != null && blursWallpaper(mShown) && FlowWallpaper.isPhones(picks)
            && (picks.wallpaperOffered || state.actions().wallpaperRefused());
        if (offers) picks.wallpaperOffered = true;
        section.setVisibility(offers ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onResumed() {
        syncWallpaperOffer();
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
