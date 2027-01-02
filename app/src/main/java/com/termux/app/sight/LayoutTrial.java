package com.termux.app.sight;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.place.PlaceOrientation;
import com.termux.app.place.layout.KindLayout;
import com.termux.app.place.layout.LayoutFields;
import com.termux.app.place.layout.LayoutKind;
import com.termux.app.place.layout.LayoutStore;
import com.termux.app.place.layout.Layouts;
import com.termux.app.place.layout.LayoutsJson;
import com.termux.app.settings.DockLayoutSettingsAdapter;
import com.termux.app.settings.LauncherSettings;
import com.termux.app.settings.LauncherSettingsAdapters;
import com.termux.app.settings.LayoutCommand;
import com.termux.shared.termux.settings.registry.SettingsFile;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * {@code launcherctl layout picture}: a place as it would be with a layout that is not put on. The layout is said as the commands
 * that put one on take it: a document of {@code layout get}, or lines of {@code config export}. Nothing is stored; the launcher
 * wears it only while the picture is made ({@link PlaceSight.Trial}).
 */
public final class LayoutTrial implements PlaceSight.Trial {
    private static final String NOT_DRAWN = " can't be drawn ahead of time. A picture shows a layout of layout get, and the Dock's rows and buttons (bar.home.row.1, bar.button.NAME …).";
    private static final String GRID_NOT_DRAWN = "Another grid of Home can't be drawn ahead of time: leave widget_columns and widget_rows as launcherctl layout get home prints them.";

    @NonNull private final DockLayoutStore dock;
    @NonNull private final LayoutStore pages;
    /** Null where the proposal leaves them as they are. */
    @Nullable private DockLayouts rows;
    @Nullable private Layouts layouts;

    private LayoutTrial(@NonNull Context app) {
        dock = DockLayoutStore.shared(app);
        pages = LayoutStore.shared(app);
    }

    /** It cannot be drawn, in words for who asks. */
    public static final class Unfit extends Exception {
        Unfit(@NonNull String why) {
            super(why);
        }
    }

    /** What the texts of {@code files} propose, all of it together. */
    @NonNull
    @WorkerThread
    public static LayoutTrial of(@NonNull Context app, @NonNull SightPlace place, @Nullable JSONArray files) throws Unfit {
        LayoutTrial with = new LayoutTrial(app);
        for (int i = 0; files != null && i < files.length(); i++) with.read(app, place, files.optString(i));
        if (with.rows == null && with.layouts == null) throw new Unfit("There is nothing in the file to draw");
        return with;
    }

    private void read(@NonNull Context app, @NonNull SightPlace place, @NonNull String text) throws Unfit {
        if (text.trim().startsWith("{")) readDocument(place.kind == SightPlace.Kind.HOME ? LayoutKind.HOME : LayoutKind.TERMINAL, text);
        else readLines(app, LauncherSettings.registry(app, LauncherSettingsAdapters::forDevice), text);
    }

    /** {@code ofPlace}: what it is where the document does not say. */
    private void readDocument(@NonNull LayoutKind ofPlace, @NonNull String text) throws Unfit {
        try {
            JSONObject said = new JSONObject(text);
            String name = said.optString("kind", ofPlace.key), document = String.valueOf(LayoutCommand.document(name, said));
            String refused = LayoutCommand.refusal(name, document);
            if (refused != null) throw new Unfit(refused);
            layouts = LayoutCommand.with(layouts == null ? pages.current() : layouts, name, document);
            if (!sameGrid(pages.current().kind(LayoutKind.HOME), layouts.kind(LayoutKind.HOME))) throw new Unfit(GRID_NOT_DRAWN);
        } catch (JSONException e) {
            throw new Unfit("Not a layout document: " + e.getMessage());
        }
    }

    /** The widgets are moved to fit another grid, and that is kept: none is tried on. */
    private static boolean sameGrid(@NonNull KindLayout now, @NonNull KindLayout tried) {
        for (PlaceOrientation way : PlaceOrientation.values()) for (String size : new String[] {LayoutsJson.WIDGET_COLUMNS, LayoutsJson.WIDGET_ROWS}) {
            if (!LayoutFields.sameValue(now.orientation(way).get(size), tried.orientation(way).get(size))) return false;
        }
        return true;
    }

    /** All the lines of a setup may be in it, with only the ones to draw changed. */
    private void readLines(@NonNull Context app, @NonNull SettingsRegistry registry, @NonNull String text) throws Unfit {
        SettingsFile.Result read = SettingsFile.check(text, registry);
        if (!read.errors.isEmpty()) throw new Unfit(String.join("\n", read.errors));
        Map<String, String> lines = new LinkedHashMap<>();
        TreeSet<String> others = new TreeSet<>();
        Map<String, String> exported = new HashMap<>();
        for (SettingsRegistry.Entry each : registry.exportedForFile()) exported.put(each.declaration.id, each.value);
        for (SettingsFile.Assignment each : read.assignments) {
            if (DockLayoutSettingsAdapter.claims(each.id)) lines.put(each.id, each.value);
            // A surface on Global is exported as follow, and read as the number it has from there.
            else if (!each.value.equals(registry.get(each.id)) && !each.value.equals(exported.get(each.id))) others.add(each.id);
        }
        if (!others.isEmpty()) throw new Unfit(String.join(", ", others) + NOT_DRAWN);
        if (lines.isEmpty()) return;
        try {
            rows = new DockLayoutSettingsAdapter(dock).with(lines);
        } catch (DockLayoutStore.Refused e) {
            throw new Unfit(String.valueOf(e.getMessage()));
        }
        loadIcons(LauncherAppDataProvider.getInstance(app), rows);
    }

    /** An app the Dock did not have yet has no icon loaded, and a picture waits for none. */
    private static void loadIcons(@NonNull LauncherAppDataProvider apps, @NonNull DockLayouts rows) throws Unfit {
        apps.getAllAppsBlocking();
        TreeSet<String> none = new TreeSet<>();
        for (DockLayoutKind kind : DockLayoutKind.values()) for (DockRow row : rows.of(kind).rows()) for (List<DockItem> page : row.pages()) {
            for (DockItem item : page) {
                DockAct tap = item.isBlock() ? null : item.button().tap();
                if (tap == null || tap.kind() != DockAct.Kind.APP) continue;
                LauncherAppEntry entry = apps.find(tap.packageName(), tap.activity());
                if (entry == null) none.add(tap.packageName());
                else apps.icons().artwork(entry);
            }
        }
        if (!none.isEmpty()) throw new Unfit("Not installed: " + String.join(", ", none));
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
