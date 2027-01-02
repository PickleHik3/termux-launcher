package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.state.LauncherFiles;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingsFile;

import java.io.File;

/**
 * What the user has set for the Assistant itself: when it asks, and whether it runs at all, and that Home is locked. Changing
 * that asks in every mode, so a model cannot loosen its own leash by a command or a file.
 */
public final class OwnTerms {
    /** How the names of the Assistant's own settings begin. */
    private static final String SETTINGS = "assistant.";
    /** The user's lock on Home's pages, which holds for an agent too: each time it is taken off, they are asked. */
    private static final String LOCK = SettingDeclarations.HOME_LOCK_LAYOUT.id;
    /** The folder Android keeps the app's settings in. */
    private static final String STORE = "shared_prefs";
    /** The settings file, in which any of them can stand. */
    private static final String CONF = "terl.conf";

    private OwnTerms() {
    }

    /** Whether {@code command} names them, however it is quoted. */
    static boolean named(@NonNull String command) {
        String text = command.replaceAll("[\"'\\\\]", "");
        return text.contains(SettingDeclarations.ASSISTANT_ASK_BEFORE.id) || text.contains(STORE)
            // What config export prints begins with the file's name.
            || names(text) && text.replace(SettingsFile.TITLE, "").contains(CONF);
    }

    /** Whether {@code launcherctl config set} with these words may change them: it names one, or hides what it sets. */
    static boolean set(@NonNull String[] words) {
        for (int i = 0; i < words.length; i++) {
            String word = words[i].replaceAll("[\"']", "");
            if (!word.equals("set")) continue;
            String id = i + 1 < words.length ? words[i + 1].replaceAll("[\"'\\\\]", "") : "";
            String to = i + 2 < words.length ? words[i + 2].replaceAll("[\"'\\\\]", "") : "";
            return id.isEmpty() || id.contains("$") || id.startsWith(SETTINGS) || unlocks(id, to);
        }
        return false;
    }

    /** Whether {@code launcherctl config apply} of {@code text} may change them; null is a file that cannot be read before it runs. */
    static boolean applies(@Nullable String text, @NonNull Ground.Look look) {
        if (text == null) return true;
        // All of the settings as config export wrote them hold these too, as they are.
        for (String line : lines(text)) if (!look.settled(line) && !line.replace(" ", "").equals(LOCK + "=true")) return true;
        return false;
    }

    /** Whether the user has locked Home: then also a saved state, with the Home it has, is put back only on a yes of its own. */
    static boolean homeIsLocked(@NonNull Ground.Look look) {
        return look.settled(LOCK + " = true");
    }

    /** Whether setting {@code id} to {@code value} takes the lock off Home. */
    public static boolean unlocks(@NonNull String id, @NonNull String value) {
        return id.equals(LOCK) && !value.equals("true");
    }

    /** Whether saving {@code text} to {@code file} sets one of them. */
    static boolean sets(@NonNull File file, @NonNull String text, @NonNull ToolContext context) {
        return holds(file) || LauncherFiles.isConf(context.home, file) && names(text);
    }

    /** Whether {@code now} in place of {@code was} changes a line of {@code file} that sets one of them. */
    static boolean changes(@NonNull File file, @NonNull String was, @NonNull String now, @NonNull ToolContext context) {
        return holds(file) || LauncherFiles.isConf(context.home, file) && !lines(was).equals(lines(now));
    }

    @NonNull
    private static java.util.List<String> lines(@NonNull String text) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        for (String line : text.split("\n")) if (names(line)) lines.add(line.trim());
        return lines;
    }

    private static boolean names(@NonNull String text) {
        return text.contains(SETTINGS) || text.contains(LOCK);
    }

    static boolean holds(@NonNull File file) {
        return file.getPath().contains(File.separator + STORE + File.separator);
    }
}
