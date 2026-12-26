package com.termux.app.fragments.settings.termux;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.ai.TaiBenchStore;
import com.termux.ai.TaiBenchSuite;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * What the run screen shows for a run's state, apart from the views: which state the screen is
 * in, the step line, the count and percent, and the box's signed lines. Pure but for the
 * strings, so the screen only applies the answer and the tests read it.
 */
final class TaiBenchRunScreen {
    private TaiBenchRunScreen() {
    }

    /** The screen's states, as the spec's Run section names them. */
    enum Mode {
        /** Nothing has started: the checks, with Back and Start. */
        READY,
        /** A model downloads, or a test runs. */
        RUNNING,
        /** The cool-down between models: Skip the wait. */
        COOLING,
        /** The phone is warm and the run waits for it (no skipping). */
        WAITING_HEAT,
        /** You left the screen: it waits for Continue. */
        PAUSED,
        STOPPING,
        DONE,
        /** Stopped or failed. */
        ENDED_BAD,
        /** No run and nothing to start: the screen says so. */
        IDLE
    }

    /**
     * {@code active}: the session has a run going (its state may not have heard an event yet).
     * {@code ready}: a plan waits for Start; it wins over a run that already ended.
     */
    static Mode mode(@NonNull TaiBenchRunState state, boolean active, boolean ready, boolean held) {
        if (!active && ready) return Mode.READY;
        if (state.finished()) return state.phase == TaiBenchRunState.Phase.DONE ? Mode.DONE : Mode.ENDED_BAD;
        if (!active) return Mode.IDLE;
        if (state.phase == TaiBenchRunState.Phase.STOPPING) return Mode.STOPPING;
        if (held) return Mode.PAUSED;
        TaiBenchRunState.Wait wait = state.wait;
        if (state.phase == TaiBenchRunState.Phase.WAITING && wait != null) {
            if (wait.cooldown()) return Mode.COOLING;
            if (!wait.left()) return Mode.WAITING_HEAT;
        }
        return Mode.RUNNING;
    }

    /** "2 / 3": the entry under way (or done) of all of them. */
    @Nullable
    static String count(@NonNull Context context, @NonNull TaiBenchRunState state) {
        int total = state.total();
        if (total <= 0) return null;
        int finished = 0;
        for (TaiBenchRunState.Entry entry : state.entries) if (entry.finished()) finished++;
        int shown = state.finished() || state.current() == null ? finished : finished + 1;
        return context.getString(R.string.install_count, Math.min(shown, total), total);
    }

    /**
     * How far the run has come, 0 to 100: each download one share by its bytes, and the tests one
     * share per planned model, filled by the entries' phases. The shares are the plan's: how many
     * entries there are is known only once the first starts (Compare CPU and GPU runs two for a
     * model), and must not take back what the downloads reached.
     */
    static int percent(@NonNull TaiBenchRunState state) {
        if (state.phase == TaiBenchRunState.Phase.DONE) return 100;
        int downloads = 0;
        for (TaiBenchRunState.Planned planned : state.planned) if (planned.download) downloads++;
        downloads = Math.max(downloads, state.downloads.size());
        int tests = Math.max(1, state.planned.size());
        double done = 0.0;
        for (TaiBenchRunState.Download download : state.downloads) {
            if (download.status != TaiBenchRunState.StepStatus.RUNNING) done += 1.0;
            else if (download.totalBytes > 0L) done += Math.min(1.0, download.bytesRead / (double) download.totalBytes);
        }
        double tested = 0.0;
        for (TaiBenchRunState.Entry entry : state.entries) {
            if (entry.finished()) {
                tested += 1.0;
                continue;
            }
            List<String> phases = TaiBenchRunState.phasesFor(entry);
            int finishedPhases = 0;
            for (String phase : phases) {
                TaiBenchRunState.Step step = entry.steps.get(phase);
                if (step != null && step.status != TaiBenchRunState.StepStatus.RUNNING
                    && step.status != TaiBenchRunState.StepStatus.PENDING) finishedPhases++;
            }
            tested += finishedPhases / (double) Math.max(1, phases.size());
        }
        done += tests * tested / Math.max(1, state.total());
        return (int) Math.max(0, Math.min(99, Math.floor(done * 100.0 / (downloads + tests))));
    }

    /** The step line, for every mode but Ready (whose line the plan writes). */
    @NonNull
    static String step(@NonNull Context context, @NonNull TaiBenchRunState state, @NonNull Mode mode, long nowMs) {
        TaiBenchRunState.Entry entry = state.current();
        switch (mode) {
            case PAUSED:
                return entry == null ? context.getString(R.string.tai_bench_step_paused_bare)
                    : context.getString(R.string.tai_bench_step_paused, entry.displayName);
            case STOPPING:
                return context.getString(R.string.tai_bench_headline_stopping);
            case COOLING: {
                TaiBenchRunState.Wait wait = Objects.requireNonNull(state.wait);
                return context.getString(R.string.tai_bench_step_cooling,
                    TaiBenchViews.clock(wait.capMs() - wait.elapsedMs(nowMs)));
            }
            case WAITING_HEAT:
                return context.getString(R.string.tai_bench_wait_thermal_title);
            case DONE:
                return context.getResources().getQuantityString(R.plurals.tai_bench_step_done,
                    state.entries.size(), state.entries.size());
            case ENDED_BAD:
                return state.phase == TaiBenchRunState.Phase.FAILED ? context.getString(R.string.tai_bench_headline_failed)
                    : context.getString(R.string.tai_bench_step_stopped_line);
            case IDLE:
                return context.getString(R.string.tai_bench_step_nothing);
            default:
                break;
        }
        for (TaiBenchRunState.Download download : state.downloads) {
            if (download.status == TaiBenchRunState.StepStatus.RUNNING) {
                return context.getString(R.string.tai_bench_step_downloading, download.displayName);
            }
        }
        if (entry == null) return context.getString(R.string.tai_bench_headline_idle);
        String test = entry.feature != null ? TaiBenchViews.featureName(context, entry.feature)
            : entry.currentPhase == null ? null : TaiBenchViews.phaseLabel(context, entry.currentPhase);
        return test == null ? entry.displayName : entry.displayName + " · " + test;
    }

    /** A line's colour: its sign in the accent and its text plain, quiet, a warning or an error. */
    enum Tone { DONE, ACTIVE, QUIET, WARN, ERROR }

    /**
     * One line of the box: a sign, the text, its tone, and the result it opens when tapped. A
     * check on Ready adds a sentence under its text.
     */
    static final class Line {
        @NonNull final String sign;
        @NonNull final String text;
        @NonNull final Tone tone;
        @Nullable final String resultKey;
        @Nullable final String detail;

        Line(@NonNull String sign, @NonNull String text, @NonNull Tone tone, @Nullable String resultKey) {
            this(sign, text, tone, resultKey, null);
        }

        Line(@NonNull String sign, @NonNull String text, @NonNull Tone tone, @Nullable String resultKey,
             @Nullable String detail) {
            this.sign = sign;
            this.text = text;
            this.tone = tone;
            this.resultKey = resultKey;
            this.detail = detail;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Line)) return false;
            Line line = (Line) other;
            return sign.equals(line.sign) && text.equals(line.text) && tone == line.tone
                && Objects.equals(resultKey, line.resultKey) && Objects.equals(detail, line.detail);
        }

        @Override
        public int hashCode() {
            return Objects.hash(sign, text, tone, resultKey, detail);
        }
    }

    static final String SIGN_DOWNLOAD = "↓";
    static final String SIGN_DONE = "✓";
    static final String SIGN_RUNNING = "▸";
    static final String SIGN_WARN = "!";
    static final String SIGN_ERROR = "×";
    static final String SIGN_QUIET = "·";
    static final String SIGN_PAUSED = "‖";

    /**
     * The run as signed lines, oldest first: each download, each finished model with its verdict,
     * each cool-down, the model under way step by step, then a pause or how it ended.
     * {@code heldAt} is the clock time you left, or empty while not paused.
     */
    @NonNull
    static List<Line> lines(@NonNull Context context, @NonNull TaiBenchRunState state, @NonNull Mode mode,
                            @NonNull String heldAt) {
        List<Line> lines = new ArrayList<>();
        for (TaiBenchRunState.Download download : state.downloads) {
            switch (download.status) {
                case DONE:
                    lines.add(new Line(SIGN_DOWNLOAD, context.getString(R.string.tai_bench_line_downloaded, download.displayName,
                        TaiModelCentreRows.formatBytes(Math.max(download.bytesRead, download.totalBytes))), Tone.QUIET, null));
                    break;
                case FAILED:
                    lines.add(new Line(SIGN_ERROR, context.getString(R.string.tai_bench_line_download_failed, download.displayName,
                        download.reason == null ? context.getString(R.string.tai_bench_step_download_failed) : download.reason),
                        Tone.ERROR, null));
                    break;
                default:
                    lines.add(new Line(SIGN_DOWNLOAD, download.totalBytes > 0L
                        ? context.getString(R.string.tai_bench_line_downloading, download.displayName,
                            TaiModelCentreRows.formatBytes(download.bytesRead), TaiModelCentreRows.formatBytes(download.totalBytes))
                        : context.getString(R.string.tai_bench_step_downloading, download.displayName), Tone.ACTIVE, null));
                    break;
            }
        }
        for (TaiBenchRunState.Entry entry : state.entries) {
            if (entry.finished()) {
                lines.add(finishedLine(context, entry));
                if (entry.cooledMs >= 0L) {
                    lines.add(new Line(SIGN_QUIET, context.getString(R.string.tai_bench_line_cooled,
                        TaiBenchViews.waitSeconds(context, entry.cooledMs)), Tone.QUIET, null));
                }
                continue;
            }
            lines.add(new Line(SIGN_RUNNING, title(context, entry), Tone.ACTIVE, null));
            for (TaiBenchRunState.Step step : entry.steps.values()) lines.add(stepLine(context, entry, step));
            if (entry.cacheRebuilt) {
                lines.add(new Line(SIGN_QUIET, context.getString(R.string.tai_bench_step_cache_rebuilt), Tone.QUIET, null));
            }
        }
        switch (mode) {
            case PAUSED:
                lines.add(new Line(SIGN_PAUSED, context.getString(R.string.tai_bench_line_paused, heldAt), Tone.WARN, null));
                break;
            case WAITING_HEAT: {
                TaiBenchRunState.Wait wait = state.wait;
                lines.add(new Line(SIGN_WARN, context.getString(R.string.tai_bench_line_heat_wait,
                    TaiBenchViews.heatLabel(context, wait == null ? null : wait.thermalStatus)), Tone.WARN, null));
                break;
            }
            case ENDED_BAD: {
                String why = state.phase == TaiBenchRunState.Phase.FAILED ? errorText(context, state)
                    : context.getString(R.string.tai_bench_headline_stopped, stopReasonText(context, state.stopReason));
                lines.add(new Line(SIGN_ERROR, why, Tone.ERROR, null));
                break;
            }
            default:
                break;
        }
        return lines;
    }

    /** "Gemma 3 1B · CPU", led by the feature for a feature check's run. */
    @NonNull
    static String title(@NonNull Context context, @NonNull TaiBenchRunState.Entry entry) {
        String setup = entry.displayName + " · " + TaiBenchViews.processorLabel(entry.accelerator)
            + (entry.speculative ? " · " + context.getString(R.string.tai_bench_mark_draft) : "");
        return entry.feature == null ? setup : TaiBenchViews.featureName(context, entry.feature) + " · " + setup;
    }

    @NonNull
    private static Line finishedLine(@NonNull Context context, @NonNull TaiBenchRunState.Entry entry) {
        String title = title(context, entry);
        switch (entry.status) {
            case SKIPPED:
                return new Line(SIGN_WARN, title + " · " + context.getString(R.string.tai_bench_step_skipped,
                    entry.reason == null ? "" : entry.reason), Tone.WARN, null);
            case STOPPED:
                return new Line(SIGN_ERROR, title + " · " + (entry.reason == null
                    ? context.getString(R.string.tai_bench_step_stopped) : entry.reason), Tone.ERROR, entry.key);
            default:
                break;
        }
        String detail;
        Tone tone = Tone.DONE;
        if (entry.feature != null) {
            String figure = TaiBenchViews.featureFigure(context, entry.feature, entry.featureSpeed);
            if (!entry.featurePassed) {
                detail = context.getString(R.string.tai_check_wrong_answers);
                tone = Tone.WARN;
            } else {
                detail = (entry.verdict == null ? "" : TaiBenchViews.verdictLabel(context, entry.verdict) + " · ") + figure;
            }
        } else if (entry.voice) {
            detail = TaiBenchViews.voiceSummaryLine(context, entry.realtime, entry.wer, entry.loadMs)
                + (entry.gpuFellBack() ? " · " + context.getString(R.string.tai_bench_voice_fell_back) : "");
        } else {
            detail = (entry.verdict == null ? "" : TaiBenchViews.verdictLabel(context, entry.verdict) + " · ")
                + TaiBenchViews.tps(context, entry.decodeTps)
                + (entry.rank > 0 ? " · " + context.getString(R.string.tai_bench_rank, entry.rank) : "");
        }
        return new Line(tone == Tone.WARN ? SIGN_WARN : SIGN_DONE, detail.isEmpty() ? title : title + " · " + detail, tone, entry.key);
    }

    @NonNull
    private static Line stepLine(@NonNull Context context, @NonNull TaiBenchRunState.Entry entry,
                                 @NonNull TaiBenchRunState.Step step) {
        String name = TaiBenchViews.phaseLabel(context, step.phase);
        switch (step.status) {
            case DONE: {
                String figure = stepFigure(context, step);
                if (step.hitTokenLimit()) figure = (figure.isEmpty() ? "" : figure + " · ")
                    + context.getString(R.string.tai_bench_token_limit, step.tokenLimit);
                return new Line(SIGN_DONE, figure.isEmpty() ? name : name + " · " + figure, Tone.DONE, null);
            }
            case FAILED:
                return new Line(SIGN_ERROR, name + (entry.reason == null ? "" : " · " + entry.reason), Tone.ERROR, null);
            default: {
                String run = step.runs > 1 ? " · " + context.getString(R.string.tai_bench_live_run, Math.max(1, step.run), step.runs) : "";
                return new Line(SIGN_RUNNING, name + run, Tone.ACTIVE, null);
            }
        }
    }

    /** A finished step's one figure: the load's time, the chat's speed, the long page's read. */
    @NonNull
    private static String stepFigure(@NonNull Context context, @NonNull TaiBenchRunState.Step step) {
        JSONObject metrics = step.metrics;
        if (metrics == null) return "";
        switch (step.phase) {
            case TaiBenchSuite.PHASE_LOAD: {
                long ms = metrics.optLong("ms", -1L);
                return ms < 0L ? "" : context.getString(R.string.tai_bench_line_loaded, TaiBenchViews.waitSeconds(context, ms));
            }
            case TaiBenchSuite.PHASE_CHAT: {
                double tps = TaiBenchStore.median(metrics, "decodeTps", 0.0);
                return tps <= 0.0 ? "" : TaiBenchViews.tps(context, tps);
            }
            case TaiBenchSuite.PHASE_LONG_INPUT: {
                double read = TaiBenchStore.median(metrics, "readMs", 0.0);
                return read <= 0.0 ? "" : context.getString(R.string.tai_bench_line_read, TaiBenchViews.waitSeconds(context, read));
            }
            default:
                return "";
        }
    }

    /** A {@code conditions_not_met} refusal names the reason and the reading; anything else is its message. */
    @NonNull
    static String errorText(@NonNull Context context, @NonNull TaiBenchRunState state) {
        if ("conditions_not_met".equals(state.errorCode) && state.errorDetail != null) {
            String reason = state.errorDetail.optString("reason", "");
            if ("battery_low".equals(reason)) {
                return context.getString(R.string.tai_bench_error_battery, state.errorDetail.optInt("batteryPercent", -1));
            }
            if ("too_hot".equals(reason)) return context.getString(R.string.tai_bench_error_hot);
        }
        return state.errorMessage == null ? context.getString(R.string.tai_bench_headline_failed) : state.errorMessage;
    }

    @NonNull
    static String stopReasonText(@NonNull Context context, @Nullable String reason) {
        if (reason == null) return "";
        switch (reason) {
            case "cancelled": return context.getString(R.string.tai_bench_stopped_by_you);
            case "battery_low": return context.getString(R.string.tai_bench_stopped_battery);
            case "thermal":
            case "thermal_timeout": return context.getString(R.string.tai_bench_stopped_thermal);
            case "unloaded": return context.getString(R.string.tai_bench_stopped_unloaded);
            case "left": return context.getString(R.string.tai_bench_stopped_left);
            case "memory_pressure": return context.getString(R.string.tai_bench_stopped_memory);
            case "timeout": return context.getString(R.string.tai_bench_stopped_timeout);
            default: return reason;
        }
    }
}
