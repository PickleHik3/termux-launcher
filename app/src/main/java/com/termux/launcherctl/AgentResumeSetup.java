package com.termux.launcherctl;

import androidx.annotation.NonNull;

import org.json.JSONException;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Save's Set up resume (#367): each agent's hook or plugin, the one
 * {@code launcherctl agent install-hooks} writes ({@link ClaudeHooksInstaller}), under the home
 * folder, so a saved Workspace resumes the agent's conversation. Reads and writes files: call it
 * off the main thread.
 */
public final class AgentResumeSetup {

    @NonNull private final File home;
    @NonNull private final String launcherctl;

    public AgentResumeSetup(@NonNull File home, @NonNull String launcherctl) {
        this.home = home;
        this.launcherctl = launcherctl;
    }

    /** Of {@code agents}, those not set up yet, in order. */
    @NonNull
    public List<String> notSetUp(@NonNull List<String> agents) {
        List<String> missing = new ArrayList<>();
        for (String agent : agents) {
            if (!ClaudeHooksInstaller.isInstalled(agent, home, launcherctl)) missing.add(agent);
        }
        return missing;
    }

    /** Sets {@code agents} up; true when every one was. */
    public boolean setUp(@NonNull List<String> agents) {
        boolean ok = true;
        for (String agent : agents) {
            try {
                ok &= ClaudeHooksInstaller.installAll(home, launcherctl, agent).optBoolean("ok", false);
            } catch (JSONException e) {
                ok = false;
            }
        }
        return ok;
    }
}
