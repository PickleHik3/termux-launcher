package com.termux.app.launcher.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.drawer.AppDrawerCategory;
import com.termux.app.launcher.drawer.AppDrawerCategoryList;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What a change to the categories would move, kept for the person to tick before anything moves.
 * A model's answers become moves only where they differ from where an app is now, and never for an
 * app the person put in a category by hand (a drag). Accepted moves are written to
 * {@code app-categories.conf}, as every model answer is. Pure: no Android, no I/O.
 */
public final class LauncherCategoryMoves {

    private LauncherCategoryMoves() {}

    /** One app's proposed move. */
    public static final class Move {
        @NonNull public final String packageName;
        @NonNull public final String label;
        /** Where the app is now. */
        @NonNull public final String fromSlug;
        @NonNull public final String toSlug;
        /** The built-in rules are sure the app belongs elsewhere: the person decides, app by app. */
        public final boolean doubtful;

        public Move(@NonNull String packageName, @NonNull String label, @NonNull String fromSlug,
                    @NonNull String toSlug) {
            this(packageName, label, fromSlug, toSlug, false);
        }

        public Move(@NonNull String packageName, @NonNull String label, @NonNull String fromSlug,
                    @NonNull String toSlug, boolean doubtful) {
            this.packageName = packageName;
            this.label = label;
            this.fromSlug = fromSlug;
            this.toSlug = toSlug;
            this.doubtful = doubtful;
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Move)) return false;
            Move that = (Move) other;
            return packageName.equals(that.packageName) && label.equals(that.label)
                && fromSlug.equals(that.fromSlug) && toSlug.equals(that.toSlug)
                && doubtful == that.doubtful;
        }

        @Override public int hashCode() {
            return packageName.hashCode() * 31 + toSlug.hashCode();
        }

        @NonNull @Override public String toString() {
            return packageName + ": " + fromSlug + " -> " + toSlug + (doubtful ? "?" : "");
        }
    }

    /** What the moves are for, so the review can say it. */
    public enum Reason {
        /** Apps that belong in one category: {@link Review#categorySlug}. */
        FILL,
        /** The apps of a deleted category, sorted again. */
        RESORT,
        /** The phone's categories changed (an accepted suggestion): every app, sorted again. */
        LIST
    }

    /** Moves waiting for the person, and why. */
    public static final class Review {
        @NonNull public final Reason reason;
        /** The category filled, or deleted; null for a list change. */
        @Nullable public final String categorySlug;
        @NonNull public final List<Move> moves;

        public Review(@NonNull Reason reason, @Nullable String categorySlug, @NonNull List<Move> moves) {
            this.reason = reason;
            this.categorySlug = categorySlug;
            this.moves = Collections.unmodifiableList(new ArrayList<>(moves));
        }
    }

    /**
     * The moves a model's answers make: one per answered app whose answer is not where it is now.
     *
     * @param nowByPackage where each app is now, by package
     * @param answers the model's category per package
     * @param dragged packages (lower-cased) the person placed by hand: never moved
     * @param list the phone's categories
     * @param sure where the built-in rules are sure an app belongs, by package: an answer that says
     *     otherwise is a doubtful move
     */
    @NonNull
    public static List<Move> plan(@NonNull Map<String, String> nowByPackage,
                                  @NonNull Map<String, String> answers,
                                  @NonNull Map<String, String> labelByPackage,
                                  @NonNull Set<String> dragged, @NonNull AppDrawerCategoryList list,
                                  @NonNull Map<String, String> sure) {
        List<Move> moves = new ArrayList<>();
        for (Map.Entry<String, String> answer : answers.entrySet()) {
            String packageName = answer.getKey();
            String now = nowByPackage.get(packageName);
            if (now == null || answer.getValue() == null) continue;
            if (dragged.contains(packageName.toLowerCase(Locale.US))) continue;
            if (now.equals(answer.getValue())) continue;
            // "Other" is where no rule placed an app, never a place to pin it: a file line would
            // hold it there against every later rule and sort.
            if (AppDrawerCategory.OTHER.slug.equals(answer.getValue())) continue;
            String label = labelByPackage.get(packageName);
            moves.add(new Move(packageName, label == null ? packageName : label, now, answer.getValue(),
                contradicts(list.fromSlug(answer.getValue()), sure.get(packageName))));
        }
        Collections.sort(moves, (a, b) -> a.label.compareToIgnoreCase(b.label));
        return moves;
    }

    /**
     * The rules could have said {@code answer} and are sure of another. A category the person made
     * or renamed is one they know nothing of, so they never speak against it.
     */
    private static boolean contradicts(@Nullable AppDrawerCategory answer, @Nullable String sure) {
        return sure != null && answer != null && answer.title == null && !sure.equals(answer.slug);
    }

    /** "These apps belong in {@code slug}": a move for each member not already there. */
    @NonNull
    public static List<Move> fill(@NonNull String slug, @NonNull Collection<String> members,
                                  @NonNull Map<String, String> nowByPackage,
                                  @NonNull Map<String, String> labelByPackage,
                                  @NonNull Set<String> dragged, @NonNull AppDrawerCategoryList list,
                                  @NonNull Map<String, String> sure) {
        Map<String, String> answers = new LinkedHashMap<>();
        for (String packageName : members) answers.put(packageName, slug);
        return plan(nowByPackage, answers, labelByPackage, dragged, list, sure);
    }

    /**
     * The file's sections with {@code accepted} applied: each moved app leaves every section and
     * joins its new one, which is made at the end when the file had none.
     */
    @NonNull
    public static LinkedHashMap<String, List<String>> applied(@NonNull LauncherCategoryFile existing,
                                                              @NonNull List<Move> accepted) {
        LinkedHashMap<String, List<String>> sections = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> section : existing.sections().entrySet())
            sections.put(section.getKey(), new ArrayList<>(section.getValue()));
        for (Move move : accepted) {
            String lower = move.packageName.toLowerCase(Locale.US);
            for (List<String> packages : sections.values())
                packages.removeIf(p -> p.toLowerCase(Locale.US).equals(lower));
            List<String> target = sections.get(move.toSlug);
            if (target == null) {
                target = new ArrayList<>();
                sections.put(move.toSlug, target);
            }
            target.add(move.packageName);
        }
        sections.values().removeIf(List::isEmpty);
        return sections;
    }

    @NonNull
    static String encode(@NonNull Review review) {
        try {
            JSONObject root = new JSONObject();
            root.put("reason", review.reason.name());
            if (review.categorySlug != null) root.put("category", review.categorySlug);
            JSONArray moves = new JSONArray();
            for (Move move : review.moves) {
                JSONObject item = new JSONObject().put("package", move.packageName).put("label", move.label)
                    .put("from", move.fromSlug).put("to", move.toSlug);
                if (move.doubtful) item.put("doubtful", true);
                moves.put(item);
            }
            root.put("moves", moves);
            return root.toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The stored review, or null when the text is none or cannot be read. */
    @Nullable
    static Review decode(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            JSONObject root = new JSONObject(raw);
            Reason reason = Reason.valueOf(root.getString("reason"));
            String category = root.has("category") ? root.getString("category") : null;
            JSONArray array = root.getJSONArray("moves");
            List<Move> moves = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.getJSONObject(i);
                moves.add(new Move(item.getString("package"), item.optString("label", item.getString("package")),
                    item.getString("from"), item.getString("to"), item.optBoolean("doubtful")));
            }
            return new Review(reason, category, moves);
        } catch (JSONException | IllegalArgumentException e) {
            return null;
        }
    }
}
