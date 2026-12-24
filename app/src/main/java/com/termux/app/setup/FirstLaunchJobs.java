package com.termux.app.setup;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.ai.FreeAssistantProviders;
import com.termux.ai.TaiRemoteSettings;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.setup.progress.SetupProgress;
import com.termux.app.x11.GuiAppsSetupGuide;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Starts what the First time setup card's picks ask for, once the flow has finished. It calls the
 * routes the app already has: the settings, the install screen's runner for the store's tools and
 * for Linux apps, and the Model Centre's downloads. Each step stands alone: one that fails is
 * logged and the rest go on, so a pick can never take the start-up down.
 */
final class FirstLaunchJobs {

    private static final String LOG_TAG = "FirstLaunchJobs";
    /** The longest the tools may take on a slow line. */
    private static final long TOOLS_LIMIT_MS = 90L * 60L * 1000L;

    private FirstLaunchJobs() {}

    /** What {@link #start} set going, by the screen that shows it. */
    enum Started { NOTHING, INSTALLS, MODELS }

    /**
     * Writes the picks that are settings and starts the downloads and installs the rest need.
     * Main thread, once. Opens nothing and waits for nothing; everything slow runs on the
     * install runner or a worker, and one that needs a network waits for it.
     */
    @NonNull
    static Started start(@NonNull Context context, @NonNull FlowPicks picks, @NonNull TerminalState terminal) {
        if (!claim(picks)) return Started.NOTHING;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        try {
            FirstFont.start(app, picks.font);
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Could not start the font", e);
        }
        FirstTimeSetupPlan.Jobs jobs;
        FirstTimeSetupPlan.Facts facts;
        try {
            facts = FirstTimeSetupFacts.read(app, false);
            facts.noTerminal = terminal == TerminalState.UNSUPPORTED;
            jobs = FirstTimeSetupPlan.jobs(picks, facts);
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Could not plan the picks", e);
            return Started.NOTHING;
        }
        run(app, jobs, facts);
        return jobs.linuxApps || !jobs.storeItems.isEmpty() ? Started.INSTALLS
            : jobs.models.isEmpty() ? Started.NOTHING : Started.MODELS;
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

    private static void run(@NonNull Context app, @NonNull FirstTimeSetupPlan.Jobs jobs,
                            @NonNull FirstTimeSetupPlan.Facts facts) {
        if (jobs.isEmpty()) return;
        try {
            TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app);
            if (prefs != null && jobs.engine != null) prefs.setTerminalEngine(jobs.engine);
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Could not write the settings", e);
        }
        if (jobs.stockShell) {
            if (!LoginShell.use(new File(TermuxConstants.TERMUX_HOME_DIR_PATH),
                new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, LoginShell.STOCK)))
                Logger.logError(LOG_TAG, "Could not go back to " + LoginShell.STOCK);
            // "New terminals open in Fish now" may still be up.
            ShellNews.told(app);
            SetupProgress.checkSoon(app);
        }
        if (!jobs.storeItems.isEmpty()) {
            try {
                if (jobs.storeItems.contains(FirstTimeSetupPlan.ITEM_FISH)) ShellNews.asked(app);
                InstallRun.get(app).start(tools(jobs.storeItems, facts));
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Could not start the tools", e);
            }
        }
        // After the tools: it is the long one, and the shell is what a terminal waits for.
        if (jobs.linuxApps) {
            try {
                InstallJob linux = GuiAppsSetupGuide.job(app, Collections.emptySet(), null, null);
                if (linux != null) InstallRun.get(app).start(linux);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Could not start Linux apps", e);
            }
        }
        if (!jobs.models.isEmpty()) {
            try {
                List<String> ids = new ArrayList<>(jobs.models);
                AiModelRows.Sizes sizes = AiModelDownloads.catalogSizes();
                Collections.sort(ids, (a, b) -> Long.compare(sizes.bytesOf(a), sizes.bytesOf(b)));
                // The person asked for these: a metered line is not a reason to skip them.
                AiModelDownloads.start(app, ids, false);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Could not start the downloads", e);
            }
        }
        if (jobs.provider != null) saveProvider(app, jobs.provider, jobs.key);
    }

    /** The store's tools as one job; an earlier one that failed is over once its tools are here or in this one. */
    @NonNull
    static InstallJob tools(@NonNull List<String> items, @NonNull FirstTimeSetupPlan.Facts facts) {
        return InstallJob.of(InstallJob.Kind.FIRST_SETUP, FirstTimeSetupPlan.storeCommand(items))
            .named("", FirstTimeSetupPlan.jobKey(items))
            .limit(TOOLS_LIMIT_MS)
            .settling(failed -> {
                if (failed.kind != InstallJob.Kind.FIRST_SETUP) return false;
                for (String item : FirstTimeSetupPlan.jobItems(failed.key))
                    if (!items.contains(item) && !facts.itemDone(item)) return false;
                return true;
            });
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
