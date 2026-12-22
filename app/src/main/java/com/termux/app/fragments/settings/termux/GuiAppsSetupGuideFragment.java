package com.termux.app.fragments.settings.termux;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.radiobutton.MaterialRadioButton;
import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.material.M3;
import com.termux.app.AppEdition;
import com.termux.app.x11.DistroSetupStore;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.install.PackageEstimate;
import com.termux.app.x11.GuiAppsSetup;
import com.termux.app.x11.LinuxAppsNeeds;
import com.termux.app.x11.GuiAppsSetupGuide;
import com.termux.app.x11.GuiAppsSetupGuide.Step;
import com.termux.app.x11.X11GpuProbe;
import com.termux.app.x11.X11GpuProfileStore;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Set up Linux apps: a stepped guide, one decision per screen. The steps that exist depend on the
 * edition and on the source picked ({@link GuiAppsSetupGuide#stepsFor}); the progress line counts
 * only those.
 *
 * <p>The Install step builds the command with {@link GuiAppsSetup} and runs it on the install
 * screen ({@link InstallRunFragment}), with the graphics for this phone after it
 * ({@link LinuxAppsNeeds#setupJob}). The distro route asks for the Linux account there: the
 * name is kept for next time, the password only in this page. Every choice is written straight
 * to the launcher's own preferences, so the guide opens on what was picked last time.
 */
@Keep
public class GuiAppsSetupGuideFragment extends Fragment {

    /** Test seam: the edition to behave as, instead of the one the package name says. */
    @VisibleForTesting static final String ARG_EDITION = "edition";
    /** Opens at this {@link Step} (its name), as the display switch card does. */
    static final String ARG_STEP = "step";
    private static final String STATE_STEP = "gui_apps_guide_step";
    private static final String NIX_DOCS_URL =
        "https://github.com/PickleHik3/termux-launcher/blob/dev/docs/en/Nix_Package_Management.md";

    /** The Intent that opens the guide from outside Settings. */
    @NonNull
    public static Intent intent(@NonNull Context context) {
        return SettingsActivity.createFragmentIntent(context,
            GuiAppsSetupGuideFragment.class, R.string.settings_gui_apps_title);
    }

    private AppEdition mEdition = AppEdition.TERMUX;
    private SharedPreferences mPrefs;
    @Nullable private Step mStep;
    private String mUser = GuiAppsSetup.DEFAULT_USER;
    /** Typed into the Install step and handed to the run; never stored. */
    private String mPassword = "";
    @Nullable private MaterialButton mInstall;
    @Nullable private LinearLayout mProgress;
    @Nullable private LinearLayout mBody;
    @Nullable private ScrollView mScroll;
    @Nullable private View mFooter;
    @Nullable private MaterialButton mBack;
    @Nullable private MaterialButton mNext;
    @Nullable private TextView mGraphicsSummary;
    /** What the Install step was drawn for; a run that moves on redraws it. */
    @Nullable private GuiAppsSetupGuide.Stage mStage;
    private final InstallRun.Listener mRunChanged = this::updateStage;

    private final ExecutorService mProbeExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "gui-apps-gpu-probe");
        thread.setDaemon(true);
        return thread;
    });
    /** Distros already installed, read off the main thread; empty until the read lands. */
    private java.util.Set<GuiAppsSetup.Distro> mInstalled = java.util.Collections.emptySet();
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    /** What the picks would download, over Back and Next: beside the action, wherever the list stands. */
    @Nullable private TextView mEstimateView;
    /** Sizes worked out since the guide was last in front, by the packages they are for. */
    private final java.util.Map<java.util.List<String>, PackageEstimate> mEstimates = new java.util.HashMap<>();
    private boolean mEstimating;
    /** Its own thread: the first estimate fetches package lists, and the others must not wait for it. */
    private final ExecutorService mEstimateExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "gui-apps-estimate");
        thread.setDaemon(true);
        return thread;
    });
    private final OnBackPressedCallback mBackCallback = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { back(); }
    };

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requireActivity().getOnBackPressedDispatcher().addCallback(this, mBackCallback);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        Context context = inflater.getContext();
        Bundle args = getArguments();
        String override = args == null ? null : args.getString(ARG_EDITION);
        mEdition = override != null ? AppEdition.valueOf(override)
            : AppEdition.of(context.getPackageName());
        mPrefs = GuiAppsSetupGuide.preferences(context);
        String storedUser = mPrefs.getString(GuiAppsSetupGuide.KEY_USER, null);
        mUser = GuiAppsSetup.isValidUser(storedUser) ? storedUser : GuiAppsSetup.DEFAULT_USER;
        String asked = args == null ? null : args.getString(ARG_STEP);
        if (asked != null) {
            try {
                mStep = Step.valueOf(asked);
            } catch (IllegalArgumentException ignored) {
                // The first step it is.
            }
        }
        if (savedInstanceState != null) {
            String saved = savedInstanceState.getString(STATE_STEP);
            if (saved != null) mStep = Step.valueOf(saved);
        }
        // An install under way, or one whose end was not seen here yet: straight to it.
        if (mStep == null && !steps().isEmpty()) {
            GuiAppsSetupGuide.Stage stage = stage(context);
            if (stage == GuiAppsSetupGuide.Stage.UNDER_WAY
                || (stage != GuiAppsSetupGuide.Stage.NONE && GuiAppsSetupGuide.unseen(mPrefs))) {
                mStep = Step.COMMAND;
            }
        }

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);

        mProgress = new LinearLayout(context);
        mProgress.setOrientation(LinearLayout.HORIZONTAL);
        mProgress.setGravity(Gravity.CENTER_VERTICAL);
        mProgress.setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 8));
        root.addView(mProgress, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mScroll = new ScrollView(context);
        mBody = new LinearLayout(context);
        mBody.setOrientation(LinearLayout.VERTICAL);
        mBody.setPadding(dp(context, 16), dp(context, 16), dp(context, 16), dp(context, 16));
        mScroll.addView(mBody, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(mScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 16));
        mBack = new MaterialButton(context);
        mBack.setText(R.string.settings_gui_apps_back);
        styleText(mBack);
        mBack.setOnClickListener(v -> back());
        footer.addView(mBack, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        footer.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1f));
        mNext = new MaterialButton(context);
        mNext.setMinWidth(dp(context, 96));
        mNext.setOnClickListener(v -> next());
        footer.addView(mNext, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mFooter = footer;
        mEstimateView = new TextView(context);
        mEstimateView.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
        mEstimateView.setTextColor(M3.onSurfaceVariant(context));
        mEstimateView.setPadding(dp(context, 16), dp(context, 8), dp(context, 16), 0);
        mEstimateView.setVisibility(View.GONE);
        ViewCompat.setAccessibilityLiveRegion(mEstimateView, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(mEstimateView, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(footer, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        render();
        return root;
    }

    /** A text button: no fill, no outline, primary label. */
    private static void styleText(@NonNull MaterialButton button) {
        int primary = M3.primary(button.getContext());
        button.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
        button.setTextColor(primary);
        button.setRippleColor(ColorStateList.valueOf(M3.stateLayer(primary, M3.STATE_PRESSED)));
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (mStep != null) outState.putString(STATE_STEP, mStep.name());
    }

    @Override
    public void onResume() {
        super.onResume();
        Activity activity = getActivity();
        if (activity != null) activity.setTitle(R.string.settings_gui_apps_title);
        // Every return, so a pick made on the Graphics acceleration page shows at once.
        if (mStep == Step.GRAPHICS) probeGpu();
        // Back from the install screen: the step says how the run went, or that it goes on.
        updateStage();
        // Something may have been installed, or the network come back, since.
        mEstimates.clear();
        showEstimate();
        if (getContext() != null) InstallRun.get(getContext()).addListener(mRunChanged);
        loadInstalled();
    }

    @Override
    public void onPause() {
        if (getContext() != null) InstallRun.get(getContext()).removeListener(mRunChanged);
        super.onPause();
    }

    @NonNull
    private GuiAppsSetupGuide.Stage stage(@NonNull Context context) {
        return GuiAppsSetupGuide.stage(mPrefs, mEdition, GuiAppsSetupGuide.chosenDisplay(context),
            settingUp(context));
    }

    private void updateStage() {
        TextView size = mEstimateView;
        if (mStep == Step.STARTERS && size != null
            && (size.getVisibility() == View.VISIBLE) == settingUp(size.getContext())) {
            mEstimates.clear();
            showEstimate();
        }
        if (mStep != Step.COMMAND || mBody == null || stage(mBody.getContext()) == mStage) return;
        mEstimates.clear();
        render();
    }

    @Override
    public void onDestroy() {
        mProbeExecutor.shutdownNow();
        mEstimateExecutor.shutdownNow();
        super.onDestroy();
    }

    // ---- state -------------------------------------------------------------------------------

    @NonNull
    @VisibleForTesting
    List<Step> steps() {
        return GuiAppsSetupGuide.stepsFor(mEdition, GuiAppsSetupGuide.read(mPrefs, mEdition).route);
    }

    @VisibleForTesting
    @Nullable
    Step currentStep() {
        return mStep;
    }

    @VisibleForTesting
    void goTo(@NonNull Step step) {
        mStep = step;
        render();
    }

    private void next() {
        List<Step> steps = steps();
        int at = steps.indexOf(mStep);
        if (at < 0 || at == steps.size() - 1) {
            doneGuide();
            return;
        }
        goTo(steps.get(at + 1));
    }

    private void back() {
        List<Step> steps = steps();
        int at = steps.indexOf(mStep);
        if (at > 0) {
            goTo(steps.get(at - 1));
            return;
        }
        // The first step: Back leaves the guide, as it would any page.
        mBackCallback.setEnabled(false);
        FragmentActivity activity = getActivity();
        if (activity != null) activity.getOnBackPressedDispatcher().onBackPressed();
    }

    /**
     * Done closes the guide and goes to the home screen, where the graphics check then runs (it
     * needs the home screen in front, and the install finished). Skip and Back run no check.
     */
    private void doneGuide() {
        FragmentActivity activity = getActivity();
        if (activity == null) return;
        if (mEdition == AppEdition.TERMUX) {
            Context app = activity.getApplicationContext();
            com.termux.app.x11.GuiAppsGraphicsCheck.arm(app);
            // The launcher's own home screen, by its home intent.
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setPackage(app.getPackageName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                activity.startActivity(home);
            } catch (RuntimeException e) {
                // Home stays where it is; the check waits for the next time it is in front.
            }
        }
        finishGuide();
    }

    /** Skip closes the guide; so does Done, after arming the check. */
    private void finishGuide() {
        FragmentActivity activity = getActivity();
        if (activity == null) return;
        left(activity, mPrefs);
        mBackCallback.setEnabled(false);
        activity.getOnBackPressedDispatcher().onBackPressed();
    }

    /** Done or Skip; how an install still under way ends has not been seen by anyone yet. */
    @VisibleForTesting
    static void left(@NonNull Context context, @NonNull SharedPreferences prefs) {
        if (!settingUp(context)) GuiAppsSetupGuide.seen(prefs);
    }

    // ---- drawing -----------------------------------------------------------------------------

    private void render() {
        if (mBody == null || mProgress == null || mNext == null || mBack == null
            || mFooter == null) return;
        Context context = mBody.getContext();
        mBody.removeAllViews();
        mProgress.removeAllViews();
        mGraphicsSummary = null;
        mInstall = null;
        List<Step> steps = steps();
        if (steps.isEmpty()) {
            renderNix(context);
            return;
        }
        if (mStep == null || !steps.contains(mStep)) mStep = steps.get(0);
        mFooter.setVisibility(View.VISIBLE);
        mProgress.setVisibility(View.VISIBLE);
        int at = steps.indexOf(mStep);
        mBackCallback.setEnabled(at > 0);
        showEstimate();
        for (int i = 0; i < steps.size(); i++) mProgress.addView(pill(context, steps, i, at));
        boolean last = at == steps.size() - 1;
        mNext.setText(last ? R.string.settings_gui_apps_done : R.string.settings_gui_apps_next);
        switch (mStep) {
            case SOURCE: renderSource(context); break;
            case DISTRO: renderDistro(context); break;
            case STARTERS: renderStarters(context); break;
            case COMMAND: renderCommand(context); break;
            default: renderGraphics(context); break;
        }
        if (mScroll != null) mScroll.scrollTo(0, 0);
    }

    /** Draws the step again where the user has scrolled to: a pick on it, not another step. */
    private void renderInPlace() {
        int scrollY = mScroll == null ? 0 : mScroll.getScrollY();
        render();
        if (mScroll != null) mScroll.post(() -> mScroll.scrollTo(0, scrollY));
    }

    /** completed = primary, current = primary container with its label, upcoming = outline. */
    @NonNull
    private View pill(@NonNull Context context, @NonNull List<Step> steps, int index, int current) {
        Step step = steps.get(index);
        TextView pill = new TextView(context);
        pill.setGravity(Gravity.CENTER);
        pill.setSingleLine(true);
        pill.setTextAppearance(
            com.google.android.material.R.style.TextAppearance_Material3_LabelLarge);
        pill.setPadding(dp(context, 10), dp(context, 4), dp(context, 10), dp(context, 4));
        pill.setMinHeight(dp(context, 32));
        pill.setMinWidth(dp(context, 32));
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(context, 16));
        LinearLayout.LayoutParams lp;
        String name = stepName(context, step);
        if (index < current) {
            shape.setColor(M3.primary(context));
            pill.setTextColor(M3.color(context, com.google.android.material.R.attr.colorOnPrimary,
                com.google.android.material.R.color.m3_sys_color_dark_on_primary));
            pill.setText("✓");
            pill.setContentDescription(context.getString(
                R.string.settings_gui_apps_step_pill_done, index + 1, steps.size(), name));
            lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        } else if (index == current) {
            shape.setColor(M3.color(context,
                com.google.android.material.R.attr.colorPrimaryContainer,
                com.google.android.material.R.color.m3_sys_color_dark_primary_container));
            pill.setTextColor(M3.color(context,
                com.google.android.material.R.attr.colorOnPrimaryContainer,
                com.google.android.material.R.color.m3_sys_color_dark_on_primary_container));
            pill.setText((index + 1) + "  " + name);
            pill.setEllipsize(TextUtils.TruncateAt.END);
            pill.setContentDescription(context.getString(
                R.string.settings_gui_apps_step_pill, index + 1, steps.size(), name));
            // Takes what the others leave, and gives up its label's tail before anything clips.
            lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        } else {
            shape.setColor(Color.TRANSPARENT);
            shape.setStroke(dp(context, 1), M3.color(context,
                com.google.android.material.R.attr.colorOutline,
                com.google.android.material.R.color.m3_sys_color_dark_outline));
            pill.setTextColor(M3.onSurfaceVariant(context));
            pill.setText(String.valueOf(index + 1));
            pill.setContentDescription(context.getString(
                R.string.settings_gui_apps_step_pill, index + 1, steps.size(), name));
            lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        pill.setBackground(shape);
        if (index > 0) lp.setMarginStart(dp(context, 8));
        pill.setLayoutParams(lp);
        return pill;
    }

    @NonNull
    private static String stepName(@NonNull Context context, @NonNull Step step) {
        switch (step) {
            case SOURCE: return context.getString(R.string.settings_gui_apps_step_source);
            case DISTRO: return context.getString(R.string.settings_gui_apps_step_linux);
            case STARTERS: return context.getString(R.string.settings_gui_apps_step_apps);
            case COMMAND: return context.getString(R.string.settings_gui_apps_step_command);
            default: return context.getString(R.string.settings_gui_apps_step_graphics);
        }
    }

    private void heading(@NonNull Context context, int headline, int sentence) {
        TextView title = new TextView(context);
        title.setText(headline);
        title.setTextAppearance(
            com.google.android.material.R.style.TextAppearance_Material3_HeadlineSmall);
        title.setTextColor(M3.onSurface(context));
        ViewCompat.setAccessibilityHeading(title, true);
        mBody.addView(title);
        TextView body = new TextView(context);
        body.setText(sentence);
        body.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
        body.setTextColor(M3.onSurfaceVariant(context));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(context, 8);
        lp.bottomMargin = dp(context, 16);
        mBody.addView(body, lp);
    }

    private void renderSource(@NonNull Context context) {
        heading(context, R.string.settings_gui_apps_source_headline,
            R.string.settings_gui_apps_source_sentence);
        GuiAppsSetup.Route route = GuiAppsSetupGuide.read(mPrefs, mEdition).route;
        for (GuiAppsSetup.Route candidate : GuiAppsSetup.routesFor(mEdition)) {
            boolean termux = candidate == GuiAppsSetup.Route.X11_REPO;
            mBody.addView(optionCard(context,
                context.getString(termux ? R.string.settings_gui_apps_source_termux
                    : R.string.settings_gui_apps_source_linux),
                context.getString(termux ? R.string.settings_gui_apps_source_termux_summary
                    : R.string.settings_gui_apps_source_linux_summary),
                null, candidate == route, false, v -> {
                    mPrefs.edit().putString(GuiAppsSetupGuide.KEY_ROUTE, candidate.key).apply();
                    render();
                }));
        }
    }

    private void renderDistro(@NonNull Context context) {
        heading(context, R.string.settings_gui_apps_linux_headline,
            R.string.settings_gui_apps_linux_sentence);
        GuiAppsSetup.Distro picked = GuiAppsSetupGuide.read(mPrefs, mEdition).distro;
        for (GuiAppsSetup.Distro distro : GuiAppsSetup.Distro.values()) {
            int summary = distro == GuiAppsSetup.Distro.UBUNTU
                ? R.string.settings_gui_apps_distro_ubuntu_summary
                : distro == GuiAppsSetup.Distro.ARCH ? R.string.settings_gui_apps_distro_arch_summary
                : R.string.settings_gui_apps_distro_debian_summary;
            mBody.addView(optionCard(context, GuiAppsSetupGuide.distroName(context, distro),
                context.getString(summary),
                mInstalled.contains(distro)
                    ? context.getString(R.string.settings_gui_apps_installed)
                    : distro == GuiAppsSetup.Distro.DEBIAN
                    ? context.getString(R.string.settings_gui_apps_recommended) : null,
                distro == picked, false, v -> {
                    mPrefs.edit().putString(GuiAppsSetupGuide.KEY_DISTRO, distro.key).apply();
                    render();
                }));
        }
    }

    private void renderStarters(@NonNull Context context) {
        heading(context, R.string.settings_gui_apps_apps_headline,
            R.string.settings_gui_apps_apps_sentence);
        GuiAppsSetupGuide.Choices choices = GuiAppsSetupGuide.read(mPrefs, mEdition);
        for (GuiAppsSetup.StarterApp app
            : GuiAppsSetupGuide.startersOffered(mEdition, choices.route)) {
            boolean ticked = choices.starters.contains(app);
            String title = context.getString(starterTitle(app));
            // The app the command would actually fetch: Firefox ESR on Debian, Falkon on Ubuntu.
            String summary = GuiAppsSetup.starterAppName(choices.route, choices.distro, app);
            mBody.addView(optionCard(context, title, summary, null, ticked, true, v -> {
                mPrefs.edit().putBoolean(GuiAppsSetupGuide.KEY_STARTER_PREFIX + app.key, !ticked)
                    .apply();
                renderInPlace();
            }));
        }
        for (GuiAppsSetup.StarterApp app
            : GuiAppsSetupGuide.startersUnavailable(mEdition, choices.route)) {
            View card = optionCard(context, context.getString(starterTitle(app)),
                context.getString(R.string.settings_gui_apps_starter_unavailable,
                    context.getString(R.string.settings_gui_apps_source_linux)), null, false, true, v -> { });
            card.setEnabled(false);
            card.setClickable(false);
            card.setAlpha(0.6f);
            mBody.addView(card);
        }
        // Termux's route picks one desktop, or none, from what this build offers.
        java.util.List<com.termux.app.x11.DesktopCatalogue.Desktop> desktops =
            GuiAppsSetupGuide.desktopsOffered(mEdition, choices.route);
        if (!desktops.isEmpty()) {
            mBody.addView(optionCard(context, context.getString(R.string.settings_gui_apps_desktop_none),
                context.getString(R.string.settings_gui_apps_desktop_none_summary), null,
                choices.desktop == null, false, v -> pickDesktop(GuiAppsSetupGuide.DESKTOP_NONE)));
            for (com.termux.app.x11.DesktopCatalogue.Desktop desktop : desktops) {
                mBody.addView(optionCard(context, desktop.name,
                    context.getString(R.string.settings_gui_apps_starter_desktop), null,
                    choices.desktop == desktop, false, v -> pickDesktop(desktop.id)));
            }
        }
    }

    private static int starterTitle(@NonNull GuiAppsSetup.StarterApp app) {
        switch (app) {
            case BROWSER: return R.string.settings_gui_apps_starter_browser;
            case FILE_MANAGER: return R.string.settings_gui_apps_starter_files;
            case TEXT_EDITOR: return R.string.settings_gui_apps_starter_editor;
            case IMAGE_VIEWER: return R.string.settings_gui_apps_starter_images;
            case PDF_VIEWER: return R.string.settings_gui_apps_starter_pdf;
            default: return R.string.settings_gui_apps_starter_desktop;
        }
    }

    private void pickDesktop(@NonNull String id) {
        mPrefs.edit().putString(GuiAppsSetupGuide.KEY_DESKTOP, id).apply();
        renderInPlace();
    }

    private void renderCommand(@NonNull Context context) {
        heading(context, R.string.settings_gui_apps_command_headline,
            R.string.settings_gui_apps_command_sentence);
        mStage = stage(context);
        if (mStage == GuiAppsSetupGuide.Stage.INSTALLED) {
            stageCard(context, R.string.settings_gui_apps_stage_installed);
        } else if (mStage == GuiAppsSetupGuide.Stage.UNFINISHED) {
            stageCard(context, R.string.settings_gui_apps_stage_unfinished);
        }
        if (GuiAppsSetupGuide.read(mPrefs, mEdition).route == GuiAppsSetup.Route.DISTRO) {
            mBody.addView(field(context, R.string.setup_display_username, mUser, false,
                R.string.setup_display_user_error, GuiAppsSetup::isValidUser, text -> {
                    mUser = text;
                    if (GuiAppsSetup.isValidUser(text)) {
                        mPrefs.edit().putString(GuiAppsSetupGuide.KEY_USER, text).apply();
                    }
                }), fieldParams(context, 16));
            mBody.addView(field(context, R.string.setup_display_password, mPassword, true,
                R.string.setup_display_password_error, GuiAppsSetup::isValidPassword,
                text -> mPassword = text), fieldParams(context, 8));
        }
        if (com.termux.BuildConfig.WAYLAND_DISPLAY) renderDisplay(context);
        // Install is the step's one action, under the heading and the account where it is in view.
        // Installed as picked, Next is the action and this one repeats it.
        MaterialButton install = mStage == GuiAppsSetupGuide.Stage.INSTALLED
            ? new MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
            : new MaterialButton(context);
        install.setOnClickListener(v -> install(context));
        LinearLayout.LayoutParams installLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        installLp.topMargin = dp(context, 16);
        mBody.addView(install, installLp);
        mInstall = install;
        updateInstall();
        GuiAppsSetupGuide.Choices picked = GuiAppsSetupGuide.read(mPrefs, mEdition);
        if (picked.desktop != null || picked.starters.contains(GuiAppsSetup.StarterApp.DESKTOP)) {
            TextView note = new TextView(context);
            note.setText(R.string.settings_gui_apps_desktop_note);
            note.setTextAppearance(
                com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
            note.setTextColor(M3.onSurface(context));
            LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            noteLp.topMargin = dp(context, 12);
            mBody.addView(note, noteLp);
        }
    }

    /** How the last install of these picks went. */
    private void stageCard(@NonNull Context context, int text) {
        TextView card = new TextView(context);
        card.setText(text);
        card.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
        card.setTextColor(M3.onSurface(context));
        int pad = dp(context, 16);
        card.setPadding(pad, pad, pad, pad);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(M3.surfaceContainerHigh(context));
        shape.setCornerRadius(dp(context, 16));
        card.setBackground(shape);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(context, 16);
        mBody.addView(card, lp);
    }

    /**
     * Which display Linux apps open under: Wayland Display, recommended, or X11 Display. Written
     * to the same setting the Linux apps page's Display row sets, so the install below builds for it.
     */
    private void renderDisplay(@NonNull Context context) {
        boolean wayland = GuiAppsSetupGuide.chosenDisplay(context)
            == com.termux.app.wayland.LinuxDisplayBackend.WAYLAND;
        View first = optionCard(context, context.getString(R.string.settings_gui_apps_display_wayland),
            context.getString(R.string.settings_gui_apps_display_wayland_summary),
            context.getString(R.string.settings_gui_apps_recommended), wayland, false,
            v -> pickDisplay(context, com.termux.app.wayland.LinuxDisplayBackend.WAYLAND));
        ((LinearLayout.LayoutParams) first.getLayoutParams()).topMargin = dp(context, 16);
        mBody.addView(first);
        mBody.addView(optionCard(context, context.getString(R.string.settings_gui_apps_display_x11),
            context.getString(R.string.settings_gui_apps_display_x11_summary), null, !wayland, false,
            v -> pickDisplay(context, com.termux.app.wayland.LinuxDisplayBackend.X11)));
    }

    private void pickDisplay(@NonNull Context context,
                             @NonNull com.termux.app.wayland.LinuxDisplayBackend display) {
        GuiAppsSetupGuide.chooseDisplay(context, display);
        render();
    }

    /** Install, or See progress while Linux apps are being set up; Install needs a valid account. */
    private void updateInstall() {
        MaterialButton install = mInstall;
        if (install == null) return;
        boolean running = settingUp(install.getContext());
        install.setText(running ? R.string.install_see_progress
            : mStage == GuiAppsSetupGuide.Stage.INSTALLED ? R.string.settings_gui_apps_install_again
            : R.string.settings_gui_apps_install_button);
        install.setEnabled(running || accountReady());
    }

    private boolean accountReady() {
        return GuiAppsSetupGuide.read(mPrefs, mEdition).route != GuiAppsSetup.Route.DISTRO
            || (GuiAppsSetup.isValidUser(mUser) && GuiAppsSetup.isValidPassword(mPassword));
    }

    private static boolean settingUp(@NonNull Context context) {
        return InstallRun.get(context).holdsKind(InstallJob.Kind.LINUX_APPS);
    }

    @NonNull
    private LinearLayout.LayoutParams fieldParams(@NonNull Context context, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(context, topDp);
        return lp;
    }

    /** One line of the Linux account: a hint, an error while the text does not pass. */
    @NonNull
    private View field(@NonNull Context context, int hintRes, @NonNull String value, boolean password,
                       int errorRes, @NonNull java.util.function.Predicate<String> valid,
                       @NonNull java.util.function.Consumer<String> store) {
        com.google.android.material.textfield.TextInputLayout layout =
            new com.google.android.material.textfield.TextInputLayout(context);
        layout.setHint(context.getString(hintRes));
        if (password) {
            layout.setEndIconMode(com.google.android.material.textfield.TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        }
        com.google.android.material.textfield.TextInputEditText edit =
            new com.google.android.material.textfield.TextInputEditText(layout.getContext());
        edit.setSingleLine(true);
        edit.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            | (password ? android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                : android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD));
        edit.setText(value);
        edit.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override public void afterTextChanged(android.text.Editable s) {
                String text = s.toString();
                store.accept(text);
                layout.setError(valid.test(text) || text.isEmpty() ? null : context.getString(errorRes));
                updateInstall();
            }
        });
        // TextInputLayout is a LinearLayout: it casts the child's params to its own kind.
        layout.addView(edit, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT));
        return layout;
    }

    private void renderGraphics(@NonNull Context context) {
        heading(context, R.string.settings_gui_apps_graphics_headline,
            R.string.settings_gui_apps_graphics_sentence);
        TextView summary = new TextView(context);
        summary.setText(R.string.settings_x11_gpu_probing);
        summary.setTextAppearance(
            com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
        summary.setTextColor(M3.onSurface(context));
        int pad = dp(context, 16);
        summary.setPadding(pad, pad, pad, pad);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(M3.surfaceContainerHigh(context));
        shape.setCornerRadius(dp(context, 16));
        summary.setBackground(shape);
        mBody.addView(summary, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mGraphicsSummary = summary;
        MaterialButton open = new MaterialButton(context, null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle);
        open.setText(R.string.settings_gui_apps_graphics_open);
        open.setOnClickListener(v -> {
            Activity activity = getActivity();
            if (activity instanceof SettingsActivity) {
                ((SettingsActivity) activity).openScreen(GraphicsAccelerationFragment.class,
                    R.string.settings_x11_gpu_title, null);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(context, 12);
        mBody.addView(open, lp);
        if (com.termux.app.wayland.GraphicsAddonRow.shows(com.termux.BuildConfig.WAYLAND_DISPLAY,
            com.termux.app.wayland.LinuxDisplayBackend.current(context), mEdition)) {
            renderAddon(context);
        }
        MaterialButton skip = new MaterialButton(context);
        skip.setText(R.string.settings_gui_apps_skip);
        styleText(skip);
        skip.setOnClickListener(v -> finishGuide());
        mBody.addView(skip, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (isResumed()) probeGpu();
    }

    /**
     * The graphics add-on's card (Wayland Display on the stock edition): its state read off the
     * main thread, and an Install button for whatever is missing (Mesa, Turnip on an Adreno
     * phone, the add-on), run on the install screen.
     */
    private void renderAddon(@NonNull Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 16);
        card.setPadding(pad, pad, pad, pad);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(M3.surfaceContainerHigh(context));
        shape.setCornerRadius(dp(context, 16));
        card.setBackground(shape);
        TextView title = new TextView(context);
        title.setText(com.termux.app.wayland.GraphicsAddonRow.title());
        title.setTextAppearance(
            com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
        title.setTextColor(M3.onSurface(context));
        card.addView(title);
        TextView summary = new TextView(context);
        summary.setTextAppearance(
            com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
        summary.setTextColor(M3.onSurface(context));
        card.addView(summary);
        MaterialButton copy = new MaterialButton(context);
        copy.setText(R.string.settings_gui_apps_install_button);
        copy.setVisibility(View.GONE);
        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        copyLp.topMargin = dp(context, 8);
        card.addView(copy, copyLp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(context, 12);
        mBody.addView(card, lp);
        if (mProbeExecutor.isShutdown()) return;
        mProbeExecutor.execute(() -> {
            com.termux.app.wayland.MesaWaylandOverlay.Answer answer =
                com.termux.app.wayland.MesaWaylandOverlay.check();
            boolean listed = com.termux.app.wayland.GraphicsAddonRow.listed(
                readText(com.termux.app.store.TlstoreInstaller.refreshedCatalogFile()),
                readText(com.termux.app.store.TlstoreInstaller.shippedCatalogFile()));
            boolean turnipMissing = com.termux.app.wayland.GraphicsAddonRow.turnipMissing(
                new java.io.File(X11GpuProbe.KGSL_DEVICE).exists(),
                X11GpuProbe.hasTurnip());
            com.termux.app.wayland.GraphicsAddonRow.Row row =
                com.termux.app.wayland.GraphicsAddonRow.of(answer.state, listed, turnipMissing);
            mHandler.post(() -> {
                if (!isAdded() || summary.getParent() != card) return;
                summary.setText(row.summary);
                copy.setVisibility(row.command != null ? View.VISIBLE : View.GONE);
                copy.setOnClickListener(row.command == null ? null : v -> InstallRunFragment.run(
                    context, InstallJob.of(InstallJob.Kind.MISSING, row.command).named("", "graphics-add-on")));
            });
        });
    }

    @Nullable
    private static String readText(@NonNull java.io.File file) {
        try {
            return new String(java.nio.file.Files.readAllBytes(file.toPath()),
                java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException | RuntimeException e) {
            return null;
        }
    }

    /** nix has no command to build: its own advice and the page that explains it. */
    private void renderNix(@NonNull Context context) {
        mProgress.setVisibility(View.GONE);
        mFooter.setVisibility(View.GONE);
        mBackCallback.setEnabled(false);
        heading(context, R.string.settings_gui_apps_nix_headline, R.string.settings_gui_apps_nix_card);
        MaterialButton docs = new MaterialButton(context);
        docs.setText(R.string.settings_gui_apps_nix_docs);
        docs.setOnClickListener(v -> {
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(NIX_DOCS_URL));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                v.getContext().startActivity(intent);
            } catch (ActivityNotFoundException e) {
                // No browser to hand this to; nothing else sensible to do.
            }
        });
        mBody.addView(docs, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /**
     * A full-width choice: a radio (one pick) or a checkbox (any), the title with an optional
     * badge that wraps under it when the text is large, and one plain line of consequence.
     */
    @NonNull
    private View optionCard(@NonNull Context context, @NonNull String title, @NonNull String summary,
                            @Nullable String badge, boolean selected, boolean multi,
                            @NonNull View.OnClickListener onClick) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(context, 16);
        card.setPadding(pad, pad, dp(context, 8), pad);
        card.setMinimumHeight(dp(context, 72));
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(context, 16));
        int container = M3.color(context, com.google.android.material.R.attr.colorPrimaryContainer,
            com.google.android.material.R.color.m3_sys_color_dark_primary_container);
        shape.setColor(selected ? container : M3.surfaceContainerHigh(context));
        card.setBackground(shape);
        int text = selected
            ? M3.color(context, com.google.android.material.R.attr.colorOnPrimaryContainer,
                com.google.android.material.R.color.m3_sys_color_dark_on_primary_container)
            : M3.onSurface(context);

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        FlowRow titleRow = new FlowRow(context, dp(context, 8));
        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextAppearance(
            com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
        titleView.setTextColor(text);
        titleRow.addView(titleView);
        if (badge != null) {
            TextView badgeView = new TextView(context);
            badgeView.setText(badge);
            badgeView.setTextAppearance(
                com.google.android.material.R.style.TextAppearance_Material3_LabelMedium);
            badgeView.setTextColor(M3.color(context, com.google.android.material.R.attr.colorOnPrimary,
                com.google.android.material.R.color.m3_sys_color_dark_on_primary));
            badgeView.setPadding(dp(context, 8), dp(context, 2), dp(context, 8), dp(context, 2));
            GradientDrawable badgeShape = new GradientDrawable();
            badgeShape.setCornerRadius(dp(context, 12));
            badgeShape.setColor(M3.primary(context));
            badgeView.setBackground(badgeShape);
            titleRow.addView(badgeView);
        }
        column.addView(titleRow, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView summaryView = new TextView(context);
        summaryView.setText(summary);
        summaryView.setTextAppearance(
            com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
        summaryView.setTextColor(text);
        column.addView(summaryView, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(column, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        CompoundButton mark = multi ? new MaterialCheckBox(context) : new MaterialRadioButton(context);
        mark.setChecked(selected);
        // The card is the control; the mark only shows its state.
        mark.setClickable(false);
        mark.setFocusable(false);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(mark, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(onClick);
        String described = badge == null ? title : title + ", " + badge;
        card.setContentDescription(described + ", " + summary);
        ViewCompat.setAccessibilityDelegate(card, new AccessibilityDelegateCompat() {
            @Override
            public void onInitializeAccessibilityNodeInfo(@NonNull View host,
                                                          @NonNull AccessibilityNodeInfoCompat info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(multi ? "android.widget.CheckBox" : "android.widget.RadioButton");
                info.setCheckable(true);
                info.setChecked(selected);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(context, 8);
        card.setLayoutParams(lp);
        return card;
    }

    // ---- actions -----------------------------------------------------------------------------

    /** Runs the setup on the install screen, or opens the screen on the run already going. */
    private void install(@NonNull Context context) {
        if (settingUp(context)) {
            InstallRunFragment.open(context);
            return;
        }
        if (!accountReady()) return;
        GuiAppsSetupGuide.Choices picked = GuiAppsSetupGuide.read(mPrefs, mEdition);
        boolean distro = picked.route == GuiAppsSetup.Route.DISTRO;
        // The display shown as chosen is the one the command is built for; an untouched default
        // (Wayland Display, recommended) is stored now.
        com.termux.app.wayland.LinuxDisplayBackend display = GuiAppsSetupGuide.chosenDisplay(context);
        if (com.termux.BuildConfig.WAYLAND_DISPLAY && !GuiAppsSetupGuide.displayStored(context)) {
            GuiAppsSetupGuide.chooseDisplay(context, display);
        }
        String command = GuiAppsSetupGuide.command(mPrefs, mEdition, mInstalled, display,
            distro ? mUser : null, distro ? mPassword : null);
        if (command == null) return;
        GuiAppsSetupGuide.asked(mPrefs, mEdition, display);
        InstallRunFragment.run(context, LinuxAppsNeeds.setupJob(command, distro ? mPassword : null,
            mEdition, display, new java.io.File(X11GpuProbe.KGSL_DEVICE).exists()));
        // Starting the setup answers the Display place's offer, so the place stops making it.
        try {
            DistroSetupStore.dismissCurrent(context.getApplicationContext());
        } catch (RuntimeException e) {
            // Nothing the user asked for depends on this; the setup is already running.
        }
    }

    /** Reads which distros are installed off the main thread; draws again if the answer changed. */
    private void loadInstalled() {
        if (mProbeExecutor.isShutdown()) return;
        mProbeExecutor.execute(() -> {
            java.util.Set<GuiAppsSetup.Distro> found =
                GuiAppsSetupGuide.installedDistros(com.termux.app.x11.ProotDistro.containersDir());
            mHandler.post(() -> {
                if (!isAdded() || found.equals(mInstalled)) return;
                mInstalled = found;
                // Only the two steps that show it, and where the user was scrolled to.
                if (mStep != Step.DISTRO && mStep != Step.COMMAND) return;
                renderInPlace();
            });
        });
    }

    /** The size of what is picked, on the two steps before Install runs; works it out when it is not known. */
    private void showEstimate() {
        TextView view = mEstimateView;
        if (view == null) return;
        Context context = view.getContext();
        boolean shown = (mStep == Step.STARTERS || mStep == Step.COMMAND) && !settingUp(context);
        view.setVisibility(shown ? View.VISIBLE : View.GONE);
        if (!shown) return;
        java.util.List<String> packages = GuiAppsSetupGuide.packages(mPrefs, mEdition,
            GuiAppsSetupGuide.chosenDisplay(context), new java.io.File(X11GpuProbe.KGSL_DEVICE).exists());
        PackageEstimate estimate = packages == null ? null : mEstimates.get(packages);
        view.setText(packages == null ? context.getString(R.string.settings_gui_apps_size_unknown)
            : estimate == null ? context.getString(R.string.settings_gui_apps_size_working)
            : sizeText(context, estimate));
        if (packages == null || estimate != null || mEstimating || mEstimateExecutor.isShutdown()) return;
        mEstimating = true;
        Context app = context.getApplicationContext();
        mEstimateExecutor.execute(() -> {
            PackageEstimate found = PackageEstimate.of(app, packages);
            mHandler.post(() -> {
                mEstimating = false;
                mEstimates.put(packages, found);
                // Picks changed meanwhile are worked out next.
                if (isAdded()) showEstimate();
            });
        });
    }

    @VisibleForTesting
    @NonNull
    static String sizeText(@NonNull Context context, @NonNull PackageEstimate estimate) {
        switch (estimate.state) {
            case SIZED: return context.getString(R.string.settings_gui_apps_size,
                android.text.format.Formatter.formatShortFileSize(context, estimate.downloadBytes),
                android.text.format.Formatter.formatShortFileSize(context, estimate.diskBytes));
            case INSTALLED: return context.getString(R.string.settings_gui_apps_size_installed);
            case OFFLINE: return context.getString(R.string.settings_gui_apps_size_offline);
            default: return context.getString(R.string.settings_gui_apps_size_unknown);
        }
    }

    /** The Graphics step's text: the pick and its last result, read off the main thread. */
    private void probeGpu() {
        Context context = getContext();
        if (context == null || mProbeExecutor.isShutdown()) return;
        Context app = context.getApplicationContext();
        mProbeExecutor.execute(() -> {
            X11GpuProbe.Result result = X11GpuProbe.probe(app);
            X11GpuProfileStore store = new X11GpuProfileStore(app);
            // A benchmark finished in the terminal since the guide opened is news here too.
            store.importResults(new java.io.File(X11GpuProfileStore.RESULTS_FILE_PATH));
            String summary = GraphicsAccelerationFragment.rowSummary(app, result, store.pick(),
                store.results());
            mHandler.post(() -> {
                if (!isAdded() || mGraphicsSummary == null) return;
                // Under Wayland Display the check follows Done, on the home screen.
                boolean later = GuiAppsSetupGuide.chosenDisplay(app)
                    == com.termux.app.wayland.LinuxDisplayBackend.WAYLAND;
                mGraphicsSummary.setText(later
                    ? summary + "\n\n" + app.getString(R.string.settings_gui_apps_check_later) : summary);
            });
        });
    }

    private static int dp(@NonNull Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    /**
     * A row of views that wraps to a second line when they no longer fit: the title and its
     * "Recommended" badge sit side by side, and at a large font the badge drops under the title.
     */
    static final class FlowRow extends ViewGroup {
        private final int mGap;

        FlowRow(@NonNull Context context, int gap) {
            super(context);
            mGap = gap;
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int maxWidth = MeasureSpec.getSize(widthSpec);
            int x = 0, y = 0, rowHeight = 0, widest = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                child.measure(MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int w = child.getMeasuredWidth();
                if (x > 0 && x + mGap + w > maxWidth) {
                    y += rowHeight + mGap / 2;
                    x = 0;
                    rowHeight = 0;
                }
                x += (x > 0 ? mGap : 0) + w;
                rowHeight = Math.max(rowHeight, child.getMeasuredHeight());
                widest = Math.max(widest, x);
            }
            setMeasuredDimension(resolveSize(widest, widthSpec), y + rowHeight);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int maxWidth = r - l;
            int x = 0, y = 0, rowHeight = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int w = child.getMeasuredWidth();
                if (x > 0 && x + mGap + w > maxWidth) {
                    y += rowHeight + mGap / 2;
                    x = 0;
                    rowHeight = 0;
                }
                if (x > 0) x += mGap;
                child.layout(x, y, x + w, y + child.getMeasuredHeight());
                x += w;
                rowHeight = Math.max(rowHeight, child.getMeasuredHeight());
            }
        }
    }
}
