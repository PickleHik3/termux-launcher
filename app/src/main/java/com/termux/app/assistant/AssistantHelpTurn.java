package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Help answers from the user guide (the {@link GuideIndex} the APK carries) for a guided model: it
 * gets one request, with the best sections for the question added to it. An agent reads the guide
 * as files (ADR 0077).
 */
final class AssistantHelpTurn {
    /** Sections a request carries, and the share of its window they may take. */
    static final int EXCERPT_SECTIONS = 5;
    static final int EXCERPT_WINDOW_DIVISOR = 8;
    /** What they may take of a small window (2048 on a phone with little memory), where an eighth says nothing. */
    static final int EXCERPT_MIN_TOKENS = 360;
    /**
     * The {@link GuideSearch#relevance} and {@link GuideSearch#coverage} below which an on-device
     * message carries no sections. They stay in the chat, so chat must not carry them: measured on
     * the guide, the two keep 67 of 70 help questions and leave 24 of 25 chat messages bare.
     */
    static final double MIN_RELEVANCE = 7.0;
    static final double MIN_COVERAGE = 0.4;

    /** An on-device model's instructions when no settings are offered: a question, or chat. */
    static final String LOCAL_INSTRUCTIONS =
        "You are the assistant of Trmx Launcher, an Android home screen with a built-in terminal. "
            + "Answer in at most three short sentences. A question about the launcher comes with parts of "
            + "its guide: answer only from them, naming keys, buttons and menus as they do, and never "
            + "mention the guide or the text you were given. Answer anything else, thanks, small talk and "
            + "general questions too, in your own words. If a question is about the launcher and they do "
            + "not answer it, or none came, say you are not sure and suggest the search in Settings; "
            + "never guess a menu or a key.";

    /** Heads the sections an on-device request carries; its instructions say what they are for. */
    static final String LOCAL_EXCERPTS_LEAD = "(Guide parts:)";

    /**
     * Pages written for programs, coding agents and developers, or for another edition. They share
     * the words of an everyday question ("split a pane") and answer it with a command, so for an
     * on-device model, which gets only the best few sections, they count for less.
     */
    private static final java.util.Set<String> SPECIAL_PAGES = new java.util.HashSet<>(java.util.Arrays.asList(
        "Agent_Skills.md", "Agent_Status.md", "Developer_Docs.md",
        "LauncherCtl.md", "LauncherCtl_API.md", "Linux_Environment.md", "Moving_To_Trmx.md", "Nix_Fork_Differences.md",
        "Nix_Getting_Started.md", "Nix_Package_Management.md", "On_Device_AI_Backends.md",
        "Programs_Inside_The_Terminal.md", "Settings_Reference.md", "Terminal_Kitty_Protocols.md",
        "VAJ_To_Nix_Migration.md", "index.md"));
    static final double SPECIAL_WEIGHT = 0.5;
    /** The most of one section an on-device request carries, and the least worth sending. */
    static final int EXCERPT_SECTION_CHARS = 900;
    static final int EXCERPT_LEAST_CHARS = 200;
    /** Sections an on-device request's room is shared between: the best is not always the first. */
    static final int EXCERPT_SHARES = 3;

    @NonNull private final GuideIndex index;
    /** The search for {@link #excerpts(String, int)}, with {@link #SPECIAL_PAGES} counting for less. */
    @NonNull private final GuideSearch everyday;
    private final double minRelevance;

    AssistantHelpTurn(@NonNull GuideIndex index) {
        this(index, MIN_RELEVANCE);
    }

    /** With another relevance floor: a tiny test guide scores far lower than the real one. */
    AssistantHelpTurn(@NonNull GuideIndex index, double minRelevance) {
        this.index = index;
        double[] weights = new double[index.sections.size()];
        for (int i = 0; i < weights.length; i++) {
            weights[i] = SPECIAL_PAGES.contains(index.sections.get(i).page) ? SPECIAL_WEIGHT : 1.0;
        }
        this.everyday = new GuideSearch(index).weighted(weights);
        this.minRelevance = minRelevance;
    }

    @NonNull
    GuideIndex index() {
        return index;
    }

    /** The tokens an on-device request's sections may take in {@code window}. */
    static int excerptBudget(int window) {
        return Math.max(EXCERPT_MIN_TOKENS, window / EXCERPT_WINDOW_DIVISOR);
    }

    /**
     * The best sections for {@code question}, each cut to its best paragraphs so that
     * {@link #EXCERPT_SHARES} of them fit, under {@link #LOCAL_EXCERPTS_LEAD}, within
     * {@code budgetTokens}; null when it is not about the launcher (below the relevance floor), no
     * section matches or none fits.
     */
    @Nullable
    String excerpts(@NonNull String question, int budgetTokens) {
        if (everyday.relevance(question) < minRelevance
            || everyday.coverage(question) < MIN_COVERAGE) return null;
        int room = budgetTokens * 3 - LOCAL_EXCERPTS_LEAD.length();
        int most = Math.min(EXCERPT_SECTION_CHARS, room / EXCERPT_SHARES);
        StringBuilder out = new StringBuilder();
        for (GuideSearch.Hit hit : everyday.search(question, EXCERPT_SECTIONS)) {
            GuideIndex.Section s = index.sections.get(hit.section);
            String head = "\n\n" + s.label() + "\n";
            int left = Math.min(most, room - out.length()) - head.length();
            if (s.text.isEmpty() || (left < EXCERPT_LEAST_CHARS && left < s.text.length())) continue;
            out.append(head).append(everyday.passage(question, s.text, left));
        }
        return out.length() == 0 ? null : LOCAL_EXCERPTS_LEAD + out;
    }
}
