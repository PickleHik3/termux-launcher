package com.termux.app.setup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.AppEdition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * What the first launch can offer on this phone and what a set of picks starts once it ends, pure.
 * The pages draw the answers and {@link FirstLaunchJobs} runs them.
 */
final class FirstTimeSetupPlan {

    private FirstTimeSetupPlan() {}

    /** How AI runs: the one thing setup asks about it. */
    enum Ai { PHONE, KEY, NOT_NOW }

    /** What this phone and this install already are; read once by {@link FirstTimeSetupFacts}. */
    static final class Facts {
        boolean updater;
        @NonNull AppEdition edition = AppEdition.TERMUX;
        boolean ghosttyAvailable = true;
        /** The engine stored now: libghostty when true. */
        boolean storedFast;
        /** Models can run here at all: what voice needs, and sorting apps. */
        boolean modelsSupported = true;
        /** Too little memory for the Assistant's model; the small voice ones still fit. */
        boolean lowMemory;
        /** The phone is quick enough for the Assistant to be named first. */
        boolean localAssistantFirst = true;
        /** The catalogue id of the local Assistant model, or null when the phone offers none. */
        @Nullable String assistantModel;
        @NonNull Set<String> installedModels = new HashSet<>();
        /** The name of the outside service AI uses now, or null while it uses none. */
        @Nullable String service;
        /** Its id in the free providers list; empty when it is not one of those. */
        @NonNull String serviceId = "";
        /** Set up Linux apps has finished here before. */
        boolean linuxDone;
        /** What it would install is a full Linux, which asks for an account only the guide can ask for. */
        boolean linuxNeedsAccount;
        /** Models on their way already, from an earlier setup: never asked for twice. */
        @NonNull final Set<String> onTheWay = new HashSet<>();
        boolean linuxOnTheWay;
        /** This phone cannot run the terminal ({@link TerminalState#UNSUPPORTED}), nor what runs in it. */
        boolean noTerminal;
    }

    /** Whether this edition has Linux apps. */
    static boolean linuxApps(@NonNull Facts facts) {
        return facts.edition != AppEdition.NIX;
    }

    static boolean assistantHere(@NonNull Facts facts) {
        return facts.assistantModel != null && facts.installedModels.contains(facts.assistantModel);
    }

    /** Whether the Assistant can run on this phone; one put on it before always may. */
    static boolean phoneRunsAi(@NonNull Facts facts) {
        return facts.modelsSupported && facts.assistantModel != null && (!facts.lowMemory || assistantHere(facts));
    }

    /** The ways AI can run, the one that suits this phone best first. */
    @NonNull
    static List<Ai> ways(@NonNull Facts facts) {
        return phoneRunsAi(facts) && facts.localAssistantFirst ? Arrays.asList(Ai.PHONE, Ai.KEY, Ai.NOT_NOW)
            : Arrays.asList(Ai.KEY, Ai.PHONE, Ai.NOT_NOW);
    }

    /** Sets {@code picks} to what the flow starts on: what is there now, and nothing that was not asked for. */
    static void seed(@NonNull FlowPicks picks, @NonNull Facts facts) {
        if (picks.seeded) return;
        picks.seeded = true;
        picks.fastEngine = facts.updater ? facts.storedFast : facts.ghosttyAvailable;
        picks.guiApps = false;
        picks.ai = facts.service != null ? Ai.KEY : assistantHere(facts) ? Ai.PHONE : Ai.NOT_NOW;
        if (facts.service == null) return;
        picks.keptService = facts.service;
        picks.keptProvider = facts.serviceId;
        picks.assistantProvider = facts.serviceId;
    }

    /** What the picks start once the flow finishes. */
    static final class Jobs {
        /** The terminal engine to store ("ghostty" or "standard"), or null to leave it. */
        @Nullable String engine;
        /** Set up Linux apps with what its guide has picked. */
        boolean linuxApps;
        /** The catalogue id of the Assistant's model to download, or null. */
        @Nullable String model;
        /** The outside service for the Assistant and its key, or null. */
        @Nullable String provider;
        @NonNull String key = "";

        /** Something is still to come once the flow ends. */
        boolean isWork() {
            return linuxApps || model != null;
        }
    }

    /** The jobs for {@code picks}. Nothing already in place is asked for again. */
    @NonNull
    static Jobs jobs(@NonNull FlowPicks picks, @NonNull Facts facts) {
        Jobs jobs = new Jobs();
        if (facts.ghosttyAvailable && picks.fastEngine != facts.storedFast)
            jobs.engine = picks.fastEngine ? "ghostty" : "standard";
        // Linux apps would wait for a terminal that never comes.
        jobs.linuxApps = wantsLinux(picks, facts) && !facts.linuxNeedsAccount && !facts.noTerminal;
        if (picks.ai == Ai.PHONE && phoneRunsAi(facts) && !assistantHere(facts)
            && !facts.onTheWay.contains(facts.assistantModel)) jobs.model = facts.assistantModel;
        if (picks.ai == Ai.KEY && !picks.assistantKey.trim().isEmpty()) {
            jobs.provider = picks.assistantProvider;
            jobs.key = picks.assistantKey.trim();
        }
        return jobs;
    }

    private static boolean wantsLinux(@NonNull FlowPicks picks, @NonNull Facts facts) {
        return picks.guiApps && linuxApps(facts) && !facts.linuxDone && !facts.linuxOnTheWay;
    }

    /** Linux apps were asked for in a way that needs the guide: a full Linux and its account. */
    static boolean linuxLacksAccount(@NonNull FlowPicks picks, @NonNull Facts facts) {
        return wantsLinux(picks, facts) && facts.linuxNeedsAccount;
    }

    /** An outside service was picked for AI and nothing pasted to use it with. */
    static boolean lacksKey(@NonNull FlowPicks picks) {
        return picks.ai == Ai.KEY && picks.assistantKey.trim().isEmpty() && !keepsService(picks);
    }

    /** The service picked is the one AI uses already. */
    static boolean keepsService(@NonNull FlowPicks picks) {
        return picks.assistantProvider.equals(picks.keptProvider);
    }
}
