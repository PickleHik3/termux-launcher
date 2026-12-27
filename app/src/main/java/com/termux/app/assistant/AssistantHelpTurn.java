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
 * Help answers from the user guide (the {@link GuideIndex} the APK carries). A cloud model finds
 * the sections itself: it is offered {@link #tools()} for {@link #TOOL_ROUNDS} requests, the phone
 * answers each call by word matching ({@link #run}), and the next request has the guide tools off,
 * so the answer comes by then. An on-device model gets one request with the best sections for the
 * question added to it ({@link #excerpts}).
 */
final class AssistantHelpTurn {
    static final String TOOL_SEARCH = "search_guides";
    static final String TOOL_READ = "read_section";
    static final String TOOL_LIST_GUIDES = "list_guides";
    static final String TOOL_LIST_SECTIONS = "list_sections";

    /** Requests that carry the guide tools; the one after them answers. */
    static final int TOOL_ROUNDS = 2;
    /** Sections a search lists. */
    static final int SEARCH_RESULTS = 5;
    /** Words of a section a search result shows. */
    static final int PREVIEW_WORDS = 22;
    /** A section longer than this is cut when read, so one call cannot fill the window. */
    static final int READ_CHARS = 6000;
    /** Sections an on-device request carries, and the share of its window they may take. */
    static final int EXCERPT_SECTIONS = 5;
    /** Sections a cloud model's answering request carries: the ones it read, then the best. */
    static final int ANSWER_SECTIONS = 4;
    /** A section longer than this is cut in an answering request. */
    static final int ANSWER_SECTION_CHARS = 4000;
    /**
     * What an answering request's sections may take: all of them. It goes only to a cloud model,
     * whose window the phone cannot read (the chat is fitted to a small one) but which is far wider.
     */
    static final int ANSWER_BUDGET_TOKENS = ANSWER_SECTIONS * (ANSWER_SECTION_CHARS + 200) / 3 + 200;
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

    static final String INSTRUCTIONS =
        "You are the assistant of Trmx Launcher, an Android home screen with a built-in terminal. "
            + "When the user asks how to do something in the launcher, what something in it is, or why "
            + "it misbehaves, find the answer in its user guide with the tools: search_guides, then "
            + "read_section for what looks right; if nothing fits, search again with other words, or "
            + "browse with list_guides and list_sections. Answer only from sections you have read, in "
            + "at most four short sentences, naming buttons, menus and gestures as the guide does. If "
            + "the guide does not cover it, say so in one sentence; never guess. Do not mention the "
            + "guide's sections or ids. For anything else, answer without the tools.";

    /**
     * Joins {@link #INSTRUCTIONS} to a settings turn's: without it a complaint a setting fixes
     * ("my eyes hurt at night") was answered from the guide instead of changed.
     */
    static final String SETTINGS_FIRST =
        "When the user wants something changed and a setting listed below does it, change it with "
            + "set_settings, or ask with ask_user, without reading the guide; keep the guide for "
            + "how-to questions no listed setting answers.";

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

    /** Heads the sections a cloud model's answering request carries. */
    static final String EXCERPTS_LEAD =
        "(Parts of the Trmx Launcher user guide that may help. If the question is about the launcher, "
            + "answer from them in at most four short sentences, naming things as they do; if they do "
            + "not cover it, say so. Otherwise ignore them.)";

    /**
     * Pages written for programs, coding agents and developers, or for another edition. They share
     * the words of an everyday question ("split a pane") and answer it with a command, so for an
     * on-device model, which gets only the best few sections, they count for less.
     */
    private static final java.util.Set<String> SPECIAL_PAGES = new java.util.HashSet<>(java.util.Arrays.asList(
        "Agent_Skills.md", "Agent_Status.md", "Building_Terminal_Showcase_Tools.md", "Developer_Docs.md",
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
    @NonNull private final GuideSearch search;
    /** The search for {@link #excerpts(String, int)}, with {@link #SPECIAL_PAGES} counting for less. */
    @NonNull private final GuideSearch everyday;
    /** The sections {@link #TOOL_READ} returned this turn, in the order they were read. */
    private final java.util.LinkedHashSet<Integer> read = new java.util.LinkedHashSet<>();

    private final double minRelevance;

    AssistantHelpTurn(@NonNull GuideIndex index) {
        this(index, MIN_RELEVANCE);
    }

    /** With another relevance floor: a tiny test guide scores far lower than the real one. */
    AssistantHelpTurn(@NonNull GuideIndex index, double minRelevance) {
        this.index = index;
        this.search = new GuideSearch(index);
        double[] weights = new double[index.sections.size()];
        for (int i = 0; i < weights.length; i++) {
            weights[i] = SPECIAL_PAGES.contains(index.sections.get(i).page) ? SPECIAL_WEIGHT : 1.0;
        }
        this.everyday = search.weighted(weights);
        this.minRelevance = minRelevance;
    }

    @NonNull
    GuideIndex index() {
        return index;
    }

    /** True for the name of one of the guide tools. */
    static boolean isGuideTool(@Nullable String name) {
        return TOOL_SEARCH.equals(name) || TOOL_READ.equals(name) || TOOL_LIST_GUIDES.equals(name)
            || TOOL_LIST_SECTIONS.equals(name);
    }

    /**
     * True when a reply's text is a tool call in the model's own markup, which some servers pass
     * through as text after a long run of tool calls instead of reading it.
     */
    static boolean isLeakedCall(@Nullable String text) {
        return text != null && (text.contains("<|call|>") || text.contains("<|channel|>")
            || text.contains("to=functions."));
    }

    /** True when {@code written} (a call the server could not parse) names a guide tool. */
    static boolean namesGuideTool(@Nullable String written) {
        if (written == null) return false;
        return written.contains(TOOL_SEARCH) || written.contains(TOOL_READ)
            || written.contains(TOOL_LIST_GUIDES) || written.contains(TOOL_LIST_SECTIONS);
    }

    /** The guide tools, as a request's {@code tools} entries. */
    @NonNull
    static JSONArray tools() {
        try {
            return new JSONArray()
                .put(tool(TOOL_SEARCH, "Search the launcher's user guide. Returns up to 5 sections: "
                    + "id, title and first words.", "query", "words to search for"))
                .put(tool(TOOL_READ, "Read one guide section in full, by the id search_guides or "
                    + "list_sections gave.", "id", "section id, such as s12"))
                .put(tool(TOOL_LIST_GUIDES, "List the guide's pages, one line each.", null, null))
                .put(tool(TOOL_LIST_SECTIONS, "List the sections of one guide page, with their ids.",
                    "page", "page name, as list_guides gives it"));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    @NonNull
    private static JSONObject tool(@NonNull String name, @NonNull String description,
                                   @Nullable String parameter, @Nullable String parameterDescription)
        throws JSONException {
        JSONObject properties = new JSONObject();
        JSONObject parameters = new JSONObject().put("type", "object").put("properties", properties);
        if (parameter != null) {
            properties.put(parameter, new JSONObject().put("type", "string")
                .put("description", parameterDescription));
            parameters.put("required", new JSONArray().put(parameter));
        }
        return new JSONObject().put("type", "function").put("function", new JSONObject()
            .put("name", name).put("description", description).put("parameters", parameters));
    }

    /** Prompt tokens the tools and instructions cost, roughly. */
    static int reserveTokens() {
        return (INSTRUCTIONS.length() + tools().toString().length()) / 3 + 16;
    }

    /** What a guide tool returns for these arguments (a JSON object as text, as the model sent it). */
    @NonNull
    String run(@NonNull String name, @Nullable String arguments) {
        JSONObject args = parseArguments(arguments);
        switch (name) {
            case TOOL_SEARCH:
                return searchResult(args.optString("query", "").trim());
            case TOOL_READ:
                return readResult(args.optString("id", "").trim());
            case TOOL_LIST_GUIDES:
                return guideList();
            case TOOL_LIST_SECTIONS:
                return sectionList(args.optString("page", "").trim());
            default:
                return "Unknown tool.";
        }
    }

    @NonNull
    private static JSONObject parseArguments(@Nullable String arguments) {
        if (arguments == null || arguments.trim().isEmpty()) return new JSONObject();
        try {
            return new JSONObject(arguments);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    @NonNull
    private String searchResult(@NonNull String query) {
        List<GuideSearch.Hit> hits = search.search(query, SEARCH_RESULTS);
        if (hits.isEmpty()) return "No sections found.";
        StringBuilder out = new StringBuilder();
        for (GuideSearch.Hit hit : hits) {
            GuideIndex.Section s = index.sections.get(hit.section);
            if (out.length() > 0) out.append('\n');
            out.append(id(hit.section)).append(" | ").append(s.label()).append(" | ")
                .append(firstWords(s.text, PREVIEW_WORDS));
        }
        return out.toString();
    }

    @NonNull
    private String readResult(@NonNull String id) {
        int at = sectionAt(id);
        if (at < 0) return "No section with that id.";
        read.add(at);
        GuideIndex.Section s = index.sections.get(at);
        String text = s.text.length() > READ_CHARS ? s.text.substring(0, READ_CHARS) + " …" : s.text;
        return s.label() + "\n" + (text.isEmpty() ? "(This heading has no text of its own; see the "
            + "sections under it with list_sections.)" : text);
    }

    @NonNull
    private String guideList() {
        Map<String, String> pages = new LinkedHashMap<>();
        for (GuideIndex.Section s : index.sections) {
            String first = pages.get(s.page);
            if (first == null || first.isEmpty()) pages.put(s.page, firstSentence(s.text));
        }
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, String> page : pages.entrySet()) {
            if (out.length() > 0) out.append('\n');
            out.append(pageName(page.getKey()));
            if (!page.getValue().isEmpty()) out.append(": ").append(page.getValue());
        }
        return out.toString();
    }

    @NonNull
    private String sectionList(@NonNull String page) {
        String wanted = normalPage(page);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < index.sections.size(); i++) {
            GuideIndex.Section s = index.sections.get(i);
            if (!normalPage(s.page).equals(wanted)) continue;
            if (out.length() > 0) out.append('\n');
            out.append(id(i)).append(" | ").append(s.label());
        }
        return out.length() == 0 ? "No such page." : out.toString();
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

    /**
     * For a cloud model's answering request: the sections it read this turn, then the best for
     * {@code question}, at most {@link #ANSWER_SECTIONS}, each cut at {@link #ANSWER_SECTION_CHARS};
     * null when there are none.
     */
    @Nullable
    String answerExcerpts(@NonNull String question, int budgetTokens) {
        java.util.LinkedHashSet<Integer> picked = new java.util.LinkedHashSet<>(read);
        for (GuideSearch.Hit hit : search.search(question, EXCERPT_SECTIONS)) picked.add(hit.section);
        java.util.List<Integer> first = new java.util.ArrayList<>();
        for (int section : picked) {
            if (first.size() == ANSWER_SECTIONS) break;
            if (!index.sections.get(section).text.isEmpty()) first.add(section);
        }
        return excerpts(first, ANSWER_SECTION_CHARS, budgetTokens);
    }

    @Nullable
    private String excerpts(@NonNull java.util.List<Integer> sections, int sectionChars,
                            int budgetTokens) {
        int budgetChars = budgetTokens * 3 - EXCERPTS_LEAD.length();
        StringBuilder out = new StringBuilder();
        int added = 0;
        for (int section : sections) {
            GuideIndex.Section s = index.sections.get(section);
            if (s.text.isEmpty()) continue;
            String text = s.text.length() > sectionChars ? s.text.substring(0, sectionChars) + " …" : s.text;
            String part = "\n\n" + s.label() + "\n" + text;
            if (out.length() + part.length() > budgetChars) continue;
            out.append(part);
            added++;
        }
        return added == 0 ? null : EXCERPTS_LEAD + out;
    }

    /** A section's id as the tools name it: its place in the index. */
    @NonNull
    static String id(int section) {
        return "s" + section;
    }

    private int sectionAt(@NonNull String id) {
        String digits = id.startsWith("s") || id.startsWith("S") ? id.substring(1) : id;
        try {
            int at = Integer.parseInt(digits.trim());
            return at >= 0 && at < index.sections.size() ? at : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** {@code Dock.md}, {@code dock} and {@code Dock} all name one page. */
    @NonNull
    private static String normalPage(@NonNull String page) {
        String name = page.endsWith(".md") ? page.substring(0, page.length() - 3) : page;
        return name.replace(' ', '_').toLowerCase(Locale.ROOT);
    }

    @NonNull
    private static String pageName(@NonNull String file) {
        return file.endsWith(".md") ? file.substring(0, file.length() - 3) : file;
    }

    @NonNull
    static String firstWords(@NonNull String text, int words) {
        String[] all = text.trim().split("\\s+");
        if (all.length <= words) return text.trim().replaceAll("\\s+", " ");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < words; i++) {
            if (i > 0) out.append(' ');
            out.append(all[i]);
        }
        return out.append(" …").toString();
    }

    @NonNull
    private static String firstSentence(@NonNull String text) {
        String flat = text.trim().replaceAll("\\s+", " ");
        int end = -1;
        for (int i = 0; i < flat.length() - 1; i++) {
            char c = flat.charAt(i);
            if ((c == '.' || c == '!' || c == '?') && flat.charAt(i + 1) == ' ') {
                end = i + 1;
                break;
            }
        }
        String sentence = end < 0 ? flat : flat.substring(0, end);
        return sentence.length() > 140 ? sentence.substring(0, 140) : sentence;
    }
}
