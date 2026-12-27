package com.termux.app.launcher.drawer;

import android.content.res.Resources;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One drawer category. Identity is the slug alone: slugs are stored (drags, the order, the
 * {@code app-categories.conf} sections) and never localized. A built-in category ships with the
 * app and is labelled by a string resource; a custom one, or a built-in the user renamed, carries
 * its own title. Which categories a phone has, in which order and under which names, is
 * {@link AppDrawerCategoryList}'s answer; this class only names them.
 */
public final class AppDrawerCategory {

    private static final List<AppDrawerCategory> BUILT_INS = new ArrayList<>();

    public static final AppDrawerCategory SUGGESTIONS = builtIn("suggestions",
        R.string.app_drawer_category_suggestions, true, true);
    public static final AppDrawerCategory RECENTLY_ADDED = builtIn("recently_added",
        R.string.app_drawer_category_recently_added, true, true);
    public static final AppDrawerCategory SOCIAL = builtIn("social",
        R.string.app_drawer_category_social, false, false);
    public static final AppDrawerCategory PRODUCTIVITY = builtIn("productivity",
        R.string.app_drawer_category_productivity, false, false);
    public static final AppDrawerCategory AI = builtIn("ai",
        R.string.app_drawer_category_ai, PRODUCTIVITY);
    public static final AppDrawerCategory UTILITIES = builtIn("utilities",
        R.string.app_drawer_category_utilities, false, false);
    public static final AppDrawerCategory DEVICES_HOME = builtIn("devices_home",
        R.string.app_drawer_category_devices_home, UTILITIES);
    public static final AppDrawerCategory PERSONALISATION = builtIn("personalisation",
        R.string.app_drawer_category_personalisation, UTILITIES);
    public static final AppDrawerCategory GAMES = builtIn("games",
        R.string.app_drawer_category_games, false, false);
    public static final AppDrawerCategory ENTERTAINMENT = builtIn("entertainment",
        R.string.app_drawer_category_entertainment, false, false);
    public static final AppDrawerCategory SHOPPING_FOOD = builtIn("shopping_food",
        R.string.app_drawer_category_shopping_food, false, false);
    public static final AppDrawerCategory FINANCE = builtIn("finance",
        R.string.app_drawer_category_finance, false, false);
    public static final AppDrawerCategory HEALTH = builtIn("health",
        R.string.app_drawer_category_health, false, false);
    public static final AppDrawerCategory PHOTO_VIDEO = builtIn("photo_video",
        R.string.app_drawer_category_photo_video, false, false);
    public static final AppDrawerCategory TRAVEL = builtIn("travel",
        R.string.app_drawer_category_travel, false, false);
    public static final AppDrawerCategory INFORMATION_READING = builtIn("information_reading",
        R.string.app_drawer_category_information_reading, false, false);
    // A whole desktop environment is not an app: one tap takes the display for as long as it
    // runs, so it stands beside the Linux apps rather than unmarked among things that open a
    // single window.
    public static final AppDrawerCategory DESKTOPS = builtIn("desktops",
        R.string.app_drawer_category_desktops, false, true);
    public static final AppDrawerCategory LINUX_APPS = builtIn("linux_apps",
        R.string.app_drawer_category_linux_apps, false, true);
    public static final AppDrawerCategory OTHER = builtIn("other",
        R.string.app_drawer_category_other, false, true);

    @NonNull public final String slug;
    /** The shipped label; 0 for a custom category. */
    @StringRes public final int labelRes;
    /** The user's own name: always set for a custom category, set for a renamed built-in. */
    @Nullable public final String title;
    /** A computed view ("suggestions", "recently added") no app is ever assigned to. */
    public final boolean synthetic;
    /**
     * Part of how the drawer works rather than a way of grouping apps: never renamed, removed or
     * offered to a model (the synthetic views, the Linux groups, and Other, the fall-back).
     */
    public final boolean fixed;
    /**
     * For a built-in shipped after phones had drawers: the category that holds its apps on a phone
     * that does not have it. See {@link AppDrawerCategoryList#place}.
     */
    @Nullable final AppDrawerCategory standIn;

    private AppDrawerCategory(@NonNull String slug, @StringRes int labelRes, @Nullable String title,
                              boolean synthetic, boolean fixed, @Nullable AppDrawerCategory standIn) {
        this.standIn = standIn;
        this.slug = slug;
        this.labelRes = labelRes;
        this.title = title;
        this.synthetic = synthetic;
        this.fixed = fixed;
    }

    @NonNull
    private static AppDrawerCategory builtIn(@NonNull String slug, @StringRes int labelRes,
                                             boolean synthetic, boolean fixed) {
        AppDrawerCategory category = new AppDrawerCategory(slug, labelRes, null, synthetic, fixed, null);
        BUILT_INS.add(category);
        return category;
    }

    /** A built-in newer than some installs, whose apps {@code standIn} holds where it is missing. */
    @NonNull
    private static AppDrawerCategory builtIn(@NonNull String slug, @StringRes int labelRes,
                                             @NonNull AppDrawerCategory standIn) {
        AppDrawerCategory category = new AppDrawerCategory(slug, labelRes, null, false, false, standIn);
        BUILT_INS.add(category);
        return category;
    }

    /** A category the user (or an accepted suggestion) made. */
    @NonNull
    public static AppDrawerCategory custom(@NonNull String slug, @NonNull String title) {
        return new AppDrawerCategory(slug, 0, title, false, false, null);
    }

    /**
     * This category under {@code newTitle}; a fixed one keeps its shipped label, and a built-in
     * given no title goes back to its shipped label.
     */
    @NonNull
    public AppDrawerCategory titled(@Nullable String newTitle) {
        if (fixed) return this;
        String trimmed = newTitle == null ? null : newTitle.trim();
        if (trimmed != null && trimmed.isEmpty()) trimmed = null;
        if (!isBuiltIn() && trimmed == null) return this;
        return new AppDrawerCategory(slug, labelRes, trimmed, synthetic, fixed, standIn);
    }

    public boolean isBuiltIn() {
        return labelRes != 0;
    }

    /** The name the drawer shows. */
    @NonNull
    public String label(@NonNull Resources resources) {
        if (title != null) return title;
        return labelRes != 0 ? resources.getString(labelRes) : slug;
    }

    /** Every built-in category, in shipped order, whether or not a phone has it. */
    @NonNull
    public static List<AppDrawerCategory> builtIns() {
        return Collections.unmodifiableList(BUILT_INS);
    }

    /** The built-in with this slug, or null; custom categories are resolved by the list. */
    @Nullable
    public static AppDrawerCategory builtInFromSlug(@Nullable String slug) {
        if (slug == null) return null;
        for (AppDrawerCategory category : BUILT_INS)
            if (category.slug.equals(slug)) return category;
        return null;
    }

    @Override
    public boolean equals(Object other) {
        return this == other
            || other instanceof AppDrawerCategory && slug.equals(((AppDrawerCategory) other).slug);
    }

    @Override
    public int hashCode() {
        return slug.hashCode();
    }

    @NonNull
    @Override
    public String toString() {
        return slug;
    }
}
