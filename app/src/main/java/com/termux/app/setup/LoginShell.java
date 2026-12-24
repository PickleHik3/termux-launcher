package com.termux.app.setup;

import android.system.ErrnoException;
import android.system.Os;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.IOException;

/** The shell new terminals open in: the {@code ~/.termux/shell} link {@code chsh} keeps. */
final class LoginShell {

    /** What {@code login} runs without the link. */
    static final String STOCK = "bash";

    private LoginShell() {}

    /** Its name ("bash", "fish", "zsh"), {@link #STOCK} where none was ever chosen. */
    @NonNull
    static String name(@NonNull File home) {
        File link = new File(home, ".termux/shell");
        if (!link.exists()) return STOCK;
        try {
            return link.getCanonicalFile().getName();
        } catch (IOException e) {
            return STOCK;
        }
    }

    /** Whether new terminals open in Fish with the store's prompt. */
    static boolean isTrmx(@NonNull File home) {
        return "fish".equals(name(home)) && hasTrmxPrompt(home);
    }

    private static boolean hasTrmxPrompt(@NonNull File home) {
        return new File(home, ".config/fish/conf.d/launcher-prompt.fish").exists();
    }

    /** Points the link at {@code shell}; false, with the old one still in place, when it cannot. */
    static boolean use(@NonNull File home, @NonNull File shell) {
        if (!shell.exists()) return false;
        File link = new File(home, ".termux/shell");
        File next = new File(home, ".termux/.shell.next");
        try {
            //noinspection ResultOfMethodCallIgnored
            next.delete();
            Os.symlink(shell.getAbsolutePath(), next.getAbsolutePath());
            Os.rename(next.getAbsolutePath(), link.getAbsolutePath());
            return true;
        } catch (ErrnoException e) {
            return false;
        }
    }
}
