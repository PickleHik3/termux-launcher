package com.termux.app.assistant.link;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** The coding agents work can be given to. */
public enum CodingAgent {
    CLAUDE("claude", "Claude Code"), CODEX("codex", "Codex"), OPENCODE("opencode", "OpenCode"), PI("pi", "pi");

    /** What it is started by, and what a caller calls it. */
    @NonNull public final String program;
    /** Its name for the user, the same in every language. */
    @NonNull public final String title;

    CodingAgent(@NonNull String program, @NonNull String title) {
        this.program = program;
        this.title = title;
    }

    /** The one {@code name} says, by its program or its own name; null for none. */
    @Nullable
    public static CodingAgent of(@NonNull String name) {
        String said = name.trim().toLowerCase(Locale.ROOT);
        for (CodingAgent each : values()) {
            if (each.program.equals(said) || each.title.toLowerCase(Locale.ROOT).equals(said) || each.title.replace(" ", "-").toLowerCase(Locale.ROOT).equals(said)) return each;
        }
        return null;
    }

    /** The words that open its conversation {@code session} on its own screen. */
    @NonNull
    public List<String> resume(@NonNull String session) {
        switch (this) {
            case CLAUDE:
                return Arrays.asList(program, "--resume", session);
            case CODEX:
                return Arrays.asList(program, "resume", session);
            default:
                return Arrays.asList(program, "--session", session);
        }
    }

    /** {@code own}: a folder of the launcher's for what an agent is given of it. */
    @NonNull
    AgentWire wire(@NonNull AgentWire.Start start, @NonNull File own) {
        switch (this) {
            case CLAUDE:
                return new ClaudeWire(start);
            case CODEX:
                return new CodexWire(start);
            case OPENCODE:
                return new OpenCodeWire(start);
            default:
                return new PiWire(start, new File(own, "ask.js"));
        }
    }
}
