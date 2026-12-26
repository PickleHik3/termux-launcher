package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.ai.TaiBenchGuardRules;
import com.termux.ai.TaiBenchSuite;
import com.termux.ai.TaiModelSpec;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * What the run screen shows for a run's state: which state it is in (Ready wins over a run that
 * ended, Paused over a run that goes on), the count and percent chips, and the box's signed lines,
 * from the downloads to the cool-down and the pause. Also the checks on Ready.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TaiBenchRunScreenTest {
    private static final String QWEN = "qwen3-vl-2b";
    private static final String GEMMA = "gemma-4-e2b";

    private Context context;
    private TaiBenchRunState state;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        state = new TaiBenchRunState();
        state.begin(TaiBenchSuite.Preset.STANDARD.id, Arrays.asList(
            new TaiBenchRunState.Planned(QWEN, "Qwen3-VL 2B", false),
            new TaiBenchRunState.Planned(GEMMA, "Gemma 4 E2B", false)), 0.0, 1_000L);
    }

    private static JSONObject event(String name, long at) throws JSONException {
        return new JSONObject().put("event", name).put("at", at);
    }

    private void entryStart(int index, String modelId, long at) throws JSONException {
        state.apply(event("entry_start", at).put("index", index).put("total", 2)
            .put("entry", new TaiBenchSuite.EntryPlan(modelId, TaiModelSpec.BACKEND_MNN_LLM, "cpu", false).toJson()));
    }

    private static JSONObject series(double median) throws JSONException {
        return new JSONObject().put("med", median).put("min", median).put("max", median).put("runs", 2);
    }

    private void finish(int index, String modelId, long at) throws JSONException {
        JSONObject phases = new JSONObject()
            .put("chat", new JSONObject().put("decodeTps", series(21.0)).put("ttftMs", series(600.0)))
            .put("longInput", new JSONObject().put("readMs", series(4_000.0)));
        JSONObject record = new JSONObject().put("id", "r-" + modelId).put("modelId", modelId)
            .put("backend", TaiModelSpec.BACKEND_MNN_LLM).put("accelerator", "cpu").put("speculative", false)
            .put("status", "complete").put("phases", phases).put("verdict", "smooth");
        state.apply(event("entry_done", at).put("index", index).put("total", 2).put("record", record));
    }

    @Test
    public void aPlanOnReadyWinsOverARunThatAlreadyEnded() throws JSONException {
        entryStart(0, QWEN, 2_000L);
        finish(0, QWEN, 3_000L);
        state.apply(event("done", 4_000L));
        assertEquals(TaiBenchRunScreen.Mode.DONE, TaiBenchRunScreen.mode(state, false, false, false));
        assertEquals(TaiBenchRunScreen.Mode.READY, TaiBenchRunScreen.mode(state, false, true, false));
        // A run going on keeps its screen, plan or not.
        assertEquals(TaiBenchRunScreen.Mode.RUNNING, TaiBenchRunScreen.mode(new TaiBenchRunState(), true, true, false));
    }

    @Test
    public void leavingShowsPausedUntilContinueEvenBeforeTheRunTakesThePause() throws JSONException {
        entryStart(0, QWEN, 2_000L);
        state.apply(event("phase_start", 2_100L).put("phase", "chat").put("runs", 2));
        assertEquals(TaiBenchRunScreen.Mode.PAUSED, TaiBenchRunScreen.mode(state, true, false, true));
        assertEquals(TaiBenchRunScreen.Mode.RUNNING, TaiBenchRunScreen.mode(state, true, false, false));
        List<TaiBenchRunScreen.Line> lines = TaiBenchRunScreen.lines(context, state, TaiBenchRunScreen.Mode.PAUSED, "21:44");
        TaiBenchRunScreen.Line last = lines.get(lines.size() - 1);
        assertEquals(TaiBenchRunScreen.SIGN_PAUSED, last.sign);
        assertEquals(TaiBenchRunScreen.Tone.WARN, last.tone);
        assertTrue(last.text.contains("21:44"));
    }

    @Test
    public void theCoolDownBetweenModelsCanBeSkippedAndAWarmPhoneCannot() throws JSONException {
        entryStart(0, QWEN, 2_000L);
        finish(0, QWEN, 3_000L);
        state.apply(event("paused", 3_100L).put("reason", "cooldown"));
        assertEquals(TaiBenchRunScreen.Mode.COOLING, TaiBenchRunScreen.mode(state, true, false, false));
        state.apply(event("paused", 3_200L).put("reason", "thermal"));
        assertEquals(TaiBenchRunScreen.Mode.WAITING_HEAT, TaiBenchRunScreen.mode(state, true, false, false));
    }

    @Test
    public void aFinishedModelOpensItsResultAndItsCoolDownIsALineOfItsOwn() throws JSONException {
        entryStart(0, QWEN, 2_000L);
        finish(0, QWEN, 3_000L);
        state.apply(event("paused", 3_000L).put("reason", "cooldown"));
        entryStart(1, GEMMA, 51_000L);
        assertEquals(48_000L, state.entries.get(0).cooledMs);
        List<TaiBenchRunScreen.Line> lines = TaiBenchRunScreen.lines(context, state, TaiBenchRunScreen.Mode.RUNNING, "");
        assertEquals(TaiBenchRunScreen.SIGN_DONE, lines.get(0).sign);
        assertEquals(state.entries.get(0).key, lines.get(0).resultKey);
        assertEquals(TaiBenchRunScreen.SIGN_QUIET, lines.get(1).sign);
        assertTrue(lines.get(1).text.contains("48"));
        // The model under way: its name, then a line per step as they come.
        assertEquals(TaiBenchRunScreen.SIGN_RUNNING, lines.get(2).sign);
        assertNull(lines.get(2).resultKey);
    }

    @Test
    public void theCountNamesTheModelUnderWayAndThePercentCountsItsPhases() throws JSONException {
        assertEquals("0 / 2", TaiBenchRunScreen.count(context, state));
        assertEquals(0, TaiBenchRunScreen.percent(state));
        entryStart(0, QWEN, 2_000L);
        assertEquals("1 / 2", TaiBenchRunScreen.count(context, state));
        state.apply(event("phase_start", 2_100L).put("phase", "load").put("runs", 1));
        state.apply(event("phase_done", 2_200L).put("phase", "load").put("status", "ok").put("metrics", new JSONObject().put("ms", 2400L)));
        // One of the entry's four phases done, of two entries: an eighth.
        assertEquals(12, TaiBenchRunScreen.percent(state));
        finish(0, QWEN, 3_000L);
        assertEquals(50, TaiBenchRunScreen.percent(state));
        assertEquals("1 / 2", TaiBenchRunScreen.count(context, state));
        state.apply(event("done", 4_000L));
        assertEquals(100, TaiBenchRunScreen.percent(state));
    }

    @Test
    public void thePercentNeverGoesBackWhenTheFirstTestSaysHowManyThereAre() throws JSONException {
        // Two models to download, then Compare CPU and GPU: four entries for the two.
        state.begin(TaiBenchSuite.Preset.STANDARD.id, Arrays.asList(
            new TaiBenchRunState.Planned(QWEN, "Qwen3-VL 2B", true),
            new TaiBenchRunState.Planned(GEMMA, "Gemma 4 E2B", true)), 0.0, 1_000L);
        for (String model : new String[] {QWEN, GEMMA}) {
            state.apply(event("download_start", 1_100L).put("modelId", model).put("totalBytes", 100L));
            state.apply(event("download_done", 1_200L).put("modelId", model).put("ok", true));
        }
        assertEquals(50, TaiBenchRunScreen.percent(state));
        state.apply(event("entry_start", 2_000L).put("index", 0).put("total", 4)
            .put("entry", new TaiBenchSuite.EntryPlan(QWEN, TaiModelSpec.BACKEND_MNN_LLM, "cpu", false).toJson()));
        assertEquals(50, TaiBenchRunScreen.percent(state));
    }

    @Test
    public void aStoppedRunEndsOnARedLineThatSaysWhy() throws JSONException {
        entryStart(0, QWEN, 2_000L);
        state.apply(event("done", 3_000L).put("stopped", "battery_low"));
        assertEquals(TaiBenchRunScreen.Mode.ENDED_BAD, TaiBenchRunScreen.mode(state, false, false, false));
        List<TaiBenchRunScreen.Line> lines = TaiBenchRunScreen.lines(context, state, TaiBenchRunScreen.Mode.ENDED_BAD, "");
        TaiBenchRunScreen.Line last = lines.get(lines.size() - 1);
        assertEquals(TaiBenchRunScreen.SIGN_ERROR, last.sign);
        assertTrue(last.text.contains(context.getString(com.termux.R.string.tai_bench_stopped_battery)));
    }

    @Test
    public void lowBatteryBlocksStartAndSaysWhatToDo() {
        TaiBenchGuardRules.Snapshot low = new TaiBenchGuardRules.Snapshot(10, false, 0, 0.2f);
        TaiBenchChecks.Result result = TaiBenchChecks.lines(context, low, Collections.emptyList(), 0L, 0);
        assertTrue(result.blocked);
        assertEquals(TaiBenchRunScreen.SIGN_ERROR, result.lines.get(0).sign);
        assertEquals(context.getString(com.termux.R.string.tai_bench_check_battery_fix, TaiBenchGuardRules.START_BATTERY_MIN_PERCENT),
            result.lines.get(0).detail);
    }

    @Test
    public void downloadsThatDoNotFitBlockStartAndOnesThatDoAreALine() {
        TaiBenchGuardRules.Snapshot fine = new TaiBenchGuardRules.Snapshot(80, false, 0, 0.2f);
        List<TaiBenchSession.Model> models = Collections.singletonList(new TaiBenchSession.Model(GEMMA, "Gemma", false, 610_000_000L));
        TaiBenchChecks.Result fits = TaiBenchChecks.lines(context, fine, models, 0L, 0);
        assertFalse(fits.blocked);
        assertEquals(TaiBenchRunScreen.SIGN_DOWNLOAD, fits.lines.get(fits.lines.size() - 1).sign);
        TaiBenchChecks.Result short_ = TaiBenchChecks.lines(context, fine, models, 100_000_000L, 0);
        assertTrue(short_.blocked);
        assertEquals(TaiBenchRunScreen.SIGN_ERROR, short_.lines.get(short_.lines.size() - 1).sign);
    }
}
