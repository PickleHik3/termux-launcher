package com.termux.app.setup;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;

import com.google.android.material.checkbox.MaterialCheckBox;
import com.termux.R;
import com.termux.app.AppEdition;
import com.termux.app.fragments.settings.termux.GuiAppsSetupGuideFragment;
import com.termux.app.fragments.settings.termux.InstallRunFragment;
import com.termux.app.install.PackageEstimate;
import com.termux.app.install.PackageEstimates;
import com.termux.app.x11.GuiAppsSetup;
import com.termux.app.x11.GuiAppsSetupGuide;

import java.util.List;
import java.util.Map;

/**
 * Linux apps: whether to set them up when the flow ends, and which to start with. The apps ticked are
 * the Linux guide's own picks, so its page and this one always agree.
 */
final class LinuxAppsSection implements SetupSection {

    /** The apps' ticks while nothing is to be installed: what would be, not what will. */
    private static final float OFF_ALPHA = 0.5f;

    @Nullable private SetupState mState;
    /** What the apps picked would download, while the page is up. */
    @Nullable private TextView mSize;
    private final Runnable mSized = this::showSize;
    private boolean mLeftForGuide;

    @Override
    public int nameRes() {
        return R.string.first_setup_gui_title;
    }

    /** Whether they are to be set up, as a choice reads. */
    @NonNull
    static String value(@NonNull Context context, @NonNull FlowPicks picks, @NonNull FirstTimeSetupPlan.Facts facts) {
        return context.getString(facts.linuxDone ? R.string.first_setup_installed_note
            : facts.linuxOnTheWay ? R.string.flow_linux_installing
            : picks.guiApps ? R.string.flow_linux_on : R.string.flow_linux_off);
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        mState = state;
        mSize = null;
        FlowPicks picks = state.picks();
        FirstTimeSetupPlan.Facts facts = FirstTimeSetupFacts.read(context, state.updater());
        LinearLayout page = FlowRows.page(context);
        FlowRows.heading(page, R.string.first_setup_gui_title, R.string.first_setup_gui_line);
        LinearLayout section = FlowRows.section(page, 0);
        if (facts.linuxDone || facts.linuxOnTheWay) {
            picks.guiApps = false;
            FlowRows.row(section, facts.linuxDone ? R.string.first_setup_installed
                : R.string.first_setup_linux_on_the_way, 0).withTick(facts.linuxDone).onTap(() -> {
                    if (facts.linuxDone) openGuide(context);
                    else {
                        mLeftForGuide = true;
                        InstallRunFragment.open(context);
                    }
                });
            return page;
        }
        FlowRows.Row install = FlowRows.row(section, R.string.flow_linux_install, 0);
        LinearLayout apps = FlowRows.page(context);
        install.withSwitch(picks.guiApps, (button, on) -> {
            picks.guiApps = on;
            apps.setAlpha(on ? 1f : OFF_ALPHA);
        });
        install.onTap(() -> {
            if (install.toggle != null) install.toggle.toggle();
        });
        apps.setAlpha(picks.guiApps ? 1f : OFF_ALPHA);
        int side = SetupUi.dp(context, 16);
        apps.setPadding(side, 0, side, SetupUi.dp(context, 8));
        section.addView(apps, SetupUi.matchWrap(0));
        addApps(context, state.picks(), apps, install, facts);
        TextView more = SetupUi.text(context, 15f, false, SetupUi.accent(page));
        more.setText(R.string.first_setup_linux_more);
        more.setGravity(Gravity.CENTER_VERTICAL);
        more.setMinHeight(SetupUi.dp(context, 48));
        more.setPadding(side, 0, side, 0);
        more.setFocusable(true);
        more.setOnClickListener(view -> openGuide(context));
        page.addView(more, SetupUi.matchWrap(SetupUi.dp(context, 4)));
        return page;
    }

    private void addApps(@NonNull Context context, @NonNull FlowPicks picks, @NonNull LinearLayout apps,
                         @NonNull FlowRows.Row install, @NonNull FirstTimeSetupPlan.Facts facts) {
        SharedPreferences guide = GuiAppsSetupGuide.preferences(context);
        AppEdition edition = facts.edition;
        GuiAppsSetupGuide.Choices choices = GuiAppsSetupGuide.read(guide, edition);
        if (facts.linuxNeedsAccount) {
            FlowRows.body(apps, context.getString(R.string.first_setup_linux_account,
                GuiAppsSetupGuide.systemName(context, choices)), 0);
            return;
        }
        for (GuiAppsSetup.StarterApp app : GuiAppsSetupGuide.startersOffered(edition, choices.route)) {
            MaterialCheckBox box = new MaterialCheckBox(context);
            box.setText(context.getString(R.string.first_setup_linux_app,
                context.getString(GuiAppsSetupGuideFragment.starterTitle(app)),
                GuiAppsSetup.starterAppName(choices.route, choices.distro, app)));
            box.setTextColor(SetupUi.onSurface(apps));
            box.setMinHeight(SetupUi.dp(context, 48));
            box.setChecked(choices.starters.contains(app));
            box.setOnCheckedChangeListener((button, on) -> {
                tick(guide, picks, GuiAppsSetupGuide.KEY_STARTER_PREFIX + app.key, on);
                // Ticking an app is asking for it.
                if (on && install.toggle != null) install.toggle.setChecked(true);
                showSize();
            });
            apps.addView(box, SetupUi.matchWrap(0));
        }
        if (choices.desktop != null)
            FlowRows.body(apps, context.getString(R.string.first_setup_linux_app,
                context.getString(R.string.settings_gui_apps_starter_desktop), choices.desktop.name), 6);
        mSize = FlowRows.body(apps, "", 6);
        ViewCompat.setAccessibilityLiveRegion(mSize, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE);
    }

    private void openGuide(@NonNull Context context) {
        mLeftForGuide = true;
        context.startActivity(GuiAppsSetupGuideFragment.intent(context));
    }

    /** What the apps picked would download. Asked only while the page is up: working it out fetches lists. */
    private void showSize() {
        TextView view = mSize;
        if (view == null) return;
        Context context = view.getContext();
        List<String> packages = GuiAppsSetupGuide.packages(context);
        view.setText(packages == null ? context.getString(R.string.settings_gui_apps_size_unknown)
            : PackageEstimate.text(context, PackageEstimates.get().of(context, packages)));
    }

    @Override
    public void onShown() {
        PackageEstimates.get().watch(mSized);
        showSize();
    }

    @Override
    public void onHidden() {
        PackageEstimates.get().unwatch(mSized);
        mSize = null;
    }

    /** Back from the guide, whose picks may have changed, or whose install may be running. */
    @Override
    public void onResumed() {
        SetupState.Actions actions = mState == null ? null : mState.actions();
        if (!mLeftForGuide || actions == null) {
            // The network may have come back.
            showSize();
            return;
        }
        mLeftForGuide = false;
        PackageEstimates.get().forget();
        actions.refresh();
    }

    /** Ticks {@code key} in the guide, keeping what it was for a flow that is left. */
    static void tick(@NonNull SharedPreferences guide, @NonNull FlowPicks picks, @NonNull String key, boolean on) {
        if (!picks.linuxTicksBefore.containsKey(key))
            picks.linuxTicksBefore.put(key, guide.contains(key) ? (Boolean) guide.getBoolean(key, false) : null);
        guide.edit().putBoolean(key, on).apply();
    }

    /** The flow was left: the guide's ticks go back to what they were before it. */
    static void untick(@NonNull SharedPreferences guide, @NonNull FlowPicks picks) {
        if (picks.linuxTicksBefore.isEmpty()) return;
        SharedPreferences.Editor edit = guide.edit();
        for (Map.Entry<String, Boolean> before : picks.linuxTicksBefore.entrySet()) {
            if (before.getValue() == null) edit.remove(before.getKey());
            else edit.putBoolean(before.getKey(), before.getValue());
        }
        edit.apply();
        picks.linuxTicksBefore.clear();
    }
}
