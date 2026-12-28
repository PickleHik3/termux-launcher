package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;

/** Makes a file, or replaces all of one. */
public final class WriteTool implements AgentTool {
    @NonNull @Override public String name() {
        return "write";
    }

    @NonNull @Override public String description() {
        return "Create a file with this content, or replace the whole of an existing one; folders are made as needed. "
            + "To change part of a file use edit.";
    }

    @NonNull @Override public JSONObject parameters() throws JSONException {
        return new Schema().string("path", "The file to write", true)
            .string("content", "The whole content of the file", true).build();
    }

    /** The file, and under it the start of what it will hold. */
    @NonNull @Override public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
        String content = args.optString("content");
        String path = args.optString("path");
        // Over a file that is there, all of it goes: the card says so, not only what comes.
        File old = path.isEmpty() ? null : context.resolve(path);
        String replaces = "";
        if (old != null && old.isFile()) {
            int lines = 0;
            try {
                String text = Files.text(old, Files.MOST_EDIT_BYTES);
                lines = text.isEmpty() ? 0 : text.split("\n", -1).length - (text.endsWith("\n") ? 1 : 0);
            } catch (java.io.IOException | RuntimeException e) {
                lines = -1;
            }
            replaces = "\n- " + (lines < 0 ? "all of the file as it is" : "all " + lines + (lines == 1 ? " line" : " lines") + " of the file as it is");
        }
        return Preview.cut(name() + " " + path + replaces + (content.isEmpty() ? "" : "\n" + Preview.lines("+ ", content)));
    }

    /** A new file is a change wherever it lies; replacing one outside the chat's folder changes the user's own. */
    @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
        Object path = args.opt("path");
        if (!(path instanceof String)) return Risk.CHANGE;
        File file = context.resolve((String) path);
        if (OwnTerms.holds(file)) return Risk.ALWAYS;
        return file.exists() && !context.inWorkDir(file) ? Risk.OVERWRITE : Risk.CHANGE;
    }

    @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) throws Exception {
        File file = context.resolve(Schema.need(args, "path"));
        String content = Schema.need(args, "content");
        if (file.isDirectory()) return ToolResult.error(file + " is a folder.");
        boolean replaced = file.exists();
        Files.write(file, content);
        return ToolResult.ok((replaced ? "Replaced " : "Created ") + file + " ("
            + content.getBytes(StandardCharsets.UTF_8).length + " bytes).");
    }
}
