package com.termux.app.launcher.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.TaiFeaturePlan;
import com.termux.app.launcher.data.LauncherCategorySortPrompt.AppEntry;
import com.termux.app.launcher.drawer.AppDrawerCategory;
import com.termux.app.launcher.drawer.AppDrawerCategoryList;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * "Fill with matching apps": one question about one category, which of these apps belong in it.
 * Cheaper than sorting every app again (the answer is a list of names, not a category per app),
 * and it asks what the person asked. Pure: no Android, no I/O. Not benchmarked: what it finds is
 * shown as moves to tick before anything moves.
 */
public final class LauncherCategoryFillPrompt {

    /** The most apps one on-device request carries, the window allowing. */
    static final int LOCAL_BATCH_SIZE = 24;
    /** The most apps one request to the remote model carries. */
    static final int REMOTE_BATCH_SIZE = 100;
    static final int WINDOW_MARGIN_TOKENS = 64;
    static final int REPLY_HEADROOM_TOKENS = 16;

    private LauncherCategoryFillPrompt() {}

    @NonNull
    public static String prompt(@NonNull AppDrawerCategoryList list, @NonNull AppDrawerCategory category,
                                @NonNull List<AppEntry> apps) {
        String description = LauncherCategorySortPrompt.description(list, category);
        StringBuilder builder = new StringBuilder();
        builder.append("Which of these Android apps belong in the category below?\n")
            .append("\n")
            .append("Category: ").append(description == null ? category.slug : description).append("\n")
            .append("\n")
            .append("Apps (package name, then the app name in brackets):\n");
        for (AppEntry app : apps) {
            builder.append("- ").append(app.packageName).append(" (")
                .append(LauncherCategorySortPrompt.shortLabel(app.label)).append(")\n");
        }
        builder.append("\n")
            .append("Answer with the package name of each app that belongs, one per line.\n")
            .append("If none belong, answer: none");
        return builder.toString();
    }

    /** The reply cap: every app's package on its own line, plus headroom. */
    public static int maxTokens(@NonNull List<AppEntry> apps) {
        int tokens = REPLY_HEADROOM_TOKENS;
        for (AppEntry app : apps) tokens += LauncherCategorySortPrompt.estimateTokens(app.packageName + "\n");
        return tokens;
    }

    static boolean fitsWindow(@NonNull AppDrawerCategoryList list, @NonNull AppDrawerCategory category,
                              @NonNull List<AppEntry> apps) {
        return LauncherCategorySortPrompt.estimateTokens(prompt(list, category, apps)) + maxTokens(apps)
            <= TaiFeaturePlan.SORTING_WINDOW - WINDOW_MARGIN_TOKENS;
    }

    /**
     * Consecutive batches, order kept: up to {@link #REMOTE_BATCH_SIZE} apps for the remote model, and
     * for the on-device one up to {@link #LOCAL_BATCH_SIZE}, each as large as fits its window.
     */
    @NonNull
    public static List<List<AppEntry>> batches(@NonNull AppDrawerCategoryList list,
                                               @NonNull AppDrawerCategory category,
                                               @NonNull List<AppEntry> apps, boolean remote) {
        List<List<AppEntry>> batches = new ArrayList<>();
        List<AppEntry> current = new ArrayList<>();
        for (AppEntry app : apps) {
            if (!current.isEmpty()) {
                List<AppEntry> grown = new ArrayList<>(current);
                grown.add(app);
                boolean full = remote ? current.size() >= REMOTE_BATCH_SIZE
                    : current.size() >= LOCAL_BATCH_SIZE || !fitsWindow(list, category, grown);
                if (full) {
                    batches.add(current);
                    current = new ArrayList<>();
                }
            }
            current.add(app);
        }
        if (!current.isEmpty()) batches.add(current);
        return batches;
    }

    /**
     * The asked apps the reply names, by package (or by the label the prompt showed, when a line
     * is only that). Anything not asked about is never returned, and "none" is no app.
     */
    @NonNull
    public static Set<String> parse(@Nullable String reply, @NonNull List<AppEntry> asked) {
        Set<String> members = new LinkedHashSet<>();
        if (reply == null) return members;
        Map<String, String> packageByLabel = new HashMap<>();
        for (AppEntry app : asked)
            packageByLabel.put(LauncherCategorySortPrompt.shortLabel(app.label).toLowerCase(Locale.US),
                app.packageName);
        for (String rawLine : reply.split("\n")) {
            String line = rawLine.replace("`", "").replace("*", "").trim()
                .replaceFirst("^(?:[-+•>]+|\\d+[.)])\\s*", "");
            if (line.isEmpty()) continue;
            String lower = line.toLowerCase(Locale.US);
            String best = null;
            for (AppEntry app : asked) {
                if (!LauncherCategorySortPrompt.containsPackage(lower, app.packageName.toLowerCase(Locale.US)))
                    continue;
                // The longest package that matches wins: "com.foo" never claims a "com.foo.bar" line.
                if (best == null || app.packageName.length() > best.length()) best = app.packageName;
            }
            if (best == null) {
                String label = lower.replaceAll("\\([^)]*\\)", " ").trim();
                best = packageByLabel.get(label);
            }
            if (best != null) members.add(best);
        }
        return members;
    }
}
