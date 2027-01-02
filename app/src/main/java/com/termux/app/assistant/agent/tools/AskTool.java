package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentImage;
import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Has the user choose (ADR 0092 §6): one question with a few answers to tap, over the text field, where they can also
 * answer in their own words. The call waits for as long as they take. What models know as a question to the user has
 * its options as words or as objects with a label; both are read. An option may be shown: it names the file of a picture.
 */
public final class AskTool implements AgentTool {
    public static final String NAME = "ask_user";
    private static final int CHOICES_LEAST = 2, CHOICES_MOST = 6;
    private static final int QUESTION_CHARS = 300, CHOICE_CHARS = 80, MEANS_CHARS = 160, PATH_CHARS = 1024;
    private static final String WRONG = "The user was not asked: question is one short question, and options are " + CHOICES_LEAST + " to "
        + CHOICES_MOST + " different answers of a few words each.";
    private static final String NO_PICTURE = "The user was not asked: there is no picture at ";
    private static final String OWN_WORDS = "The user answers in their own words: read their next message.";
    private static final String NOBODY = "The user did not answer.";

    /** Has the user asked what the running call asks. */
    public interface Asks {
        /** What they chose, "" when they say it in a message of their own, which comes next; null for no answer. */
        @Nullable String ask(@NonNull ToolContext context);
    }

    @NonNull private final Asks asks;

    public AskTool(@NonNull Asks asks) {
        this.asks = asks;
    }

    @NonNull @Override public String name() {
        return NAME;
    }

    @NonNull @Override public String description() {
        return "Ask the user to choose, and wait for it: for a decision that is theirs, changes what you do next, and is not "
            + "answered by the files, the chat or a sensible default. They tap one of the options or answer in their own words. "
            + "One question a call. The question is shown to them: don't also write it. Not for permission: a call that needs "
            + "their word is asked about by itself.";
    }

    @NonNull @Override public JSONObject parameters() throws JSONException {
        JSONObject option = new Schema().string("label", "The answer, in a few words", true)
            .string("description", "What it means or costs, where the words do not say it", false)
            .string("picture", "A picture file that shows it: it stands over the words", false).build();
        return new Schema().string("question", "One short question", true)
            .property("options", new JSONObject().put("type", "array").put("items", option)
                .put("description", CHOICES_LEAST + " to " + CHOICES_MOST + ", the one you would take first"), true).build();
    }

    @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
        return Risk.READ;
    }

    @Nullable @Override public String refusal(@NonNull JSONObject args, @NonNull ToolContext context) {
        List<String> choices = choices(args, context);
        if (line(args.optString("question"), QUESTION_CHARS).isEmpty() || choices.size() < CHOICES_LEAST || choices.size() > CHOICES_MOST) return WRONG;
        for (String each : choices) {
            String[] said = each.split("\t", 3);
            if (said.length == 3 && !isPicture(new File(said[2]))) return NO_PICTURE + context.nameOf(new File(said[2])) + ".";
        }
        return null;
    }

    private static boolean isPicture(@NonNull File file) {
        try {
            return file.isFile() && AgentImage.isPicture(file);
        } catch (IOException e) {
            return false;
        }
    }

    /** The question, and under it a line for each answer: its words, after a tab what it means, and after another its picture's file. */
    @NonNull @Override public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
        StringBuilder out = new StringBuilder(line(args.optString("question"), QUESTION_CHARS));
        for (String choice : choices(args, context)) out.append('\n').append(choice);
        return out.toString();
    }

    @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) {
        String chosen = asks.ask(context);
        return chosen == null ? ToolResult.error(NOBODY) : ToolResult.ok(chosen.isEmpty() ? OWN_WORDS : "The user chose: " + chosen);
    }

    @NonNull
    private static List<String> choices(@NonNull JSONObject args, @NonNull ToolContext context) {
        Object sent = args.has("options") ? args.opt("options") : args.opt("choices");
        JSONArray list = sent instanceof JSONArray ? (JSONArray) sent : null;
        if (sent instanceof String) {
            // The list written as text, as some models do with whatever is no plain value.
            try {
                list = new JSONArray((String) sent);
            } catch (JSONException e) {
                return new ArrayList<>();
            }
        }
        Set<String> words = new LinkedHashSet<>();
        List<String> out = new ArrayList<>();
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject each = list.optJSONObject(i);
            String choice = line(each == null ? list.optString(i) : said(each, each.isNull("label") ? "title" : "label"), CHOICE_CHARS);
            // Two alike are one: nobody could tell which was tapped.
            if (choice.isEmpty() || !words.add(choice)) continue;
            String means = each == null ? "" : line(said(each, "description"), MEANS_CHARS);
            String picture = each == null ? "" : said(each, "picture").trim();
            out.add(!picture.isEmpty() ? choice + "\t" + means + "\t" + line(context.resolve(picture).getPath(), PATH_CHARS)
                : means.isEmpty() ? choice : choice + "\t" + means);
        }
        return out;
    }

    /** Some models send null for what they leave out. */
    @NonNull
    private static String said(@NonNull JSONObject choice, @NonNull String field) {
        return choice.isNull(field) ? "" : choice.optString(field);
    }

    @NonNull
    private static String line(@NonNull String said, int most) {
        String line = said.trim().replaceAll("\\s+", " ");
        return line.length() <= most ? line : line.substring(0, most - 1) + "…";
    }
}
