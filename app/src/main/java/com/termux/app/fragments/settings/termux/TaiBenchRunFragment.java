package com.termux.app.fragments.settings.termux;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.install.InstallUi;
import com.termux.app.material.M3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The run screen (spec Screens, Run), in the install screen's look: one screen from the checks to
 * the end. Ready lists the checks and starts the plan {@link TaiBenchSession#ready()} holds; then
 * the step line and chips follow the run, the meters read Speed, Heat and Free memory, and the box
 * holds a signed line per step with the live reply under them. The cool-down shows the model that
 * just finished at the box's foot. Leaving pauses the run at the end of its step; it waits for
 * Continue, with a notification while you are away.
 *
 * <p>The screen only draws {@link TaiBenchSession}'s state, which goes on without it. What it
 * shows comes from {@link TaiBenchRunScreen}; the lines are rebuilt only when they change, the
 * live reply on every token. The screen stays on while it is visible.
 */
@Keep
public class TaiBenchRunFragment extends Fragment implements TaiBenchSession.Listener, TaiBenchMeters.Listener {
    private static final String STATE_HIDDEN = "tai_bench_reply_hidden";
    private static final String STATE_REMOVE = "tai_bench_remove_downloads";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService checker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "tai-bench-check");
        thread.setDaemon(true);
        return thread;
    });
    private final Runnable poll = this::readChecks;

    private TaiBenchFrame frame;
    private ScrollView scroll;
    private LinearLayout lineList;
    private View removeRow;
    private View replyRule;
    private TaiBenchLiveView live;
    private LinearLayout coolCard;
    private InstallUi.LogStyle style;
    @Nullable private TaiBenchMeters meters;

    private boolean hidden;
    /** Set while a finished model's Result opens over this screen, so leaving for it does not pause. */
    private boolean openingResult;
    private boolean remove = true;
    /** Start was tapped: the plan is on its way, so Start does not take a second tap. */
    private boolean starting;
    @Nullable private TaiBenchChecks.Result checks;
    @NonNull private List<TaiBenchRunScreen.Line> shownLines = Collections.emptyList();
    private long lastDownloadBytes = -1L;
    private long lastDownloadAt;
    private double downloadRate = -1.0;
    /** Whether the Speed meter's graph holds a download's rate rather than a test's figure. */
    private boolean speedOfDownload;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            hidden = savedInstanceState.getBoolean(STATE_HIDDEN, false);
            remove = savedInstanceState.getBoolean(STATE_REMOVE, true);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        Context context = requireContext();
        style = new InstallUi.LogStyle(context);
        frame = new TaiBenchFrame(context, new String[] {getString(R.string.tai_bench_meter_speed),
            getString(R.string.tai_bench_meter_heat), getString(R.string.install_meter_memory)});

        // The box: the lines, the switch Ready adds under the downloads, the live reply, and the
        // cool-down's finished model at the foot.
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(InstallUi.outlined(context, TaiBenchViews.dp(context, 16)));
        box.setPadding(TaiBenchViews.dp(context, 12), TaiBenchViews.dp(context, 8), TaiBenchViews.dp(context, 4),
            TaiBenchViews.dp(context, 12));
        scroll = new ScrollView(context);
        scroll.setId(R.id.tai_bench_scroll);
        scroll.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
        scroll.setPadding(0, 0, TaiBenchViews.dp(context, 8), 0);
        scroll.setClipToPadding(false);
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        lineList = new LinearLayout(context);
        lineList.setOrientation(LinearLayout.VERTICAL);
        column.addView(lineList, TaiBenchViews.block(context, 0));
        removeRow = buildRemoveRow(context);
        column.addView(removeRow, TaiBenchViews.block(context, 2));
        replyRule = new View(context);
        replyRule.setBackgroundColor(M3.outlineVariant(context));
        LinearLayout.LayoutParams ruleLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, TaiBenchViews.dp(context, 1));
        ruleLp.topMargin = TaiBenchViews.dp(context, 10);
        column.addView(replyRule, ruleLp);
        live = new TaiBenchLiveView(context);
        column.addView(live, TaiBenchViews.block(context, 8));
        scroll.addView(column, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        coolCard = new LinearLayout(context);
        coolCard.setOrientation(LinearLayout.VERTICAL);
        coolCard.setPadding(TaiBenchViews.dp(context, 12), TaiBenchViews.dp(context, 10), TaiBenchViews.dp(context, 12),
            TaiBenchViews.dp(context, 12));
        coolCard.setVisibility(View.GONE);
        LinearLayout.LayoutParams coolLp = TaiBenchViews.block(context, 8);
        coolLp.rightMargin = TaiBenchViews.dp(context, 8);
        box.addView(coolCard, coolLp);
        FrameLayout.LayoutParams boxLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        int side = TaiBenchViews.dp(context, 16);
        boxLp.setMargins(side, 0, side, 0);
        frame.content.addView(box, boxLp);

        frame.left.setOnClickListener(v -> onLeft());
        frame.right.setOnClickListener(v -> onRight());
        return frame.root;
    }

    @NonNull
    private View buildRemoveRow(@NonNull Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(style.signWidth, 0, 0, 0);
        TextView text = TaiBenchViews.body(context, getString(R.string.tai_bench_check_remove_afterwards));
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        MaterialSwitch toggle = new MaterialSwitch(context);
        toggle.setChecked(remove);
        toggle.setContentDescription(getString(R.string.tai_bench_check_remove_afterwards));
        toggle.setOnCheckedChangeListener((button, checked) -> remove = checked);
        row.addView(toggle);
        row.setVisibility(View.GONE);
        return row;
    }

    @Override
    public void onStart() {
        super.onStart();
        keepScreenOn(true);
        // The screen shows: the paused notification is for when it does not.
        TaiBenchNotice.cancel(requireContext());
        TaiBenchSession.get().addListener(this);
        meters = new TaiBenchMeters(requireContext(), this);
        meters.start();
        shownLines = Collections.emptyList();
        bind();
        if (TaiBenchSession.get().ready() != null && !TaiBenchSession.get().isActive()) readChecks();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() != null) getActivity().setTitle(R.string.tai_bench_title);
    }

    @Override
    public void onStop() {
        // Leaving the screen (not a turn of the phone) pauses the run at the end of its step; it
        // waits for Continue. While away, the notification says so.
        Activity activity = getActivity();
        TaiBenchSession session = TaiBenchSession.get();
        // A finished model's Result opens over this screen: the user is still in the benchmark.
        boolean stillHere = openingResult;
        openingResult = false;
        if (activity != null && !activity.isChangingConfigurations() && !stillHere) leave(activity);
        session.removeListener(this);
        if (meters != null) meters.stop();
        meters = null;
        handler.removeCallbacks(poll);
        keepScreenOn(false);
        super.onStop();
    }

    @Override
    public void onDestroy() {
        // Back out of Ready by any route (the system Back too) drops the plan, so no later Run
        // screen opens on it.
        Activity activity = getActivity();
        TaiBenchSession session = TaiBenchSession.get();
        if ((isRemoving() || (activity != null && activity.isFinishing())) && !session.isActive()) session.clearReady();
        checker.shutdownNow();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_HIDDEN, hidden);
        outState.putBoolean(STATE_REMOVE, remove);
    }

    private void keepScreenOn(boolean on) {
        Activity activity = getActivity();
        if (activity == null) return;
        if (on) activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    // ---- drawing ----

    @Override
    public void onBenchStateChanged(@NonNull TaiBenchRunState state) {
        bind();
    }

    @NonNull
    private TaiBenchRunScreen.Mode mode() {
        TaiBenchSession session = TaiBenchSession.get();
        return TaiBenchRunScreen.mode(session.state(), session.isActive(), session.ready() != null, session.paused());
    }

    private void bind() {
        if (!isAdded() || frame == null) return;
        Context context = requireContext();
        TaiBenchSession session = TaiBenchSession.get();
        TaiBenchRunState state = session.state();
        TaiBenchRunScreen.Mode mode = mode();
        if (mode != TaiBenchRunScreen.Mode.READY) {
            // The plan has started (or a run was going already): nothing waits on Ready any more.
            if (session.isActive()) session.clearReady();
            starting = false;
            handler.removeCallbacks(poll);
        }
        bindStep(context, state, mode);
        bindLines(context, state, mode);
        bindButtons(mode);
        boolean replyShown = !hidden && (mode == TaiBenchRunScreen.Mode.RUNNING || mode == TaiBenchRunScreen.Mode.WAITING_HEAT
            || mode == TaiBenchRunScreen.Mode.STOPPING) && (state.live.active || state.live.reply.length() > 0);
        if (replyShown) live.bind(state.live);
        setVisible(live, replyShown);
        setVisible(replyRule, replyShown && lineList.getChildCount() > 0);
        bindCool(context, state, mode);
    }

    private void bindStep(@NonNull Context context, @NonNull TaiBenchRunState state, @NonNull TaiBenchRunScreen.Mode mode) {
        @ColorInt int accent;
        switch (mode) {
            case PAUSED:
            case WAITING_HEAT:
                accent = warning(context);
                break;
            case ENDED_BAD:
                accent = M3.error(context);
                break;
            default:
                accent = M3.primary(context);
                break;
        }
        boolean bad = mode == TaiBenchRunScreen.Mode.ENDED_BAD;
        if (mode == TaiBenchRunScreen.Mode.READY) {
            TaiBenchSession.Ready ready = TaiBenchSession.get().ready();
            frame.setStep(ready == null ? "" : ready.step, accent);
            TaiBenchFrame.setChip(frame.count, ready == null ? null : getString(R.string.install_count, 0, ready.count), false);
            TaiBenchFrame.setChip(frame.percent, null, false);
            frame.setBar(0, accent, false);
            return;
        }
        frame.setStep(TaiBenchRunScreen.step(context, state, mode, System.currentTimeMillis()), accent);
        TaiBenchFrame.setChip(frame.count, mode == TaiBenchRunScreen.Mode.IDLE ? null : TaiBenchRunScreen.count(context, state), bad);
        int percent = TaiBenchRunScreen.percent(state);
        boolean going = mode == TaiBenchRunScreen.Mode.RUNNING || mode == TaiBenchRunScreen.Mode.COOLING
            || mode == TaiBenchRunScreen.Mode.WAITING_HEAT || mode == TaiBenchRunScreen.Mode.STOPPING
            || mode == TaiBenchRunScreen.Mode.PAUSED;
        TaiBenchFrame.setChip(frame.percent, going ? getString(R.string.install_percent, percent) : null, false);
        boolean waving = going && mode != TaiBenchRunScreen.Mode.PAUSED;
        frame.setBar(mode == TaiBenchRunScreen.Mode.IDLE ? -1 : percent, accent, waving);
    }

    private void bindLines(@NonNull Context context, @NonNull TaiBenchRunState state, @NonNull TaiBenchRunScreen.Mode mode) {
        List<TaiBenchRunScreen.Line> lines;
        boolean ready = mode == TaiBenchRunScreen.Mode.READY;
        if (ready) {
            TaiBenchChecks.Result result = checks;
            lines = result == null ? Collections.singletonList(new TaiBenchRunScreen.Line(TaiBenchRunScreen.SIGN_QUIET,
                getString(R.string.tai_bench_loading), TaiBenchRunScreen.Tone.QUIET, null)) : result.lines;
        } else {
            String heldAt = mode == TaiBenchRunScreen.Mode.PAUSED
                ? DateFormat.getTimeFormat(context).format(new java.util.Date(TaiBenchSession.get().pausedAtMs())) : "";
            lines = TaiBenchRunScreen.lines(context, state, mode, heldAt);
            if (lines.isEmpty()) {
                lines = Collections.singletonList(new TaiBenchRunScreen.Line(TaiBenchRunScreen.SIGN_QUIET,
                    getString(mode == TaiBenchRunScreen.Mode.IDLE ? R.string.tai_bench_step_nothing_summary
                        : R.string.tai_bench_loading), TaiBenchRunScreen.Tone.QUIET, null));
            }
        }
        TaiBenchSession.Ready plan = TaiBenchSession.get().ready();
        setVisible(removeRow, ready && plan != null && hasDownloads(plan));
        if (lines.equals(shownLines)) return;
        boolean atEnd = !scroll.canScrollVertically(1);
        lineList.removeAllViews();
        for (TaiBenchRunScreen.Line line : lines) lineList.addView(lineView(context, line, ready));
        shownLines = new ArrayList<>(lines);
        // Follow the end while the reader is there; Ready reads from the top.
        if (!ready && atEnd) scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private static boolean hasDownloads(@NonNull TaiBenchSession.Ready plan) {
        for (TaiBenchSession.Model model : plan.models) if (!model.installed) return true;
        return false;
    }

    @NonNull
    private View lineView(@NonNull Context context, @NonNull TaiBenchRunScreen.Line line, boolean ready) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView sign = style.sign(context);
        sign.setText(line.sign);
        sign.setTextColor(signColour(context, line.tone));
        row.addView(sign, new LinearLayout.LayoutParams(style.signWidth, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (ready) {
            // A check: its title over a sentence, in the reading face rather than the log's.
            row.setPadding(0, TaiBenchViews.dp(context, 5), 0, TaiBenchViews.dp(context, 5));
            sign.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            LinearLayout words = new LinearLayout(context);
            words.setOrientation(LinearLayout.VERTICAL);
            TextView title = new TextView(context);
            title.setTextAppearance(M3.textAppearanceRes(context, com.google.android.material.R.attr.textAppearanceBodyMedium));
            title.setTypeface(Typeface.create(title.getTypeface(), Typeface.BOLD));
            title.setTextColor(line.tone == TaiBenchRunScreen.Tone.ERROR ? M3.error(context) : M3.onSurface(context));
            title.setText(line.text);
            words.addView(title);
            if (line.detail != null) {
                TextView detail = new TextView(context);
                detail.setTextAppearance(M3.textAppearanceRes(context, com.google.android.material.R.attr.textAppearanceBodySmall));
                detail.setTextColor(line.tone == TaiBenchRunScreen.Tone.ERROR ? M3.error(context) : M3.onSurfaceVariant(context));
                detail.setText(line.detail);
                words.addView(detail);
            }
            row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            return row;
        }
        TextView text = style.text(context);
        text.setText(line.text);
        text.setTextColor(textColour(context, line.tone));
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (line.resultKey != null) {
            String key = line.resultKey;
            row.setClickable(true);
            row.setFocusable(true);
            row.setBackgroundResource(TaiBenchViews.selectable(context));
            row.setOnClickListener(v -> openResult(key));
        }
        return row;
    }

    @ColorInt
    private static int signColour(@NonNull Context context, @NonNull TaiBenchRunScreen.Tone tone) {
        switch (tone) {
            case WARN: return warning(context);
            case ERROR: return M3.error(context);
            case QUIET: return M3.onSurfaceVariant(context);
            default: return M3.primary(context);
        }
    }

    @ColorInt
    private static int textColour(@NonNull Context context, @NonNull TaiBenchRunScreen.Tone tone) {
        switch (tone) {
            case WARN: return warning(context);
            case ERROR: return M3.error(context);
            case QUIET: return M3.onSurfaceVariant(context);
            default: return M3.onSurface(context);
        }
    }

    /** The warning tone, the theme's tertiary: what the install log's warnings use. */
    @ColorInt
    static int warning(@NonNull Context context) {
        return M3.color(context, com.google.android.material.R.attr.colorTertiary,
            com.google.android.material.R.color.m3_sys_color_dark_tertiary);
    }

    private void bindButtons(@NonNull TaiBenchRunScreen.Mode mode) {
        String stop = getString(R.string.tai_bench_stop);
        switch (mode) {
            case READY:
                frame.setButtons(getString(R.string.tai_bench_back), false, getString(R.string.tai_bench_check_start));
                frame.left.setEnabled(true);
                frame.right.setEnabled(!starting && checks != null && !checks.blocked);
                return;
            case COOLING:
                frame.setButtons(stop, true, getString(R.string.tai_bench_skip_wait));
                break;
            case PAUSED:
                frame.setButtons(stop, true, getString(R.string.tai_bench_continue));
                break;
            case RUNNING:
            case WAITING_HEAT:
            case STOPPING:
                frame.setButtons(stop, true, getString(hidden ? R.string.tai_bench_reply_show : R.string.tai_bench_reply_hide));
                break;
            default:
                frame.setButtons(null, false, getString(R.string.tai_bench_see_results));
                break;
        }
        frame.left.setEnabled(mode != TaiBenchRunScreen.Mode.STOPPING);
        frame.right.setEnabled(true);
    }

    /** The cool-down's card: the model that just finished, its verdict, figures, rank and "New best". */
    private void bindCool(@NonNull Context context, @NonNull TaiBenchRunState state, @NonNull TaiBenchRunScreen.Mode mode) {
        TaiBenchRunState.Entry last = state.lastFinished;
        boolean show = mode == TaiBenchRunScreen.Mode.COOLING && last != null
            && last.status == TaiBenchRunState.EntryStatus.DONE;
        setVisible(coolCard, show);
        if (!show) return;
        String signature = last.key + '|' + last.rank + '|' + last.newBest + '|' + last.verdict;
        if (signature.equals(coolCard.getTag())) return;
        coolCard.setTag(signature);
        coolCard.removeAllViews();
        TaiBenchViews.Tint tint = TaiBenchViews.verdictTint(context, last.voice ? null : last.verdict);
        coolCard.setBackground(TaiBenchViews.rounded(context, tint.container, 12));
        LinearLayout head = new LinearLayout(context);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = TaiBenchViews.title(context, TaiBenchRunScreen.title(context, last));
        name.setTextColor(tint.onContainer);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (last.newBest) {
            TextView best = TaiBenchViews.pill(context, getString(R.string.tai_bench_new_best), TaiModelCentreRows.Tone.WARN);
            LinearLayout.LayoutParams bestLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bestLp.setMarginStart(TaiBenchViews.dp(context, 8));
            head.addView(best, bestLp);
        }
        coolCard.addView(head);
        List<String[]> cells = new ArrayList<>();
        if (last.voice) {
            cells.add(new String[] {getString(R.string.tai_bench_voice_result_speed), TaiBenchViews.realtime(context, last.realtime)});
            cells.add(new String[] {getString(R.string.tai_bench_voice_result_wer), TaiBenchViews.wordErrors(context, last.wer)});
        } else {
            cells.add(new String[] {getString(R.string.tai_bench_figure_verdict), TaiBenchViews.verdictLabel(context, last.verdict)
                + (last.rank > 0 ? " · " + getString(R.string.tai_bench_rank, last.rank) : "")});
            cells.add(new String[] {getString(R.string.tai_bench_result_writes), TaiBenchViews.tps(context, last.decodeTps)});
            if (last.ttftMs > 0) cells.add(new String[] {getString(R.string.tai_bench_result_starts), TaiBenchViews.millis(context, last.ttftMs)});
            if (last.readMs > 0) cells.add(new String[] {getString(R.string.tai_bench_result_reads), TaiBenchViews.waitSeconds(context, last.readMs)});
        }
        coolCard.addView(TaiBenchViews.figureGrid(context, cells, tint.onContainer), TaiBenchViews.block(context, 6));
    }

    // ---- meters ----

    @Override
    public void onReading(@NonNull TaiBenchMeters.Reading reading) {
        TaiBenchMeters shown = meters;
        if (!isAdded() || frame == null || shown == null) return;
        Context context = requireContext();
        TaiBenchRunState state = TaiBenchSession.get().state();
        TaiBenchRunScreen.Mode mode = mode();
        // Speed: the download's rate while a model downloads, else the test's own figure.
        String speedText = getString(R.string.install_meter_none);
        float speedValue = 0f;
        long downloaded = downloadedBytes(state);
        long now = android.os.SystemClock.elapsedRealtime();
        boolean downloading = downloadRunning(state);
        if (downloading && lastDownloadBytes >= 0L && now > lastDownloadAt) {
            downloadRate = Math.max(0.0, (downloaded - lastDownloadBytes) * 1000.0 / (now - lastDownloadAt));
        }
        lastDownloadBytes = downloaded;
        lastDownloadAt = now;
        if (downloading && downloadRate >= 0.0) {
            speedText = getString(R.string.install_rate, Formatter.formatShortFileSize(context, Math.round(downloadRate)));
            speedValue = (float) downloadRate;
        } else if (mode == TaiBenchRunScreen.Mode.RUNNING || mode == TaiBenchRunScreen.Mode.STOPPING) {
            TaiBenchRunState.Dial dial = state.dial(System.currentTimeMillis());
            if (dial.kind == TaiBenchRunState.DialKind.DECODE && dial.value > 0) {
                speedText = TaiBenchViews.tps(context, dial.value);
                speedValue = (float) dial.value;
            } else if (dial.kind == TaiBenchRunState.DialKind.REALTIME && dial.value > 0) {
                speedText = TaiBenchViews.realtime(context, dial.value);
                speedValue = (float) dial.value;
            } else if (state.live.active && state.live.tps > 0) {
                speedText = TaiBenchViews.tps(context, state.live.tps);
                speedValue = (float) state.live.tps;
            }
        }
        // One graph, one unit: a download's bytes would flatten the tokens drawn after them.
        if (downloading != speedOfDownload) shown.speed.clear();
        speedOfDownload = downloading;
        shown.speed.add(speedValue);
        frame.meters[0].set(speedText, shown.speed, shown.speed.max());
        frame.meters[1].setLevel(TaiBenchViews.heatLabel(context, reading.heat()), reading.heatLevel(), TaiBenchMeters.HEAT_LEVELS);
        frame.meters[1].setColor(TaiBenchViews.heatColour(context, reading.thermalStatus));
        frame.meters[2].set(reading.freeBytes < 0 ? getString(R.string.install_meter_none)
            : Formatter.formatShortFileSize(context, reading.freeBytes), shown.free,
            reading.totalBytes > 0 ? reading.totalBytes : shown.free.max());
        // The cool-down counts down by the second.
        if (mode == TaiBenchRunScreen.Mode.COOLING) bindStep(context, state, mode);
    }

    private static long downloadedBytes(@NonNull TaiBenchRunState state) {
        long sum = 0L;
        for (TaiBenchRunState.Download download : state.downloads) sum += Math.max(0L, download.bytesRead);
        return sum;
    }

    private static boolean downloadRunning(@NonNull TaiBenchRunState state) {
        for (TaiBenchRunState.Download download : state.downloads) {
            if (download.status == TaiBenchRunState.StepStatus.RUNNING) return true;
        }
        return false;
    }

    // ---- Ready's checks ----

    private void readChecks() {
        handler.removeCallbacks(poll);
        Context context = getContext();
        TaiBenchSession.Ready plan = TaiBenchSession.get().ready();
        if (context == null || plan == null || checker.isShutdown() || mode() != TaiBenchRunScreen.Mode.READY) return;
        Context app = context.getApplicationContext();
        checker.execute(() -> {
            TaiBenchChecks.Result result = TaiBenchChecks.read(app, plan.models);
            handler.post(() -> {
                if (!isAdded() || getView() == null || !isStarted()) return;
                checks = result;
                bind();
                handler.postDelayed(poll, TaiBenchChecks.POLL_MS);
            });
        });
    }

    private boolean isStarted() {
        return getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED);
    }

    // ---- actions ----

    private void onLeft() {
        if (mode() == TaiBenchRunScreen.Mode.READY) {
            TaiBenchSession.get().clearReady();
            Activity activity = getActivity();
            if (activity != null) activity.onBackPressed();
            return;
        }
        confirmStop();
    }

    private void onRight() {
        Context context = getContext();
        if (context == null) return;
        TaiBenchSession session = TaiBenchSession.get();
        switch (mode()) {
            case READY: {
                TaiBenchSession.Ready plan = session.ready();
                if (plan == null || starting || checks == null || checks.blocked) return;
                starting = true;
                TaiMotion.tick(frame.right);
                bindButtons(TaiBenchRunScreen.Mode.READY);
                plan.starter.start(context, new TaiBenchSession.Plan(plan.presetId, plan.compare, plan.models, remove));
                return;
            }
            case COOLING:
                TaiMotion.tick(frame.right);
                session.skipWait(context);
                return;
            case PAUSED:
                session.resume(context);
                return;
            case RUNNING:
            case WAITING_HEAT:
            case STOPPING:
                hidden = !hidden;
                bind();
                return;
            default:
                openHome();
        }
    }

    private void confirmStop() {
        Context context = getContext();
        if (context == null) return;
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.tai_bench_stop_title)
            .setMessage(R.string.tai_bench_stop_message)
            .setPositiveButton(R.string.tai_bench_stop, (dialog, which) -> TaiBenchSession.get().stop(context))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void openHome() {
        if (getActivity() instanceof SettingsActivity) {
            ((SettingsActivity) getActivity()).openScreen(TaiBenchHomeFragment.class, R.string.tai_bench_title, null);
        }
    }

    /** Leaving the benchmark mid-run: the run pauses after its step, and the notification says so. */
    static void leave(@NonNull Activity activity) {
        TaiBenchSession session = TaiBenchSession.get();
        TaiBenchRunState state = session.state();
        // One already stopping has nothing to come back to.
        if (!session.isActive() || state.phase == TaiBenchRunState.Phase.STOPPING) return;
        session.leave(activity);
        TaiBenchRunState.Entry entry = state.current();
        String count = TaiBenchRunScreen.count(activity, state);
        String title = activity.getString(R.string.tai_bench_notice_title, entry == null ? activity.getString(R.string.tai_bench_title)
            : entry.displayName + (count == null ? "" : " · " + count));
        TaiBenchNotice.showPaused(activity, title, activity.getString(R.string.tai_bench_notice_text));
    }

    private void openResult(@NonNull String key) {
        openingResult = true;
        if (getActivity() instanceof SettingsActivity) {
            ((SettingsActivity) getActivity()).openScreen(TaiBenchResultFragment.class, R.string.tai_bench_result_title,
                TaiBenchResultFragment.arguments(key));
        }
    }

    private static void setVisible(@NonNull View view, boolean visible) {
        int visibility = visible ? View.VISIBLE : View.GONE;
        if (view.getVisibility() != visibility) view.setVisibility(visibility);
    }
}
