package com.termux.app.assistant;

import android.content.Context;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.ai.ModelSize;
import com.termux.app.assistant.link.CodingAgent;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.store.StoreCatalogue;

import java.util.ArrayList;
import java.util.List;

/** The coding agents the launcher's store has, and the install of one that the user wants to answer (ADR 0105). */
final class AgentInstalls {
    private static final long MB = 1024L * 1024L;

    private AgentInstalls() {}

    /** What the store calls {@code agent}; null for one it has not. */
    @VisibleForTesting
    @Nullable
    static String item(@NonNull CodingAgent agent) {
        switch (agent) {
            case CLAUDE: return "claude-code";
            case CODEX: return "codex";
            case OPENCODE: return "opencode";
            default: return null;
        }
    }

    /** About how much of the phone it takes, in the user's words. */
    @NonNull
    static String size(@NonNull CodingAgent agent) {
        return ModelSize.text((agent == CodingAgent.CODEX ? 430L : 200L) * MB);
    }

    /** Those the user has not, and the store has for this launcher. */
    @NonNull
    @WorkerThread
    static List<CodingAgent> offered(@NonNull Context context) {
        List<CodingAgent> out = new ArrayList<>();
        // As with the browser: the store builds for this edition only.
        if (!AssistantWeb.canInstall(context)) return out;
        for (CodingAgent each : CodingAgent.values()) {
            String item = item(each);
            if (item != null && AssistantBash.program(each.program) == null && StoreCatalogue.version(item) != null) out.add(each);
        }
        return out;
    }

    /** Installs {@code agent}, which answers once it is there, unless the user chooses another meanwhile. */
    @MainThread
    static void start(@NonNull Context context, @NonNull CodingAgent agent) {
        Context app = context.getApplicationContext();
        OtherAgentSettings settings = new OtherAgentSettings(app);
        settings.setComing(agent);
        InstallRun.get(app).start(job(agent).checkedBy(() -> AssistantBash.program(agent.program) != null).then(worked -> {
            if (worked) settings.arrives(agent);
        }));
    }

    @MainThread
    static void stop(@NonNull Context context, @NonNull CodingAgent agent) {
        OtherAgentSettings settings = new OtherAgentSettings(context);
        if (settings.coming() == agent) settings.setComing(null);
        InstallRun.get(context).cancel(job(agent));
    }

    /** Whether it is being installed, or waits for another install to end. */
    @MainThread
    static boolean runs(@NonNull Context context, @NonNull CodingAgent agent) {
        return InstallRun.get(context).holds(job(agent));
    }

    /** How far that is, in percent; -1 for not known. */
    @MainThread
    static int percent(@NonNull Context context, @NonNull CodingAgent agent) {
        InstallRun run = InstallRun.get(context);
        return run.isRunning() && job(agent).sameAs(run.job()) ? run.snapshot().percent : -1;
    }

    @NonNull
    private static InstallJob job(@NonNull CodingAgent agent) {
        return InstallJob.of(InstallJob.Kind.AGENT, "tlstore install " + item(agent)).named(agent.title, agent.program);
    }
}
