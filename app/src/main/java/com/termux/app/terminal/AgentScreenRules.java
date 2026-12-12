/*
 * Adapted from herdr agent-detection manifests, herdr contributors.
 * SPDX-License-Identifier: Apache-2.0
 * Modified for Termux Launcher: ordered Java title/screen rules and launcher state mapping.
 * See LICENSES/Apache-2.0.txt for the Apache-2.0 text and THIRD_PARTY_NOTICES.md.
 */
package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The fallback reading: what the bottom of a pane says the agent in it is doing, for agents that
 * report nothing of their own. Modelled on herdr's screen manifests — a table of per-agent
 * patterns, matched in precedence order against the visible screen, first match wins. herdr's
 * conditions (all of these, any of those, none of that, over a named part of the screen) are
 * folded into one pattern each, read over the same bottom rows; a rule whose prompt sits higher
 * than that is simply not seen.
 *
 * <p>Blocked is deliberately strict. A quiet pane is not a blocked pane: only a visible approval or
 * question prompt counts, because a wrong "Needs you" sends the user to a pane that wants nothing,
 * which is worse than a missed one. Agents with no rules of their own fall back to
 * {@link #classifyGeneric(boolean)}, which can never say blocked.
 *
 * <p>Free of Android imports, so every rule here is unit-testable.
 */
public final class AgentScreenRules {

    /** How many of the screen's last rows a rule may look at. A prompt sits at the bottom. */
    public static final int TAIL_ROWS = 12;

    /**
     * One pattern and the state it proves. A null state is a hold: the screen is showing something
     * that says nothing about the turn (a transcript viewer, a model picker), so the last reading
     * stands and no later rule gets to guess from it.
     */
    public static final class Rule {
        @NonNull public final String agent;
        @Nullable public final AgentStatus.State state;
        @NonNull public final Pattern pattern;

        Rule(@NonNull String agent, @Nullable AgentStatus.State state, @NonNull String regex) {
            this.agent = agent;
            this.state = state;
            this.pattern = Pattern.compile(regex);
        }
    }

    /**
     * Ordered blocked, working, idle per agent: a Claude screen that shows both a permission prompt
     * and a stale "esc to interrupt" footer is blocked, not working.
     *
     * <p>To add an agent, append its three groups here in the same order and teach
     * {@link AgentStatus} its binary name. Nothing else knows the rules exist.
     */
    private static final List<Rule> RULES = buildRules();

    private static List<Rule> buildRules() {
        List<Rule> rules = new ArrayList<>();

        // --- Claude Code ---
        // The transcript viewer and the model picker say nothing about the turn.
        rules.add(new Rule(AgentStatus.AGENT_CLAUDE, null,
            "(?i)showing detailed transcript"));
        rules.add(new Rule(AgentStatus.AGENT_CLAUDE, null,
            "(?is)\\A(?=.*select model)(?=.*enter to (?:set as default|save))(?=.*esc to cancel)"
                + "(?!.*do you want to proceed\\?)(?!.*enter to select)"));
        rules.add(new Rule(AgentStatus.AGENT_CLAUDE, AgentStatus.State.BLOCKED,
            "(?mi)^\\s*do you want to\\b"));
        rules.add(new Rule(AgentStatus.AGENT_CLAUDE, AgentStatus.State.BLOCKED,
            "(?mi)^\\s*[\u276F\u203A\u25B8\u25B6]\\s*1[.)]\\s*yes\\b"));
        rules.add(new Rule(AgentStatus.AGENT_CLAUDE, AgentStatus.State.BLOCKED,
            "(?mi)^\\s*\\d+[.)]\\s*(?:yes|no)\\b.*\\R\\s*\\d+[.)]\\s*(?:yes|no)\\b"));
        rules.add(new Rule(AgentStatus.AGENT_CLAUDE, AgentStatus.State.BLOCKED,
            "(?mi)^\\s*allow\\b.*\\?\\s*$|waiting for your input"));
        // A form: a question with choices, an MCP server asking for input, a workflow to approve.
        rules.add(new Rule(AgentStatus.AGENT_CLAUDE, AgentStatus.State.BLOCKED,
            "(?mi)^[ \\t]*enter\\s+to\\s+(?:confirm|select\\s+\u00B7\\s+(?:(?:tab/arrow|arrow)\\s+keys"
                + "|arrows|\u2191/\u2193|\u2191\u2193)\\s+to\\s+navigate)\\s+\u00B7\\s+esc\\s+to\\s+cancel[ \\t]*$"));
        rules.add(new Rule(AgentStatus.AGENT_CLAUDE, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*(?m:^\\s*run a dynamic workflow\\?))(?=.*(?m:^\\s*esc to cancel\\s*$))"));
        rules.add(new Rule(AgentStatus.AGENT_CLAUDE, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*esc to cancel)"
                + "(?=.*(?m:^\\s*MCP server [\"\u201C][^\\n]+[\"\u201D] requests your input\\s*$))"));
        rules.add(new Rule(AgentStatus.AGENT_CLAUDE, AgentStatus.State.WORKING,
            "(?i)esc to interrupt|ctrl\\+c to interrupt|\\(thinking|(?m)^\\W{0,4}thinking\\b"));
        // The activity line: a spinner glyph, a verb and an ellipsis, with or without its timer.
        rules.add(new Rule(AgentStatus.AGENT_CLAUDE, AgentStatus.State.WORKING,
            "(?m)^\\s*[*\u00B7\u2722\u2733\u2736\u273B\u273D]\\s+\\S.*\u2026(?:\\s+\\(\\d+[smh](?:\\s|\u00B7)|\\s*$)"));
        rules.add(new Rule(AgentStatus.AGENT_CLAUDE, AgentStatus.State.WORKING,
            "(?m)^\\s*[*\u00B7\u2722\u2733\u2736\u273B\u273D]\\s+Waiting for [1-9]\\d* "
                + "background agents? to finish\\s*$"));
        rules.add(new Rule(AgentStatus.AGENT_CLAUDE, AgentStatus.State.WORKING,
            "(?m)^[*\u00B7\u2722\u2733\u2736\u273B\u273D][ \\t]+\\S.*\u00B7\\s*[1-9]\\d*"
                + "\\s+MCP\\s+tasks?\\s+still\\s+running\\s*$"));
        rules.add(new Rule(AgentStatus.AGENT_CLAUDE, AgentStatus.State.IDLE,
            "(?mi)^\\s*[\u276F>]\\s*$|\\? for shortcuts|try \"|bypass permissions"));

        // --- Codex ---
        rules.add(new Rule(AgentStatus.AGENT_CODEX, null,
            "(?is)\\A(?=.*\u2191/\u2193 to scroll)(?=.*pgup/pgdn to)(?=.*home/end to jump)"
                + "(?=.*q to quit)"));
        rules.add(new Rule(AgentStatus.AGENT_CODEX, AgentStatus.State.BLOCKED,
            "(?mi)^\\s*allow command\\b|^\\s*do you want to\\b|\\byes, proceed\\b"));
        rules.add(new Rule(AgentStatus.AGENT_CODEX, AgentStatus.State.BLOCKED,
            "(?mi)^\\s*[\u276F\u203A\u25B8\u25B6]?\\s*\\d*[.)]?\\s*approve\\b|[\\[(]y/n[\\])]"));
        rules.add(new Rule(AgentStatus.AGENT_CODEX, AgentStatus.State.BLOCKED,
            "(?i)press enter to confirm or esc to cancel|enter to submit answer|"
                + "enter to submit all"));
        // Its start-up questions: an update on offer (the old dialog and the newer picker) and
        // whether to trust the folder. They only count while they are within the rows read.
        rules.add(new Rule(AgentStatus.AGENT_CODEX, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*update available!)(?=.*update now)"
                + "(?=.*skip\\s+until\\s+next\\s+version)(?=.*press enter to continue\\s*\\z)"));
        rules.add(new Rule(AgentStatus.AGENT_CODEX, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*(?m:^\\s*update\\s+available\\s+\u00B7))"
                + "(?=.*enter\\s+continue\\s+\u00B7\\s+esc\\s+skip\\s*\\z)"));
        rules.add(new Rule(AgentStatus.AGENT_CODEX, AgentStatus.State.BLOCKED,
            "(?is)do\\s+you\\s+trust\\s+the\\s+contents\\s+of\\s+this\\s+directory\\?"));
        rules.add(new Rule(AgentStatus.AGENT_CODEX, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*trust this folder\\?)(?=.*codex can read, edit, and run files here)"
                + "(?=.*(?:trust and continue|enter continue))"));
        rules.add(new Rule(AgentStatus.AGENT_CODEX, AgentStatus.State.WORKING,
            "(?i)esc to interrupt|working \\("));
        rules.add(new Rule(AgentStatus.AGENT_CODEX, AgentStatus.State.IDLE,
            "(?mi)ask codex to do anything|^\\s*[\u00BB\u203A]\\s*$"));

        // --- pi (no OSC title of its own, so the screen is all there is) ---
        rules.add(new Rule(AgentStatus.AGENT_PI, AgentStatus.State.WORKING,
            "(?i)working\\.\\.\\."));
        // Newer builds: a spinner and "Working", on a line of its own or set into the box border.
        rules.add(new Rule(AgentStatus.AGENT_PI, AgentStatus.State.WORKING,
            "(?m)^\\s*(?:\u2500\u2500 )?[\u280B\u2819\u2839\u2838\u283C\u2834\u2826\u2827\u2807\u280F] Working(?: \u2500+)?\\s*$"));

        // --- opencode ---
        rules.add(new Rule(AgentStatus.AGENT_OPENCODE, AgentStatus.State.BLOCKED,
            "(?i)\u25B3\\s*permission required"));
        // Its other prompts have no headline, only a footer of key hints: a dismiss, a commit and a
        // way to move between the options. All three together, in any order, are the prompt.
        rules.add(new Rule(AgentStatus.AGENT_OPENCODE, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*esc dismiss)(?=.*(?:enter confirm|enter submit|enter toggle))"
                + "(?=.*(?:\u2191\u2193 select|\u21C6 tab))"));
        rules.add(new Rule(AgentStatus.AGENT_OPENCODE, AgentStatus.State.WORKING,
            "(?i)esc to interrupt|ctrl\\+c to interrupt|opencode.*esc (?:again to )?interrupt"));
        rules.add(new Rule(AgentStatus.AGENT_OPENCODE, AgentStatus.State.WORKING,
            "[\u25A0\u2B1D]{4,}"));

        // --- Gemini CLI ---
        rules.add(new Rule(AgentStatus.AGENT_GEMINI, AgentStatus.State.BLOCKED,
            "(?i)\u2502 Apply this change|\u2502 Allow execution"));
        rules.add(new Rule(AgentStatus.AGENT_GEMINI, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*yes)(?=.*(?:waiting for user confirmation|do you want to proceed))"));
        rules.add(new Rule(AgentStatus.AGENT_GEMINI, AgentStatus.State.BLOCKED,
            "(?mi)^\\s*\u276F.*(?:yes|allow)"));
        rules.add(new Rule(AgentStatus.AGENT_GEMINI, AgentStatus.State.WORKING,
            "(?i)esc to cancel"));
        // Nothing on the screen says working or waiting: it is resting.
        rules.add(new Rule(AgentStatus.AGENT_GEMINI, AgentStatus.State.IDLE,
            "\\S"));

        // --- Cursor ---
        rules.add(new Rule(AgentStatus.AGENT_CURSOR, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*write to this file\\?)(?=.*proceed \\(y\\))"));
        rules.add(new Rule(AgentStatus.AGENT_CURSOR, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*waiting for approval)(?=.*run this command\\?)"
                + "(?=.*(?:run \\(once\\) \\(y\\)|skip \\(esc or n\\)))"));
        rules.add(new Rule(AgentStatus.AGENT_CURSOR, AgentStatus.State.BLOCKED,
            "(?i)\\(y\\) \\(enter\\)|keep \\(n\\)|skip \\(esc or n\\)"));
        rules.add(new Rule(AgentStatus.AGENT_CURSOR, AgentStatus.State.BLOCKED,
            "(?mi)^\\s*allow .*\\(y\\)|^\\s*(?:\u2192\\s*)?run .*\\(y\\)"));
        rules.add(new Rule(AgentStatus.AGENT_CURSOR, AgentStatus.State.WORKING,
            "(?i)ctrl\\+c to stop|\\b[1-9][0-9]*\\s+background\\s+tasks?\\b"));
        rules.add(new Rule(AgentStatus.AGENT_CURSOR, AgentStatus.State.WORKING,
            "(?m)^\\s*(?:\u2B21|\u2B22|[\u2800-\u28FF]+)\\s+\\p{L}+\\w*ing\\b"));
        // Nothing on the screen says working or waiting: it is resting.
        rules.add(new Rule(AgentStatus.AGENT_CURSOR, AgentStatus.State.IDLE,
            "\\S"));

        // --- Cline ---
        rules.add(new Rule(AgentStatus.AGENT_CLINE, AgentStatus.State.BLOCKED,
            "(?i)let cline use this tool"));
        rules.add(new Rule(AgentStatus.AGENT_CLINE, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*\\[(?:act|plan) mode\\])(?=.*(?:execute command\\?|use this tool\\?))"
                + "(?=.*yes)"));
        rules.add(new Rule(AgentStatus.AGENT_CLINE, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*cline needs permission)(?=.*approve tool call\\?)(?=.*\\[y\\] approve)"
                + "(?=.*\\[n\\] deny)"));
        rules.add(new Rule(AgentStatus.AGENT_CLINE, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*(?m:^\\s*Cline is asking a question\\s*$))(?=.*\\(Tab\\))"
                + "(?=.*Shift\\+Tab)"));
        rules.add(new Rule(AgentStatus.AGENT_CLINE, AgentStatus.State.WORKING,
            "(?m)^\\s*[\u2801-\u28FF]\\s+\\S|(?i)thinking\\.\\.\\. \\(esc to cancel\\)"));
        rules.add(new Rule(AgentStatus.AGENT_CLINE, AgentStatus.State.IDLE,
            "(?s)\\A(?=.*(?m:^\\s*\u276F(?:\\s.*)?$))(?=.*\u2500)(?=.*\\(Tab\\))(?=.*Shift\\+Tab)"));
        // Between its composer and a question, anything Cline draws is a turn in progress.
        rules.add(new Rule(AgentStatus.AGENT_CLINE, AgentStatus.State.WORKING,
            "\\S"));

        // --- GitHub Copilot CLI ---
        // A choice to make: one footer line offers both a way to commit and a way out. On one
        // line, because "Esc to cancel" alone is also what it shows while it works.
        rules.add(new Rule(AgentStatus.AGENT_COPILOT, AgentStatus.State.BLOCKED,
            "(?mi)\\benter\\s+(?:(?:to\\s+)?select|to\\s+(?:confirm|submit)|accept)\\b[^\\n]*"
                + "\\besc\\s+(?:to\\s+)?cancel\\b"));
        rules.add(new Rule(AgentStatus.AGENT_COPILOT, AgentStatus.State.BLOCKED,
            "(?mi)\\besc\\s+(?:to\\s+)?cancel\\b[^\\n]*"
                + "\\benter\\s+(?:(?:to\\s+)?select|to\\s+(?:confirm|submit)|accept)\\b"));
        rules.add(new Rule(AgentStatus.AGENT_COPILOT, AgentStatus.State.WORKING,
            "(?mi)^\\s*(?:[a-z][a-z0-9 -]{0,20}\u00B7\\s*){0,4}[\u25CE\u25C9\u25CF\u25CB\u2801-\u28FF]\\s+Waiting for background agents(?:\\s|\u00B7|$)"));
        rules.add(new Rule(AgentStatus.AGENT_COPILOT, AgentStatus.State.WORKING,
            "(?i)esc to cancel|esc cancel|esc again to cancel|esc interrupt"));
        rules.add(new Rule(AgentStatus.AGENT_COPILOT, AgentStatus.State.WORKING,
            "(?mi)^[ \\t]*(?:[a-z][a-z0-9 -]{0,20}\u00B7[ \\t]*){0,4}"
                + "[\u25CE\u25C9\u25CF\u25CB\u2801-\u28FF][ \\t]+\\S[^\\n]*?(?:ctrl\\+c|"
                + "esc esc)[ \\t]+interrupt\\b"));
        // Nothing on the screen says working or waiting: it is resting.
        rules.add(new Rule(AgentStatus.AGENT_COPILOT, AgentStatus.State.IDLE,
            "\\S"));

        // --- Droid ---
        rules.add(new Rule(AgentStatus.AGENT_DROID, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*enter to select)(?=.*esc to cancel)(?=.*\u2191\u2193 to navigate)"
                + "(?=.*> (?:yes, allow|no, cancel))"));
        rules.add(new Rule(AgentStatus.AGENT_DROID, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*enter select)(?=.*esc cancel)(?=.*\u2191/?\u2193 navigate)"));
        rules.add(new Rule(AgentStatus.AGENT_DROID, AgentStatus.State.WORKING,
            "(?i)esc to stop"));
        // Nothing on the screen says working or waiting: it is resting.
        rules.add(new Rule(AgentStatus.AGENT_DROID, AgentStatus.State.IDLE,
            "\\S"));

        // --- Kiro ---
        // Its empty composer is the one sure sign of rest, so it is read before anything else.
        rules.add(new Rule(AgentStatus.AGENT_KIRO, AgentStatus.State.IDLE,
            "(?mi)^\\s*[>\u203A]\\s*ask a question or describe a task(?:\\s+(?:enter|"
                + "\u21B5))?\\s*$"));
        rules.add(new Rule(AgentStatus.AGENT_KIRO, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*\\besc\\s+to\\s+close\\b)(?=.*(?m:^\\s*(?:[>\u276F]\\s*)?(?:allow|"
                + "always allow|deny|always deny|yes, single permission|"
                + "trust, always allow in this session|no \\(tab to edit\\)|"
                + "(?:trust )?entire tool\\b.*)\\s*$))"));
        rules.add(new Rule(AgentStatus.AGENT_KIRO, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*tool approval)(?=.*approve all pending)"
                + "(?=.*configure individually \\(agent monitor\\))(?=.*exit \\(cancel subagents\\))"));
        rules.add(new Rule(AgentStatus.AGENT_KIRO, AgentStatus.State.BLOCKED,
            "(?is)\\A(?=.*to navigate)(?=.*to submit)(?=.*esc to cancel)"));
        rules.add(new Rule(AgentStatus.AGENT_KIRO, AgentStatus.State.WORKING,
            "(?is)\\A(?=.*kiro is working)(?=.*type to steer)(?=.*ctrl\\+s to queue)"));
        // Nothing on the screen says working or waiting: it is resting.
        rules.add(new Rule(AgentStatus.AGENT_KIRO, AgentStatus.State.IDLE,
            "\\S"));

        return Collections.unmodifiableList(rules);
    }

    private AgentScreenRules() {}

    /** The rule table, for tests and for anyone counting what an agent knows. */
    @NonNull
    public static List<Rule> rules() {
        return RULES;
    }

    /**
     * What {@code screen} says {@code agent} is doing, or null when no rule matched and the caller
     * should keep whatever it already had.
     *
     * @param screen the last {@link #TAIL_ROWS} rows of the pane, as plain text.
     * @param cpuWorking the CPU-based working flag, used only for agents with no rules.
     */
    @Nullable
    public static AgentStatus.State classify(@Nullable String agent, @Nullable String screen,
                                             boolean cpuWorking) {
        if (agent == null) return null;
        if (!hasRules(agent)) return classifyGeneric(cpuWorking);
        if (screen == null || screen.isEmpty()) return null;
        for (Rule rule : RULES) {
            if (!rule.agent.equals(agent)) continue;
            if (rule.pattern.matcher(screen).find()) return rule.state;
        }
        return null;
    }

    /**
     * Whether {@code screen} is one of {@code agent}'s own viewers or pickers: the first rule it
     * matches says nothing about the turn. Such a screen is not the agent asking either.
     */
    public static boolean holds(@Nullable String agent, @Nullable String screen) {
        if (agent == null || screen == null || screen.isEmpty()) return false;
        for (Rule rule : RULES) {
            if (!rule.agent.equals(agent)) continue;
            if (rule.pattern.matcher(screen).find()) return rule.state == null;
        }
        return false;
    }

    /** Whether {@code agent} has rules in the table, rather than only the CPU fallback. */
    public static boolean hasRules(@Nullable String agent) {
        if (agent == null) return false;
        for (Rule rule : RULES) {
            if (rule.agent.equals(agent)) return true;
        }
        return false;
    }

    /**
     * The reading for a known agent with no rules of its own: the pane's CPU says working or it
     * does not. Never blocked — nothing here has seen a prompt.
     */
    @NonNull
    public static AgentStatus.State classifyGeneric(boolean cpuWorking) {
        return cpuWorking ? AgentStatus.State.WORKING : AgentStatus.State.IDLE;
    }

    /** The last {@code rows} lines of {@code text}, blank lines dropped. */
    @NonNull
    public static String tail(@Nullable String text, int rows) {
        if (text == null || text.isEmpty()) return "";
        String[] lines = text.split("\n");
        StringBuilder out = new StringBuilder();
        int kept = 0;
        for (int i = lines.length - 1; i >= 0 && kept < rows; i--) {
            if (lines[i].trim().isEmpty()) continue;
            out.insert(0, lines[i] + "\n");
            kept++;
        }
        return out.toString();
    }
}
