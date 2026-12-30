package com.termux.app.assistant;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.terminal.WcWidth;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How one of the Assistant's commands stands in its terminal: a lit line with the folder and the
 * command, what it printed, and a line that says how it ended. The lit line brings its ground and
 * its ink with it, so it is read also after the terminal's colours have changed. Pure.
 */
final class TerminalStep {
    private TerminalStep() {
    }

    static final char PROMPT = '❯';
    /** The lines of a script that are shown; the thread has them all. */
    static final int LINES_MOST = 4;
    /** How much of the light is in the ground of the line, and what a word needs to be read on it. */
    private static final float GROUND = .16f;
    private static final double READABLE = 4.5;
    private static final String PLAIN = "\033[0m";
    /** {@code cd site && npm test}: said as a prompt says it. */
    private static final Pattern FOLDER = Pattern.compile("^cd\\s+(?:--\\s+)?(\"[^\"$`\\\\]+\"|'[^']+'|[^\\s;&|$`<>()\"'\\\\*?]+)\\s*&&\\s*(?=\\S)");

    /** The terminal's colours and width. */
    static final class Paper {
        final int columns;
        @ColorInt final int ground, ink, light;

        Paper(int columns, @ColorInt int ground, @ColorInt int ink, @ColorInt int light) {
            this.columns = Math.max(1, columns);
            this.ground = ground | 0xFF000000;
            this.ink = ink | 0xFF000000;
            this.light = light | 0xFF000000;
        }
    }

    /** The folder {@code command} goes to first; null when it runs in the chat's own. */
    @Nullable
    static String folder(@NonNull String command) {
        Matcher to = FOLDER.matcher(command.trim());
        if (!to.find()) return null;
        String folder = to.group(1);
        return folder.charAt(0) == '"' || folder.charAt(0) == '\'' ? folder.substring(1, folder.length() - 1) : folder;
    }

    /** {@code command} without going there. */
    @NonNull
    static String command(@NonNull String command) {
        String all = command.trim();
        return folder(all) == null ? all : FOLDER.matcher(all).replaceFirst("");
    }

    /** The lit line. {@code command} holds nothing a terminal acts on. */
    @NonNull
    static String head(@NonNull String command, @NonNull Paper paper) {
        int ground = ColorUtils.blendARGB(paper.ground, paper.light, GROUND);
        String on = "\033[48;2;" + rgb(ground) + "m";
        String ink = "\033[1;38;2;" + rgb(readable(paper.ink, ground)) + "m";
        String light = "\033[22;38;2;" + rgb(readable(paper.light, ground)) + "m";
        String folder = folder(command);
        String prompt = (folder == null ? "" : folder + " ") + PROMPT + " ";
        String[] lines = command(command).split("\n", -1);
        int shown = lines.length > LINES_MOST ? LINES_MOST - 1 : lines.length;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < shown; i++) {
            String line = lines[i].replace("\r", "").replace("\t", "  "), before = i == 0 ? prompt : "  ";
            out.append(on).append(light).append(before).append(ink).append(line).append(rest(before + line, paper));
        }
        if (shown < lines.length) {
            String more = "  … " + (lines.length - shown);
            out.append(on).append(light).append(more).append(rest(more, paper));
        }
        return out.toString();
    }

    /** How it ended: {@code exit}, or null when it was cut short; one that goes on out of sight has not. */
    @NonNull
    static String foot(@Nullable Integer exit, long ms) {
        String time = time(ms);
        if (exit == null) return "\033[33m■ " + time + PLAIN;
        if (exit == BashTool.Shown.GOES_ON) return "\033[33m… " + time + PLAIN;
        return exit == 0 ? "\033[32m✓ " + time + PLAIN : "\033[31m✕ exit " + exit + " · " + time + PLAIN;
    }

    @NonNull
    static String time(long ms) {
        return ms < 60_000 ? String.format(Locale.ROOT, "%.1f s", ms / 1000.0)
            : ms / 60_000 + " min" + (ms % 60_000 < 1000 ? "" : " " + ms % 60_000 / 1000 + " s");
    }

    /** The ground goes on to the edge. On a full row there is nothing left to colour, and clearing would take its last letter. */
    private static String rest(String written, Paper paper) {
        int width = 0;
        for (int i = 0; i < written.length(); i += Character.charCount(written.codePointAt(i))) {
            width += Math.max(0, WcWidth.width(written.codePointAt(i)));
        }
        return (width % paper.columns == 0 ? "" : "\033[K") + PLAIN + "\r\n";
    }

    @ColorInt
    private static int readable(@ColorInt int ink, @ColorInt int ground) {
        if (ColorUtils.calculateContrast(ink, ground) >= READABLE) return ink;
        return ColorUtils.calculateLuminance(ground) < .18 ? 0xFFFFFFFF : 0xFF000000;
    }

    private static String rgb(@ColorInt int colour) {
        return (colour >> 16 & 255) + ";" + (colour >> 8 & 255) + ";" + (colour & 255);
    }
}
