package com.termux.ai;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TaiRuntimeServiceDispatchTest {

    @Test
    public void cancelAndUnload_useConcurrentControlLane() {
        assertTrue(TaiRuntimeService.isConcurrentControlOperation(TaiRuntimeIpc.OP_CANCEL));
        assertTrue(TaiRuntimeService.isConcurrentControlOperation(TaiRuntimeIpc.OP_UNLOAD_MODEL));
        assertFalse(TaiRuntimeService.isConcurrentControlOperation(TaiRuntimeIpc.OP_OPENAI_CHAT));
        assertFalse(TaiRuntimeService.isConcurrentControlOperation(TaiRuntimeIpc.OP_LOAD_MODEL));
    }

    /** Skip-wait reaches an active bench the same way cancel reaches an active generation. */
    @Test
    public void benchSkipWait_usesConcurrentControlLaneAndIsNeverRefusedDuringBench() {
        assertTrue(TaiRuntimeService.isConcurrentControlOperation(TaiRuntimeIpc.OP_BENCH_SKIP_WAIT));
        assertFalse(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_BENCH_SKIP_WAIT));
    }

    /** Hold reaches an active bench the same way cancel and skip-wait do. */
    @Test
    public void benchHold_usesConcurrentControlLaneAndIsNeverRefusedDuringBench() {
        assertTrue(TaiRuntimeService.isConcurrentControlOperation(TaiRuntimeIpc.OP_BENCH_HOLD));
        assertFalse(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_BENCH_HOLD));
    }

    /**
     * The busy rule for a running bench: chat-lane work is refused, control and status pass, and
     * speech keeps its own lanes.
     */
    @Test
    public void aRunningBench_refusesChatLaneWorkAndLetsControlThrough() {
        assertTrue(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_LOAD_MODEL));
        assertTrue(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_KEEP_WARM));
        assertTrue(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_OPENAI_CHAT));
        assertTrue(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_OPENAI_CHAT_STREAM));
        assertTrue(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_OPENAI_COMPLETION));
        assertTrue(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_OPENAI_COMPLETION_STREAM));
        assertTrue(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_EMBEDDINGS));
        assertTrue(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_BENCHMARK));
        assertTrue(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_BENCH_RUN));
        assertFalse(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_CANCEL));
        assertFalse(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_UNLOAD_MODEL));
        assertFalse(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_STATUS));
        assertFalse(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_RUNTIME_STATUS));
        assertFalse(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_PREFLIGHT));
        assertFalse(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_TRANSCRIBE));
        assertFalse(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_TTS_SPEAK));
        // The bench itself is neither a control nor a speech operation: it runs on the serial lane.
        assertFalse(TaiRuntimeService.isConcurrentControlOperation(TaiRuntimeIpc.OP_BENCH_RUN));
        assertFalse(TaiRuntimeService.isSttOperation(TaiRuntimeIpc.OP_BENCH_RUN));
        assertFalse(TaiRuntimeService.isTtsOperation(TaiRuntimeIpc.OP_BENCH_RUN));
    }

    /** Speech-to-text has its own lane: it must never queue behind a chat generation. */
    @Test
    public void transcribeAndSttWarm_useTheSttLane() {
        assertTrue(TaiRuntimeService.isSttOperation(TaiRuntimeIpc.OP_TRANSCRIBE));
        assertTrue(TaiRuntimeService.isSttOperation(TaiRuntimeIpc.OP_STT_WARM));
        assertFalse(TaiRuntimeService.isSttOperation(TaiRuntimeIpc.OP_OPENAI_CHAT));
        assertFalse(TaiRuntimeService.isSttOperation(TaiRuntimeIpc.OP_EMBEDDINGS));
        assertFalse(TaiRuntimeService.isConcurrentControlOperation(TaiRuntimeIpc.OP_TRANSCRIBE));
        assertFalse(TaiRuntimeService.isStatusOperation(TaiRuntimeIpc.OP_TRANSCRIBE));
    }

    /** Image generation has its own lane and is refused during a bench; its cancel rides the control lane. */
    @Test
    public void imageGenerate_usesItsOwnLaneIsRefusedDuringBenchAndCancelIsAControlOperation() {
        assertTrue(TaiRuntimeService.isImageOperation(TaiRuntimeIpc.OP_IMAGE_GENERATE));
        assertFalse(TaiRuntimeService.isImageOperation(TaiRuntimeIpc.OP_IMAGE_CANCEL));
        assertFalse(TaiRuntimeService.isImageOperation(TaiRuntimeIpc.OP_OPENAI_CHAT));
        assertFalse(TaiRuntimeService.isConcurrentControlOperation(TaiRuntimeIpc.OP_IMAGE_GENERATE));
        assertFalse(TaiRuntimeService.isSttOperation(TaiRuntimeIpc.OP_IMAGE_GENERATE));
        assertFalse(TaiRuntimeService.isTtsOperation(TaiRuntimeIpc.OP_IMAGE_GENERATE));
        assertTrue(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_IMAGE_GENERATE));
        assertTrue(TaiRuntimeService.isConcurrentControlOperation(TaiRuntimeIpc.OP_IMAGE_CANCEL));
        assertFalse(TaiRuntimeService.isRefusedDuringBench(TaiRuntimeIpc.OP_IMAGE_CANCEL));
        assertFalse(TaiRuntimeService.isStatusOperation(TaiRuntimeIpc.OP_IMAGE_GENERATE));
        assertTrue(TaiRuntimeService.isForegroundOperation(TaiRuntimeIpc.OP_IMAGE_GENERATE));
        assertFalse(TaiRuntimeService.isForegroundOperation(TaiRuntimeIpc.OP_IMAGE_CANCEL));
    }

    /** The depth maker has its own lane and is a foreground job; its cancel rides the control lane. */
    @Test
    public void depthMake_usesItsOwnLaneAndCancelIsAControlOperation() {
        assertTrue(TaiRuntimeService.isDepthOperation(TaiRuntimeIpc.OP_DEPTH_MAKE));
        assertFalse(TaiRuntimeService.isDepthOperation(TaiRuntimeIpc.OP_DEPTH_CANCEL));
        assertFalse(TaiRuntimeService.isConcurrentControlOperation(TaiRuntimeIpc.OP_DEPTH_MAKE));
        assertTrue(TaiRuntimeService.isConcurrentControlOperation(TaiRuntimeIpc.OP_DEPTH_CANCEL));
        assertTrue(TaiRuntimeService.isForegroundOperation(TaiRuntimeIpc.OP_DEPTH_MAKE));
        assertFalse(TaiRuntimeService.isForegroundOperation(TaiRuntimeIpc.OP_DEPTH_CANCEL));
        assertFalse(TaiRuntimeService.isImageOperation(TaiRuntimeIpc.OP_DEPTH_MAKE));
        assertFalse(TaiRuntimeService.isStatusOperation(TaiRuntimeIpc.OP_DEPTH_MAKE));
    }

    /** The subject mask rides the depth lane and foreground rules; its cancel is a control operation. */
    @Test
    public void subjectMake_sharesTheDepthLaneAndCancelIsAControlOperation() {
        assertTrue(TaiRuntimeService.isDepthOperation(TaiRuntimeIpc.OP_SUBJECT_MAKE));
        assertFalse(TaiRuntimeService.isDepthOperation(TaiRuntimeIpc.OP_SUBJECT_CANCEL));
        assertFalse(TaiRuntimeService.isConcurrentControlOperation(TaiRuntimeIpc.OP_SUBJECT_MAKE));
        assertTrue(TaiRuntimeService.isConcurrentControlOperation(TaiRuntimeIpc.OP_SUBJECT_CANCEL));
        assertTrue(TaiRuntimeService.isForegroundOperation(TaiRuntimeIpc.OP_SUBJECT_MAKE));
        assertFalse(TaiRuntimeService.isForegroundOperation(TaiRuntimeIpc.OP_SUBJECT_CANCEL));
        assertFalse(TaiRuntimeService.isImageOperation(TaiRuntimeIpc.OP_SUBJECT_MAKE));
        assertFalse(TaiRuntimeService.isStatusOperation(TaiRuntimeIpc.OP_SUBJECT_MAKE));
    }

    /** Ending the taps lets the warm decoder go from the control lane, never queued behind a tap or a make. */
    @Test
    public void subjectTapEnd_isAControlOperationOffTheDepthLane() {
        assertTrue(TaiRuntimeService.isConcurrentControlOperation(TaiRuntimeIpc.OP_SUBJECT_TAP_END));
        assertFalse(TaiRuntimeService.isDepthOperation(TaiRuntimeIpc.OP_SUBJECT_TAP_END));
        assertFalse(TaiRuntimeService.isForegroundOperation(TaiRuntimeIpc.OP_SUBJECT_TAP_END));
    }

    /** A tap-to-choose tap rides the same lane as the subject mask, so one never runs beside the other. */
    @Test
    public void subjectTap_sharesTheDepthLane() {
        assertTrue(TaiRuntimeService.isDepthOperation(TaiRuntimeIpc.OP_SUBJECT_TAP));
        assertFalse(TaiRuntimeService.isConcurrentControlOperation(TaiRuntimeIpc.OP_SUBJECT_TAP));
        assertFalse(TaiRuntimeService.isStatusOperation(TaiRuntimeIpc.OP_SUBJECT_TAP));
    }
}
