package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.termux.app.AppEdition;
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
     * Looks for what {@code display} lacks, then puts {@code row} at rest ({@code resting}) or says
     * what is missing. The row keeps what it says until the answer comes, so it never changes
     * height twice for one look. Main thread.
     */
    public void refresh(@Nullable Preference row, @Nullable CharSequence resting,
                        @NonNull LinuxDisplayBackend display) {
        final int look = ++mLook;
        Context context = mPage.getContext();
        if (row == null || context == null) return;
        LinuxAppsMissingOffer.look(context, display, missing -> {
            Context now = mPage.getContext();
            // A later refresh (the display changed meanwhile) owns the row.
            if (now == null || !mPage.isAdded() || look != mLook) return;
            if (missing == null) {
                row.setSummary(resting);
                row.setOnPreferenceClickListener(null);
                return;
            }
            SharedPreferences prefs = GuiAppsSetupGuide.preferences(now);
            row.setSummary(GuiAppsSetupGuide.rowSummary(now, prefs,
                AppEdition.of(now.getPackageName()), missing, display));
            row.setOnPreferenceClickListener(tapped -> {
                Context host = mPage.getContext();
                if (host == null) return true;
                InstallRunFragment.runMissing(host, display, () -> refresh(row, resting, display));
                return true;
            });
        });
    }
}
