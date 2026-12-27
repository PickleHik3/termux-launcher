package com.termux.app.controlbar;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.audiofx.Visualizer;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.logger.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * The sound as {@link MediaBars#COUNT} levels, for whatever draws them as bars: one capture of the
 * output mix (a {@link Visualizer} on session 0, which hears Android players and the Linux sound
 * server's output alike), however many listen. It runs while something listens and {@link #LINGER_MS}
 * longer, so bars that take over from others (the Now playing card from its item) find it running:
 * a second capture started as the first is let go hears nothing. Main thread only.
 */
final class SoundLevels {

    /** Hears the levels each time they moved, 0 (at rest) to 1. */
    interface Listener {
        void onLevels(@NonNull float[] levels);
    }

    private static final String LOG_TAG = "SoundLevels";
    /** The capture size asked for; clamped into what the device offers. */
    private static final int CAPTURE_SIZE = 1024;
    /** The smallest change of a level worth a repaint. */
    private static final float STILL = 0.004f;
    /** How long the capture runs on after the last listener left. */
    private static final long LINGER_MS = 600L;

    private static final SoundLevels INSTANCE = new SoundLevels();

    @NonNull private final List<Listener> mListeners = new ArrayList<>(2);
    private final float[] mTarget = new float[MediaBars.COUNT];
    private final float[] mShown = new float[MediaBars.COUNT];
    private final MediaBars.Range mRange = new MediaBars.Range();
    @NonNull private final Handler mMain = new Handler(Looper.getMainLooper());
    @NonNull private final Runnable mRelease = this::release;
    @Nullable private Visualizer mVisualizer;
    private boolean mLazy;

    private final Visualizer.OnDataCaptureListener mCapture = new Visualizer.OnDataCaptureListener() {
        @Override public void onWaveFormDataCapture(Visualizer visualizer, byte[] waveform, int samplingRate) {}

        @Override public void onFftDataCapture(Visualizer visualizer, byte[] fft, int samplingRate) {
            if (visualizer == mVisualizer && fft != null) onCapture(fft);
        }
    };

    private SoundLevels() {}

    /**
     * {@code listener} hears the levels from now on; asked again it only tries once more where the
     * capture could not start. In {@code lazy} mode the sound is read less often. With no microphone
     * permission, or where the device refuses, nothing is heard: this never asks.
     */
    static void listen(@NonNull Context context, @NonNull Listener listener, boolean lazy) {
        INSTANCE.add(context, listener, lazy);
    }

    static void stop(@NonNull Listener listener) {
        INSTANCE.remove(listener);
    }

    @androidx.annotation.VisibleForTesting
    static boolean isHeard() {
        return !INSTANCE.mListeners.isEmpty();
    }

    /** Whether the user lets the launcher hear the sound, which Android files under the microphone. */
    static boolean allowed(@NonNull Context context) {
        return context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void add(@NonNull Context context, @NonNull Listener listener, boolean lazy) {
        if (!mListeners.contains(listener)) mListeners.add(listener);
        mMain.removeCallbacks(mRelease);
        if (mVisualizer != null && lazy != mLazy) release();
        mLazy = lazy;
        if (mVisualizer == null) start(context);
    }

    private void remove(@NonNull Listener listener) {
        if (!mListeners.remove(listener) || !mListeners.isEmpty() || mVisualizer == null) return;
        mMain.removeCallbacks(mRelease);
        mMain.postDelayed(mRelease, LINGER_MS);
    }

    private void start(@NonNull Context context) {
        if (!allowed(context)) return;
        Visualizer visualizer = null;
        try {
            visualizer = new Visualizer(0);
            int[] range = Visualizer.getCaptureSizeRange();
            visualizer.setCaptureSize(Math.max(range[0], Math.min(range[1], CAPTURE_SIZE)));
            int rate = MediaBars.captureRateMilliHz(mLazy, Visualizer.getMaxCaptureRate());
            if (visualizer.setDataCaptureListener(mCapture, rate, false, true) != Visualizer.SUCCESS
                || visualizer.setEnabled(true) != Visualizer.SUCCESS) {
                visualizer.release();
                return;
            }
            mVisualizer = visualizer;
        } catch (Throwable throwable) {
            // Some devices refuse the output mix: the bars stay flat.
            Logger.logWarn(LOG_TAG, "No capture of the output: " + throwable.getMessage());
            if (visualizer != null) {
                try {
                    visualizer.release();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private void release() {
        mMain.removeCallbacks(mRelease);
        Visualizer visualizer = mVisualizer;
        mVisualizer = null;
        if (visualizer != null) {
            try {
                visualizer.setEnabled(false);
            } catch (Throwable ignored) {
            }
            try {
                visualizer.release();
            } catch (Throwable ignored) {
            }
        }
        mRange.reset();
        java.util.Arrays.fill(mShown, 0f);
    }

    private void onCapture(@NonNull byte[] fft) {
        MediaBars.levels(fft, fft.length, mTarget);
        mRange.spread(mTarget);
        boolean moved = false;
        for (int i = 0; i < mShown.length; i++) {
            float next = MediaBars.ease(mShown[i], mTarget[i]);
            if (Math.abs(next - mShown[i]) > STILL) moved = true;
            mShown[i] = next < STILL ? 0f : next;
        }
        if (!moved) return;
        for (int i = mListeners.size() - 1; i >= 0; i--) mListeners.get(i).onLevels(mShown);
    }
}
