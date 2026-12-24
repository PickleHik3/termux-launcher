package com.termux.app.store;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.BuildConfig;

/**
 * Which build of an item the store's list has for this launcher, read as the {@code tlstore} script
 * reads it (its {@code rows()}), so the launcher never offers what the store would refuse. An item
 * may have several rows; the first one this launcher is new enough for counts
 * ({@code min-launcher=} among its options). Pure.
 */
public final class StoreCatalogue {

    /** The columns read here: name, version and options. */
    private static final int NAME = 0, VERSION = 2, OPTIONS = 8;
    private static final String MIN_LAUNCHER = "min-launcher=";

    private StoreCatalogue() {}

    /**
     * The version of {@code item} for this launcher, or null when it has none. The first of
     * {@code catalogues} that names the item answers: the refreshed list, then the shipped one.
     */
    @Nullable
    public static String version(@NonNull String item, @Nullable String... catalogues) {
        return versionFor(BuildConfig.VERSION_NAME, item, catalogues);
    }

    @VisibleForTesting
    @Nullable
    static String versionFor(@NonNull String launcher, @NonNull String item, @Nullable String... catalogues) {
        for (String text : catalogues) {
            if (text == null) continue;
            boolean named = false;
            for (String line : text.split("\n")) {
                if (!line.startsWith(item + "\t")) continue;
                String[] row = line.split("\t", -1);
                if (row.length <= VERSION || !row[NAME].equals(item) || row[VERSION].trim().isEmpty()) continue;
                named = true;
                if (row.length <= OPTIONS || newEnough(launcher, row[OPTIONS])) return row[VERSION].trim();
            }
            if (named) return null;
        }
        return null;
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
