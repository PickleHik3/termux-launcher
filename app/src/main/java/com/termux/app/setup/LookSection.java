package com.termux.app.setup;

import android.Manifest;
import android.content.Context;
import android.content.res.ColorStateList;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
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
import com.termux.app.fonts.TerminalSampleView;
import com.termux.app.launcher.popup.PopupGlass;
import com.termux.app.launcher.popup.PopupGlassPolicy;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxLooks;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pick a Look, and the terminal's font and text size with it. A sample terminal at its real size
 * stands over the real Dock, both on the Look tapped. It cannot be skipped. A tap wears the Look at once, so the
 * live launcher above the card shows it; the flow's finish then makes it the Look everywhere,
 * with every surface's own values and Global's corners, tint and grain back to what ships, so
 * everyone leaves the flow on a look the editor knows.
 */
final class LookSection implements SetupSection {

    @Nullable private String mPicked;
    @Nullable private FrameLayout mStage;
    @Nullable private TerminalSampleView mSample;
    @Nullable private TextView mFontNote;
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
        state.picks().lookId = mPicked;
        LinearLayout page = FlowRows.page(context);
        FlowRows.heading(page, R.string.first_launch_look_title, state.updater()
            ? R.string.first_launch_look_line_updater : R.string.first_launch_look_line);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        // A name on two lines, or shrunk to fit, must not push its button out of the row.
        row.setBaselineAligned(false);
        TextView minimal = SetupUi.text(context, 13f, false, SetupUi.onSurfaceVariant(page));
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
                state.picks().lookId = id;
                // Worn as it is, so the miniature shows it; own values go when the flow finishes.
                if (looks != null) looks.wear(id);
                for (Map.Entry<String, TextView> entry : cells.entrySet())
                    SetupUi.dressChoice(entry.getValue(), entry.getKey().equals(id));
                minimal.setVisibility(TrmxLooks.MINIMAL.equals(id) ? View.VISIBLE : View.GONE);
                syncWallpaperOffer();
                dressStage();
            });
            SetupUi.dressChoice(cell, id.equals(mPicked));
            cells.put(id, cell);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (row.getChildCount() > 0) params.leftMargin = SetupUi.dp(context, 6);
            row.addView(cell, params);
        }
        page.addView(row, SetupUi.matchWrap(SetupUi.dp(context, 16)));
        // The launcher behind the sheet stands on Home, where Minimal looks like Solid.
        minimal.setText(R.string.first_launch_look_minimal_line);
        minimal.setVisibility(TrmxLooks.MINIMAL.equals(mPicked) ? View.VISIBLE : View.GONE);
        page.addView(minimal, SetupUi.matchWrap(SetupUi.dp(context, 10)));
        addText(context, page, state);
        addWallpaperOffer(context, page, actions);
        if (mWallpaper != null) state.picks().wallpaperOffered = true;
        if (actions != null)
            FlowRows.row(FlowRows.section(page, 0), R.string.first_launch_look_picture,
                R.string.first_launch_look_picture_line).onTap(actions::pickWallpaper);
        FlowRows.body(page, context.getString(R.string.first_launch_look_foot), 14);
        return page;
    }

    // ---- the terminal's text ------------------------------------------------------------------

    /** The text size control's ends here; Settings goes further both ways. */
    private static final int TEXT_MIN_DP = 8;
    private static final int TEXT_MAX_DP = 32;

    /** Seeds the font and size once, then shows them side by side, one under the other in large text. */
    private void addText(@NonNull Context context, @NonNull LinearLayout page, @NonNull SetupState state) {
        FlowPicks picks = state.picks();
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        float density = context.getResources().getDisplayMetrics().density;
        int nowDp = prefs == null ? FirstFont.FRESH_SIZE_DP : Math.round(prefs.getFontSize() / density);
        if (!picks.textSeeded) {
            picks.textSeeded = true;
            picks.textDp = state.updater() ? nowDp : FirstFont.FRESH_SIZE_DP;
            picks.font = FirstFont.KEEP;
            if (!state.updater())
                for (FontCatalog.Family family : FirstFont.offered(context))
                    if (FirstFont.FRESH.equals(family.id)) picks.font = family.id;
        }
        LinearLayout pair = new LinearLayout(context);
        boolean beside = context.getResources().getConfiguration().fontScale < 1.3f;
        pair.setOrientation(beside ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);

        LinearLayout font = cell(context, pair, R.string.first_launch_look_font, beside);
        TextView name = SetupUi.text(context, 16f, false, SetupUi.onSurface(page));
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.setMinHeight(SetupUi.dp(context, 48));
        name.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_editor_expand_more, 0);
        TextViewCompat.setCompoundDrawableTintList(name,
            ColorStateList.valueOf(SetupUi.onSurfaceVariant(page)));
        name.setOnClickListener(view -> pickFont(view, picks, () -> showFont(context, name, picks)));
        font.addView(name, SetupUi.matchWrap(0));
        mFontNote = SetupUi.text(context, 12.5f, false, SetupUi.onSurfaceVariant(page));

        LinearLayout size = cell(context, pair, R.string.first_launch_look_text_size, beside);
        TextView value = (TextView) size.getChildAt(0);
        Slider slider = new Slider(context);
        slider.setValueFrom(Math.min(TEXT_MIN_DP, picks.textDp));
        slider.setValueTo(Math.max(TEXT_MAX_DP, picks.textDp));
        slider.setStepSize(1f);
        slider.setTickVisible(false);
        slider.setLabelBehavior(LabelFormatter.LABEL_GONE);
        slider.setValue(picks.textDp);
        slider.setContentDescription(context.getString(R.string.first_launch_look_text_size));
        Runnable showSize = () -> {
            value.setText(context.getString(R.string.first_launch_look_text_size_value, picks.textDp));
            if (mSample != null) mSample.setTerminalSize(Math.round(picks.textDp * density));
        };
        slider.addOnChangeListener((view, to, fromUser) -> {
            picks.textDp = Math.round(to);
            showSize.run();
        });
        size.addView(slider, SetupUi.matchWrap(0));
        page.addView(pair, SetupUi.matchWrap(SetupUi.dp(context, 16)));
        page.addView(mFontNote, SetupUi.matchWrap(SetupUi.dp(context, 4)));
        showSize.run();
        showFont(context, name, picks);
    }

    @NonNull
    private static LinearLayout cell(@NonNull Context context, @NonNull LinearLayout pair, int titleRes,
                                     boolean beside) {
        LinearLayout cell = new LinearLayout(context);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.addView(SetupUi.text(context, 13f, false, SetupUi.onSurfaceVariant(pair)), SetupUi.matchWrap(0));
        ((TextView) cell.getChildAt(0)).setText(titleRes);
        LinearLayout.LayoutParams params = beside
            ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            : SetupUi.matchWrap(pair.getChildCount() > 0 ? SetupUi.dp(context, 8) : 0);
        if (beside && pair.getChildCount() > 0) params.setMarginStart(SetupUi.dp(context, 16));
        pair.addView(cell, params);
        return cell;
    }

    private static void pickFont(@NonNull View anchor, @NonNull FlowPicks picks, @NonNull Runnable picked) {
        Context context = anchor.getContext();
        List<FontCatalog.Family> offered = FirstFont.offered(context);
        PopupMenu menu = new PopupMenu(context, anchor);
        menu.getMenu().add(0, 0, 0, nowName(context));
        for (int i = 0; i < offered.size(); i++) menu.getMenu().add(0, i + 1, i + 1, offered.get(i).displayName);
        menu.setOnMenuItemClickListener(item -> {
            int at = item.getItemId() - 1;
            picks.font = at < 0 ? FirstFont.KEEP : offered.get(at).id;
            picked.run();
            return true;
        });
        menu.show();
    }

    /** The font there is now, by the name the user knows it by. */
    @NonNull
    static String nowName(@NonNull Context context) {
        FontCatalog.Family inUse = FirstFont.inUse(context);
        if (inUse != null) return inUse.displayName;
        return context.getString(FirstFont.isAndroids() ? R.string.first_launch_look_font_android
            : R.string.first_launch_look_font_now);
    }

    @Nullable
    static FontCatalog.Family picked(@NonNull Context context, @NonNull FlowPicks picks) {
        for (FontCatalog.Family family : FirstFont.offered(context))
            if (family.id.equals(picks.font)) return family;
        return null;
    }

    private void showFont(@NonNull Context context, @NonNull TextView name, @NonNull FlowPicks picks) {
        FontCatalog.Family family = picked(context, picks);
        name.setText(family == null ? nowName(context) : family.displayName);
        boolean here = family == null || FirstFont.isInstalled(family);
        if (mFontNote != null) {
            mFontNote.setVisibility(here ? View.GONE : View.VISIBLE);
            if (!here) mFontNote.setText(context.getString(R.string.first_launch_look_font_download,
                Formatter.formatShortFileSize(context, family.downloadBytes)));
        }
        if (mSample != null) FirstFont.show(mSample, family);
    }

    /** The size to store in px, or 0 when it is the one there is. */
    static int textPx(@NonNull Context context, @NonNull FlowPicks picks) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        float density = context.getResources().getDisplayMetrics().density;
        if (prefs == null || picks.textDp <= 0 || picks.textDp == Math.round(prefs.getFontSize() / density))
            return 0;
        return Math.max(prefs.getMinFontSize(), Math.min(prefs.getMaxFontSize(),
            Math.round(picks.textDp * density)));
    }

    // ---- the sample terminal ------------------------------------------------------------------

    /** A terminal's words at their real size, over the real Dock. */
    @NonNull
    @Override
    public View createStage(@NonNull Context context, @NonNull SetupState state) {
        FrameLayout stage = new FrameLayout(context);
        TerminalSampleView sample = new TerminalSampleView(context);
        sample.setTextColor(SetupUi.onSurface(stage));
        int pad = SetupUi.dp(context, 16);
        sample.setPadding(pad, pad, pad, pad);
        mSample = sample;
        mStage = stage;
        FlowPicks picks = state.picks();
        FirstFont.show(sample, picked(context, picks));
        sample.setTerminalSize(Math.round(picks.textDp * context.getResources().getDisplayMetrics().density));
        stage.addView(sample, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        // The glass finds the picture behind it through the window.
        stage.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View view) {
                view.post(LookSection.this::dressStage);
            }

            @Override public void onViewDetachedFromWindow(@NonNull View view) { }
        });
        return stage;
    }

    /** Puts the sample on the glass of the Look worn now, made afresh as a popup's is. */
    private void dressStage() {
        FrameLayout stage = mStage;
        TerminalSampleView sample = mSample;
        if (stage == null || sample == null || !stage.isAttachedToWindow()) return;
        Context context = stage.getContext();
        PopupGlass.Look look = PopupGlass.trmxLook(context, SetupUi.surface(stage));
        if (look == null) return;
        FrameLayout glass = new PopupGlass(context, stage, look, PopupGlassPolicy.kind(true, look.blurDp)).root();
        if (sample.getParent() instanceof ViewGroup) ((ViewGroup) sample.getParent()).removeView(sample);
        stage.removeAllViews();
        glass.addView(sample, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        stage.addView(glass, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
    }

    @Override
    public void onHidden() {
        mStage = null;
        mSample = null;
    }

    /** Whether {@code id} blurs the wallpaper, so it needs its picture. Solid covers it. */
    static boolean blursWallpaper(@NonNull String id) {
        return !TrmxLooks.isOpaque(id);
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

    /** The Looks the step offers: every shipped one, in filmstrip order. Custom is not a pick. */
    @NonNull
    static List<String> shippedLooks(@Nullable List<String> ids) {
        List<String> shipped = new ArrayList<>();
        if (ids != null) {
            for (String id : ids)
                if (!TrmxLookStore.CUSTOM.equals(id)) shipped.add(id);
        }
        if (shipped.isEmpty()) shipped.add(TrmxLooks.CLEAR);
        return TrmxLooks.listed(shipped);
    }

    /** The Look the step starts on: the one worn now when it is a shipped Look, else Clear. */
    @NonNull
    static String startLook(@NonNull List<String> shipped, @Nullable String worn) {
        if (worn != null && shipped.contains(worn)) return worn;
        return shipped.contains(TrmxLooks.CLEAR) ? TrmxLooks.CLEAR : shipped.get(0);
    }

    @NonNull
    static String lookName(@NonNull Context context, @NonNull String id) {
        switch (id) {
            case TrmxLooks.CLEAR: return context.getString(R.string.termux_surface_preset_minimal);
            case TrmxLooks.FROSTED: return context.getString(R.string.termux_surface_preset_frost);
            case TrmxLooks.TINTED: return context.getString(R.string.termux_surface_preset_stock);
            case TrmxLooks.SOLID: return context.getString(R.string.termux_surface_preset_solid);
            case TrmxLooks.PRISM: return context.getString(R.string.edit_mode_look_prism);
            case TrmxLooks.MINIMAL: return context.getString(R.string.edit_mode_look_minimal);
            default: return id;
        }
    }
}
