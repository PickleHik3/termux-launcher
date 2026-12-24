package com.termux.app.surfaces;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.fragments.settings.termux.AppearanceSettingsStore;
import com.termux.app.surfaces.rows.RowKit;
import com.termux.shared.termux.settings.preferences.LookGrid;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.ArrayList;
import java.util.List;

/**
 * Reset everything (appearance-cards overhaul §6): the glass and the colours back to what ships,
 * then one Look on Customization. Every look-grid cell on every element, page and page kind is
 * dropped, Contrast and Dynamic colour go back to their defaults (Accent is a grid cell), and the
 * Look applies as Customization's Presets row applies one. Layouts, the wallpaper, icon packs,
 * dock apps, terminal text and keyboard layouts are not touched. Mode lives in termux.properties
 * and is the caller's ({@link #NIGHT_MODE_DEFAULT}).
 */
public final class GlassReset {

    private GlassReset() {}

    /** Dynamic colour's key in the appearance settings. */
    static final String KEY_DYNAMIC_COLOUR = "terminal_dynamic_colors_enabled";

    /** What a Look tile's glass shows: its opacity over the backdrop, Clear to Solid. */
    private static final float[] LOOK_FILL = {0f, 0.3f, 0.5f, 0.92f};
    private static final float CUSTOM_FILL = 0.55f;

    /** The Mode the reset puts back. */
    public static final String NIGHT_MODE_DEFAULT = "system";

    /** The Look the nudge and the menu start on: Clear. */
    public static final int DEFAULT_STOP = 0;

    /**
     * Resets the glass and colours of {@code prefs}, then applies the Look at {@code stop}
     * (Clear, Mist, Tint, Solid).
     */
    public static void reset(@NonNull Context context, @NonNull TermuxAppSharedPreferences prefs,
                             int stop) {
        clearGrid(prefs.getSharedPreferences());
        prefs.setTerminalContrastLevel(TERMUX_APP.DEFAULT_VALUE_TERMINAL_CONTRAST_LEVEL);
        prefs.setAdaptiveLegibility(TERMUX_APP.DEFAULT_VALUE_ADAPTIVE_LEGIBILITY);
        if (AppearanceSettingsStore.getBoolean(context, KEY_DYNAMIC_COLOUR, false))
            AppearanceSettingsStore.putBoolean(context, KEY_DYNAMIC_COLOUR, false);
        SurfacePresets.Preset look = AppearanceLooks.presetForStop(
            SurfacePresets.presets(prefs), stop);
        if (look == null)
            look = AppearanceLooks.presetForStop(SurfacePresets.presets(prefs), DEFAULT_STOP);
        if (look != null)
            SurfacePresets.applyLook(prefs, look);
    }

    /** A Look tile's preview: glass at the stop's opacity over a tinted ground; Custom's tune. */
    @NonNull
    public static View lookPreview(@NonNull Context context, int stop) {
        boolean custom = AppearanceLooks.isCustomStop(stop);
        float fill = custom ? CUSTOM_FILL : LOOK_FILL[Math.max(0, Math.min(stop,
            LOOK_FILL.length - 1))];
        FrameLayout box = new FrameLayout(context);
        int radius = RowKit.dp(context, 8);
        GradientDrawable ground = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[] {RowKit.color(context, androidx.appcompat.R.attr.colorPrimary),
                RowKit.color(context, com.google.android.material.R.attr.colorTertiary)});
        ground.setCornerRadius(radius);
        box.setBackground(ground);
        View glass = new View(context);
        GradientDrawable pane = new GradientDrawable();
        int surface = RowKit.color(context, com.google.android.material.R.attr.colorSurface);
        pane.setColor((Math.round(fill * 255) << 24) | (surface & 0x00FFFFFF));
        pane.setCornerRadius(radius);
        glass.setBackground(pane);
        int inset = RowKit.dp(context, 4);
        FrameLayout.LayoutParams paneParams = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        paneParams.setMargins(inset, inset, inset, inset);
        box.addView(glass, paneParams);
        if (custom) {
            ImageView tune = new ImageView(context);
            tune.setImageResource(R.drawable.ic_ms_tune);
            tune.setImageTintList(ColorStateList.valueOf(RowKit.color(context,
                com.google.android.material.R.attr.colorOnSurface)));
            int size = RowKit.dp(context, 18);
            box.addView(tune, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        }
        return box;
    }

    /** Drops every look-grid cell from {@code store}, in one write. */
    static void clearGrid(@Nullable SharedPreferences store) {
        if (store == null) return;
        List<String> cells = new ArrayList<>();
        for (String key : store.getAll().keySet()) {
            if (LookGrid.parse(key) != null) cells.add(key);
        }
        if (cells.isEmpty()) return;
        SharedPreferences.Editor editor = store.edit();
        for (String key : cells) editor.remove(key);
        editor.commit();
    }
}
