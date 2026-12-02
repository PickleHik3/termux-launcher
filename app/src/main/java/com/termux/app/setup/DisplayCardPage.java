package com.termux.app.setup;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.termux.R;
import com.termux.app.AppEdition;
import com.termux.app.fragments.settings.termux.InstallRunFragment;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.install.InstallScreen;
import com.termux.app.x11.LinuxAppsNeeds;
import com.termux.app.x11.GuiAppsSetup;
import com.termux.app.x11.GuiAppsSetupGuide;
import com.termux.app.x11.X11GpuBenchmarkRun;
import com.termux.app.x11.X11GpuProbe;
import com.termux.app.x11.X11GpuProfileStore;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Display card's page: three steps in one view. 1: where desktop apps run. 2: the setup, and
 * 3: the GPU profile, with the graphics test when the GPU is not a known freezer. Both installs
 * run on the install screen ({@link InstallRun}), which opens when one starts; the card shows its
 * step and opens the screen again. They belong to the process, so they carry on while the card
 * is hidden and are picked up again when it shows.
 */
final class DisplayCardPage implements SetupCardPage {

    static final String PREF_ROUTE = "setup_display_route";
    static final String PREF_DISTRO = "setup_display_distro";
    static final String PREF_USER = GuiAppsSetupGuide.KEY_USER;

    private static final String LOG_TAG = "DisplayCardPage";
    /** Where the benchmark script reads the profile table; the same file the Settings page writes. */
    private static final String TABLE_PATH = TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH
        + "/x11-gpu-profiles.sh";


    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "setup-display");
        thread.setDaemon(true);
        return thread;
    });
    /** The GPU probe, kept for the process: the renderer does not change under a running app. */
    @Nullable private static volatile X11GpuProbe.Result sProbe;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private Context mContext;
    private Host mHost;
    private String mCardId;
    private LinearLayout mRoot;
    private LinearLayout mBody;
    private boolean mAlive;
    private int mSub;
    @Nullable private GuiAppsSetup.Route mRoute;
    private GuiAppsSetup.Distro mDistro = GuiAppsSetup.Distro.DEBIAN;
    private String mUser = DisplayCardLogic.DEFAULT_USER;
    /** Typed into the page and handed to the run; never stored. */
    private String mPassword = "";
    @Nullable private MaterialButton mContinue;
    private boolean mBenchStarting;
    private boolean mImportStarted;
    @Nullable private String mRenderedKey;
    @Nullable private TextView mProgress;

    private final InstallRun.Listener mRunListener = this::onRunUpdated;

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupCards.Card card,
                           @NonNull Host host) {
        mContext = context;
        mHost = host;
        mCardId = card.id;
        mAlive = true;
        mRenderedKey = null;
        AppEdition edition = edition();
        SharedPreferences prefs = GuiAppsSetupGuide.preferences(context);
        mRoute = DisplayCardLogic.resolveRoute(prefs.getString(PREF_ROUTE, null),
            DisplayCardLogic.offeredRoutes(edition));
        mDistro = GuiAppsSetup.Distro.of(prefs.getString(PREF_DISTRO, null));
        String storedUser = prefs.getString(PREF_USER, null);
        mUser = DisplayCardLogic.isValidUser(storedUser) ? storedUser : DisplayCardLogic.DEFAULT_USER;
        mPassword = "";
        mSub = Math.min(card.completed, 2);
        InstallRun run = InstallRun.get(context);
        if (running(run, InstallJob.Kind.LINUX_APPS)) mSub = 1;
        if (running(run, InstallJob.Kind.GRAPHICS_TEST)) mSub = 2;
        run.addListener(mRunListener);

        mRoot = new LinearLayout(context);
        mRoot.setOrientation(LinearLayout.VERTICAL);
        mBody = mRoot;
        render();
        return mRoot;
    }

    @Override
    public void onHidden() {
        mAlive = false;
        if (mContext != null) InstallRun.get(mContext).removeListener(mRunListener);
        mProgress = null;
    }

    // ---- shared pieces ----

    @NonNull
    private AppEdition edition() {
        return AppEdition.of(mContext.getPackageName());
    }

    private int dp(float value) {
        return SetupUi.dp(mContext, value);
    }

    private void addText(@NonNull String text, float sp, boolean bold, boolean quiet, int topDp) {
        TextView view = SetupUi.text(mContext, sp, bold,
            quiet ? SetupUi.onSurfaceVariant(mRoot) : SetupUi.onSurface(mRoot));
        view.setText(text);
        mRoot.addView(view, SetupUi.matchWrap(dp(topDp)));
    }

    private void header(int number, int nameRes, int titleRes) {
        addText(mContext.getString(R.string.setup_display_step_header, number,
            mContext.getString(nameRes)), 13f, true, true, 0);
        addText(mContext.getString(titleRes), 22f, true, false, 4);
    }

    @NonNull
    private MaterialButton button(int textRes, boolean primary, @NonNull Runnable action) {
        MaterialButton button = primary ? new MaterialButton(mContext)
            : new MaterialButton(mContext, null, androidx.appcompat.R.attr.borderlessButtonStyle);
        button.setText(textRes);
        button.setAllCaps(false);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    /** The foot: Back at the left, the given buttons at the right. */
    private void footer(@NonNull MaterialButton... right) {
        LinearLayout row = new LinearLayout(mContext);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(button(R.string.setup_back, false, this::back));
        row.addView(new View(mContext), new LinearLayout.LayoutParams(0, 1, 1f));
        for (int i = 0; i < right.length; i++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) params.leftMargin = dp(8);
            row.addView(right[i], params);
        }
        mRoot.addView(row, SetupUi.matchWrap(dp(20)));
    }

    private void back() {
        if (mSub == 0) {
            mHost.back();
            return;
        }
        mSub--;
        render();
    }

    private void render() {
        mRoot.removeAllViews();
        mProgress = null;
        switch (mSub) {
            case 0: renderWhere(); break;
            case 1: renderInstall(); break;
            default: renderGraphics(); break;
        }
        mRenderedKey = key();
    }

    /** Whether the runner's job is of {@code kind} and running. */
    private static boolean running(@NonNull InstallRun run, @NonNull InstallJob.Kind kind) {
        InstallJob job = run.job();
        return run.isRunning() && job != null && job.kind == kind;
    }

    /** How the runner's last job of {@code kind} stands, or IDLE when its last job was another. */
    @NonNull
    private static InstallRun.State stateOf(@NonNull InstallRun run, @NonNull InstallJob.Kind kind) {
        InstallJob job = run.job();
        return job != null && job.kind == kind ? run.state() : InstallRun.State.IDLE;
    }

    /** What the visible sub-page was built from; a change in it means a rebuild, not a text update. */
    @NonNull
    private String key() {
        InstallRun run = InstallRun.get(mContext);
        switch (mSub) {
            case 1:
                return "1:" + stateOf(run, InstallJob.Kind.LINUX_APPS) + ":" + GuiAppsSetup.markerFile().exists();
            case 2:
                return "2:" + (sProbe != null) + ":" + stateOf(run, InstallJob.Kind.GRAPHICS_TEST)
                    + ":" + mBenchStarting;
            default:
                return "0";
        }
    }

    /** The runner changed: rebuild when the state moved, else only refresh the step line. */
    private void onRunUpdated() {
        if (!mAlive || mRoot == null) return;
        if (mSub != 0 && !key().equals(mRenderedKey)) {
            render();
            return;
        }
        TextView progress = mProgress;
        if (progress == null) return;
        String line = stepLine();
        if (!android.text.TextUtils.equals(progress.getText(), line)) progress.setText(line);
    }

    /** The running install's step, with its percent when known. */
    @NonNull
    private String stepLine() {
        InstallRun.Snapshot now = InstallRun.get(mContext).snapshot();
        String step = InstallScreen.step(mContext, now.step, now.subject);
        return now.percent >= 0 ? step + " · " + mContext.getString(R.string.install_percent, now.percent) : step;
    }

    /** The step line, and See progress, which opens the install screen. */
    private void addProgress() {
        TextView progress = SetupUi.text(mContext, 14f, false, SetupUi.onSurface(mRoot));
        progress.setText(stepLine());
        progress.setMaxLines(1);
        progress.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mRoot.addView(progress, SetupUi.matchWrap(dp(12)));
        mProgress = progress;
    }

    private void openInstallScreen() {
        InstallRunFragment.open(mContext);
    }

    // ---- 1: where ----

    private void renderWhere() {
        header(1, R.string.setup_display_step_where, R.string.setup_display_where_title);
        List<GuiAppsSetup.Route> offered = DisplayCardLogic.offeredRoutes(edition());
        if (offered.isEmpty()) {
            addText(mContext.getString(R.string.setup_display_no_route), 14f, false, true, 8);
            footer();
            return;
        }
        for (GuiAppsSetup.Route route : offered) {
            boolean distro = route == GuiAppsSetup.Route.DISTRO;
            addChoice(distro ? R.string.setup_display_route_distro : R.string.setup_display_route_x11,
                distro ? R.string.setup_display_route_distro_line
                    : R.string.setup_display_route_x11_line, route == mRoute, () -> {
                        mRoute = route;
                        render();
                    });
            if (distro && route == mRoute) {
                addDistroChips();
                addAccountFields();
            }
        }
        MaterialButton next = button(R.string.setup_cards_continue, true, this::continueFromWhere);
        mContinue = next;
        updateContinue();
        footer(next);
    }

    /** Continue needs a route and, for a distro, a valid account. */
    private void updateContinue() {
        MaterialButton next = mContinue;
        if (next == null) return;
        next.setEnabled(mRoute != null && (mRoute != GuiAppsSetup.Route.DISTRO
            || (DisplayCardLogic.isValidUser(mUser) && DisplayCardLogic.isValidPassword(mPassword))));
    }

    /** The Linux account the run sets up: a name and a password (kept in this page only). */
    private void addAccountFields() {
        mRoot.addView(field(R.string.setup_display_username, mUser, false,
            R.string.setup_display_user_error, DisplayCardLogic::isValidUser, text -> mUser = text),
            SetupUi.matchWrap(dp(12)));
        mRoot.addView(field(R.string.setup_display_password, mPassword, true,
            R.string.setup_display_password_error, DisplayCardLogic::isValidPassword,
            text -> mPassword = text), SetupUi.matchWrap(dp(8)));
    }

    @NonNull
    private View field(int hintRes, @NonNull String value, boolean password, int errorRes,
                       @NonNull java.util.function.Predicate<String> valid,
                       @NonNull java.util.function.Consumer<String> store) {
        TextInputLayout layout = new TextInputLayout(mContext);
        layout.setHint(mContext.getString(hintRes));
        if (password) layout.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        TextInputEditText edit = new TextInputEditText(layout.getContext());
        edit.setSingleLine(true);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            | (password ? InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD));
        edit.setText(value);
        edit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override public void afterTextChanged(Editable s) {
                String text = s.toString();
                store.accept(text);
                boolean ok = valid.test(text);
                layout.setError(ok || text.isEmpty() ? null : mContext.getString(errorRes));
                updateContinue();
            }
        });
        // TextInputLayout is a LinearLayout: it casts the child's params to its own kind.
        layout.addView(edit, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT));
        return layout;
    }

    private void addChoice(int titleRes, int lineRes, boolean chosen, @NonNull Runnable action) {
        LinearLayout card = new LinearLayout(mContext);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setClickable(true);
        card.setFocusable(true);
        TextView title = SetupUi.text(mContext, 16f, true, SetupUi.onSurface(mRoot));
        title.setText(titleRes);
        card.addView(title, SetupUi.matchWrap(0));
        TextView line = SetupUi.text(mContext, 14f, false, SetupUi.onSurfaceVariant(mRoot));
        line.setText(lineRes);
        card.addView(line, SetupUi.matchWrap(dp(2)));
        SetupUi.dressChoice(card, chosen);
        card.setOnClickListener(v -> action.run());
        mRoot.addView(card, SetupUi.matchWrap(dp(12)));
    }

    private void addDistroChips() {
        LinearLayout row = new LinearLayout(mContext);
        row.setOrientation(LinearLayout.HORIZONTAL);
        GuiAppsSetup.Distro[] distros = {GuiAppsSetup.Distro.DEBIAN, GuiAppsSetup.Distro.UBUNTU,
            GuiAppsSetup.Distro.ARCH};
        int[] names = {R.string.setup_display_distro_debian, R.string.setup_display_distro_ubuntu,
            R.string.setup_display_distro_arch};
        for (int i = 0; i < distros.length; i++) {
            GuiAppsSetup.Distro distro = distros[i];
            TextView chip = SetupUi.text(mContext, 14f, distro == mDistro, SetupUi.onSurface(mRoot));
            chip.setText(names[i]);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(14), dp(8), dp(14), dp(8));
            chip.setClickable(true);
            chip.setFocusable(true);
            SetupUi.dressChoice(chip, distro == mDistro);
            chip.setOnClickListener(v -> {
                mDistro = distro;
                render();
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) params.leftMargin = dp(8);
            row.addView(chip, params);
        }
        mRoot.addView(row, SetupUi.matchWrap(dp(10)));
    }

    private void continueFromWhere() {
        if (mRoute == null) return;
        if (mRoute == GuiAppsSetup.Route.DISTRO && !(DisplayCardLogic.isValidUser(mUser)
            && DisplayCardLogic.isValidPassword(mPassword))) return;
        SharedPreferences.Editor edit = GuiAppsSetupGuide.preferences(mContext).edit()
            .putString(PREF_ROUTE, mRoute.key)
            .putString(PREF_DISTRO, mDistro.key);
        // The name is kept for next time; the password never is.
        if (mRoute == GuiAppsSetup.Route.DISTRO) edit.putString(PREF_USER, mUser);
        edit.apply();
        mHost.completeStep(mCardId, 0);
        mSub = 1;
        render();
    }

    // ---- 2: install ----

    private void renderInstall() {
        header(2, R.string.setup_display_step_install, R.string.setup_display_install_title);
        GuiAppsSetup.Route route = mRoute;
        if (route == null) {
            addText(mContext.getString(R.string.setup_display_no_route), 14f, false, true, 8);
            footer();
            return;
        }
        addText(route == GuiAppsSetup.Route.DISTRO
            ? mContext.getString(R.string.setup_display_will_run_distro, distroName())
            : mContext.getString(R.string.setup_display_will_run_x11), 14f, false, true, 8);

        InstallRun run = InstallRun.get(mContext);
        boolean marker = GuiAppsSetup.markerFile().exists();
        switch (stateOf(run, InstallJob.Kind.LINUX_APPS)) {
            case RUNNING:
                addProgress();
                footer(button(R.string.install_see_progress, true, this::openInstallScreen));
                return;
            case DONE:
                mHost.completeStep(mCardId, 1);
                addText(mContext.getString(R.string.setup_display_install_done), 14f, true, false, 12);
                footer(button(R.string.setup_cards_continue, true, this::toGraphics));
                return;
            case FAILED:
            case STOPPED:
            case INTERRUPTED:
                addText(mContext.getString(R.string.setup_display_install_failed), 14f, true, false, 12);
                footer(button(R.string.install_see_progress, false, this::openInstallScreen),
                    button(R.string.setup_display_try_again, true, this::startSetup));
                return;
            default:
                break;
        }
        if (marker) {
            addText(mContext.getString(R.string.setup_display_install_already), 14f, true, false, 12);
            footer(button(R.string.setup_display_run_again, false, this::startSetup),
                button(R.string.setup_cards_continue, true, this::toGraphics));
        } else {
            footer(button(R.string.setup_display_start, true, this::startSetup));
        }
    }

    @NonNull
    private String distroName() {
        switch (mDistro) {
            case UBUNTU: return mContext.getString(R.string.setup_display_distro_ubuntu);
            case ARCH: return mContext.getString(R.string.setup_display_distro_arch);
            default: return mContext.getString(R.string.setup_display_distro_debian);
        }
    }

    private void toGraphics() {
        mSub = 2;
        render();
    }

    private void startSetup() {
        GuiAppsSetup.Route route = mRoute;
        if (route == null) return;
        boolean distro = route == GuiAppsSetup.Route.DISTRO;
        if (distro && !(DisplayCardLogic.isValidUser(mUser)
            && DisplayCardLogic.isValidPassword(mPassword))) {
            // The password lives in the page only; a page that was left has lost it, so ask again.
            mSub = 0;
            render();
            return;
        }
        Context app = mContext.getApplicationContext();
        String password = distro ? mPassword : null;
        com.termux.app.wayland.LinuxDisplayBackend display = com.termux.app.wayland.LinuxDisplayBackend.current(app);
        String command = DisplayCardLogic.command(route, mDistro, edition(), distro ? mUser : null, password, display);
        InstallRunFragment.run(mContext, LinuxAppsNeeds.setupJob(command, password, edition(), display,
            new File(X11GpuProbe.KGSL_DEVICE).exists()));
        render();
    }

    // ---- 3: graphics ----

    private void renderGraphics() {
        header(3, R.string.setup_display_step_graphics, R.string.setup_display_graphics_title);
        X11GpuProbe.Result probe = sProbe;
        if (probe == null) {
            addText(mContext.getString(R.string.setup_display_checking), 14f, false, true, 8);
            footer();
            probeAsync();
            return;
        }
        if (!probe.gpu.trim().isEmpty()) {
            addText(mContext.getString(R.string.setup_display_detected, probe.gpu), 14f, false,
                true, 8);
        }
        X11GpuProfileStore store = new X11GpuProfileStore(mContext);
        if (probe.knownFreeze) {
            store.setPick(X11GpuProbe.Profile.SOFTWARE.id);
            addText(mContext.getString(R.string.setup_display_freeze), 14f, true, false, 12);
            footer(button(R.string.setup_display_done, true, this::finishCard));
            return;
        }
        InstallRun run = InstallRun.get(mContext);
        switch (stateOf(run, InstallJob.Kind.GRAPHICS_TEST)) {
            case RUNNING:
                addProgress();
                footer(button(R.string.install_see_progress, true, this::openInstallScreen));
                return;
            case DONE:
                importResultsOnce(store);
                addText(mContext.getString(R.string.setup_display_benchmark_done), 14f, true, false, 12);
                footer(button(R.string.setup_display_done, true, this::finishCard));
                return;
            case FAILED:
            case STOPPED:
            case INTERRUPTED:
                store.setPick(X11GpuProbe.Profile.SOFTWARE.id);
                addText(mContext.getString(R.string.setup_display_benchmark_failed), 14f, true, false, 12);
                footer(button(R.string.install_see_progress, false, this::openInstallScreen),
                    button(R.string.setup_display_done, true, this::finishCard));
                return;
            default:
                break;
        }
        if (mBenchStarting) {
            addText(mContext.getString(R.string.setup_display_starting), 14f, false, false, 12);
            footer();
            return;
        }
        footer(button(R.string.setup_display_benchmark_skip, false, () -> {
            new X11GpuProfileStore(mContext).setPick(X11GpuProfileStore.AUTO);
            finishCard();
        }), button(R.string.setup_display_benchmark_run, true, this::startBenchmark));
    }

    /** Takes the benchmark's results file into the store, once per run; the pick stays Auto. */
    private void importResultsOnce(@NonNull X11GpuProfileStore store) {
        if (mImportStarted) return;
        mImportStarted = true;
        EXECUTOR.execute(() -> store.importResults(new File(X11GpuProfileStore.RESULTS_FILE_PATH)));
    }

    private void finishCard() {
        mHost.completeCard(mCardId);
    }

    private void probeAsync() {
        Context app = mContext.getApplicationContext();
        EXECUTOR.execute(() -> {
            if (sProbe != null) return;
            try {
                sProbe = X11GpuProbe.probe(app);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "The GPU could not be probed", e);
                return;
            }
            mHandler.post(() -> {
                if (mAlive && mSub == 2) render();
            });
        });
    }

    private void startBenchmark() {
        X11GpuProbe.Result probe = sProbe;
        if (probe == null || mBenchStarting) return;
        Context app = mContext.getApplicationContext();
        mBenchStarting = true;
        mImportStarted = false;
        render();
        EXECUTOR.execute(() -> {
            boolean written;
            // Off the main thread: where Linux apps open is read from the preferences.
            String table = probe.toTable(X11GpuProfileStore.opensInWindows(app));
            try {
                File file = new File(TABLE_PATH);
                File parent = file.getParentFile();
                if (parent != null && !parent.isDirectory()) parent.mkdirs();
                Files.write(file.toPath(), table.getBytes(StandardCharsets.UTF_8));
                written = true;
            } catch (java.io.IOException | RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "The profile table could not be written", e);
                written = false;
            }
            boolean ok = written;
            mHandler.post(() -> {
                mBenchStarting = false;
                if (ok && mAlive) {
                    // Stop interrupts it, so the script puts back what it installed.
                    InstallRunFragment.run(mContext, X11GpuBenchmarkRun.testJob(TABLE_PATH));
                } else if (!ok) {
                    new X11GpuProfileStore(mContext).setPick(X11GpuProbe.Profile.SOFTWARE.id);
                }
                if (mAlive) render();
            });
        });
    }
}
