package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;
import com.termux.app.state.LauncherFiles;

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
        if (!path.isEmpty() && LastingFiles.changes(path, context)) {
            return Preview.lasting(name() + " " + path + replaces + (content.isEmpty() ? "" : "\n" + Preview.all("+ ", content)));
        }
        return Preview.cut(name() + " " + path + replaces + (content.isEmpty() ? "" : "\n" + Preview.lines("+ ", content)));
    }

    @Nullable @Override public File changes(@NonNull JSONObject args, @NonNull ToolContext context) {
        String path = args.optString("path");
        return path.isEmpty() ? null : context.resolve(path);
    }

    @NonNull @Override public LineDiff linesChanged(@NonNull JSONObject args, @NonNull ToolContext context) {
        String path = args.optString("path"), before = "";
        File old = path.isEmpty() ? null : context.resolve(path);
        try {
            if (old != null && old.isFile()) before = Files.text(old, Files.MOST_EDIT_BYTES);
        } catch (java.io.IOException | RuntimeException e) {
            // What cannot be read is not compared.
        }
        return LineDiff.of(before, args.optString("content"));
    }

    /** Whether {@code path} is a file that says how the launcher looks and nothing else: its colours, its fonts, the keyboard's layout. */
    static boolean ofLauncher(@NonNull String path, @NonNull ToolContext context) {
        return !path.isEmpty() && LauncherFiles.isLook(context.home, context.resolve(path));
    }

    @Nullable @Override public Risk besidesLauncher(@NonNull JSONObject args, @NonNull ToolContext context) {
        return ofLauncher(args.optString("path"), context) ? Risk.READ : null;
    }

    /** A new file is a change wherever it lies; replacing one outside the chat's folder changes the user's own, and so does one the launcher reads. */
    @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
        Object path = args.opt("path");
        if (!(path instanceof String)) return Risk.CHANGE;
        File file = context.resolve((String) path);
        if (OwnTerms.sets(file, args.optString("content"), context) || LastingFiles.changes((String) path, context)) return Risk.ALWAYS;
        return (file.exists() || LauncherFiles.isOne(context.home, file)) && !context.inOwnDir(file) ? Risk.OVERWRITE : Risk.CHANGE;
    }

    @Override public boolean asksEachTime(@NonNull JSONObject args, @NonNull ToolContext context) {
        String path = args.optString("path");
        return !path.isEmpty() && LastingFiles.changes(path, context);
    }

    @Nullable @Override public String refusal(@NonNull JSONObject args, @NonNull ToolContext context) {
        return refusal(args.optString("path"), args.optString("content"), context);
    }

    /** Why a file tool cannot save {@code text} to {@code path}: nothing for an ordinary file. */
    @Nullable
    static String refusal(@NonNull String path, @NonNull String text, @NonNull ToolContext context) {
        String problem = context.problemAt(path);
        if (problem != null) return problem;
        if (!path.isEmpty() && context.isReadOnly(path)) return READ_ONLY;
        if (path.isEmpty() || !LastingFiles.changes(path, context)) return null;
        if (LastingFiles.sealed(context.resolve(path).getPath())) return SEALED;
        String hidden = BashTool.hiddenCharacter(text.replace("\r\n", "\n"));
        return hidden == null ? null : "Nothing was saved: " + hidden + " cannot be shown to the user, who reads all of what is saved here. "
            + "Leave it out, or write it as an escape.";
    }

    static final String READ_ONLY = "Not done: from the sandbox the user's skills and the guide can only be read.";
    static final String SEALED = "Not done: this holds which folders are trusted, which only the user changes, in the app's own pages.";

    @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) throws Exception {
        File file = context.resolve(Schema.need(args, "path"));
        String content = Schema.need(args, "content");
        if (file.isDirectory()) return ToolResult.error(context.nameOf(file) + " is a folder.");
        boolean replaced = file.exists();
        Files.write(file, content);
        return ToolResult.ok((replaced ? "Replaced " : "Created ") + context.nameOf(file) + " ("
            + content.getBytes(StandardCharsets.UTF_8).length + " bytes).");
    }
}
