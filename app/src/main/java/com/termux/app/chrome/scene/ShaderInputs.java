package com.termux.app.chrome.scene;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.WallShaderView;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * The values a frame hands the shader, filled on the scene thread and read by {@link GlShader}.
 * Every array is allocated once; a frame only writes into them.
 *
 * <p>The clock ({@link #advance}) runs only while frames are drawn: a step longer than
 * {@link #MAX_STEP_MS} (the layer was covered, the screen was off, a hold) counts as that cap, so
 * the shader continues where it paused instead of jumping (spec decision 5), and {@link #pause}
 * makes the next step add nothing at all.</p>
 */
public final class ShaderInputs {

    /** The longest wall step the clock takes in one frame. */
    public static final long MAX_STEP_MS = 100L;
    private static final long NONE = Long.MIN_VALUE;

    /** Render size in pixels. */
    public int width, height;
    /** Seconds of shader time, and the last step. */
    public double timeSec;
    public float deltaSec;
    public int frame;
    public float frameRate;
    /** iMouse (render px, y up), touch (ShaderEditor), date (year, month from 0, day, seconds since midnight). */
    @NonNull public final float[] mouse = new float[4];
    @NonNull public final float[] touch = new float[2];
    @NonNull public final float[] date = new float[4];
    /** ShaderEditor's pointers: (x, y, size) per pointer, at most {@link ShaderPrelude#MAX_POINTERS}. */
    @NonNull public final float[] pointers = new float[ShaderPrelude.MAX_POINTERS * 3];
    public int pointerCount;
    @NonNull public final float[] offset = new float[2];
    /** tlViewOffset: the view's offset from the home view in screens (x, y). */
    @NonNull public final float[] viewOffset = new float[2];
    /** tlPhotoHome: the home view in the photo's texture space (u0, v0, u1, v1); the whole photo until set. */
    @NonNull public final float[] photoHome = {0f, 0f, 1f, 1f};
    private final float[] mHomeScratch = new float[4];
    private int mHomePhotoW = -1, mHomePhotoH, mHomeTargetW, mHomeTargetH;
    public float pageOffset, battery = 1f, keyboard, dark;
    /** tlTouchAge: seconds since the finger lifted; 0 while down; {@link SceneTouch#AGE_BEFORE_TOUCH} before a touch. */
    public float touchAge = SceneTouch.AGE_BEFORE_TOUCH;
    /** tlColor0..2: accent, surface, on-surface, three floats each. */
    @NonNull public final float[] colors = new float[9];
    /** {@code tlIntensity}, 0..1. */
    public float intensity = ShaderKnobs.INTENSITY_DEFAULT;
    /** The own knobs' values, in {@link ShaderParams#parse} order. */
    @NonNull public final float[] params = new float[ShaderParams.MAX];
    /** iChannelResolution: (w, h, 1) per channel, zero for an empty one. */
    @NonNull public final float[] channelResolution = new float[ShaderPrelude.CHANNELS * 3];
    /** The video passthrough's texture transform (a SurfaceTexture's matrix), column-major; identity until a frame. */
    @NonNull public final float[] texMatrix = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

    private long mLastMs = NONE;
    @NonNull private final Calendar mCalendar = Calendar.getInstance();
    private long mDateAtMs = NONE;

    /**
     * The knobs as the shader sees them, after the Look has set the colours: Intensity, the own
     * knobs' values (each held to its range, its declared default when unset) and, when the user
     * picked their own, the three colours. The live layer and the still both call this, so the
     * phone's wallpaper shows the scene as the launcher does.
     */
    public void applyKnobs(@NonNull ShaderKnobs knobs, @NonNull java.util.List<ShaderParams.Param> declared) {
        intensity = knobs.intensity;
        for (int i = 0; i < params.length; i++) {
            ShaderParams.Param p = i < declared.size() ? declared.get(i) : null;
            params[i] = p == null ? 0f : p.clamp(knobs.param(p.name, p.def));
        }
        if (!knobs.followsLook()) {
            for (int c = 0; c < 3; c++) setColor(c, knobs.color(c));
        }
    }

    /** Steps the clock to {@code nowMs} at full rate; returns the step in seconds. */
    public float advance(long nowMs) {
        return advance(nowMs, 1f);
    }

    /**
     * Steps the clock to {@code nowMs}, adding {@code rate} of the wall step (0 up to
     * {@link ShaderKnobs#SPEED_MAX}): the wake's ease ({@link SceneWake#clockRate}) slows {@code iTime}
     * to a stop instead of cutting it, and the scene's Speed scales it. Returns
     * the step added, in seconds; {@link #frameRate} follows the wall step, as frames are drawn.
     */
    public float advance(long nowMs, float rate) {
        long step = step(mLastMs, nowMs);
        mLastMs = nowMs;
        float r = Math.max(0f, Math.min(ShaderKnobs.SPEED_MAX, rate));
        timeSec += step * (double) r / 1000.0;
        deltaSec = step * r / 1000f;
        if (step > 0L) {
            float fps = 1000f / step;
            frameRate = frameRate <= 0f ? fps : frameRate * 0.9f + fps * 0.1f;
        }
        return deltaSec;
    }

    /** The next {@link #advance} adds nothing: the clock stops while nothing is drawn. */
    public void pause() {
        mLastMs = NONE;
    }

    /** The wall step a frame adds: nothing after a pause or backwards, at most {@link #MAX_STEP_MS}. */
    static long step(long lastMs, long nowMs) {
        if (lastMs == NONE || nowMs <= lastMs) return 0L;
        return Math.min(MAX_STEP_MS, nowMs - lastMs);
    }

    /** Fills {@link #date} for wall time {@code epochMs}, re-read at most once a second. */
    public void setDate(long epochMs) {
        if (mDateAtMs != NONE && epochMs >= mDateAtMs && epochMs - mDateAtMs < 1000L) {
            date[3] += (epochMs - mDateAtMs) / 1000f;
            mDateAtMs = epochMs;
            return;
        }
        mDateAtMs = epochMs;
        fillDate(mCalendar, epochMs, date);
    }

    /** Shadertoy's and ShaderEditor's {@code iDate}/{@code date}: year, month from 0, day, seconds since midnight. */
    static void fillDate(@NonNull Calendar calendar, long epochMs, @NonNull float[] out) {
        calendar.setTimeZone(TimeZone.getDefault());
        calendar.setTimeInMillis(epochMs);
        out[0] = calendar.get(Calendar.YEAR);
        out[1] = calendar.get(Calendar.MONTH);
        out[2] = calendar.get(Calendar.DAY_OF_MONTH);
        out[3] = calendar.get(Calendar.HOUR_OF_DAY) * 3600f + calendar.get(Calendar.MINUTE) * 60f
            + calendar.get(Calendar.SECOND) + calendar.get(Calendar.MILLISECOND) / 1000f;
    }

    /**
     * Settles {@link #photoHome} for a photo of {@code photoW x photoH} on a {@code targetW x
     * targetH} screen; it is recomputed only when one of the sizes changed. {@code fractions} is
     * the home view of the photo's framing record, or null for the centre cover.
     */
    public void settlePhotoHome(@Nullable float[] fractions, int photoW, int photoH, int targetW,
                                int targetH) {
        if (photoW == mHomePhotoW && photoH == mHomePhotoH && targetW == mHomeTargetW
            && targetH == mHomeTargetH) {
            return;
        }
        mHomePhotoW = photoW;
        mHomePhotoH = photoH;
        mHomeTargetW = targetW;
        mHomeTargetH = targetH;
        WallShaderView.photoHomeInto(fractions, photoW, photoH, targetW, targetH, mHomeScratch, photoHome);
    }

    /** Sets tlColor{@code index} from an ARGB colour int, sRGB 0..1. */
    public void setColor(int index, int argb) {
        colors[index * 3] = ((argb >> 16) & 0xff) / 255f;
        colors[index * 3 + 1] = ((argb >> 8) & 0xff) / 255f;
        colors[index * 3 + 2] = (argb & 0xff) / 255f;
    }
}
