package com.termux.app.launcher.data;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.launcher.drawer.AppDrawerCategory;
import com.termux.app.launcher.drawer.AppDrawerCategoryList;
import com.termux.shared.termux.TermuxConstants;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps the phone's {@link AppDrawerCategoryList}: which categories it has, in what default order,
 * under which names, and which shipped defaults it has not been given. One copy per process, read
 * once and replaced on every write, so the drawer's classify pass reads no preferences.
 *
 * <p>Nothing stored is a new install's list. An install that sorted its drawer before a default
 * shipped is pinned at start-up ({@link #pinForUpgrade}) to the defaults it knew, so the new one
 * arrives as a suggestion (the AI category, 2026-12).
 */
public final class LauncherCategoryListStore {

    static final String PREFS_KEY_CATEGORY_LIST_V1 = "app_launcher_category_list_v1";

    /** The built-ins an install from before the AI category had: AI and everything newer is pending. */
    private static final String[] BEFORE_AI = {
        "suggestions", "recently_added", "social", "productivity", "utilities", "games",
        "entertainment", "shopping_food", "finance", "health", "photo_video", "travel",
        "information_reading", "desktops", "linux_apps", "other",
    };

    /**
     * Built-ins that shipped when people could already make categories: a stored one of these slugs
     * is the built-in only when it says so, and otherwise a category the person made.
     */
    private static final List<String> SHIPPED_AFTER_CUSTOM =
        Arrays.asList(AppDrawerCategory.DEVICES_HOME.slug, AppDrawerCategory.PERSONALISATION.slug);
    private static final String BUILT_IN_KEY = "builtin";

    @Nullable private static volatile AppDrawerCategoryList sCurrent;
    private static volatile int sVersion;

    private static final String PREFS_KEY_SUGGEST_OFFERED_V1 = "app_launcher_category_suggest_offered_v1";

    private final SharedPreferences preferences;

    public LauncherCategoryListStore(@NonNull Context context) {
        this(context.getApplicationContext().getSharedPreferences(
            TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE));
    }

    @VisibleForTesting
    LauncherCategoryListStore(@NonNull SharedPreferences preferences) {
        this.preferences = preferences;
    }

    /** The phone's list; read from preferences once per process. */
    @NonNull
    public AppDrawerCategoryList current() {
        AppDrawerCategoryList current = sCurrent;
        if (current != null) return current;
        synchronized (LauncherCategoryListStore.class) {
            if (sCurrent == null) sCurrent = read(preferences);
            return sCurrent;
        }
    }

    /** True once the drawer has offered "Suggest categories": it offers it once ever. */
    public boolean suggestOffered() {
        return preferences.getBoolean(PREFS_KEY_SUGGEST_OFFERED_V1, false);
    }

    public void markSuggestOffered() {
        preferences.edit().putBoolean(PREFS_KEY_SUGGEST_OFFERED_V1, true).apply();
    }

    /** Bumped on every write: what the drawer's classify memo compares. */
    public static int version() {
        return sVersion;
    }

    /** Stores {@code list} as the phone's list. */
    public void write(@NonNull AppDrawerCategoryList list) {
        synchronized (LauncherCategoryListStore.class) {
            preferences.edit().putString(PREFS_KEY_CATEGORY_LIST_V1, encode(list)).apply();
            sCurrent = list;
            sVersion++;
        }
    }

    /**
     * Makes a category for every name in {@code names} the list cannot resolve: the sections someone
     * typed into {@code app-categories.conf}. A name that is a removed built-in's slug brings it back.
     *
     * @return the list now, changed or not
     */
    @NonNull
    public AppDrawerCategoryList adoptNames(@NonNull Collection<String> names) {
        synchronized (LauncherCategoryListStore.class) {
            AppDrawerCategoryList list = current();
            AppDrawerCategoryList next = list;
            for (String name : names) {
                if (name == null || name.trim().isEmpty() || next.resolveName(name) != null) continue;
                // A pending default named in the file is that default, adopted where it ships.
                String slug = AppDrawerCategoryList.slugFor(name);
                if (next.pending().contains(slug)) {
                    next = next.adopting(slug);
                    continue;
                }
                AppDrawerCategory builtIn = AppDrawerCategory.builtInFromSlug(slug);
                if (builtIn != null && builtIn.fixed) continue;
                next = next.withCategory(name, null, null).list;
            }
            if (!next.equals(list)) write(next);
            return next;
        }
    }

    /**
     * Run at start-up, before the drawer reads the list. An install that already had a drawer keeps
     * the defaults it had: with no list stored yet, it stores the list from before the AI category,
     * which then shows as pending. A new install stores every default.
     */
    public static void pinForUpgrade(@NonNull SharedPreferences preferences, boolean freshInstall) {
        if (preferences.contains(PREFS_KEY_CATEGORY_LIST_V1)) return;
        AppDrawerCategoryList pinned;
        if (freshInstall) {
            // Stored, not left implicit: a later upgrade must know this install had every default.
            pinned = AppDrawerCategoryList.defaults();
        } else {
            List<AppDrawerCategory> before = new ArrayList<>();
            for (String slug : BEFORE_AI) {
                AppDrawerCategory category = AppDrawerCategory.builtInFromSlug(slug);
                if (category != null) before.add(category);
            }
            pinned = AppDrawerCategoryList.restore(before, new HashMap<>(), new ArrayList<>(),
                new ArrayList<>());
        }
        preferences.edit().putString(PREFS_KEY_CATEGORY_LIST_V1, encode(pinned)).apply();
        synchronized (LauncherCategoryListStore.class) {
            sCurrent = null;
            sVersion++;
        }
    }

    @VisibleForTesting
    static void resetForTests() {
        synchronized (LauncherCategoryListStore.class) {
            sCurrent = null;
            sVersion = 0;
        }
    }

    @NonNull
    static AppDrawerCategoryList read(@NonNull SharedPreferences preferences) {
        String raw;
        try {
            raw = preferences.getString(PREFS_KEY_CATEGORY_LIST_V1, null);
        } catch (ClassCastException e) {
            raw = null;
        }
        if (raw == null || raw.trim().isEmpty()) return AppDrawerCategoryList.defaults();
        try {
            return decode(raw);
        } catch (JSONException | RuntimeException e) {
            // A list that cannot be read is no reason to lose the drawer: the defaults stand.
            return AppDrawerCategoryList.defaults();
        }
    }

    @NonNull
    static String encode(@NonNull AppDrawerCategoryList list) {
        try {
            JSONObject root = new JSONObject();
            JSONArray categories = new JSONArray();
            for (AppDrawerCategory category : list.all()) {
                JSONObject item = new JSONObject();
                item.put("slug", category.slug);
                if (category.title != null) item.put("title", category.title);
                if (category.isBuiltIn() && SHIPPED_AFTER_CUSTOM.contains(category.slug))
                    item.put(BUILT_IN_KEY, true);
                String description = list.description(category.slug);
                if (description != null) item.put("description", description);
                categories.put(item);
            }
            root.put("categories", categories);
            root.put("pending", new JSONArray(list.pending()));
            root.put("removed", new JSONArray(list.removed()));
            return root.toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    @NonNull
    static AppDrawerCategoryList decode(@NonNull String raw) throws JSONException {
        JSONObject root = new JSONObject(raw);
        JSONArray categories = root.optJSONArray("categories");
        List<AppDrawerCategory> stored = new ArrayList<>();
        Map<String, String> descriptions = new HashMap<>();
        if (categories != null) {
            for (int i = 0; i < categories.length(); i++) {
                JSONObject item = categories.optJSONObject(i);
                if (item == null) continue;
                String slug = item.optString("slug", "").trim();
                if (slug.isEmpty()) continue;
                String title = item.has("title") ? item.optString("title", "").trim() : null;
                AppDrawerCategory builtIn = AppDrawerCategory.builtInFromSlug(slug);
                if (builtIn != null && SHIPPED_AFTER_CUSTOM.contains(slug) && !item.optBoolean(BUILT_IN_KEY))
                    stored.add(AppDrawerCategory.custom(slug, title == null || title.isEmpty() ? slug : title));
                else if (builtIn != null) stored.add(builtIn.titled(title));
                else if (title != null && !title.isEmpty()) stored.add(AppDrawerCategory.custom(slug, title));
                else stored.add(AppDrawerCategory.custom(slug, slug));
                if (item.has("description")) descriptions.put(slug, item.optString("description", ""));
            }
        }
        return AppDrawerCategoryList.restore(stored, descriptions, strings(root.optJSONArray("pending")),
            strings(root.optJSONArray("removed")));
    }

    @NonNull
    private static List<String> strings(@Nullable JSONArray array) {
        List<String> out = new ArrayList<>();
        if (array == null) return out;
        for (int i = 0; i < array.length(); i++) {
            String value = array.optString(i, "").trim();
            if (!value.isEmpty()) out.add(value);
        }
        return out;
    }
}
