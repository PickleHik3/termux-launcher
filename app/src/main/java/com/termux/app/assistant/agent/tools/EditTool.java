package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Replaces exact pieces of a file. Every piece must stand in the file once, as the file was before
 * the call, and no two may overlap: an edit that could mean two places is refused, not guessed.
 */
public final class EditTool implements AgentTool {
    @NonNull @Override public String name() {
        return "edit";
    }

    @NonNull @Override public String description() {
        return "Change a file by replacing exact text. Each oldText must match one place in the file as it is now "
            + "(include enough of the lines around it), and all edits of one call are matched against that same file.";
    }

    @NonNull @Override public JSONObject parameters() throws JSONException {
        JSONObject edit = new Schema().string("oldText", "The exact text to replace", true)
            .string("newText", "What replaces it", true).build();
        return new Schema().string("path", "The file to change", true)
            .property("edits", new JSONObject().put("type", "array").put("items", edit).put("minItems", 1), true).build();
    }

    /** The file, and under it what goes and what comes in its place, so the user is asked about the change itself. */
    @NonNull @Override public String summary(@NonNull JSONObject args, @NonNull ToolContext context) {
        StringBuilder out = new StringBuilder(name()).append(' ').append(args.optString("path"));
        boolean lasting = asksEachTime(args, context);
        JSONArray edits = edits(args);
        for (int i = 0; edits != null && i < edits.length() && out.length() < (lasting ? Preview.LASTING_CHARS : Preview.MOST_CHARS); i++) {
            JSONObject edit = edits.optJSONObject(i);
            if (edit == null) continue;
            String old = edit.optString("oldText"), now = edit.optString("newText");
            String change = lasting ? Preview.all("- ", old) + '\n' + Preview.all("+ ", now) : Preview.change(old, now);
            if (!change.isEmpty()) out.append('\n').append(change);
        }
        return lasting ? Preview.lasting(out.toString()) : Preview.cut(out.toString());
    }

    @Nullable @Override public File writesOver(@NonNull JSONObject args, @NonNull ToolContext context) {
        String path = args.optString("path");
        File file = path.isEmpty() ? null : context.resolve(path);
        return file != null && file.isFile() ? file : null;
    }

    @NonNull @Override public int[] linesChanged(@NonNull JSONObject args, @NonNull ToolContext context) {
        int[] changed = new int[2];
        JSONArray edits = edits(args);
        for (int i = 0; edits != null && i < edits.length(); i++) {
            JSONObject edit = edits.optJSONObject(i);
            if (edit == null) continue;
            LineDiff diff = LineDiff.of(edit.optString("oldText"), edit.optString("newText"));
            changed[0] += diff.plus;
            changed[1] += diff.minus;
        }
        return changed;
    }

    @Override public boolean asksEachTime(@NonNull JSONObject args, @NonNull ToolContext context) {
        String path = args.optString("path");
        return !path.isEmpty() && LastingFiles.changes(path, context);
    }

    @Nullable @Override public String refusal(@NonNull JSONObject args, @NonNull ToolContext context) {
        StringBuilder saved = new StringBuilder();
        JSONArray edits = edits(args);
        for (int i = 0; edits != null && i < edits.length(); i++) {
            JSONObject edit = edits.optJSONObject(i);
            if (edit != null) saved.append(edit.optString("newText")).append('\n');
        }
        return WriteTool.refusal(args.optString("path"), saved.toString(), context);
    }

    /** The edits of a call. Some models send the one edit bare. */
    @Nullable
    private static JSONArray edits(JSONObject args) {
        JSONArray edits = args.optJSONArray("edits");
        if (edits != null || !args.has("oldText")) return edits;
        try {
            return new JSONArray().put(new JSONObject().put("oldText", args.opt("oldText")).put("newText", args.opt("newText")));
        } catch (JSONException e) {
            return null;
        }
    }

    /** Outside the chat's folder it is the user's own file that is written over. */
    @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
        Object path = args.opt("path");
        if (!(path instanceof String)) return Risk.CHANGE;
        File file = context.resolve((String) path);
        return OwnTerms.holds(file) || LastingFiles.changes((String) path, context) ? Risk.ALWAYS : context.inOwnDir(file) ? Risk.CHANGE : Risk.OVERWRITE;
    }

    @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) throws Exception {
        File file = context.resolve(Schema.need(args, "path"));
        if (!file.isFile()) return ToolResult.error("No such file: " + context.nameOf(file));
        JSONArray edits = edits(args);
        if (edits == null || edits.length() == 0) return ToolResult.error("Missing argument: edits");
        String text = Files.text(file, Files.MOST_EDIT_BYTES);
        // Written back it would lose every letter that could not be read.
        if (text.getBytes(StandardCharsets.UTF_8).length != file.length()) {
            return ToolResult.error(context.nameOf(file) + " is not UTF-8 text, so edit would damage it; nothing was changed. Change it with a command that knows its encoding.");
        }
        Places places = new Places(text);
        List<int[]> spans = new ArrayList<>();
        List<String> news = new ArrayList<>();
        for (int i = 0; i < edits.length(); i++) {
            JSONObject edit = edits.optJSONObject(i);
            if (edit == null) return ToolResult.error("Edit " + (i + 1) + " is not an object.");
            String old = Schema.need(edit, "oldText");
            String now = Schema.need(edit, "newText");
            if (old.isEmpty()) return ToolResult.error("Edit " + (i + 1) + ": oldText is empty.");
            int[] span = places.of(old);
            int at = span[0];
            if (at == Places.NONE) return ToolResult.error("Edit " + (i + 1) + ": oldText is not in the file. Read it again; nothing was changed.");
            if (at == Places.MANY) {
                return ToolResult.error("Edit " + (i + 1) + ": oldText is in the file more than once. Add lines around it; nothing was changed.");
            }
            int where = 0;
            while (where < spans.size() && spans.get(where)[0] < at) where++;
            spans.add(where, span);
            news.add(where, places.fitted(now, at));
        }
        for (int i = 1; i < spans.size(); i++) {
            if (spans.get(i)[0] < spans.get(i - 1)[1]) return ToolResult.error("Two edits overlap; nothing was changed.");
        }
        StringBuilder out = new StringBuilder(text.length() + 256);
        int from = 0;
        for (int i = 0; i < spans.size(); i++) {
            out.append(text, from, spans.get(i)[0]).append(news.get(i));
            from = spans.get(i)[1];
        }
        out.append(text, from, text.length());
        Files.write(file, out.toString());
        return ToolResult.ok("Changed " + context.nameOf(file) + " in " + spans.size() + (spans.size() == 1 ? " place." : " places."));
    }
}
