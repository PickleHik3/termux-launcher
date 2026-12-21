package com.termux.app.memory;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.TaiResidentLog;
import com.termux.shared.logger.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * How much the launcher may hold and how far it lets go (ADR 0065): the one place the pixel
 * stores take their budgets from ({@link #budget}) and the one judge of memory pressure while the
 * launcher is in front ({@link #check}).
 *
 * <p>The {@link MemoryTier} is chosen once per process from the phone's RAM, a tier lower while a
 * low-memory kill of the launcher's own process is fresh ({@link LowMemoryKills}). Android 14 and
 * later send a foreground app no running-low warnings at all, so there the launcher reads the
 * phone's free memory itself at quiet moments (a place at rest, back in front) and
 * hands each change of {@link MemoryStep} to its {@link Steps}; trims and kills are logged, never
 * shown. Before Android 14 the running levels still arrive and the stores read them directly.</p>
 */
public final class MemoryBudget {

    /** Applies a step: let go as far as it says, or, at {@link MemoryStep#NONE}, take things back. */
    public interface Steps {
        @MainThread
        void onMemoryStep(@NonNull MemoryStep step);
    }

    private static final String LOG_TAG = "MemoryBudget";
    private static final String PREFS = "memory_budget";
    private static final String KEY_COUNTED_KILL_MS = "counted_low_memory_kill_ms";
    /** Readings at most this often: a binder call each, and the stores move no faster. */
    static final long MIN_CHECK_GAP_MS = 5_000L;
    /** The first SDK that sends a foreground app no running-low warning. */
    static final int SELF_JUDGED_SDK = 34;

    @Nullable private static MemoryBudget sInstance;

    /** Null only for the stand-in an unattached context gets, which reads nothing. */
    @Nullable private final Context mContext;
    @NonNull private final MemoryTier mTier;
    /** The tier the phone's RAM alone gives, before any step-down. */
    @NonNull private final MemoryTier mTierByRam;
    @Nullable private Steps mSteps;
    @NonNull private MemoryStep mStep = MemoryStep.NONE;
    private long mLastCheckMs = Long.MIN_VALUE / 2;

    /** A budget with nothing to read yet: the tier unknown RAM gives, the budgets as written. */
    private MemoryBudget() {
        mContext = null;
        mTier = MemoryTier.of(0L, false, false);
        mTierByRam = mTier;
    }

    private MemoryBudget(@NonNull Context app) {
        mContext = app;
        long killMs = countedKillMs(mContext);
        boolean steppedDown = LowMemoryKills.steppedDown(killMs, System.currentTimeMillis());
        long totalMem = 0L;
        boolean lowRam = false;
        ActivityManager am = (ActivityManager) mContext.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            try {
                am.getMemoryInfo(info);
                totalMem = info.totalMem;
                lowRam = am.isLowRamDevice();
            } catch (RuntimeException ignored) {
                // Unknown RAM keeps the budgets as written.
            }
        }
        mTier = MemoryTier.of(totalMem, lowRam, steppedDown);
        mTierByRam = MemoryTier.of(totalMem, lowRam, false);
        Logger.logInfo(LOG_TAG, "tier " + mTier + (steppedDown ? " (a tier lower after a low-memory kill at "
            + killMs + ")" : ""));
    }

    /**
     * The process's one budget; made on first use, which reads Android's exit records once. A
     * context not attached yet (an activity's field, read before onCreate) cannot make it: it gets
     * a stand-in at the budgets as written, and the first attached caller makes the real one. The
     * app makes it at start, so in the app a field reads the real one.
     */
    @NonNull
    public static synchronized MemoryBudget of(@NonNull Context context) {
        if (sInstance != null) return sInstance;
        Context app = applicationOf(context);
        if (app == null) return new MemoryBudget();
        sInstance = new MemoryBudget(app);
        return sInstance;
    }

    @Nullable
    private static Context applicationOf(@NonNull Context context) {
        try {
            return context.getApplicationContext();
        } catch (RuntimeException notAttached) {
            // A ContextWrapper with no base yet.
            return null;
        }
    }

    @NonNull
    public MemoryTier tier() {
        return mTier;
    }

    /** {@code bytes}, a store's budget as written, on this phone's tier. */
    public long budget(long bytes) {
        return mTier.budget(bytes);
    }

    /**
     * For a store that already sizes itself by the phone (the terminal's images, the icons): the
     * share of its own budget it keeps, below 1 only while a step-down is in force.
     */
    public float stepDownFactor() {
        return mTier.scale() / mTierByRam.scale();
    }

    /** Who applies the steps; null to stop. */
    @MainThread
    public void setSteps(@Nullable Steps steps) {
        mSteps = steps;
    }

    /** Stops {@code steps}, unless another window's have taken its place. */
    @MainThread
    public void dropSteps(@NonNull Steps steps) {
        if (mSteps == steps) mSteps = null;
    }

    /** The step in force. */
    @NonNull
    public MemoryStep step() {
        return mStep;
    }

    /**
     * Main thread, at a quiet moment: reads the phone's free memory and applies a change of step.
     * Only where Android sends no running-low warnings (14 and later), and at most once every
     * {@link #MIN_CHECK_GAP_MS} unless {@code force}.
     */
    @MainThread
    public void check(@NonNull String why, boolean force) {
        if (Build.VERSION.SDK_INT < SELF_JUDGED_SDK || mContext == null) return;
        long now = SystemClock.uptimeMillis();
        if (!force && now - mLastCheckMs < MIN_CHECK_GAP_MS) return;
        mLastCheckMs = now;
        ActivityManager am = (ActivityManager) mContext.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return;
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        try {
            am.getMemoryInfo(info);
        } catch (RuntimeException e) {
            return;
        }
        MemoryStep next = MemoryStepPolicy.next(mStep, info.availMem, info.threshold, info.lowMemory);
        if (next == mStep) return;
        Logger.logInfo(LOG_TAG, "step " + mStep + " -> " + next + " (" + why + ": "
            + (info.availMem >> 20) + " MB free, threshold " + (info.threshold >> 20) + " MB"
            + (info.lowMemory ? ", system low" : "") + ")");
        mStep = next;
        if (mSteps != null) mSteps.onMemoryStep(next);
    }

    /**
     * The window came back in front and took everything back on its own: the step in force is
     * forgotten, and the next {@link #check} lets go again if memory is still short.
     */
    @MainThread
    public void resumed() {
        mStep = MemoryStep.NONE;
    }

    /** The newest low-memory kill of the launcher's own process that counts; stored, so it outlives the records. */
    private static long countedKillMs(@NonNull Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long known = prefs.getLong(KEY_COUNTED_KILL_MS, 0L);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return known;
        String main = context.getPackageName();
        List<LowMemoryKills.Resident> residents = new ArrayList<>();
        for (long[] span : TaiResidentLog.read(context)) {
            residents.add(new LowMemoryKills.Resident(span[0], span[1]));
        }
        String runtime = main + ":tai_runtime";
        long newest = LowMemoryKills.newestCounted(exits(context), main, runtime, residents, known,
            isRunning(context, runtime));
        if (newest != known) {
            prefs.edit().putLong(KEY_COUNTED_KILL_MS, newest).apply();
            Logger.logInfo(LOG_TAG, "low-memory kill of the launcher at " + newest + " counted");
        }
        return newest;
    }

    /** Whether this app's process {@code processName} is running now; false when it cannot be told. */
    private static boolean isRunning(@NonNull Context context, @NonNull String processName) {
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return false;
        try {
            List<ActivityManager.RunningAppProcessInfo> running = am.getRunningAppProcesses();
            if (running == null) return false;
            for (ActivityManager.RunningAppProcessInfo info : running) {
                if (processName.equals(info.processName)) return true;
            }
        } catch (RuntimeException ignored) {
            // Unknown: the span's own end decides.
        }
        return false;
    }

    @NonNull
    private static List<LowMemoryKills.Exit> exits(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return Collections.emptyList();
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return Collections.emptyList();
        List<ApplicationExitInfo> infos;
        try {
            infos = am.getHistoricalProcessExitReasons(context.getPackageName(), 0, 0);
        } catch (RuntimeException e) {
            return Collections.emptyList();
        }
        if (infos == null) return Collections.emptyList();
        List<LowMemoryKills.Exit> exits = new ArrayList<>(infos.size());
        for (ApplicationExitInfo info : infos) {
            String process = info.getProcessName();
            if (process == null) continue;
            exits.add(new LowMemoryKills.Exit(process, info.getReason(), info.getTimestamp()));
        }
        return exits;
    }
}
