package com.termux.app.terminal;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Fixture screens for every agent the rules know, plus the "not an agent" case. */
public class AgentScreenRulesTest {

    private static final String CLAUDE_BLOCKED =
        "● Bash(rm -rf build)\n"
            + "  ⎿  Running…\n"
            + "\n"
            + "Do you want to proceed?\n"
            + "❯ 1. Yes\n"
            + "  2. Yes, and don't ask again\n"
            + "  3. No, and tell Claude what to do differently (esc)\n";

    private static final String CLAUDE_WORKING =
        "● Reading src/main/java/Foo.java\n"
            + "\n"
            + "✳ Pondering… (12s · ↑ 1.2k tokens · esc to interrupt)\n";

    private static final String CLAUDE_IDLE =
        "● Done. The build is green.\n"
            + "\n"
            + "╭──────────────────────────────────────────╮\n"
            + "│ >                                        │\n"
            + "╰──────────────────────────────────────────╯\n"
            + "  ? for shortcuts                    bypass permissions on\n";

    private static final String CODEX_BLOCKED =
        "codex wants to run a command\n"
            + "\n"
            + "  $ rm -rf build\n"
            + "\n"
            + "Allow command?\n"
            + "❯ 1. Yes, proceed\n"
            + "  2. No\n";

    private static final String CODEX_WORKING =
        "• Working (18s • esc to interrupt)\n"
            + "  editing app/src/main/java/Foo.java\n";

    private static final String CODEX_IDLE =
        "• Finished in 42s\n"
            + "\n"
            + "  Ask Codex to do anything\n";

    private static final String PI_WORKING =
        "> summarise the diff\n"
            + "\n"
            + "  Working...\n";

    private static final String PI_IDLE =
        "  Done. Three files changed.\n"
            + "\n"
            + "> \n";

    private static final String OPENCODE_BLOCKED =
        "\u25b3 Permission required\n"
            + "  bash: rm -rf build\n";

    /** opencode's other prompts have no headline, only the footer of key hints. */
    private static final String OPENCODE_BLOCKED_FOOTER =
        "  Which branch?\n"
            + "  dev\n"
            + "  main\n"
            + "\u2191\u2193 select   enter confirm   esc dismiss\n";

    private static final String OPENCODE_WORKING =
        "  reading src/index.ts\n"
            + "  opencode  esc again to interrupt\n";

    private static final String OPENCODE_WORKING_BAR =
        "  building\n"
            + "  \u25a0\u25a0\u25a0\u25a0\u25a0\u25a0\n";

    private static final String OPENCODE_IDLE =
        "  Done.\n"
            + "\n"
            + "> ask opencode anything\n";

    @Test
    public void pi_readsItsWorkingLineAndNothingElse() {
        assertEquals(AgentStatus.State.WORKING, AgentScreenRules.classify(
            AgentStatus.AGENT_PI, PI_WORKING, false));
        // No idle rule: an unremarkable screen leaves the last reading alone.
        assertNull(AgentScreenRules.classify(AgentStatus.AGENT_PI, PI_IDLE, false));
    }

    @Test
    public void opencode_readsItsPromptsAndItsInterruptHints() {
        assertEquals(AgentStatus.State.BLOCKED, AgentScreenRules.classify(
            AgentStatus.AGENT_OPENCODE, OPENCODE_BLOCKED, false));
        assertEquals(AgentStatus.State.BLOCKED, AgentScreenRules.classify(
            AgentStatus.AGENT_OPENCODE, OPENCODE_BLOCKED_FOOTER, false));
        assertEquals(AgentStatus.State.WORKING, AgentScreenRules.classify(
            AgentStatus.AGENT_OPENCODE, OPENCODE_WORKING, true));
        assertEquals(AgentStatus.State.WORKING, AgentScreenRules.classify(
            AgentStatus.AGENT_OPENCODE, OPENCODE_WORKING_BAR, true));
        assertNull(AgentScreenRules.classify(AgentStatus.AGENT_OPENCODE, OPENCODE_IDLE, false));
        // A prompt drawn under a stale interrupt hint is still a prompt.
        assertEquals(AgentStatus.State.BLOCKED, AgentScreenRules.classify(
            AgentStatus.AGENT_OPENCODE, OPENCODE_WORKING + OPENCODE_BLOCKED, true));
    }

    @Test
    public void claude_screensClassifyToEachState() {
        assertEquals(AgentStatus.State.BLOCKED, AgentScreenRules.classify(
            AgentStatus.AGENT_CLAUDE, CLAUDE_BLOCKED, false));
        assertEquals(AgentStatus.State.WORKING, AgentScreenRules.classify(
            AgentStatus.AGENT_CLAUDE, CLAUDE_WORKING, true));
        assertEquals(AgentStatus.State.IDLE, AgentScreenRules.classify(
            AgentStatus.AGENT_CLAUDE, CLAUDE_IDLE, false));
    }

    @Test
    public void codex_screensClassifyToEachState() {
        assertEquals(AgentStatus.State.BLOCKED, AgentScreenRules.classify(
            AgentStatus.AGENT_CODEX, CODEX_BLOCKED, false));
        assertEquals(AgentStatus.State.WORKING, AgentScreenRules.classify(
            AgentStatus.AGENT_CODEX, CODEX_WORKING, true));
        assertEquals(AgentStatus.State.IDLE, AgentScreenRules.classify(
            AgentStatus.AGENT_CODEX, CODEX_IDLE, false));
    }

    private static AgentStatus.State read(String agent, String screen) {
        return AgentScreenRules.classify(agent, screen, false);
    }

    @Test
    public void claude_readsItsFormsAndBackgroundWork() {
        String claude = AgentStatus.AGENT_CLAUDE;
        // A question with choices: no "Do you want to", only the form's footer.
        assertEquals(AgentStatus.State.BLOCKED, read(claude,
            "Which test runner should this use?\n❯ 1. JUnit\n  2. TestNG\n\n"
                + "Enter to select · ↑/↓ to navigate · Esc to cancel\n"));
        assertEquals(AgentStatus.State.BLOCKED, read(claude,
            "MCP server \"files\" requests your input\n\n  Path: ______\n\n"
                + "❯ Accept   Decline\n\nEsc to cancel\n"));
        assertEquals(AgentStatus.State.BLOCKED, read(claude,
            "Run a dynamic workflow?\n  review-changes\n\n  Esc to cancel\n"));
        // Turns that show no interrupt hint.
        assertEquals(AgentStatus.State.WORKING, read(claude, "● Reading Foo.java\n\n✻ Cogitating…\n"));
        assertEquals(AgentStatus.State.WORKING, read(claude,
            "✻ Waiting for 2 background agents to finish\n\n❯ \n"));
        assertEquals(AgentStatus.State.WORKING, read(claude,
            "✻ Indexed the repo · 1 MCP task still running\n\n❯ \n"));
        // A finished turn's summary line has no ellipsis and is not work.
        assertEquals(AgentStatus.State.IDLE, read(claude, "✻ Baked for 1m 12s\n\n❯ \n"));
    }

    @Test
    public void aViewerOrPickerHoldsTheLastReading() {
        // The transcript viewer shows old "esc to interrupt" lines; the picker has an Esc footer.
        assertNull(read(AgentStatus.AGENT_CLAUDE,
            "✳ Pondering… (12s · esc to interrupt)\n\n"
                + "Showing detailed transcript · ctrl+o to toggle\n"));
        assertNull(read(AgentStatus.AGENT_CLAUDE,
            "Select model\n❯ 1. Default\n  2. Opus\n\nEnter to set as default · Esc to cancel\n"));
        // Claude Code 2.1's footer.
        assertNull(read(AgentStatus.AGENT_CLAUDE, "  Select model\n    1. Default (recommended)\n"
            + "  ❯ 2. Opus ✔\n\n  s to use this session only · Enter to save · Esc to cancel\n"));
        assertNull(read(AgentStatus.AGENT_CODEX,
            "• Working (4s • esc to interrupt)\n\n"
                + "↑/↓ to scroll   pgup/pgdn to page   home/end to jump   q to quit\n"));
    }

    @Test
    public void codex_readsItsStartUpQuestions() {
        String codex = AgentStatus.AGENT_CODEX;
        assertEquals(AgentStatus.State.BLOCKED, read(codex,
            "✨ Update available! 0.158.0 -> 0.159.0\n\n› 1. Update now\n  2. Skip\n"
                + "  3. Skip until next version\n\n  Press enter to continue\n"));
        assertEquals(AgentStatus.State.BLOCKED, read(codex,
            "  Update available · 0.160.0\n\n› Update now\n  Later\n\n  enter continue · esc skip\n"));
        assertEquals(AgentStatus.State.BLOCKED, read(codex,
            "> You are in /data/projects/app\n\n"
                + "  Do you trust the contents of this directory?\n\n› 1. Yes, continue\n  2. No, quit\n"));
        assertEquals(AgentStatus.State.BLOCKED, read(codex,
            "  Pick one\n› first\n  second\n\n  Press enter to confirm or esc to cancel\n"));
    }

    @Test
    public void pi_readsItsWorkingBorder() {
        assertEquals(AgentStatus.State.WORKING, read(AgentStatus.AGENT_PI, "── ⠹ Working ─────────\n> \n"));
        assertEquals(AgentStatus.State.WORKING, read(AgentStatus.AGENT_PI, "some output\n⠧ Working\n"));
    }

    /** Agents that have no idle chrome of their own rest whenever nothing says otherwise. */
    @Test
    public void theOtherAgentsClassifyToEachState() {
        String gemini = AgentStatus.AGENT_GEMINI;
        assertEquals(AgentStatus.State.BLOCKED, read(gemini,
            "│ Apply this change?                │\n│ ● Yes, allow once                 │\n"));
        assertEquals(AgentStatus.State.WORKING, read(gemini, "⠏ Thinking (esc to cancel, 4s)\n"));
        assertEquals(AgentStatus.State.IDLE, read(gemini, "✦ Done.\n\n > Type your message\n"));

        String cursor = AgentStatus.AGENT_CURSOR;
        assertEquals(AgentStatus.State.BLOCKED, read(cursor,
            "Waiting for approval\nRun this command?\n  rm -rf build\n → Run (once) (y)\n   Skip (esc or n)\n"));
        assertEquals(AgentStatus.State.BLOCKED, read(cursor,
            "Write to this file?\n  src/Foo.java\n → Proceed (y)\n   Reject & propose changes (esc or n or p)\n"));
        assertEquals(AgentStatus.State.WORKING, read(cursor, "⬡ Generating\n\n ctrl+c to stop\n"));
        assertEquals(AgentStatus.State.WORKING, read(cursor, "⬢ Reading files\n"));
        assertEquals(AgentStatus.State.IDLE, read(cursor, "Done.\n\n → Add a follow-up\n"));

        String cline = AgentStatus.AGENT_CLINE;
        assertEquals(AgentStatus.State.BLOCKED, read(cline,
            "Cline needs permission\n  run: gradle test\nApprove tool call?\n  [y] Approve   [n] Deny\n"));
        assertEquals(AgentStatus.State.BLOCKED, read(cline,
            "Cline is asking a question\n  Which module?\n> app\n──────\n (Tab) mode · Shift+Tab\n"));
        assertEquals(AgentStatus.State.WORKING, read(cline, "⠙ Reading build.gradle\n"));
        assertEquals(AgentStatus.State.IDLE, read(cline,
            "Task complete\n──────────\n❯ \n──────────\n (Tab) plan/act · Shift+Tab\n"));
        assertEquals(AgentStatus.State.WORKING, read(cline, "Applying the patch\n"));

        String copilot = AgentStatus.AGENT_COPILOT;
        assertEquals(AgentStatus.State.BLOCKED, read(copilot,
            "Allow this command?\n❯ 1. Yes\n  2. No\n\n ↑↓ to navigate · Enter to select · Esc to cancel\n"));
        assertEquals(AgentStatus.State.WORKING, read(copilot, "◎ Thinking (Esc to cancel · 1.2 KiB)\n"));
        assertEquals(AgentStatus.State.WORKING, read(copilot, "● Waiting for background agents\n"));
        assertEquals(AgentStatus.State.WORKING, read(copilot, "◉ Editing Foo.java (ctrl+c interrupt)\n"));
        assertEquals(AgentStatus.State.IDLE, read(copilot, "Done.\n\n> \n"));

        String droid = AgentStatus.AGENT_DROID;
        assertEquals(AgentStatus.State.BLOCKED, read(droid,
            "Execute: rm -rf build\n> Yes, allow\n  No, cancel\n\n"
                + "Use ↑↓ to navigate, Enter to select, Esc to cancel\n"));
        assertEquals(AgentStatus.State.BLOCKED, read(droid,
            "Pick a model\n> one\n  two\n\n ↑/↓ navigate · enter select · esc cancel\n"));
        assertEquals(AgentStatus.State.WORKING, read(droid, "⠋ Thinking... (Press ESC to stop)\n"));
        assertEquals(AgentStatus.State.IDLE, read(droid, "Done.\n\n> \n"));

        String kiro = AgentStatus.AGENT_KIRO;
        assertEquals(AgentStatus.State.IDLE, read(kiro, "Done.\n\n> Ask a question or describe a task ↵\n"));
        assertEquals(AgentStatus.State.BLOCKED, read(kiro,
            "shell requires approval\n❯ Yes, single permission\n  Trust, always allow in this session\n"
                + "  No (Tab to edit)\n\nEsc to close · ↑↓ to navigate\n"));
        assertEquals(AgentStatus.State.BLOCKED, read(kiro,
            "Which branch?\n> main\n  dev\n\n↑↓ to navigate · Enter to submit · Esc to cancel\n"));
        assertEquals(AgentStatus.State.WORKING, read(kiro,
            "◐ Kiro is working · type to steer · ctrl+s to queue\n"));
        assertEquals(AgentStatus.State.IDLE, read(kiro, "Done.\n"));
    }

    /**
     * A wrong "Needs you" sends the user to a pane that wants nothing. Key hints quoted in a
     * transcript (a diff of these very rules, a tool's output) are not a prompt.
     */
    @Test
    public void quotedKeyHintsAreNotAPrompt() {
        assertEquals(AgentStatus.State.IDLE, read(AgentStatus.AGENT_CLAUDE,
            "● Update(AgentScreenRulesTest.java)\n"
                + "  + \"Enter to select · ↑/↓ to navigate · Esc to cancel\\n\"));\n"
                + "  + \"MCP server \\\"files\\\" requests your input\\n\\nEsc to cancel\"\n"
                + "  + \"Run a dynamic workflow?\\n  Esc to cancel\\n\"\n"
                + "\n❯ \n  ? for shortcuts\n"));
        assertEquals(AgentStatus.State.WORKING, read(AgentStatus.AGENT_COPILOT,
            "● Reading the installer\n  Press Enter to confirm the licence\n\n"
                + "◎ Thinking (Esc to cancel · 1.2 KiB)\n"));
        // Either order on the footer still counts.
        assertEquals(AgentStatus.State.BLOCKED, read(AgentStatus.AGENT_COPILOT,
            "Pick one\n❯ a\n  b\n\n Esc to cancel · ↑↓ to navigate · Enter to select\n"));
    }

    /** A long line of padded segments is read in bounded time, not by trying every split. */
    @Test(timeout = 2000)
    public void aLineOfManySegmentsDoesNotStallTheRules() {
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < 400; i++) line.append("status ").append(i % 7).append("   ·   ");
        assertEquals(AgentStatus.State.IDLE,
            read(AgentStatus.AGENT_COPILOT, line + "\n" + line + "\n"));
    }

    @Test
    public void kindFor_namesTheAgentsUnderTheirOtherNames() {
        assertEquals(AgentStatus.AGENT_KIRO,
            AgentStatus.kindFor("kiro-cli", Collections.singletonList("kiro-cli")));
        assertEquals(AgentStatus.AGENT_COPILOT, AgentStatus.kindFor("node",
            Arrays.asList("node", "/usr/lib/node_modules/@github/copilot/github-copilot.js")));
        // A program inside proot-distro is an ordinary process with its own argv.
        assertEquals(AgentStatus.AGENT_GEMINI, AgentStatus.kindFor("node",
            Arrays.asList("node", "/usr/local/bin/gemini")));
        for (AgentScreenRules.Rule rule : AgentScreenRules.rules()) {
            assertTrue(rule.agent, AgentStatus.kindFor(rule.agent, null) != null);
            assertTrue(rule.agent, AgentStatus.hasScreenRules(rule.agent));
        }
    }

    @Test
    public void blockedOutranksAStaleWorkingFooterOnTheSameScreen() {
        String both = CLAUDE_WORKING + CLAUDE_BLOCKED;
        assertEquals(AgentStatus.State.BLOCKED, AgentScreenRules.classify(
            AgentStatus.AGENT_CLAUDE, both, true));
    }

    @Test
    public void noAgentAndNoMatchClassifyToNothing() {
        assertNull(AgentScreenRules.classify(null, CLAUDE_BLOCKED, true));
        assertNull(AgentScreenRules.classify(AgentStatus.AGENT_CLAUDE,
            "$ ls\nbuild  src  README.md\n$ ", false));
        assertNull(AgentScreenRules.classify(AgentStatus.AGENT_CLAUDE, "", true));
    }

    @Test
    public void anAgentWithoutRulesOnlyEverWorksOrIdles() {
        assertEquals(AgentStatus.State.WORKING,
            AgentScreenRules.classify("aider", CLAUDE_BLOCKED, true));
        assertEquals(AgentStatus.State.IDLE,
            AgentScreenRules.classify("aider", CLAUDE_BLOCKED, false));
    }

    @Test
    public void tail_keepsOnlyTheLastNonBlankRows() {
        StringBuilder screen = new StringBuilder();
        for (int i = 0; i < 40; i++) screen.append("line ").append(i).append("\n\n");
        String tail = AgentScreenRules.tail(screen.toString(), 3);
        assertEquals("line 37\nline 38\nline 39\n", tail);
        assertEquals("", AgentScreenRules.tail(null, 4));
    }

    @Test
    public void kindFor_namesAgentsIncludingNodeLaunchedOnes() {
        assertEquals(AgentStatus.AGENT_CLAUDE,
            AgentStatus.kindFor("claude", Collections.singletonList("/usr/bin/claude")));
        assertEquals(AgentStatus.AGENT_CODEX,
            AgentStatus.kindFor("codex", Collections.singletonList("codex")));
        assertEquals(AgentStatus.AGENT_CLAUDE, AgentStatus.kindFor("node",
            Arrays.asList("node", "--no-warnings", "/data/data/com.termux/files/usr/bin/claude",
                "--model", "opus")));
        assertEquals("cursor-agent", AgentStatus.kindFor("cursor-agent",
            Collections.singletonList("cursor-agent")));
        assertNull(AgentStatus.kindFor("bash", Collections.singletonList("bash")));
        assertNull(AgentStatus.kindFor("node",
            Arrays.asList("node", "server.js", "--name", "claude")));
        assertTrue(AgentStatus.hasScreenRules(AgentStatus.AGENT_CLAUDE));
        assertTrue(!AgentStatus.hasScreenRules("aider"));
    }

    @Test
    public void rollUp_ordersBlockedOverWorkingOverIdleOverNothing() {
        assertNull(AgentStatus.rollUp((AgentStatus.State) null, null));
        assertEquals(AgentStatus.State.IDLE,
            AgentStatus.rollUp(AgentStatus.State.IDLE, null));
        assertEquals(AgentStatus.State.WORKING,
            AgentStatus.rollUp(AgentStatus.State.IDLE, AgentStatus.State.WORKING));
        assertEquals(AgentStatus.State.BLOCKED,
            AgentStatus.rollUp(AgentStatus.State.WORKING, AgentStatus.State.BLOCKED));
        assertEquals(AgentStatus.State.BLOCKED,
            AgentStatus.rollUp(AgentStatus.State.BLOCKED, AgentStatus.State.WORKING));
        assertEquals(AgentStatus.State.BLOCKED, AgentStatus.rollUp(Arrays.asList(
            new AgentStatus("claude", AgentStatus.State.IDLE, AgentStatus.Source.SCREEN, 0L),
            new AgentStatus("codex", AgentStatus.State.BLOCKED, AgentStatus.Source.HOOK, 0L),
            new AgentStatus("claude", AgentStatus.State.WORKING, AgentStatus.Source.SCREEN, 0L))));
        assertNull(AgentStatus.rollUp(Collections.<AgentStatus>emptyList()));
    }
}
