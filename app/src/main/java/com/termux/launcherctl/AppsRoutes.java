package com.termux.launcherctl;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.LauncherAppEntry;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** {@code GET /v1/apps}, {@code launcherctl apps}: the apps the drawer lists, each with what opens it. */
final class AppsRoutes {

    private AppsRoutes() {}

    /** One line per app: {@code label TAB id}, the id what {@code launcherctl launch} takes. */
    @NonNull
    static String text(@NonNull List<LauncherAppEntry> apps, @Nullable String query) {
        StringBuilder out = new StringBuilder();
        Map<String, Integer> packages = packages(apps);
        for (LauncherAppEntry app : matching(apps, query)) {
            out.append(LinuxAppsRoutes.oneLine(app.label)).append('\t').append(id(app, packages)).append('\n');
        }
        return out.toString();
    }

    @NonNull
    static JSONObject json(@NonNull List<LauncherAppEntry> apps, @Nullable String query) throws JSONException {
        JSONArray out = new JSONArray();
        Map<String, Integer> packages = packages(apps);
        for (LauncherAppEntry app : matching(apps, query)) {
            out.put(new JSONObject().put("label", app.label)
                .put("id", id(app, packages))
                .put("packageName", app.appRef.packageName)
                .put("activityName", app.appRef.activityName)
                .put("clonedProfile", app.appRef.clonedProfile));
        }
        return new JSONObject().put("ok", true).put("apps", out);
    }

    /** The apps with every word of {@code query} in their name or package; all of them for none. */
    @NonNull
    private static List<LauncherAppEntry> matching(@NonNull List<LauncherAppEntry> apps, @Nullable String query) {
        String asked = query == null ? "" : query.trim().toLowerCase(Locale.US);
        if (asked.isEmpty()) return apps;
        List<LauncherAppEntry> out = new ArrayList<>();
        for (LauncherAppEntry app : apps) {
            boolean all = true;
            for (String word : asked.split("\\s+")) {
                all &= app.labelLower.contains(word) || app.packageLower.contains(word);
            }
            if (all) out.add(app);
        }
        return out;
    }

    @NonNull
    private static Map<String, Integer> packages(@NonNull List<LauncherAppEntry> apps) {
        Map<String, Integer> count = new HashMap<>();
        for (LauncherAppEntry app : apps) count.merge(app.packageLower, 1, Integer::sum);
        return count;
    }

    /** Its package, or its whole id where another app has the same one: a clone, a second icon, a Linux app. */
    @NonNull
    private static String id(@NonNull LauncherAppEntry app, @NonNull Map<String, Integer> packages) {
        Integer sharing = packages.get(app.packageLower);
        return sharing != null && sharing > 1 ? app.appRef.stableId() : app.appRef.packageName;
    }
}
