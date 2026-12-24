package com.termux.app.fragments.settings.trmx;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import androidx.preference.PreferenceViewHolder;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.termux.GraphicsAccelerationFragment;
import com.termux.app.fragments.settings.termux.InstallRunFragment;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.x11.GraphicsTestLeft;
import com.termux.app.x11.LinuxAppPartsLeft;

/**
 * Finish setting up, a card of its own above Settings' groups while something needs the user: a
 * set-up that stopped, else the parts Linux apps lack, else the graphics test they have never had.
 * It names one thing and opens it; the next one takes its place. What goes on by itself never
 * brings it up.
 */
final class FinishSettingUpRow {

    static final String KEY = "terl_finish_setting_up";

    @NonNull private final PreferenceFragmentCompat mPage;
    @NonNull private final Preference mRow;
    /** Shows or hides the row, also while a search holds the page's rows back. */
    @NonNull private final java.util.function.Consumer<Boolean> mShow;
    /** Which look is the latest; an older one's answer is dropped. */
    private int mLook;
    /** When the last install before the kept answer started; one that worked since outdates the answer. */
    private static long sLookedAfter;
    private final Runnable mChanged = this::refresh;

    /** The row itself, for the page to add under its search field. */
    @NonNull
    static Preference create(@NonNull Context context) {
        Preference row = new Preference(context) {
            @Override public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
                super.onBindViewHolder(holder);
                View icon = holder.findViewById(android.R.id.icon);
                if (!(icon instanceof ImageView) || !(icon.getParent() instanceof MaterialCardView)) return;
                // The one row that asks for something, so its glyph stands out from the groups'.
                ((MaterialCardView) icon.getParent()).setCardBackgroundColor(MaterialColors.getColor(icon,
                    com.google.android.material.R.attr.colorPrimaryContainer));
                ((ImageView) icon).setImageTintList(ColorStateList.valueOf(MaterialColors.getColor(icon,
                    com.google.android.material.R.attr.colorOnPrimaryContainer)));
            }
        };
        row.setKey(KEY);
        row.setPersistent(false);
        row.setIcon(R.drawable.ic_ms_build);
        row.setTitle(R.string.finish_setup_title);
        row.setVisible(false);
        return row;
    }

    FinishSettingUpRow(@NonNull PreferenceFragmentCompat page, @NonNull Preference row,
                       @NonNull java.util.function.Consumer<Boolean> show) {
        mPage = page;
        mRow = row;
        mShow = show;
        say();
        page.getLifecycle().addObserver(new DefaultLifecycleObserver() {
            @Override public void onResume(@NonNull LifecycleOwner owner) {
                Context context = page.getContext();
                if (context == null) return;
                com.termux.app.setup.progress.SetupProgress.get(context).watch(mChanged);
                refresh();
            }

            @Override public void onPause(@NonNull LifecycleOwner owner) {
                if (page.getContext() != null) com.termux.app.setup.progress.SetupProgress.get(page.getContext()).unwatch(mChanged);
            }
        });
    }

    /** Says what is known now, then looks for missing parts again. */
    private void refresh() {
        Context context = mPage.getContext();
        if (context == null) return;
        say();
        int look = ++mLook;
        InstallRun run = InstallRun.get(context);
        long after = run.isRunning() ? 0 : run.startedAtMs();
        com.termux.app.setup.MesaFirstSetup.CardState graphics = com.termux.app.setup.MesaSetupRun.cardState(context);
        boolean graphicsComing = graphics == com.termux.app.setup.MesaFirstSetup.CardState.INSTALLING
            || graphics == com.termux.app.setup.MesaFirstSetup.CardState.WAITING;
        LinuxAppPartsLeft.look(context, graphicsComing, () -> {
            sLookedAfter = after;
            if (look == mLook && mPage.isAdded()) say();
        });
    }

    private void say() {
        Context context = mPage.getContext();
        if (context == null) return;
        com.termux.app.setup.progress.SetupStatus stopped = com.termux.app.setup.progress.SetupProgress.get(context).needsUser();
        // An install of the missing pieces that failed: what is still missing says more than that.
        boolean ofPieces = stopped != null && stopped.job != null && stopped.job.kind == InstallJob.Kind.MISSING;
        InstallRun run = InstallRun.get(context);
        // Idle too: Done on the install screen puts the finished run away.
        boolean outdated = (run.state() == InstallRun.State.DONE || run.state() == InstallRun.State.IDLE)
            && run.startedAtMs() != sLookedAfter;
        LinuxAppPartsLeft parts = (stopped != null && !ofPieces) || installing(run) || outdated ? null
            : LinuxAppPartsLeft.last(context);
        if (parts != null) {
            mRow.setSummary(parts.text(context));
            mRow.setOnPreferenceClickListener(tapped -> {
                offer(mPage.requireActivity(), parts, stopped);
                return true;
            });
        } else if (stopped != null) {
            mRow.setSummary(com.termux.app.setup.progress.SetupProgress.text(context, stopped));
            mRow.setOnPreferenceClickListener(tapped -> {
                resume(mPage.requireActivity(), stopped);
                return true;
            });
        }
        boolean test = stopped == null && parts == null && !installing(run)
            && !run.holdsKind(InstallJob.Kind.GRAPHICS_TEST) && GraphicsTestLeft.last(context);
        if (test) {
            mRow.setSummary(R.string.finish_setup_graphics_test);
            mRow.setOnPreferenceClickListener(tapped -> {
                offerTest((SettingsActivity) mPage.requireActivity());
                return true;
            });
        }
        mShow.accept(stopped != null || parts != null || test);
    }

    /** An install that may be bringing the parts runs or waits. */
    private static boolean installing(@NonNull InstallRun run) {
        return run.holdsKind(InstallJob.Kind.MISSING) || run.holdsKind(InstallJob.Kind.LINUX_APPS)
            || run.holdsKind(InstallJob.Kind.DESKTOP_INSTALL);
    }

    /** The graphics test: to its page, which says what it does before it starts, or hear no more of it. */
    private void offerTest(@NonNull SettingsActivity settings) {
        new MaterialAlertDialogBuilder(settings)
            .setTitle(R.string.finish_setup_graphics_test)
            .setMessage(R.string.finish_setup_graphics_test_message)
            .setNegativeButton(R.string.finish_setup_hide, (dialog, which) -> {
                GraphicsTestLeft.hide(settings);
                say();
            })
            .setPositiveButton(R.string.action_hyperlink_open, (dialog, which) -> settings.openScreen(
                GraphicsAccelerationFragment.class, R.string.settings_x11_gpu_title, null))
            .show();
    }

    /** The set-up that stopped: go on with it, or hear no more of it. */
    private void resume(@NonNull Context context, @NonNull com.termux.app.setup.progress.SetupStatus stopped) {
        if (stopped.about == com.termux.app.setup.progress.SetupStatus.About.TERMINAL) {
            // Nothing works without it, so there is nothing to decline.
            com.termux.app.setup.progress.SetupProgress.open(context, stopped);
            return;
        }
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.finish_setup_title)
            .setMessage(com.termux.app.setup.progress.SetupProgress.text(context, stopped))
            .setNegativeButton(R.string.finish_setup_hide,
                (dialog, which) -> {
                    com.termux.app.setup.progress.SetupProgress.get(context).dismiss(stopped);
                    say();
                })
            .setPositiveButton(R.string.setup_cards_continue,
                (dialog, which) -> com.termux.app.setup.progress.SetupProgress.open(context, stopped))
            .show();
    }

    /** What would be installed, before anything downloads; {@code failed} is the last try, if it stopped. */
    private void offer(@NonNull Context context, @NonNull LinuxAppPartsLeft parts,
                       @Nullable com.termux.app.setup.progress.SetupStatus failed) {
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.linux_app_pieces_title)
            .setMessage(context.getString(R.string.finish_setup_linux_message, parts.names(context)))
            .setNegativeButton(R.string.finish_setup_hide, (dialog, which) -> {
                parts.hide(context);
                if (failed != null) com.termux.app.setup.progress.SetupProgress.get(context).dismiss(failed);
                say();
            })
            .setPositiveButton(R.string.settings_install_action,
                (dialog, which) -> InstallRunFragment.run(context, parts.job(context)))
            .show();
    }
}
