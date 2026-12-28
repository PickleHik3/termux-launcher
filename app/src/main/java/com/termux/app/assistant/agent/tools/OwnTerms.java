package com.termux.app.assistant.agent.tools;

import androidx.annotation.NonNull;

import com.termux.shared.termux.settings.registry.SettingDeclarations;

import java.io.File;

/**
 * What the user has set for the Assistant itself: when it asks, and whether it runs at all. Changing
 * that asks in every mode, so a model cannot loosen its own leash by a command or a file.
 */
final class OwnTerms {
    /** The folder Android keeps the app's settings in. */
    private static final String STORE = "shared_prefs";

    private OwnTerms() {
    }

    /** Whether {@code command} names them, however it is quoted. */
    static boolean named(@NonNull String command) {
        String text = command.replaceAll("[\"'\\\\]", "");
        return text.contains(SettingDeclarations.ASSISTANT_ASK_BEFORE.id) || text.contains(STORE);
    }

    /** Whether {@code launcherctl config set} with these words may be about them: it names them, or hides what it sets. */
    static boolean set(@NonNull String[] words) {
        for (int i = 0; i < words.length; i++) {
            if (!words[i].replaceAll("[\"']", "").equals("set")) continue;
            String id = i + 1 < words.length ? words[i + 1] : "";
            return id.isEmpty() || id.contains("$") || named(id);
        }
        return false;
    }

    static boolean holds(@NonNull File file) {
        return file.getPath().contains(File.separator + STORE + File.separator);
    }
}
