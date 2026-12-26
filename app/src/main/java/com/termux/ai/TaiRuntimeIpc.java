package com.termux.ai;

final class TaiRuntimeIpc {
    static final String RUNTIME_PROCESS_SUFFIX = ":tai_runtime";

    static final int MSG_REQUEST = 1;
    static final int MSG_RESPONSE = 2;
    static final int MSG_STREAM_EVENT = 3;
    static final int MSG_STREAM_DONE = 4;
    /**
     * A generation's place in the runtime's queue (ADR 0027 §4): {@link #KEY_STATE} is
     * {@link #STATE_WAITING} when it waits behind another, {@link #STATE_STARTED} when its turn has
     * come. Sent in order with the generation's own messages. 5 is the service's idle-exit notice.
     */
    static final int MSG_GENERATION_STATE = 6;

    static final String KEY_REQUEST_ID = "requestId";
    static final String KEY_OPERATION = "operation";
    static final String KEY_BODY = "body";
    static final String KEY_BODY_FILE = "bodyFile";
    static final String KEY_RESULT = "result";
    /** Where a result too long for a message is, instead of {@link #KEY_RESULT} ({@link TaiIpcText}). */
    static final String KEY_RESULT_FILE = "resultFile";
    static final String KEY_EVENT = "event";
    static final String KEY_ERROR = "error";
    static final String KEY_MESSAGE = "message";
    /**
     * A generation's id, on the chat and completion operations and on {@link #OP_CANCEL}: a cancel
     * that carries one cancels that generation alone; one without stays the cancel-all.
     */
    static final String KEY_GENERATION_ID = "generationId";
    /** A generation's priority: {@code normal} (also when missing) or {@code interactive}. */
    static final String KEY_PRIORITY = "priority";
    static final String KEY_STATE = "state";
    static final String STATE_WAITING = "waiting";
    static final String STATE_STARTED = "started";

    static final String OP_STATUS = "status";
    static final String OP_RUNTIME_STATUS = "runtimeStatus";
    static final String OP_LOAD_MODEL = "loadModel";
    static final String OP_UNLOAD_MODEL = "unloadModel";
    /**
     * Unloads the chat model alone, and only while it is the one named: body {@code {"model":"<id>"}}.
     * Embeddings, speech and an image model stay. On the control lane like {@link #OP_UNLOAD_MODEL};
     * see {@link TaiManager#unloadChatModel}.
     */
    static final String OP_UNLOAD_CHAT_MODEL = "unloadChatModel";
    /** Closes the embedding models that are idle; chat, speech and image stay. Control lane. */
    static final String OP_UNLOAD_EMBEDDER = "unloadEmbedder";
    static final String OP_KEEP_WARM = "keepWarmRuntime";
    static final String OP_CANCEL = "cancelRuntime";
    static final String OP_OPENAI_CHAT = "openAiChatCompletions";
    static final String OP_OPENAI_CHAT_STREAM = "openAiChatCompletionsStream";
    static final String OP_OPENAI_COMPLETION = "openAiCompletions";
    static final String OP_OPENAI_COMPLETION_STREAM = "openAiCompletionsStream";
    static final String OP_EMBEDDINGS = "embeddings";
    static final String OP_TOKENIZE = "tokenize";
    static final String OP_PREFLIGHT = "preflight";
    static final String OP_BENCHMARK = "benchmark";
    /**
     * The token-timed benchmark ({@link TaiBenchHarness}): a stream, one event per phase and a
     * throttled token feed, running for minutes on the serial lane. While it runs the service
     * refuses the chat-lane operations ({@link TaiRuntimeService#isRefusedDuringBench}).
     */
    static final String OP_BENCH_RUN = "benchRun";
    /**
     * Ends the active bench's current or next cool-down wait at once (slice 2's "Skip the wait").
     * Runs on the control lane like {@link #OP_CANCEL}, never refused while a bench holds the
     * serial lane ({@link TaiRuntimeService#isRefusedDuringBench}).
     */
    static final String OP_BENCH_SKIP_WAIT = "benchSkipWait";
    /**
     * Holds or releases the active bench's guard for "Leaving pauses at the end of the current
     * step; Resume on return" (slice 4's screen/app hold). Body: {@code {"held":true|false}}. Runs
     * on the control lane like {@link #OP_CANCEL}, never refused while a bench holds the serial
     * lane ({@link TaiRuntimeService#isRefusedDuringBench}).
     */
    static final String OP_BENCH_HOLD = "benchHold";
    /** Speech-to-text; both run on the service's own STT lane, never behind a chat generation. */
    static final String OP_TRANSCRIBE = "transcribe";
    static final String OP_STT_WARM = "sttWarm";
    /**
     * Speech output. Speak, synthesize (a stream: one event per sentence file, then the summary)
     * and warm run on the service's own TTS lane; stop runs on the control lane so it reaches a
     * sentence in progress instead of queuing behind it.
     */
    static final String OP_TTS_SPEAK = "ttsSpeak";
    static final String OP_TTS_SYNTHESIZE = "ttsSynthesize";
    static final String OP_TTS_WARM = "ttsWarm";
    static final String OP_TTS_STOP = "ttsStop";
    /**
     * Read aloud's controls, on the control lane like stop: pause and resume the phone's speech in
     * place (the speak call stays open, its deadline leaving the pause out), and read whether the
     * first sound has reached the speaker. Additive; the speak request and answer are unchanged.
     */
    static final String OP_TTS_PAUSE = "ttsPause";
    static final String OP_TTS_RESUME = "ttsResume";
    static final String OP_TTS_STATE = "ttsState";

    /**
     * Text-to-image. Generate is a stream (progress events, then the result with the PNG's path
     * under cacheDir/tai-ipc) on the service's own image lane; cancel runs on the control lane so
     * it reaches a run in progress instead of queuing behind it.
     */
    static final String OP_IMAGE_GENERATE = "imageGenerate";
    static final String OP_IMAGE_CANCEL = "imageCancel";
    /**
     * Answers once the GPU probe this process runs as it starts has finished (runs it when it has
     * not): {@code probed} and the {@code gpuPath}. On a thread of its own, never behind the lane.
     */
    static final String OP_GPU_PROBE = "gpuProbe";

    /**
     * The photo wallpaper's depth image. Make is a stream (one {@code stage} event with a percent
     * per step, then the result) on the service's own depth lane; cancel runs on the control lane
     * so it reaches a run in progress instead of queuing behind it.
     */
    static final String OP_DEPTH_MAKE = "depthMake";
    static final String OP_DEPTH_CANCEL = "depthCancel";
    /** The Layered photo's subject mask: the same two shapes as depth, and the same lane for the make. */
    static final String OP_SUBJECT_MAKE = "subjectMake";
    static final String OP_SUBJECT_CANCEL = "subjectCancel";
    /** One tap of tap-to-choose: a stream with the result, on the same lane; stopped by {@link #OP_SUBJECT_CANCEL}. */
    static final String OP_SUBJECT_TAP = "subjectTap";
    /** Choose front is closed: the decoder and features kept warm between taps are let go. Control lane. */
    static final String OP_SUBJECT_TAP_END = "subjectTapEnd";

    private TaiRuntimeIpc() {
    }
}
