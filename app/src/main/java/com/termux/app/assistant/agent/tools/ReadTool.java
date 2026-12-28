package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolOutput;
import com.termux.app.assistant.agent.ToolResult;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Reads a text file, a part of it when it is long. */
public final class ReadTool implements AgentTool {
    @NonNull @Override public String name() {
        return "read";
    }

    @NonNull @Override public String description() {
        return "Read a text file. Long files come in parts of " + ToolOutput.MOST_LINES
            + " lines: continue with offset. Paths are absolute, start with ~, or are relative to the chat's folder.";
    }

    @NonNull @Override public JSONObject parameters() throws JSONException {
        return new Schema().string("path", "The file to read", true)
            .integer("offset", "The first line to read, from 1")
            .integer("limit", "How many lines to read").build();
    }

    @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
        return Risk.READ;
    }

    @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) throws Exception {
        File file = context.resolve(Schema.need(args, "path"));
        if (file.isDirectory()) return ToolResult.error(file + " is a folder: use ls.");
        if (!file.isFile()) return ToolResult.error("No such file: " + file);
        if (Files.binary(file)) return ToolResult.error(file + " is not a text file (" + file.length() + " bytes).");
        int first = Math.max(1, Schema.integer(args, "offset", 1));
        int limit = Math.min(ToolOutput.MOST_LINES, Math.max(1, Schema.integer(args, "limit", ToolOutput.MOST_LINES)));
        StringBuilder out = new StringBuilder();
        int number = 0;
        int last = 0;
        boolean full = false;
        try (BufferedReader reader = new BufferedReader(
            new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8), 64 * 1024)) {
            // The lines after the part are only counted, so the model knows how much is left.
            for (String line; (line = reader.readLine()) != null; ) {
                number++;
                if (number < first || full) continue;
                if (last - first + 1 >= limit || out.length() + line.length() > ToolOutput.MOST_CHARS) {
                    if (last == 0) {
                        // One line longer than a whole result: its start is better than nothing.
                        out.append(line, 0, Math.min(line.length(), ToolOutput.MOST_CHARS)).append('\n');
                        last = number;
                    }
                    full = true;
                    continue;
                }
                out.append(line).append('\n');
                last = number;
            }
        }
        if (number == 0) return ToolResult.ok("(the file is empty)");
        if (first > number) return ToolResult.error("The file has " + number + " lines; offset " + first + " is past its end.");
        if (last < number) {
            out.append("\n[lines ").append(first).append('-').append(last).append(" of ").append(number)
                .append("; continue with offset=").append(last + 1).append("]");
        }
        return ToolResult.ok(out.toString());
    }
}
