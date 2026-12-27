package com.termux.app.launcher.data;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.launcher.drawer.AppDrawerCategory;
import com.termux.app.launcher.drawer.AppDrawerCategoryAssignment;
import com.termux.app.launcher.drawer.AppDrawerCategoryClassifier;
import com.termux.app.launcher.drawer.AppDrawerCategoryList;
import com.termux.app.launcher.drawer.AppDrawerCuratedCategoryMap;
import com.termux.app.launcher.drawer.AppDrawerSystemRoleResolver;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.x11.X11Apps;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;

/**
 * The one rule for which apps still need a model to sort them, used by the sort itself, its time
 * estimate, the settings row and the drawer's notice, so none of them can disagree.
 *
 * <p>An app needs sorting when nobody placed it (no drag, no line in {@code app-categories.conf},
 * whatever that line names) and the drawer's own classifier cannot place it without guessing. The
 * classifier places an app surely from a curated row, the app's declared platform category, what it
 * declares it can do (browser, dialer, VPN…) or a telling word in its name; its guesses and its
 * fallback to Other are the apps a model is for. Surely placed apps are never written to the file: the drawer keeps placing
 * them itself, and a later curated row or platform category still reaches them.
 *
 * <p>Counted per package — a work-profile twin is the same app to the person sorting it — and
 * never for {@code x11:linux}, which the drawer files by identity.
 */
public final class LauncherCategoryPendingApps {

    /** What the rule reads about one app. */
    public interface Placement {
        /** A drag or a line in the config file names this package (lower-cased), whatever it says. */
        boolean placedByUser(@NonNull String packageLower);

        /** The drawer classifier's answer for the entry with the user stage left out. */
        @NonNull AppDrawerCategoryAssignment builtIn(@NonNull LauncherAppEntry entry);
    }

    /** {@link #countWaitingAsync}'s answer when no sort has ever run. */
    public static final int NEVER_SORTED = -1;

    /** One idle daemon thread: counts are rare (a drawer open, a settings resume) and short. */
    private static final ExecutorService COUNTER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "launcher-category-pending");
        thread.setDaemon(true);
        return thread;
    });

    private LauncherCategoryPendingApps() {}

    /**
     * True when the built-in classifier's answer is one the drawer can stand on: a curated row, a
     * declared category that says something, what the app declares it can do, or a name that says
     * what the app is. Never a guess from a word that only hints, the Productivity category Google
     * Play gives banks and tools alike, or the fall to Other.
     */
    public static boolean placedConfidently(@NonNull AppDrawerCategoryAssignment assignment) {
        if (assignment.category.equals(AppDrawerCategory.OTHER)) return false;
        switch (assignment.source) {
            case USER:
            case LINUX_APP:
            case CURATED:
            case PLATFORM:
            case ROLE:
            case NAME:
                return true;
            default:
                return false;
        }
    }

    /** The apps that need sorting: one entry per package, in catalogue order. */
    @NonNull
    public static List<LauncherAppEntry> pending(@NonNull List<LauncherAppEntry> catalogue,
                                                 @NonNull Placement placement) {
        Set<String> seen = new HashSet<>();
        List<LauncherAppEntry> pending = new ArrayList<>();
        for (LauncherAppEntry entry : catalogue) {
            if (entry == null || X11Apps.isLinuxApp(entry.appRef)
                || com.termux.app.launcher.LauncherEntries.isEntry(entry.appRef)) continue;
            if (!seen.add(entry.packageLower)) continue;
            if (placement.placedByUser(entry.packageLower)) continue;
            if (placedConfidently(placement.builtIn(entry))) continue;
            pending.add(entry);
        }
        return pending;
    }

    /**
     * How many apps the notice and the settings row call waiting: the pending ones the model has not
     * already answered {@code other} for ({@link LauncherCategorySortState#getAnsweredOther()}).
     */
    public static int waiting(@NonNull List<LauncherAppEntry> catalogue, @NonNull Placement placement,
                              @NonNull Set<String> answeredOther) {
        int waiting = 0;
        for (LauncherAppEntry entry : pending(catalogue, placement)) {
            if (!answeredOther.contains(entry.packageLower)) waiting++;
        }
        return waiting;
    }

    /**
     * The placement as the drawer sees it now: the drags, the config file, the curated map, the
     * platform categories and the default roles. Blocking — preferences, a file and package-manager
     * lookups — so never on the main thread.
     */
    @WorkerThread
    @NonNull
    public static Placement placement(@NonNull Context context) {
        LauncherCategoryOverrideStore overrides = new LauncherCategoryOverrideStore(context);
        LauncherCategoryFile file = parseQuietly(LauncherCategoryFile.defaultFile());
        LauncherCategoryListStore list = new LauncherCategoryListStore(context);
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.shipped(context.getResources()), null, list::current);
        Map<String, AppDrawerCategory> roles = AppDrawerSystemRoleResolver.resolve(context);
        int sdk = Build.VERSION.SDK_INT;
        return new Placement() {
            @Override
            public boolean placedByUser(@NonNull String packageLower) {
                return overrides.get(packageLower) != null || file.categoryForPackage(packageLower) != null;
            }

            @NonNull
            @Override
            public AppDrawerCategoryAssignment builtIn(@NonNull LauncherAppEntry entry) {
                return classifier.assign(entry, sdk, roles);
            }
        };
    }

    /**
     * Where the drawer shows each app now, by package (slug), drags and the config file included:
     * what a proposed move is a move from. One entry per package, Linux apps left out. Blocking.
     */
    @WorkerThread
    @NonNull
    public static Map<String, String> categoryNow(@NonNull Context context,
                                                  @NonNull List<LauncherAppEntry> catalogue) {
        LauncherCategoryListStore list = new LauncherCategoryListStore(context);
        LauncherCategoryAssignmentSource user = new LauncherCategoryAssignmentSource(
            new LauncherCategoryOverrideStore(context), list);
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.shipped(context.getResources()), user, list::current);
        user.beforePass();
        Map<String, AppDrawerCategory> roles = AppDrawerSystemRoleResolver.resolve(context);
        int sdk = Build.VERSION.SDK_INT;
        Map<String, String> now = new java.util.LinkedHashMap<>();
        for (LauncherAppEntry entry : catalogue) {
            if (entry == null || X11Apps.isLinuxApp(entry.appRef)
                || com.termux.app.launcher.LauncherEntries.isEntry(entry.appRef)) continue;
            if (now.containsKey(entry.appRef.packageName)) continue;
            now.put(entry.appRef.packageName, classifier.assign(entry, sdk, roles).category.slug);
        }
        return now;
    }

    /**
     * What the row above the categories offers a phone that lacks newer defaults, one offer at a
     * time: the AI category first, then the two split out of Utilities together.
     */
    private static final List<List<AppDrawerCategory>> OFFERS = Arrays.asList(
        Collections.singletonList(AppDrawerCategory.AI),
        Arrays.asList(AppDrawerCategory.DEVICES_HOME, AppDrawerCategory.PERSONALISATION));

    /** Newer defaults to take or turn down, and the apps they would take. */
    public static final class Offer {
        @NonNull public final List<AppDrawerCategory> categories;
        @NonNull public final List<LauncherCategoryMoves.Move> moves;

        Offer(@NonNull List<AppDrawerCategory> categories, @NonNull List<LauncherCategoryMoves.Move> moves) {
            this.categories = Collections.unmodifiableList(categories);
            this.moves = Collections.unmodifiableList(moves);
        }

        /** True while this phone has still neither taken nor turned down any of them. */
        public boolean stands(@NonNull AppDrawerCategoryList list) {
            for (AppDrawerCategory category : categories)
                if (!list.pending().contains(category.slug)) return false;
            return true;
        }
    }

    /**
     * The first offer with apps for it, or null. Hand placements hold, and so does a category the
     * person made; a model's earlier answers for a shipped one do not, since they were given without
     * the new ones to choose. Blocking.
     */
    @WorkerThread
    @Nullable
    public static Offer offer(@NonNull Context context, @NonNull List<LauncherAppEntry> catalogue) {
        AppDrawerCategoryList current = new LauncherCategoryListStore(context).current();
        LauncherCategoryOverrideStore overrides = new LauncherCategoryOverrideStore(context);
        List<AppDrawerCategory> open = current.onOffer(category -> category.label(context.getResources()));
        for (List<AppDrawerCategory> group : OFFERS) {
            List<AppDrawerCategory> pending = new ArrayList<>();
            AppDrawerCategoryList with = current;
            for (AppDrawerCategory category : group) {
                if (!open.contains(category)) continue;
                pending.add(category);
                with = with.adopting(category.slug);
            }
            if (pending.isEmpty()) continue;
            List<LauncherCategoryMoves.Move> moves = movesInto(context, catalogue, pending, current, with, overrides);
            if (!moves.isEmpty()) return new Offer(pending, moves);
        }
        return null;
    }

    @NonNull
    private static List<LauncherCategoryMoves.Move> movesInto(
        @NonNull Context context, @NonNull List<LauncherAppEntry> catalogue,
        @NonNull List<AppDrawerCategory> targets, @NonNull AppDrawerCategoryList current,
        @NonNull AppDrawerCategoryList with, @NonNull LauncherCategoryOverrideStore overrides) {
        AppDrawerCategoryClassifier classifier = new AppDrawerCategoryClassifier(
            AppDrawerCuratedCategoryMap.shipped(context.getResources()), (pkg, list) -> list.fromSlug(overrides.get(pkg)), () -> with);
        Map<String, AppDrawerCategory> roles = AppDrawerSystemRoleResolver.resolve(context);
        Map<String, String> labels = LauncherCategoryCatalogue.labelByPackage(catalogue);
        Map<String, String> now = categoryNow(context, catalogue);
        List<LauncherCategoryMoves.Move> moves = new ArrayList<>();
        for (AppDrawerCategory target : targets) {
            List<String> members = new ArrayList<>();
            for (LauncherAppEntry entry : catalogue)
                if (target.equals(classifier.assign(entry, Build.VERSION.SDK_INT, roles).category))
                    members.add(entry.appRef.packageName);
            moves.addAll(outOfShipped(LauncherCategoryMoves.fill(target.slug, members, now, labels,
                overrides.packages(), with, Collections.emptyMap()), current));
        }
        return moves;
    }

    /** The moves an offer may make: none out of a category the person made, where they filed the app. */
    @NonNull
    static List<LauncherCategoryMoves.Move> outOfShipped(@NonNull List<LauncherCategoryMoves.Move> moves,
                                                         @NonNull AppDrawerCategoryList current) {
        List<LauncherCategoryMoves.Move> out = new ArrayList<>();
        for (LauncherCategoryMoves.Move move : moves) {
            AppDrawerCategory from = current.fromSlug(move.fromSlug);
            if (from == null || from.isBuiltIn()) out.add(move);
        }
        return out;
    }

    /**
     * Takes the offered categories and files each app the person was shown: a ticked one under its
     * new category (a model's older answer in the file would keep it where it was), the others where
     * they are (the drawer's rules would move them now that the category exists). Blocking.
     *
     * @throws IOException when the file cannot be written; the categories are not taken then
     */
    @WorkerThread
    public static void accept(@NonNull Context context, @NonNull Offer offer, @NonNull boolean[] ticked)
        throws IOException {
        new LauncherCategoryReviewStore(context).file(filed(offer.moves, ticked));
        take(new LauncherCategoryListStore(context), offer);
    }

    /** The lines an accepted offer writes: a move for a ticked app, a hold where it is for another. */
    @NonNull
    static List<LauncherCategoryMoves.Move> filed(@NonNull List<LauncherCategoryMoves.Move> shown,
                                                  @NonNull boolean[] ticked) {
        List<LauncherCategoryMoves.Move> filed = new ArrayList<>();
        for (int i = 0; i < ticked.length; i++) {
            LauncherCategoryMoves.Move move = shown.get(i);
            filed.add(ticked[i] ? move : new LauncherCategoryMoves.Move(move.packageName, move.label,
                move.fromSlug, move.fromSlug));
        }
        return filed;
    }

    static void take(@NonNull LauncherCategoryListStore store, @NonNull Offer offer) {
        AppDrawerCategoryList list = store.current();
        for (AppDrawerCategory category : offer.categories) list = list.adopting(category.slug);
        store.write(list);
    }

    /** Turns the offered categories down: they are not offered again. */
    public static void decline(@NonNull Context context, @NonNull Offer offer) {
        LauncherCategoryListStore store = new LauncherCategoryListStore(context);
        AppDrawerCategoryList list = store.current();
        for (AppDrawerCategory category : offer.categories) list = list.declining(category.slug);
        store.write(list);
    }

    /**
     * Where the built-in rules are sure each app belongs, by package (slug), whatever the person or
     * a model said since. Left out: an app they only guess at, and one in a category the person renamed,
     * whose new name may mean something else.
     */
    @NonNull
    public static Map<String, String> sure(@NonNull List<LauncherAppEntry> catalogue, @NonNull Placement placement) {
        Map<String, String> sure = new java.util.HashMap<>();
        for (LauncherAppEntry entry : catalogue) {
            if (entry == null || sure.containsKey(entry.appRef.packageName)) continue;
            AppDrawerCategoryAssignment builtIn = placement.builtIn(entry);
            if (placedConfidently(builtIn) && builtIn.category.title == null)
                sure.put(entry.appRef.packageName, builtIn.category.slug);
        }
        return sure;
    }

    /**
     * Counts the {@link #waiting} apps of {@code catalogue} off the main thread and hands the count
     * to {@code onMain} on the main thread; {@link #NEVER_SORTED} when no sort has ever run, which
     * the drawer's notice stays quiet for. The drawer asks on every open, so none of the reading
     * (preferences, the config file, the package manager) may happen on the frame that opens it.
     */
    public static void countWaitingAsync(@NonNull Context context, @NonNull List<LauncherAppEntry> catalogue,
                                         @NonNull IntConsumer onMain) {
        Context app = context.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        List<LauncherAppEntry> snapshot = new ArrayList<>(catalogue);
        COUNTER.execute(() -> {
            int count;
            try {
                LauncherCategorySortState state = new LauncherCategorySortState(app);
                count = state.hasRun() ? waiting(snapshot, placement(app), state.getAnsweredOther()) : NEVER_SORTED;
            } catch (RuntimeException ignored) {
                // A count is a nicety; a failed one says nothing rather than taking the home screen down.
                count = 0;
            }
            int result = count;
            main.post(() -> onMain.accept(result));
        });
    }

    @NonNull
    private static LauncherCategoryFile parseQuietly(@NonNull File file) {
        try {
            return LauncherCategoryFile.parse(file);
        } catch (IOException | RuntimeException ignored) {
            return LauncherCategoryFile.empty();
        }
    }
}
