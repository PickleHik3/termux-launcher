package com.termux.app.assistant;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.R;
import com.termux.app.assistant.agent.knowledge.AgentKnowledge;
import com.termux.app.assistant.agent.knowledge.ProjectTrust;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * Asks in the field whether what the chat's project folder says is to be followed: its instructions, skills and
 * prompts are orders of whoever wrote them, so none is read until the user says so ({@link ProjectTrust}).
 */
final class AssistantProjectAsk {

    /** What was found and nobody has said yes or no to, and the folder a word on it is for. */
    static final class Found {
        @NonNull final File folder;
        /** The files by name; {@link #SKILLS} and {@link #PROMPTS} for a folder of those. */
        @NonNull final List<String> names;
        /** Whether the folder is the chat's one project, and not a place that may hold others. */
        final boolean project;

        Found(@NonNull File folder, @NonNull List<String> names, boolean project) {
            this.folder = folder;
            this.names = names;
            this.project = project;
        }
    }

    static final String SKILLS = ".agents/skills", PROMPTS = ".pi/prompts";

    private final Context context;
    private final Supplier<AgentKnowledge> knowledge;
    private final File home;
    /** Runs its first off the main thread, then its second on it. */
    private final BiConsumer<Runnable, Runnable> away;
    private final Runnable changed;
    @Nullable private String folder;
    @Nullable private AssistantNoticeView.Content content;

    AssistantProjectAsk(@NonNull Context context, @NonNull Supplier<AgentKnowledge> knowledge, @NonNull File home,
                        @NonNull BiConsumer<Runnable, Runnable> away, @NonNull Runnable changed) {
        this.context = context;
        this.knowledge = knowledge;
        this.home = home;
        this.away = away;
        this.changed = changed;
    }

    /** What to say over the field; null for nothing. */
    @Nullable
    AssistantNoticeView.Content content() {
        return content;
    }

    /** The open chat works in {@code folder}; null for its own. */
    void folder(@Nullable String folder) {
        if (Objects.equals(folder, this.folder)) return;
        this.folder = folder;
        content = null;
        if (folder == null) changed.run();
        else look();
    }

    /** Looks at the folder again: a page may have changed what was said of it, or asked for the question again. */
    void look() {
        String looked = folder;
        AgentKnowledge known = knowledge.get();
        if (looked == null || known == null) return;
        Found[] found = new Found[1];
        away.accept(() -> found[0] = find(known, new File(looked), home), () -> {
            if (!looked.equals(folder)) return;
            content = found[0] == null ? null : ask(known, found[0]);
            changed.run();
        });
    }

    @NonNull
    private AssistantNoticeView.Content ask(@NonNull AgentKnowledge known, @NonNull Found found) {
        StringBuilder names = new StringBuilder();
        for (String name : found.names) {
            names.append(names.length() == 0 ? "" : ", ").append(name.equals(SKILLS) ? context.getString(R.string.assistant_project_skills)
                : name.equals(PROMPTS) ? context.getString(R.string.assistant_project_prompts) : name);
        }
        String body = context.getString(R.string.assistant_project_ask_body, names);
        // A yes holds for every folder inside: said where the folder is no project itself, but may hold some.
        if (!found.project) body += " " + context.getString(R.string.assistant_project_ask_inside);
        return new AssistantNoticeView.Content(context.getString(R.string.assistant_project_ask, AssistantFolderCard.shown(found.folder.getPath(), home)),
            body, -1, false,
            context.getString(R.string.assistant_project_ignore), () -> said(known, found, ProjectTrust.Trust.UNTRUSTED),
            context.getString(R.string.assistant_project_use), () -> said(known, found, ProjectTrust.Trust.TRUSTED), false);
    }

    private void said(@NonNull AgentKnowledge known, @NonNull Found found, @NonNull ProjectTrust.Trust trust) {
        content = null;
        changed.run();
        // A folder above it may have something to say of its own.
        away.accept(() -> known.trust().set(found.folder, trust), this::look);
    }

    /**
     * What the {@code chosen} folder has that waits for the user's word: of its project first, then of a folder above
     * that. Never of home or above it: a yes holds for every folder inside, so all of home's projects would be
     * trusted with it, and the user's own instructions have a place of their own.
     */
    @VisibleForTesting
    @Nullable
    static Found find(@NonNull AgentKnowledge known, @NonNull File chosen, @NonNull File itsHome) {
        // What is found comes by its real path, and a folder of the shared storage is often reached through a link.
        File folder = real(chosen), home = real(itsHome), project = folder;
        for (File at = folder; at != null && !holds(at, home); at = at.getParentFile()) {
            if (!new File(at, ".git").exists()) continue;
            project = at;
            break;
        }
        File about = null;
        Set<String> names = new LinkedHashSet<>();
        for (String path : known.load(folder).untrusted) {
            File file = new File(path), holder = holder(file);
            if (holder == null || holds(holder, home)) continue;
            File asks = holds(project, holder) ? project : holder;
            if (known.trust().of(holder, asks) != ProjectTrust.Trust.ASKS) continue;
            // The project's own before what lies above it.
            if (about != null && !about.equals(asks)) {
                if (!asks.equals(project)) continue;
                names.clear();
            }
            about = asks;
            names.add(file.isDirectory() ? path.endsWith(PROMPTS) ? PROMPTS : SKILLS : file.getName());
        }
        return about == null ? null : new Found(about, new ArrayList<>(names), about.equals(project) && new File(about, ".git").exists());
    }

    @NonNull
    private static File real(@NonNull File folder) {
        try {
            return folder.getCanonicalFile();
        } catch (IOException e) {
            return folder;
        }
    }

    /** The folder {@code found} speaks for: where the file is, or where the hidden folder of the skills or prompts is. */
    @Nullable
    private static File holder(@NonNull File found) {
        File at = found.getParentFile();
        return at != null && found.isDirectory() ? at.getParentFile() : at;
    }

    /** Whether {@code inside} is {@code folder} or lies in it. */
    private static boolean holds(@NonNull File folder, @NonNull File inside) {
        for (File at = inside; at != null; at = at.getParentFile()) if (at.equals(folder)) return true;
        return false;
    }
}
