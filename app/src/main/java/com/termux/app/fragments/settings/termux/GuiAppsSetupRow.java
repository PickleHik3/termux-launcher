package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.termux.R;
import com.termux.app.AppEdition;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.wayland.LinuxDisplayBackend;
import com.termux.app.x11.GuiAppsSetupGuide;
import com.termux.app.x11.LinuxAppsMissingOffer;

/**
 * The Set up Linux apps row, on either Settings page that has it. At rest it says what its page
 * says; once a finished set-up turns out to lack pieces for the display Linux apps open in, it
 * says so. While the set-up runs or waits, and when it ended unseen, it says that instead, and a
 * tap opens the run or the guide's next step.
 */
public final class GuiAppsSetupRow {

    @NonNull private final PreferenceFragmentCompat mPage;
    /** Which refresh is the latest; an older look's answer is dropped. */
    private int mLook;
    @Nullable private Preference mRow;
    @Nullable private java.util.function.Supplier<CharSequence> mResting;
    @Nullable private LinuxDisplayBackend mDisplay;
    private int mSaid;
    private final InstallRun.Listener mRunChanged = this::runChanged;

    public GuiAppsSetupRow(@NonNull PreferenceFragmentCompat page) {
        mPage = page;
        page.getLifecycle().addObserver(new DefaultLifecycleObserver() {
            @Override public void onResume(@NonNull LifecycleOwner owner) {
                if (page.getContext() != null) InstallRun.get(page.getContext()).addListener(mRunChanged);
            }

            @Override public void onPause(@NonNull LifecycleOwner owner) {
                if (page.getContext() != null) InstallRun.get(page.getContext()).removeListener(mRunChanged);
            }
        });
    }

    /** The run moved on: the row is put right without a new look for missing pieces, unless it ended. */
    private void runChanged() {
        Context context = mPage.getContext();
        if (mRow == null || mResting == null || mDisplay == null || context == null || said(context, mDisplay) == mSaid) return;
        refresh(mRow, mResting, mDisplay);
    }

    /** What the last install gives the row to say, or 0. */
    private static int said(@NonNull Context context, @NonNull LinuxDisplayBackend display) {
        InstallRun run = InstallRun.get(context);
        InstallJob job = run.job();
        boolean ours = job != null && job.kind == InstallJob.Kind.LINUX_APPS;
        if (run.holdsKind(InstallJob.Kind.LINUX_APPS)) {
            return run.isRunning() && ours ? R.string.settings_gui_apps_row_running
                : R.string.settings_gui_apps_row_waiting;
        }
        SharedPreferences prefs = GuiAppsSetupGuide.preferences(context);
        GuiAppsSetupGuide.Stage stage = GuiAppsSetupGuide.unseen(prefs)
            ? GuiAppsSetupGuide.stage(prefs, AppEdition.of(context.getPackageName()), display, false)
            : GuiAppsSetupGuide.Stage.NONE;
        if (stage == GuiAppsSetupGuide.Stage.INSTALLED) return R.string.settings_gui_apps_row_next_step;
        // Also one the first-launch setup started, which the guide has no record of.
        return stage == GuiAppsSetupGuide.Stage.UNFINISHED || (ours && run.canRetry())
            ? R.string.settings_gui_apps_row_unfinished : 0;
    }

    /**
     * The display was just changed on this page: when it lacks pieces, a card offers Set up Linux
     * apps (at the step that installs; the choice is already stored) or Not now (the row keeps
     * saying so). When it lacks none, Wayland Display's card offers the graphics test instead, until
     * the phone has had one. Main thread.
     */
    public void offerOnSwitch(@NonNull LinuxDisplayBackend display) {
        Context context = mPage.getContext();
        if (context == null) return;
        LinuxAppsMissingOffer.lookAnyTime(context, display, missing -> {
            Context now = mPage.getContext();
            if (now == null || !mPage.isAdded() || LinuxDisplayBackend.current(now) != display) return;
            if (missing == null) {
                if (display == LinuxDisplayBackend.WAYLAND) offerTest(now);
                return;
            }
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(now)
                .setTitle(display == LinuxDisplayBackend.WAYLAND
                    ? R.string.settings_gui_apps_switch_title_wayland
                    : R.string.settings_gui_apps_switch_title_x11)
                .setMessage(R.string.settings_gui_apps_switch_message)
                .setNegativeButton(R.string.settings_gui_apps_switch_later, null)
                .setPositiveButton(R.string.settings_gui_apps_switch_setup, (d, which) -> {
                    android.app.Activity activity = mPage.getActivity();
                    if (!(activity instanceof com.termux.app.activities.SettingsActivity)) return;
                    android.os.Bundle args = new android.os.Bundle();
                    args.putString(GuiAppsSetupGuideFragment.ARG_STEP, GuiAppsSetupGuide.Step.COMMAND.name());
                    ((com.termux.app.activities.SettingsActivity) activity).openScreen(
                        GuiAppsSetupGuideFragment.class, R.string.settings_gui_apps_title, args);
                })
                .show();
        });
    }

    private void offerTest(@NonNull Context context) {
        com.termux.app.x11.GraphicsTestLeft.lookForWayland(context, offer -> {
            Context now = mPage.getContext();
            if (!offer || now == null || !mPage.isAdded()
                || LinuxDisplayBackend.current(now) != LinuxDisplayBackend.WAYLAND
                || InstallRun.get(now).holdsKind(InstallJob.Kind.GRAPHICS_TEST)) return;
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(now)
                .setTitle(R.string.finish_setup_graphics_test)
                .setMessage(R.string.finish_setup_graphics_test_message)
                .setNegativeButton(R.string.settings_gui_apps_switch_later, null)
                .setPositiveButton(R.string.action_hyperlink_open, (d, which) -> {
                    if (mPage.getActivity() instanceof com.termux.app.activities.SettingsActivity) {
                        ((com.termux.app.activities.SettingsActivity) mPage.getActivity()).openScreen(
                            GraphicsAccelerationFragment.class, R.string.settings_x11_gpu_title, null);
                    }
                })
                .show();
        });
    }

    /**
     * Looks for what {@code display} lacks, then puts {@code row} at rest ({@code resting}) or says
     * what is missing. The row keeps what it says until the answer comes, so it never changes
     * height twice for one look. Main thread.
     */
    public void refresh(@Nullable Preference row, @NonNull java.util.function.Supplier<CharSequence> resting,
                        @NonNull LinuxDisplayBackend display) {
        final int look = ++mLook;
        Context context = mPage.getContext();
        if (row == null || context == null) return;
        mRow = row;
        mResting = resting;
        mDisplay = display;
        mSaid = said(context, display);
        if (mSaid != 0) {
            row.setSummary(mSaid);
            // The run while there is one to show; else the row opens the guide, at its next step.
            InstallJob job = InstallRun.get(context).job();
            boolean run = InstallRun.get(context).holdsKind(InstallJob.Kind.LINUX_APPS)
                || (mSaid == R.string.settings_gui_apps_row_unfinished
                    && job != null && job.kind == InstallJob.Kind.LINUX_APPS
                    && InstallRun.get(context).canRetry());
            row.setOnPreferenceClickListener(!run ? null : tapped -> {
                if (mPage.getActivity() != null) InstallRunFragment.open(mPage.getActivity());
                return true;
            });
            return;
        }
        LinuxAppsMissingOffer.lookAnyTime(context, display, missing -> {
            Context now = mPage.getContext();
            // A later refresh (the display changed meanwhile) owns the row.
            if (now == null || !mPage.isAdded() || look != mLook) return;
            if (missing == null) {
                row.setSummary(resting.get());
                row.setOnPreferenceClickListener(null);
                return;
            }
            // The row says what the display needs and opens the guide, which installs it.
            row.setSummary(now.getString(display == LinuxDisplayBackend.WAYLAND
                ? R.string.settings_gui_apps_row_missing_wayland
                : R.string.settings_gui_apps_row_missing_x11));
            row.setOnPreferenceClickListener(null);
        });
    }
}
