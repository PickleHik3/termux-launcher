package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentImage;
import com.termux.app.assistant.agent.AgentLoop;
import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.AgentTranscript;
import com.termux.app.assistant.agent.ApprovalMode;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;
import com.termux.app.assistant.agent.tools.AskTool;
import com.termux.app.assistant.agent.tools.BashRisk;
import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.app.assistant.agent.tools.EarlierFiles;
import com.termux.app.assistant.agent.tools.PlanTool;
import com.termux.app.assistant.agent.tools.Removal;
import com.termux.app.assistant.phone.PhoneTool;
import com.termux.app.assistant.web.WebTool;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * One agent answer as the page sees it: each call is a step of the answer's job, a call that asks
 * waits on the step's card for the user's word, and what a running tool prints shows on its step.
 * It stands between the loop, which knows no page, and the job and approvals the page already draws.
 */
final class AssistantAgentTurn implements AgentLoop.Gate, AgentLoop.Listener {
    /** A place nothing is ever looked up under: a yes to what asks in every mode is for that once. */
    private static final int NEVER_KEPT = -1;
    /** Where a yes to changing the launcher is kept, whichever tool or command asked for it. */
    private static final int LAUNCHER = -3;
    private static final String EXPANSION = "expansion";
    /** Under a tool's own place: what loses something of the user's. A yes to changing files is no yes to deleting them. */
    private static final int LOSES = 100;
    /** How often a running step's output reaches the page. */
    private static final long PROGRESS_MS = 150L;
    private static final int PROGRESS_CHARS = 2 * AssistantJob.KEPT_OUTPUT_CHARS;

    @NonNull private final AssistantApprovals approvals;
    private final long chatId;
    private final long messageId;
    @NonNull private final BooleanSupplier stopped;
    @NonNull private final Consumer<AssistantJob> onChange;
    /** The step's words are whole: what was streamed so far is no longer the newest. Says how long the answer is with them. */
    @NonNull private final IntSupplier onStep;
    /** A request is sent again: what it gave so far goes. */
    @NonNull private final Runnable onResend;
    /** What the tools of this answer are given; asked for when a call needs it. */
    @NonNull private final Supplier<ToolContext> context;
    @NonNull private volatile AssistantJob job = AssistantJob.NONE;
    /** Which step of the job each call is: several that only read run at once, and a tool that calls a tool ends after it. */
    private final Map<String, Integer> stepOf = new java.util.concurrent.ConcurrentHashMap<>();
    private final StringBuilder printed = new StringBuilder();
    private long lastProgressMs;
    /** What was printed since is shown in a moment. */
    private boolean showsSoon;
    private static final java.util.concurrent.ScheduledExecutorService SOON = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(run -> {
        Thread thread = new Thread(run, "assistant-printed");
        thread.setDaemon(true);
        return thread;
    });
    /** Where the calls of the step at hand stand in the answer's words. */
    private int saidChars;
    /** The call at hand works in a terminal, and does not only look. */
    private boolean types;
    private volatile boolean leftRunning;
    /** The answers being made, by chat: what their commands have launcherctl do is asked about here. */
    private static final Map<Long, AssistantAgentTurn> LIVE = new java.util.concurrent.ConcurrentHashMap<>();
    /** The calls that run, each with what it was let do. One that waits for the user's word is none of them. */
    private final Map<String, Risk> runs = new java.util.concurrent.ConcurrentHashMap<>();
    /** The newest call. */
    @NonNull private volatile String called = "";
    private final Object oneAtATime = new Object();
    /** One step on the chat's page at a time, its question included. */
    private final Object onPage = new Object();
    /** A command that does one thing with launcherctl's browser, and nothing besides. */
    private static final Pattern BROWSES = Pattern.compile("\\s*launcherctl\\s+browser\\s(?:[^;&|<>`$()'\"\\\\\n]++|'[^']*+'|\"[^\"`$\\\\]*+\")*+");
    @Nullable private EarlierFiles earlier;
    /** What its steps change of the launcher's files; null where nobody keeps that. */
    @Nullable private AssistantChanges.Steps steps;
    /** An agent runs the calls: a file is kept in {@link #goes} and at no other time. */
    private boolean agents;
    /** The files the calls at hand write over, each with the name what it was is kept by. */
    private final Map<String, String[]> writesOver = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile boolean asksWithin;
    @NonNull private Supplier<ApprovalMode> mode = () -> ApprovalMode.ASK;
    @NonNull private BooleanSupplier said = () -> false;
    /** Where a yes to one extension's tool is kept, far below the other places. */
    private static final Map<String, Integer> EXTENSION_PLACES = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.atomic.AtomicInteger NEXT_EXTENSION_PLACE =
        new java.util.concurrent.atomic.AtomicInteger(-1000);

    AssistantAgentTurn(@NonNull AssistantApprovals approvals, long chatId, long messageId, @NonNull BooleanSupplier stopped,
                       @NonNull Consumer<AssistantJob> onChange, @NonNull IntSupplier onStep, @NonNull Runnable onResend,
                       @NonNull Supplier<ToolContext> context) {
        this.onResend = onResend;
        this.context = context;
        this.approvals = approvals;
        this.chatId = chatId;
        this.messageId = messageId;
        this.stopped = stopped;
        this.onChange = onChange;
        this.onStep = onStep;
    }

    /** Keeps what the files its calls write over were before. */
    @NonNull
    AssistantAgentTurn keepsIn(@Nullable EarlierFiles files) {
        earlier = files;
        return this;
    }

    /** Has {@code changes} keep what its steps change of the launcher. */
    @NonNull
    AssistantAgentTurn changesIn(@Nullable AssistantChanges changes) {
        steps = changes == null ? null : changes.new Steps(chatId, messageId);
        return this;
    }

    /**
     * As {@link #keepsIn}, for the steps of an agent. One it only tells of may be done by then, and what the step made of the
     * file would be kept for what it was before: so a file is kept while the agent waits for a yes, or not at all.
     */
    @NonNull
    AssistantAgentTurn keepsOfAgentsIn(@Nullable EarlierFiles files) {
        agents = true;
        return keepsIn(files);
    }

    /** Has launcherctl ask here for what a command of this answer has it do, until {@link #end}. */
    @NonNull
    AssistantAgentTurn answersFor(@NonNull Supplier<ApprovalMode> mode) {
        this.mode = mode;
        LIVE.put(chatId, this);
        return this;
    }

    /** The answer {@code chatId} is making; null for none. */
    @Nullable
    static AssistantAgentTurn live(long chatId) {
        return LIVE.get(chatId);
    }

    /** {@code said}: whether something the user sent waits to go into this answer. */
    @NonNull
    AssistantAgentTurn hears(@NonNull BooleanSupplier said) {
        this.said = said;
        return this;
    }

    /** Has the user choose what the running call asks, its newest step, and waits for them: as {@link AskTool.Asks} says. */
    @Nullable
    String choice() {
        synchronized (oneAtATime) {
            if (job.isEmpty() || job.last().kind != AssistantJob.Kind.CHOICE) return null;
            approvals.open(messageId, job.steps.size());
            become(job -> job.lastAsks(AssistantJob.Yes.ONCE, null));
            String chosen = approvals.awaitChoice(messageId, stopped, said);
            become(job -> job.lastBecame(chosen == null ? AssistantJob.State.REFUSED : AssistantJob.State.RUNNING, null, chosen == null ? "" : chosen));
            return chosen;
        }
    }

    /** Whether a launcherctl of the running call waits for the user's word. */
    boolean asksWithin() {
        return asksWithin;
    }

    /** What the calls that run now were let do. */
    @NonNull
    Risk let() {
        return runs.values().stream().max(java.util.Comparator.naturalOrder()).orElse(Risk.READ);
    }

    /**
     * Whether launcherctl may do what {@code line}, its own words, says, for a command of this answer: why not, or
     * null when it may. What the running call was let do covers what is no worse, and so does {@code had}, what the
     * terminal it runs in was let do; for the rest the user is asked, as for any call, and this waits for them.
     * {@code gone}: nobody waits for it any more.
     */
    @Nullable
    String refuses(@NonNull String line, @Nullable String cwd, @NonNull Risk had, @NonNull BooleanSupplier gone) {
        ToolContext here = context.get();
        // Judged as the command it stands in was, in the folder that one has gone to.
        boolean known = cwd != null;
        String typed = known && !here.resolve(cwd).equals(here.resolve(".")) ? "cd " + com.termux.app.terminal.WorkspaceRestore.quoted(cwd) + " && " + line : line;
        String sealed = BashTool.sealed(typed, known, here);
        if (sealed != null) return sealed;
        Risk risk = BashRisk.of(typed, known, here);
        if (risk == Risk.NEVER) return LauncherctlCheck.NEVER;
        if (risk.compareTo(let()) <= 0 || risk.compareTo(had) <= 0 || !mode.get().asks(risk)) return null;
        int kept = onlyLauncher(risk, BashRisk.besidesLauncher(typed, known, here)) ? LAUNCHER
            : risk == Risk.ALWAYS || BashRisk.setsLauncher(line) || BashTool.savesLasting(typed, known, here) ? NEVER_KEPT
            : place("files") - (risk == Risk.DESTRUCTIVE ? LOSES : 0);
        return asks(line, AssistantJob.Kind.PROGRAM, risk, kept, -1, gone);
    }

    /**
     * Whether a call of {@code risk} asks for nothing but to change the launcher, {@code besides} being what else it does: a
     * yes to that holds for the chat, as it all can be put back (ADR 0107).
     */
    private boolean onlyLauncher(@NonNull Risk risk, @Nullable Risk besides) {
        return besides != null && risk == Risk.OVERWRITE && !mode.get().asks(besides);
    }

    /** What a yes to what is kept at {@code kept} covers. */
    @NonNull
    private static AssistantJob.Yes yes(int kept) {
        return kept == NEVER_KEPT ? AssistantJob.Yes.ONCE : kept == LAUNCHER ? AssistantJob.Yes.CHAT : AssistantJob.Yes.EITHER;
    }

    private boolean awaits(int kept, @NonNull BooleanSupplier over) {
        boolean yes = approvals.await(chatId, kept, messageId, over);
        if (yes && kept == LAUNCHER) approvals.allow(chatId, kept);
        return yes;
    }

    /**
     * Asks the user for what a running call has launcherctl do, and waits for them: on step {@code its}, the call's own, or on
     * a new one. Why it may not, or null when it may. {@code kept}: the place a yes "for this chat" stands at.
     */
    @Nullable
    private String asks(@NonNull String line, @NonNull AssistantJob.Kind kind, @NonNull Risk risk, int kept, int its, @NonNull BooleanSupplier gone) {
        // Which of them it is nobody can tell: it goes on as long as one of them does.
        Set<String> calls = new HashSet<>(runs.keySet());
        if (calls.isEmpty()) return LauncherctlCheck.NOBODY;
        synchronized (oneAtATime) {
            if (kept != NEVER_KEPT && approvals.isAllowed(chatId, kept)) return null;
            BooleanSupplier over = () -> stopped.getAsBoolean() || gone.getAsBoolean() || java.util.Collections.disjoint(calls, runs.keySet());
            int[] at = new int[1];
            asksWithin = true;
            try {
                become(job -> {
                    // Only the newest step can ask.
                    at[0] = its >= 0 && its == job.steps.size() - 1 ? its : job.steps.size();
                    return at[0] == its ? job : job.with(line, AssistantJob.State.RUNNING, null, 0, false, kind, risk, saidChars, false);
                });
                approvals.open(messageId, at[0] + 1);
                become(job -> job.lastAsks(yes(kept), null));
                boolean yes = awaits(kept, over);
                become(job -> job.became(at[0], !yes ? AssistantJob.State.REFUSED : at[0] == its ? AssistantJob.State.RUNNING : AssistantJob.State.DONE, null, ""));
                return yes ? null : over.getAsBoolean() ? LauncherctlCheck.TOO_LATE : LauncherctlCheck.REFUSED;
            } finally {
                asksWithin = false;
            }
        }
    }

    /**
     * Has {@code tool}, the Assistant's browser, do {@code args} for a launcherctl of this answer: refused, judged, asked
     * about and shown as the Assistant's own call of it is. What the running command was let do covers none of it.
     */
    @NonNull
    ToolResult browses(@NonNull AgentTool tool, @NonNull JSONObject args, @NonNull BooleanSupplier gone) {
        synchronized (onPage) {
            ToolContext here = context.get().unless(gone);
            if (here.cancelled.getAsBoolean()) return ToolResult.error(LauncherctlCheck.TOO_LATE);
            String refusal = tool.refusal(args, here);
            if (refusal != null) return ToolResult.error(refusal);
            Risk risk = tool.risk(args, here);
            String said = tool.summary(args, here);
            int its = browsing(job);
            if (its >= 0) become(job -> job.does(its, said, AssistantJob.Kind.WEB, risk));
            if (mode.get().asks(risk)) {
                int kept = risk == Risk.ALWAYS || tool.asksEachTime(args, here) ? NEVER_KEPT : place(tool.consent()) - (risk == Risk.DESTRUCTIVE ? LOSES : 0);
                String no = asks(said, AssistantJob.Kind.WEB, risk, kept, its, gone);
                if (no != null) return ToolResult.error(no);
            }
            try {
                return tool.run(args, here);
            } catch (Exception e) {
                return ToolResult.error(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            }
        }
    }

    /**
     * The step whose command does this one thing with the browser: "click e12" says nothing to the user, and what that is
     * takes its place. -1 for none, and for two at once, as nobody can tell then which of them it is.
     */
    private static int browsing(AssistantJob job) {
        int at = -1;
        for (int i = 0; i < job.steps.size(); i++) {
            AssistantJob.Step each = job.steps.get(i);
            if (each.state != AssistantJob.State.RUNNING || each.kind != AssistantJob.Kind.PROGRAM || !BROWSES.matcher(each.command).matches()) continue;
            if (at >= 0) return -1;
            at = i;
        }
        return at;
    }

    /**
     * The chat as the model is sent it: the questions, and for each answer what an agent kept of it
     * ({@code steps}, by answer), or its words when it was made another way.
     */
    @NonNull
    static AgentTranscript transcript(@NonNull List<AssistantMessage> history, @NonNull Map<Long, List<String>> steps) {
        AgentTranscript transcript = new AgentTranscript();
        for (AssistantMessage message : history) {
            if (message.isUser()) {
                transcript.addUser(expanded(message, steps.get(message.id)), AgentImage.read(message.images));
                continue;
            }
            List<String> kept = steps.get(message.id);
            if (!worked(kept) && !message.text.trim().isEmpty() && (AssistantMessage.STATE_COMPLETE.equals(message.state)
                || AssistantMessage.STATE_STOPPED.equals(message.state))) {
                transcript.addAnswer(message.text);
            }
            // After its words, where the answer kept none but the mark of a summary.
            if (kept != null) {
                for (String json : kept) {
                    try {
                        transcript.addKept(new JSONObject(json));
                    } catch (JSONException ignored) {
                        // A step that cannot be read is left out; the chat is mended below.
                    }
                }
            }
            if (AssistantMessage.STATE_STOPPED.equals(message.state)) transcript.stopped();
        }
        return transcript;
    }

    /** Whether an answer's kept messages tell what it did, so that its words are among them. */
    static boolean worked(@Nullable List<String> kept) {
        if (kept == null) return false;
        for (String json : kept) {
            try {
                JSONObject each = new JSONObject(json);
                if (!AgentTranscript.isSummaryMark(each) && !isExpansion(each)) return true;
            } catch (JSONException ignored) {
                // A step that cannot be read tells nothing.
            }
        }
        return false;
    }

    /** Whether a kept message is what the model is sent for a command, which is no work of an answer's. */
    static boolean isExpansion(@NonNull JSONObject kept) {
        return EXPANSION.equals(kept.optString("role"));
    }

    /** What is kept with a question that was a command: the text the model is sent in its place. */
    @NonNull
    static String expansion(@NonNull String text) {
        try {
            return new JSONObject().put("role", EXPANSION).put("content", text).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String expanded(AssistantMessage question, @Nullable List<String> kept) {
        for (int i = 0; kept != null && i < kept.size(); i++) {
            try {
                JSONObject each = new JSONObject(kept.get(i));
                if (EXPANSION.equals(each.optString("role"))) return each.optString("content", question.text);
            } catch (JSONException ignored) {
                // What cannot be read leaves what was typed.
            }
        }
        return question.text;
    }

    @NonNull
    AssistantJob job() {
        return job;
    }

    @Override
    public void onResend() {
        onResend.run();
    }

    @Override
    public void onStep(@NonNull String said) {
        saidChars = onStep.getAsInt();
    }

    @Override
    public void onCall(@NonNull String callId, @NonNull AgentTool tool, @NonNull JSONObject args, @NonNull Risk risk) {
        synchronized (printed) {
            printed.setLength(0);
        }
        AssistantTerminalTools.Place place = tool instanceof AssistantTerminalTools.Tool
            ? ((AssistantTerminalTools.Tool) tool).place(args, context.get()) : null;
        types = place != null && !AssistantTerminalTools.READ.equals(tool.name());
        AssistantJob.Kind kind = "settings".equals(tool.consent()) && risk != Risk.READ ? AssistantJob.Kind.SETTING
            : place != null ? AssistantJob.Kind.COMMAND : tool instanceof BashTool || tool instanceof AgentChatHost.Other && risk != Risk.READ ? AssistantJob.Kind.PROGRAM
            : tool instanceof OtherAgentTools.Tool ? AssistantJob.Kind.AGENT : tool instanceof PhoneTool ? AssistantJob.Kind.PHONE : tool instanceof WebTool ? AssistantJob.Kind.WEB : tool instanceof AssistantLookTool ? AssistantJob.Kind.SIGHT : tool instanceof PlanTool ? AssistantJob.Kind.PLAN
            : tool instanceof AskTool ? AssistantJob.Kind.CHOICE : risk == Risk.READ ? AssistantJob.Kind.LOOK : AssistantJob.Kind.FILE;
        called = callId;
        runs.put(callId, risk);
        // The launcher tool says itself what it changes.
        if (steps != null && risk != Risk.READ && !(tool instanceof AssistantLauncherTool)) steps.goes(callId);
        String said = tool.summary(args, context.get());
        com.termux.app.assistant.agent.tools.LineDiff lines = tool.linesChanged(args, context.get());
        String whole = lines == null ? null : lines.numbered(AssistantJob.WHOLE_CHARS);
        java.io.File file = tool.changes(args, context.get());
        if (!agents) keepEarlier(callId, tool, args);
        become(job -> {
            stepOf.put(callId, job.steps.size());
            AssistantJob next = job.with(said, AssistantJob.State.RUNNING, place == null ? null : place.workspace,
                place == null ? 0 : place.pane, place != null && place.usersOwn, kind, risk, saidChars, args.optBoolean(BashTool.SHOW));
            if (file != null) next = next.lastIn(file.getPath());
            return lines == null ? next : next.lastCounts(lines.plus, lines.minus, whole);
        });
    }

    /** Keeps the file the call writes over as it is now, in place of what was kept of it for this call. */
    private void keepEarlier(String callId, AgentTool tool, JSONObject args) {
        EarlierFiles files = earlier;
        if (files == null) return;
        forgetEarlier(callId);
        java.io.File file = tool.changes(args, context.get());
        String name = file == null || !file.isFile() ? null : files.keep(chatId, file);
        if (name != null) writesOver.put(callId, new String[] {file.getPath(), name});
    }

    private void forgetEarlier(String callId) {
        String[] kept = writesOver.remove(callId);
        if (kept != null && earlier != null) earlier.forget(chatId, kept[1]);
    }

    /** {@link #onCall} of an agent's step, which may come while a command of another step has launcherctl ask. */
    void began(@NonNull String callId, @NonNull AgentTool tool, @NonNull JSONObject args, @NonNull Risk risk) {
        // What asks is the newest step: this one stands after it.
        synchronized (oneAtATime) {
            onCall(callId, tool, args, risk);
        }
    }

    /** The agent that waits with this step is told next that it may. */
    void goes(@NonNull String callId, @NonNull AgentTool tool, @NonNull JSONObject args) {
        if (steps != null) steps.goes(callId);
        keepEarlier(callId, tool, args);
    }

    /** {@link #began}, and the user's word on it. */
    boolean asked(@NonNull String callId, @NonNull AgentTool tool, @NonNull JSONObject args, @NonNull Risk risk) {
        synchronized (oneAtATime) {
            onCall(callId, tool, args, risk);
            boolean yes = allows(tool, args, risk);
            if (!yes) {
                runs.remove(callId);
                stepOf.remove(callId);
            }
            return yes;
        }
    }

    @Override
    public boolean allows(@NonNull AgentTool tool, @NonNull JSONObject args, @NonNull Risk risk) {
        // A terminal the user shares asks in every mode, and a yes for the chat holds for that terminal (ADR 0075 §9),
        // but not for what asks each time.
        AssistantTerminalTools.Place where = tool instanceof AssistantTerminalTools.Tool
            ? ((AssistantTerminalTools.Tool) tool).place(args, context.get()) : null;
        int kept = (where == null || !where.usersOwn) && onlyLauncher(risk, tool.besidesLauncher(args, context.get())) ? LAUNCHER
            : tool.asksEachTime(args, context.get()) ? NEVER_KEPT : where != null && where.usersOwn ? where.pane
            : risk == Risk.ALWAYS ? NEVER_KEPT : place(tool.consent()) - (risk == Risk.DESTRUCTIVE ? LOSES : 0);
        if (kept != NEVER_KEPT && approvals.isAllowed(chatId, kept)) return true;
        // Opened before the card shows, so a quick tap finds it.
        approvals.open(messageId, job.steps.size());
        runs.remove(called);
        // A terminal is where the user took it: only what a whole path names is known to be there.
        Removal takes = risk != Risk.DESTRUCTIVE ? null : Removal.of(tool.summary(args, context.get()),
            path -> where == null || path.startsWith("/") || path.equals("~") || path.startsWith("~/") ? context.get().resolve(path) : null);
        become(job -> job.lastAsks(yes(kept), takes));
        boolean yes = awaits(kept, stopped);
        if (yes) {
            runs.put(called, risk);
            if (steps != null) steps.goes(called);
            // The user may have changed it while they were asked.
            if (!agents) keepEarlier(called, tool, args);
        }
        become(job -> job.lastBecame(yes ? AssistantJob.State.RUNNING : AssistantJob.State.REFUSED, null, ""));
        return yes;
    }

    /**
     * Where {@link AssistantApprovals} keeps "Always allow" for a kind of call. Below zero, where
     * no pane is: a terminal the user shares keeps its own under the pane's number.
     */
    private static int place(@NonNull String consent) {
        switch (consent) {
            case "files":
                return -2;
            case "settings":
                return LAUNCHER;
            case "terminal":
                return -4;
            case "agents":
                return -6;
            default:
                if (!consent.startsWith("extension:")) return -5;
                return EXTENSION_PLACES.computeIfAbsent(consent, name -> NEXT_EXTENSION_PLACE.getAndAdd(-1000));
        }
    }

    /** What the running tool printed, as it comes. Any thread. */
    void onProgress(@NonNull String piece) {
        synchronized (printed) {
            printed.append(piece);
            if (printed.length() > PROGRESS_CHARS) printed.delete(0, printed.length() - AssistantJob.KEPT_OUTPUT_CHARS);
            if (showsSoon) return;
            long wait = Math.min(PROGRESS_MS, lastProgressMs + PROGRESS_MS - System.currentTimeMillis());
            if (wait > 0L) {
                // It may be the last for long: a program prints what it does and then does it.
                showsSoon = true;
                SOON.schedule(this::showPrinted, wait, java.util.concurrent.TimeUnit.MILLISECONDS);
                return;
            }
        }
        showPrinted();
    }

    private void showPrinted() {
        synchronized (printed) {
            showsSoon = false;
            lastProgressMs = System.currentTimeMillis();
        }
        become(job -> {
            // Read here: by now it may be another call that runs, which has printed nothing.
            String shown;
            synchronized (printed) {
                shown = printed.toString();
            }
            for (int i = job.steps.size() - 1; i >= 0; i--) {
                if (job.steps.get(i).state == AssistantJob.State.RUNNING) return job.became(i, AssistantJob.State.RUNNING, null, shown);
            }
            return job;
        });
    }

    @Override
    public void onResult(@NonNull String callId, @NonNull ToolResult result) {
        runs.remove(callId);
        if (steps != null) steps.ended(callId);
        String[] over = writesOver.get(callId);
        // A file the step took away as well, as a move does, leaves nothing to change places with.
        boolean stands = over != null && !result.error && result.ran == ToolResult.Ran.YES && new java.io.File(over[0]).isFile();
        String[] kept = stands ? writesOver.remove(callId) : null;
        forgetEarlier(callId);
        String left = kept == null ? "" : EarlierFiles.mark(new java.io.File(kept[0]));
        become(job -> {
            Integer at = stepOf.get(callId);
            AssistantJob next = ended(job, callId, result);
            return kept == null || at == null || at >= next.steps.size() ? next : next.earlier(at, new AssistantJob.Earlier(kept[0], kept[1], left, false));
        });
    }

    /** {@code job} with the call's step ended. */
    private AssistantJob ended(AssistantJob job, String callId, ToolResult result) {
        Integer at = stepOf.remove(callId);
        AssistantJob.Step last = at == null || at >= job.steps.size() ? null : job.steps.get(at);
        // A call that was refused, or never begun, has no step that runs.
        if (last == null || last.state != AssistantJob.State.RUNNING) return job;
        leftRunning |= types && result.ran == ToolResult.Ran.YES;
        // What a program printed is the user's to read; what a file or a search returned is the model's. Why it failed is both's.
        boolean shown = last.kind == AssistantJob.Kind.COMMAND || last.kind == AssistantJob.Kind.PROGRAM || result.error;
        AssistantJob.State state = stopped.getAsBoolean() || result.ran == ToolResult.Ran.UNSEEN ? AssistantJob.State.STOPPED
            : result.ran == ToolResult.Ran.NO ? AssistantJob.State.REFUSED : AssistantJob.State.DONE;
        boolean failed = result.error && result.ran == ToolResult.Ran.YES;
        // "launcherctl start web": the user is offered the way there, as with the Assistant's own tools.
        AssistantShells.Worked in = last.kind != AssistantJob.Kind.PROGRAM ? null : AssistantShells.shared().workedIn(chatId, last.startedMs);
        if (in != null) job = job.worksIn(at, in.name, in.pane);
        if (result.chat > 0L) job = job.about(at, result.chat);
        if (last.kind == AssistantJob.Kind.SIGHT && !result.images.isEmpty()) job = job.in(at, result.images.get(0).path);
        return job.became(at, state, result.exitCode != null ? result.exitCode : failed ? Integer.valueOf(1) : null,
            last.kind == AssistantJob.Kind.CHOICE ? last.output : !shown ? "" : result.printed != null ? result.printed : result.text);
    }

    /** Whether this answer ran or typed something in a terminal, which may still go on there. */
    boolean leftRunning() {
        return leftRunning;
    }

    /** The answer ended, however: nothing of it still asks or runs. */
    void end() {
        LIVE.remove(chatId, this);
        runs.clear();
        for (String callId : new java.util.ArrayList<>(writesOver.keySet())) forgetEarlier(callId);
        become(AssistantJob::ended);
    }

    /** Each change is made of the job as it is then: what a program prints comes on a thread of its own. */
    private synchronized void become(@NonNull UnaryOperator<AssistantJob> change) {
        AssistantJob next = change.apply(job);
        if (next == job) return;
        job = next;
        onChange.accept(next);
    }
}
