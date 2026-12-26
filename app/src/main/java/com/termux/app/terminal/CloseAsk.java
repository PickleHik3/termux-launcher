package com.termux.app.terminal;

import androidx.annotation.Nullable;

/** The question a pane or a window that is still working asks before it closes. */
public final class CloseAsk {

    private CloseAsk() {}

    /**
     * The name the question asks about: the program running in the pane ("Close sleep?"), else the
     * shell's title; null with neither. The title is the shell's own line, which carries the folder
     * after the command ("sleep 600 ~", pong 2026-12-12).
     */
    @Nullable
    public static String name(@Nullable String program, @Nullable String title) {
        if (program != null && !program.isEmpty()) return program;
        return title == null || title.isEmpty() ? null : title;
    }

}
