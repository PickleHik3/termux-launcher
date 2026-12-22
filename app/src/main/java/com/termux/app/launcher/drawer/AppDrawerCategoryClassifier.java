package com.termux.app.launcher.drawer;

import android.content.pm.ApplicationInfo;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.data.LauncherUsageStatsStore;
import com.termux.app.launcher.drawer.AppDrawerCategoryAssignment.Source;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.x11.X11Apps;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Deterministic classification pipeline plus the two local synthetic overlays. Per entry the
 * precedence is: user override, Linux app identity, curated row, a declared platform category that
 * says something, what the app declares it can do, a telling name, Social as declared, a name that
 * only hints, Productivity as declared, then OTHER. Everything is offline and package-level.
 *
 * <p>Only the categories the phone's {@link AppDrawerCategoryList} holds are ever answered: a stage
 * that names a category the list does not have (a deleted built-in, a default not yet adopted)
 * has no opinion, and the next stage decides.
 */
public final class AppDrawerCategoryClassifier {
    public static final long RECENT_WINDOW_MS = 30L * 24L * 60L * 60L * 1000L;
    public static final long FUTURE_SKEW_MS = 24L * 60L * 60L * 1000L;
    public static final int SUGGESTIONS_CAP = 8;
    public static final int RECENTLY_ADDED_CAP = 12;

    /** User-chosen category lookup; null means no override source (tests, headless builds). */
    public interface OverrideLookup {
        /** The category the user chose for this package, as {@code list} names it, or null. */
        @Nullable AppDrawerCategory categoryForPackage(@NonNull String packageName,
                                                       @NonNull AppDrawerCategoryList list);

        /** Runs before a pass reads the list: a source that can add categories adds them here. */
        default void beforePass() {}
    }

    @NonNull private final AppDrawerCuratedCategoryMap curated;
    @Nullable private final OverrideLookup userOverrides;
    @NonNull private final Supplier<AppDrawerCategoryList> categories;
    @NonNull private String lastReport = "";

    public AppDrawerCategoryClassifier(@NonNull AppDrawerCuratedCategoryMap curated) {
        this(curated, null);
    }

    public AppDrawerCategoryClassifier(@NonNull AppDrawerCuratedCategoryMap curated,
                                       @Nullable OverrideLookup userOverrides) {
        this(curated, userOverrides, AppDrawerCategoryList::defaults);
    }

    /** @param categories the phone's category list, read once per pass */
    public AppDrawerCategoryClassifier(@NonNull AppDrawerCuratedCategoryMap curated,
                                       @Nullable OverrideLookup userOverrides,
                                       @NonNull Supplier<AppDrawerCategoryList> categories) {
        this.curated = curated;
        this.userOverrides = userOverrides;
        this.categories = categories;
    }

    @NonNull
    public List<AppDrawerCategoryBucket> classify(@NonNull List<LauncherAppEntry> catalogue,
                                                   @NonNull LauncherUsageStatsStore usage,
                                                   @NonNull Map<String, AppDrawerCategory> roleMap,
                                                   long nowEpochMs) {
        return classify(catalogue, usage.rankForSuggestions(catalogue, nowEpochMs),
            usage.decayedScores(catalogue, nowEpochMs), roleMap, nowEpochMs,
            Build.VERSION.SDK_INT);
    }

    @NonNull
    public List<AppDrawerCategoryBucket> classify(@NonNull List<LauncherAppEntry> catalogue,
                                                   @NonNull List<LauncherAppEntry> suggestions,
                                                   long nowEpochMs, int sdkInt) {
        return classify(catalogue, suggestions, Collections.emptyMap(), Collections.emptyMap(),
            nowEpochMs, sdkInt);
    }

    @NonNull
    public List<AppDrawerCategoryBucket> classify(@NonNull List<LauncherAppEntry> catalogue,
                                                   @NonNull List<LauncherAppEntry> suggestions,
                                                   @NonNull Map<String, Double> usageScores,
                                                   @NonNull Map<String, AppDrawerCategory> roleMap,
                                                   long nowEpochMs, int sdkInt) {
        if (userOverrides != null) userOverrides.beforePass();
        AppDrawerCategoryList list = categories.get();
        Map<AppDrawerCategory, List<LauncherAppEntry>> buckets = new LinkedHashMap<>();
        Set<String> catalogueIds = new HashSet<>();
        for (LauncherAppEntry entry : catalogue) catalogueIds.add(entry.appRef.stableId());
        List<LauncherAppEntry> ranked = new ArrayList<>();
        Set<String> suggestionIds = new HashSet<>();
        for (LauncherAppEntry entry : suggestions) {
            if (ranked.size() >= SUGGESTIONS_CAP) break;
            if (catalogueIds.contains(entry.appRef.stableId())
                && suggestionIds.add(entry.appRef.stableId())) ranked.add(entry);
        }
        buckets.put(AppDrawerCategory.SUGGESTIONS, ranked);

        StringBuilder report = new StringBuilder();
        Map<String, AppDrawerCategoryAssignment> assignments = new HashMap<>();
        List<LauncherAppEntry> recent = new ArrayList<>();
        for (LauncherAppEntry entry : catalogue) {
            long installed = entry.firstInstallTimeEpochMs;
            long age = nowEpochMs - installed;
            if (installed > 0L && age <= RECENT_WINDOW_MS && age >= -FUTURE_SKEW_MS)
                recent.add(entry);
            AppDrawerCategoryAssignment assignment = assign(entry, sdkInt, roleMap, list, report);
            assignments.put(entry.appRef.stableId(), assignment);
            buckets.computeIfAbsent(assignment.category, ignored -> new ArrayList<>()).add(entry);
        }
        // A tolerated future timestamp is age zero, not "newer than now". Clamp it for ordering
        // as well as eligibility so clock skew cannot jump an entry ahead of apps installed now.
        recent.sort(Comparator.comparingLong(
            (LauncherAppEntry e) -> Math.min(e.firstInstallTimeEpochMs, nowEpochMs))
            .reversed().thenComparing(e -> e.label, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(e -> e.appRef.stableId()));
        if (recent.size() > RECENTLY_ADDED_CAP)
            recent = new ArrayList<>(recent.subList(0, RECENTLY_ADDED_CAP));
        buckets.put(AppDrawerCategory.RECENTLY_ADDED, recent);

        foldHeuristicSingletons(list, buckets, assignments, report);

        List<AppDrawerCategoryBucket> result = new ArrayList<>();
        for (AppDrawerCategory category : list.all()) {
            List<LauncherAppEntry> entries = buckets.get(category);
            if (entries == null || entries.isEmpty()) continue;
            AppDrawerCategoryBucket bucket = new AppDrawerCategoryBucket(category, entries,
                category.synthetic ? null : usageScores);
            if (!bucket.isEmpty()) result.add(bucket);
        }
        lastReport = report.toString();
        return Collections.unmodifiableList(result);
    }

    /**
     * A semantic bucket holding exactly one heuristically guessed app reads as noise, not as a
     * category. Deliberate placements (user, curated, platform, role) keep their singletons.
     */
    private static void foldHeuristicSingletons(
        @NonNull AppDrawerCategoryList list,
        @NonNull Map<AppDrawerCategory, List<LauncherAppEntry>> buckets,
        @NonNull Map<String, AppDrawerCategoryAssignment> assignments,
        @NonNull StringBuilder report) {
        List<LauncherAppEntry> folded = new ArrayList<>();
        for (AppDrawerCategory category : list.all()) {
            if (category.synthetic || category.equals(AppDrawerCategory.OTHER)) continue;
            List<LauncherAppEntry> entries = buckets.get(category);
            if (entries == null || entries.size() != 1) continue;
            AppDrawerCategoryAssignment assignment =
                assignments.get(entries.get(0).appRef.stableId());
            if (assignment == null || assignment.source != Source.HEURISTIC) continue;
            folded.add(entries.get(0));
            report.append(entries.get(0).appRef.packageName)
                .append(" folded to other: lone heuristic ").append(category.slug).append('\n');
            buckets.remove(category);
        }
        if (folded.isEmpty()) return;
        List<LauncherAppEntry> other = buckets.computeIfAbsent(AppDrawerCategory.OTHER,
            ignored -> new ArrayList<>());
        other.addAll(folded);
        other.sort(Comparator.comparing((LauncherAppEntry e) -> e.label,
            String.CASE_INSENSITIVE_ORDER).thenComparing(e -> e.appRef.stableId()));
    }

    @NonNull
    public AppDrawerCategoryAssignment assign(@NonNull LauncherAppEntry entry, int sdkInt,
                                              @NonNull Map<String, AppDrawerCategory> roleMap) {
        return assign(entry, sdkInt, roleMap, categories.get(), new StringBuilder());
    }

    @NonNull
    private AppDrawerCategoryAssignment assign(@NonNull LauncherAppEntry entry, int sdkInt,
                                               @NonNull Map<String, AppDrawerCategory> roleMap,
                                               @NonNull AppDrawerCategoryList list,
                                               @NonNull StringBuilder report) {
        AppDrawerCategoryAssignment assignment = assignUnreported(entry, sdkInt, roleMap, list);
        report.append(entry.appRef.packageName).append(" -> ").append(assignment.category.slug)
            .append(" [").append(assignment.source).append(' ')
            .append(String.format(Locale.US, "%.2f", assignment.confidence)).append("]\n");
        return assignment;
    }

    @NonNull
    private AppDrawerCategoryAssignment assignUnreported(
        @NonNull LauncherAppEntry entry, int sdkInt,
        @NonNull Map<String, AppDrawerCategory> roleMap, @NonNull AppDrawerCategoryList list) {
        String packageName = entry.packageLower;
        if (userOverrides != null) {
            AppDrawerCategory user = userOverrides.categoryForPackage(packageName, list);
            if (user != null && !user.synthetic && list.contains(user))
                return new AppDrawerCategoryAssignment(user, Source.USER, 1f);
        }
        // Package identity, not a guess: every x11:linux entry belongs together regardless of
        // what its name or label scores against the heuristics below. A whole desktop is the one
        // split inside that package — it takes the display rather than opening a window — and it
        // is told apart by the marker its id carries, never by anything read out of its name.
        // The launcher's own Terminal and Display entries are listed with the Linux apps.
        if (com.termux.app.launcher.LauncherEntries.isEntry(entry.appRef))
            return new AppDrawerCategoryAssignment(AppDrawerCategory.LINUX_APPS,
                Source.LINUX_APP, 1f);
        if (X11Apps.isLinuxApp(entry.appRef))
            return new AppDrawerCategoryAssignment(
                X11Apps.isSessionId(X11Apps.desktopId(entry.appRef))
                    ? AppDrawerCategory.DESKTOPS : AppDrawerCategory.LINUX_APPS,
                Source.LINUX_APP, 1f);
        AppDrawerCategory listed = curated.categoryForPackage(packageName);
        AppDrawerCategory known = named(list, listed);
        // Where AI apps were before they had a category, and where the sorting prompt still puts them.
        if (known == null && AppDrawerCategory.AI.equals(listed)) known = named(list, AppDrawerCategory.PRODUCTIVITY);
        if (known != null) return new AppDrawerCategoryAssignment(known, Source.CURATED, 1f);
        // Known to belong in a category this phone deleted: what follows is second best, a guess.
        boolean homeless = listed != null;
        AppDrawerCategory platform = named(list, platformCategory(entry, sdkInt));
        boolean broad = platform != null && isBroad(entry.applicationCategory);
        if (platform != null && !broad)
            return new AppDrawerCategoryAssignment(platform,
                homeless ? Source.PLATFORM_BROAD : Source.PLATFORM, 0.9f);
        AppDrawerCategory role = named(list, roleMap.get(packageName));
        if (role != null && !role.synthetic)
            return new AppDrawerCategoryAssignment(role, homeless ? Source.HEURISTIC : Source.ROLE, 0.9f);
        AppDrawerCategoryNames.Answer name =
            AppDrawerCategoryNames.read(entry.label, entry.appRef.packageName, list);
        if (name != null && name.sure)
            return new AppDrawerCategoryAssignment(named(list, name.category),
                homeless ? Source.HEURISTIC : Source.NAME, name.confidence);
        if (platform != null && entry.applicationCategory == ApplicationInfo.CATEGORY_SOCIAL)
            return new AppDrawerCategoryAssignment(platform,
                homeless ? Source.PLATFORM_BROAD : Source.PLATFORM, 0.7f);
        if (name != null)
            return new AppDrawerCategoryAssignment(named(list, name.category), Source.HEURISTIC, name.confidence);
        if (platform != null)
            return new AppDrawerCategoryAssignment(platform, Source.PLATFORM_BROAD, 0.3f);
        return new AppDrawerCategoryAssignment(AppDrawerCategory.OTHER, Source.DEFAULT, 0f);
    }

    /**
     * The category as {@code list} names it (a renamed built-in carries its title), or null when the
     * list does not have it: the stage that named it then has no opinion.
     */
    @Nullable
    private static AppDrawerCategory named(@NonNull AppDrawerCategoryList list,
                                           @Nullable AppDrawerCategory category) {
        return category == null ? null : list.fromSlug(category.slug);
    }

    /** Kept for direct taxonomy queries; the roleless, override-aware single-entry answer. */
    @NonNull
    public AppDrawerCategory taxonomy(@NonNull LauncherAppEntry entry, int sdkInt) {
        return assign(entry, sdkInt, Collections.emptyMap()).category;
    }

    /**
     * Whether a declared category says little: Google Play sets Productivity for banks, tools and
     * shops alike, and Social for anything that communicates, browsers included.
     */
    private static boolean isBroad(int applicationCategory) {
        return applicationCategory == ApplicationInfo.CATEGORY_PRODUCTIVITY
            || applicationCategory == ApplicationInfo.CATEGORY_SOCIAL;
    }

    /** The declared platform category when the SDK exposes one and the app defined it. */
    @Nullable
    private static AppDrawerCategory platformCategory(@NonNull LauncherAppEntry entry, int sdkInt) {
        if (sdkInt < Build.VERSION_CODES.O) return null;
        switch (entry.applicationCategory) {
            case ApplicationInfo.CATEGORY_SOCIAL: return AppDrawerCategory.SOCIAL;
            case ApplicationInfo.CATEGORY_PRODUCTIVITY: return AppDrawerCategory.PRODUCTIVITY;
            case ApplicationInfo.CATEGORY_ACCESSIBILITY: return AppDrawerCategory.UTILITIES;
            case ApplicationInfo.CATEGORY_GAME: return AppDrawerCategory.GAMES;
            case ApplicationInfo.CATEGORY_AUDIO:
            case ApplicationInfo.CATEGORY_VIDEO: return AppDrawerCategory.ENTERTAINMENT;
            case ApplicationInfo.CATEGORY_IMAGE: return AppDrawerCategory.PHOTO_VIDEO;
            case ApplicationInfo.CATEGORY_MAPS: return AppDrawerCategory.TRAVEL;
            case ApplicationInfo.CATEGORY_NEWS: return AppDrawerCategory.INFORMATION_READING;
            default: return null;
        }
    }

    /** Multi-line per-package trace of the last {@code classify} pass, for debug logging only. */
    @NonNull public String debugReport() { return lastReport; }
}
