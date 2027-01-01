package com.termux.app.terminal.inappkeyboard.voice;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;

/**
 * Streaming VAD over 30 ms frames of 16 kHz mono PCM16. Whether a frame is speech comes from
 * Silero VAD v5 when a {@link SileroVoiceDecider} is given (the voice key's normal case, see
 * {@code project-docs/reference/voice-ai/voice-vad-eval-2026-09-27.md}), and from frame energy otherwise; the
 * energy decision is also where a session lands if the model fails to load or fails mid-stream.
 * Everything else below — pre-roll, pause close, minimum voiced time, window cut, silence timeout —
 * is the same for both, and the energy level and noise floor are always measured, because the
 * level meter and the quietest-frame window cut use them whichever decision is in charge.
 *
 * <p>The energy decision is the live counterpart of the
 * runtime's offline {@code WhisperSegmenter}, with the same constants. It turns the microphone
 * stream into the segments the Whisper graph decodes:
 * <ul>
 *   <li>speech starts when a frame's RMS is {@link #VOICE_OVER_FLOOR} (9 dB) over an adaptive
 *       noise floor and carries on while frames stay {@link #HOLD_OVER_FLOOR} (6 dB) over it, so
 *       the quiet ends of words spoken far from the mic still count; the segment keeps {@link #PAD_MS} of audio before that onset (a pre-roll ring)
 *       and {@link #PAD_MS} after the last voiced frame — tightly cut single words hallucinate;</li>
 *   <li>a pause of {@code pauseMs} without a voiced frame closes the segment;</li>
 *   <li>a segment with less than {@link VoiceMicSensitivity#minVoicedMs} of voiced frames (the
 *       "Mic sensitivity" setting's) is dropped, never sent — a 0.1 s
 *       remainder produced invented text on both models;</li>
 *   <li>a segment that reaches the graph's window is cut at the quietest frame of its last second
 *       and the rest carries on as the next segment;</li>
 *   <li>{@code sessionSilenceMs} without speech tells the listener the session should end — the
 *       keyboard's "Silence auto-stop" setting, or never, for "Until tap".</li>
 * </ul>
 * The noise floor is the {@link #FLOOR_PERCENTILE}th-percentile frame RMS over the last
 * {@link #FLOOR_WINDOW_MS} of <em>every</em> frame, as the runtime's {@code WhisperSegmenter} measures
 * a piece, capped at {@link #NOISE_FLOOR_CAP} so continuous speech is never taken for noise. It
 * used to follow only non-voiced frames, dropping at once and rising slowly: on pong one quiet
 * frame at mic-open pinned it at −75 dBFS under a −62 dBFS TV, every frame after that counted as
 * speech, so the floor never saw a frame to rise on and pauses never closed a segment.
 *
 * <p>Silero is shown each frame lifted by {@link VoiceMicSensitivity#sileroGain} for the current
 * noise floor, because its probability sinks with the absolute level and quiet speech on a phone
 * without AGC sits under its onset; nothing else sees the lifted copy. Everything runs on the
 * thread that feeds it; the listener is called on that same thread.
 */
public final class VoiceActivityDetector {

    public static final int SAMPLE_RATE = 16_000;
    public static final int FRAME_MS = 30;
    public static final int FRAME_SAMPLES = SAMPLE_RATE * FRAME_MS / 1000;
    public static final int PAD_MS = 300;
    /** A session silence that never ends the session: it waits for a tap (or another end cause). */
    public static final int UNTIL_TAP = 0;
    /** 9 dB over the floor, as a linear RMS ratio: what opens a segment. */
    static final float VOICE_OVER_FLOOR = 2.8f;
    /** 6 dB over the floor: what keeps an open segment voiced. Room noise on pong sits 3–5 dB over it. */
    static final float HOLD_OVER_FLOOR = 2.0f;
    /**
     * About −70 dBFS: nothing below this is ever voiced. pong's bottom mic on
     * {@code VOICE_RECOGNITION} (no AGC) puts speech from arm's length at a −52 dBFS peak over a
     * −65 dBFS room, so the old −54 dBFS floor kept whole words out.
     */
    static final float ABSOLUTE_FLOOR = 0.0003f;
    /** About −34 dBFS: a noise floor above this is speech being mistaken for noise. */
    static final float NOISE_FLOOR_CAP = 0.02f;
    /** How much recent audio the noise floor is measured over. */
    static final int FLOOR_WINDOW_MS = 5_000;
    /**
     * The floor is this percentile of the window's frame RMS: the room between words. At 20 over
     * 3 s, a sentence spoken for several seconds on pong lifted the floor from −62 to −55 dBFS and
     * its quieter words fell out of the segment; 10 over 5 s stays on the gaps between words.
     */
    static final int FLOOR_PERCENTILE = 10;
    /**
     * Voice decisions and the floor use the RMS averaged (in energy) over this many frames. A fan
     * on pong swung 11 dB frame to frame and its peaks crossed the 9 dB onset; averaging 90 ms
     * narrows that by ~5 dB while a syllable (~200 ms) keeps its level.
     */
    static final int SMOOTH_FRAMES = 3;
    /**
     * Frames needed before the floor means anything; until then nothing is voiced by energy. The
     * Silero decision has no such warm-up, which is why it does not clip a word spoken at once.
     */
    private static final int FLOOR_MIN_FRAMES = 8;
    /** The window cut is searched for within the last second of the segment. */
    private static final int CUT_SEARCH_FRAMES = 1000 / FRAME_MS;

    public interface Listener {
        /**
         * Every frame: its RMS in [0, 1], whether it counted as speech, and the adaptive noise
         * floor at that moment (for a level meter measured from the floor, not an absolute scale).
         */
        void onLevel(float rms, boolean voiced, float noiseFloor);

        /**
         * A closed segment, padding included, at least {@link VoiceMicSensitivity#minVoicedMs} of it voiced;
         * {@code voicedFrames} is how many of its frames counted as speech, for the per-phrase log.
         */
        void onSegment(@NonNull short[] pcm, int voicedFrames);

        /** {@code sessionSilenceMs} have passed since the last voiced frame (or since the start). */
        void onSilenceTimeout();
    }

    private final Listener listener;
    private final int pauseFrames;
    private final int padFrames = PAD_MS / FRAME_MS;
    private final int minVoicedFrames;
    /** How far Silero's copy of a frame is lifted, and how much voiced time a segment needs. */
    private final VoiceMicSensitivity sensitivity;
    /** Rounded up so the timeout is never early; {@link Integer#MAX_VALUE} disables it ("Until tap"). */
    private final int silenceTimeoutFrames;
    private final int maxSegmentFrames;
    /** Silero's voiced decision, or null for energy only; ignored once it has {@link SileroVoiceDecider#failed()}. */
    @Nullable private final SileroVoiceDecider speech;

    /** Frames not yet emitted: the pre-roll ring while idle, the whole segment while in speech. */
    private final ArrayList<short[]> frames = new ArrayList<>();
    private final ArrayList<Boolean> voicedFlags = new ArrayList<>();
    private final ArrayList<Float> frameLevels = new ArrayList<>();
    private final short[] partial = new short[FRAME_SAMPLES];
    private int partialFill;

    private boolean inSpeech;
    private int voicedFrames;
    private int lastVoicedIndex = -1;
    /** Frames since the last voiced one, or since the start; counts across segment boundaries. */
    private int silentFrames;
    private boolean silenceTimeoutFired;
    private float noiseFloor = NOISE_FLOOR_CAP;
    /** The last {@link #FLOOR_WINDOW_MS} of frame RMS, a ring; {@link #floorSorted} is its sort buffer. */
    private final float[] floorWindow = new float[FLOOR_WINDOW_MS / FRAME_MS];
    private final float[] floorSorted = new float[FLOOR_WINDOW_MS / FRAME_MS];
    private int floorCount;
    private int floorNext;
    /** The last {@link #SMOOTH_FRAMES} frame energies (RMS squared), a ring. */
    private final float[] recentEnergy = new float[SMOOTH_FRAMES];
    private int recentCount;
    private int recentNext;

    /**
     * @param pauseMs         silence that closes a segment (400–1200 ms from settings)
     * @param windowSeconds   the graph's window; segments are cut {@code 2 × PAD_MS} short of it so
     *                        the runtime's own padding never pushes speech past the window
     * @param sessionSilenceMs how long without speech ends the session ("Silence auto-stop" from
     *                        settings); {@link #UNTIL_TAP} (0) or lower disables
     *                        the timeout — the session then only ends on a tap or another cause
     */
    public VoiceActivityDetector(@NonNull Listener listener, int pauseMs, int windowSeconds,
                                 int sessionSilenceMs) {
        this(listener, pauseMs, windowSeconds, sessionSilenceMs, null);
    }

    /**
     * As {@link #VoiceActivityDetector(Listener, int, int, int)}, with {@code speech} deciding which
     * frames are voiced; null keeps the energy decision. The detector does not close it.
     */
    public VoiceActivityDetector(@NonNull Listener listener, int pauseMs, int windowSeconds,
                                 int sessionSilenceMs, @Nullable SileroVoiceDecider speech) {
        this(listener, pauseMs, windowSeconds, sessionSilenceMs, speech, VoiceMicSensitivity.NORMAL);
    }

    /** As the five-argument constructor, at the given "Mic sensitivity". */
    public VoiceActivityDetector(@NonNull Listener listener, int pauseMs, int windowSeconds,
                                 int sessionSilenceMs, @Nullable SileroVoiceDecider speech,
                                 @NonNull VoiceMicSensitivity sensitivity) {
        this.listener = listener;
        this.speech = speech;
        this.sensitivity = sensitivity;
        this.minVoicedFrames = Math.max(1, sensitivity.minVoicedMs / FRAME_MS);
        this.pauseFrames = Math.max(1, pauseMs / FRAME_MS);
        int windowFrames = Math.max(2, windowSeconds) * 1000 / FRAME_MS;
        this.maxSegmentFrames = Math.max(CUT_SEARCH_FRAMES + 1, windowFrames - 2 * padFrames);
        this.silenceTimeoutFrames = sessionSilenceMs <= UNTIL_TAP
            ? Integer.MAX_VALUE : (sessionSilenceMs + FRAME_MS - 1) / FRAME_MS;
    }

    /** Feeds {@code count} samples of {@code pcm}; whole 30 ms frames are processed as they complete. */
    public void feed(@NonNull short[] pcm, int count) {
        feed(pcm, 0, count);
    }

    /** As {@link #feed(short[], int)}, from {@code offset} — the capture loop skips a discarded lead-in this way. */
    public void feed(@NonNull short[] pcm, int offset, int count) {
        int end = offset + count;
        while (offset < end) {
            int take = Math.min(FRAME_SAMPLES - partialFill, end - offset);
            System.arraycopy(pcm, offset, partial, partialFill, take);
            partialFill += take;
            offset += take;
            if (partialFill == FRAME_SAMPLES) {
                processFrame(partial.clone());
                partialFill = 0;
            }
        }
    }

    /** Closes whatever is in progress; a voiced-enough segment is still delivered. */
    public void finish() {
        if (inSpeech) closeSegment();
    }

    /** The segment still being spoken, up to now, or null when none is (or too little of it is voiced to be one). */
    @Nullable
    short[] openSegment() {
        return inSpeech && voicedFrames >= minVoicedFrames ? concat(0, frames.size()) : null;
    }

    /** Whether frames are currently judged by Silero rather than by energy. */
    boolean decidesBySilero() {
        return speech != null && !speech.failed();
    }

    private void processFrame(@NonNull short[] frame) {
        float rms = rms(frame);
        float smoothed = smooth(rms);
        updateNoiseFloor(smoothed);
        boolean voiced = false;
        boolean bySilero = decidesBySilero();
        if (bySilero) {
            voiced = speech.decide(frame, inSpeech, sensitivity.sileroGain(noiseFloor));
            // A model that has just thrown decides nothing; this frame falls to energy like the rest.
            bySilero = !speech.failed();
        }
        if (!bySilero) {
            float overFloor = inSpeech ? HOLD_OVER_FLOOR : VOICE_OVER_FLOOR;
            voiced = floorCount >= FLOOR_MIN_FRAMES
                && smoothed > Math.max(noiseFloor * overFloor, ABSOLUTE_FLOOR);
        }
        listener.onLevel(rms, voiced, noiseFloor);
        frames.add(frame);
        voicedFlags.add(voiced);
        frameLevels.add(rms);
        if (!inSpeech) {
            if (voiced) {
                inSpeech = true;
                voicedFrames = 1;
                lastVoicedIndex = frames.size() - 1;
                silentFrames = 0;
                silenceTimeoutFired = false;
                return;
            }
            trimToPreRoll();
            silentFrames++;
            if (silentFrames >= silenceTimeoutFrames && !silenceTimeoutFired) {
                silenceTimeoutFired = true;
                listener.onSilenceTimeout();
            }
            return;
        }
        if (voiced) {
            voicedFrames++;
            lastVoicedIndex = frames.size() - 1;
            silentFrames = 0;
        } else {
            silentFrames++;
        }
        if (silentFrames >= pauseFrames) {
            closeSegment();
        } else if (frames.size() >= maxSegmentFrames) {
            cutAtQuietestRecentFrame();
        }
    }

    /** Emits the segment up to {@link #PAD_MS} after its last voiced frame and goes back to idle. */
    private void closeSegment() {
        int end = Math.min(frames.size(), lastVoicedIndex + 1 + padFrames);
        if (voicedFrames >= minVoicedFrames) listener.onSegment(concat(0, end), voicedFrames);
        dropFrames(end);
        inSpeech = false;
        voicedFrames = 0;
        lastVoicedIndex = -1;
        trimToPreRoll();
    }

    /**
     * The segment has reached the window: it is cut at the quietest frame of its last second and
     * the remainder continues as the next segment, still in speech.
     */
    private void cutAtQuietestRecentFrame() {
        int size = frames.size();
        int from = Math.max(1, size - CUT_SEARCH_FRAMES);
        int cut = from;
        float quietest = Float.MAX_VALUE;
        for (int i = from; i < size; i++) {
            if (frameLevels.get(i) < quietest) {
                quietest = frameLevels.get(i);
                cut = i;
            }
        }
        int voicedBefore = 0;
        for (int i = 0; i < cut; i++) {
            if (voicedFlags.get(i)) voicedBefore++;
        }
        if (voicedBefore >= minVoicedFrames) listener.onSegment(concat(0, cut), voicedBefore);
        dropFrames(cut);
        voicedFrames = 0;
        lastVoicedIndex = -1;
        for (int i = 0; i < frames.size(); i++) {
            if (voicedFlags.get(i)) {
                voicedFrames++;
                lastVoicedIndex = i;
            }
        }
        if (lastVoicedIndex < 0) {
            // The tail was all quiet: it is the pre-roll of whatever comes next.
            inSpeech = false;
            trimToPreRoll();
        }
    }

    /** {@code rms} folded into the running {@link #SMOOTH_FRAMES}-frame energy average, as an RMS. */
    private float smooth(float rms) {
        recentEnergy[recentNext] = rms * rms;
        recentNext = (recentNext + 1) % recentEnergy.length;
        if (recentCount < recentEnergy.length) recentCount++;
        float sum = 0f;
        for (int i = 0; i < recentCount; i++) sum += recentEnergy[i];
        return (float) Math.sqrt(sum / recentCount);
    }

    private void updateNoiseFloor(float rms) {
        floorWindow[floorNext] = rms;
        floorNext = (floorNext + 1) % floorWindow.length;
        if (floorCount < floorWindow.length) floorCount++;
        System.arraycopy(floorWindow, 0, floorSorted, 0, floorCount);
        Arrays.sort(floorSorted, 0, floorCount);
        noiseFloor = Math.min(NOISE_FLOOR_CAP, floorSorted[(floorCount - 1) * FLOOR_PERCENTILE / 100]);
    }

    private void trimToPreRoll() {
        int excess = frames.size() - padFrames;
        if (excess > 0) dropFrames(excess);
    }

    private void dropFrames(int count) {
        frames.subList(0, count).clear();
        voicedFlags.subList(0, count).clear();
        frameLevels.subList(0, count).clear();
    }

    @NonNull
    private short[] concat(int from, int to) {
        short[] out = new short[(to - from) * FRAME_SAMPLES];
        for (int i = from; i < to; i++) {
            System.arraycopy(frames.get(i), 0, out, (i - from) * FRAME_SAMPLES, FRAME_SAMPLES);
        }
        return out;
    }

    /** RMS of one frame in [0, 1]. */
    static float rms(@NonNull short[] frame) {
        double energy = 0.0;
        for (short sample : frame) {
            double value = sample / 32768.0;
            energy += value * value;
        }
        return (float) Math.sqrt(energy / frame.length);
    }
}
