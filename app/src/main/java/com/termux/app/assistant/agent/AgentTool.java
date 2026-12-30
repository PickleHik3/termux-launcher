package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * One thing the model can call. A tool says what it is, how risky one call of it would be, and does
 * it. It never asks the user itself: the loop does, from {@link #risk}.
 */
public interface AgentTool {
    /** The name the model calls it by: lower case, digits and underscores. */
    @NonNull String name();

    /** What it does and when to use it, for the model. */
    @NonNull String description();

    /** The JSON schema of its arguments ({@code type: object}). */
    @NonNull JSONObject parameters() throws JSONException;

    /** What this call would do. Must be cheap and change nothing. */
    @NonNull Risk risk(@NonNull JSONObject args, @NonNull ToolContext context);

    /**
     * Why this call cannot be done as it is written, for the model; null when it can. Looked at before
     * the user is asked: nobody is asked about what would not run, or what the card could not show.
     */
    @Nullable default String refusal(@NonNull JSONObject args, @NonNull ToolContext context) {
        return null;
    }

    /** Does it. A throw is told to the model as the call's error, with the exception's message. */
    @NonNull ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) throws Exception;

    /**
     * Whether a call of it that only reads may run while others do: it shares nothing with them, watches
     * {@code cancelled} and prints no progress, which has only one step to go to.
     */
    default boolean parallelSafe() {
        return false;
    }

    /** One line on this call for the user to read: what it would run or touch. Never sent to the model. */
    @NonNull default String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
        Object path = args.opt("path");
        return path instanceof String ? name() + " " + path : name();
    }

    /** The file this call writes over, before it is made; null for a tool that writes over none, and where there is none yet. */
    @Nullable default java.io.File writesOver(@NonNull JSONObject args, @NonNull ToolContext context) {
        return null;
    }

    /** How many lines this call gives a file and how many it takes from it, before it is made; null for a tool that changes none. */
    @Nullable default int[] linesChanged(@NonNull JSONObject args, @NonNull ToolContext context) {
        return null;
    }

    /**
     * What a yes "for this chat" to one of its calls covers, by name: a yes to changing files is
     * none to changing settings.
     */
    @NonNull default String consent() {
        return "files";
    }

    /** Whether a yes to this call is for this call alone, so that none "for this chat" is offered or counts. */
    default boolean asksEachTime(@NonNull JSONObject args, @NonNull ToolContext context) {
        return false;
    }

    /**
     * What of a call has to be known word for word also once the chat before it was summed up or left out;
     * {@code arguments} are as the model wrote them. Null for a call that says nothing of the kind, empty for
     * one after which nothing stands any more. The newest call that says anything counts, of all tools.
     */
    @Nullable default String standing(@NonNull String arguments) {
        return null;
    }

    /** True for a tool that is not sent with every request: {@code tool_search} brings it in. */
    default boolean deferred() {
        return false;
    }

    /** False while the user has it switched off: the model is not told of it, and cannot call it. */
    default boolean switchedOn() {
        return true;
    }

    /** More words {@code tool_search} finds a deferred tool by. */
    @NonNull default String keywords() {
        return "";
    }
}
