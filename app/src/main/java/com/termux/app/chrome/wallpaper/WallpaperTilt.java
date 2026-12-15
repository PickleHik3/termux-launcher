package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.PowerManager;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.WallpaperTiltFilter;

/**
 * The one owner of Wallpaper tilt's sensor (ADR 0044). It only applies what
 * {@link com.termux.app.wall.WallpaperTiltRule} decides: {@link #start} registers the listener,
 * {@link #stop} lets it go, and nothing else registers it, so a leak has one place to look.
 *
 * <p>The sensor is the accelerometer: it is on every phone, costs the least of the motion
 * sensors, and gravity's direction is the tilt itself, with no drift to correct. Events come at
 * {@link SensorManager#SENSOR_DELAY_GAME} (about 50 Hz), the rate the offsets need to look
 * continuous on a 60 Hz display; the filter smooths them ({@link WallpaperTiltFilter}). An event
 * allocates nothing: the filter's answer goes straight to the {@link Sink}.</p>
 */
public final class WallpaperTilt implements SensorEventListener {

    /** Where the smoothed tilt goes; all on the main thread. */
    public interface Sink {
        /** The tilt, -1..1 each, after every event. */
        void onTilt(float x, float y);

        /** The tilt has been still: the sensor is let go and the picture rests. */
        void onStill();

        /** Time to ask the rule again (battery saver and the screen change without a lifecycle event). */
        void onRecheck();
    }

    /** Gravity, m/s2: the divisor that makes an axis a share of it. */
    private static final float GRAVITY = 9.80665f;
    /** How often a running sensor has the rule asked again, ms. */
    private static final long RECHECK_MS = 5000L;

    @Nullable private final SensorManager mManager;
    @Nullable private final Sensor mSensor;
    @Nullable private final PowerManager mPower;
    @NonNull private final Sink mSink;
    @NonNull private final WallpaperTiltFilter mFilter = new WallpaperTiltFilter();
    private boolean mRegistered;
    private long mLastRecheckMs;

    public WallpaperTilt(@NonNull Context context, @NonNull Sink sink) {
        Context app = context.getApplicationContext();
        mSink = sink;
        mManager = (SensorManager) app.getSystemService(Context.SENSOR_SERVICE);
        mSensor = mManager == null ? null : mManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        mPower = (PowerManager) app.getSystemService(Context.POWER_SERVICE);
    }

    /** Whether the phone has the sensor tilt reads; the switch is not shown without it. */
    public static boolean isAvailable(@NonNull Context context) {
        SensorManager manager = (SensorManager) context.getApplicationContext()
            .getSystemService(Context.SENSOR_SERVICE);
        return manager != null && manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null;
    }

    public boolean present() {
        return mSensor != null;
    }

    public boolean batterySaver() {
        return mPower != null && mPower.isPowerSaveMode();
    }

    public boolean screenOn() {
        return mPower == null || mPower.isInteractive();
    }

    public boolean registered() {
        return mRegistered;
    }

    /** Registers the listener; nothing when it is. The filter starts from where the phone is held. */
    public void start() {
        if (mRegistered || mManager == null || mSensor == null) return;
        mFilter.reset();
        mLastRecheckMs = SystemClock.uptimeMillis();
        mRegistered = mManager.registerListener(this, mSensor, SensorManager.SENSOR_DELAY_GAME);
    }

    /** Lets the listener go; nothing when it is not registered. */
    public void stop() {
        if (!mRegistered || mManager == null) return;
        mManager.unregisterListener(this);
        mRegistered = false;
        mFilter.reset();
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!mRegistered || event.values.length < 3) return;
        long now = SystemClock.uptimeMillis();
        // Portrait: x is the share of gravity across the screen, z the share through it (the top
        // edge leaning back or forward); y is held upright and carries no tilt.
        mFilter.update(event.values[0] / GRAVITY, event.values[2] / GRAVITY, now);
        mSink.onTilt(mFilter.x(), mFilter.y());
        if (mFilter.still(now)) {
            mSink.onStill();
        } else if (now - mLastRecheckMs >= RECHECK_MS) {
            mLastRecheckMs = now;
            mSink.onRecheck();
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
