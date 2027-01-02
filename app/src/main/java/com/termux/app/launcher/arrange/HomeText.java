package com.termux.app.launcher.arrange;

import android.content.Context;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.AppIds;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.launcher.widget.HomeArrangement;
import com.termux.app.launcher.widget.HomeDesk;
import com.termux.app.launcher.widget.HomeFolderPolicy;
import com.termux.app.launcher.widget.LauncherWidgetRecord;
import com.termux.app.launcher.widget.WidgetCellRect;
import com.termux.app.launcher.widget.WidgetGridPlacementPolicy;
import com.termux.app.launcher.widget.WidgetProviderItem;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetKind;
import com.termux.app.launcher.widget.builtin.WidgetOptions;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Home and the pinned apps as {@code launcherctl home} writes and reads them: each page with its items, each item with its id,
 * what it is and the cells it takes. Main thread, as Home is.
 */
final class HomeText {
    private static final String APP = "app", FOLDER = "folder", SHORTCUT = "shortcut", WIDGET = "widget", APP_WIDGET = "app_widget";
    private static final List<String> KINDS = Arrays.asList(APP, FOLDER, SHORTCUT, WIDGET, APP_WIDGET);
    private static final Set<String> TOP = new HashSet<>(Arrays.asList("ok", "locked", "grid", "pages", "pinned"));
    /** A file with more wrong in it is told the first of it. */
    private static final int SAID_MOST = 12;

    /** What a file asks for: null for what it leaves as it is. */
    static final class Asked {
        @Nullable HomeArrangement home;
        @Nullable List<PinnedItem> pinned;
        /** What can't be done, each with where it stands in the file. With one of them nothing of it is done. */
        @NonNull final List<String> refused = new ArrayList<>();

        @NonNull
        String why() {
            List<String> said = refused.subList(0, Math.min(SAID_MOST, refused.size()));
            return String.join("\n", said) + (said.size() < refused.size() ? "\nand " + (refused.size() - said.size()) + " more" : "");
        }
    }

    @NonNull private final Context context;
    @NonNull private final HomeDesk desk;
    @NonNull private final AppIds apps;

    HomeText(@NonNull Context context, @NonNull HomeDesk desk, @NonNull AppIds apps) {
        this.context = context;
        this.desk = desk;
        this.apps = apps;
    }

    // ---- writing ----

    @NonNull
    JSONObject of(@NonNull HomeArrangement home, @NonNull List<PinnedItem> pinned, boolean locked) throws JSONException {
        JSONArray pages = new JSONArray();
        for (HomeArrangement.Page page : home.pages) {
            JSONArray items = new JSONArray();
            for (LauncherWidgetRecord item : page.items) items.put(of(item));
            pages.put(new JSONObject().put("id", page.id).putOpt("name", page.name).put("items", items));
        }
        JSONArray pins = new JSONArray();
        for (PinnedItem pin : pinned) {
            if (pin instanceof PinnedAppItem) pins.put(apps.of(((PinnedAppItem) pin).appRef));
            if (!(pin instanceof PinnedFolderItem)) continue;
            PinnedFolderItem folder = (PinnedFolderItem) pin;
            JSONArray in = new JSONArray();
            for (PinnedAppItem app : folder.apps) in.put(apps.of(app.appRef));
            pins.put(new JSONObject().put("id", folder.id).put(FOLDER, folder.title).put("apps", in));
        }
        return new JSONObject().put("ok", true).put("locked", locked)
            .put("grid", new JSONObject().put("columns", home.grid.columns).put("rows", home.grid.rows)).put("pages", pages).put("pinned", pins);
    }

    /** The pages of {@code home} without what is on them. */
    @NonNull
    static JSONArray pages(@NonNull HomeArrangement home) throws JSONException {
        JSONArray pages = new JSONArray();
        for (HomeArrangement.Page page : home.pages) pages.put(new JSONObject().put("id", page.id).putOpt("name", page.name));
        return pages;
    }

    @NonNull
    private JSONObject of(@NonNull LauncherWidgetRecord item) throws JSONException {
        JSONObject out = new JSONObject().put("id", item.appWidgetId);
        switch (item.kind) {
            case APP:
                out.put(APP, apps.of(item.appRef())).put("label", item.appLabel());
                break;
            case FOLDER:
                JSONArray in = new JSONArray();
                for (LauncherWidgetRecord.FolderApp app : item.folderApps()) in.put(apps.of(app.app()));
                out.put(FOLDER, item.folderName()).put("apps", in);
                break;
            case SHORTCUT:
                out.put(SHORTCUT, item.appLabel()).put("of", item.provider.getPackageName());
                break;
            case BUILTIN:
                BuiltinWidgetKind kind = BuiltinWidgetKind.fromId(item.builtinKind);
                out.put(WIDGET, kind == null ? item.builtinKind : kind.id);
                if (kind != null) out.put("options", WidgetOptions.held(kind, desk.settingsOf(item), item.sizeOptions()));
                break;
            default:
                out.put(APP_WIDGET, item.provider.flattenToShortString()).put("label", desk.nameOf(item));
        }
        out.put("column", item.cell.left).put("row", item.cell.top);
        return isWidget(item) ? out.put("columns", item.cell.columnSpan()).put("rows", item.cell.rowSpan()) : out;
    }

    /** The own widgets that can be put on Home, with what can be set on each. */
    @NonNull
    JSONObject widgets(@NonNull HomeArrangement home) throws JSONException {
        JSONArray widgets = new JSONArray();
        for (WidgetProviderItem each : desk.ownWidgets()) {
            BuiltinWidgetKind kind = BuiltinWidgetKind.fromId(each.builtinKind);
            LauncherWidgetRecord one = LauncherWidgetRecord.builtin(desk.freeKey(), each.builtinKind, new WidgetCellRect(0, 0, 1, 1), 0, null);
            widgets.put(new JSONObject().put(WIDGET, each.builtinKind).put("label", each.label).put("for", each.description)
                .put("columns", Math.min(each.columnSpan, home.grid.columns)).put("rows", Math.min(each.rowSpan, home.grid.rows))
                .put("least", new JSONObject().put("columns", each.minimumColumnSpan).put("rows", each.minimumRowSpan))
                .put("options", WidgetOptions.offered(context, kind, desk.settingsOf(one))));
        }
        return new JSONObject().put("ok", true).put("grid", new JSONObject().put("columns", home.grid.columns).put("rows", home.grid.rows)).put("widgets", widgets);
    }

    private static boolean isWidget(@NonNull LauncherWidgetRecord item) {
        return item.isBuiltin() || item.hasPlatformId();
    }

    // ---- reading ----

    /** One item of a file: what it is, and where it is to stand; a place of -1 is for Home to find. */
    private static final class Placed {
        final String at;
        LauncherWidgetRecord item;
        int column = -1, row = -1, columns = 1, rows = 1;

        Placed(@NonNull String at) {
            this.at = at;
        }
    }

    @NonNull
    Asked read(@NonNull JSONObject said, @NonNull HomeArrangement now, @NonNull List<PinnedItem> pinned) {
        Asked asked = new Asked();
        for (Iterator<String> keys = said.keys(); keys.hasNext(); ) {
            String key = keys.next();
            if (!TOP.contains(key)) asked.refused.add(key + " is not known here; a file holds pages and pinned");
        }
        JSONObject grid = said.optJSONObject("grid");
        if (grid != null && (grid.optInt("columns", now.grid.columns) != now.grid.columns || grid.optInt("rows", now.grid.rows) != now.grid.rows)) {
            asked.refused.add("grid: Home has " + now.grid.columns + " columns and " + now.grid.rows + " rows now. Those are set in the layout of Home (launcherctl layout set home FILE)");
        }
        if (has(said, "pages")) asked.home = pages(said.optJSONArray("pages"), now, asked.refused);
        if (has(said, "pinned")) asked.pinned = pins(said.optJSONArray("pinned"), pinned, asked.refused);
        if (!has(said, "pages") && !has(said, "pinned")) asked.refused.add("the file holds neither pages nor pinned, as home get prints them");
        return asked;
    }

    private static boolean has(@NonNull JSONObject of, @NonNull String key) {
        return of.has(key) && !of.isNull(key);
    }

    @Nullable
    private HomeArrangement pages(@Nullable JSONArray said, @NonNull HomeArrangement now, @NonNull List<String> refused) {
        if (said == null || said.length() == 0) {
            refused.add("pages is a list with one page at least");
            return null;
        }
        Map<Integer, LauncherWidgetRecord> standing = now.items();
        Map<Integer, Integer> pageAt = new LinkedHashMap<>();
        for (int i = 0; i < now.pages.size(); i++) pageAt.put(now.pages.get(i).id, i);
        Set<Integer> usedPages = new HashSet<>(), usedItems = new HashSet<>();
        int[] fresh = {Math.min(desk.freeKey(), standing.keySet().stream().mapToInt(key -> key).min().orElse(0) - 1)};
        List<HomeArrangement.Page> pages = new ArrayList<>();
        for (int i = 0; i < said.length(); i++) {
            String at = "page " + (i + 1);
            JSONObject page = said.optJSONObject(i);
            JSONArray items = page == null ? null : page.optJSONArray("items");
            if (items == null) {
                refused.add(at + ": a page is {\"id\": …, \"items\": […]}; a new one has no id");
                continue;
            }
            // One that Home no longer has is made again, so that what was printed once can be set again.
            int id = Math.max(0, page.optInt("id"));
            if (id != 0 && !usedPages.add(id)) refused.add(at + ": page " + id + " is in the file twice");
            List<Placed> read = new ArrayList<>();
            for (int j = 0; j < items.length(); j++) {
                Placed each = item(at + ", item " + (j + 1), items.optJSONObject(j), id == 0 ? -1 : pageAt.getOrDefault(id, -1), standing, usedItems, fresh, refused);
                if (each != null) read.add(each);
            }
            HomeArrangement.Page stood = pageAt.containsKey(id) ? now.pages.get(pageAt.get(id)) : null;
            String name = page.has("name") ? page.optString("name").trim() : stood == null || stood.name == null ? "" : stood.name;
            pages.add(new HomeArrangement.Page(id, name.isEmpty() || page.isNull("name") && page.has("name") ? null : name, placed(at, read, now, refused)));
        }
        return refused.isEmpty() ? new HomeArrangement(now.grid, pages) : null;
    }

    /** {@code items} on their cells: first those that say where, then the others where there is room. */
    @NonNull
    private List<LauncherWidgetRecord> placed(@NonNull String at, @NonNull List<Placed> items, @NonNull HomeArrangement now, @NonNull List<String> refused) {
        Map<LauncherWidgetRecord, Placed> placed = new LinkedHashMap<>();
        for (Placed each : items) {
            if (each.column < 0) continue;
            if (each.column + each.columns > now.grid.columns || each.row + each.rows > now.grid.rows) {
                refused.add(each.at + ": does not fit: Home has " + now.grid.columns + " columns and " + now.grid.rows + " rows, counted from 0");
                continue;
            }
            WidgetCellRect cell = new WidgetCellRect(each.column, each.row, each.column + each.columns, each.row + each.rows);
            Placed other = null;
            for (Map.Entry<LauncherWidgetRecord, Placed> there : placed.entrySet()) {
                WidgetCellRect taken = there.getKey().cell;
                if (taken.left < cell.right && cell.left < taken.right && taken.top < cell.bottom && cell.top < taken.bottom) other = there.getValue();
            }
            if (other != null) refused.add(each.at + ": stands on the same cells as " + other.at);
            else placed.put(each.item.withCell(cell), each);
        }
        List<LauncherWidgetRecord> out = new ArrayList<>(placed.keySet());
        for (Placed each : items) {
            if (each.column >= 0) continue;
            WidgetCellRect free = WidgetGridPlacementPolicy.findPlacement(now.grid, out, each.columns, each.rows).rect;
            if (free == null) refused.add(each.at + ": " + at + " has no room for " + each.columns + " × " + each.rows + " cells");
            else out.add(each.item.withCell(free));
        }
        return out;
    }

    /** {@code page}: the number of the page it is on, as Home stands; -1 for a new one. */
    @Nullable
    private Placed item(@NonNull String at, @Nullable JSONObject said, int page, @NonNull Map<Integer, LauncherWidgetRecord> standing, @NonNull Set<Integer> used,
                      @NonNull int[] fresh, @NonNull List<String> refused) {
        if (said == null) {
            refused.add(at + ": is not an object");
            return null;
        }
        // One whose id is gone is a new one, if it says what it is.
        LauncherWidgetRecord was = has(said, "id") ? standing.get(said.optInt("id", 0)) : null;
        if (was != null && !used.add(was.appWidgetId)) refused.add(at + ": " + was.appWidgetId + " is in the file twice");
        String kind = null;
        for (String each : KINDS) {
            if (!has(said, each)) continue;
            if (kind != null) {
                refused.add(at + ": is both " + kind + " and " + each);
                return null;
            }
            kind = each;
        }
        if (kind == null && was != null) kind = kindOf(was);
        if (kind == null) {
            refused.add(at + (has(said, "id") ? ": nothing on Home has the id " + said.opt("id") + ", and" : ":") + " a new item says what it is: app, folder with its apps, or widget");
            return null;
        }
        Placed set = new Placed(at);
        int problems = refused.size();
        int key = was != null ? was.appWidgetId : fresh[0]--;
        switch (kind) {
            case APP:
                set.item = app(at, key, said, was, refused);
                break;
            case FOLDER:
                set.item = folder(at, key, said, was, refused);
                break;
            case WIDGET:
                set.item = widget(at, key, said, was, refused);
                break;
            default:
                // Another app's: nobody but the user can put one on Home.
                if (was != null && kind.equals(kindOf(was))) set.item = was;
                else refused.add(at + ": only the user can add " + (kind.equals(APP_WIDGET) ? "a widget of another app, in Home's own menu: hold an empty place there"
                    : "a shortcut, from the app it belongs to") + (has(said, "id") ? ". One that was there is brought back by launcherctl state restore" : ""));
        }
        for (Iterator<String> keys = said.keys(); keys.hasNext(); ) {
            String name = keys.next();
            if (!knows(kind, name)) refused.add(at + ": " + name + " is not known for " + (kind.equals(APP) ? "an " : "a ") + kind.replace('_', ' '));
        }
        if (set.item == null || refused.size() > problems) return null;
        return place(set, said, was, page, refused) ? set : null;
    }

    private static boolean knows(@NonNull String kind, @NonNull String name) {
        if (name.equals("id") || name.equals(kind) || name.equals("column") || name.equals("row") || name.equals("columns") || name.equals("rows")) return true;
        switch (kind) {
            case FOLDER: return name.equals("apps");
            case WIDGET: return name.equals("options");
            case SHORTCUT: return name.equals("of");
            default: return name.equals("label");
        }
    }

    @NonNull
    private static String kindOf(@NonNull LauncherWidgetRecord item) {
        switch (item.kind) {
            case APP: return APP;
            case FOLDER: return FOLDER;
            case SHORTCUT: return SHORTCUT;
            case BUILTIN: return WIDGET;
            default: return APP_WIDGET;
        }
    }

    /** Takes over where {@code set} is to stand, and how large; what it does not say stays as it was. */
    private boolean place(@NonNull Placed set, @NonNull JSONObject said, @Nullable LauncherWidgetRecord was, int page, @NonNull List<String> refused) {
        int problems = refused.size();
        int columns = number(set.at, said, "columns", 1, refused), rows = number(set.at, said, "rows", 1, refused);
        set.column = number(set.at, said, "column", 0, refused);
        set.row = number(set.at, said, "row", 0, refused);
        if (refused.size() > problems) return false;
        if (set.column < 0 != set.row < 0) {
            refused.add(set.at + ": column and row go together");
            return false;
        }
        set.columns = columns > 0 ? columns : set.item.cell.columnSpan();
        set.rows = rows > 0 ? rows : set.item.cell.rowSpan();
        if (!isWidget(set.item)) {
            if (set.columns != 1 || set.rows != 1) refused.add(set.at + ": takes one cell");
        } else {
            String no = desk.refusesSize(set.item, set.columns, set.rows);
            if (no != null) refused.add(set.at + ": " + no);
        }
        // Without a place it stays where it is, if it is on this page.
        if (set.column < 0 && was != null && was.page == page) {
            set.column = was.cell.left;
            set.row = was.cell.top;
        }
        return refused.size() == problems;
    }

    /** -1 where {@code said} has none. */
    private static int number(@NonNull String at, @NonNull JSONObject said, @NonNull String name, int least, @NonNull List<String> refused) {
        if (!has(said, name)) return -1;
        double number = said.optDouble(name, -1);
        if (number == Math.rint(number) && number >= least && number < 1000) return (int) number;
        refused.add(at + ": " + name + " is a whole number from " + least + ", not " + said.opt(name));
        return -1;
    }

    @Nullable
    private LauncherWidgetRecord app(@NonNull String at, int key, @NonNull JSONObject said, @Nullable LauncherWidgetRecord was, @NonNull List<String> refused) {
        String id = has(said, APP) ? said.optString(APP) : null;
        if (was != null && was.isApp() && (id == null || id.equals(apps.of(was.appRef())))) return was;
        LauncherAppEntry app = id == null ? null : found(at, id, refused);
        if (app == null) return null;
        Bundle options = new Bundle();
        options.putString(LauncherWidgetRecord.APP_LABEL, app.label);
        return LauncherWidgetRecord.app(key, app.appRef, ONE, 0, options);
    }

    @Nullable
    private LauncherAppEntry found(@NonNull String at, @NonNull String id, @NonNull List<String> refused) {
        LauncherAppEntry app = apps.find(id);
        if (app == null) refused.add(at + ": no app goes by " + id + "; launcherctl apps lists them");
        return app;
    }

    private static final WidgetCellRect ONE = new WidgetCellRect(0, 0, 1, 1);

    @Nullable
    private LauncherWidgetRecord folder(@NonNull String at, int key, @NonNull JSONObject said, @Nullable LauncherWidgetRecord was, @NonNull List<String> refused) {
        boolean stood = was != null && was.isFolder();
        String name = HomeFolderPolicy.name(has(said, FOLDER) ? said.optString(FOLDER) : null, stood ? was.folderName() : "");
        if (name.isEmpty()) refused.add(at + ": a folder has a name");
        Map<String, LauncherWidgetRecord.FolderApp> held = new LinkedHashMap<>();
        if (stood) for (LauncherWidgetRecord.FolderApp app : was.folderApps()) held.put(apps.of(app.app()), app);
        List<LauncherWidgetRecord.FolderApp> in = new ArrayList<>();
        if (stood && !has(said, "apps")) in.addAll(was.folderApps());
        else for (String id : members(at, said, Math.max(HomeFolderPolicy.MAX_APPS, held.size()), refused)) {
            LauncherWidgetRecord.FolderApp there = held.get(id);
            LauncherAppEntry app = there == null ? found(at, id, refused) : null;
            if (there != null) in.add(there);
            else if (app != null) in.add(new LauncherWidgetRecord.FolderApp(app.appRef, app.label));
        }
        if (name.isEmpty() || in.isEmpty()) return null;
        return stood ? was.withFolder(name, in) : LauncherWidgetRecord.folder(key, name, in, ONE, 0);
    }

    /** The apps a folder of {@code said} is to hold, each once. */
    @NonNull
    private static Set<String> members(@NonNull String at, @NonNull JSONObject said, int most, @NonNull List<String> refused) {
        JSONArray ids = said.optJSONArray("apps");
        Set<String> members = new LinkedHashSet<>();
        for (int i = 0; ids != null && i < ids.length(); i++) {
            if (!members.add(ids.optString(i))) refused.add(at + ": " + ids.optString(i) + " is in the folder twice");
        }
        if (members.size() < 2) refused.add(at + ": a folder holds two apps at least");
        if (members.size() > most) refused.add(at + ": a folder holds " + most + " apps at most");
        return members;
    }

    @Nullable
    private LauncherWidgetRecord widget(@NonNull String at, int key, @NonNull JSONObject said, @Nullable LauncherWidgetRecord was, @NonNull List<String> refused) {
        String id = has(said, WIDGET) ? said.optString(WIDGET) : null;
        BuiltinWidgetKind stood = was == null ? null : BuiltinWidgetKind.fromId(was.builtinKind);
        boolean same = was != null && was.isBuiltin() && (id == null || id.equals(was.builtinKind) || stood != null && id.equals(stood.id));
        LauncherWidgetRecord item = same ? was : null;
        List<String> ids = new ArrayList<>();
        for (WidgetProviderItem each : same ? java.util.Collections.<WidgetProviderItem>emptyList() : desk.ownWidgets()) {
            ids.add(each.builtinKind);
            if (!each.builtinKind.equals(id)) continue;
            // As large as the picker offers it.
            item = LauncherWidgetRecord.builtin(key, id, new WidgetCellRect(0, 0, each.columnSpan, each.rowSpan), 0, desk.holdsAtFirst(id));
        }
        if (item == null) {
            refused.add(at + ": there is no widget " + id + "; those of the launcher are " + String.join(", ", ids) + " (launcherctl home widgets)");
            return null;
        }
        if (!has(said, "options")) return item;
        JSONObject options = said.optJSONObject("options");
        if (options == null) {
            refused.add(at + ": options is an object");
            return null;
        }
        List<String> no = new ArrayList<>();
        Bundle settings;
        try {
            settings = WidgetOptions.with(context, BuiltinWidgetKind.fromId(item.builtinKind), desk.settingsOf(item), item.sizeOptions(), options, no);
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
        for (String each : no) refused.add(at + ": " + each);
        return item.withSizeOptions(settings);
    }

    // ---- the pinned apps ----

    @NonNull
    private List<PinnedItem> pins(@Nullable JSONArray said, @NonNull List<PinnedItem> now, @NonNull List<String> refused) {
        List<PinnedItem> pins = new ArrayList<>();
        if (said == null) {
            refused.add("pinned is a list of apps and folders");
            return pins;
        }
        Map<String, PinnedAppItem> held = new LinkedHashMap<>();
        Map<String, PinnedFolderItem> folders = new LinkedHashMap<>();
        for (PinnedItem pin : now) {
            if (pin instanceof PinnedAppItem) held.put(apps.of(((PinnedAppItem) pin).appRef), (PinnedAppItem) pin);
            if (pin instanceof PinnedFolderItem) folders.put(((PinnedFolderItem) pin).id, (PinnedFolderItem) pin);
        }
        Set<String> used = new HashSet<>();
        for (int i = 0; i < said.length(); i++) {
            String at = "pinned, item " + (i + 1);
            JSONObject each = said.optJSONObject(i);
            if (each != null && (has(each, FOLDER) || has(each, "id"))) {
                PinnedFolderItem folder = pinnedFolder(at, each, folders, used, refused);
                if (folder != null) pins.add(folder);
                continue;
            }
            String id = each != null ? each.optString(APP) : said.optString(i);
            if (!used.add(APP + id)) {
                refused.add(at + ": " + id + " is pinned twice");
                continue;
            }
            PinnedAppItem app = pinnedApp(at, id, held, refused);
            if (app != null) pins.add(app);
        }
        return pins;
    }

    @Nullable
    private PinnedAppItem pinnedApp(@NonNull String at, @NonNull String id, @NonNull Map<String, PinnedAppItem> held, @NonNull List<String> refused) {
        PinnedAppItem there = held.get(id);
        if (there != null) return there;
        LauncherAppEntry app = found(at, id, refused);
        return app == null ? null : new PinnedAppItem(app.appRef.copy());
    }

    @Nullable
    private PinnedFolderItem pinnedFolder(@NonNull String at, @NonNull JSONObject said, @NonNull Map<String, PinnedFolderItem> folders, @NonNull Set<String> used,
                                          @NonNull List<String> refused) {
        PinnedFolderItem was = null;
        if (has(said, "id")) {
            was = folders.get(said.optString("id"));
            if (was != null && !used.add(was.id)) refused.add(at + ": the folder " + was.id + " is in the file twice");
        }
        String name = HomeFolderPolicy.name(has(said, FOLDER) ? said.optString(FOLDER) : null, was == null ? "" : was.title);
        if (name.isEmpty()) refused.add(at + ": a folder has a name");
        PinnedFolderItem folder = was == null ? new PinnedFolderItem(UUID.randomUUID().toString(), name) : was.emptyCopy(was.id);
        folder.title = name;
        // Nothing but the Dock has one that is made here, so it goes with its pin.
        if (was == null) folder.dockOnly = true;
        Map<String, PinnedAppItem> held = new LinkedHashMap<>();
        if (was != null) for (PinnedAppItem app : was.apps) held.put(apps.of(app.appRef), app);
        if (was != null && !has(said, "apps")) folder.apps.addAll(was.apps);
        else for (String id : members(at, said, PinnedFolderItem.MAX_APPS, refused)) {
            PinnedAppItem app = pinnedApp(at, id, held, refused);
            if (app != null) folder.apps.add(app);
        }
        return folder;
    }
}
