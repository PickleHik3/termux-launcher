package com.termux.app.assistant.agent;

import androidx.annotation.NonNull;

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

    /** Does it. A throw is told to the model as the call's error, with the exception's message. */
    @NonNull ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) throws Exception;

    /** One line on this call for the user to read: what it would run or touch. Never sent to the model. */
    @NonNull default String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
        Object path = args.opt("path");
        return path instanceof String ? name() + " " + path : name();
    }

    /**
     * What a yes "for this chat" to one of its calls covers, by name: a yes to changing files is
     * none to changing settings.
     */
    @NonNull default String consent() {
        return "files";
    }

    /** True for a tool that is not sent with every request: {@code tool_search} brings it in. */
    default boolean deferred() {
        return false;
    }

    /** More words {@code tool_search} finds a deferred tool by. */
    @NonNull default String keywords() {
        return "";
    }
}
