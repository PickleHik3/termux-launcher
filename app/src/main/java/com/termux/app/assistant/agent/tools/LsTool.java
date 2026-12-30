package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.Arrays;

/** Lists a folder. */
public final class LsTool implements AgentTool {
    private static final int MOST = 500;

    @NonNull @Override public String name() {
        return "ls";
    }

    @Override public boolean parallelSafe() {
        return true;
    }

    @NonNull @Override public String description() {
        return "List a folder: names in order, hidden ones too, folders with a / after them.";
    }

    @NonNull @Override public JSONObject parameters() throws JSONException {
        return new Schema().string("path", "The folder; the chat's folder when left out", false).build();
    }

    @Nullable @Override public String refusal(@NonNull JSONObject args, @NonNull ToolContext context) {
        return context.problemAt(args.optString("path"));
    }

    @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
        return Risk.READ;
    }

    @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) {
        File dir = context.resolve(args.optString("path", "."));
        if (!dir.exists()) return ToolResult.error("No such folder: " + context.nameOf(dir));
        if (!dir.isDirectory()) return ToolResult.error(context.nameOf(dir) + " is a file: use read.");
        File[] files = dir.listFiles();
        if (files == null) return ToolResult.error("Cannot list " + context.nameOf(dir) + " (not allowed).");
        if (files.length == 0) return ToolResult.ok("(the folder is empty)");
        Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < files.length && i < MOST; i++) {
            out.append(files[i].getName()).append(files[i].isDirectory() ? "/" : "").append('\n');
        }
        if (files.length > MOST) out.append("[").append(files.length - MOST).append(" more not shown]");
        return ToolResult.ok(out.toString());
    }
}
