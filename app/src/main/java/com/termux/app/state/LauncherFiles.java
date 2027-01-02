package com.termux.app.state;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The user's own files that say how the launcher looks and acts, by their path under the home folder. */
public final class LauncherFiles {
    static final String CONF = ".config/terl/terl.conf";
    /** What says how it looks, and can do nothing else. */
    private static final List<String> LOOK = Arrays.asList(".termux/colors.properties", ".termux/font.ttf", ".termux/font-italic.ttf",
        ".termux/fonts.conf", ".termux/launcher-theme.properties", ".termux/app-categories.conf", ".termux/keyboard/layout.xml");
    private static final String FONTS = ".termux/fonts.d";
    /** With those that can run a command, or set what the Assistant may do. */
    private static final List<String> MORE = Arrays.asList(".termux/termux-launcher-bindings.conf", CONF);
    static final List<String> FOLDERS = Collections.unmodifiableList(Arrays.asList(FONTS, ".termux/theme-templates"));
    /** The launcher writes this one itself. */
    static final String OWN_FONTS = ".termux/fonts.d/10-launcher.conf";

    private LauncherFiles() {
    }

    /** Those that stand alone; the rest are in {@link #FOLDERS}. */
    @NonNull
    static List<String> single() {
        List<String> all = new java.util.ArrayList<>(LOOK);
        all.addAll(MORE);
        return all;
    }

    static boolean isOne(@NonNull String path) {
        boolean known = LOOK.contains(path) || MORE.contains(path);
        for (String folder : FOLDERS) known |= isIn(folder, path);
        return known;
    }

    /** Whether {@code file} under {@code home} is one of them: a new one changes the launcher as well. */
    public static boolean isOne(@NonNull File home, @NonNull File file) {
        String under = home.getPath() + "/", path = file.getPath();
        return path.startsWith(under) && isOne(path.substring(under.length()));
    }

    /** Whether {@code file} is the settings file, which any setting can stand in. */
    public static boolean isConf(@NonNull File home, @NonNull File file) {
        File conf = new File(home, CONF);
        if (file.equals(conf)) return true;
        try {
            // It may be a link into the user's dotfiles, and named by where that leads.
            return file.getCanonicalFile().equals(conf.getCanonicalFile());
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean isIn(@NonNull String folder, @NonNull String path) {
        return path.startsWith(folder + "/") && !path.contains("/../") && !path.endsWith("/..");
    }

    /** Whether {@code file} under {@code home} says how the launcher looks and nothing else. */
    public static boolean isLook(@NonNull File home, @NonNull File file) {
        String under = home.getPath() + "/", path = file.getPath();
        if (!path.startsWith(under)) return false;
        String name = path.substring(under.length());
        if (!LOOK.contains(name) && !isIn(FONTS, name) || name.equals(OWN_FONTS)) return false;
        try {
            // A link may lead to any file of the user's.
            return file.getCanonicalPath().equals(new File(home.getCanonicalFile(), name).getPath());
        } catch (IOException e) {
            return false;
        }
    }
}
