package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.AgentImage;
import com.termux.app.assistant.agent.AgentTool;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolOutput;
import com.termux.app.assistant.agent.ToolResult;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.function.BooleanSupplier;

/** Reads a text file, a part of it when it is long. */
public final class ReadTool implements AgentTool {
    @NonNull private final BooleanSupplier takesImages;

    public ReadTool() {
        this(() -> false);
    }

    /** {@code takesImages}: whether the model answering now can see one; asked for each. */
    public ReadTool(@NonNull BooleanSupplier takesImages) {
        this.takesImages = takesImages;
    }

    @NonNull @Override public String name() {
        return "read";
    }

    @Override public boolean parallelSafe() {
        return true;
    }

    @NonNull @Override public String description() {
        return "Read a text file, or look at an image (png, jpg, gif, webp, bmp). Long files come in parts of " + ToolOutput.MOST_LINES
            + " lines: continue with offset. Paths are absolute, start with ~, or are relative to the chat's folder.";
    }

    @NonNull @Override public JSONObject parameters() throws JSONException {
        return new Schema().string("path", "The file to read", true)
            .integer("offset", "The first line to read, from 1")
            .integer("limit", "How many lines to read").build();
    }

    @Nullable @Override public String refusal(@NonNull JSONObject args, @NonNull ToolContext context) {
        return context.problemAt(args.optString("path"));
    }

    @NonNull @Override public Risk risk(@NonNull JSONObject args, @NonNull ToolContext context) {
        return Risk.READ;
    }

    private ToolResult image(File file, String mime, ToolContext context) throws IOException {
        if (!takesImages.getAsBoolean()) {
            return ToolResult.error(context.nameOf(file) + " is an image (" + mime + ", " + file.length() + " bytes). This model takes no images, so it cannot "
                + "be seen.");
        }
        if (context.imageDir == null) return ToolResult.error("Images cannot be kept here, so " + context.nameOf(file) + " cannot be shown.");
        AgentImage image = AgentImage.copy(file, context.imageDir);
        return ToolResult.ok("Read image file " + context.nameOf(file) + " [" + image.mime + "]").withImage(image);
    }

    @NonNull @Override public ToolResult run(@NonNull JSONObject args, @NonNull ToolContext context) throws Exception {
        File file = context.resolve(Schema.need(args, "path"));
        if (file.isDirectory()) return ToolResult.error(context.nameOf(file) + " is a folder: use ls.");
        if (!file.isFile()) return ToolResult.error("No such file: " + context.nameOf(file));
        String mime = AgentImage.mimeOf(file);
        if (mime != null) return image(file, mime, context);
        if (Files.binary(file)) return ToolResult.error(context.nameOf(file) + " is not a text file (" + file.length() + " bytes).");
        int first = Math.max(1, Schema.integer(args, "offset", 1));
        int limit = Math.min(ToolOutput.MOST_LINES, Math.max(1, Schema.integer(args, "limit", ToolOutput.MOST_LINES)));
        StringBuilder out = new StringBuilder();
        int number = 0;
        int last = 0;
        boolean full = false;
        try (Lines lines = new Lines(file, ToolOutput.MOST_CHARS + 1)) {
            // The lines after the part are only counted, so the model knows how much is left.
            for (String line; (line = lines.next()) != null; ) {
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
