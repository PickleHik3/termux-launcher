package com.termux.app.terminal.inappkeyboard.voice;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.BuildConfig;
import com.termux.R;
import com.termux.ai.SttAsk;
import com.termux.ai.TaiManager;
import com.termux.ai.TaiSpeech;
import com.termux.ai.WhisperLanguageDetection;
import com.termux.shared.logger.Logger;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * One dictation (the voice key, or the Dictate key) with the on-device engine: the microphone is
 * read on a capture thread, {@link VoiceActivityDetector} cuts the stream into segments, each segment is written
 * under {@code cacheDir/tai-ipc} and sent through {@link TaiSpeech#transcribe} (or, when the user set
 * Dictation to the online model's service, to that service: {@link Config#online}) on a single
 * {@code voice-stt} thread — in order, so results come back in order — and every result reaches
 * the {@link Host} on the main thread. {@code sttWarm} goes out as the microphone opens so the
 * model loads while the user speaks. {@link VoiceFeedback} marks the open, the end and a failure
 * with a blip and a haptic; the first {@link VoiceLeadInDiscard#START_TONE_MS} of capture are
 * dropped so the start blip is never transcribed.
 *
 * <p>The session ends on the configured silence timeout (or never for
 * "Until tap"), a second tap (the voice key or the Dictate key), the pill's pause, a press of ✓
 * or Copy, the keyboard that started it going down, the activity pausing, or a failure;
 * {@link #stop} releases the microphone at once and lets segments already captured finish,
 * {@link #cancel} (the pill's ×, a swipe of the card, the activity going away) drops them too.
 * One phrase that fails is only a gap in the text ({@link VoiceMissedPhrase}). With TinyASR, which hears
 * a phrase many times faster than it is spoken, the phrase still open is heard again every
 * {@link #DRAFT_EVERY_MS} and its words shown as they stand ({@link Host#onDraft}).
 * Every phrase is delivered as heard; the optional cleanup is one pass over the whole
 * session once it has ended, owned by the host ({@link VoiceSessionCleanup}). The activity never
 * blocks on it: the only main-thread work is the callbacks.
 */
public final class VoiceInputSession {

    private static final String LOG_TAG = "VoiceInputSession";
    /** Per-segment STT deadline: {@code base + multiplier × the segment's own audio length}. */
    private static final long SEGMENT_TIMEOUT_BASE_MS = 5_000L;
    private static final long SEGMENT_TIMEOUT_AUDIO_MULTIPLIER = 3L;
    /** Where debug builds keep {@code segment-N.pcm} and {@code session-<timestamp>.pcm} for the replay rig. */
    private static final String DEBUG_DIR = "voice-debug";
    /** How many whole-session recordings {@link #pruneOldSessionRecordings} keeps; older ones are deleted. */
    private static final int MAX_SESSION_RECORDINGS = 5;
    /** How often the open phrase is heard for its words so far; less often where that takes longer than half of it. */
    private static final long DRAFT_EVERY_MS = 500L;
    /** {@link #outcomeFor}'s word for a phrase that is kept. */
    private static final String OUTCOME_TEXT = "text";

    /** Why the microphone was released. */
    public enum EndReason { SILENCE, USER, HIDDEN, PAUSED, DESTROYED, FAILED }

    /** Everything the activity decides per session, read once at the start. */
    public static final class Config {
        /** The installed speech model id; empty lets the runtime pick the settings' one. */
        @NonNull public final String modelId;
        /** The language every phrase is decoded in, or {@code null} to send none (an {@code .en} graph, Parakeet, or Auto). */
        @Nullable public final String language;
        /**
         * Auto on a multilingual Whisper graph: the layout's or the locale's language, which a
         * phrase falls back to while the graph is not sure what it hears ({@link VoiceLanguageLock}).
         * {@code null} otherwise.
         */
        @Nullable public final String languageHint;
        public final int pauseMs;
        public final int windowSeconds;
        /** {@link VoiceActivityDetector#UNTIL_TAP} disables the timeout ("Until tap"). */
        public final int silenceTimeoutMs;
        /** The keyboard's "Voice sounds" setting: start/stop/error blips ({@link VoiceFeedback}). */
        public final boolean soundsEnabled;
        /** The keyboard's key-haptics setting, which the voice cues follow. */
        public final boolean hapticsEnabled;
        /** The "Mic sensitivity" setting: how far quiet speech is lifted for the voiced decision. */
        @NonNull public final VoiceMicSensitivity micSensitivity;
        /**
         * The online model's service that turns each phrase into text, or {@code null} for the speech
         * model on the phone. With it, {@link #modelId} is empty and nothing is loaded here.
         */
        @Nullable public final com.termux.ai.TaiRemoteSpeech.Service online;
        /** The words of a phrase show while it is spoken: with TinyASR only, no other model is quick enough. */
        final boolean liveWords;

        public Config(@NonNull String modelId, @Nullable String language, @Nullable String languageHint,
                      int pauseMs, int windowSeconds, int silenceTimeoutMs,
                      boolean soundsEnabled, boolean hapticsEnabled,
                      @NonNull VoiceMicSensitivity micSensitivity) {
            this(modelId, language, languageHint, pauseMs, windowSeconds, silenceTimeoutMs, soundsEnabled,
                hapticsEnabled, micSensitivity, null);
        }

        private Config(@NonNull String modelId, @Nullable String language, @Nullable String languageHint,
                       int pauseMs, int windowSeconds, int silenceTimeoutMs,
                       boolean soundsEnabled, boolean hapticsEnabled,
                       @NonNull VoiceMicSensitivity micSensitivity,
                       @Nullable com.termux.ai.TaiRemoteSpeech.Service online) {
            this.online = online;
            this.modelId = modelId;
            this.liveWords = online == null && com.termux.ai.TaiSpeechModels.isTinyAsr(modelId);
            this.language = language;
            this.languageHint = languageHint;
            this.pauseMs = pauseMs;
            this.windowSeconds = windowSeconds;
            this.silenceTimeoutMs = silenceTimeoutMs;
            this.soundsEnabled = soundsEnabled;
            this.hapticsEnabled = hapticsEnabled;
            this.micSensitivity = micSensitivity;
        }

        /**
         * A dictation through {@code service}: phrases are cut the same way, at most
         * {@link #ONLINE_WINDOW_SECONDS} long, and sent there in {@code language}, or in none, which
         * lets the service hear which it is.
         */
        @NonNull
        public static Config online(@NonNull com.termux.ai.TaiRemoteSpeech.Service service, @Nullable String language,
                                    int pauseMs, int silenceTimeoutMs, boolean soundsEnabled, boolean hapticsEnabled,
                                    @NonNull VoiceMicSensitivity micSensitivity) {
            return new Config("", language, null, pauseMs, ONLINE_WINDOW_SECONDS, silenceTimeoutMs, soundsEnabled,
                hapticsEnabled, micSensitivity, service);
        }
    }

    /** The longest phrase a service is sent: the window of the Whisper models the services run. */
    static final int ONLINE_WINDOW_SECONDS = 30;
    /** A phrase sent to a service also has the way there and back in its deadline. */
    private static final long ONLINE_TIMEOUT_EXTRA_MS = 15_000L;

    /** Called on the main thread. */
    public interface Host {
        /** The microphone is open and being read. */
        void onListening();

        /**
         * The VAD has just closed a segment (silence after speech, or the pause/window limit) and
         * handed it to the STT thread — well before its transcript can come back, so the pill can
         * acknowledge the phrase at once instead of only once it transcribes.
         */
        void onSegmentCaptured();

        /**
         * One segment {@link #onSegmentCaptured} announced has come back, as text or as nothing
         * (non-speech, a failure): exactly once per captured segment, in the order they settle,
         * which is before its text (if any) reaches {@link #onTranscript}.
         */
        void onSegmentSettled();

        /**
         * The speech model has warmed and the voiced decision is loaded: the pill's "Warming up"
         * chip can go. Recording has been running all along; nothing waited for this.
         */
        void onSpeechReady();

        /**
         * A level sample, roughly every 30 ms while listening, with the VAD's noise floor at that
         * moment (the level meter measures from it, not an absolute dBFS scale).
         */
        void onLevel(float rms, boolean voiced, float noiseFloor);

        /**
         * The dictation's spoken language as an ISO 639 code, once it is known: the forced one, or
         * the one the speech model heard and locked for the rest of the session. Called at most
         * once per session, before the transcript it was decided on.
         *
         * @param differsFromHint the model heard it, and it is not the keyboard layout's or the
         *     locale's language
         */
        void onSpeechLanguage(@NonNull String iso, boolean differsFromHint);

        /** A non-empty transcript, in the order its segment was spoken. */
        void onTranscript(@NonNull String text);

        /**
         * The phrase being spoken as it stands: {@code text}, of which the first {@code settled} characters
         * are unlikely to change. It stands until the next one, or the phrase's {@link #onTranscript}; empty
         * takes it away. Only with a model quick enough for it; with the others, the gap of a phrase that
         * was missed before there was any text.
         */
        default void onDraft(@NonNull String text, int settled) {}

        /**
         * The microphone has closed but at least one captured segment is still transcribing —
         * shown as a "Transcribing…" pill, since {@link #onListening}'s "Listening…" no longer fits.
         */
        void onDraining();

        /**
         * The runtime refused or failed ({@code stt_model_not_configured}, {@code insufficient_memory},
         * a transcription error, or the microphone could not be opened). The session has already
         * stopped; {@code anyTranscriptDelivered} says whether text got through before it did.
         */
        void onFailure(@NonNull String code, @NonNull String message, boolean anyTranscriptDelivered);

        /** The microphone is released and no more transcripts will come. */
        void onEnded(@NonNull EndReason reason);
    }

    private final Context appContext;
    private final Config config;
    private final Host host;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService sttExecutor = Executors.newSingleThreadExecutor(
        runnable -> new Thread(runnable, "voice-stt"));
    private final VoiceResultSequencer<String> sequencer = new VoiceResultSequencer<>();
    private final VoiceFeedback feedback;
    /** STT-thread state: the language each phrase is sent with, and the session's once it settles. */
    private final VoiceLanguageLock languageLock;
    private final VoiceDraft draft = new VoiceDraft();
    private final VoiceMissedPhrase missed = new VoiceMissedPhrase();
    /** The card shows a gap that is not in the text yet. Main thread. */
    private boolean gapShown;
    /** STT-thread state: the voice TinyASR heard the last phrase in, which the next is a little likelier to be in. */
    @Nullable private String lastVoice;
    /** Phrases and drafts the STT thread has yet to finish: a draft is only heard when there are none. */
    private final AtomicInteger sttWork = new AtomicInteger();
    /** When the open phrase may next be heard, on {@link System#nanoTime}'s clock; {@link Long#MAX_VALUE} until the model is loaded. */
    private volatile long nextDraftAt = Long.MAX_VALUE;
    private final AtomicBoolean stopRequested = new AtomicBoolean();
    /** The speech model's warm-up and the voiced decision's load, counted down to {@link Host#onSpeechReady}. */
    private final AtomicInteger warmingParts = new AtomicInteger(2);
    private final AtomicBoolean failed = new AtomicBoolean();
    /** Segments handed to the STT thread, counted on the capture thread before the microphone is released. */
    private final AtomicInteger submitted = new AtomicInteger();

    /** Null once the capture thread has released it; the main thread reads it to know the session is over. */
    @Nullable private volatile AudioRecord record;
    @Nullable private Thread captureThread;
    /** Results still queued after {@link #cancel} are not worth an IPC round trip. */
    private volatile boolean cancelled;
    /** Capture-thread state: the next segment's number. */
    private int nextSequence;
    /** Main-thread state. */
    private int delivered;
    private boolean anyTranscript;
    /** Ends a phrase on its way to the online service, or its wait at a rate limit, when the dictation is thrown away. */
    private final com.termux.ai.TaiRemoteClient.Cancel onlineCancel = new com.termux.ai.TaiRemoteClient.Cancel();
    private boolean ended;
    private boolean discardResults;
    @Nullable private EndReason endReason;

    public VoiceInputSession(@NonNull Context context, @NonNull Config config, @NonNull Host host) {
        this.appContext = context.getApplicationContext();
        this.config = config;
        this.host = host;
        this.feedback = new VoiceFeedback(appContext, config.soundsEnabled, config.hapticsEnabled);
        this.languageLock = new VoiceLanguageLock(config.language, config.languageHint);
    }

    /**
     * Opens the microphone and starts listening; false when it could not be opened (the host is
     * not told separately). Needs {@code RECORD_AUDIO}, which the caller checks.
     */
    public boolean start() {
        int minBytes = AudioRecord.getMinBufferSize(VoiceActivityDetector.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int bufferBytes = Math.max(minBytes, VoiceActivityDetector.FRAME_SAMPLES * 2 * 8);
        AudioRecord recorder;
        try {
            recorder = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
                VoiceActivityDetector.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, bufferBytes);
        } catch (IllegalArgumentException | SecurityException e) {
            Logger.logError(LOG_TAG, "AudioRecord refused: " + e.getMessage());
            return false;
        }
        if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
            recorder.release();
            Logger.logError(LOG_TAG, "AudioRecord did not initialise");
            return false;
        }
        try {
            recorder.startRecording();
        } catch (IllegalStateException e) {
            recorder.release();
            Logger.logError(LOG_TAG, "AudioRecord.startRecording failed: " + e.getMessage());
            return false;
        }
        record = recorder;
        // The cue goes out the moment the microphone is live; the capture thread drops the
        // lead-in the tone occupies so the blip never becomes the first "phrase".
        feedback.onStart();
        // The model loads while the first words are spoken; a refusal here ends the session
        // before any segment is sent, which is the fast path to the fallback.
        sttExecutor.execute(this::warm);
        Thread thread = new Thread(() -> capture(recorder), "voice-capture");
        captureThread = thread;
        thread.start();
        mainHandler.post(host::onListening);
        return true;
    }

    /** Whether the online model's service hears this dictation, not a speech model on the phone. */
    public boolean online() {
        return config.online != null;
    }

    /** Releases the microphone; segments already captured still transcribe and deliver. */
    public void stop(@NonNull EndReason reason) {
        if (!stopRequested.compareAndSet(false, true)) return;
        mainHandler.post(() -> {
            if (endReason == null) endReason = reason;
            maybeEnd();
        });
        AudioRecord recorder = record;
        if (recorder != null) {
            // read() returns once the recorder stops, so the capture thread exits within a frame
            // and releases it; stopping from here means the microphone closes even if that thread
            // is slow to come around.
            try {
                recorder.stop();
            } catch (IllegalStateException ignored) {
            }
        }
    }

    /**
     * Releases the microphone and drops every result still in flight — the undelivered segments
     * finish transcribing (or time out) on their own but are never delivered. Ends the session at
     * once even when {@link #stop} has already been called and is only waiting on those segments.
     * Only the pill's ×, a swipe of the card and the activity going away do this; the pill's
     * pause, the voice key and the Dictate key stop and deliver.
     */
    public void cancel(@NonNull EndReason reason) {
        cancelled = true;
        onlineCancel.cancel();
        mainHandler.post(() -> {
            discardResults = true;
            if (endReason == null) endReason = reason;
            maybeEnd();
        });
        stop(reason);
    }

    public boolean isStopRequested() {
        return stopRequested.get();
    }

    /** Whether a captured phrase is still transcribing, so another transcript is on its way. Main thread. */
    public boolean isTranscribing() {
        return submitted.get() > delivered;
    }

    // ------------------------------------------------------------------ capture thread

    private void capture(@NonNull AudioRecord recorder) {
        // Silero decides what is speech; without its model (or LiteRT) the energy detector does,
        // as it always used to. Built here rather than in start() so the main thread never reads
        // the 1.2 MB model; the recorder is already running, but the load takes tens of
        // milliseconds against a buffer of at least 240 ms, and the first 180 ms are the start
        // tone's lead-in, which is dropped anyway.
        long speechLoadStart = System.nanoTime();
        SileroVoiceDecider speech = SileroVad.openDecider(appContext);
        Logger.logDebug(LOG_TAG, String.format(Locale.ROOT, "voiced decision: %s (%d ms to load), mic sensitivity %s",
            speech != null ? "silero" : "energy", (System.nanoTime() - speechLoadStart) / 1_000_000,
            config.micSensitivity.storageValue));
        warmedPart();
        VoiceActivityDetector detector = new VoiceActivityDetector(new VoiceActivityDetector.Listener() {
            // One debug line per second of what the detector saw, for tuning it on a device.
            private int statFrames, statVoiced;
            private float statPeak, statSum;

            @Override
            public void onLevel(float rms, boolean voiced, float noiseFloor) {
                statFrames++;
                if (voiced) statVoiced++;
                statPeak = Math.max(statPeak, rms);
                statSum += rms;
                if (statFrames == 1000 / VoiceActivityDetector.FRAME_MS) {
                    Logger.logDebug(LOG_TAG, String.format(Locale.ROOT,
                        "level: peak=%.1f mean=%.1f floor=%.1f dBFS voiced=%d/%d",
                        dbfs(statPeak), dbfs(statSum / statFrames), dbfs(noiseFloor), statVoiced, statFrames));
                    statFrames = 0;
                    statVoiced = 0;
                    statPeak = 0f;
                    statSum = 0f;
                }
                mainHandler.post(() -> {
                    if (!ended) host.onLevel(rms, voiced, noiseFloor);
                });
            }

            @Override
            public void onSegment(@NonNull short[] pcm, int voicedFrames) {
                mainHandler.post(() -> {
                    if (!ended) host.onSegmentCaptured();
                });
                submitSegment(nextSequence++, pcm, voicedFrames);
            }

            @Override
            public void onSilenceTimeout() {
                stop(EndReason.SILENCE);
            }
        }, config.pauseMs, config.windowSeconds, config.silenceTimeoutMs, speech, config.micSensitivity);
        // In front of the detector, not inside it: frames dropped here never reach the pre-roll.
        VoiceLeadInDiscard leadIn = new VoiceLeadInDiscard(
            feedback.playsTones() ? VoiceLeadInDiscard.START_TONE_MS : 0, VoiceActivityDetector.SAMPLE_RATE);
        short[] buffer = new short[VoiceActivityDetector.FRAME_SAMPLES];
        OutputStream sessionRecording = BuildConfig.DEBUG ? openSessionRecording() : null;
        // A recording in place of a voice, for a device nobody speaks to: see VoiceSpokenFile.
        VoiceSpokenFile spoken = BuildConfig.DEBUG
            ? VoiceSpokenFile.take(new File(appContext.getCacheDir(), DEBUG_DIR)) : null;
        if (spoken != null) Logger.logInfo(LOG_TAG, "hearing " + VoiceSpokenFile.NAME + ", not the microphone");
        try {
            while (!stopRequested.get()) {
                int read = recorder.read(buffer, 0, buffer.length);
                if (read <= 0) {
                    if (read < 0) Logger.logWarn(LOG_TAG, "AudioRecord.read: " + read);
                    break;
                }
                if (spoken != null) spoken.over(buffer, read);
                int drop = leadIn.take(read);
                if (drop < read) {
                    detector.feed(buffer, drop, read - drop);
                    if (sessionRecording != null) writePcmLittleEndian(sessionRecording, buffer, drop, read - drop);
                    if (config.liveWords) hearOpenPhrase(detector);
                }
            }
            // A tap in the middle of a phrase still sends what was said.
            if (!failed.get()) detector.finish();
        } finally {
            if (speech != null) speech.close();
            if (sessionRecording != null) {
                try {
                    sessionRecording.close();
                } catch (IOException e) {
                    Logger.logWarn(LOG_TAG, "closing the session recording failed: " + e.getMessage());
                }
                pruneOldSessionRecordings();
            }
            try {
                recorder.stop();
            } catch (IllegalStateException ignored) {
            }
            recorder.release();
            record = null;
            stopRequested.set(true);
            mainHandler.post(() -> {
                if (endReason == null) endReason = EndReason.FAILED;
                // The mic has just closed; a segment already sent for transcription still has to
                // come back (or time out) before the session actually ends.
                if (!ended && !discardResults && submitted.get() > delivered) host.onDraining();
                maybeEnd();
            });
        }
    }

    private void submitSegment(int sequence, @NonNull short[] pcm, int voicedFrames) {
        submitted.incrementAndGet();
        sttWork.incrementAndGet();
        sttExecutor.execute(() -> {
            try {
                transcribe(sequence, pcm, voicedFrames);
            } finally {
                sttWork.decrementAndGet();
            }
        });
    }

    /** Sends the phrase being spoken to be heard so far, when its turn has come and the model has nothing else to do. */
    private void hearOpenPhrase(@NonNull VoiceActivityDetector detector) {
        long at = nextDraftAt;
        if (at == Long.MAX_VALUE || System.nanoTime() - at < 0 || sttWork.get() > 0 || failed.get()) return;
        short[] pcm = detector.openSegment();
        if (pcm == null) return;
        int sequence = nextSequence;
        sttWork.incrementAndGet();
        sttExecutor.execute(() -> {
            try {
                draft(sequence, pcm);
            } finally {
                sttWork.decrementAndGet();
            }
        });
    }

    // ------------------------------------------------------------------ STT thread

    private void warm() {
        if (failed.get() || stopRequested.get()) return;
        if (config.online != null) {
            // Nothing to load here: the service is asked with the first phrase.
            warmedPart();
            return;
        }
        try {
            JSONObject request = new JSONObject();
            if (!config.modelId.isEmpty()) request.put("model", config.modelId);
            JSONObject result = TaiManager.getInstance(appContext).speech().sttWarm(request.toString());
            Failure failure = Failure.of(result);
            if (failure != null) {
                fail(failure);
                return;
            }
            if (config.liveWords) nextDraftAt = System.nanoTime();
            warmedPart();
        } catch (JSONException | RuntimeException e) {
            fail(new Failure("stt_warm_failed", String.valueOf(e.getMessage())));
        }
    }

    /** One of the speech model's warm-up and the voiced decision's load is done; both → {@link Host#onSpeechReady}. */
    private void warmedPart() {
        if (warmingParts.decrementAndGet() != 0) return;
        mainHandler.post(() -> {
            if (!ended) host.onSpeechReady();
        });
    }

    private void transcribe(int sequence, @NonNull short[] pcm, int voicedFrames) {
        long segmentMs = pcm.length * 1000L / VoiceActivityDetector.SAMPLE_RATE;
        long voicedMs = voicedFrames * (long) VoiceActivityDetector.FRAME_MS;
        if (failed.get() || cancelled) {
            logPhrase(segmentMs, voicedMs, 0, null, 0, "dropped");
            deliver(sequence, "");
            return;
        }
        long start = System.nanoTime();
        File audio = null;
        try {
            if (BuildConfig.DEBUG) keepForDebugging(sequence, pcm);
            // Levelled first: see VoiceGain. The segment is ours alone, so scaling in place is safe.
            VoiceGain.apply(pcm);
            // A deadline per segment, not the IPC client's flat 120 s: a hung runtime would
            // otherwise leave the pill and the pressed key up for minutes with nothing to show for
            // it. base.en does a short phrase in well under a second, so this has plenty of room.
            long timeoutMs = SEGMENT_TIMEOUT_BASE_MS + SEGMENT_TIMEOUT_AUDIO_MULTIPLIER * segmentMs;
            String language = languageLock.requestLanguage();
            JSONObject result;
            if (config.online != null) {
                result = com.termux.ai.TaiRemoteSpeech.transcribe(appContext, config.online, pcm,
                    VoiceActivityDetector.SAMPLE_RATE, language, timeoutMs + ONLINE_TIMEOUT_EXTRA_MS, onlineCancel);
                if (cancelled) {
                    // Thrown away while it was on its way: nothing to say about how it ended.
                    logPhrase(segmentMs, voicedMs, (System.nanoTime() - start) / 1_000_000L, null, 0, "dropped");
                    deliver(sequence, "");
                    return;
                }
            } else {
                audio = writePcm(pcm);
                JSONObject request = request(audio, language);
                String hint = languageLock.requestHint();
                if (hint != null) request.put(WhisperLanguageDetection.REQUEST_HINT, hint);
                result = TaiManager.getInstance(appContext).speech().transcribe(request.toString(), timeoutMs);
            }
            long transcribeMs = (System.nanoTime() - start) / 1_000_000L;
            Failure failure = Failure.of(result);
            if (failure != null) {
                logPhrase(segmentMs, voicedMs, transcribeMs, result, 0, "failed");
                miss(sequence, failure);
                return;
            }
            // The engine answers again: live words that a failed draft had ended go on with the next phrase.
            if (config.liveWords && nextDraftAt == Long.MAX_VALUE) nextDraftAt = System.nanoTime();
            String text = result.optString("text", "");
            String outcome = outcomeFor(text);
            logPhrase(segmentMs, voicedMs, transcribeMs, result, text.length(), outcome);
            // Only a phrase that is kept may settle the language: a language heard in a cough is not one.
            VoiceLanguageLock.Settled settled = OUTCOME_TEXT.equals(outcome)
                ? languageLock.onAnswer(result.optString("language", ""),
                    result.optString(WhisperLanguageDetection.RESPONSE_SOURCE, ""))
                : null;
            if (settled != null) {
                // Posted ahead of this phrase's delivery, so the card names the language with its text.
                mainHandler.post(() -> {
                    if (!ended && !discardResults) host.onSpeechLanguage(settled.code, settled.differsFromHint);
                });
            }
            if (OUTCOME_TEXT.equals(outcome)) lastVoice = result.optString(SttAsk.RESPONSE_VOICE, null);
            else text = "";
            // Delivered as heard: cleanup runs on its own thread over parts of the text at pauses
            // and at the end (VoiceSessionCleanup), so no phrase ever waits for a chat model.
            deliver(sequence, missed.heard(text));
        } catch (IOException | JSONException | RuntimeException e) {
            long transcribeMs = (System.nanoTime() - start) / 1_000_000L;
            logPhrase(segmentMs, voicedMs, transcribeMs, null, 0, "failed");
            miss(sequence, new Failure("stt_failed", String.valueOf(e.getMessage())));
        } finally {
            // The runtime process deletes the file once read; this covers every other exit.
            if (audio != null) {
                //noinspection ResultOfMethodCallIgnored
                audio.delete();
            }
        }
    }

    /** What a request for {@code audio} always carries. */
    @NonNull
    private JSONObject request(@NonNull File audio, @Nullable String language) throws JSONException {
        JSONObject request = new JSONObject();
        request.put("file", audio.getAbsolutePath());
        if (!config.modelId.isEmpty()) request.put("model", config.modelId);
        if (language != null) request.put("language", language);
        if (lastVoice != null) request.put(SttAsk.REQUEST_AFTER, lastVoice);
        return request;
    }

    /** A phrase that failed: what was certain of it and a gap in the text, or the end of the dictation. */
    private void miss(int sequence, @NonNull Failure failure) {
        String text = missed.missed(failure, draft.settledOf(sequence));
        if (missed.ends()) {
            fail(failure, text);
            text = "";
        } else {
            Logger.logWarn(LOG_TAG, "phrase missed: " + failure.code + ": " + failure.message);
        }
        deliver(sequence, text);
    }

    /**
     * Hears the first part of a phrase still being spoken and shows it. One that fails is no loss, but
     * ends the live words until a phrase is heard again.
     */
    private void draft(int sequence, @NonNull short[] pcm) {
        if (failed.get() || cancelled || stopRequested.get() || submitted.get() > sequence) return;
        long start = System.nanoTime();
        long ms = pcm.length * 1000L / VoiceActivityDetector.SAMPLE_RATE;
        nextDraftAt = Long.MAX_VALUE;
        File audio = null;
        try {
            VoiceGain.apply(pcm);
            audio = writePcm(pcm);
            JSONObject request = request(audio, config.language);
            String voice = draft.voiceFor(sequence);
            if (voice != null) request.put(SttAsk.REQUEST_VOICES, new org.json.JSONArray().put(voice));
            JSONObject result = TaiManager.getInstance(appContext).speech().transcribe(request.toString(),
                SEGMENT_TIMEOUT_BASE_MS + SEGMENT_TIMEOUT_AUDIO_MULTIPLIER * ms);
            Failure failure = Failure.of(result);
            if (failure != null) {
                Logger.logWarn(LOG_TAG, "live words ended: " + failure.code + ": " + failure.message);
                return;
            }
            String text = VoiceTextSanitizer.clean(result.optString("text", ""));
            long took = System.nanoTime() - start;
            nextDraftAt = start + Math.max(DRAFT_EVERY_MS * 1_000_000L, 2 * took);
            if (text.isEmpty()) return;
            int settled = draft.heard(sequence, text, result.optString(SttAsk.RESPONSE_VOICE, null), ms);
            Logger.logDebug(LOG_TAG, "draft: segmentMs=" + ms + " transcribeMs=" + took / 1_000_000L
                + " textLength=" + text.length() + " settled=" + settled);
            String lead = missed.lead();
            mainHandler.post(() -> {
                if (!ended && !discardResults) host.onDraft(lead + text, lead.length() + settled);
            });
        } catch (IOException | JSONException | RuntimeException e) {
            Logger.logWarn(LOG_TAG, "live words ended: " + e.getMessage());
        } finally {
            if (audio != null) {
                //noinspection ResultOfMethodCallIgnored
                audio.delete();
            }
        }
    }

    /**
     * The same classification the activity is about to apply to {@code text} — a dropped
     * non-speech segment or ordinary text — purely so the log's "outcome" field matches what
     * actually happens to it.
     */
    @NonNull
    private String outcomeFor(@NonNull String text) {
        return VoiceTextSanitizer.clean(text).trim().isEmpty() ? "dropped" : OUTCOME_TEXT;
    }

    /**
     * One line per phrase: durations and the runtime's own timing breakdown when it sent one, the
     * transcript's length and what became of it — never the transcript itself.
     */
    private static void logPhrase(long segmentMs, long voicedMs, long transcribeMs,
                                  @Nullable JSONObject result, int textLength, @NonNull String outcome) {
        StringBuilder message = new StringBuilder("phrase: segmentMs=").append(segmentMs)
            .append(" voicedMs=").append(voicedMs)
            .append(" transcribeMs=").append(transcribeMs);
        JSONObject timings = result == null ? null : result.optJSONObject("timings");
        if (timings != null) {
            message.append(" melMs=").append(timings.optLong("melMs"))
                .append(" encodeMs=").append(timings.optLong("encodeMs"))
                .append(" decodeMs=").append(timings.optLong("decodeMs"))
                .append(" decodeSteps=").append(timings.optLong("decodeSteps"));
            if (timings.has("detectMs")) message.append(" detectMs=").append(timings.optLong("detectMs"));
        }
        if (result != null && result.has(WhisperLanguageDetection.RESPONSE_SOURCE)) {
            message.append(" language=").append(result.optString("language"))
                .append('/').append(result.optString(WhisperLanguageDetection.RESPONSE_SOURCE));
            if (result.has(WhisperLanguageDetection.RESPONSE_PROBABILITY)) {
                message.append(" heard=").append(result.optString(WhisperLanguageDetection.RESPONSE_DETECTED))
                    .append('@').append(result.optDouble(WhisperLanguageDetection.RESPONSE_PROBABILITY));
            }
        }
        message.append(" textLength=").append(textLength).append(" outcome=").append(outcome);
        Logger.logInfo(LOG_TAG, message.toString());
    }

    /** Little-endian PCM16 at 16 kHz mono under {@code cacheDir/tai-ipc}, the form the runtime reads raw. */
    @NonNull
    private File writePcm(@NonNull short[] pcm) throws IOException {
        File dir = new File(appContext.getCacheDir(), TaiManager.STT_IPC_DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
        File out = new File(dir, "stt-" + UUID.randomUUID() + ".pcm");
        ByteBuffer bytes = ByteBuffer.allocate(pcm.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        bytes.asShortBuffer().put(pcm);
        try (FileOutputStream stream = new FileOutputStream(out)) {
            stream.write(bytes.array());
        }
        return out;
    }

    /**
     * Debug builds keep each segment as captured (before {@link VoiceGain}) in
     * {@code cache/voice-debug/segment-N.pcm}, N cycling through 0–7, to replay it with
     * {@code tai transcribe} when a phrase comes out wrong.
     */
    private void keepForDebugging(int sequence, @NonNull short[] pcm) {
        File dir = new File(appContext.getCacheDir(), DEBUG_DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        ByteBuffer bytes = ByteBuffer.allocate(pcm.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        bytes.asShortBuffer().put(pcm);
        try (FileOutputStream stream = new FileOutputStream(new File(dir, "segment-" + (sequence % 8) + ".pcm"))) {
            stream.write(bytes.array());
        } catch (IOException e) {
            Logger.logWarn(LOG_TAG, "keeping the debug segment failed: " + e.getMessage());
        }
    }

    /**
     * Debug builds also keep the whole session's audio as the VAD sees it (after the lead-in
     * discard) in {@code cache/voice-debug/session-<yyyyMMdd-HHmmss>.pcm}, for
     * {@code VoiceReplayRig} to feed back through the same detector on a host machine. Streamed
     * from the capture thread through a small buffer, never held in memory as one array; {@code null}
     * when the file could not be opened, which the capture loop then simply does not record to.
     */
    @Nullable
    private OutputStream openSessionRecording() {
        File dir = new File(appContext.getCacheDir(), DEBUG_DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        String name = "session-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date()) + ".pcm";
        try {
            return new BufferedOutputStream(new FileOutputStream(new File(dir, name)));
        } catch (IOException e) {
            Logger.logWarn(LOG_TAG, "opening the session recording failed: " + e.getMessage());
            return null;
        }
    }

    /** {@code pcm[offset, offset + count)} as little-endian PCM16 bytes, straight to {@code out}. */
    private static void writePcmLittleEndian(@NonNull OutputStream out, @NonNull short[] pcm, int offset, int count) {
        try {
            byte[] bytes = new byte[count * 2];
            for (int i = 0; i < count; i++) {
                short sample = pcm[offset + i];
                bytes[i * 2] = (byte) sample;
                bytes[i * 2 + 1] = (byte) (sample >> 8);
            }
            out.write(bytes);
        } catch (IOException e) {
            Logger.logWarn(LOG_TAG, "writing the session recording failed: " + e.getMessage());
        }
    }

    /** Deletes every {@code session-*.pcm} beyond the {@link #MAX_SESSION_RECORDINGS} newest (by name, which sorts chronologically). */
    private void pruneOldSessionRecordings() {
        File dir = new File(appContext.getCacheDir(), DEBUG_DIR);
        File[] files = dir.listFiles((d, name) -> name.startsWith("session-") && name.endsWith(".pcm"));
        if (files == null || files.length <= MAX_SESSION_RECORDINGS) return;
        Arrays.sort(files, (a, b) -> b.getName().compareTo(a.getName()));
        for (int i = MAX_SESSION_RECORDINGS; i < files.length; i++) {
            //noinspection ResultOfMethodCallIgnored
            files[i].delete();
        }
    }

    private void fail(@NonNull Failure raw) {
        fail(raw, "");
    }

    /** Ends the dictation; {@code words} are the last that were heard, told before the reason. */
    private void fail(@NonNull Failure raw, @NonNull String words) {
        if (!failed.compareAndSet(false, true)) return;
        Logger.logWarn(LOG_TAG, "voice input failed: " + raw.code + ": " + raw.message);
        Failure failure = raw.forUser(appContext.getString(R.string.voice_input_runtime_closed));
        mainHandler.post(() -> {
            if (endReason == null) endReason = EndReason.FAILED;
            if (discardResults) return;
            if (!words.isEmpty()) {
                anyTranscript = true;
                host.onTranscript(words);
            }
            host.onFailure(failure.code, failure.message, anyTranscript);
        });
        stop(EndReason.FAILED);
    }

    // ------------------------------------------------------------------ main thread

    private void deliver(int sequence, @NonNull String text) {
        // The gap of a phrase that left no words shows at once, and joins the text with the next ones.
        String gap = failed.get() ? "" : missed.lead().trim();
        mainHandler.post(() -> {
            delivered++;
            List<String> ready = sequencer.offer(sequence, text);
            if (!discardResults && !ended) {
                host.onSegmentSettled();
                for (String item : ready) {
                    if (item.trim().isEmpty()) continue;
                    anyTranscript = true;
                    host.onTranscript(item);
                }
                if (config.liveWords || gapShown || !gap.isEmpty()) host.onDraft(gap, gap.length());
                gapShown = !gap.isEmpty();
            }
            maybeEnd();
        });
    }

    /** Ends once the microphone is released and every captured segment has come back. */
    private void maybeEnd() {
        if (ended || !stopRequested.get() || record != null) return;
        if (!discardResults && delivered < submitted.get()) return;
        ended = true;
        sttExecutor.shutdown();
        EndReason reason = endReason == null ? EndReason.FAILED : endReason;
        if (gapShown && !discardResults) host.onDraft("", 0);
        // No phrase came after the one that was missed to show that it was only the one, or none had words.
        Failure last = missed.toTell();
        if (last != null && !discardResults && failed.compareAndSet(false, true)) {
            reason = EndReason.FAILED;
            Failure said = last.forUser(appContext.getString(R.string.voice_input_runtime_closed));
            host.onFailure(said.code, said.message, anyTranscript);
        }
        Logger.logInfo(LOG_TAG, "session ended: " + reason + ", segments=" + submitted.get()
            + " delivered=" + delivered);
        // The activity going away is not something to chime about; every other end is.
        if (reason == EndReason.FAILED) feedback.onError();
        else if (reason != EndReason.DESTROYED) feedback.onStop();
        feedback.release();
        host.onEnded(reason);
    }

    private static float dbfs(float rms) {
        return rms <= 0f ? -100f : (float) (20.0 * Math.log10(rms));
    }

    /**
     * An error answer from the runtime, in either of its shapes: flat {@code {error, message}} or
     * OpenAI's nested one. Package-private so {@link LocalTaiVoiceTextPolisher} reads chat answers
     * the same way.
     */
    static final class Failure {
        final String code;
        final String message;
        /** Refused for what was asked, so the next phrase would be too. */
        final boolean lasting;

        Failure(@NonNull String code, @NonNull String message) {
            this(code, message, 0);
        }

        private Failure(@NonNull String code, @NonNull String message, int status) {
            this.code = code;
            this.message = message;
            // 408 timed out, 409 is another request in the way, 425 and 429 are "later".
            lasting = status >= 400 && status < 500 && status != 408 && status != 409 && status != 425 && status != 429;
        }

        @Nullable
        static Failure of(@Nullable JSONObject result) {
            if (result == null) return new Failure("stt_no_answer", "No answer from the speech runtime.");
            int status = result.optInt("_statusCode", 0);
            JSONObject nested = result.optJSONObject("error");
            if (nested != null) {
                return new Failure(nested.optString("code", "tai_error"), nested.optString("message", ""), status);
            }
            String flat = result.optString("error", "");
            if (!flat.isEmpty()) return new Failure(flat, result.optString("message", ""), status);
            if (status >= 400) return new Failure("http_" + status, result.optString("message", ""), status);
            return null;
        }

        /**
         * The failure as the user is told it. The runtime process dying under a phrase (the memory
         * watch ending a model load beside dictation, the system, a crash) reads as one short line
         * ({@code runtimeClosed}) rather than the client's paragraph about retries and accelerators;
         * the phrases already heard stay on the card, and the session ends as for any failure.
         */
        @NonNull
        Failure forUser(@NonNull String runtimeClosed) {
            return RUNTIME_CRASHED.equals(code) ? new Failure(code, runtimeClosed) : this;
        }
    }

    /** The client's code for a runtime process that died under a request ({@code TaiRuntimeServiceClient}). */
    static final String RUNTIME_CRASHED = "tai_runtime_crashed";
}
