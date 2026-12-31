package com.termux.app.assistant;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.TaiCallerRequests;
import com.termux.app.assistant.agent.AgentHooks;
import com.termux.app.assistant.agent.AgentLoop;
import com.termux.app.assistant.agent.AgentTranscript;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolRegistry;
import com.termux.app.assistant.extensions.AssistantExtensions;
import com.termux.app.assistant.extensions.ExtensionAnswer;
import com.termux.app.assistant.mood.MoodTag;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Has an online model answer as an agent (ADR 0078): it is given the chat with all its tools were asked and
 * returned, and works with them until it answers in words. Each step is kept as it is made.
 */
final class AgentAnswer {
    private static final String LOG_TAG = "AssistantEngine";

    private final AnswerKit kit;
    private final Generation g;
    private final AssistantAgent agent;
    private final String modelId;
    private final List<AssistantMessage> stored;
    private final boolean tells;
    /** What is sent holds words of the user's notifications, from a summary earlier in the chat. */
    private final boolean tellsNotifications;
    private final Supplier<List<JSONObject>> news;
    private final Runnable awaitsAgents;

    /**
     * @param stored       what stands in the chat before the answer
     * @param tells        whether a summary of the notifications in it may be sent on
     * @param news         how the agents the chat gave work to ended, each told once
     * @param awaitsAgents returns when there is news of one, or something else to do
     */
    AgentAnswer(@NonNull AnswerKit kit, @NonNull Generation g, @NonNull AssistantAgent agent, @NonNull List<AssistantMessage> stored,
                boolean tells, @NonNull Supplier<List<JSONObject>> news, @NonNull Runnable awaitsAgents) {
        this.kit = kit;
        this.g = g;
        this.agent = agent;
        this.modelId = Objects.requireNonNull(g.modelId);
        this.stored = stored;
        this.tells = tells;
        boolean told = false;
        if (tells) for (AssistantMessage m : stored) told |= AssistantMissed.isCard(m.card);
        this.tellsNotifications = told;
        this.news = news;
        this.awaitsAgents = awaitsAgents;
    }

    /** Null when the server takes no tools after all: nothing of it stays, and the model is to be answered another way. */
    @Nullable
    AnswerEnd make() {
        agent.prepare();
        agent.keepMemory(g.chatId);
        keepExpansion();
        String name = AnswerKit.nameOf(modelId);
        AgentTranscript transcript = SentHistory.transcript(stored, kit.store.agentSteps(g.chatId), tells);
        boolean boxed = agent.inSandbox(g.chatId);
        ToolRegistry tools = agent.tools(boxed);
        AssistantTerminal shell = kit.terminal;
        String shown = shell == null || boxed ? null : AssistantTerminalTools.shown(shell.shared(g.chatId), agent.window(name));
        if (shown != null) {
            // With this request only: the chat keeps no copy of the user's screen. Their terminal is in reach from the start.
            transcript.addUser(AssistantTerminalTools.SHARED + "\n\n" + shown);
            agent.activated(g.chatId).addAll(AssistantTerminalTools.NAMES);
        }
        transcript.keepWith(message -> {
            if (!tells) SentHistory.madeWithoutNotifications(message);
            g.keep(message);
        });
        ToolContext[] made = new ToolContext[1];
        AssistantAgentTurn turn = new AssistantAgentTurn(kit.approvals, g.chatId, g.live.messageId(), g.live::stopped,
            g.live::worked, g.live::stepSaid, g.live::forgetThought, () -> made[0]).answersFor(agent::mode).keepsIn(kit.earlier)
            .hears(() -> !g.sent.isEmpty());
        g.live.works(turn);
        String project = kit.store.folder(g.chatId);
        ToolContext context = context(turn, boxed, project);
        made[0] = context;
        String system = agent.system(g.chatId, name, kit.moodLine(modelId), project);
        g.live.begins();
        Supplier<String> chosenModel = () -> {
            // Another service may have been chosen, which knows nothing of the old one's model.
            String chosen = kit.modelId();
            return chosen == null ? modelId : chosen;
        };
        AssistantExtensions extensions = kit.extensions;
        ExtensionAnswer more = null;
        if (extensions != null) {
            String prompt = system;
            int window = agent.window(name);
            Set<String> activated = context.activated;
            more = extensions.answer(g.chatId, g.live.messageId(), new ExtensionAnswer.About(tools, activated,
                () -> AnswerKit.nameOf(chosenModel.get()), window, () -> AgentLoop.contextOf(transcript, prompt, tools, activated,
                    window, agent.compaction()), agent::takesImages), g.extensionsLoaded, g.live::stopped);
        }
        AgentLoop.Outcome outcome;
        boolean aborted = true;
        try {
            if (more != null) system = more.start(SentHistory.asked(SentHistory.withoutCards(stored, tells)), system);
            outcome = new AgentLoop(g.requests.ofLoop(this::check), g.requests.ofSummary(this::check), tools).run(
                new AgentLoop.Request(chosenModel, system, agent.window(name), AssistantAgent.MAX_STEPS, agent.mode(), agent.compaction(),
                    agent.options()).steeredBy(g.sent::next).told(news, awaitsAgents).seeing(agent::takesImages),
                transcript, context, turn, turn, more != null ? more : AgentHooks.NONE);
            aborted = outcome.end == AgentLoop.End.STOPPED;
        } finally {
            // Also when the loop throws: the extensions would else take the chat to be answering still.
            if (more != null) more.end(aborted);
        }
        turn.end();
        if (g.requests.toolsRefused() && !outcome.worked && !g.live.stopped() && modelId.equals(kit.modelId())) {
            Log.i(LOG_TAG, "The model takes no tools; asking again without");
            kit.refusedTools(modelId);
            g.sent.askAgain(g.live.messageId());
            kit.store.deleteAgentSteps(g.live.messageId());
            g.live.startOver();
            g.requests.startOver();
            return null;
        }
        return ended(outcome);
    }

    @NonNull
    private ToolContext context(@NonNull AssistantAgentTurn turn, boolean boxed, @Nullable String project) {
        ToolContext context = new ToolContext(g.chatId, g.live.messageId(), agent.folder(g.chatId), agent.outputs(g.chatId), agent.home,
            g.live::stopped, turn::onProgress, agent.activated(g.chatId)).keepingImagesIn(kit.imagesOf(g.chatId));
        if (project != null) context = context.startingIn(new File(project));
        if (boxed) context = agent.intoSandbox(context, project == null ? null : new File(project));
        context.asks = turn::asksWithin;
        return context;
    }

    @NonNull
    private AnswerEnd ended(@NonNull AgentLoop.Outcome outcome) {
        switch (outcome.end) {
            case STOPPED:
                return AnswerEnd.STOPPED;
            case ENDED_BY_TOOL:
                // The tool's result was the answer: there may be no words.
                return AnswerEnd.complete(null, null);
            case FAILED:
                String code = g.requests.errorCode();
                return AnswerEnd.failed(code != null ? code : AssistantMessage.ERROR_OTHER);
            case EMPTY:
                if (g.live.saidLength() == 0) return AnswerEnd.failed(AssistantMessage.ERROR_EMPTY_ANSWER);
                // What it said while it worked is the answer.
                // fall through
            default:
                MoodTag mood = g.live.mood();
                // A tag alone is no answer.
                if (!g.live.tidy()) return AnswerEnd.failed(AssistantMessage.ERROR_EMPTY_ANSWER);
                return AnswerEnd.complete(mood, outcome.end == AgentLoop.End.CUT_OFF ? AssistantMessage.NOTE_CUT_OFF : null);
        }
    }

    /**
     * Before each request: a command can wait long for the user's word, and another model
     * may have been chosen meanwhile. The answer stops where it may not go on: a model on the phone
     * cannot take what it did so far, and a summary of the notifications goes only where the user lets it.
     */
    private void check() throws IOException {
        String asked = kit.modelId();
        AssistantMissedSource notifications = kit.missed;
        boolean may = asked == null || TaiCallerRequests.isRemoteModel(asked);
        if (tellsNotifications) may &= notifications != null && Boolean.TRUE.equals(notifications.sends());
        if (may) return;
        g.live.stop();
        throw new IOException("stopped");
    }

    /**
     * A question that is a command ({@code /name}) is sent to the model as what it stands for. That text is kept
     * with the question the first time, so the chat is sent the same way from then on; the chat shows what was typed.
     */
    private void keepExpansion() {
        AssistantMessage question = null;
        for (AssistantMessage m : stored) if (m.isUser()) question = m;
        if (question == null || !question.text.startsWith("/") || kit.store.agentSteps(g.chatId).containsKey(question.id)) return;
        String expanded = agent.expand(g.chatId, question.text);
        if (expanded != null) kit.store.appendAgentStep(g.chatId, question.id, AssistantAgentTurn.expansion(expanded));
    }
}
