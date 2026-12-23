package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;



/**
 * What a window's pill says when a program in it reports its own status: which pane's record wins
 * across a window's panes, and the words. Pure, so both are tested without a view.
 */
public final class ProgramStatusLabel {

    private ProgramStatusLabel() {}

    /** A message as one line of at most {@code max} code points, an ellipsis marking a cut. */
    @NonNull
    static String oneLine(@Nullable String message, int max) {
        if (message == null) return "";
        StringBuilder out = new StringBuilder(message.length());
        boolean gap = false;
        for (int i = 0; i < message.length(); ) {
            int cp = message.codePointAt(i);
            i += Character.charCount(cp);
            if (cp < 0x20 || (cp >= 0x7f && cp <= 0x9f) || cp == 0x2028 || cp == 0x2029) {
                gap = out.length() > 0;
                continue;
            }
            if (gap) { out.append(' '); gap = false; }
            out.appendCodePoint(cp);
        }
        String line = out.toString().trim();
        if (line.codePointCount(0, line.length()) <= max) return line;
        return line.substring(0, line.offsetByCodePoints(0, max)) + "…";
    }
}
