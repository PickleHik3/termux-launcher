package com.termux.app.setup;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.ai.AiModelDownloads;
import com.termux.ai.FreeAssistantProviders;
import com.termux.ai.TaiRemoteSettings;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.x11.GuiAppsSetupGuide;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.Collections;

/**
 * Starts what the flow's picks ask for, once it has finished. It calls the routes the app already
 * has: the settings, the install screen's runner for Linux apps, and the Model Centre's downloads. Each step stands alone: one that fails is
 * logged and the rest go on, so a pick can never take the start-up down.
 */
final class FirstLaunchJobs {

    private static final String LOG_TAG = "FirstLaunchJobs";
    private FirstLaunchJobs() {}

    /**
     * Writes the picks that are settings and starts the downloads and installs the rest need.
     * Main thread, once. Opens nothing and waits for nothing; everything slow runs on the
     * install runner or a worker, and one that needs a network waits for it.
     */
    static void start(@NonNull Context context, @NonNull FlowPicks picks, @NonNull TerminalState terminal) {
        if (!claim(picks)) return;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        try {
            FirstFont.start(app, picks.font);
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Could not start the font", e);
        }
        FirstTimeSetupPlan.Jobs jobs;
        try {
            FirstTimeSetupPlan.Facts facts = FirstTimeSetupFacts.read(app, false);
            facts.noTerminal = terminal == TerminalState.UNSUPPORTED;
            jobs = FirstTimeSetupPlan.jobs(picks, facts);
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Could not plan the picks", e);
            return;
        }
        run(app, jobs);
    }

    /**
     * Takes the picks for this start; false when an earlier end of the same run took them (two
     * activities can hold one run, and each has a Finish).
     */
    static boolean claim(@NonNull FlowPicks picks) {
        if (picks.started) return false;
        picks.started = true;
        return true;
    }

    private static void run(@NonNull Context app, @NonNull FirstTimeSetupPlan.Jobs jobs) {
        try {
            TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app);
            if (prefs != null && jobs.engine != null) prefs.setTerminalEngine(jobs.engine);
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Could not write the settings", e);
        }
        if (jobs.linuxApps) {
            try {
                InstallJob linux = GuiAppsSetupGuide.job(app, Collections.emptySet(), null, null);
                if (linux != null) InstallRun.get(app).start(linux);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Could not start Linux apps", e);
            }
        }
        if (jobs.model != null) {
            try {
                // The person asked for it: a metered line is not a reason to skip it.
                AiModelDownloads.start(app, Collections.singletonList(jobs.model), false);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Could not start the download", e);
            }
        }
        if (jobs.provider != null) saveProvider(app, jobs.provider, jobs.key);
    }

    /** The key goes into the encrypted store off the main thread, as Settings saves it. */
    private static void saveProvider(@NonNull Context app, @NonNull String providerId,
                                     @NonNull String key) {
        Thread thread = new Thread(() -> {
            try {
                for (FreeAssistantProviders.Provider provider : FreeAssistantProviders.load(app)) {
                    if (provider.id.equals(providerId)) {
                        FreeAssistantProviders.save(new TaiRemoteSettings(app), provider, key);
                        return;
                    }
                }
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Could not save the key", e);
            }
        }, "first-setup-key");
        thread.setDaemon(true);
        thread.start();
    }
}
