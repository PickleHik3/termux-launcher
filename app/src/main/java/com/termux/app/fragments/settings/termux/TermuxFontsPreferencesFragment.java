package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceManager;
import androidx.preference.SwitchPreferenceCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.Slider;
import com.termux.app.notice.AppNotice;
import com.termux.R;
import com.termux.app.fonts.FontCatalog;
import com.termux.app.fonts.FontDownloader;
import com.termux.app.fonts.FontInstallCoordinator;
import com.termux.app.fonts.FontInstaller;
import com.termux.app.fonts.FontSettings;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.fragments.settings.StatusCardPreference;
import com.termux.app.terminal.FontCompactPolicy;
import com.termux.shared.termux.font.FileTypefaces;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The terminal font picker: a family list with per-family license text and download sizes, the
 * three toggles that shape the managed config, and an explicit exit back to
 * {@code ~/.termux/font.ttf} / Termux:Styling.
 *
 * <p>Nothing here downloads or installs anything itself. Every action goes through
 * {@link FontInstallCoordinator}, which owns the background thread and survives this fragment,
 * so a rotation mid-download reattaches to the running install instead of restarting it.
 *
 * <p>Rows reuse {@link TaiModelPreference} rather than introducing a parallel card layout: it
 * already renders exactly what a catalog row needs — suggested-family star, status pill,
 * monospace meta line, progress bar, and a primary plus secondary action.
 */
@Keep
public class TermuxFontsPreferencesFragment extends MaterialPreferenceFragment
    implements FontInstallCoordinator.Listener {

    private static final String ROW_KEY_PREFIX = "fonts_family_";

    /** The text size row, which a search for "font size" lands on. */
    public static final String KEY_SIZE = "fonts_size";

    /** The Compact size row, which the window bar's font toggle opens this screen on. */
    public static final String KEY_COMPACT_SIZE = "font_toggle_compact_size";

    /**
     * Installed families render their own row title as a live preview. Parsed faces are cached
     * for the fragment's lifetime; a family that fails to parse caches null so a broken file is
     * probed once, not on every refresh.
     */
    private final Map<String, Typeface> mPreviewTypefaces = new HashMap<>();


    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null) return;
        PreferenceManager preferenceManager = getPreferenceManager();
        preferenceManager.setSharedPreferencesName(FontSettings.PREFS_NAME);
        setPreferencesFromResource(R.xml.termux_fonts_preferences, rootKey);
        SettingsLayoutUtils.applyScreenLayout(this);
        configureStaticRows(context);
        refresh(context);
    }

    @Override
    public void onResume() {
        super.onResume();
        Context context = getContext();
        if (getActivity() != null) getActivity().setTitle(R.string.termux_fonts_preferences_title);
        if (context == null) return;
        FontInstallCoordinator.getInstance(context).addListener(this);
        refreshSizeRow(context);
        // An install may have finished while the page was away.
        refreshSampleFont();
        refresh(context);
    }

    @Override
    public void onPause() {
        Context context = getContext();
        if (context != null) FontInstallCoordinator.getInstance(context).removeListener(this);
        super.onPause();
    }

    /** Progress arrives on the main thread; a rebuild is cheap enough at one update per megabyte. */
    @Override
    public void onFontInstallProgress(@NonNull FontDownloader.Progress progress) {
        Context context = getContext();
        if (context == null || !isAdded()) return;
        if (progress.state == FontDownloader.State.FAILED && !progress.error.isEmpty()) {
            AppNotice.show(context, getString(R.string.termux_fonts_install_failed, progress.error), true);
        } else if (progress.state == FontDownloader.State.INSTALLED) {
            AppNotice.show(context, R.string.termux_fonts_installed_toast, false);
            refreshSampleFont();
        }
        refresh(context);
    }

    // ------------------------------------------------------------------ wiring

    private static final String[] LIGATURE_VALUES = {FontInstaller.LIGATURES_NEVER,
        FontInstaller.LIGATURES_CURSOR, FontInstaller.LIGATURES_ALWAYS};

    private void configureStaticRows(@NonNull Context context) {
        com.termux.app.fragments.settings.SegmentedPillPreference ligatures = findPreference("fonts_ligatures");
        if (ligatures != null) {
            CharSequence[] labels = new CharSequence[LIGATURE_VALUES.length];
            for (int i = 0; i < LIGATURE_VALUES.length; i++) labels[i] = ligatureLabel(LIGATURE_VALUES[i]);
            ligatures.setSegments(LIGATURE_VALUES, labels);
            // Not preference-store-backed (app:persistent="false"): the value lives on the active
            // font family's own options, so the listener applies it there instead of relying on
            // the pill's own persistString, which is a no-op for a non-persistent preference.
            ligatures.setOnPreferenceChangeListener((preference, value) -> {
                FontCatalog.Family active = activeFamily(context);
                if (active == null) return false;
                reapply(context, active, options(context, active).withLigatures(String.valueOf(value)));
                return true;
            });
        }
        Preference weight = findPreference("fonts_weight");
        if (weight != null) {
            weight.setOnPreferenceClickListener(preference -> {
                showWeightDialog(context);
                return true;
            });
        }
        // What the editor's Terminal card holds beside the font size.
        Preference appearance = findPreference("fonts_layout_editor");
        if (appearance != null) {
            appearance.setOnPreferenceClickListener(preference -> {
                SettingsEditorDoors.openEditor(this, preference,
                    com.termux.app.surfaces.EditorDoor.SETTINGS_TERMINAL);
                return true;
            });
        }
        SwitchPreferenceCompat icons = findPreference("nerd_icons");
        if (icons != null) {
            // The switch persists itself into the fonts prefs; the listener only has to push the
            // new value into the managed config so the change is visible without a reinstall.
            icons.setOnPreferenceChangeListener((preference, newValue) -> {
                boolean enabled = Boolean.TRUE.equals(newValue);
                FontCatalog.Family active = activeFamily(context);
                if (active != null) {
                    reapply(context, active, options(context, active).withNerdIcons(enabled));
                }
                return true;
            });
        }
        configureSizeRow(context);
        configureFontToggleRows(context);
        Preference useFontTtf = findPreference("fonts_use_font_ttf");
        if (useFontTtf != null) {
            useFontTtf.setOnPreferenceClickListener(preference -> {
                confirmUseFontTtf(context);
                return true;
            });
        }
    }

    /** The terminal's text size in dp, the same stored size the Appearance editor sets. */
    private void configureSizeRow(@NonNull Context context) {
        TerminalSizePreference size = findPreference(KEY_SIZE);
        TermuxAppSharedPreferences app = TermuxAppSharedPreferences.build(context);
        if (size == null || app == null) return;
        float density = context.getResources().getDisplayMetrics().density;
        size.setMin(Math.max(1, (int) Math.ceil(app.getMinFontSize() / density)));
        size.setMax((int) Math.floor(app.getMaxFontSize() / density));
        size.setValueSuffix(getString(R.string.termux_fonts_size_unit));
        size.setOnPreferenceChangeListener((preference, value) -> {
            int px = Math.max(app.getMinFontSize(),
                Math.min(app.getMaxFontSize(), Math.round((Integer) value * density)));
            app.setFontSize(px);
            size.showSize(px);
            Preference compact = findPreference(KEY_COMPACT_SIZE);
            // Its size follows this one until it is given its own.
            if (compact != null) refreshCompactSizeRow(context, compact, app);
            return true;
        });
        refreshSizeRow(context);
    }

    /** Reads the size again: the editor or a pinch may have changed it since. */
    private void refreshSizeRow(@NonNull Context context) {
        TerminalSizePreference size = findPreference(KEY_SIZE);
        TermuxAppSharedPreferences app = TermuxAppSharedPreferences.build(context);
        if (size == null || app == null) return;
        size.setValue(Math.round(app.getFontSize() / context.getResources().getDisplayMetrics().density));
        size.showSize(app.getFontSize());
    }

    /** The Compact size row; the toggle itself is a Status bar card element. */
    private void configureFontToggleRows(@NonNull Context context) {
        TermuxAppSharedPreferences app = TermuxAppSharedPreferences.build(context);
        if (app == null) return;
        Preference size = findPreference(KEY_COMPACT_SIZE);
        if (size != null) {
            refreshCompactSizeRow(context, size, app);
            size.setOnPreferenceClickListener(preference -> {
                showCompactSizeDialog(context, preference, app);
                return true;
            });
        }
    }

    private int compactSizePx(@NonNull TermuxAppSharedPreferences app) {
        return FontCompactPolicy.compactSize(app.getStoredCompactFontSize(), app.getFontSize(),
            app.getMinFontSize(), app.getMaxFontSize());
    }

    private void refreshCompactSizeRow(@NonNull Context context, @NonNull Preference row,
                                       @NonNull TermuxAppSharedPreferences app) {
        float density = context.getResources().getDisplayMetrics().density;
        int dp = Math.round(compactSizePx(app) / density);
        row.setSummary(app.getStoredCompactFontSize() > 0
            ? getString(R.string.font_toggle_compact_size_value, dp)
            : getString(R.string.font_toggle_compact_size_auto, dp));
    }

    /** A slider in dp, the size the terminal text is read at; Auto goes back to the derived size. */
    private void showCompactSizeDialog(@NonNull Context context, @NonNull Preference row,
                                       @NonNull TermuxAppSharedPreferences app) {
        float density = context.getResources().getDisplayMetrics().density;
        int minDp = Math.max(1, Math.round(app.getMinFontSize() / density));
        int maxDp = Math.max(minDp + 1, Math.round(app.getMaxFontSize() / density));
        int currentDp = Math.max(minDp, Math.min(maxDp, Math.round(compactSizePx(app) / density)));
        int padding = Math.round(16 * density);
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(padding, padding / 2, padding, 0);
        TextView label = new TextView(context);
        label.setText(getString(R.string.font_toggle_compact_size_value, currentDp));
        Slider slider = new Slider(context);
        slider.setValueFrom(minDp);
        slider.setValueTo(maxDp);
        slider.setStepSize(1f);
        slider.setValue(currentDp);
        final int[] picked = {currentDp};
        slider.addOnChangeListener((changed, value, fromUser) -> {
            picked[0] = Math.round(value);
            label.setText(getString(R.string.font_toggle_compact_size_value, picked[0]));
        });
        layout.addView(label);
        layout.addView(slider);
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.font_toggle_compact_size_title)
            .setView(layout)
            .setPositiveButton(R.string.termux_fonts_weight_apply, (dialog, which) -> {
                app.setStoredCompactFontSize(Math.round(picked[0] * density));
                refreshCompactSizeRow(context, row, app);
            })
            .setNeutralButton(R.string.font_toggle_compact_size_reset, (dialog, which) -> {
                app.setStoredCompactFontSize(0);
                refreshCompactSizeRow(context, row, app);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void refresh(@NonNull Context context) {
        FontCatalog.Result catalog = FontCatalog.load(context);
        FontInstaller installer = new FontInstaller();
        FontInstallCoordinator coordinator = FontInstallCoordinator.getInstance(context);
        String activeId = new FontSettings(context).getActiveFamilyId();
        FontCatalog.Family active = catalog.family(activeId);
        boolean managed = installer.isManaged();

        StatusCardPreference status = findPreference("fonts_status");
        if (status != null) {
            if (managed && active != null) {
                status.setStatus(active.displayName.toUpperCase(Locale.US), true);
                status.setSummary(getString(R.string.termux_fonts_status_active_summary,
                    active.displayName, active.license));
            } else {
                status.setStatus(getString(R.string.termux_fonts_status_none_label), false);
                status.setSummary(getString(R.string.termux_fonts_status_none_summary));
            }
        }

        refreshTuning(context, active, managed);
        refreshFamilyRows(context, catalog, installer, coordinator, managed, activeId);

        Preference useFontTtf = findPreference("fonts_use_font_ttf");
        if (useFontTtf != null) useFontTtf.setEnabled(managed);
    }

    private void refreshTuning(@NonNull Context context, @Nullable FontCatalog.Family active,
                               boolean managed) {
        boolean tunable = managed && active != null;
        SwitchPreferenceCompat icons = findPreference("nerd_icons");
        if (icons != null) icons.setEnabled(tunable);

        FontInstaller.Options options = active == null
            ? null : new FontSettings(context).getOptions(active);
        com.termux.app.fragments.settings.SegmentedPillPreference ligatures = findPreference("fonts_ligatures");
        if (ligatures != null) {
            ligatures.setEnabled(tunable);
            ligatures.setValue(options == null ? FontInstaller.LIGATURES_NEVER : options.ligatures);
            ligatures.setSummary(options == null
                ? getString(R.string.termux_fonts_ligatures_none_summary)
                : null);
        }
        Preference weight = findPreference("fonts_weight");
        if (weight != null) {
            boolean variable = tunable && active.weightAxis != null;
            weight.setEnabled(variable);
            if (!variable) {
                weight.setSummary(getString(R.string.termux_fonts_weight_static_summary));
            } else {
                FontCatalog.WeightAxis axis = active.weightAxis;
                int value = options != null && options.weight > 0
                    ? axis.clamp(options.weight) : axis.regularWeight;
                weight.setSummary(getString(R.string.termux_fonts_weight_summary,
                    value, axis.min, axis.max));
            }
        }
    }

    /**
     * Rows are updated in place whenever the family list itself is unchanged. Tearing the
     * category down and rebuilding it re-binds every row, which is visibly not free — progress
     * arrives once per megabyte, and on Nothing OS (Android 16) each re-bound button briefly
     * paints a ghost insertion cursor over the last glyph of its label.
     */
    private void refreshFamilyRows(@NonNull Context context, @NonNull FontCatalog.Result catalog,
                                   @NonNull FontInstaller installer,
                                   @NonNull FontInstallCoordinator coordinator,
                                   boolean managed, @NonNull String activeId) {
        PreferenceCategory families = findPreference("fonts_families_category");
        if (families == null) return;
        List<FontCatalog.Family> entries = catalog.families;
        if (entries.isEmpty()) {
            families.removeAll();
            Preference empty = new Preference(context);
            empty.setIconSpaceReserved(false);
            empty.setSelectable(false);
            empty.setTitle(R.string.termux_fonts_catalog_empty_title);
            empty.setSummary(R.string.termux_fonts_catalog_empty_summary);
            families.addPreference(empty);
            return;
        }
        String installing = coordinator.getActiveFamilyId();
        FontDownloader.Progress progress = coordinator.getLastProgress();
        if (!rowsMatch(families, entries)) {
            families.removeAll();
            for (FontCatalog.Family family : entries) {
                TaiModelPreference row = new TaiModelPreference(context);
                row.setKey(ROW_KEY_PREFIX + family.id);
                row.setPersistent(false);
                families.addPreference(row);
            }
        }
        for (int i = 0; i < entries.size(); i++) {
            configureRow(context, (TaiModelPreference) families.getPreference(i), entries.get(i),
                installer, managed, activeId, installing, progress);
        }
    }

    /** Whether the category already holds exactly one row per family, in catalog order. */
    private static boolean rowsMatch(@NonNull PreferenceCategory families,
                                     @NonNull List<FontCatalog.Family> entries) {
        if (families.getPreferenceCount() != entries.size()) return false;
        for (int i = 0; i < entries.size(); i++) {
            Preference row = families.getPreference(i);
            if (!(row instanceof TaiModelPreference)
                || !(ROW_KEY_PREFIX + entries.get(i).id).equals(row.getKey())) return false;
        }
        return true;
    }

    private void configureRow(@NonNull Context context, @NonNull TaiModelPreference row,
                              @NonNull FontCatalog.Family family,
                              @NonNull FontInstaller installer, boolean managed,
                              @NonNull String activeId, @NonNull String installingId,
                              @Nullable FontDownloader.Progress progress) {
        row.setTitle(family.displayName);
        row.setRecommended(family.recommended);
        row.setSummary(family.summary);
        row.setBackendTone(TaiModelPreference.BackendTone.NEUTRAL);

        boolean installed = installer.isInstalled(family);
        boolean active = managed && family.id.equals(activeId);
        boolean downloading = family.id.equals(installingId);
        row.setTitleTypeface(installed ? previewTypeface(installer, family) : null);
        row.setMetaLine(buildMetaLine(family, installed));

        if (downloading && progress != null && progress.isActive()) {
            row.setDownloadProgress(true, progress.totalBytes <= 0L, progress.permyriad());
            row.setPill(getString(R.string.termux_fonts_pill_downloading), true);
        } else {
            row.setDownloadProgress(false, false, 0);
            row.setPill(active ? getString(R.string.termux_fonts_pill_active)
                : installed ? getString(R.string.termux_fonts_pill_installed) : null, active);
        }

        row.setTuneAction(getString(R.string.termux_fonts_license_action),
            view -> showLicenseDialog(context, family));
        if (downloading) {
            row.setPrimaryAction(getString(R.string.termux_fonts_action_cancel), true, true,
                view -> {
                    FontInstallCoordinator.getInstance(context).cancel();
                    AppNotice.show(context, R.string.termux_fonts_cancelling, false);
                });
        } else if (active) {
            row.setPrimaryAction(getString(R.string.termux_fonts_action_active), false, false, null);
        } else {
            row.setPrimaryAction(getString(installed
                    ? R.string.termux_fonts_action_use : R.string.termux_fonts_action_install),
                true, false, view -> confirmInstall(context, family, installed));
        }
        row.setOnPreferenceClickListener(preference -> {
            showLicenseDialog(context, family);
            return true;
        });
    }

    @NonNull
    private String buildMetaLine(@NonNull FontCatalog.Family family, boolean installed) {
        StringBuilder meta = new StringBuilder();
        meta.append(installed ? getString(R.string.termux_fonts_meta_installed)
            : formatBytes(family.downloadBytes));
        meta.append(" · ").append(getString(R.string.termux_fonts_meta_faces, family.faces.size()));
        if (family.variable) meta.append(" · ").append(getString(R.string.termux_fonts_meta_variable));
        if (!FontInstaller.LIGATURES_NEVER.equals(family.defaultLigatures)) {
            meta.append(" · ").append(getString(R.string.termux_fonts_meta_ligatures));
        }
        if (!family.hasFace(FontCatalog.FaceSlot.ITALIC)) {
            meta.append(" · ").append(getString(R.string.termux_fonts_meta_no_italic));
        }
        return meta.toString();
    }

    // ----------------------------------------------------------------- actions

    private void confirmInstall(@NonNull Context context, @NonNull FontCatalog.Family family,
                                boolean installed) {
        FontInstaller.Options options = new FontSettings(context).getOptions(family);
        if (installed) {
            reapply(context, family, options);
            return;
        }
        confirmDownload(context, family, options);
    }

    /** Confirms the download, then warns again when the connection is metered. */
    private void confirmDownload(@NonNull Context context, @NonNull FontCatalog.Family family,
                                 @NonNull FontInstaller.Options options) {
        new MaterialAlertDialogBuilder(context)
            .setTitle(getString(R.string.termux_fonts_install_title, family.displayName))
            .setMessage(getString(R.string.termux_fonts_install_message,
                formatBytes(family.downloadBytes), family.license, family.licenseUrl))
            .setPositiveButton(R.string.termux_fonts_action_install,
                (dialog, which) -> confirmMeteredThenStart(context, family, options))
            .setNeutralButton(R.string.termux_fonts_license_action,
                (dialog, which) -> showLicenseDialog(context, family))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void confirmMeteredThenStart(@NonNull Context context, @NonNull FontCatalog.Family family,
                                         @NonNull FontInstaller.Options options) {
        FontSettings settings = new FontSettings(context);
        boolean metered = FontInstallCoordinator.isConnectionMetered(context);
        if (!metered || settings.isMeteredWarningSuppressed()) {
            start(context, family, options);
            return;
        }
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.termux_fonts_metered_title)
            .setMessage(getString(R.string.termux_fonts_metered_message,
                formatBytes(family.downloadBytes)))
            .setPositiveButton(R.string.termux_fonts_metered_continue, (dialog, which) -> {
                settings.setMeteredWarningSuppressed(true);
                start(context, family, options);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void start(@NonNull Context context, @NonNull FontCatalog.Family family,
                       @NonNull FontInstaller.Options options) {
        boolean started = FontInstallCoordinator.getInstance(context).start(family, options);
        AppNotice.show(context, started
                ? getString(R.string.termux_fonts_install_started, family.displayName)
                : getString(R.string.termux_fonts_busy), false);
        refresh(context);
    }

    private void reapply(@NonNull Context context, @NonNull FontCatalog.Family family,
                         @NonNull FontInstaller.Options options) {
        boolean applied = FontInstallCoordinator.getInstance(context).reapply(family, options);
        if (!applied) {
            AppNotice.show(context, R.string.termux_fonts_reapply_failed, true);
        }
        refreshSampleFont();
        refresh(context);
    }

    private void confirmUseFontTtf(@NonNull Context context) {
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.termux_fonts_use_font_ttf_title)
            .setMessage(R.string.termux_fonts_use_font_ttf_confirm)
            .setPositiveButton(R.string.termux_fonts_use_font_ttf_action, (dialog, which) -> {
                boolean removed = FontInstallCoordinator.getInstance(context).uninstallManagedConfig();
                AppNotice.show(context, removed
                        ? R.string.termux_fonts_uninstalled : R.string.termux_fonts_uninstall_missing, false);
                refreshSampleFont();
                refresh(context);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void refreshSampleFont() {
        TerminalSizePreference size = findPreference(KEY_SIZE);
        if (size != null) size.refreshFont();
    }

    // ----------------------------------------------------------------- dialogs

    /** License text and URL, shown before anything is downloaded. OFL attribution requires it. */
    private void showLicenseDialog(@NonNull Context context, @NonNull FontCatalog.Family family) {
        StringBuilder message = new StringBuilder();
        if (!family.summary.isEmpty()) message.append(family.summary).append("\n\n");
        message.append(getString(R.string.termux_fonts_details_id, family.id)).append('\n');
        if (!family.releaseTag.isEmpty()) {
            message.append(getString(R.string.termux_fonts_details_release, family.releaseTag))
                .append('\n');
        }
        message.append(getString(R.string.termux_fonts_details_download,
            formatBytes(family.downloadBytes))).append('\n');
        message.append(getString(R.string.termux_fonts_details_license, family.license)).append("\n\n");
        if (!family.licenseNotice.isEmpty()) message.append(family.licenseNotice).append("\n\n");
        message.append(family.licenseUrl);
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context)
            .setTitle(family.displayName)
            .setMessage(message.toString())
            .setPositiveButton(R.string.termux_fonts_open_license,
                (dialog, which) -> openUrl(context, family.licenseUrl))
            .setNegativeButton(android.R.string.cancel, null);
        if (!family.homepageUrl.isEmpty()) {
            builder.setNeutralButton(R.string.termux_fonts_open_upstream,
                (dialog, which) -> openUrl(context, family.homepageUrl));
        }
        builder.show();
    }

    private void showWeightDialog(@NonNull Context context) {
        FontCatalog.Family active = activeFamily(context);
        if (active == null || active.weightAxis == null) return;
        FontCatalog.WeightAxis axis = active.weightAxis;
        FontInstaller.Options options = options(context, active);
        int current = options.weight > 0 ? axis.clamp(options.weight) : axis.regularWeight;

        int padding = Math.round(16 * context.getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(padding, padding / 2, padding, 0);
        TextView label = new TextView(context);
        label.setText(String.valueOf(current));
        Slider slider = new Slider(context);
        slider.setValueFrom(axis.min);
        slider.setValueTo(Math.max(axis.max, axis.min + 1));
        slider.setStepSize(1f);
        slider.setValue(Math.max(axis.min, Math.min(axis.max, current)));
        final int[] picked = {current};
        slider.addOnChangeListener((changed, value, fromUser) -> {
            picked[0] = axis.clamp(Math.round(value));
            label.setText(String.valueOf(picked[0]));
        });
        layout.addView(label);
        layout.addView(slider);

        new MaterialAlertDialogBuilder(context)
            .setTitle(getString(R.string.termux_fonts_weight_dialog_title, axis.min, axis.max))
            .setView(layout)
            .setPositiveButton(R.string.termux_fonts_weight_apply, (dialog, which) ->
                reapply(context, active, options(context, active).withWeight(picked[0])))
            .setNeutralButton(R.string.termux_fonts_weight_reset, (dialog, which) ->
                reapply(context, active, options(context, active).withWeight(0)))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    // ------------------------------------------------------------------ helpers

    /** The family's installed regular face, or null when the file is missing or unparsable. */
    @Nullable
    private Typeface previewTypeface(@NonNull FontInstaller installer,
                                     @NonNull FontCatalog.Family family) {
        if (mPreviewTypefaces.containsKey(family.id)) return mPreviewTypefaces.get(family.id);
        Typeface typeface = null;
        try {
            File face = new File(installer.getFamilyDir(family.id),
                FontCatalog.FaceSlot.REGULAR.fileName);
            if (face.isFile()) typeface = FileTypefaces.load(face);
        } catch (RuntimeException ignored) {
            // createFromFile throws on corrupt files; the row just keeps the default face.
        }
        mPreviewTypefaces.put(family.id, typeface);
        return typeface;
    }

    @Nullable
    private FontCatalog.Family activeFamily(@NonNull Context context) {
        return FontCatalog.load(context).family(new FontSettings(context).getActiveFamilyId());
    }

    @NonNull
    private FontInstaller.Options options(@NonNull Context context, @NonNull FontCatalog.Family family) {
        return new FontSettings(context).getOptions(family);
    }

    @NonNull
    private String ligatureLabel(@NonNull String policy) {
        if (FontInstaller.LIGATURES_CURSOR.equals(policy)) {
            return getString(R.string.termux_fonts_ligatures_cursor);
        }
        if (FontInstaller.LIGATURES_ALWAYS.equals(policy)) {
            return getString(R.string.termux_fonts_ligatures_always);
        }
        return getString(R.string.termux_fonts_ligatures_never);
    }

    private void openUrl(@NonNull Context context, @NonNull String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            AppNotice.show(context, url, true);
        }
    }

    /** Download sizes only ever reach a few tens of megabytes, so KB/MB is enough. */
    static String formatBytes(long bytes) {
        if (bytes <= 0L) return "—";
        double value = bytes;
        String[] units = {"B", "KB", "MB", "GB"};
        int unit = 0;
        while (value >= 1024.0 && unit < units.length - 1) {
            value /= 1024.0;
            unit++;
        }
        return String.format(Locale.US, unit == 0 ? "%.0f %s" : "%.1f %s", value, units[unit]);
    }
}
