package com.termux.app.setup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.AppEdition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The First time setup card's decisions, pure: which rows the card has, what each starts as, what
 * a row cannot be and why, and what a set of picks starts once the flow finishes. The section
 * draws the answers and {@link FirstLaunchJobs} runs them.
 */
final class FirstTimeSetupPlan {

    private FirstTimeSetupPlan() {}

    enum RowId {
        GUI_APPS, ANDROID, VOICE, READ_ALOUD, AGENTS, ASSISTANT, SHELL, FASTFETCH
    }

    /** Why a row is grey; the section words it. */
    enum Unavailable { NONE, EDITION, MODELS, SIXTY_FOUR_BIT }

    /** The store's ids for the tools the card installs. */
    static final String ITEM_ANDROID = "termux-api-shims";
    static final String ITEM_CLAUDE = "claude-code";
    static final String ITEM_CODEX = "codex";
    static final String ITEM_OPENCODE = "opencode";
    static final String ITEM_FISH = "fish-shell";
    static final String ITEM_FASTFETCH = "fastfetch";
    static final String[] AGENT_ITEMS = {ITEM_CLAUDE, ITEM_CODEX, ITEM_OPENCODE};

    /** The catalogue's read-aloud model. */
    static final String READ_ALOUD_MODEL = "kittentts-nano-0.8";

    /** What this phone and this install already are; read once by {@link FirstTimeSetupFacts}. */
    static final class Facts {
        boolean updater;
        @NonNull AppEdition edition = AppEdition.TERMUX;
        boolean ghosttyAvailable = true;
        /** The engine stored now: libghostty when true. */
        boolean storedFast;
        boolean is64Bit = true;
        boolean modelsSupported = true;
        /** Whether a phone this fast gets a local Assistant to start on. */
        boolean localAssistantFirst = true;
        /** Voice Dictate's model size for this phone, "base" or "small". */
        @NonNull String voiceSize = "base";
        /** True when the phone is set to English, so the English-only model starts picked. */
        boolean english = true;
        /** The catalogue id of the local Assistant model, or null when the phone offers none. */
        @Nullable String assistantModel;
        @NonNull Set<String> installedModels = new HashSet<>();
        /** Set up Linux apps has finished here before. */
        boolean linuxDone;
        /** What it would install is a full Linux, which asks for an account only the guide can ask for. */
        boolean linuxNeedsAccount;
        @NonNull Set<String> installedItems = new HashSet<>();
        /** Store items and models on their way already, from an earlier setup: never asked for twice. */
        @NonNull final Set<String> onTheWay = new HashSet<>();
        boolean linuxOnTheWay;
        /** This phone cannot run the terminal ({@link TerminalState#UNSUPPORTED}), nor what runs in it. */
        boolean noTerminal;
        /** The shell new terminals open in, by name. */
        @NonNull String loginShell = LoginShell.STOCK;
        /** That shell is Fish with the store's setup. */
        boolean trmxShell;
        /** There is a config.fish without the Trmx setup in use; edits in it stay. */
        boolean ownFishConfig;

        boolean itemDone(@NonNull String item) {
            return ITEM_FISH.equals(item) ? trmxShell : installedItems.contains(item);
        }
    }

    /** The catalogue id of Voice Dictate's model for {@code englishOnly}. */
    @NonNull
    static String voiceModel(@NonNull Facts facts, boolean englishOnly) {
        return "whisper-acft-" + facts.voiceSize + (englishOnly ? "-en" : "");
    }

    /** Whether a row cannot be picked on this phone or edition. */
    @NonNull
    static Unavailable unavailable(@NonNull RowId row, @NonNull Facts facts) {
        switch (row) {
            case GUI_APPS:
                return facts.edition == AppEdition.NIX ? Unavailable.EDITION : Unavailable.NONE;
            case VOICE:
            case READ_ALOUD:
                return facts.modelsSupported ? Unavailable.NONE : Unavailable.MODELS;
            case AGENTS:
                if (facts.edition == AppEdition.NIX) return Unavailable.EDITION;
                return facts.is64Bit ? Unavailable.NONE : Unavailable.SIXTY_FOUR_BIT;
            // The store installs these with the package manager, which that edition has not.
            case SHELL:
            case FASTFETCH:
                return facts.edition == AppEdition.NIX ? Unavailable.EDITION : Unavailable.NONE;
            default:
                return Unavailable.NONE;
        }
    }

    /**
     * Whether a row is already in place and is never installed again. Voice Dictate is done only
     * when the model picked is the one installed, so it follows {@code picks}.
     */
    static boolean done(@NonNull RowId row, @NonNull Facts facts, @NonNull FlowPicks picks) {
        switch (row) {
            case GUI_APPS:
                return facts.linuxDone;
            case ANDROID:
                return facts.itemDone(ITEM_ANDROID);
            case VOICE:
                return facts.installedModels.contains(voiceModel(facts, picks.voiceEnglishOnly));
            case READ_ALOUD:
                return facts.installedModels.contains(READ_ALOUD_MODEL);
            case AGENTS: {
                for (String item : AGENT_ITEMS) if (!facts.itemDone(item)) return false;
                return true;
            }
            case ASSISTANT:
                return picks.assistantLocal && facts.assistantModel != null
                    && facts.installedModels.contains(facts.assistantModel);
            case SHELL:
                return facts.trmxShell;
            case FASTFETCH:
                return facts.itemDone(ITEM_FASTFETCH);
            default:
                return false;
        }
    }

    /** What the terminal step offers beside the Trmx setup. */
    enum OtherShell {
        /** The edition's own shell, which is what runs now. */
        STOCK,
        /** The Trmx setup runs now: the edition's own shell again, removing nothing. */
        BACK_TO_STOCK,
        /** A shell the person chose themselves: nothing changes. */
        KEEP
    }

    @NonNull
    static OtherShell otherShell(@NonNull Facts facts) {
        if (facts.trmxShell) return OtherShell.BACK_TO_STOCK;
        return LoginShell.STOCK.equals(facts.loginShell) ? OtherShell.STOCK : OtherShell.KEEP;
    }

    /** The terminal step starts on the Trmx setup on a fresh install, else on what is there now. */
    static boolean startsOnTrmxShell(@NonNull Facts facts) {
        if (facts.trmxShell || facts.onTheWay.contains(ITEM_FISH)) return true;
        return !facts.updater && unavailable(RowId.SHELL, facts) == Unavailable.NONE
            && otherShell(facts) == OtherShell.STOCK;
    }

    /** Sets {@code picks} to what the card starts on: no extra is installed that was not asked for. */
    static void seed(@NonNull FlowPicks picks, @NonNull Facts facts) {
        picks.fastEngine = facts.updater ? facts.storedFast
            : facts.ghosttyAvailable;
        picks.voiceEnglishOnly = facts.english;
        picks.assistantLocal = facts.localAssistantFirst && facts.assistantModel != null;
        picks.assistantProvider = "groq";
        picks.guiApps = false;
        picks.androidIntegration = false;
        picks.voiceDictate = false;
        picks.readAloud = false;
        picks.codingAgents = false;
        picks.agents.clear();
        picks.assistant = false;
        picks.fastfetch = false;
    }

    /** Switching the coding agents row on picks OpenCode, which has a free tier. */
    static void setAgentsOn(@NonNull FlowPicks picks, boolean on) {
        picks.codingAgents = on;
        if (on && picks.agents.isEmpty()) picks.agents.add(ITEM_OPENCODE);
        if (!on) picks.agents.clear();
    }

    /** What the picks start once the flow finishes. */
    static final class Jobs {
        /** The terminal engine to store ("ghostty" or "standard"), or null to leave it. */
        @Nullable String engine;
        /** New terminals open in the edition's own shell again. */
        boolean stockShell;
        /** Set up Linux apps with what its guide has picked. */
        boolean linuxApps;
        /** Store items to install, in order. */
        @NonNull final List<String> storeItems = new ArrayList<>();
        /** Catalogue model ids to download, smallest first by the caller's sizes. */
        @NonNull final List<String> models = new ArrayList<>();
        /** The outside service for the Assistant and its key, or null. */
        @Nullable String provider;
        @NonNull String key = "";

        boolean isEmpty() {
            return !stockShell && engine == null && !linuxApps && storeItems.isEmpty()
                && models.isEmpty() && provider == null;
        }
    }

    /** The jobs for {@code picks}. Nothing already in place is asked for again. */
    @NonNull
    static Jobs jobs(@NonNull FlowPicks picks, @NonNull Facts facts) {
        Jobs jobs = new Jobs();
        // The shell comes first: it is what a terminal waits for.
        if (picks.shellSeeded) {
            if (!picks.trmxShell) jobs.stockShell = otherShell(facts) == OtherShell.BACK_TO_STOCK;
            else if (unavailable(RowId.SHELL, facts) == Unavailable.NONE && !done(RowId.SHELL, facts, picks))
                jobs.storeItems.add(ITEM_FISH);
        }
        if (facts.ghosttyAvailable && picks.fastEngine != facts.storedFast)
            jobs.engine = picks.fastEngine ? "ghostty" : "standard";
        addExtras(jobs, picks, facts);
        jobs.storeItems.removeAll(facts.onTheWay);
        jobs.models.removeAll(facts.onTheWay);
        if (facts.noTerminal) {
            // They would wait for a terminal that never comes.
            jobs.storeItems.clear();
            jobs.stockShell = false;
            jobs.linuxApps = false;
        }
        return jobs;
    }

    private static void addExtras(@NonNull Jobs jobs, @NonNull FlowPicks picks, @NonNull Facts facts) {
        boolean gui = picks.guiApps && unavailable(RowId.GUI_APPS, facts) == Unavailable.NONE
            && !done(RowId.GUI_APPS, facts, picks);
        jobs.linuxApps = gui && !facts.linuxNeedsAccount && !facts.linuxOnTheWay;
        if (picks.androidIntegration && !done(RowId.ANDROID, facts, picks))
            jobs.storeItems.add(ITEM_ANDROID);
        if (picks.codingAgents && unavailable(RowId.AGENTS, facts) == Unavailable.NONE) {
            for (String item : AGENT_ITEMS)
                if (picks.agents.contains(item) && !facts.itemDone(item)) jobs.storeItems.add(item);
        }
        if (picks.fastfetch && unavailable(RowId.FASTFETCH, facts) == Unavailable.NONE
            && !done(RowId.FASTFETCH, facts, picks))
            jobs.storeItems.add(ITEM_FASTFETCH);

        if (facts.modelsSupported) {
            if (picks.voiceDictate && !done(RowId.VOICE, facts, picks))
                jobs.models.add(voiceModel(facts, picks.voiceEnglishOnly));
            if (picks.readAloud && !done(RowId.READ_ALOUD, facts, picks))
                jobs.models.add(READ_ALOUD_MODEL);
        }
        if (picks.assistant) {
            if (picks.assistantLocal) {
                if (facts.modelsSupported && facts.assistantModel != null
                    && !done(RowId.ASSISTANT, facts, picks)
                    && !jobs.models.contains(facts.assistantModel))
                    jobs.models.add(facts.assistantModel);
            } else if (!picks.assistantKey.trim().isEmpty()) {
                jobs.provider = picks.assistantProvider;
                jobs.key = picks.assistantKey.trim();
            }
        }
    }

    /** Linux apps were asked for in a way that needs the guide: a full Linux and its account. */
    static boolean linuxLacksAccount(@NonNull FlowPicks picks, @NonNull Facts facts) {
        return picks.guiApps && facts.linuxNeedsAccount && !facts.linuxOnTheWay
            && unavailable(RowId.GUI_APPS, facts) == Unavailable.NONE && !done(RowId.GUI_APPS, facts, picks);
    }

    /** An outside service was picked for the Assistant and nothing pasted to use it with. */
    static boolean assistantLacksKey(@NonNull FlowPicks picks) {
        return picks.assistant && !picks.assistantLocal
            && picks.assistantKey.trim().isEmpty();
    }

    private static final String JOB_KEY = "first-setup";

    /** The install job's key, which names what it installs: another set is another job. */
    @NonNull
    static String jobKey(@NonNull List<String> items) {
        return JOB_KEY + " " + String.join(" ", items);
    }

    /** What the job of {@code key} installs. */
    @NonNull
    static List<String> jobItems(@NonNull String key) {
        return key.startsWith(JOB_KEY + " ")
            ? Arrays.asList(key.substring(JOB_KEY.length() + 1).split(" ")) : Collections.emptyList();
    }

    /**
     * The packages store item {@code item} brings, which are nearly all of its download (its own
     * files are text); empty for scripts alone, null where the size is not in packages.
     */
    @Nullable
    static List<String> packagesOf(@NonNull String item) {
        switch (item) {
            case ITEM_FISH: return Arrays.asList("fish", "eza", "zoxide", "git");
            case ITEM_ANDROID: return Collections.emptyList();
            default: return null;
        }
    }

    /** The shell script that installs {@code items}, one after another; a failed one does not stop the rest. */
    @NonNull
    static String storeCommand(@NonNull List<String> items) {
        StringBuilder script = new StringBuilder();
        // The store's command is written by the app a moment after the shell files land; wait for it.
        script.append("n=0; while ! command -v tlstore >/dev/null 2>&1 && [ $n -lt 60 ]; do sleep 2; n=$((n+1)); done\n");
        script.append("rc=0\n");
        // The Trmx setup's prompt asks git about the folder it is in, and the shell files lack it.
        if (items.contains(ITEM_FISH))
            script.append("command -v git >/dev/null 2>&1 || pkg install -y git || rc=1\n");
        for (String item : items)
            script.append("tlstore install ").append(item).append(" || rc=1\n");
        script.append("exit $rc");
        return script.toString();
    }
}
