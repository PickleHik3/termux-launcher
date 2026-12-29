package com.termux.app.assistant.agent.knowledge;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What an agent knows besides the chat: the skills, the user's and a project's instructions, the
 * templates and the memory, and the commands made of them. The engine asks once for each answer, so
 * every request of it has the same prompt. All of it reads the disk: never on the main thread.
 */
public final class AgentKnowledge {
    /** Most of one instructions file, and of all of them together. */
    static final int MOST_FILE_CHARS = 32 * 1024;
    static final int MOST_CONTEXT_CHARS = 64 * 1024;
    /** The most room the list of skills takes in the prompt. */
    static final int MOST_SKILLS_CHARS = 16_000;
    private static final int MOST_TEMPLATES = 100;
    private static final int MOST_TEMPLATE_CHARS = 64 * 1024;
    private static final int DEEP = 32;
    /** As pi names them, the first that is there in a folder. */
    private static final String[] CONTEXT_NAMES = {"AGENTS.override.md", "AGENTS.md", "AGENTS.MD", "CLAUDE.md", "CLAUDE.MD"};

    /** An instructions file as it goes into the prompt. */
    public static final class ContextFile {
        @NonNull public final String path;
        @NonNull public final String content;

        ContextFile(@NonNull String path, @NonNull String content) {
            this.path = path;
            this.content = content;
        }
    }

    /** What was found for one working folder. */
    public static final class Loaded {
        @NonNull public final List<Skill> skills = new ArrayList<>();
        @NonNull public final List<ContextFile> context = new ArrayList<>();
        /** What was skipped or cut, and why, one line each. */
        @NonNull public final List<String> diagnostics = new ArrayList<>();
        /** The folders and files of a project that are there and were not loaded, for no one trusted them. */
        @NonNull public final List<String> untrusted = new ArrayList<>();
        private final List<AgentCommand> templates = new ArrayList<>();
    }

    @NonNull private final File home;
    @NonNull private final ProjectTrust trust;
    @NonNull private final AgentMemory memory;
    private final TextFiles files = new TextFiles();
    private final SkillLibrary skills = new SkillLibrary(files);
    /** What extensions added, by name. */
    private final Map<String, AgentCommand> added = new ConcurrentHashMap<>();

    public AgentKnowledge(@NonNull File home, @NonNull ProjectTrust trust, @NonNull AgentMemory memory) {
        this.home = home;
        this.trust = trust;
        this.memory = memory;
    }

    @NonNull
    public AgentMemory memory() {
        return memory;
    }

    @NonNull
    public ProjectTrust trust() {
        return trust;
    }

    // --- Commands

    /** Adds a command, or replaces the added one of its name. The user's own template of that name comes before it. */
    public void add(@NonNull AgentCommand command) {
        added.put(command.name, command);
    }

    public void remove(@NonNull String name) {
        added.remove(name);
    }

    /**
     * Every command there is for {@code folder}: the added ones, the templates, then the skills. The user's own
     * template of a name comes before an added one.
     */
    @NonNull
    public List<AgentCommand> commands(@Nullable File folder) {
        return commands(load(folder));
    }

    private List<AgentCommand> commands(Loaded loaded) {
        Map<String, AgentCommand> out = new LinkedHashMap<>();
        Set<String> own = new HashSet<>();
        for (AgentCommand template : loaded.templates) if ("user".equals(template.source)) own.add(template.name);
        List<String> names = new ArrayList<>(added.keySet());
        Collections.sort(names);
        for (String name : names) {
            AgentCommand command = added.get(name);
            if (command != null && !own.contains(name)) out.put(name, command);
        }
        for (AgentCommand template : loaded.templates) out.putIfAbsent(template.name, template);
        for (Skill skill : loaded.skills) {
            String name = "skill:" + skill.name;
            out.putIfAbsent(name, new AgentCommand(name, skill.description, "skill", null, args -> skill(skill, args)));
        }
        return new ArrayList<>(out.values());
    }

    /**
     * What the model is to be given for {@code text}; null when it is no command there is, such as an
     * ordinary question or a path like {@code /sdcard/x}.
     */
    @Nullable
    public String expand(@NonNull String text, @Nullable File folder) {
        if (!text.startsWith("/") || text.length() < 2) return null;
        int end = 1;
        while (end < text.length() && !Character.isWhitespace(text.charAt(end))) end++;
        AgentCommand command = find(text.substring(1, end), folder);
        return command == null ? null : command.expansion.expand(text.substring(end).trim());
    }

    /** The command {@code /name} means for {@code folder}; null for none. */
    @Nullable
    public AgentCommand find(@NonNull String name, @Nullable File folder) {
        for (AgentCommand command : commands(folder)) if (command.name.equals(name)) return command;
        return null;
    }

    /** {@code /skill:name}: the skill's instructions as pi puts them before what was asked of it. */
    @Nullable
    private String skill(Skill skill, String args) {
        TextFiles.Text text = files.read(new File(skill.path), (int) SkillLibrary.MOST_FILE_BYTES);
        if (text == null) return null;
        String body;
        try {
            body = Frontmatter.parse(text.text).body.trim();
        } catch (IllegalArgumentException e) {
            return null;
        }
        String block = "<skill name=\"" + escape(skill.name) + "\" location=\"" + escape(skill.path) + "\">\nReferences are relative to "
            + new File(skill.path).getParent() + ".\n\n" + body + "\n</skill>";
        return args.isEmpty() ? block : block + "\n\n" + args;
    }

    // --- Loading

    /** All there is for {@code folder}, the chat's working one; null for the user's own alone. */
    @NonNull
    public Loaded load(@Nullable File folder) {
        Loaded out = new Loaded();
        Set<String> seen = new HashSet<>();
        File assistant = new File(home, ".assistant");
        List<File> roots = Arrays.asList(new File(assistant, "skills"), new File(home, ".agents/skills"));
        Map<String, Skill> named = new LinkedHashMap<>();
        Set<String> skillFiles = new HashSet<>();
        for (File root : roots) {
            seen.add(TextFiles.canonical(root));
            skills.load(root, false, named, skillFiles, out.diagnostics);
        }
        File own = contextFile(assistant);
        int[] room = {MOST_CONTEXT_CHARS};
        if (own != null) context(own, out, room, seen);
        templates(new File(assistant, "prompts"), "user", out);
        if (folder != null) {
            List<File> up = new ArrayList<>();
            for (File at = new File(TextFiles.canonical(folder)); at != null && up.size() < DEEP; at = at.getParentFile()) up.add(at);
            // Skills, nearest first, up to where the repository begins.
            for (File at : up) {
                File root = new File(at, ".agents/skills");
                if (root.isDirectory() && seen.add(TextFiles.canonical(root))) {
                    if (trusted(at, root, out)) skills.load(root, true, named, skillFiles, out.diagnostics);
                }
                if (new File(at, ".git").exists()) break;
            }
            // Instructions from the top down, so that the nearest is read last.
            for (int i = up.size() - 1; i >= 0; i--) {
                File file = contextFile(up.get(i));
                if (file != null && !seen.contains(TextFiles.canonical(file)) && trusted(up.get(i), file, out)) context(file, out, room, seen);
            }
            File prompts = new File(up.get(0), ".pi/prompts");
            if (prompts.isDirectory() && trusted(up.get(0), prompts, out)) templates(prompts, "project", out);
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

    private boolean trusted(File folder, File found, Loaded out) {
        if (trust.of(folder) == ProjectTrust.Trust.TRUSTED) return true;
        out.untrusted.add(found.getPath());
        out.diagnostics.add(found.getPath() + ": found, not loaded: the folder is not trusted");
        return false;
    }

    @Nullable
    private static File contextFile(File dir) {
        for (String name : CONTEXT_NAMES) {
            File file = new File(dir, name);
            if (file.isFile()) return file;
        }
        return null;
    }

    private void context(File file, Loaded out, int[] room, Set<String> seen) {
        if (!seen.add(TextFiles.canonical(file))) return;
        TextFiles.Text text = files.read(file, MOST_FILE_CHARS);
        if (text == null) return;
        String content = text.text.startsWith("\uFEFF") ? text.text.substring(1) : text.text;
        boolean cut = text.cut || content.length() > room[0];
        if (content.length() > room[0]) content = content.substring(0, Math.max(0, room[0]));
        room[0] -= content.length();
        if (cut) {
            content += "\n[cut here: the file is longer; read it for the rest]";
            out.diagnostics.add(file.getPath() + ": cut to what fits");
        }
        out.context.add(new ContextFile(file.getPath(), content));
    }

    private void templates(File dir, String source, Loaded out) {
        String[] names = dir.list();
        if (names == null) return;
        Arrays.sort(names);
        for (String each : names) {
            File file = new File(dir, each);
            if (!each.endsWith(".md") || !file.isFile()) continue;
            String name = each.substring(0, each.length() - 3);
            AgentCommand first = null;
            for (AgentCommand other : out.templates) if (other.name.equals(name)) first = other;
            if (first != null) {
                out.diagnostics.add(file.getPath() + ": not loaded, the user's own template is already named " + name);
                continue;
            }
            if (out.templates.size() >= MOST_TEMPLATES) {
                out.diagnostics.add(file.getPath() + ": not loaded, there are " + MOST_TEMPLATES + " templates already");
                continue;
            }
            TextFiles.Text text = files.read(file, MOST_TEMPLATE_CHARS);
            if (text == null || text.cut) {
                out.diagnostics.add(file.getPath() + (text == null ? ": cannot be read" : ": not loaded, it is too large"));
                continue;
            }
            Frontmatter front;
            try {
                front = Frontmatter.parse(text.text);
            } catch (IllegalArgumentException e) {
                out.diagnostics.add(file.getPath() + ": not loaded. " + e.getMessage());
                continue;
            }
            String description = front.values.getOrDefault("description", "").trim();
            for (String line : front.body.split("\n")) {
                if (!description.isEmpty() || line.trim().isEmpty()) continue;
                description = line.length() > 60 ? line.substring(0, 60) + "..." : line;
            }
            String body = front.body;
            out.templates.add(new AgentCommand(name, description, source, front.values.get("argument-hint"),
                args -> PromptArguments.fill(body, PromptArguments.split(args))));
        }
    }

    // --- The prompt

    /** What the prompt says of a project's and the user's instructions and of the skills; null for nothing. */
    @Nullable
    public String prompt(@Nullable File folder) {
        Loaded loaded = load(folder);
        StringBuilder out = new StringBuilder();
        if (!loaded.context.isEmpty()) {
            out.append("<project_context>\nProject-specific instructions and guidelines:");
            for (ContextFile file : loaded.context) {
                out.append("\n\n<project_instructions path=\"").append(file.path).append("\">\n").append(file.content)
                    .append("\n</project_instructions>");
            }
            out.append("\n</project_context>");
        }
        String list = skillList(loaded.skills);
        if (list != null) {
            if (out.length() > 0) out.append("\n\n");
            out.append(list);
        }
        return out.length() == 0 ? null : out.toString();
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
