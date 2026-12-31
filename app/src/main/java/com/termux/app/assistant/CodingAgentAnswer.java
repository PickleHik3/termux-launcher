package com.termux.app.assistant;

import android.util.Log;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.AgentImage;
import com.termux.app.assistant.agent.AgentSteer;
import com.termux.app.assistant.agent.AgentTranscript;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.link.AgentEnd;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Has a coding agent answer in its own chat (ADR 0091), by the rules an answer of the Assistant's has. */
final class CodingAgentAnswer {
    private static final String LOG_TAG = "AssistantEngine";
    /** What an agent is told before its first task. */
    private static final String AT_WORK = "You work in the background, started from Termux Launcher on the user's Android phone. Nobody watches while "
        + "you work. If you cannot go on without an answer, end with the question. When you are done, end with a short summary: what you "
        + "did, what you found, and what is left.\n\nYour task:\n\n";

    private final AnswerKit kit;
    private final Generation g;
    private final AgentLinks links;
    private final List<AssistantMessage> stored;

    /** @param stored what stands in the chat before the answer */
    CodingAgentAnswer(@NonNull AnswerKit kit, @NonNull Generation g, @NonNull AgentLinks links, @NonNull List<AssistantMessage> stored) {
        this.kit = kit;
        this.g = g;
        this.links = links;
        this.stored = stored;
    }

    @NonNull
    AnswerEnd make() {
        AssistantAgent agent = kit.agent;
        // As it is by now: the turn before this one may have given its conversation a name.
        StartedAgent other = kit.store.agentOf(g.chatId);
        AssistantMessage asked = stored.isEmpty() ? null : stored.get(stored.size() - 1);
        if (agent == null || other == null || asked == null) return AnswerEnd.failed(AssistantMessage.ERROR_OTHER);
        kit.store.setAgentNews(g.chatId, false);
        ToolContext[] made = new ToolContext[1];
        AssistantAgentTurn turn = new AssistantAgentTurn(kit.approvals, g.chatId, g.live.messageId(), g.live::stopped,
            g.live::worked, g.live::stepSaid, () -> { }, () -> made[0]).answersFor(agent::mode);
        g.live.works(turn);
        ToolContext context = context(agent, turn, other);
        made[0] = context;
        AgentChatHost host = new AgentChatHost(new Chat(other, turn), agent.tools(false), context, agent::mode, turn);
        String text = withPictures(asked.text, AgentImage.read(asked.images));
        g.live.begins();
        AgentEnd end;
        try {
            if (!context.workDir.isDirectory() && !context.workDir.mkdirs()) throw new IOException("There is no folder " + context.workDir);
            end = links.turn(other, context.workDir, other.session == null && !other.usersOwn() ? AT_WORK + text : text, host,
                g.requests::stoppedBy);
        } catch (IOException e) {
            turn.end();
            Log.w(LOG_TAG, "The agent did not start: " + e.getMessage());
            return failed(String.valueOf(e.getMessage()));
        }
        turn.end();
        // What the filter held back joins its words.
        g.live.mood();
        if (g.live.stopped() || end.how == AgentEnd.How.STOPPED) return AnswerEnd.STOPPED;
        if (end.how == AgentEnd.How.FAILED) return failed(end.why);
        if (g.live.text().trim().isEmpty() && turn.job().isEmpty()) return AnswerEnd.failed(AssistantMessage.ERROR_EMPTY_ANSWER);
        return AnswerEnd.complete(null, null);
    }

    @NonNull
    private ToolContext context(@NonNull AssistantAgent agent, @NonNull AssistantAgentTurn turn, @NonNull StartedAgent other) {
        String project = kit.store.folder(g.chatId);
        // In the folder of the chat that started it, it is at home as that chat is.
        File parents = other.parent > 0L ? agent.folder(other.parent) : null;
        File own = parents != null && parents.getPath().equals(project) ? parents : agent.folder(g.chatId);
        ToolContext context = new ToolContext(g.chatId, g.live.messageId(), own, agent.outputs(g.chatId), agent.home, g.live::stopped,
            piece -> { }, agent.activated(g.chatId)).keepingImagesIn(kit.imagesOf(g.chatId));
        if (project != null) context = context.startingIn(new File(project));
        context.asks = turn::asksWithin;
        return context;
    }

    /** What the agent says, into its chat. */
    private final class Chat implements AgentChatHost.Chat {
        private final StartedAgent other;
        private final AssistantAgentTurn turn;

        Chat(@NonNull StartedAgent other, @NonNull AssistantAgentTurn turn) {
            this.other = other;
            this.turn = turn;
        }

        @Override public void session(@NonNull String id) {
            if (!id.equals(other.session)) kit.store.setAgentSession(g.chatId, id);
        }

        @Override public void says(@NonNull String words) {
            g.live.started();
            // After a step the answer stands at a new paragraph already.
            g.live.says(g.live.text().isEmpty() && words.startsWith("\n\n") ? words.substring(2) : words);
        }

        @Override public void thinks(@NonNull String words) {
            g.live.started();
            g.live.thinks(words);
        }

        @NonNull @Override public List<String> heard() {
            List<String> texts = new ArrayList<>();
            for (AgentSteer steer : g.sent.next()) {
                // It stands after what the agent has said by then.
                turn.onStep("");
                g.keep(AgentTranscript.steered(steer.typed, steer.images));
                texts.add(withPictures(steer.typed, steer.images));
            }
            return texts;
        }
    }

    @NonNull
    private static AnswerEnd failed(@NonNull String why) {
        return AnswerEnd.failed(why.isEmpty() ? AssistantMessage.ERROR_OTHER : AssistantMessage.ERROR_AGENT + "@" + why);
    }

    /** An agent reads a picture as any other file. */
    @NonNull
    private static String withPictures(@NonNull String text, @NonNull List<AgentImage> images) {
        StringBuilder out = new StringBuilder(text);
        for (AgentImage image : images) out.append(image.asFile ? "\n\nFile: " : "\n\nPicture: ").append(image.path);
        return out.toString();
    }
}
