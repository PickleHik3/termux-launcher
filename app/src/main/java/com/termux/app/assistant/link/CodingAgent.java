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

    /**
     * The words that sign the user in with their account, by a page in their browser.
     *
     * @param version what it says of its version; only OpenCode's words are others in each
     */
    @NonNull
    public List<String> signIn(@NonNull String version) {
        switch (this) {
            case CLAUDE:
                return Arrays.asList(program, "auth", "login", "--claudeai");
            case CODEX:
                return Arrays.asList(program, "login");
            case OPENCODE:
                return OpenCodeWire.first(version) == 1 ? Arrays.asList(program, "auth", "login", "-p", "openai", "-m", "ChatGPT Pro/Plus (browser)")
                    : Arrays.asList(program, "auth", "login", "openai", "--method", "chatgpt-browser");
            default:
                return Arrays.asList(program, "auth", "login", "openai-codex");
        }
    }

    /** Whose account {@link #signIn} asks for. */
    @NonNull
    public String account() {
        return this == CLAUDE ? "Claude" : "ChatGPT";
    }

    /** The words that have it say whether the user is signed in; null for one that works with many services and says it of none. */
    @Nullable
    public List<String> asksSignedIn() {
        switch (this) {
            case CLAUDE:
                return Arrays.asList(program, "auth", "status");
            case CODEX:
                return Arrays.asList(program, "login", "status");
            default:
                return null;
        }
    }

    /** What it said to {@link #asksSignedIn}, and ended with; null where that is no answer. */
    @Nullable
    public Boolean signedIn(int exit, @NonNull String said) {
        if (exit == 0) return true;
        // A program that broke is not one that is signed out.
        return said.contains("Not logged in") || said.replace(" ", "").contains("\"loggedIn\":false") ? Boolean.FALSE : null;
    }

    /** What pi is given, in the launcher's folder. */
    static final String ASKS = "ask.js", TELLS = "tell.js";

    /** What an agent is given of the launcher's, by the file it lies in. */
    @NonNull
    java.util.Map<String, String> given(@NonNull AgentWire.Start start) {
        java.util.Map<String, String> out = new java.util.HashMap<>();
        if (this == PI) out.put(ASKS, PiWire.EXTENSION);
        if (this == PI && start.told != null) out.put(TELLS, PiWire.telling(start.told));
        if (this == OPENCODE && start.told != null) out.put(OpenCodeWire.TELLS, start.told + "\n");
        return out;
    }

    /** {@code own}: a folder of the launcher's for what an agent is given of it. {@code home}: the user's, null for unknown. */
    @NonNull
    AgentWire wire(@NonNull AgentWire.Start start, @NonNull File own, @Nullable File home) {
        switch (this) {
            case CLAUDE:
                return new ClaudeWire(start);
            case CODEX:
                return new CodexWire(start);
            case OPENCODE:
                return new OpenCodeWire(start, new File(own, OpenCodeWire.TELLS));
            default:
                return new PiWire(start, new File(own, ASKS), new File(own, TELLS), home);
        }
    }
}
