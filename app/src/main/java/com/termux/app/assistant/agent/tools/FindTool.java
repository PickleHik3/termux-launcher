package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolOutput;
import com.termux.app.assistant.agent.ToolResult;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.regex.Pattern;

/** Finds files and folders by their names, as pi's find does ({@link FileWalk}). */
public final class FindTool implements AgentTool {
    private static final int FOUND = 1000;
    private static final int FOUND_MOST = 5000;

    @NonNull @Override public String name() {
        return "find";
    }

    @NonNull @Override public String description() {
        return "Find files and folders by a glob pattern. Returns paths below the searched folder, folders with a / after them. "
            + "Leaves out .git and what .gitignore does.";
    }

    @NonNull @Override public JSONObject parameters() throws JSONException {
        return new Schema().string("pattern", "Like *.md, which matches names at any depth; with a / it is matched against the path "
                + "below the folder, like src/**/*.java", true)
            .string("path", "The folder to search; the chat's folder when left out", false)
            .integer("limit", "The most results to return (" + FOUND + " when left out)").build();
    }

    @NonNull @Override public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
        return name() + " " + args.optString("pattern") + (args.has("path") ? " " + args.optString("path") : "");
    }

    @Nullable @Override public String refusal(@NonNull JSONObject args, @NonNull ToolContext context) {
        return context.problemAt(args.optString("path"));
    }

    @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
        return Risk.READ;
    }

    @Override public boolean parallelSafe() {
        return true;
    }

    @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) {
        String asked = Schema.need(args, "pattern").trim();
        while (asked.startsWith("./") || asked.startsWith("/")) asked = asked.substring(asked.indexOf('/') + 1);
        boolean foldersOnly = asked.endsWith("/");
        if (foldersOnly) asked = asked.substring(0, asked.length() - 1);
        if (asked.isEmpty()) return ToolResult.error("The pattern is empty.");
        File root = context.resolve(args.optString("path", "."));
        if (!root.isDirectory()) return ToolResult.error("No such folder: " + context.nameOf(root));
        Pattern pattern = Glob.of(asked, true);
        boolean onPath = asked.indexOf('/') >= 0;
        int limit = Math.min(FOUND_MOST, Math.max(1, Schema.integer(args, "limit", FOUND)));
        StringBuilder out = new StringBuilder();
        int[] found = new int[1];
        boolean[] full = new boolean[1];
        boolean whole = FileWalk.walk(root, context.cancelled, (file, below, folder) -> {
            if (foldersOnly && !folder || !pattern.matcher(onPath ? below : file.getName()).matches()) return true;
            if (found[0] >= limit || out.length() + below.length() > ToolOutput.MOST_CHARS - 100) {
                full[0] = true;
                return false;
            }
            found[0]++;
            out.append(below).append(folder ? "/\n" : "\n");
            return true;
        });
        if (full[0]) out.append("[more not shown: narrow the pattern or the path]\n");
        else if (!whole) out.append("[the search stopped early: name a smaller folder]\n");
        return ToolResult.ok(found[0] == 0 && whole ? "No files found." : out.toString());
    }
}
