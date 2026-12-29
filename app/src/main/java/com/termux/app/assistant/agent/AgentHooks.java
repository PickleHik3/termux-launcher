package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.List;
import java.util.function.BiFunction;

/**
 * Where an answer of the {@link AgentLoop} can be listened to and changed, for extensions (ADR 0079).
 * {@link #NONE} does nothing and costs nothing. A hook can block a call or change what it is given, never
 * answer for the user: the loop judges what comes out of {@link #beforeCall} as it judges any call, and
 * the {@link AgentLoop.Gate} is not one of them.
 */
public interface AgentHooks {
    AgentHooks NONE = new AgentHooks() {
    };

    /** What {@link #beforeCall} says: run with these arguments, or do not run and tell the model why. */
    final class Verdict {
        @Nullable final JSONObject args;
        @Nullable final String blocked;

        private Verdict(@Nullable JSONObject args, @Nullable String blocked) {
            this.args = args;
            this.blocked = blocked;
        }

        @NonNull
        public static Verdict run(@NonNull JSONObject args) {
            return new Verdict(args, null);
        }

        @NonNull
        public static Verdict block(@NonNull String why) {
            return new Verdict(null, why);
        }
    }

    /** What stands for a chat's older part instead of the model's own summary. */
    final class Summary {
        @Nullable final String text;

        private Summary(@Nullable String text) {
            this.text = text;
        }

        @NonNull
        public static Summary of(@NonNull String text) {
            return new Summary(text);
        }

        /** Nothing is summed up this time. */
        @NonNull
        public static Summary cancel() {
            return new Summary(null);
        }
    }

    /** The tools of the next request and of the calls it makes. */
    @NonNull
    default ToolRegistry tools(@NonNull ToolRegistry fixed) {
        return fixed;
    }

    /** Given once: runs a call of a running tool ({@code ctx.executeTool}) through all a model's call goes through. */
    default void nested(@NonNull BiFunction<String, JSONObject, ToolResult> run) {
    }

    /** Messages to stand at the end of the chat before the next request, each {@code {role: "user", content, _tai_custom}}. */
    @NonNull
    default List<JSONObject> injected() {
        return Collections.emptyList();
    }

    /** The messages of a request, without its system message. */
    @NonNull
    default JSONArray context(@NonNull JSONArray messages) {
        return messages;
    }

    /** A request's body. Its model and that it streams stay as they were. */
    @NonNull
    default JSONObject payload(@NonNull JSONObject body) {
        return body;
    }

    default void turnStart(int turn) {
    }

    default void turnEnd(int turn) {
    }

    /** Words of the reply, as they come: no work may be done for each. */
    default void text(@NonNull String delta) {
    }

    /** A message joined the chat: the model's reply or a call's result, as the chat keeps it. */
    default void message(@NonNull JSONObject message) {
    }

    default void callStarted(@NonNull String callId, @NonNull String name, @NonNull JSONObject args) {
    }

    /** Before a call is looked at or asked about. */
    @NonNull
    default Verdict beforeCall(@NonNull String callId, @NonNull AgentTool tool, @NonNull JSONObject args) {
        return Verdict.run(args);
    }

    /** What a call that ran returned. */
    @NonNull
    default ToolResult afterCall(@NonNull String callId, @NonNull AgentTool tool, @NonNull JSONObject args, @NonNull ToolResult result) {
        return result;
    }

    /** Every call that started ends here, run or not. */
    default void callEnded(@NonNull String callId, @NonNull String name, @NonNull ToolResult result) {
    }

    /** Whether the answer ends with these calls' results, with no further word of the model. */
    default boolean endsAfter(@NonNull List<String> callIds) {
        return false;
    }

    /** True once after a summary was asked for. */
    default boolean sumUpNow() {
        return false;
    }

    /** Before {@code older} is summed up; null for the model to write the summary. */
    @Nullable
    default Summary beforeSumUp(@NonNull String older, int tokens) {
        return null;
    }

    default void summedUp(@NonNull String summary, boolean own) {
    }
}
