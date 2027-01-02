package com.termux.app.assistant;

import android.util.Log;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.AgentImage;
import com.termux.app.assistant.agent.AgentSteer;
import com.termux.app.assistant.agent.AgentTranscript;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.link.AgentEnd;

import org.json.JSONObject;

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
            g.live::worked, g.live::stepSaid, () -> { }, () -> made[0]).answersFor(agent::mode).keepsOfAgentsIn(kit.earlier).changesIn(kit.changes);
        g.live.works(turn);
        ToolContext context = context(agent, turn, other);
        made[0] = context;
        Chat chat = new Chat(other, turn);
        AgentChatHost host = new AgentChatHost(chat, agent.tools(false), context, agent::mode, turn);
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
            return failed(String.valueOf(e.getMessage())).leaving(chat.unanswered());
        }
        turn.end();
        if (g.live.stopped() || end.how == AgentEnd.How.STOPPED) return AnswerEnd.STOPPED;
        if (end.how == AgentEnd.How.FAILED) return failed(end.why).leaving(chat.unanswered());
        if (g.live.text().trim().isEmpty() && turn.job().isEmpty()) return AnswerEnd.failed(AssistantMessage.ERROR_EMPTY_ANSWER).leaving(chat.unanswered());
        return AnswerEnd.complete(null);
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
        context.settled = kit::isSetAlready;
        return context;
    }

    /** A question sent into the answer, as the agent hears it. */
    private static final class Heard {
        @NonNull final String text;
        /** What was kept of it. */
        @NonNull final String step;
        /** The agent has it; and has taken it in, where it tells that. */
        boolean given, taken;
        /** How much the agent had begun to say and done by then. */
        int begun, steps;

        Heard(@NonNull String text, @NonNull String step) {
            this.text = text;
            this.step = step;
        }
    }

    /** What the agent says, into its chat. */
    private final class Chat implements AgentChatHost.Chat {
        private final StartedAgent other;
        private final AssistantAgentTurn turn;
        private final List<Heard> heard = new ArrayList<>();
        /** How often it began to speak: what it was saying when a question came is no word to that one. */
        private int begun;
        /** The steps there were at its last words. */
        private int spokeAt;
        /** It says what it takes in: what it did not say so of, it has not begun on. */
        private boolean tells;

        Chat(@NonNull StartedAgent other, @NonNull AssistantAgentTurn turn) {
            this.other = other;
            this.turn = turn;
        }

        @Override public void session(@NonNull String id) {
            if (!id.equals(other.session)) kit.store.setAgentSession(g.chatId, id);
        }

        @Override public void says(@NonNull String words) {
            g.live.started();
            int steps = g.stepsDone();
            if (begun == 0 || steps != spokeAt || words.startsWith("\n\n")) begun++;
            spokeAt = steps;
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
                JSONObject step = AgentTranscript.steered(steer.typed, steer.images);
                g.keep(step);
                String text = withPictures(steer.typed, steer.images);
                heard.add(new Heard(text, step.toString()));
                texts.add(text);
            }
            return texts;
        }

        @Override public void given(@NonNull List<String> texts) {
            for (String text : texts) for (Heard each : heard) {
                if (each.given || !each.text.equals(text)) continue;
                each.given = true;
                from(each);
                break;
            }
        }

        @Override public void taken(@NonNull String text) {
            tells = true;
            Heard its = null;
            for (Heard each : heard) {
                if (!each.given || each.taken) continue;
                boolean same = each.text.equals(text);
                // They come in order, and one may come in other words: a command, written out.
                if (same || its == null && !text.isEmpty()) its = each;
                if (same) break;
            }
            if (its == null) return;
            its.taken = true;
            from(its);
        }

        /** What the agent says and does after this may be for {@code its}. */
        private void from(Heard its) {
            its.begun = begun;
            its.steps = g.stepsDone();
        }

        @Override public void returned(@NonNull List<String> texts) {
            // The newest of those alike: the others it has.
            for (String text : texts) for (int i = heard.size() - 1; i >= 0; i--) {
                Heard each = heard.get(i);
                if (!each.given || each.taken || !each.text.equals(text)) continue;
                each.given = false;
                break;
            }
        }

        /** What the agent never got or took in, or began to say and do nothing after. */
        @NonNull List<String> unanswered() {
            List<String> out = new ArrayList<>();
            for (Heard each : heard) {
                if (!each.given || tells && !each.taken || each.begun == begun && each.steps == g.stepsDone()) out.add(each.step);
            }
            return out;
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
