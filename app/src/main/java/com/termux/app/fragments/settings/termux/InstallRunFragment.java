package com.termux.app.fragments.settings.termux;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallLog;
import com.termux.app.install.InstallRun;
import com.termux.app.install.InstallScreen;
import com.termux.app.install.InstallUi;
import com.termux.app.material.M3;
import com.termux.shared.interact.ShareUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The install screen: what is installing, its step and count, three meters, the log as it is
 * written, and how it ended. It watches {@link InstallRun}; leaving it changes nothing about the
 * install, and coming back shows it where it got to.
 */
public class InstallRunFragment extends Fragment implements InstallRun.Listener, InstallUi.Meters.Listener,
        com.termux.app.fragments.settings.SettingsPageTitle {

    /** An intent that opens this screen in Settings. */
    @NonNull
    public static Intent intent(@NonNull Context context) {
        Intent intent = SettingsActivity.createFragmentIntent(context, InstallRunFragment.class,
            R.string.install_screen_title);
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

    /** Opens this screen: pushed onto Settings when {@code context} is Settings, else Settings opens on it. */
    public static void open(@NonNull Context context) {
        if (context instanceof SettingsActivity) {
            SettingsActivity settings = (SettingsActivity) context;
            // A Settings already put away (Home pressed meanwhile) takes no transaction; the run
            // goes on and its notification opens the screen.
            if (settings.isFinishing() || settings.getSupportFragmentManager().isStateSaved()) return;
            settings.openScreen(InstallRunFragment.class, R.string.install_screen_title, null);
            return;
        }
        try {
            context.startActivity(intent(context));
        } catch (RuntimeException ignored) {
            // Offered from Linux apps' window too: a Settings that cannot open must not crash it.
        }
    }

    /** Starts {@code job} (or puts it in line) and opens this screen on it. */
    public static void run(@NonNull Context context, @NonNull InstallJob job) {
        InstallRun.get(context).start(job);
        open(context);
    }

    /**
     * "Install what's missing": looks for what Linux apps lack off the main thread, then runs it
     * here. With nothing missing nothing opens and {@code nothing} runs, on the main thread.
     */
    public static void runMissing(@NonNull Context context, @Nullable Runnable nothing) {
        runMissing(context, null, nothing);
    }

    /**
     * {@link #runMissing(Context, Runnable)} for {@code display}, an app's own Display choice;
     * null means the global one.
     */
    public static void runMissing(@NonNull Context context,
                                  @Nullable com.termux.app.wayland.LinuxDisplayBackend display,
                                  @Nullable Runnable nothing) {
        // A second tap while the first still looks: one screen, not two.
        if (sLooking) return;
        sLooking = true;
        Context app = context.getApplicationContext();
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        Thread thread = new Thread(() -> {
            InstallJob job = null;
            try {
                job = display == null ? com.termux.app.x11.LinuxAppsNeedsProbe.missingJob(app)
                    : com.termux.app.x11.LinuxAppsNeedsProbe.missingJob(app, display);
            } catch (Throwable e) {
                // Nothing found is the safe answer; the flag below must clear whatever happened.
                com.termux.shared.logger.Logger.logWarn("InstallRunFragment", "Could not look for what is missing: " + e);
            }
            InstallJob found = job;
            main.post(() -> {
                sLooking = false;
                if (found != null) run(context, found);
                else if (nothing != null) nothing.run();
            });
        }, "install-missing");
        thread.setDaemon(true);
        thread.start();
    }

    /** Install what's missing is looking: main thread. */
    private static boolean sLooking;

    private InstallRun mRun;
    @Nullable private InstallUi.Meters mMeters;

    private TextView mStep;
    private TextView mCount;
    private TextView mPercent;
    private LinearProgressIndicator mProgress;
    private View mMeterRow;
    /** Below this height the meters give way to the log. */
    private static final int SHORT_SCREEN_DP = 520;
    private InstallUi.MeterCard mDownload;
    private InstallUi.MeterCard mCpu;
    private InstallUi.MeterCard mMemory;
    private View mLogCard;
    private RecyclerView mLog;
    private LogAdapter mAdapter;
    private LinearLayout mEndCard;
    private TextView mEndTitle;
    private TextView mEndText;
    private LinearLayout mSummary;
    private TextView mNext;
    private TextView mEmpty;
    private View mNotifyRow;
    private boolean mNotificationsShow = true;
    private MaterialButton mPrimary;
    private MaterialButton mClose;
    private MaterialButton mSecondary;

    private long mShownAdded = -1;
    @Nullable private InstallRun.State mShownState;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService mCopier = Executors.newSingleThreadExecutor();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        Context context = inflater.getContext();
        mRun = InstallRun.get(context);
        int pad = dp(context, 16);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, dp(context, 4), pad, pad);

        // The step, and the count and percent beside it.
        LinearLayout stepRow = new LinearLayout(context);
        stepRow.setOrientation(LinearLayout.HORIZONTAL);
        stepRow.setGravity(Gravity.CENTER_VERTICAL);
        mStep = new TextView(context);
        mStep.setTextAppearance(M3.textAppearanceRes(context, com.google.android.material.R.attr.textAppearanceTitleMedium));
        mStep.setSingleLine(true);
        mStep.setEllipsize(android.text.TextUtils.TruncateAt.END);
        stepRow.addView(mStep, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mCount = InstallUi.chip(context);
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipLp.setMarginStart(dp(context, 8));
        stepRow.addView(mCount, chipLp);
        mPercent = InstallUi.chip(context);
        stepRow.addView(mPercent, new LinearLayout.LayoutParams(chipLp));
        root.addView(stepRow, matchWrap());

        mProgress = new LinearProgressIndicator(context);
        mProgress.setMax(100);
        mProgress.setTrackThickness(dp(context, 4));
        mProgress.setTrackCornerRadius(dp(context, 2));
        mProgress.setWavelength(dp(context, 24));
        mProgress.setWaveSpeed(0); // the wave stands still: nothing repaints between updates
        mProgress.setIndicatorTrackGapSize(dp(context, 4));
        LinearLayout.LayoutParams barLp = matchWrap();
        barLp.topMargin = dp(context, 12);
        root.addView(mProgress, barLp);

        // The meters.
        LinearLayout meters = new LinearLayout(context);
        meters.setOrientation(LinearLayout.HORIZONTAL);
        mDownload = new InstallUi.MeterCard(context, getString(R.string.install_meter_download));
        mCpu = new InstallUi.MeterCard(context, getString(R.string.install_meter_cpu));
        mMemory = new InstallUi.MeterCard(context, getString(R.string.install_meter_memory));
        int gap = dp(context, 8);
        InstallUi.MeterCard[] cards = {mDownload, mCpu, mMemory};
        for (int i = 0; i < cards.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.setMarginStart(gap);
            meters.addView(cards[i].view, lp);
        }
        mMeterRow = meters;
        LinearLayout.LayoutParams metersLp = matchWrap();
        metersLp.topMargin = dp(context, 16);
        root.addView(meters, metersLp);

        // The log, and how the run ended below it.
        LinearLayout logCard = new LinearLayout(context);
        logCard.setOrientation(LinearLayout.VERTICAL);
        logCard.setBackground(InstallUi.outlined(context, dp(context, 16)));
        logCard.setPadding(dp(context, 12), dp(context, 8), dp(context, 4), dp(context, 12));
        mLog = new RecyclerView(context);
        // Top-aligned: a short log starts under the card's edge, not at its foot; the screen
        // follows the end itself while the reader is at the bottom.
        mLog.setLayoutManager(new LinearLayoutManager(context));
        mLog.setItemAnimator(null);
        mLog.setVerticalScrollBarEnabled(true);
        // The thumb sits in the card's own margin, beside the lines rather than over their ends.
        mLog.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
        mLog.setPadding(0, 0, dp(context, 8), 0);
        mLog.setClipToPadding(false);
        mAdapter = new LogAdapter(context);
        mLog.setAdapter(mAdapter);
        logCard.addView(mLog, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        mEndCard = new LinearLayout(context);
        mEndCard.setOrientation(LinearLayout.VERTICAL);
        mEndCard.setPadding(pad, dp(context, 12), pad, dp(context, 14));
        mEndTitle = new TextView(context);
        mEndTitle.setTextAppearance(M3.textAppearanceRes(context, com.google.android.material.R.attr.textAppearanceTitleMedium));
        mEndCard.addView(mEndTitle, matchWrap());
        mEndText = new TextView(context);
        mEndText.setTextAppearance(M3.textAppearanceRes(context, com.google.android.material.R.attr.textAppearanceBodyMedium));
        LinearLayout.LayoutParams endTextLp = matchWrap();
        endTextLp.topMargin = dp(context, 6);
        mEndCard.addView(mEndText, endTextLp);
        mSummary = new LinearLayout(context);
        mSummary.setOrientation(LinearLayout.VERTICAL);
        mEndCard.addView(mSummary, matchWrap());
        LinearLayout.LayoutParams endLp = matchWrap();
        endLp.topMargin = dp(context, 8);
        // The card's right padding is the scrollbar's; the end card keeps the left's distance.
        endLp.rightMargin = dp(context, 8);
        logCard.addView(mEndCard, endLp);
        mLogCard = logCard;
        LinearLayout.LayoutParams logLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        logLp.topMargin = dp(context, 12);
        root.addView(logCard, logLp);

        mEmpty = new TextView(context);
        mEmpty.setText(R.string.install_nothing);
        mEmpty.setGravity(Gravity.CENTER);
        mEmpty.setTextAppearance(M3.textAppearanceRes(context, com.google.android.material.R.attr.textAppearanceBodyLarge));
        mEmpty.setTextColor(M3.onSurfaceVariant(context));
        root.addView(mEmpty, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        mNext = new TextView(context);
        mNext.setTextAppearance(M3.textAppearanceRes(context, com.google.android.material.R.attr.textAppearanceBodyMedium));
        mNext.setTextColor(M3.onSurfaceVariant(context));
        mNext.setSingleLine(true);
        mNext.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nextLp = matchWrap();
        nextLp.topMargin = dp(context, 8);
        root.addView(mNext, nextLp);

        // Notifications off: the run goes on when the user leaves, but nothing would show it.
        LinearLayout notifyRow = new LinearLayout(context);
        notifyRow.setOrientation(LinearLayout.HORIZONTAL);
        notifyRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView notifyText = new TextView(context);
        notifyText.setText(R.string.install_notifications_off);
        notifyText.setTextAppearance(M3.textAppearanceRes(context, com.google.android.material.R.attr.textAppearanceBodyMedium));
        notifyText.setTextColor(M3.onSurfaceVariant(context));
        notifyText.setMaxLines(2);
        notifyText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        notifyRow.addView(notifyText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        MaterialButton turnOn = new MaterialButton(context, null, android.R.attr.borderlessButtonStyle);
        turnOn.setText(R.string.install_notifications_turn_on);
        turnOn.setTextColor(M3.primary(context));
        turnOn.setSingleLine(true);
        turnOn.setMinWidth(0);
        turnOn.setMinimumWidth(0);
        turnOn.setOnClickListener(v -> openNotificationSettings());
        LinearLayout.LayoutParams turnOnLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        turnOnLp.setMarginStart(dp(context, 8));
        notifyRow.addView(turnOn, turnOnLp);
        mNotifyRow = notifyRow;
        LinearLayout.LayoutParams notifyLp = matchWrap();
        notifyLp.topMargin = dp(context, 4);
        root.addView(notifyRow, notifyLp);

        // The buttons, in reach of the thumb: the action, Close beside Try again, and the log's copy.
        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        mPrimary = new MaterialButton(context);
        mClose = new MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        mClose.setText(R.string.install_close);
        mClose.setOnClickListener(v -> {
            mRun.dismiss();
            leave();
        });
        mSecondary = new MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        mSecondary.setIconResource(R.drawable.ic_ms_content_copy);
        mSecondary.setIconTint(ColorStateList.valueOf(M3.onSurfaceVariant(context)));
        mSecondary.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        mSecondary.setIconPadding(0);
        mSecondary.setPadding(0, 0, 0, 0);
        mSecondary.setContentDescription(getString(R.string.install_copy_log));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(mSecondary, getString(R.string.install_copy_log));
        mSecondary.setOnClickListener(v -> copyLog());
        mPrimary.setOnClickListener(v -> primary());
        for (MaterialButton b : new MaterialButton[] {mPrimary, mClose, mSecondary}) {
            b.setSingleLine(true);
            b.setEllipsize(android.text.TextUtils.TruncateAt.END);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
        }
        LinearLayout.LayoutParams primaryLp = new LinearLayout.LayoutParams(0, dp(context, 56), 1f);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(0, dp(context, 56), 1f);
        closeLp.setMarginStart(dp(context, 12));
        LinearLayout.LayoutParams secondaryLp = new LinearLayout.LayoutParams(dp(context, 56), dp(context, 56));
        secondaryLp.setMarginStart(dp(context, 12));
        buttons.addView(mPrimary, primaryLp);
        buttons.addView(mClose, closeLp);
        buttons.addView(mSecondary, secondaryLp);
        LinearLayout.LayoutParams buttonsLp = matchWrap();
        buttonsLp.topMargin = dp(context, 12);
        root.addView(buttons, buttonsLp);
        return root;
    }

    @Override
    public void onStart() {
        super.onStart();
        // Read once per showing: turning them on happens on the system page, and coming back
        // from it starts this screen again.
        mNotificationsShow = InstallScreen.notificationShows(requireContext());
        mRun.addListener(this);
        mRun.screenShown(true);
        mMeters = new InstallUi.Meters(mRun, this);
        mMeters.start();
        mShownAdded = -1;
        mShownState = null;
        onInstallChanged();
    }

    @Override
    public void onStop() {
        if (mMeters != null) mMeters.stop();
        mMeters = null;
        mRun.removeListener(this);
        mRun.screenShown(false);
        super.onStop();
    }

    @Override
    public void onDestroy() {
        mCopier.shutdown();
        mHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    /** What is being installed, or was: "Installing" is only for a screen with nothing to name. */
    @Nullable
    @Override
    public CharSequence settingsPageTitle() {
        Context context = getContext();
        return context == null || mRun == null ? null : InstallScreen.title(context, mRun.snapshot().job);
    }

    @Override
    public void onInstallChanged() {
        Context context = getContext();
        if (context == null || mStep == null) return;
        InstallRun.Snapshot now = mRun.snapshot();
        boolean idle = now.state == InstallRun.State.IDLE;
        Activity activity = getActivity();
        if (activity != null) activity.setTitle(InstallScreen.title(context, now.job));

        setVisible(mEmpty, idle);
        setVisible(mLogCard, !idle);
        // A short screen (a phone on its side) gives the room to the log: the meters are the extra.
        setVisible(mMeterRow, !idle && context.getResources().getConfiguration().screenHeightDp >= SHORT_SCREEN_DP);
        setVisible(mProgress, !idle);
        setVisible((View) mStep.getParent(), !idle);
        renderStep(context, now);
        renderLog(now);
        renderEnd(context, now);
        renderButtons(now);
        String next = now.queued.isEmpty() ? null
            : getString(R.string.install_next, InstallScreen.title(context, now.queued.get(0)));
        setVisible(mNext, next != null);
        setText(mNext, next);
        setVisible(mNotifyRow, now.state == InstallRun.State.RUNNING
            && !mNotificationsShow);
        mShownState = now.state;
    }

    private void renderStep(@NonNull Context context, @NonNull InstallRun.Snapshot now) {
        @ColorInt int accent;
        String step;
        switch (now.state) {
            case RUNNING:
                accent = now.stopping ? M3.error(context) : M3.primary(context);
                step = now.stopping ? getString(R.string.install_state_stopping)
                    : InstallScreen.step(context, now.step, now.subject);
                break;
            case DONE:
                accent = M3.primary(context);
                step = getString(R.string.install_state_done);
                break;
            case STOPPED:
                accent = M3.error(context);
                step = getString(R.string.install_state_stopped);
                break;
            case INTERRUPTED:
                accent = M3.error(context);
                step = getString(R.string.install_state_interrupted);
                break;
            default:
                accent = M3.error(context);
                step = getString(R.string.install_state_failed);
                break;
        }
        boolean bad = now.state.ended() && now.state != InstallRun.State.DONE;
        setText(mStep, step);
        if (mStep.getCurrentTextColor() != accent) mStep.setTextColor(accent);
        int total = now.total;
        int done = now.state == InstallRun.State.DONE ? total : now.done;
        String count = total > 0 ? getString(R.string.install_count, done, total) : null;
        String percent = now.state == InstallRun.State.RUNNING && now.percent >= 0
            ? getString(R.string.install_percent, now.percent) : null;
        InstallUi.tintChip(mCount, bad);
        InstallUi.tintChip(mPercent, bad);
        setVisible(mCount, count != null);
        setText(mCount, count);
        setVisible(mPercent, percent != null);
        setText(mPercent, percent);

        // The bar: a still wave while it runs, flat once it ended.
        if (mProgress.getIndicatorColor().length != 1 || mProgress.getIndicatorColor()[0] != accent) {
            mProgress.setIndicatorColor(accent);
        }
        int amplitude = now.state == InstallRun.State.RUNNING ? dp(context, 3) : 0;
        if (mProgress.getWaveAmplitude() != amplitude) mProgress.setWaveAmplitude(amplitude);
        int value = now.state == InstallRun.State.DONE ? 100 : Math.max(0, now.percent);
        boolean unknown = now.state == InstallRun.State.RUNNING && now.percent < 0;
        if (unknown != mProgress.isIndeterminate()) {
            if (unknown) {
                mProgress.setVisibility(View.INVISIBLE);
                mProgress.setIndeterminate(true);
                mProgress.setVisibility(View.VISIBLE);
            } else {
                mProgress.setIndeterminate(false);
            }
        }
        if (!unknown && mProgress.getProgress() != value) {
            mProgress.setProgressCompat(value, mShownState == InstallRun.State.RUNNING);
        }
    }

    private void renderLog(@NonNull InstallRun.Snapshot now) {
        if (now.added == mShownAdded && now.state == mShownState) return;
        boolean atEnd = !mLog.canScrollVertically(1);
        long fresh = mShownAdded < 0 ? -1 : now.added - mShownAdded;
        int before = mAdapter.getItemCount();
        mAdapter.lines = now.lines;
        if (fresh > 0 && before + fresh == now.lines.size()) {
            mAdapter.notifyItemRangeInserted(before, (int) fresh);
        } else if (fresh != 0) {
            mAdapter.notifyDataSetChanged();
        }
        mShownAdded = now.added;
        if (atEnd && mAdapter.getItemCount() > 0) mLog.scrollToPosition(mAdapter.getItemCount() - 1);
    }

    private void renderEnd(@NonNull Context context, @NonNull InstallRun.Snapshot now) {
        boolean show = now.state.ended();
        setVisible(mEndCard, show);
        if (!show) return;
        boolean done = now.state == InstallRun.State.DONE;
        mEndCard.setBackground(InstallUi.filled(context, dp(context, 12), !done));
        @ColorInt int on = done ? M3.onSurface(context)
            : M3.color(context, com.google.android.material.R.attr.colorOnErrorContainer, com.google.android.material.R.color.m3_sys_color_dark_on_error_container);
        mEndTitle.setTextColor(done ? M3.primary(context) : on);
        mEndText.setTextColor(on);
        if (done) {
            setText(mEndTitle, getString(now.job != null && now.job.kind == InstallJob.Kind.DESKTOP_REMOVE
                ? R.string.install_summary_removed : R.string.install_summary_done));
            setVisible(mEndText, false);
            setVisible(mSummary, true);
            InstallUi.summary(mSummary, now.summary);
        } else {
            int[] words = InstallUi.endWords(now.state, now.failure);
            setText(mEndTitle, getString(words[0]));
            setText(mEndText, getString(words[1]));
            setVisible(mEndText, true);
            setVisible(mSummary, false);
        }
    }

    private void renderButtons(@NonNull InstallRun.Snapshot now) {
        Context context = mPrimary.getContext();
        int label;
        boolean outlinedStop = false;
        switch (now.state) {
            case RUNNING: label = R.string.install_stop; outlinedStop = true; break;
            case IDLE: label = R.string.install_close; break;
            case DONE: label = R.string.install_done; break;
            default: label = mRun.canRetry() ? R.string.install_try_again : R.string.install_close; break;
        }
        setText(mPrimary, getString(label));
        if (outlinedStop) {
            @ColorInt int error = M3.error(context);
            mPrimary.setBackgroundTintList(ColorStateList.valueOf(android.graphics.Color.TRANSPARENT));
            mPrimary.setTextColor(error);
            mPrimary.setStrokeColor(ColorStateList.valueOf(error));
            mPrimary.setStrokeWidth(dp(context, 1));
            mPrimary.setRippleColor(ColorStateList.valueOf(M3.stateLayer(error, M3.STATE_PRESSED)));
        } else {
            @ColorInt int primary = M3.primary(context);
            @ColorInt int onPrimary = M3.color(context, com.google.android.material.R.attr.colorOnPrimary, com.google.android.material.R.color.m3_sys_color_dark_on_primary);
            mPrimary.setBackgroundTintList(ColorStateList.valueOf(primary));
            mPrimary.setTextColor(onPrimary);
            mPrimary.setStrokeWidth(0);
            mPrimary.setRippleColor(ColorStateList.valueOf(M3.stateLayer(onPrimary, M3.STATE_PRESSED)));
        }
        boolean enabled = !now.stopping;
        if (mPrimary.isEnabled() != enabled) mPrimary.setEnabled(enabled);
        setVisible(mSecondary, now.state != InstallRun.State.IDLE);
        // Try again already holds the primary place; Close is the way out beside it.
        setVisible(mClose, now.state.ended() && now.state != InstallRun.State.DONE && mRun.canRetry());
    }

    private void openNotificationSettings() {
        Context context = requireContext();
        try {
            startActivity(InstallScreen.notificationSettings(context));
        } catch (android.content.ActivityNotFoundException e) {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.fromParts("package", context.getPackageName(), null)));
        }
    }

    private void primary() {
        switch (mRun.state()) {
            case RUNNING:
                new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.install_stop_title)
                    .setMessage(R.string.install_stop_message)
                    .setNegativeButton(R.string.install_keep_going, null)
                    .setPositiveButton(R.string.install_stop, (d, w) -> mRun.stop())
                    .show();
                return;
            case DONE:
                mRun.dismiss();
                leave();
                return;
            case IDLE:
                leave();
                return;
            default:
                if (mRun.canRetry()) mRun.retry();
                else {
                    mRun.dismiss();
                    leave();
                }
        }
    }

    private void leave() {
        FragmentActivity activity = getActivity();
        if (activity != null) activity.getOnBackPressedDispatcher().onBackPressed();
    }

    private void copyLog() {
        Context app = requireContext().getApplicationContext();
        mCopier.execute(() -> {
            String text = mRun.rawLog();
            mHandler.post(() -> {
                // Android 13 and later confirm a copy themselves; a second confirmation covers the step.
                ShareUtils.copyTextToClipboard(app, app.getString(R.string.install_clipboard_label), text,
                    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
                        ? null : app.getString(R.string.install_copied));
            });
        });
    }

    @Override
    public void onMeters(@NonNull InstallUi.MeterValues values) {
        Context context = getContext();
        if (context == null || mDownload == null) return;
        String none = getString(R.string.install_meter_none);
        boolean running = mRun.isRunning();
        mDownload.set(values.download < 0 || !running ? none
            : getString(R.string.install_rate, Formatter.formatShortFileSize(context, values.download)),
            values.downloadHistory, values.downloadMax);
        mCpu.set(values.cpu < 0 || !running ? none : getString(R.string.install_percent, values.cpu),
            values.cpuHistory, 100);
        mMemory.set(values.free < 0 ? none : Formatter.formatShortFileSize(context, values.free),
            values.freeHistory, values.total > 0 ? values.total : values.freeHistory.max());
    }

    /** One log line: its sign in a column of its own, the text wrapping under itself. */
    private static final class LogAdapter extends RecyclerView.Adapter<LogAdapter.Row> {
        @NonNull List<InstallLog.Line> lines = new ArrayList<>();
        private final InstallUi.LogStyle style;

        LogAdapter(@NonNull Context context) {
            style = new InstallUi.LogStyle(context);
        }

        static final class Row extends RecyclerView.ViewHolder {
            final TextView sign;
            final TextView text;

            Row(@NonNull LinearLayout view, @NonNull TextView sign, @NonNull TextView text) {
                super(view);
                this.sign = sign;
                this.text = text;
            }
        }

        @NonNull
        @Override
        public Row onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context context = parent.getContext();
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView sign = style.sign(context);
            sign.setGravity(Gravity.CENTER_HORIZONTAL);
            row.addView(sign, new LinearLayout.LayoutParams(style.signWidth, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView text = style.text(context);
            row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            return new Row(row, sign, text);
        }

        @Override
        public void onBindViewHolder(@NonNull Row row, int position) {
            InstallLog.Line line = lines.get(position);
            row.sign.setText(InstallUi.glyph(line.sign));
            row.text.setText(line.text);
            int colour = style.colour(line.sign);
            row.sign.setTextColor(style.signColour(line.sign));
            row.text.setTextColor(colour);
        }

        @Override
        public int getItemCount() {
            return lines.size();
        }
    }

    private static void setVisible(@NonNull View view, boolean visible) {
        int v = visible ? View.VISIBLE : View.GONE;
        if (view.getVisibility() != v) view.setVisibility(v);
    }

    private static void setText(@NonNull TextView view, @Nullable CharSequence text) {
        CharSequence value = text == null ? "" : text;
        if (!android.text.TextUtils.equals(view.getText(), value)) view.setText(value);
    }

    @NonNull
    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static int dp(@NonNull Context context, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
            context.getResources().getDisplayMetrics()));
    }
}
