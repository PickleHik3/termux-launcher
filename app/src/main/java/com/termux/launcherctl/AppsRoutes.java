package com.termux.launcherctl;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.AppIds;
import com.termux.app.launcher.model.LauncherAppEntry;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** {@code GET /v1/apps}, {@code launcherctl apps}: the apps the drawer lists, each with what opens it. */
final class AppsRoutes {

    private AppsRoutes() {}

    /** One line per app: {@code label TAB id}, the id what {@code launcherctl launch} takes. */
    @NonNull
    static String text(@NonNull List<LauncherAppEntry> apps, @Nullable String query) {
        StringBuilder out = new StringBuilder();
        AppIds ids = new AppIds(apps);
        for (LauncherAppEntry app : matching(apps, query)) {
            out.append(LinuxAppsRoutes.oneLine(app.label)).append('\t').append(ids.of(app.appRef)).append('\n');
        }
        return out.toString();
    }

    @NonNull
    static JSONObject json(@NonNull List<LauncherAppEntry> apps, @Nullable String query) throws JSONException {
        JSONArray out = new JSONArray();
        AppIds ids = new AppIds(apps);
        for (LauncherAppEntry app : matching(apps, query)) {
            out.put(new JSONObject().put("label", app.label)
                .put("id", ids.of(app.appRef))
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
}
