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
 * Appearance: the Look, the terminal's font and text size, and the wallpaper, with a terminal and
 * the Dock drawn from the draft above them. A pick is the draft's; the launcher wears it when the
 * flow ends, and a look nobody touched here stays as it is with everything set on it.
 */
final class LookSection implements SetupSection {

    @Nullable private FlowPreview mPreview;
    @Nullable private TextView mFontNote;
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

    /** Seeds the Look, font and size once: Frosted on a fresh install, else what there is. */
    static void seed(@NonNull Context context, @NonNull SetupState state) {
        FlowPicks picks = state.picks();
        if (picks.textSeeded) return;
        picks.textSeeded = true;
        picks.font = FirstFont.KEEP;
        if (!state.newHome()) {
            picks.textDp = nowDp(context);
            return;
        }
        picks.textDp = FirstFont.FRESH_SIZE_DP;
        picks.lookId = TrmxLooks.FROSTED;
        for (FontCatalog.Family family : FirstFont.offered(context))
            if (FirstFont.FRESH.equals(family.id)) picks.font = family.id;
    }

    private static int nowDp(@NonNull Context context) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        return prefs == null ? FirstFont.FRESH_SIZE_DP
            : Math.round(prefs.getFontSize() / context.getResources().getDisplayMetrics().density);
    }

    /** The Look and size as a choice reads: "Frosted, 14 dp". */
    @NonNull
    static String value(@NonNull Context context, @NonNull SetupState state) {
        String id = state.picks().lookId;
        TrmxLookStore looks = looks(state);
        if (id == null && looks != null) id = looks.look();
        String name = id == null || TrmxLookStore.CUSTOM.equals(id)
            ? context.getString(R.string.flow_look_own) : lookName(context, id);
        return context.getString(R.string.flow_look_value, name, state.picks().textDp);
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
        FlowPreview preview = new FlowPreview(context, state, FlowPreview.Place.WORKSPACE);
        mPreview = preview;
        page.addView(preview, WelcomeSection.preview(context));

        TextView minimal = SetupUi.text(context, 13f, false, SetupUi.onSurfaceVariant(page));
        TextView replaces = SetupUi.text(context, 13f, false, SetupUi.onSurfaceVariant(page));
        Map<String, LinearLayout> cells = new LinkedHashMap<>();
        // Two rows of three: each picture large enough to tell one Look from the next.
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
                SetupUi.dp(context, 44)));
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
                minimal.setVisibility(TrmxLooks.MINIMAL.equals(id) ? View.VISIBLE : View.GONE);
                replaces.setVisibility(state.newHome() ? View.GONE : View.VISIBLE);
                syncWallpaperOffer();
                preview.refresh();
            });
            dress(cell, id.equals(mShown));
            cells.put(id, cell);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (row.getChildCount() > 0) params.setMarginStart(SetupUi.dp(context, 8));
            row.addView(cell, params);
        }
        minimal.setText(R.string.first_launch_look_minimal_line);
        minimal.setVisibility(TrmxLooks.MINIMAL.equals(mShown) ? View.VISIBLE : View.GONE);
        page.addView(minimal, SetupUi.matchWrap(SetupUi.dp(context, 10)));
        // Said once it is true: only a pick replaces a look someone made.
        replaces.setText(R.string.first_launch_look_line_updater);
        replaces.setVisibility(!state.newHome() && picks.lookId != null ? View.VISIBLE : View.GONE);
        page.addView(replaces, SetupUi.matchWrap(SetupUi.dp(context, 10)));
        addText(context, page, state);
        FlowWallpaper.add(context, page, state, SetupUi.dp(context, 14), this::syncWallpaperOffer);
        addWallpaperOffer(context, page, state);
        FlowRows.body(page, context.getString(R.string.first_launch_look_foot), 14);
        return page;
    }

    private static void dress(@NonNull View cell, boolean chosen) {
        SetupUi.dressChoice(cell, chosen);
        SetupUi.asRadio(cell, chosen);
    }

    // ---- the terminal's text ------------------------------------------------------------------

    /** The text size control's ends here; Settings goes further both ways. */
    private static final int TEXT_MIN_DP = 8;
    private static final int TEXT_MAX_DP = 32;

    /** The font and size side by side, one under the other in large text. */
    private void addText(@NonNull Context context, @NonNull LinearLayout page, @NonNull SetupState state) {
        FlowPicks picks = state.picks();
        seed(context, state);
        LinearLayout text = FlowRows.section(page, 0);
        text.setPadding(SetupUi.dp(context, 16), SetupUi.dp(context, 12), SetupUi.dp(context, 16), SetupUi.dp(context, 12));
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
            if (mPreview != null) mPreview.refreshText();
        };
        slider.addOnChangeListener((view, to, fromUser) -> {
            picks.textDp = Math.round(to);
            showSize.run();
        });
        size.addView(slider, SetupUi.matchWrap(0));
        text.addView(pair, SetupUi.matchWrap(0));
        text.addView(mFontNote, SetupUi.matchWrap(SetupUi.dp(context, 4)));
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
        if (mPreview != null) mPreview.refreshText();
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

    // ---- the wallpaper ------------------------------------------------------------------------

    @Override
    public void onHidden() {
        mPreview = null;
    }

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
        // What the glass can show turns on the wallpaper there is now.
        if (mPreview != null) mPreview.refresh();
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
