package com.termux.app.assistant;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.AgentLoop;
import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.AgentTranscript;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolResult;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * One agent answer as the page sees it: each call is a step of the answer's job, a call that asks
 * waits on the step's card for the user's word, and what a running tool prints shows on its step.
 * It stands between the loop, which knows no page, and the job and approvals the page already draws.
 */
final class AssistantAgentTurn implements AgentLoop.Gate, AgentLoop.Listener {
    /** Where {@link AssistantApprovals} keeps "Allow for this chat" for changing the user's own files. */
    private static final int OWN = 0;
    /** And for what loses something of theirs: a yes to changing files is no yes to deleting them. */
    private static final int LOSES = -2;
    /** A place nothing is ever looked up under: a yes to what asks in every mode is for that once. */
    private static final int NEVER_KEPT = -1;
    /** How often a running step's output reaches the page. */
    private static final long PROGRESS_MS = 150L;
    private static final int PROGRESS_CHARS = 2 * AssistantJob.KEPT_OUTPUT_CHARS;

    @NonNull private final AssistantApprovals approvals;
    private final long chatId;
    private final long messageId;
    @NonNull private final BooleanSupplier stopped;
    @NonNull private final Consumer<AssistantJob> onChange;
    /** The step's words are whole: what was streamed so far is no longer the newest. */
    @NonNull private final Runnable onStep;
    @NonNull private volatile AssistantJob job = AssistantJob.NONE;
    private final StringBuilder printed = new StringBuilder();
    private long lastProgressMs;

    AssistantAgentTurn(@NonNull AssistantApprovals approvals, long chatId, long messageId, @NonNull BooleanSupplier stopped,
                       @NonNull Consumer<AssistantJob> onChange, @NonNull Runnable onStep) {
        this.approvals = approvals;
        this.chatId = chatId;
        this.messageId = messageId;
        this.stopped = stopped;
        this.onChange = onChange;
        this.onStep = onStep;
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
                transcript.addUser(message.text);
                continue;
            }
            List<String> kept = steps.get(message.id);
            if (kept != null && !kept.isEmpty()) {
                for (String json : kept) {
                    try {
                        transcript.addKept(new JSONObject(json));
                    } catch (JSONException ignored) {
                        // A step that cannot be read is left out; the chat is mended below.
                    }
                }
            } else if (!message.text.trim().isEmpty() && (AssistantMessage.STATE_COMPLETE.equals(message.state)
                || AssistantMessage.STATE_STOPPED.equals(message.state))) {
                transcript.addAnswer(message.text);
            }
        }
        return transcript;
    }

    @NonNull
    AssistantJob job() {
        return job;
    }

    @Override
    public void onStep(@NonNull String said) {
        onStep.run();
    }

    @Override
    public void onCall(@NonNull String callId, @NonNull AgentTool tool, @NonNull JSONObject args, @NonNull Risk risk) {
        synchronized (printed) {
            printed.setLength(0);
        }
        become(job.with(tool.summary(args), AssistantJob.State.RUNNING, null, 0, false));
    }

    @Override
    public boolean allows(@NonNull AgentTool tool, @NonNull JSONObject args, @NonNull Risk risk) {
        int kept = risk == Risk.ALWAYS ? NEVER_KEPT : risk == Risk.DESTRUCTIVE ? LOSES : OWN;
        if (kept != NEVER_KEPT && approvals.isAllowed(chatId, kept)) return true;
        // Opened before the card shows, so a quick tap finds it.
        approvals.open(messageId, job.steps.size());
        become(job.lastBecame(AssistantJob.State.ASKING, null, ""));
        boolean yes = approvals.await(chatId, kept, messageId, stopped);
        become(job.lastBecame(yes ? AssistantJob.State.RUNNING : AssistantJob.State.REFUSED, null, ""));
        return yes;
    }

    /** What the running tool printed, as it comes. Any thread. */
    void onProgress(@NonNull String piece) {
        String shown;
        synchronized (printed) {
            printed.append(piece);
            if (printed.length() > PROGRESS_CHARS) printed.delete(0, printed.length() - AssistantJob.KEPT_OUTPUT_CHARS);
            long now = System.currentTimeMillis();
            if (now - lastProgressMs < PROGRESS_MS) return;
            lastProgressMs = now;
            shown = printed.toString();
        }
        AssistantJob.Step last = job.last();
        if (last != null && last.state == AssistantJob.State.RUNNING) become(job.lastBecame(AssistantJob.State.RUNNING, null, shown));
    }

    @Override
    public void onResult(@NonNull String callId, @NonNull ToolResult result) {
        AssistantJob.Step last = job.last();
        // A call that was refused, or never begun, has no step that runs.
        if (last == null || last.state != AssistantJob.State.RUNNING) return;
        become(job.lastBecame(stopped.getAsBoolean() ? AssistantJob.State.STOPPED : AssistantJob.State.DONE,
            result.exitCode != null ? result.exitCode : result.error ? Integer.valueOf(1) : null, result.text));
    }

    /** The answer ended, however: nothing of it still asks or runs. */
    void end() {
        AssistantJob ended = job.ended();
        if (ended != job) become(ended);
    }

    private synchronized void become(@NonNull AssistantJob next) {
        job = next;
        onChange.accept(next);
    }
}
