package com.termux.app.fragments.settings.termux;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.termux.R;
import com.termux.app.wayland.LinuxDisplayBackend;
import com.termux.app.x11.GuiAppsSetupGuide;
import com.termux.app.x11.LinuxAppsMissingOffer;

/**
 * The Set up Linux apps row, on either Settings page that has it. At rest it says what its page
 * says; once a finished set-up turns out to lack pieces for the display Linux apps open in, it
 * says so and a tap installs them in place of opening the guide.
 */
public final class GuiAppsSetupRow {

    @NonNull private final PreferenceFragmentCompat mPage;
    /** Which refresh is the latest; an older look's answer is dropped. */
    private int mLook;

    public GuiAppsSetupRow(@NonNull PreferenceFragmentCompat page) {
        mPage = page;
    }

    /**
     * The display was just changed on this page: when it lacks pieces, a card offers Set up Linux
     * apps (at the step that installs; the choice is already stored) or Not now (the row keeps
     * saying so). Main thread.
     */
    public void offerOnSwitch(@NonNull LinuxDisplayBackend display) {
        Context context = mPage.getContext();
        if (context == null) return;
        LinuxAppsMissingOffer.lookAnyTime(context, display, missing -> {
            Context now = mPage.getContext();
            if (missing == null || now == null || !mPage.isAdded()
                || LinuxDisplayBackend.current(now) != display) return;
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

    /**
     * Looks for what {@code display} lacks, then puts {@code row} at rest ({@code resting}) or says
     * what is missing. The row keeps what it says until the answer comes, so it never changes
     * height twice for one look. Main thread.
     */
    public void refresh(@Nullable Preference row, @Nullable CharSequence resting,
                        @NonNull LinuxDisplayBackend display) {
        final int look = ++mLook;
        Context context = mPage.getContext();
        if (row == null || context == null) return;
        LinuxAppsMissingOffer.lookAnyTime(context, display, missing -> {
            Context now = mPage.getContext();
            // A later refresh (the display changed meanwhile) owns the row.
            if (now == null || !mPage.isAdded() || look != mLook) return;
            if (missing == null) {
                row.setSummary(resting);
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
