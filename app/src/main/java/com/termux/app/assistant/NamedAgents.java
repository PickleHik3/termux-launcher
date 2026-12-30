package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.launcherctl.TerminalsByName.Answer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;
import java.util.function.Supplier;

/**
 * {@link OtherAgents} for a program: what {@code launcherctl start NAME --agent}, and the commands that take a name after
 * it, come to where the name is a coding agent's and not a terminal's (ADR 0091). An owner is as there.
 */
final class NamedAgents {
    /** What one that is started gets to fail at once. */
    private static final long START_MS = 1_500L;

    /** Whoever keeps them; null while nothing has asked for the Assistant yet, and there are none then. */
    private final Supplier<OtherAgents> there;
    /** The same, made when it is not there yet. */
    private final Supplier<OtherAgents> made;
    private final LongConsumer opensChat;

    NamedAgents(@NonNull Supplier<OtherAgents> there, @NonNull Supplier<OtherAgents> made, @NonNull LongConsumer opensChat) {
        this.there = there;
        this.made = made;
        this.opensChat = opensChat;
    }

    /** Those the owner started. */
    @NonNull
    List<StartedAgent> of(long owner) {
        OtherAgents agents = there.get();
        return agents == null ? java.util.Collections.emptyList() : agents.of(owner);
    }

    @Nullable
    StartedAgent called(long owner, @NonNull String name) {
        for (StartedAgent each : of(owner)) if (each.name.equals(name)) return each;
        return null;
    }

    @NonNull
    Answer start(long owner, @NonNull String name, @NonNull String kind, @Nullable String model, @NonNull String task, @Nullable String cwd,
                 @NonNull BooleanSupplier gone) throws JSONException {
        OtherAgents agents = made.get();
        if (agents == null) return NamedTerminals.refused("not_ready", "The launcher is not ready yet: try again in a moment");
        if (cwd == null) return NamedTerminals.refused("bad_request", "In which folder? --cwd DIR");
        try {
            StartedAgent its = agents.start(owner, name, kind, model, task, new File(cwd), false, gone);
            OtherAgents.Stands stands = agents.await(its, START_MS, gone);
            String branch = agents.branch(its);
            Answer answer = answer(its, stands, false, branch == null ? "" : "; it works in " + agents.folder(its) + ", a worktree on the branch " + branch);
            answer.fields.put("cwd", agents.folder(its).getPath()).put("branch", branch == null ? JSONObject.NULL : branch);
            return answer;
        } catch (OtherAgents.Refused e) {
            return NamedTerminals.refused("refused", e.why());
        }
    }

    @NonNull
    Answer await(@NonNull StartedAgent its, long waitMs, @NonNull BooleanSupplier gone) throws JSONException {
        return answer(its, agents().await(its, waitMs, gone), true, "");
    }

    /** What it said last, whatever came of it. */
    @NonNull
    Answer read(@NonNull StartedAgent its) throws JSONException {
        OtherAgents.Stands stands = agents().stands(its);
        return new Answer(0, stands.words, says(its, stands), fields(its, stands).put("ok", true));
    }

    @NonNull
    Answer send(@NonNull StartedAgent its, @NonNull String text) throws JSONException {
        try {
            agents().send(its, text, false);
        } catch (OtherAgents.Refused e) {
            return NamedTerminals.refused("refused", e.why());
        }
        return new Answer(0, "", its.name + " has it", fields(its, agents().stands(its)).put("ok", true));
    }

    @NonNull
    Answer stop(@NonNull StartedAgent its) throws JSONException {
        agents().stop(its);
        return new Answer(0, "", its.name + " is stopped: launcherctl send " + its.name + " TEXT lets it go on",
            fields(its, agents().stands(its)).put("ok", true));
    }

    /** Its chat comes in front of the person. */
    @NonNull
    Answer show(@NonNull StartedAgent its) throws JSONException {
        opensChat.accept(its.chatId);
        return new Answer(0, "", its.name + " is in front", fields(its, agents().stands(its)).put("ok", true));
    }

    /** What {@code status} has of each: its name, how it stands, and the step it is at. */
    @NonNull
    String[] row(@NonNull StartedAgent its, @NonNull JSONArray all) throws JSONException {
        OtherAgents.Stands stands = agents().stands(its);
        all.put(fields(its, stands));
        return new String[] {its.name, how(stands), its.kind.title + (stands.step.isEmpty() ? "" : "  | " + NamedTerminals.brief(stands.step))};
    }

    /** One that the owner has came from here. */
    @NonNull
    private OtherAgents agents() {
        return java.util.Objects.requireNonNull(there.get());
    }

    /** {@code waited}: what still works then is an answer of its own. */
    @NonNull
    private static Answer answer(@NonNull StartedAgent its, @NonNull OtherAgents.Stands stands, boolean waited, @NonNull String more) throws JSONException {
        int exit = stands.works() ? waited ? NamedTerminals.GOES_ON : 0 : stands.state == OtherAgents.State.DONE ? 0 : 1;
        String note = says(its, stands) + more + (stands.works() ? ": launcherctl wait " + its.name + (waited ? " goes on waiting" : " waits for it") : "");
        return new Answer(exit, stands.words, note, fields(its, stands).put("ok", true));
    }

    @NonNull
    private static String says(@NonNull StartedAgent its, @NonNull OtherAgents.Stands stands) {
        return its.name + " (" + its.kind.title + ") " + (stands.state == OtherAgents.State.FAILED || stands.state == OtherAgents.State.WAITING
            || stands.state == OtherAgents.State.ASKS ? "" : "is ") + how(stands);
    }

    @NonNull
    private static String how(@NonNull OtherAgents.Stands stands) {
        switch (stands.state) {
            case RUNNING: return "at work";
            case ASKS: return "waits for the person's yes";
            case WAITING: return "waits for another agent to finish";
            case DONE: return "done";
            case FAILED: return "failed";
            default: return "stopped";
        }
    }

    @NonNull
    private static JSONObject fields(@NonNull StartedAgent its, @NonNull OtherAgents.Stands stands) throws JSONException {
        return new JSONObject().put("name", its.name).put("agent", its.kind.program).put("state", stands.state.name().toLowerCase(java.util.Locale.ROOT))
            .put("step", stands.step).put("output", stands.words);
    }
}
