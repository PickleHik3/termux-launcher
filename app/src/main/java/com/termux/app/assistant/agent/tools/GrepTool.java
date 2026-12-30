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
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Searches files for a pattern. Done here, not by a program, so it works before anything is
 * installed and its limits are its own: a walk is bounded in files, in file size and in matches.
 */
public final class GrepTool implements AgentTool {
    private static final int MATCHES = 100;
    private static final int MATCHES_MOST = 1000;
    private static final int FILES_MOST = 20_000;
    private static final long FILE_MOST_BYTES = 2L * 1024 * 1024;
    private static final int LINE_MOST = 300;
    /** How much of a line is searched. */
    private static final int LINE_READ = 100_000;

    @NonNull @Override public String name() {
        return "grep";
    }

    @Override public boolean parallelSafe() {
        return true;
    }

    @NonNull @Override public String description() {
        return "Search a file or a folder and all below it for a regular expression. Returns path:line: text. "
            + "Skips .git, what .gitignore leaves out, files that are not text and files over 2 MB.";
    }

    @NonNull @Override public JSONObject parameters() throws JSONException {
        return new Schema().string("pattern", "The regular expression (or plain text, with literal)", true)
            .string("path", "The file or folder to search; the chat's folder when left out", false)
            .string("glob", "Only files whose name matches, like *.md; with a / it is matched against the path below the folder", false)
            .bool("ignoreCase", "Match upper and lower case alike")
            .bool("literal", "Take the pattern as plain text")
            .integer("limit", "The most matches to return (" + MATCHES + " when left out)").build();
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

    @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) {
        String asked = Schema.need(args, "pattern");
        int flags = (Schema.bool(args, "ignoreCase") ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0)
            | (Schema.bool(args, "literal") ? Pattern.LITERAL : 0);
        Pattern pattern;
        try {
            pattern = Pattern.compile(asked, flags);
        } catch (PatternSyntaxException e) {
            return ToolResult.error("Not a regular expression: " + e.getDescription() + ". Use literal for plain text.");
        }
        File root = context.resolve(args.optString("path", "."));
        if (!root.exists()) return ToolResult.error("No such file or folder: " + context.nameOf(root));
        String glob = args.optString("glob", "");
        Search search = new Search(pattern, glob.isEmpty() ? null : Glob.of(glob, true), glob.contains("/"),
            Math.min(MATCHES_MOST, Math.max(1, Schema.integer(args, "limit", MATCHES))), context);
        search.walk(root);
        if (search.found == 0) {
            return ToolResult.ok("No matches in " + search.files + (search.files == 1 ? " file." : " files.")
                + (search.cutShort ? " The search stopped early: name a smaller folder." : ""));
        }
        if (search.full) search.out.append("[more matches not shown: narrow the pattern or the path]\n");
        else if (search.cutShort) search.out.append("[the search stopped early: name a smaller folder]\n");
        return ToolResult.ok(search.out.toString());
    }

    private static final class Search {
        final Pattern pattern;
        @Nullable final Pattern glob;
        final boolean globOnPath;
        final int limit;
        final ToolContext context;
        final StringBuilder out = new StringBuilder();
        int found;
        int files;
        int visited;
        boolean full;
        boolean cutShort;

        Search(Pattern pattern, @Nullable Pattern glob, boolean globOnPath, int limit, ToolContext context) {
            this.pattern = pattern;
            this.glob = glob;
            this.globOnPath = globOnPath;
            this.limit = limit;
            this.context = context;
        }

        boolean done() {
            if (context.cancelled.getAsBoolean() || visited >= FILES_MOST) cutShort = true;
            return full || cutShort || out.length() >= ToolOutput.MOST_CHARS;
        }

        void walk(File from) {
            if (!from.isDirectory()) {
                search(from, from.getName());
                return;
            }
            boolean whole = FileWalk.walk(from, context.cancelled, (file, below, folder) -> {
                if (!folder && (glob == null || glob.matcher(globOnPath ? below : file.getName()).matches())) search(file, below);
                else if (!folder) visited++;
                return !done();
            });
            cutShort |= !whole;
        }

        private void search(File there, String shown) {
            visited++;
            File file = context.linked(there);
            if (!file.isFile() || file.length() > FILE_MOST_BYTES) return;
            try {
                if (Files.binary(file)) return;
                files++;
                try (Lines lines = new Lines(file, LINE_READ)) {
                    int number = 0;
                    Matcher matcher = pattern.matcher("");
                    for (String line; (line = lines.next()) != null; ) {
                        number++;
                        if (!matcher.reset(line).find()) continue;
                        if (found >= limit) {
                            full = true;
                            return;
                        }
                        found++;
                        out.append(shown).append(':').append(number).append(": ")
                            .append(ToolOutput.line(line.trim(), LINE_MOST)).append('\n');
                    }
                }
            } catch (IOException ignored) {
                // A file that cannot be read has no matches.
            }
        }
    }
}
