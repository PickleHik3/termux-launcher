package com.termux.launcherctl;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.place.layout.LayoutKind;
import com.termux.app.place.layout.LayoutStore;
import com.termux.app.place.layout.Layouts;
import com.termux.app.place.layout.LayoutsJson;
import com.termux.app.settings.DockLayoutSettingsAdapter;
import com.termux.app.settings.LauncherSettings;
import com.termux.app.settings.LauncherSettingsAdapters;
import com.termux.app.settings.LayoutCommand;
import com.termux.app.sight.PlaceSight;
import com.termux.app.sight.SightPlace;
import com.termux.shared.termux.settings.registry.SettingsFile;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;

/**
 * {@code launcherctl layout picture}: a place as it would be with a layout that is not put on. The layout is said as the commands
 * that put one on take it: a document of {@code layout get}, or lines of {@code config export}. Nothing is stored; the launcher
 * wears it only while the picture is made ({@link PlaceSight.Trial}).
 */
final class LayoutPicture implements PlaceSight.Trial {
    private static final String NOT_DRAWN = " can't be drawn ahead of time. A picture shows a layout of layout get, and the Dock's rows and buttons (bar.home.row.1, bar.button.NAME …).";

    @NonNull private final DockLayoutStore dock;
    @NonNull private final LayoutStore pages;
    /** Null where the proposal leaves them as they are. */
    @Nullable private DockLayouts rows;
    @Nullable private Layouts layouts;

    private LayoutPicture(@NonNull Context app) {
        dock = DockLayoutStore.shared(app);
        pages = LayoutStore.shared(app);
    }

    /** It cannot be drawn, in words for who asks. */
    private static final class Unfit extends Exception {
        Unfit(@NonNull String why) {
            super(why);
        }
    }

    @NonNull
    @WorkerThread
    static JSONObject take(@NonNull Context app, @NonNull JSONObject asked) throws JSONException {
        SightPlace place = SightPlace.of(asked.optString("place"));
        if (place == null || place.kind == SightPlace.Kind.FRONT)
            return PaneRoutes.error(400, "bad_request", "No such place: a place is home, home:N, workspace, workspace:N or display");
        JSONArray files = asked.optJSONArray("files");
        LayoutPicture with = new LayoutPicture(app);
        try {
            for (int i = 0; files != null && i < files.length(); i++) with.read(app, place, files.optString(i));
            if (with.rows == null && with.layouts == null) throw new Unfit("There is nothing in the file to draw");
        } catch (Unfit e) {
            return PaneRoutes.error(400, "invalid_layout", String.valueOf(e.getMessage()));
        }
        return ScreenshotRoute.take(app, place, with, asked);
    }

    private void read(@NonNull Context app, @NonNull SightPlace place, @NonNull String text) throws Unfit {
        if (text.trim().startsWith("{")) readDocument(place.kind == SightPlace.Kind.HOME ? LayoutKind.HOME : LayoutKind.TERMINAL, text);
        else readLines(LauncherSettings.registry(app, LauncherSettingsAdapters::forDevice), text);
    }

    private void readDocument(@NonNull LayoutKind kind, @NonNull String text) throws Unfit {
        try {
            JSONObject document = LayoutCommand.document(kind.key, new JSONObject(text));
            if (document == null) throw new Unfit("The file is the layout of another place");
            String refused = LayoutsJson.validate(kind, document.toString());
            if (refused != null) throw new Unfit(refused);
            layouts = (layouts == null ? pages.current() : layouts).withKind(kind, LayoutsJson.parseKind(document.toString()));
        } catch (JSONException e) {
            throw new Unfit("Not a layout document: " + e.getMessage());
        }
    }

    /** All the lines of a setup may be in it, with only the ones to draw changed. */
    private void readLines(@NonNull SettingsRegistry registry, @NonNull String text) throws Unfit {
        SettingsFile.Result read = SettingsFile.check(text, registry);
        if (!read.errors.isEmpty()) throw new Unfit(String.join("\n", read.errors));
        Map<String, String> lines = new LinkedHashMap<>();
        TreeSet<String> others = new TreeSet<>();
        for (SettingsFile.Assignment each : read.assignments) {
            if (DockLayoutSettingsAdapter.claims(each.id)) lines.put(each.id, each.value);
            else if (!each.value.equals(registry.get(each.id))) others.add(each.id);
        }
        if (!others.isEmpty()) throw new Unfit(String.join(", ", others) + NOT_DRAWN);
        if (lines.isEmpty()) return;
        try {
            rows = new DockLayoutSettingsAdapter(dock).with(lines);
        } catch (DockLayoutStore.Refused e) {
            throw new Unfit(String.valueOf(e.getMessage()));
        }
    }

    @Override
    public void on() {
        if (layouts != null) pages.tryOn(layouts);
        if (rows != null) dock.tryOn(rows);
    }

    @Override
    public void off() {
        if (rows != null) dock.tryOn(null);
        if (layouts != null) pages.tryOn(null);
    }
}
