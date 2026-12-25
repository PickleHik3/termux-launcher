package com.termux.app.store;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.BuildConfig;
import com.termux.shared.termux.TermuxConstants;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Which build of an item the store has for this launcher, read as the {@code tlstore} script reads
 * its list (its {@code pick_catalog} and {@code rows()}), so the launcher never offers what the
 * store would refuse. An item may have several rows; the first one that fits this processor and
 * that this launcher is new enough for ({@code min-launcher=} among its options) counts.
 */
public final class StoreCatalogue {

    private static final int NAME = 0, KIND = 1, VERSION = 2, PACKAGES = 3, OPTIONS = 8;
    private static final String MIN_LAUNCHER = "min-launcher=";

    private StoreCatalogue() {}

    /** The version of {@code item} for this launcher, or null when the store has none for it. Reads files. */
    @Nullable
    public static String version(@NonNull String item) {
        String list = current(TlstoreInstaller.shippedCatalogFile(), TlstoreInstaller.refreshedCatalogFile());
        // The kernel's name for the processor, as uname -m gives it to the script.
        return list == null ? null : version(list, TermuxConstants.TERMUX_PACKAGE_NAME, BuildConfig.VERSION_NAME, System.getProperty("os.arch", ""), item);
    }

    /**
     * The engine's {@code pick_catalog}: the user's copy wins when it has a serial and either the
     * base has none or the user's is greater; the base is the fallback; null when neither exists.
     */
    @Nullable
    public static File pick(@NonNull File baseCatalog, @NonNull File userCatalog) throws IOException {
        Long userSerial = userCatalog.isFile() ? serialOf(userCatalog) : null;
        Long baseSerial = baseCatalog.isFile() ? serialOf(baseCatalog) : null;
        if (userSerial != null && (baseSerial == null || userSerial > baseSerial)) return userCatalog;
        if (baseCatalog.isFile()) return baseCatalog;
        return null;
    }

    /** The {@code serial=<n>} of the first comment line that carries one; null when there is none. */
    @Nullable
    private static Long serialOf(@NonNull File catalog) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
            Files.newInputStream(catalog.toPath()), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.startsWith("#")) continue;
                Long serial = serialOfComment(line);
                if (serial != null) return serial;
            }
        }
        return null;
    }

    @Nullable
    private static Long serialOfComment(@NonNull String comment) {
        int at = comment.indexOf("serial=");
        if (at < 0) return null;
        int end = at + "serial=".length();
        int start = end;
        while (end < comment.length() && Character.isDigit(comment.charAt(end))) end++;
        if (end == start) return null;
        try {
            return Long.parseLong(comment.substring(start, end));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The text of the newer of the two lists, or null when there is none to read. */
    @VisibleForTesting
    @Nullable
    static String current(@NonNull File shipped, @NonNull File refreshed) {
        try {
            File list = pick(shipped, refreshed);
            return list == null ? null : new String(Files.readAllBytes(list.toPath()), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    @VisibleForTesting
    @Nullable
    static String version(@NonNull String list, @NonNull String packageName, @NonNull String launcher,
                          @NonNull String processor, @NonNull String item) {
        for (String line : list.split("\n")) {
            if (!line.startsWith(item + "\t")) continue;
            String[] row = line.split("\t", -1);
            if (row.length > OPTIONS && row[NAME].equals(item) && !row[VERSION].trim().isEmpty()
                && forPackage(packageName, row[PACKAGES]) && builtFor(processor, row[KIND], row[OPTIONS])
                && newEnough(launcher, row[OPTIONS])) return row[VERSION].trim();
        }
        return null;
    }

    /** A row names the apps its build is for, or {@code *} for any: its files have their paths in them. */
    private static boolean forPackage(@NonNull String packageName, @NonNull String packages) {
        return packages.equals("*") || ("," + packages + ",").contains("," + packageName + ",");
    }

    /** A row's own columns are its aarch64 build; the x86_64 one is named among the options. */
    private static boolean builtFor(@NonNull String processor, @NonNull String kind, @NonNull String options) {
        boolean npm = kind.startsWith("npm-");
        if (!npm && !kind.equals("archive") && !kind.equals("binary") && !kind.equals("skill")) return true;
        if (processor.equals("aarch64")) return true;
        return processor.equals("x86_64") && (";" + options).contains(npm ? ";x86_64:source=" : ";x86_64:digest=");
    }

    private static boolean newEnough(@NonNull String launcher, @NonNull String options) {
        for (String option : options.split(";")) {
            if (!option.startsWith(MIN_LAUNCHER)) continue;
            String least = option.substring(MIN_LAUNCHER.length());
            // A build from source keeps the number the source had, older than what it is: only its
            // first number says which launcher it is.
            if (launcher.contains("+dev") || launcher.contains("+rel")) return number(launcher) >= number(least);
            return compare(launcher, least) >= 0;
        }
        return true;
    }

    /** Orders versions as semver.org does: 2.0.0-pre.13 before 2.0.0, and nothing after a {@code +} counts. */
    @VisibleForTesting
    static int compare(@NonNull String a, @NonNull String b) {
        String[] x = a.replaceFirst("\\+.*", "").split("-", 2);
        String[] y = b.replaceFirst("\\+.*", "").split("-", 2);
        String[] p = x[0].split("\\."), q = y[0].split("\\.");
        for (int i = 0; i < 3; i++) {
            int order = Long.compare(i < p.length ? number(p[i]) : 0, i < q.length ? number(q[i]) : 0);
            if (order != 0) return order;
        }
        if (x.length != y.length) return x.length < y.length ? 1 : -1;
        if (x.length == 1) return 0;
        p = x[1].split("\\.");
        q = y[1].split("\\.");
        for (int i = 0; i < Math.min(p.length, q.length); i++) {
            boolean word = !p[i].matches("[0-9]+"), otherWord = !q[i].matches("[0-9]+");
            if (word != otherWord) return word ? 1 : -1;
            int order = word ? p[i].compareTo(q[i]) : Long.compare(number(p[i]), number(q[i]));
            if (order != 0) return order;
        }
        return Integer.compare(p.length, q.length);
    }

    /** The number {@code text} starts with, 0 when it starts with none. */
    private static long number(@NonNull String text) {
        int end = 0;
        while (end < text.length() && end < 18 && text.charAt(end) >= '0' && text.charAt(end) <= '9') end++;
        return end == 0 ? 0 : Long.parseLong(text.substring(0, end));
    }
}
