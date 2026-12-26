package com.termux.app.launcher.drawer;

import android.content.res.Resources;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Runtime parser for the versioned curated package mapping. The schema directive is load-bearing:
 * a file without a supported one is rejected wholesale, while bad rows inside a supported file
 * still degrade independently.
 */
public final class AppDrawerCuratedCategoryMap {
    public static final String SCHEMA_LINE = "# schema=3";

    @Nullable private static AppDrawerCuratedCategoryMap sShipped;

    /** Every package, sorted and run together: over a thousand rows, kept for as long as Home runs. */
    @NonNull private final String packages;
    /** Where each package starts in {@link #packages}, and one past the last. */
    @NonNull private final int[] starts;
    @NonNull private final AppDrawerCategory[] categories;

    private AppDrawerCuratedCategoryMap(@NonNull TreeMap<String, AppDrawerCategory> rows) {
        StringBuilder joined = new StringBuilder();
        starts = new int[rows.size() + 1];
        categories = new AppDrawerCategory[rows.size()];
        int row = 0;
        for (Map.Entry<String, AppDrawerCategory> entry : rows.entrySet()) {
            starts[row] = joined.length();
            categories[row++] = entry.getValue();
            joined.append(entry.getKey());
        }
        starts[row] = joined.length();
        packages = joined.toString();
    }

    @NonNull public static AppDrawerCuratedCategoryMap empty() {
        return new AppDrawerCuratedCategoryMap(new TreeMap<>());
    }

    /**
     * The map the app ships, read once per process: it cannot change while the process lives.
     * {@link AppDrawerSystemRoleResolver#prepare} reads it first, away from the main thread.
     */
    @NonNull
    public static synchronized AppDrawerCuratedCategoryMap shipped(@NonNull Resources resources) {
        if (sShipped != null) return sShipped;
        try (InputStream input = resources.openRawResource(R.raw.app_drawer_category_overrides)) {
            sShipped = parse(input);
        } catch (IOException | Resources.NotFoundException ignored) {
            sShipped = empty();
        }
        return sShipped;
    }

    @NonNull
    public static AppDrawerCuratedCategoryMap parse(@NonNull InputStream input) throws IOException {
        return parse(new InputStreamReader(input, StandardCharsets.UTF_8));
    }

    @NonNull
    public static AppDrawerCuratedCategoryMap parse(@NonNull Reader reader) throws IOException {
        TreeMap<String, AppDrawerCategory> parsed = new TreeMap<>();
        BufferedReader lines = reader instanceof BufferedReader
            ? (BufferedReader) reader : new BufferedReader(reader);
        boolean schemaAccepted = false;
        String line;
        while ((line = lines.readLine()) != null) {
            String value = line.trim();
            if (value.isEmpty()) continue;
            if (value.startsWith("#")) {
                String directive = value.substring(1).trim();
                if (!directive.startsWith("schema=")) continue;
                if (!SCHEMA_LINE.equals("# " + directive))
                    return rejected("unsupported schema directive: " + value);
                schemaAccepted = true;
                continue;
            }
            // Data before the directive means the file predates or ignores versioning; treating
            // its rows as schema-3 rows would silently misread every column.
            if (!schemaAccepted) return rejected("data row before schema directive");
            if (value.indexOf('"') >= 0 || value.indexOf('*') >= 0) continue;
            int comma = value.indexOf(',');
            if (comma < 0 || value.indexOf(',', comma + 1) >= 0) continue;
            String packageName = value.substring(0, comma).trim();
            String slug = value.substring(comma + 1).trim();
            if (!isValidPackage(packageName) || !packageName.equals(packageName.toLowerCase(Locale.US)))
                continue;
            AppDrawerCategory category = AppDrawerCategory.builtInFromSlug(slug);
            if (category == null || category.synthetic) continue;
            parsed.put(packageName, category);
        }
        if (!schemaAccepted) return rejected("missing schema directive");
        return new AppDrawerCuratedCategoryMap(parsed);
    }

    @NonNull
    private static AppDrawerCuratedCategoryMap rejected(@NonNull String reason) {
        try {
            Log.w("AppDrawerCategories", "Curated category map rejected: " + reason);
        } catch (RuntimeException ignored) {
            // android.util.Log is unavailable under plain-JVM unit tests.
        }
        return empty();
    }

    /** The category this package is known to belong to, or null. */
    @Nullable
    public AppDrawerCategory categoryForPackage(@Nullable String packageName) {
        if (packageName == null) return null;
        String wanted = packageName.toLowerCase(Locale.US);
        int low = 0;
        int high = categories.length - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            int order = compareRow(middle, wanted);
            if (order == 0) return categories[middle];
            if (order < 0) low = middle + 1;
            else high = middle - 1;
        }
        return null;
    }

    public int size() {
        return categories.length;
    }

    /** {@code String.compareTo} of a row's package and {@code wanted}, without cutting the row out. */
    private int compareRow(int row, @NonNull String wanted) {
        int length = starts[row + 1] - starts[row];
        int shared = Math.min(length, wanted.length());
        for (int i = 0; i < shared; i++) {
            int order = packages.charAt(starts[row] + i) - wanted.charAt(i);
            if (order != 0) return order;
        }
        return length - wanted.length();
    }

    public static boolean isValidPackage(@Nullable String value) {
        if (value == null) return false;
        boolean dotted = false;
        boolean partStarts = true;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (partStarts) {
                if (!Character.isLetter(c)) return false;
                partStarts = false;
            } else if (c == '.') {
                dotted = true;
                partStarts = true;
            } else if (!(Character.isLetterOrDigit(c) || c == '_')) {
                return false;
            }
        }
        return dotted && !partStarts;
    }
}
