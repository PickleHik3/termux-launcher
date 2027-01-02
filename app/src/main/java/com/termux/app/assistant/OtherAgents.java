package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.assistant.link.CodingAgent;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Work given to the coding agents that are installed (ADR 0091), by the Assistant's tools and by launcherctl. Each one
 * works in a chat of its own, which the {@link AssistantEngine} runs; here they have a name for whoever started them, who
 * reaches no other's. An owner is a chat, or below zero a program in a pane, whose names last as long as the launcher.
 */
final class OtherAgents {
    enum State {
        RUNNING,
        /** The user is asked whether it may go on. */
        ASKS,
        /** As many work as may. */
        WAITING, DONE, FAILED, STOPPED
    }

    /** How one stands, and what it said last. */
    static final class Stands {
        @NonNull final State state;
        /** Its last words, or why it failed. */
        @NonNull final String words;
        /** The step it is at; "" for none. */
        @NonNull final String step;

        Stands(@NonNull State state, @NonNull String words, @NonNull String step) {
            this.state = state;
            this.words = words;
            this.step = step;
        }

        boolean works() {
            return state == State.RUNNING || state == State.ASKS || state == State.WAITING;
        }
    }

    /** Why nothing was done, in words for whoever asked. */
    static final class Refused extends Exception {
        Refused(@NonNull String why) {
            super(why);
        }

        @NonNull
        String why() {
            return String.valueOf(getMessage());
        }
    }

    /** Runs git, and gives what it said when it failed; null when it did not. */
    interface Git {
        @Nullable String run(@NonNull File folder, @NonNull List<String> words, @NonNull BooleanSupplier gone) throws IOException;
    }

    static final int NAME_MOST = 32;
    /** What the names of the branches made here begin with. */
    static final String BRANCHES = "agent/";
    private static final long LOOKS_MS = 200L;
    /** Of its last words, what whoever started it is told unasked. */
    private static final int NEWS_CHARS = 1_500;

    private final AssistantEngine engine;
    private final AssistantAnswers answers;
    private final AssistantChatStore store;
    private final AssistantAgent agent;
    private final AgentLinks links;
    private final BooleanSupplier on;
    private final Git git;
    /** What the programs in panes started: their number and the name, and the chat. Guarded by itself. */
    private final Map<String, Long> ofPanes = new HashMap<>();

    OtherAgents(@NonNull AssistantEngine engine, @NonNull AssistantAnswers answers, @NonNull AssistantChatStore store, @NonNull AssistantAgent agent,
                @NonNull AgentLinks links, @NonNull BooleanSupplier on, @NonNull Git git) {
        this.engine = engine;
        this.answers = answers;
        this.store = store;
        this.agent = agent;
        this.links = links;
        this.on = on;
        this.git = git;
    }

    boolean on() {
        return on.getAsBoolean();
    }

    /** The ones that are installed, as they are called. */
    @NonNull
    List<String> installed() {
        List<String> out = new ArrayList<>();
        for (CodingAgent each : CodingAgent.values()) if (links.installed(each) != null) out.add(each.program);
        return out;
    }

    /** The owner's agent called {@code name}; null for none. */
    @Nullable
    @WorkerThread
    StartedAgent called(long owner, @NonNull String name) {
        for (StartedAgent each : of(owner)) if (each.name.equals(name)) return each;
        return null;
    }

    /** All the owner's, the first one first. */
    @NonNull
    @WorkerThread
    List<StartedAgent> of(long owner) {
        if (owner > 0L) return store.agentsStartedBy(owner);
        List<StartedAgent> out = new ArrayList<>();
        synchronized (ofPanes) {
            for (java.util.Iterator<Map.Entry<String, Long>> all = ofPanes.entrySet().iterator(); all.hasNext(); ) {
                Map.Entry<String, Long> each = all.next();
                if (!each.getKey().startsWith(owner + " ")) continue;
                StartedAgent found = store.agentOf(each.getValue());
                // The user deleted its chat.
                if (found == null) all.remove();
                else out.add(found);
            }
        }
        out.sort((a, b) -> Long.compare(a.chatId, b.chatId));
        return out;
    }

    /**
     * Has {@code kind} work on {@code task} in {@code folder}, and returns at once. {@code ownCopy}: in a Git worktree of
     * its own; it gets one anyway where another agent works in the same project.
     */
    @NonNull
    @WorkerThread
    StartedAgent start(long owner, @NonNull String name, @NonNull String kind, @Nullable String model, @NonNull String task,
                       @NonNull File folder, boolean ownCopy, @NonNull BooleanSupplier gone) throws Refused {
        if (!on()) throw new Refused(OFF);
        CodingAgent which = CodingAgent.of(kind);
        if (which == null || links.installed(which) == null) {
            List<String> there = installed();
            throw new Refused((which == null ? "There is no agent called " + kind : which.title + " is not installed")
                + (there.isEmpty() ? ", and no other is installed" : ". Installed: " + String.join(", ", there)));
        }
        if (owner > 0L && store.agentOf(owner) != null) throw new Refused("An agent that was started this way cannot start another. Do this part yourself, or say in your last message what else should be done");
        if (!name.matches("[A-Za-z0-9][A-Za-z0-9._-]*") || name.length() > NAME_MOST) {
            throw new Refused("An agent's name is 1 to " + NAME_MOST + " letters, digits, dots and dashes, such as tests or web");
        }
        if (task.trim().isEmpty()) throw new Refused("Give it a task: all it needs to know, as it has not seen this conversation");
        if (called(owner, name) != null) throw new Refused("You already have an agent called " + name + ": send it the next message, or use another name");
        boolean own = owner > 0L && folder.equals(agent.folder(owner));
        if (own ? !folder.isDirectory() && !folder.mkdirs() : !folder.isDirectory()) throw new Refused("There is no folder " + folder);
        File project = projectOf(folder);
        boolean copy = project != null && (ownCopy || worksIn(project));
        if (ownCopy && project == null) throw new Refused(folder + " is in no Git project. Give the path of the project as folder");
        StartedAgent made = store.startAgent(new AgentPick(which, model == null || model.trim().isEmpty() ? null : model.trim(), null), name, Math.max(0L, owner),
            folder.getPath(), System.currentTimeMillis());
        if (made == null) throw new Refused("It could not be stored. Is the phone's storage full?");
        if (copy) {
            String wrong = copyFor(made, project, folder, gone);
            if (wrong != null) {
                store.deleteChat(made.chatId);
                throw new Refused("It got no copy of the project of its own" + (ownCopy ? "" : ", which it needs while another agent works there") + ": " + wrong);
            }
        }
        if (owner < 0L) synchronized (ofPanes) {
            ofPanes.put(owner + " " + name, made.chatId);
        }
        else engine.startedBy(owner, made.chatId);
        engine.send(made.chatId, inCopy(made, task));
        return made;
    }

    /**
     * {@code said} to {@code its}, with its own copy where it names the project: whoever writes to it knows the project by
     * its path, and would send it there, past the copy.
     */
    @NonNull
    @WorkerThread
    private String inCopy(@NonNull StartedAgent its, @NonNull String said) {
        File own = agent.folder(its.chatId), folder = folder(its), project = folder.toPath().startsWith(own.toPath()) ? AgentCopies.projectOf(folder) : null;
        if (project == null || project.equals(agent.home)) return said;
        String path = project.getPath(), home = agent.home.getPath() + "/", names = java.util.regex.Pattern.quote(path);
        if (path.startsWith(home)) names += "|(?:~|\\$HOME|\\$\\{HOME\\})/" + java.util.regex.Pattern.quote(path.substring(home.length()));
        return java.util.regex.Pattern.compile("(?<![\\w/.~-])(?:" + names + ")(?![\\w-]|\\.\\w)").matcher(said)
            .replaceAll(java.util.regex.Matcher.quoteReplacement(new File(own, project.getName()).getPath()));
    }

    static final String OFF = "The user has not switched this on: Settings, AI, Experimental, Other agents";

    /** Where it works. */
    @NonNull
    @WorkerThread
    File folder(@NonNull StartedAgent its) {
        String folder = store.folder(its.chatId);
        return folder == null ? agent.folder(its.chatId) : new File(folder);
    }

    /** The branch of its own copy of the project; null when it has none. */
    @Nullable
    @WorkerThread
    String branch(@NonNull StartedAgent its) {
        return folder(its).getPath().startsWith(agent.folder(its.chatId).getPath() + "/") ? branchFor(its) : null;
    }

    private static String branchFor(StartedAgent its) {
        return BRANCHES + its.name + "-" + its.chatId;
    }

    @Nullable
    private String copyFor(StartedAgent made, File project, File folder, BooleanSupplier gone) {
        File own = agent.folder(made.chatId), copy = new File(own, project.getName());
        if (!own.isDirectory() && !own.mkdirs()) return "cannot make " + own;
        try {
            String wrong = git.run(project, java.util.Arrays.asList("worktree", "add", "-b", branchFor(made), copy.getPath()), gone);
            if (wrong != null) return wrong;
        } catch (IOException e) {
            return "git is not installed";
        }
        String below = folder.getPath().substring(project.getPath().length());
        File in = new File(copy, below);
        store.setFolder(made.chatId, (in.isDirectory() ? in : copy).getPath());
        return null;
    }

    /** The Git project {@code folder} is in; null for none. What the user's home itself lies in is none of theirs. */
    @Nullable
    private File projectOf(@NonNull File folder) {
        File over = agent.home.getParentFile();
        for (File at = folder; at != null && !at.equals(over); at = at.getParentFile()) if (new File(at, ".git").exists()) return at;
        return null;
    }

    /** Whether an agent is at work in {@code project} now, whoever started it. */
    private boolean worksIn(File project) {
        List<Long> chats = new ArrayList<>(engine.generatingChats());
        for (AssistantMessage waits : store.waiting()) chats.add(waits.chatId);
        for (long chat : chats) {
            StartedAgent each = store.agentOf(chat);
            if (each != null && project.equals(projectOf(folder(each)))) return true;
        }
        return false;
    }

    /** Tells it {@code text}: after its step at hand, or with {@code now} in place of what it does. */
    @WorkerThread
    void send(@NonNull StartedAgent to, @NonNull String text, boolean now) throws Refused {
        if (!on()) throw new Refused(OFF);
        if (text.trim().isEmpty()) throw new Refused("Tell it what?");
        if (now) engine.stopAgent(to.chatId);
        String its = inCopy(to, text);
        if (!engine.steer(to.chatId, its) && !engine.send(to.chatId, its)) throw new Refused(to.name + " did not take it: try again in a moment");
        if (to.parent > 0L) engine.startedBy(to.parent, to.chatId);
    }

    void stop(@NonNull StartedAgent its) {
        engine.stopAgent(its.chatId);
    }

    /** Its conversation goes on in a terminal of its chat's, which comes in front. False when that did not open. */
    @WorkerThread
    boolean openInTerminal(@NonNull StartedAgent its) {
        StartedAgent now = store.agentOf(its.chatId);
        if (now == null || now.session == null || engine.isGenerating(its.chatId)) return false;
        // Two programs of one conversation would each go on without the other.
        links.close(its.chatId);
        StringBuilder line = new StringBuilder();
        for (String word : now.kind.resume(now.session)) line.append(line.length() == 0 ? "" : " ").append(com.termux.app.terminal.WorkspaceRestore.quoted(word));
        return openTerminal(its.chatId, now.kind.program, line.toString(), folder(now).getPath());
    }

    /** {@code line} runs in the terminal {@code name} of the chat's, which comes in front. False when that did not open. */
    @WorkerThread
    static boolean openTerminal(long chat, @NonNull String name, @NonNull String line, @NonNull String folder) {
        NamedTerminals terminals = NamedTerminals.shared();
        String caller = AssistantBash.caller(chat);
        try {
            // It may be open there already, and is shown then.
            terminals.run(caller, name, line, folder, 0L, true, () -> false);
            com.termux.launcherctl.TerminalsByName.Answer shown = terminals.show(caller, name);
            return shown != null && shown.exit == 0;
        } catch (org.json.JSONException e) {
            return false;
        }
    }

    /** How it stands now. */
    @NonNull
    @WorkerThread
    Stands stands(@NonNull StartedAgent its) {
        AssistantAnswers.Running answer = answers.now(its.chatId);
        AssistantJob.Step step = answer == null || answer.live.job == null ? null : answer.live.job.last();
        if (answer != null) return new Stands(answer.asked != null ? State.ASKS : State.RUNNING, "", step == null ? "" : step.command);
        // Asked before the store is read, and once more after: of one that is not written by then the end is stored.
        boolean written = engine.writes(its.chatId);
        AssistantMessage last = last(store, its.chatId);
        if (last == null) return new Stands(State.STOPPED, "", "");
        switch (AssistantMessage.standing(last.state, written || engine.writes(its.chatId))) {
            case AssistantMessage.STATE_WAITING:
                return new Stands(State.WAITING, "", "");
            case AssistantMessage.STATE_ERROR:
                return new Stands(State.FAILED, why(last), "");
            case AssistantMessage.STATE_COMPLETE:
                return new Stands(State.DONE, lastWords(last), "");
            case AssistantMessage.STATE_STREAMING:
                return new Stands(State.RUNNING, "", "");
            default:
                return new Stands(State.STOPPED, lastWords(last), "");
        }
    }

    /**
     * How it stands once it has ended, after {@code waitMs} at the latest: what it asks goes to the user, and who started
     * it waits on. That one knows then how it ended, and is not told once more.
     */
    @NonNull
    @WorkerThread
    Stands await(@NonNull StartedAgent its, long waitMs, @NonNull BooleanSupplier gone) {
        long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(waitMs);
        Stands stands = stands(its);
        while (stands.works() && System.nanoTime() < until && !gone.getAsBoolean()) {
            try {
                Thread.sleep(LOOKS_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            stands = stands(its);
        }
        if (!stands.works()) store.setAgentNews(its.chatId, false);
        return stands;
    }

    /** The newest answer of chat {@code chatId}; null for none. */
    @Nullable
    static AssistantMessage last(@NonNull AssistantChatStore store, long chatId) {
        List<AssistantMessage> all = store.messages(chatId);
        for (int i = all.size() - 1; i >= 0; i--) if (!all.get(i).isUser()) return all.get(i);
        return null;
    }

    /** What it said after its last step; all it said when that is nothing. */
    @NonNull
    static String lastWords(@NonNull AssistantMessage answer) {
        AssistantJob.Step step = AssistantJob.fromJson(answer.job).last();
        String after = step == null || step.at < 0 || step.at > answer.text.length() ? "" : answer.text.substring(step.at).trim();
        return after.isEmpty() ? answer.text.trim() : after;
    }

    @NonNull
    private static String why(@NonNull AssistantMessage failed) {
        String said = AssistantMessage.serverWords(failed.errorCode);
        return !said.isEmpty() ? said : AssistantMessage.ERROR_EMPTY_ANSWER.equals(failed.errorCode) ? "it said nothing" : "it did not say why";
    }

    /** What the chat that started {@code its} is told of how it ended, which it has: nobody writes {@code answer}. */
    @NonNull
    static String news(@NonNull StartedAgent its, @Nullable AssistantMessage answer) {
        String who = "[A note from the launcher, not from the user: agent " + its.name + " (" + its.kind.title + ") ";
        if (answer == null || AssistantMessage.STATE_STOPPED.equals(AssistantMessage.standing(answer.state, false))) {
            return who + "was stopped by the user, or with the launcher. agent_send lets it go on, if that is still wanted.]";
        }
        if (AssistantMessage.STATE_ERROR.equals(answer.state)) return who + "failed: " + why(answer) + "]";
        String words = lastWords(answer);
        boolean whole = words.length() <= NEWS_CHARS;
        return who + "is done. It said" + (whole ? "" : ", from the start (agent_status " + its.name + " gives all of it)") + ":]\n"
            + (whole ? words : words.substring(0, NEWS_CHARS) + "…");
    }
}
