package com.termux.app.assistant;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.os.PowerManager;
import android.os.Process;
import android.util.Log;

import androidx.annotation.NonNull;

import java.util.concurrent.TimeUnit;

/**
 * Once a day, while the phone charges and nobody uses it, what the tools printed long ago is let go
 * ({@link AssistantEngine#cleanUp}). There is such a job only where the user lets it go: an install that keeps
 * everything has none.
 */
public final class AssistantCleanUp extends JobService {
    private static final int ID = 0x7a17;

    private volatile boolean stopped;

    /** Has the job there, or not there, for {@code keepDays} ({@link AssistantChatStore#keepDays}). */
    static void plan(@NonNull Context context, int keepDays) {
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        if (jobs == null) return;
        boolean there = jobs.getPendingJob(ID) != null;
        if (keepDays == 0) {
            if (there) jobs.cancel(ID);
        } else if (!there) {
            jobs.schedule(new JobInfo.Builder(ID, new ComponentName(context, AssistantCleanUp.class))
                .setPeriodic(TimeUnit.DAYS.toMillis(1)).setRequiresCharging(true).setRequiresDeviceIdle(true)
                .setPersisted(true).build());
        }
    }

    @Override
    public boolean onStartJob(JobParameters job) {
        PowerManager power = getSystemService(PowerManager.class);
        // Battery Saver can be kept on over a charger, and a phone that charges fast gets hot: tomorrow will do.
        if (power != null && (power.isPowerSaveMode() || Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            && power.getCurrentThermalStatus() >= PowerManager.THERMAL_STATUS_MODERATE)) return false;
        stopped = false;
        Thread thread = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            try {
                AssistantEngine.getInstance(this).cleanUp(() -> stopped);
            } catch (RuntimeException e) {
                // A phone with no room left cannot write: this process is the home screen's, and tomorrow will do.
                Log.w("AssistantCleanUp", "Not done today: " + e.getMessage());
            } finally {
                jobFinished(job, false);
            }
        }, "assistant-clean-up");
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    /** The phone is in use again. What is left is done tomorrow. */
    @Override
    public boolean onStopJob(JobParameters job) {
        stopped = true;
        return false;
    }
}
