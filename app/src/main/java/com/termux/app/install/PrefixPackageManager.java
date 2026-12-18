package com.termux.app.install;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Whether a Termux prefix installs with apt or pacman: the one rule every script and check in the
 * app uses, and the one Termux's own {@code pkg} uses, so the two never disagree.
 *
 * <p>{@code pkg} reads the prefix's {@code bin/termux-setup-package-manager}: the app's
 * {@code TERMUX_APP_PACKAGE_MANAGER}, else {@code TERMUX_MAIN_PACKAGE_FORMAT}, else the default
 * the bootstrap was built with. Which tools are installed says nothing: a pacman prefix carries
 * dpkg as a dependency (termux-services), and an apt prefix can install the {@code pacman} package.
 * A prefix without the resolver (older termux-tools) is decided the same way, with the package
 * database that holds packages as the default. The shell test is text; {@link #of} reads files.
 */
public final class PrefixPackageManager {

    private PrefixPackageManager() {}

    public enum Kind { APT, PACMAN }

    /** Termux's resolver, from the prefix. */
    public static final String RESOLVER = "bin/termux-setup-package-manager";

    /** pacman's database of installed packages, from the prefix: a folder per package. */
    public static final String PACMAN_LOCAL = "var/lib/pacman/local";

    /**
     * A shell test, true in a pacman prefix: the resolver sourced in a subshell as {@code pkg}
     * sources it, or without one the variables it reads and then pacman's database. Shell built-ins
     * only: it runs before anything is known about the PATH.
     */
    public static final String SHELL_PACMAN_TEST =
        "if [ -f \"$PREFIX/" + RESOLVER + "\" ]; then"
            + " ( . \"$PREFIX/" + RESOLVER + "\" >/dev/null 2>&1;"
            + " [ \"${TERMUX_APP_PACKAGE_MANAGER-}\" = pacman ] );"
            + " else case \"${TERMUX_APP_PACKAGE_MANAGER:-${TERMUX_MAIN_PACKAGE_FORMAT:-}}\" in"
            + " pacman) true ;; apt|debian) false ;;"
            + " *) ( for tl_e in \"$PREFIX/" + PACMAN_LOCAL + "\"/*; do [ -d \"$tl_e\" ] && exit 0; done; exit 1 ) ;;"
            + " esac; fi";

    /** The resolver's built-in default: its plain {@code TERMUX_APP_PACKAGE_MANAGER="..."} line. */
    private static final Pattern RESOLVER_DEFAULT =
        Pattern.compile("^\\s*TERMUX_APP_PACKAGE_MANAGER=\"?(apt|pacman)\"?\\s*$", Pattern.MULTILINE);

    /**
     * The prefix's package manager, read from files as the app's own process sees them: neither
     * variable is set in it, so the resolver's default decides, else pacman's database. File work.
     */
    @NonNull
    public static Kind of(@NonNull File prefixDir) {
        Kind fromResolver = resolverDefault(read(new File(prefixDir, RESOLVER)));
        if (fromResolver != null) return fromResolver;
        File[] installed = new File(prefixDir, PACMAN_LOCAL).listFiles(File::isDirectory);
        return installed != null && installed.length > 0 ? Kind.PACMAN : Kind.APT;
    }

    /** The default a resolver's text names, or null when it names none. */
    @Nullable
    static Kind resolverDefault(@Nullable String resolver) {
        if (resolver == null) return null;
        Matcher m = RESOLVER_DEFAULT.matcher(resolver);
        String last = null;
        while (m.find()) last = m.group(1);
        if (last == null) return null;
        return "pacman".equals(last) ? Kind.PACMAN : Kind.APT;
    }

    @Nullable
    private static String read(@NonNull File file) {
        try {
            return file.isFile() ? new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8) : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
