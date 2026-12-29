package com.termux.app.assistant.agent.knowledge;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What an agent knows besides the chat: the user's skills. The engine asks once for each answer, so every
 * request of it has the same prompt. All of it reads the disk: never on the main thread.
 */
public final class AgentKnowledge {
    /** The most room the list of skills takes in the prompt. */
    static final int MOST_SKILLS_CHARS = 16_000;
    /** What was found for one working folder. */
    public static final class Loaded {
        @NonNull public final List<Skill> skills = new ArrayList<>();
        /** What was skipped or cut, and why, one line each. */
        @NonNull public final List<String> diagnostics = new ArrayList<>();
    }

    @NonNull private final File home;
    private final TextFiles files = new TextFiles();
    private final SkillLibrary skills = new SkillLibrary(files);
    public AgentKnowledge(@NonNull File home) {
        this.home = home;
    }

    // --- Loading

    /** All there is of the user's own. */
    @NonNull
    public Loaded load() {
        Loaded out = new Loaded();
        File assistant = new File(home, ".assistant");
        List<File> roots = Arrays.asList(new File(assistant, "skills"), new File(home, ".agents/skills"));
        Map<String, Skill> named = new LinkedHashMap<>();
        Set<String> skillFiles = new HashSet<>();
        for (File root : roots) {
            skills.load(root, false, named, skillFiles, out.diagnostics);
        }
        out.skills.addAll(named.values());
        int list = 0;
        for (Skill skill : out.skills) {
            if (!skill.offered) continue;
            int length = entry(skill).length();
            if (list + length > MOST_SKILLS_CHARS) out.diagnostics.add(skill.path + ": left out of the prompt, the list of skills is full");
            else list += length;
        }
        return out;
    }

    // --- The prompt

    /** What the prompt says of the skills; null for nothing. */
    @Nullable
    public String prompt() {
        return skillList(load().skills);
    }

    /** pi's list of skills: name, description and path; the model reads the file when the task calls for it. */
    @Nullable
    static String skillList(@NonNull List<Skill> skills) {
        StringBuilder list = new StringBuilder();
        for (Skill skill : skills) {
            if (!skill.offered) continue;
            String one = entry(skill);
            if (list.length() + one.length() <= MOST_SKILLS_CHARS) list.append(one);
        }
        if (list.length() == 0) return null;
        return "<skills>\nThe following skills provide specialized instructions for specific tasks.\n"
            + "Use the read tool to load a skill's file when the task matches its description.\n"
            + "Resolve relative paths against the skill's directory (parent of SKILL.md). Use absolute paths in tool calls.\n\n"
            + "<available_skills>\n" + list + "</available_skills>\n</skills>";
    }

    private static String entry(Skill skill) {
        return "  <skill>\n    <name>" + escape(skill.name) + "</name>\n    <description>" + escape(skill.description)
            + "</description>\n    <location>" + escape(skill.path) + "</location>\n  </skill>\n";
    }

    @NonNull
    static String escape(@NonNull String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;");
    }
}
