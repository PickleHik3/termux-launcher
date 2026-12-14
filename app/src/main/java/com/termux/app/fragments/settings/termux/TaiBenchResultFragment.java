package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.ai.TaiBenchStats;
import com.termux.ai.TaiBenchStore;
import com.termux.ai.TaiManager;
import com.termux.ai.TaiBenchHost;
import com.termux.ai.TaiSettings;
import com.termux.ai.TaiSpeechModels;
import com.termux.ai.TaiVoiceBench;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.notice.AppNotice;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Result (spec Screens, Result) for one leaderboard entry (a model on one processor, its key as
 * {@link SettingsActivity#EXTRA_INITIAL_PLACE}), in the install screen's look: the model as the
 * title, the verdict and processor on the step line with the rank chip, the bar flat in the
 * verdict's colour; a card in that colour with its sentence and each figure with its range; the
 * history of that entry's kept runs split where the app or runtime version changed; the box with
 * how it ran, the conditions, the versions and the Chat reply folded; Copy result and Run again
 * (Choose with only this model selected). "Delete this model's results" ({@link
 * TaiBenchHost#clearBenchmarks} for the model, every processor) sits quiet at the foot. A voice
 * result reads speed, word errors and load, each clip's transcript in the box, with Run again and
 * Use this.
 */
@Keep
public class TaiBenchResultFragment extends Fragment {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "tai-bench-result");
        thread.setDaemon(true);
        return thread;
    });
    @NonNull private String key = "";
    private LinearLayout column;
    @Nullable private TaiBenchFrame frame;
    /** The model's name: the screen's title once the record is read. */
    @Nullable private String title;

    @NonNull
    public static Bundle arguments(@NonNull String key) {
        Bundle arguments = new Bundle();
        arguments.putString(SettingsActivity.EXTRA_INITIAL_PLACE, key);
        return arguments;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle arguments = getArguments();
        String place = arguments == null ? null : arguments.getString(SettingsActivity.EXTRA_INITIAL_PLACE);
        key = place == null ? "" : place;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        Context context = requireContext();
        frame = new TaiBenchFrame(context, null);
        ScrollView scroll = new ScrollView(context);
        scroll.setId(R.id.tai_bench_scroll);
        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(0, 0, 0, TaiBenchViews.dp(context, 8));
        scroll.addView(column, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        column.addView(TaiBenchViews.body(context, getString(R.string.tai_bench_loading)), padded(context));
        frame.content.addView(scroll, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        frame.setButtons(null, false, null);
        return frame.root;
    }

    @Override
    public void onStart() {
        super.onStart();
        load();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() != null) {
            if (title != null) getActivity().setTitle(title);
            else getActivity().setTitle(R.string.tai_bench_result_title);
        }
    }

    @Override
    public void onStop() {
        // Opened from a run going on: leaving the app from here pauses it, as from the Run screen.
        // Back to the Run screen is not leaving.
        android.app.Activity activity = getActivity();
        if (activity != null && !activity.isChangingConfigurations() && !isRemoving()) TaiBenchRunFragment.leave(activity);
        super.onStop();
    }

    @Override
    public void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private void load() {
        Context context = getContext();
        if (context == null || executor.isShutdown()) return;
        Context app = context.getApplicationContext();
        executor.execute(() -> {
            JSONObject benchmarks = null;
            try {
                benchmarks = TaiManager.getInstance(app).benchHost().benchmarks();
            } catch (JSONException | RuntimeException ignored) {
            }
            JSONObject loaded = benchmarks;
            handler.post(() -> {
                if (!isAdded()) return;
                render(loaded);
            });
        });
    }

    private void render(@Nullable JSONObject benchmarks) {
        Context context = getContext();
        if (context == null || column == null) return;
        column.removeAllViews();
        TaiBenchLeaderboard.Board board = TaiBenchLeaderboard.read(benchmarks, TaiBenchHomeFragment.versions());
        TaiBenchLeaderboard.Row row = TaiBenchLeaderboard.find(board, key);
        JSONObject record = TaiBenchLeaderboard.latestMeasured(benchmarks, key);
        if (record == null) record = TaiBenchLeaderboard.latestRecord(benchmarks, key);
        if (record == null) {
            column.addView(TaiBenchViews.body(context, getString(R.string.tai_bench_result_missing)), padded(context));
            return;
        }
        if (TaiVoiceBench.isVoice(record)) {
            renderVoice(context, benchmarks, record);
            return;
        }
        String modelId = record.optString("modelId", "");
        String displayName = record.optString("displayName", modelId);
        String backend = record.optString("backend", "");
        String accelerator = record.optString("accelerator", "");
        boolean speculative = record.optBoolean("speculative", false);
        JSONObject phases = record.optJSONObject("phases");
        JSONObject chat = phases == null ? null : phases.optJSONObject("chat");
        JSONObject longInput = phases == null ? null : phases.optJSONObject("longInput");
        JSONObject load = phases == null ? null : phases.optJSONObject("load");
        JSONObject check = record.optJSONObject("check");
        JSONObject conditions = record.optJSONObject("conditions");
        double decodeTps = TaiBenchStore.median(chat, "decodeTps", Double.NaN);
        double ttftMs = TaiBenchStore.median(chat, "ttftMs", Double.NaN);
        double readMs = TaiBenchStore.median(longInput, "readMs", Double.NaN);
        String verdict = row != null ? row.verdict : record.isNull("verdict") ? null : record.optString("verdict", null);
        boolean installed = record.optBoolean("installed", true);

        // The head: the model as the title, the verdict and processor on the step line, its rank.
        TaiBenchViews.Tint tint = TaiBenchViews.verdictTint(context, verdict);
        StringBuilder step = new StringBuilder();
        String verdictLabel = TaiBenchViews.verdictLabel(context, verdict);
        if (!verdictLabel.isEmpty()) step.append(verdictLabel).append(" · ");
        step.append(TaiBenchViews.processorLabel(accelerator)).append(" · ").append(TaiBenchViews.backendLabel(context, backend));
        if (speculative) step.append(" · ").append(getString(R.string.tai_bench_mark_draft));
        showHead(context, displayName, step.toString(), tint, row != null && row.rank > 0
            ? getString(R.string.tai_bench_rank_of, row.rank, board.ranked.size()) : null);

        // The verdict card: one sentence, then each figure with its range over the runs.
        long mem = TaiBenchStore.memoryBytes(phases);
        JSONObject ttftSeries = chat == null ? null : chat.optJSONObject("ttftMs");
        JSONObject decodeSeries = chat == null ? null : chat.optJSONObject("decodeTps");
        JSONObject readSeries = longInput == null ? null : longInput.optJSONObject("readMs");
        List<String[]> cells = new ArrayList<>();
        cells.add(new String[] {getString(R.string.tai_bench_result_starts), TaiBenchViews.waitSeconds(context, ttftMs),
            range(ttftSeries, 1000.0)});
        cells.add(new String[] {getString(R.string.tai_bench_result_writes), TaiBenchViews.tps(context, decodeTps)
            + limitNote(TaiBenchRunState.tokenLimitHit(chat)), range(decodeSeries, 1.0)});
        cells.add(new String[] {getString(R.string.tai_bench_result_reads), TaiBenchViews.waitSeconds(context, readMs),
            range(readSeries, 1000.0)});
        cells.add(new String[] {getString(R.string.tai_bench_result_memory), TaiBenchViews.bytes(context, mem)});
        cells.add(new String[] {getString(R.string.tai_bench_phase_load), load == null ? TaiBenchViews.millis(context, Double.NaN)
            : TaiBenchViews.millis(context, load.optLong("ms", 0L))});
        int passed = check == null ? 0 : check.optInt("passed", 0);
        int total = check == null ? 0 : check.optInt("total", 0);
        // The sanity check is silent unless a question failed; then the verdict is Broken and this says how many passed.
        if (total > 0 && passed < total) {
            cells.add(new String[] {getString(R.string.tai_bench_test_sanity), getString(R.string.tai_bench_result_check, passed, total)
                + limitNote(TaiBenchRunState.checkTokenLimitHit(check))});
        }
        column.addView(verdictCard(context, sentence(verdict), cells, tint));

        // The history.
        List<TaiBenchLeaderboard.Point> history = TaiBenchLeaderboard.history(benchmarks, key);
        addHistory(context, history, false);

        // The box: how it ran, the conditions and versions, and the Chat reply, folded.
        TaiBenchViews.Card box = TaiBenchViews.boxCard(context);
        StringBuilder when = new StringBuilder(TaiBenchViews.ago(record.optLong("timestamp", 0L)));
        when.append(" · ").append(TaiBenchViews.presetLabel(context, com.termux.ai.TaiBenchSuite.Preset.fromId(record.optString("preset", null))));
        appendMarks(when, row, installed, record);
        addDetail(box.core, getString(R.string.tai_bench_result_when), when.toString());
        String pageDetail = promptTokens(longInput) + (longInput != null && longInput.optBoolean("truncated", false)
            ? " · " + getString(R.string.tai_bench_result_truncated) : "");
        if (!pageDetail.isEmpty()) addDetail(box.core, getString(R.string.tai_bench_result_reads), pageDetail.substring(3));
        if (longInput != null && longInput.optLong("peakPssBytes", -1L) > 0L) {
            addDetail(box.core, getString(R.string.tai_bench_result_memory), getString(R.string.tai_bench_result_memory_pss));
        }
        addConditions(context, box.core, conditions);
        addDetail(box.core, getString(R.string.tai_bench_result_versions), getString(R.string.tai_bench_result_versions_value,
            record.optString("appVersion", ""), TaiBenchViews.backendLabel(context, backend), record.optString("runtimeVersion", "")));
        String reply = chat == null ? "" : chat.optString("reply", "").trim();
        if (!reply.isEmpty()) addFolded(context, box.core, getString(R.string.tai_bench_result_reply_header) + " · "
            + com.termux.ai.TaiBenchSuite.CHAT_PROMPT, reply);
        column.addView(TaiBenchViews.sectionHeader(context, getString(R.string.tai_bench_result_how_header), ""));
        column.addView(box.outer);
        addDelete(context, modelId, displayName);

        // The buttons: Copy result and Run again.
        String copied = copyText(context, displayName, step.toString(), cells, when.toString(), record, backend);
        TaiBenchFrame shown = frame;
        if (shown != null) {
            shown.setButtons(getString(R.string.tai_bench_copy_result), false, getString(R.string.tai_bench_run_again));
            shown.left.setOnClickListener(v -> copy(copied));
            shown.right.setEnabled(!TaiBenchSession.get().isActive());
            shown.right.setOnClickListener(v -> {
                TaiMotion.tick(v);
                TaiBenchHomeFragment.open(getActivity(), modelId);
            });
        }
    }

    // ---- the parts both results share ----

    /** The model as the screen's title; the step line and bar in the verdict's colour; the rank chip. */
    private void showHead(@NonNull Context context, @NonNull String name, @NonNull String step, @NonNull TaiBenchViews.Tint tint,
                          @Nullable String rank) {
        title = name;
        if (getActivity() != null) getActivity().setTitle(name);
        TaiBenchFrame shown = frame;
        if (shown == null) return;
        shown.setStep(step, tint.accent);
        TaiBenchFrame.setChip(shown.count, rank, false);
        shown.setBar(100, tint.accent, false);
    }

    /** The card in the verdict's colour: its sentence, then label-over-value figures. */
    @NonNull
    private View verdictCard(@NonNull Context context, @NonNull String sentence, @NonNull List<String[]> cells,
                             @NonNull TaiBenchViews.Tint tint) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(TaiBenchViews.rounded(context, tint.container, 16));
        int pad = TaiBenchViews.dp(context, 14);
        card.setPadding(pad, TaiBenchViews.dp(context, 12), pad, pad);
        TextView words = TaiBenchViews.title(context, sentence);
        words.setTextColor(tint.onContainer);
        card.addView(words);
        card.addView(TaiBenchViews.figureGrid(context, cells, tint.onContainer), TaiBenchViews.block(context, 8));
        android.widget.FrameLayout outer = new android.widget.FrameLayout(context);
        outer.setPadding(TaiBenchViews.dp(context, 16), TaiBenchViews.dp(context, 3), TaiBenchViews.dp(context, 16), TaiBenchViews.dp(context, 3));
        outer.addView(card);
        return outer;
    }

    @NonNull
    private String sentence(@Nullable String verdict) {
        if (verdict == null) return getString(R.string.tai_bench_sentence_usable);
        switch (verdict) {
            case TaiBenchStats.VERDICT_SMOOTH: return getString(R.string.tai_bench_sentence_smooth);
            case TaiBenchStats.VERDICT_SLOW: return getString(R.string.tai_bench_sentence_slow);
            case TaiBenchStats.VERDICT_BROKEN: return getString(R.string.tai_bench_sentence_broken);
            case TaiBenchStats.VERDICT_CRASHED: return getString(R.string.tai_bench_sentence_crashed);
            default: return getString(R.string.tai_bench_sentence_usable);
        }
    }

    private void appendMarks(@NonNull StringBuilder when, @Nullable TaiBenchLeaderboard.Row row, boolean installed,
                             @NonNull JSONObject record) {
        if (row != null) {
            if (row.charging) when.append(" · ").append(getString(R.string.tai_bench_mark_charging));
            if (row.warmStart) when.append(" · ").append(getString(R.string.tai_bench_mark_warm_start));
            if (row.lowBattery) when.append(" · ").append(getString(R.string.tai_bench_mark_low_battery));
            if (row.olderVersion) when.append(" · ").append(getString(R.string.tai_bench_mark_older_version));
        }
        if (!installed) when.append(" · ").append(getString(R.string.tai_bench_mark_not_installed));
        if (!TaiBenchStore.STATUS_COMPLETE.equals(record.optString("status", ""))) {
            when.append(" · ").append(getString(R.string.tai_bench_result_status, record.optString("status", "")));
        }
    }

    private void addConditions(@NonNull Context context, @NonNull LinearLayout core, @Nullable JSONObject conditions) {
        if (conditions == null) return;
        String battery = conditions.isNull("batteryStart") ? getString(R.string.tai_bench_none)
            : getString(R.string.tai_bench_result_battery_span, conditions.optInt("batteryStart", 0), conditions.optInt("batteryEnd", conditions.optInt("batteryStart", 0)));
        addDetail(core, getString(R.string.tai_bench_device_battery), battery);
        String heat = conditions.isNull("thermalStart") ? getString(R.string.tai_bench_none)
            : TaiBenchViews.heatLabel(context, conditions.optString("thermalStart", null)) + " → "
            + TaiBenchViews.heatLabel(context, conditions.isNull("thermalEnd") ? null : conditions.optString("thermalEnd", null));
        addDetail(core, getString(R.string.tai_bench_device_heat), heat);
    }

    /** A line that opens the text under it: the Chat reply, a clip's transcript. */
    private void addFolded(@NonNull Context context, @NonNull LinearLayout core, @NonNull String head, @NonNull String body) {
        LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = TaiBenchViews.body(context, head);
        line.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView toggle = TaiBenchViews.ghostButton(context, getString(R.string.tai_bench_live_show));
        line.addView(toggle);
        core.addView(line, TaiBenchViews.block(context, 10));
        TextView text = TaiBenchViews.mono(context, body);
        text.setTextIsSelectable(true);
        text.setVisibility(View.GONE);
        toggle.setOnClickListener(v -> {
            boolean show = text.getVisibility() != View.VISIBLE;
            text.setVisibility(show ? View.VISIBLE : View.GONE);
            toggle.setText(show ? R.string.tai_bench_live_hide : R.string.tai_bench_live_show);
        });
        core.addView(text, TaiBenchViews.block(context, 6));
    }

    /** The speed history, split at app or runtime version changes; {@code voice} reads it in times real time. */
    private void addHistory(@NonNull Context context, @NonNull List<TaiBenchLeaderboard.Point> history, boolean voice) {
        column.addView(TaiBenchViews.sectionHeader(context, getString(R.string.tai_bench_result_history_header),
            getResources().getQuantityString(R.plurals.tai_bench_result_runs, history.size(), history.size())));
        TaiBenchViews.Card chart = TaiBenchViews.boxCard(context);
        if (history.size() < 2) {
            chart.core.addView(TaiBenchViews.body(context, getString(R.string.tai_bench_result_history_empty)));
        } else {
            TaiBenchHistoryView view = new TaiBenchHistoryView(context);
            view.setHistory(history);
            chart.core.addView(view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, TaiBenchViews.dp(context, 96)));
            TaiBenchLeaderboard.Point first = history.get(0);
            TaiBenchLeaderboard.Point last = history.get(history.size() - 1);
            String span = getString(R.string.tai_bench_result_history_span,
                voice ? TaiBenchViews.realtime(context, first.decodeTps) : TaiBenchViews.tps(context, first.decodeTps),
                voice ? TaiBenchViews.realtime(context, last.decodeTps) : TaiBenchViews.tps(context, last.decodeTps));
            if (!TaiBenchLeaderboard.dividers(history).isEmpty()) span += " · " + getString(R.string.tai_bench_result_history_dividers);
            chart.core.addView(TaiBenchViews.mono(context, span), TaiBenchViews.block(context, 6));
        }
        column.addView(chart.outer);
    }

    /** Delete this model's results: quiet, at the foot of the page. */
    private void addDelete(@NonNull Context context, @NonNull String modelId, @NonNull String displayName) {
        com.google.android.material.button.MaterialButton delete = new com.google.android.material.button.MaterialButton(context,
            null, androidx.appcompat.R.attr.borderlessButtonStyle);
        delete.setText(R.string.tai_bench_delete_results);
        delete.setTextColor(com.termux.app.material.M3.error(context));
        delete.setOnClickListener(v -> confirmDelete(modelId, displayName));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.END;
        lp.setMargins(0, TaiBenchViews.dp(context, 8), TaiBenchViews.dp(context, 8), 0);
        column.addView(delete, lp);
    }

    /** The result as plain text, for Copy result. */
    @NonNull
    private String copyText(@NonNull Context context, @NonNull String name, @NonNull String step, @NonNull List<String[]> cells,
                            @NonNull String when, @NonNull JSONObject record, @NonNull String backend) {
        StringBuilder text = new StringBuilder(name).append('\n').append(step).append('\n');
        for (String[] cell : cells) {
            text.append(cell[0]).append(": ").append(cell[1]);
            if (cell.length > 2 && !cell[2].isEmpty()) text.append(" (").append(cell[2]).append(')');
            text.append('\n');
        }
        text.append(getString(R.string.tai_bench_result_when)).append(": ").append(when).append('\n');
        text.append(getString(R.string.tai_bench_result_versions)).append(": ").append(getString(R.string.tai_bench_result_versions_value,
            record.optString("appVersion", ""), TaiBenchViews.backendLabel(context, backend), record.optString("runtimeVersion", "")));
        return text.toString();
    }

    private void copy(@NonNull String text) {
        Context context = getContext();
        if (context == null) return;
        android.content.ClipboardManager clipboard = (android.content.ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText(title == null ? "" : title, text));
        AppNotice.show(context, getString(R.string.tai_bench_copied), false);
    }

    /**
     * A voice result: speed, word errors and load time; where it ran (a GPU that fell back says so);
     * each clip with what it heard against what was said, folded; the history of its speed; and "Use
     * this", which makes this model and processor what voice input uses.
     */
    private void renderVoice(@NonNull Context context, @Nullable JSONObject benchmarks, @NonNull JSONObject record) {
        TaiBenchLeaderboard.Board board = TaiBenchLeaderboard.read(benchmarks, TaiBenchHomeFragment.versions(), true);
        TaiBenchLeaderboard.Row row = TaiBenchLeaderboard.find(board, key);
        String modelId = record.optString("modelId", "");
        String displayName = record.optString("displayName", modelId);
        String accelerator = record.optString("accelerator", "");
        String ranOn = record.isNull("ranOn") ? accelerator : record.optString("ranOn", accelerator);
        boolean fellBack = TaiVoiceBench.fellBack(record);
        boolean installed = record.optBoolean("installed", true);
        JSONObject phases = record.optJSONObject("phases");
        JSONObject load = phases == null ? null : phases.optJSONObject("load");
        JSONObject voice = TaiVoiceBench.headline(record);
        double realtime = voice == null ? Double.NaN : voice.optDouble("realtime", Double.NaN);
        double wer = voice == null ? Double.NaN : voice.optDouble("wer", Double.NaN);
        long loadMs = load == null ? -1L : load.optLong("ms", -1L);
        JSONObject conditions = record.optJSONObject("conditions");
        boolean wrong = row != null && row.wrongText;

        // The head: the model as the title; Voice and where it ran on the step line; its rank.
        TaiBenchViews.Tint tint = TaiBenchViews.verdictTint(context, wrong || fellBack ? TaiBenchStats.VERDICT_BROKEN : null);
        String step = getString(R.string.tai_bench_voice_label) + " · " + TaiBenchViews.processorLabel(accelerator)
            + " · " + TaiBenchViews.engineLabel(record.optString("engine", ""));
        showHead(context, displayName, step, tint, row != null && row.rank > 0
            ? getString(R.string.tai_bench_rank_of, row.rank, board.ranked.size()) : null);

        // The card: speed, word errors, load, where it ran.
        List<String[]> cells = new ArrayList<>();
        cells.add(new String[] {getString(R.string.tai_bench_voice_result_speed), TaiBenchViews.realtime(context, realtime)});
        cells.add(new String[] {getString(R.string.tai_bench_voice_result_wer), TaiBenchViews.wordErrors(context, wer)
            + (voice == null ? "" : " (" + voice.optInt("errors", 0) + "/" + voice.optInt("words", 0) + ")")});
        cells.add(new String[] {getString(R.string.tai_bench_phase_load), TaiBenchViews.millis(context, loadMs)});
        cells.add(new String[] {getString(R.string.tai_bench_voice_result_ran_on), fellBack
            ? getString(R.string.tai_bench_voice_fell_back) : TaiBenchViews.processorLabel(ranOn)});
        String sentence = wrong ? getString(R.string.tai_bench_voice_wrong_text) : fellBack ? getString(R.string.tai_bench_voice_fell_back)
            : getString(R.string.tai_bench_sentence_voice);
        column.addView(verdictCard(context, sentence, cells, tint));

        // The history.
        addHistory(context, TaiBenchLeaderboard.voiceHistory(benchmarks, key), true);

        // The box: how it ran, the conditions and versions, then each clip and what it heard, folded.
        TaiBenchViews.Card box = TaiBenchViews.boxCard(context);
        StringBuilder when = new StringBuilder(TaiBenchViews.ago(record.optLong("timestamp", 0L)));
        appendMarks(when, row, installed, record);
        if (inUse(context, modelId, ranOn)) when.append(" · ").append(getString(R.string.tai_bench_voice_in_use));
        addDetail(box.core, getString(R.string.tai_bench_result_when), when.toString());
        addConditions(context, box.core, conditions);
        addDetail(box.core, getString(R.string.tai_bench_result_versions), getString(R.string.tai_bench_result_versions_value,
            record.optString("appVersion", ""), "LiteRT", record.optString("runtimeVersion", "")));
        org.json.JSONArray clips = phases == null ? null : phases.optJSONArray("clips");
        if (clips != null) {
            for (int i = 0; i < clips.length(); i++) {
                JSONObject clip = clips.optJSONObject(i);
                if (clip != null) box.core.addView(clipView(context, clip), TaiBenchViews.block(context, 10));
            }
        }
        column.addView(TaiBenchViews.sectionHeader(context, getString(R.string.tai_bench_result_how_header), ""));
        column.addView(box.outer);
        addDelete(context, modelId, displayName);

        // The buttons: Run again, and Use this, which sets the model and the processor it measured.
        TaiBenchFrame shown = frame;
        if (shown != null) {
            shown.setButtons(getString(R.string.tai_bench_run_again), false, getString(R.string.tai_bench_voice_use));
            shown.left.setEnabled(installed && !TaiBenchSession.get().isActive());
            shown.left.setOnClickListener(v -> {
                TaiMotion.tick(v);
                TaiBenchHomeFragment.openVoice(getActivity(), modelId);
            });
            boolean usable = installed && TaiBenchStore.STATUS_COMPLETE.equals(record.optString("status", ""));
            shown.right.setEnabled(usable && !inUse(context, modelId, ranOn));
            if (usable && inUse(context, modelId, ranOn)) shown.right.setText(R.string.tai_bench_voice_in_use);
            shown.right.setOnClickListener(v -> {
                TaiMotion.tick(v);
                useThis(modelId, displayName, ranOn);
                shown.right.setText(R.string.tai_bench_voice_in_use);
                shown.right.setEnabled(false);
            });
        }
    }

    /** One clip: "JFK, 11 s · 4.2× real time · 0% word errors", then what it heard and what was said, folded. */
    @NonNull
    private View clipView(@NonNull Context context, @NonNull JSONObject clip) {
        LinearLayout block = new LinearLayout(context);
        block.setOrientation(LinearLayout.VERTICAL);
        JSONObject wall = clip.optJSONObject("wallMs");
        double speed = wall == null ? Double.NaN : TaiVoiceBench.realtime(clip.optLong("audioMs", 0L), wall.optDouble("med", 0.0));
        String id = clip.optString("id", "");
        LinearLayout head = new LinearLayout(context);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(TaiBenchViews.body(context, TaiBenchViews.clipName(context, id) + " · " + TaiBenchViews.realtime(context, speed)
            + " · " + TaiBenchViews.wordErrors(context, clip.optDouble("wer", Double.NaN))),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView toggle = TaiBenchViews.ghostButton(context, getString(R.string.tai_bench_live_show));
        head.addView(toggle);
        block.addView(head);
        String reference = "";
        for (TaiVoiceBench.Clip known : TaiVoiceBench.CLIPS) if (known.id.equals(id)) reference = known.reference;
        TextView text = TaiBenchViews.mono(context, getString(R.string.tai_bench_voice_result_heard) + "\n" + clip.optString("text", "").trim()
            + (reference.isEmpty() ? "" : "\n\n" + getString(R.string.tai_bench_voice_result_reference) + "\n" + reference));
        text.setTextIsSelectable(true);
        text.setVisibility(View.GONE);
        toggle.setOnClickListener(v -> {
            boolean show = text.getVisibility() != View.VISIBLE;
            text.setVisibility(show ? View.VISIBLE : View.GONE);
            toggle.setText(show ? R.string.tai_bench_live_hide : R.string.tai_bench_live_show);
        });
        block.addView(text, TaiBenchViews.block(context, 6));
        return block;
    }

    /** Whether voice input uses {@code modelId} on {@code accelerator} now. */
    private static boolean inUse(@NonNull Context context, @NonNull String modelId, @NonNull String accelerator) {
        try {
            TaiSettings settings = new TaiSettings(context);
            return modelId.equals(TaiSpeechModels.activeModelId(context)) && accelerator.equals(settings.getSttAccelerator(modelId));
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** "Use this": the speech model and its Runs on choice, in one tap. */
    private void useThis(@NonNull String modelId, @NonNull String displayName, @NonNull String accelerator) {
        Context context = getContext();
        if (context == null) return;
        TaiSettings settings = new TaiSettings(context);
        TaiSpeechModels.activate(settings, modelId);
        settings.setSttAccelerator(modelId, accelerator);
        AppNotice.show(context, getString(R.string.tai_bench_voice_use_done, displayName, TaiBenchViews.processorLabel(accelerator)), false);
    }

    private void addDetail(@NonNull LinearLayout core, @NonNull String label, @NonNull String value) {
        Context context = core.getContext();
        LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setBaselineAligned(true);
        TextView name = TaiBenchViews.mono(context, label.isEmpty() ? label
            : label.substring(0, 1).toUpperCase(java.util.Locale.getDefault()) + label.substring(1));
        line.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView figure = TaiBenchViews.mono(context, value);
        figure.setTextColor(TaiBenchViews.color(context, com.termux.shared.R.attr.termuxColorOnSurface));
        figure.setGravity(Gravity.END);
        line.addView(figure, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));
        core.addView(line, core.getChildCount() == 0 ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            : TaiBenchViews.block(context, 6));
    }

    /**
     * The spread over the runs, "0.7–0.9", in the value's unit ({@code divisor} turns ms into s);
     * empty for one run or when both ends read the same.
     */
    @NonNull
    static String range(@Nullable JSONObject series, double divisor) {
        if (series == null || series.optInt("runs", 0) < 2) return "";
        double min = series.optDouble("min", Double.NaN) / divisor;
        double max = series.optDouble("max", Double.NaN) / divisor;
        if (Double.isNaN(min) || Double.isNaN(max)) return "";
        String low = String.format(java.util.Locale.getDefault(), "%.1f", min);
        String high = String.format(java.util.Locale.getDefault(), "%.1f", max);
        return low.equals(high) ? "" : low + "–" + high;
    }

    @NonNull
    private String promptTokens(@Nullable JSONObject longInput) {
        int tokens = longInput == null ? 0 : longInput.optInt("promptTokens", 0);
        return tokens > 0 ? " · " + getString(R.string.tai_bench_result_prompt_tokens, tokens) : "";
    }

    /** " · stopped at the 128-token limit" for a phase whose reply ended at the bench's cap; empty for {@code 0}. */
    @NonNull
    private String limitNote(int limit) {
        return limit > 0 ? " · " + getString(R.string.tai_bench_token_limit, limit) : "";
    }

    @NonNull
    private static LinearLayout.LayoutParams pillParams(@NonNull Context context) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginStart(TaiBenchViews.dp(context, 4));
        return params;
    }

    @NonNull
    private static LinearLayout.LayoutParams padded(@NonNull Context context) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int pad = TaiBenchViews.dp(context, 22);
        params.setMargins(pad, pad, pad, pad);
        return params;
    }

    private void confirmDelete(@NonNull String modelId, @NonNull String displayName) {
        Context context = getContext();
        if (context == null) return;
        new MaterialAlertDialogBuilder(context)
            .setTitle(getString(R.string.tai_bench_delete_results_title, displayName))
            .setMessage(R.string.tai_bench_delete_results_message)
            .setPositiveButton(R.string.tai_bench_delete_results_confirm, (dialog, which) -> deleteResults(modelId))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void deleteResults(@NonNull String modelId) {
        Context context = getContext();
        if (context == null || executor.isShutdown()) return;
        Context app = context.getApplicationContext();
        executor.execute(() -> {
            JSONObject result = null;
            try {
                result = TaiManager.getInstance(app).benchHost().clearBenchmarks(new JSONObject().put("modelId", modelId).toString());
            } catch (JSONException | RuntimeException ignored) {
            }
            JSONObject finalResult = result;
            handler.post(() -> {
                Context current = getContext();
                if (current == null) return;
                if (finalResult != null && finalResult.optBoolean("ok", false)) {
                    AppNotice.show(current, getString(R.string.tai_bench_delete_results_done, finalResult.optInt("removed", 0)), false);
                    getParentFragmentManager().popBackStack();
                } else {
                    AppNotice.show(current, finalResult == null ? getString(R.string.termux_ai_model_action_failed)
                        : finalResult.optString("message", getString(R.string.termux_ai_model_action_failed)), true);
                }
            });
        });
    }
}
