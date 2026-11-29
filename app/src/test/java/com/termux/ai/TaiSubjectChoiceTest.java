package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.termux.ai.TaiSubjectChoice.Attempt;
import com.termux.ai.TaiSubjectChoice.Outcome;

public class TaiSubjectChoiceTest {
    private static SubjectMaker.Result ok(Attempt attempt) {
        return new SubjectMaker.Result(true, false, "ok", "", attempt.modelId, attempt.accelerator, attempt.accelerator,
            1L, 1L, 2L, 1L, 1L, 1L, true, 1L, 1L);
    }

    private static SubjectMaker.Result failed(Attempt attempt, String code) {
        return SubjectMaker.Result.refused(code, "failed", attempt.modelId, attempt.accelerator);
    }

    /** A runner that answers each attempt from a script of codes ("ok" or a failure code), and records the attempts. */
    private static final class Script implements TaiSubjectChoice.Runner {
        final Map<String, String> codes = new HashMap<>();
        final List<String> ran = new ArrayList<>();

        Script on(Attempt attempt, String code) {
            codes.put(attempt.toString(), code);
            return this;
        }

        @Override
        public SubjectMaker.Result run(Attempt attempt) {
            ran.add(attempt.toString());
            String code = codes.get(attempt.toString());
            return code == null || "ok".equals(code) ? ok(attempt) : failed(attempt, code);
        }
    }

    private static final String ORMBG = "ormbg/gpu";
    private static final String U2NET = "u2net-subject/cpu";

    @Test
    public void ormbgOnTheGpuIsTriedFirstUnlessKnownNotToWork() {
        assertSame(TaiSubjectChoice.ORMBG_ON_GPU, TaiSubjectChoice.first(Outcome.UNKNOWN));
        assertSame(TaiSubjectChoice.ORMBG_ON_GPU, TaiSubjectChoice.first(Outcome.ORMBG));
        assertSame(TaiSubjectChoice.U2NET_ON_CPU, TaiSubjectChoice.first(Outcome.U2NET));
        assertNull(TaiSubjectChoice.first(Outcome.NONE));
    }

    @Test
    public void onlyAGpuRefusalOrMemoryOnOrmbgFallsBackToU2NetOnTheCpu() {
        assertSame(TaiSubjectChoice.U2NET_ON_CPU, TaiSubjectChoice.next(TaiSubjectChoice.ORMBG_ON_GPU, "gpu_unavailable"));
        assertSame(TaiSubjectChoice.U2NET_ON_CPU, TaiSubjectChoice.next(TaiSubjectChoice.ORMBG_ON_GPU, "insufficient_memory"));
        for (String code : new String[] {"photo_unreadable", "run_failed", "model_unusable", "write_failed",
            "out_of_memory", "cancelled", "download_failed", null}) {
            assertNull(code, TaiSubjectChoice.next(TaiSubjectChoice.ORMBG_ON_GPU, code));
        }
        assertNull(TaiSubjectChoice.next(TaiSubjectChoice.U2NET_ON_CPU, "insufficient_memory"));
        assertNull(TaiSubjectChoice.next(TaiSubjectChoice.U2NET_ON_CPU, "gpu_unavailable"));
    }

    @Test
    public void whatARunTeachesIsTheModelThatRanOrNoModelWhenU2NetRunsOutOfMemory() {
        assertEquals(Outcome.ORMBG, TaiSubjectChoice.learned(TaiSubjectChoice.ORMBG_ON_GPU, true, "ok"));
        assertEquals(Outcome.U2NET, TaiSubjectChoice.learned(TaiSubjectChoice.U2NET_ON_CPU, true, "ok"));
        assertEquals(Outcome.NONE, TaiSubjectChoice.learned(TaiSubjectChoice.U2NET_ON_CPU, false, "insufficient_memory"));
        assertEquals(Outcome.UNKNOWN, TaiSubjectChoice.learned(TaiSubjectChoice.U2NET_ON_CPU, false, "run_failed"));
        assertEquals(Outcome.UNKNOWN, TaiSubjectChoice.learned(TaiSubjectChoice.ORMBG_ON_GPU, false, "gpu_unavailable"));
        assertEquals(Outcome.UNKNOWN, TaiSubjectChoice.learned(TaiSubjectChoice.ORMBG_ON_GPU, false, "insufficient_memory"));
    }

    @Test
    public void aPhoneWhereOrmbgRunsStaysOnOrmbg() {
        Script script = new Script();
        TaiSubjectChoice.Followed followed = TaiSubjectChoice.follow(Outcome.UNKNOWN, script, () -> false);
        assertEquals(java.util.Arrays.asList(ORMBG), script.ran);
        assertEquals(Outcome.ORMBG, followed.learned);
        assertTrue(followed.result.ok);
        assertEquals("ormbg", followed.result.model);
    }

    @Test
    public void whereTheGpuCannotOpenOrmbgU2NetRunsOnTheCpuAndIsRemembered() {
        Script script = new Script().on(TaiSubjectChoice.ORMBG_ON_GPU, "gpu_unavailable");
        TaiSubjectChoice.Followed followed = TaiSubjectChoice.follow(Outcome.UNKNOWN, script, () -> false);
        assertEquals(java.util.Arrays.asList(ORMBG, U2NET), script.ran);
        assertEquals(Outcome.U2NET, followed.learned);
        assertTrue(followed.result.ok);
        assertEquals(TaiModelCatalog.U2NET_SUBJECT_ID, followed.result.model);
    }

    @Test
    public void whereOrmbgRunsOutOfMemoryU2NetIsTried() {
        Script script = new Script().on(TaiSubjectChoice.ORMBG_ON_GPU, "insufficient_memory");
        TaiSubjectChoice.Followed followed = TaiSubjectChoice.follow(Outcome.ORMBG, script, () -> false);
        assertEquals(java.util.Arrays.asList(ORMBG, U2NET), script.ran);
        assertEquals(Outcome.U2NET, followed.learned);
    }

    @Test
    public void whereU2NetAlsoRunsOutOfMemoryThePhoneHasNoSubjectModel() {
        Script script = new Script().on(TaiSubjectChoice.ORMBG_ON_GPU, "insufficient_memory")
            .on(TaiSubjectChoice.U2NET_ON_CPU, "insufficient_memory");
        TaiSubjectChoice.Followed followed = TaiSubjectChoice.follow(Outcome.UNKNOWN, script, () -> false);
        assertEquals(java.util.Arrays.asList(ORMBG, U2NET), script.ran);
        assertEquals(Outcome.NONE, followed.learned);
        assertEquals("insufficient_memory", followed.result.code);
    }

    @Test
    public void aGpuRefusalThenU2NetOutOfMemoryIsAlsoNone() {
        Script script = new Script().on(TaiSubjectChoice.ORMBG_ON_GPU, "gpu_unavailable")
            .on(TaiSubjectChoice.U2NET_ON_CPU, "insufficient_memory");
        assertEquals(Outcome.NONE, TaiSubjectChoice.follow(Outcome.UNKNOWN, script, () -> false).learned);
    }

    @Test
    public void aKnownU2NetPhoneDoesNotRetryOrmbg() {
        Script script = new Script();
        TaiSubjectChoice.Followed followed = TaiSubjectChoice.follow(Outcome.U2NET, script, () -> false);
        assertEquals(java.util.Arrays.asList(U2NET), script.ran);
        assertEquals(Outcome.U2NET, followed.learned);
    }

    @Test
    public void aKnownU2NetPhoneThatNowRunsOutOfMemoryHasNoModel() {
        Script script = new Script().on(TaiSubjectChoice.U2NET_ON_CPU, "insufficient_memory");
        TaiSubjectChoice.Followed followed = TaiSubjectChoice.follow(Outcome.U2NET, script, () -> false);
        assertEquals(java.util.Arrays.asList(U2NET), script.ran);
        assertEquals(Outcome.NONE, followed.learned);
    }

    @Test
    public void aPhoneKnownToHaveNoModelRunsNothing() {
        Script script = new Script();
        TaiSubjectChoice.Followed followed = TaiSubjectChoice.follow(Outcome.NONE, script, () -> false);
        assertTrue(script.ran.isEmpty());
        assertNull(followed.result);
        assertEquals(Outcome.UNKNOWN, followed.learned);
    }

    @Test
    public void aFailureThatSaysNothingAboutTheModelTeachesNothingAndFallsBackNowhere() {
        Script script = new Script().on(TaiSubjectChoice.ORMBG_ON_GPU, "photo_unreadable");
        TaiSubjectChoice.Followed followed = TaiSubjectChoice.follow(Outcome.UNKNOWN, script, () -> false);
        assertEquals(java.util.Arrays.asList(ORMBG), script.ran);
        assertEquals(Outcome.UNKNOWN, followed.learned);
        assertEquals("photo_unreadable", followed.result.code);
    }

    @Test
    public void aCancelStopsTheFallback() {
        Script script = new Script().on(TaiSubjectChoice.ORMBG_ON_GPU, "gpu_unavailable");
        TaiSubjectChoice.Followed followed = TaiSubjectChoice.follow(Outcome.UNKNOWN, script, () -> true);
        assertEquals(java.util.Arrays.asList(ORMBG), script.ran);
        assertEquals(Outcome.UNKNOWN, followed.learned);
    }

    @Test
    public void aCancelledResultStopsTheFallbackToo() {
        TaiSubjectChoice.Runner cancelled = attempt -> SubjectMaker.Result.refused("cancelled", "Cancelled.",
            attempt.modelId, attempt.accelerator);
        TaiSubjectChoice.Followed followed = TaiSubjectChoice.follow(Outcome.UNKNOWN, cancelled, () -> false);
        assertTrue(followed.result.cancelled);
    }

    // ---- the remembered outcome ----

    private static final class MapStore implements TaiSubjectChoice.Store {
        final Map<String, String> map = new HashMap<>();

        @Override public String get(String key) { return map.get(key); }

        @Override public void put(String key, String value) { map.put(key, value); }

        @Override public void remove(String key) { map.remove(key); }
    }

    @Test
    public void nothingRememberedReadsAsUnknown() {
        assertEquals(Outcome.UNKNOWN, TaiSubjectChoice.recall(new MapStore(), "1.0+10"));
    }

    @Test
    public void everyOutcomeIsRememberedAndRecalled() {
        for (Outcome outcome : new Outcome[] {Outcome.ORMBG, Outcome.U2NET, Outcome.NONE}) {
            MapStore store = new MapStore();
            TaiSubjectChoice.remember(store, outcome, "1.0+10");
            assertEquals(outcome, TaiSubjectChoice.recall(store, "1.0+10"));
        }
    }

    @Test
    public void learningNothingChangesNothing() {
        MapStore store = new MapStore();
        TaiSubjectChoice.remember(store, Outcome.U2NET, "1.0+10");
        TaiSubjectChoice.remember(store, Outcome.UNKNOWN, "1.0+10");
        assertEquals(Outcome.U2NET, TaiSubjectChoice.recall(store, "1.0+10"));
    }

    @Test
    public void aNewAppVersionForgetsTheOutcome() {
        MapStore store = new MapStore();
        TaiSubjectChoice.remember(store, Outcome.NONE, "1.0+10");
        assertEquals(Outcome.UNKNOWN, TaiSubjectChoice.recall(store, "1.1+11"));
        assertEquals(Outcome.NONE, TaiSubjectChoice.recall(store, "1.0+10"));
    }

    @Test
    public void deletingTheSetForgetsTheOutcome() {
        MapStore store = new MapStore();
        TaiSubjectChoice.remember(store, Outcome.U2NET, "1.0+10");
        TaiSubjectChoice.forget(store);
        assertEquals(Outcome.UNKNOWN, TaiSubjectChoice.recall(store, "1.0+10"));
        assertTrue(store.map.isEmpty());
    }

    @Test
    public void anUnknownStoredStringReadsAsUnknown() {
        assertEquals(Outcome.UNKNOWN, Outcome.parse("birefnet"));
        assertEquals(Outcome.UNKNOWN, Outcome.parse(null));
        assertEquals(Outcome.NONE, Outcome.parse(" None "));
    }
}
