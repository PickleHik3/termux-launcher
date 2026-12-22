package com.termux.app.launcher.data;

import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * What the person asked a model to find places for: one category to fill, a deleted category's apps,
 * or every app after the categories changed. Kept ({@link LauncherCategoryReviewStore#asked}) from
 * the moment it is asked until it is answered, so a run that fails or dies can be asked again.
 */
public final class LauncherCategoryAsk {

    /** The category to fill, or null. */
    @Nullable public final String fill;
    /** The deleted category whose apps are sorted again, or null. */
    @Nullable public final String deleted;
    /** The deleted category's apps; empty for a fill and for every app. */
    @NonNull public final List<String> packages;
    /** Why the last run ended without an answer, or null when none has. */
    @Nullable public final String error;

    private LauncherCategoryAsk(@Nullable String fill, @Nullable String deleted,
                                @NonNull Collection<String> packages, @Nullable String error) {
        this.fill = fill;
        this.deleted = deleted;
        this.packages = Collections.unmodifiableList(new ArrayList<>(packages));
        this.error = error;
    }

    /** Which apps belong in the category {@code slug}. */
    @NonNull
    public static LauncherCategoryAsk fill(@NonNull String slug) {
        return new LauncherCategoryAsk(slug, null, Collections.emptyList(), null);
    }

    /** Where the apps of the deleted category {@code slug} go. */
    @NonNull
    public static LauncherCategoryAsk deleted(@NonNull String slug, @NonNull Collection<String> packages) {
        return new LauncherCategoryAsk(null, slug, packages, null);
    }

    /** Where every app not placed by hand goes, now that the categories changed. */
    @NonNull
    public static LauncherCategoryAsk everyApp() {
        return new LauncherCategoryAsk(null, null, Collections.emptyList(), null);
    }

    @NonNull
    LauncherCategoryAsk failed(@Nullable String why) {
        return new LauncherCategoryAsk(fill, deleted, packages, why == null ? "" : why);
    }

    /** The same question, whether or not either has failed. */
    boolean asksSameAs(@Nullable LauncherCategoryAsk other) {
        return other != null && java.util.Objects.equals(fill, other.fill)
            && java.util.Objects.equals(deleted, other.deleted) && packages.equals(other.packages);
    }

    private static final String EXTRA = "ask";

    @NonNull
    public Intent into(@NonNull Intent intent) {
        return intent.putExtra(EXTRA, encode());
    }

    @Nullable
    static LauncherCategoryAsk from(@NonNull Intent intent) {
        return decode(intent.getStringExtra(EXTRA));
    }

    @NonNull
    String encode() {
        try {
            return new JSONObject().putOpt("fill", fill).putOpt("deleted", deleted).putOpt("error", error)
                .put("packages", new JSONArray(packages)).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    @Nullable
    static LauncherCategoryAsk decode(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            JSONObject root = new JSONObject(raw);
            JSONArray array = root.getJSONArray("packages");
            List<String> packages = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) packages.add(array.getString(i));
            return new LauncherCategoryAsk(text(root, "fill"), text(root, "deleted"), packages, text(root, "error"));
        } catch (JSONException e) {
            return null;
        }
    }

    @Nullable
    private static String text(@NonNull JSONObject root, @NonNull String key) throws JSONException {
        return root.has(key) ? root.getString(key) : null;
    }
}
