package com.termux.app.fragments.settings.termux;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateUtils;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceManager;

import com.termux.app.notice.AppNotice;
import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.launcher.data.LauncherCategoryPasteNotification;
import com.termux.app.launcher.data.LauncherCategorySortPlan;
import com.termux.app.launcher.data.LauncherCategorySortProgress;
import com.termux.app.launcher.data.LauncherCategorySortService;
import com.termux.app.launcher.data.LauncherCategorySortState;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Dedicated drawer controls. Visibility changes immediately; persistence drives live apply.
 *
 * <p>The view type, icon size, columns and rows are preferences, each Auto by default (the sizing
 * every view resolves from the plane's width). Columns hide for Categories and rows show for
 * Horizontal only, following the view type live.
 *
 * <p>Categorization is not a preference either: it is a run, so its two rows are click actions and
 * their state is polled off {@link LauncherCategorySortService}'s static progress fields.
 */
@Keep
public final class AppDrawerPreferencesFragment extends MaterialPreferenceFragment {

    private static final String KEY_CATEGORY_SORT = "app_launcher_category_sort";
    private static final String KEY_CATEGORY_REFRESH = "app_launcher_category_refresh";
    private static final String KEY_HIDDEN_APPS = "app_launcher_hidden_apps";
    private static final String KEY_VIEW_TYPE = "app_launcher_drawer_view_type";
    /** The only drawer layout that renders categories, so the only one the two rows apply to. */
    private static final String VIEW_TYPE_CATEGORIES = "categories";
    private static final String VIEW_TYPE_DEFAULT = "default";
    private static final String VIEW_TYPE_HORIZONTAL = "horizontal";
    private static final String KEY_COLUMNS = "app_launcher_drawer_columns";
    private static final String KEY_ROWS = "app_launcher_drawer_rows";
    private static final long POLL_INTERVAL_MS = 700L;
    private static final int REQUEST_POST_NOTIFICATIONS = 4711;

    private final Handler handler = new Handler(Looper.getMainLooper());
    /** The last waiting count read for the refresh row; shown while a fresh one is counted. */
    private int lastWaiting;
    private final ExecutorService appListExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "app-drawer-category-apps");
        thread.setDaemon(true);
        return thread;
    });
    private final Runnable refreshRunnable = new Runnable() {
        @Override
        public void run() {
            Context context = getContext();
            if (context == null) return;
            updateRefreshSummary(context);
            if (LauncherCategorySortService.isRunning()) {
                handler.postDelayed(this, POLL_INTERVAL_MS);
            } else {
                // The run ended between two ticks: the summary above already shows the terminal
                // state, so all that is left is the failure the service could not report itself.
                surfaceTerminalError(context);
            }
        }
    };

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null) return;
        PreferenceManager manager = getPreferenceManager();
        manager.setPreferenceDataStore(TermuxStylePreferencesDataStore.getInstance(context));
        setPreferencesFromResource(R.xml.app_drawer_preferences, rootKey);
        configureCategoryPreferences(context);
    }

    @Override
    public void onResume() {
        super.onResume();
        Context context = getContext();
        if (context == null) return;
        // The layout can also be changed from the launcher itself, so re-gate on every resume, and
        // off the store rather than the bound preference — the bound value is a stale cache then.
        applyCategoryVisibility(storedViewType());
        // Settings carries this as "Auto-open keyboard" on its own page; this page's row stays hidden.
        Preference searchOnOpen = findPreference("app_launcher_drawer_search_on_open");
        if (searchOnOpen != null) searchOnOpen.setVisible(false);
        updateRefreshSummary(context);
        if (LauncherCategorySortService.isRunning()) handler.postDelayed(refreshRunnable, POLL_INTERVAL_MS);
        CategorySuggestDialogs.attach(context);
        openSuggestionsIfAsked(context);
    }

    @Override
    public void onDestroyView() {
        android.app.Activity activity = getActivity();
        if (activity != null) CategorySuggestDialogs.detach(activity, activity.isChangingConfigurations());
        super.onDestroyView();
    }

    /** Opened from the drawer's "Get categories that fit your apps": once, then the extra is spent. */
    private void openSuggestionsIfAsked(@NonNull Context context) {
        android.app.Activity activity = getActivity();
        if (activity == null) return;
        android.content.Intent intent = activity.getIntent();
        if (intent == null || !intent.getBooleanExtra(com.termux.app.activities.SettingsActivity.EXTRA_SUGGEST_CATEGORIES, false)) return;
        intent.removeExtra(com.termux.app.activities.SettingsActivity.EXTRA_SUGGEST_CATEGORIES);
        appListExecutor.execute(() -> {
            LauncherCategorySortPlan plan = CategorySortDialogs.resolvePlan(context);
            handler.post(() -> {
                if (!isAdded()) return;
                Context current = getContext();
                if (current != null) CategorySuggestDialogs.showRoutes(plan);
            });
        });
    }

    @Override
    public void onPause() {
        handler.removeCallbacks(refreshRunnable);
        super.onPause();
    }

    @Override
    public void onDestroy() {
        appListExecutor.shutdownNow();
        super.onDestroy();
    }

    private void configureCategoryPreferences(@NonNull Context context) {
        com.termux.app.fragments.settings.SegmentedPillPreference viewType = findPreference(KEY_VIEW_TYPE);
        if (viewType != null) {
            applyCategoryVisibility(storedViewType());
            viewType.setOnPreferenceChangeListener((preference, newValue) -> {
                // Fired before the new value is stored, so gate on the incoming one.
                applyCategoryVisibility(newValue == null ? null : newValue.toString());
                return true;
            });
        }
        Preference sort = findPreference(KEY_CATEGORY_SORT);
        if (sort != null) {
            sort.setPersistent(false);
            sort.setOnPreferenceClickListener(preference -> {
                openChooser(context);
                return true;
            });
        }
        Preference refresh = findPreference(KEY_CATEGORY_REFRESH);
        if (refresh != null) {
            refresh.setPersistent(false);
            refresh.setOnPreferenceClickListener(preference -> {
                startRefresh(context);
                return true;
            });
        }
        Preference hidden = findPreference(KEY_HIDDEN_APPS);
        if (hidden != null) {
            hidden.setPersistent(false);
            hidden.setOnPreferenceClickListener(preference -> {
                openHiddenApps(context);
                return true;
            });
        }
        updateRefreshSummary(context);
    }

    /** Lists the hidden apps on the executor (the catalogue walk blocks), then offers to show them. */
    private void openHiddenApps(@NonNull Context context) {
        appListExecutor.execute(() -> {
            com.termux.app.launcher.data.LauncherAppDataProvider provider =
                com.termux.app.launcher.data.LauncherAppDataProvider.getInstance(context);
            List<com.termux.app.launcher.model.LauncherAppEntry> hidden =
                com.termux.app.launcher.data.HiddenAppsList.hiddenEntries(
                    provider.getAllAppsIncludingHiddenBlocking(), provider.hiddenApps().hiddenStableIds());
            handler.post(() -> {
                if (!isAdded()) return;
                Context current = getContext();
                if (current == null) return;
                if (hidden.isEmpty()) {
                    AppNotice.show(current, getString(R.string.settings_app_drawer_hidden_apps_none), false);
                    return;
                }
                showHiddenAppsDialog(current, provider, hidden);
            });
        });
    }

    private void showHiddenAppsDialog(@NonNull Context context,
            @NonNull com.termux.app.launcher.data.LauncherAppDataProvider provider,
            @NonNull List<com.termux.app.launcher.model.LauncherAppEntry> hidden) {
        CharSequence[] labels = new CharSequence[hidden.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = hidden.get(i).label;
        boolean[] picked = new boolean[labels.length];
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setTitle(R.string.settings_app_drawer_hidden_apps_title)
            .setMultiChoiceItems(labels, picked, (dialog, which, checked) -> picked[which] = checked)
            .setPositiveButton(R.string.settings_app_drawer_hidden_apps_show, (dialog, which) -> {
                // One store for every app: this also clears a Linux app's own drawer switch.
                for (int i = 0; i < picked.length; i++) {
                    if (picked[i]) provider.hiddenApps().setHidden(hidden.get(i).appRef, false);
                }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    @Nullable
    private String storedViewType() {
        androidx.preference.PreferenceDataStore store =
            getPreferenceManager().getPreferenceDataStore();
        if (store == null) {
            com.termux.app.fragments.settings.SegmentedPillPreference viewType = findPreference(KEY_VIEW_TYPE);
            return viewType == null ? null : viewType.getValue();
        }
        return store.getString(KEY_VIEW_TYPE, null);
    }

    /**
     * Categorization only feeds the categories drawer, so on the other two layouts the rows are
     * hidden rather than disabled: nothing on this screen could make them do anything there.
     */
    private void applyCategoryVisibility(@Nullable String viewType) {
        boolean categories = VIEW_TYPE_CATEGORIES.equals(viewType) || VIEW_TYPE_DEFAULT.equals(viewType);
        Preference sort = findPreference(KEY_CATEGORY_SORT);
        if (sort != null) sort.setVisible(categories);
        Preference refresh = findPreference(KEY_CATEGORY_REFRESH);
        if (refresh != null) refresh.setVisible(categories);
        // Categories' cards are sized by their own width rule, so Columns has nothing to set there;
        // Rows only means something to the paged grid, which scrolls nowhere else.
        Preference columns = findPreference(KEY_COLUMNS);
        if (columns != null) columns.setVisible(!VIEW_TYPE_CATEGORIES.equals(viewType));
        Preference rows = findPreference(KEY_ROWS);
        if (rows != null) rows.setVisible(VIEW_TYPE_HORIZONTAL.equals(viewType));
    }

    /**
     * Reads the chooser's apps and app sorting's plan off the main thread — a blocking package-manager
     * walk, the model store and the evidence files — then shows it.
     */
    private void openChooser(@NonNull Context context) {
        requestNotificationPermissionIfNeeded(context);
        appListExecutor.execute(() -> {
            CategorySortDialogs.Preview preview = CategorySortDialogs.preview(context);
            handler.post(() -> {
                if (!isAdded()) return;
                Context current = getContext();
                if (current == null) return;
                CategorySortDialogs.showChooser(current, preview,
                    () -> startSort(current, preview.onDevicePlan, true),
                    // The model is chosen on the feature's page.
                    () -> {
                        if (getActivity() instanceof SettingsActivity) {
                            ((SettingsActivity) getActivity()).openScreen(AppCategoriesAiPreferencesFragment.class,
                                R.string.tai_fn_name_app_categories, null);
                        }
                    },
                    () -> updateRefreshSummary(current));
            });
        });
    }

    /**
     * Re-running is the common case, so it skips the chooser — unless no usable model is installed,
     * in which case the chooser is the screen that explains why and offers the paste route. The plan
     * is read off the main thread.
     */
    private void startRefresh(@NonNull Context context) {
        appListExecutor.execute(() -> {
            LauncherCategorySortPlan plan = CategorySortDialogs.resolvePlan(context);
            // A model the RAM advises against waits for the chooser: only a tap there may load it.
            boolean runnable = CategorySortNow.isRunnable(context, plan);
            handler.post(() -> {
                if (!isAdded()) return;
                Context current = getContext();
                if (current == null) return;
                if (runnable) startSort(current, plan, false);
                else openChooser(current);
            });
        });
    }

    private void startSort(@NonNull Context context, @NonNull LauncherCategorySortPlan plan, boolean userAsked) {
        if (!plan.hasModel()) {
            openChooser(context);
            return;
        }
        Intent intent = CategorySortNow.sortIntent(context, plan, userAsked);
        ContextCompat.startForegroundService(context, intent);
        updateRefreshSummary(context);
        handler.removeCallbacks(refreshRunnable);
        handler.postDelayed(refreshRunnable, POLL_INTERVAL_MS);
    }

    private void updateRefreshSummary(@NonNull Context context) {
        CategorySortProgressPreference refresh = findPreference(KEY_CATEGORY_REFRESH);
        if (refresh == null) return;
        if (LauncherCategorySortService.isRunning()) {
            String phase = LauncherCategorySortService.getPhase();
            int processed = LauncherCategorySortService.getProcessed();
            int total = LauncherCategorySortService.getTotal();
            refresh.setSummary(getString(
                LauncherCategorySortProgress.hint(phase, processed, total), processed, total));
            refresh.setProgress(LauncherCategorySortProgress.percent(phase, processed, total), true,
                LauncherCategorySortProgress.isIndeterminate(phase));
            return;
        }
        refresh.setProgress(0, false, false);
        // A run that ended while the user was elsewhere: the row is re-created on their return, so
        // the last run's own words are what it should say, not the generic last-run line.
        String outcome = LauncherCategorySortService.getOutcome();
        if (outcome != null && !outcome.trim().isEmpty()) {
            refresh.setSummary(outcome);
            return;
        }
        LauncherCategorySortState state = new LauncherCategorySortState(context);
        if (!state.hasRun()) {
            refresh.setSummary(R.string.settings_app_drawer_category_refresh_never);
            return;
        }
        // Locale-formatted: a hardcoded pattern is wrong everywhere outside en-US.
        String lastRun = getString(R.string.settings_app_drawer_category_refresh_last_run,
            DateUtils.formatDateTime(context, state.getLastRunEpochMs(),
                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_ALL),
            state.getAppCount());
        // Apps installed since that run sit in "Other" until the next one; say how many are waiting.
        // The count is read off the main thread, so the row shows the last one meanwhile rather than
        // dropping a line and growing it back.
        refresh.setSummary(lastRunSummary(lastRun, lastWaiting));
        countWaitingApps(context, waiting -> {
            lastWaiting = waiting;
            if (!isAdded() || LauncherCategorySortService.isRunning()) return;
            String outcomeNow = LauncherCategorySortService.getOutcome();
            if (outcomeNow != null && !outcomeNow.trim().isEmpty()) return;
            CategorySortProgressPreference row = findPreference(KEY_CATEGORY_REFRESH);
            if (row != null) row.setSummary(lastRunSummary(lastRun, waiting));
        });
    }

    @NonNull
    private String lastRunSummary(@NonNull String lastRun, int waiting) {
        return waiting <= 0 ? lastRun : lastRun + "\n" + getResources().getQuantityString(
            R.plurals.settings_app_drawer_category_refresh_pending, waiting, waiting);
    }

    /**
     * The count off the provider's in-memory catalogue. A cold provider is warmed with a callback
     * that redraws the row, so the number appears a moment later rather than never.
     */
    private void countWaitingApps(@NonNull Context context, @NonNull java.util.function.IntConsumer onCount) {
        com.termux.app.launcher.data.LauncherAppDataProvider provider =
            com.termux.app.launcher.data.LauncherAppDataProvider.getInstance(context);
        List<com.termux.app.launcher.model.LauncherAppEntry> apps = provider.getAllApps();
        if (apps.isEmpty()) {
            provider.warmAsync(() -> {
                if (!isAdded()) return;
                Context current = getContext();
                if (current != null) updateRefreshSummary(current);
            });
            return;
        }
        com.termux.app.launcher.data.LauncherCategoryPendingApps.countWaitingAsync(context, apps, onCount);
    }

    /**
     * The paste route's return leg is a notification with an inline reply, so ask for the
     * permission before the chooser rather than after the user has already copied the prompt and
     * left. Denial is not fatal: the paste-back dialog still works for a user who stays here.
     */
    private void requestNotificationPermissionIfNeeded(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        if (LauncherCategoryPasteNotification.canPost(context)) return;
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED) {
            // Notifications are off for the whole app: a runtime prompt cannot fix that, and
            // sending the user to system settings mid-flow would be worse than the dialog route.
            return;
        }
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
            REQUEST_POST_NOTIFICATIONS);
    }

    private void surfaceTerminalError(@NonNull Context context) {
        String error = LauncherCategorySortService.getErrorMessage();
        if (error == null || error.trim().isEmpty()) return;
        AppNotice.show(context,
            getString(R.string.settings_app_drawer_category_sort_failed, error), true);
    }
}
