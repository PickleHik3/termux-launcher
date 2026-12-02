package com.termux.app.launcher.items;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedIconOverride;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * The one stored document: every item, what could not be read (kept, never shown), where it was
 * migrated from, and the old stores' document-level fields the items do not hold (Home's grid,
 * orientation shelves and pending add; the pin store's icon overrides), kept verbatim for the
 * mirror. Page order is not in it: it stays the wall's.
 *
 * <p>Stored as {@code {"schema": 1, "items": [...], "quarantine": [...], "migratedFrom": {...},
 * "home": {...}, "pins": {...}}}.</p>
 */
public final class ItemDocument {

    public static final int SCHEMA = 1;

    @NonNull public final List<LauncherItem> items;
    /** Entries that could not be read, as raw text, each with where it came from and why. */
    @NonNull public final List<String> quarantine;
    /** SHA-256 of the Home store's text the document was planned from. */
    @NonNull public final String homeHash;
    /** SHA-256 of the pin store's text the document was planned from. */
    @NonNull public final String pinsHash;
    /** Home's root fields other than its records and version (canonical JSON text by key). */
    @NonNull public final SortedMap<String, String> homeRoot;
    /** Home records on pages the wall no longer lists (canonical JSON), kept for the mirror. */
    @NonNull public final List<String> homeOrphans;
    /** The pin store's root fields other than its items and folders (canonical JSON by key). */
    @NonNull public final SortedMap<String, String> pinsRoot;

    public ItemDocument(@NonNull List<LauncherItem> items, @NonNull List<String> quarantine,
                        @NonNull String homeHash, @NonNull String pinsHash,
                        @NonNull Map<String, String> homeRoot, @NonNull List<String> homeOrphans,
                        @NonNull Map<String, String> pinsRoot) {
        this.items = Collections.unmodifiableList(new ArrayList<>(items));
        this.quarantine = Collections.unmodifiableList(new ArrayList<>(quarantine));
        this.homeHash = homeHash;
        this.pinsHash = pinsHash;
        this.homeRoot = Collections.unmodifiableSortedMap(new TreeMap<>(homeRoot));
        this.homeOrphans = Collections.unmodifiableList(new ArrayList<>(homeOrphans));
        this.pinsRoot = Collections.unmodifiableSortedMap(new TreeMap<>(pinsRoot));
    }

    /** The items as a snapshot, with the wall's page order. */
    @NonNull
    public ItemSnapshot snapshot(@NonNull List<Integer> pageOrder) {
        return ItemSnapshot.of(items, pageOrder);
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (this == o) return true;
        if (!(o instanceof ItemDocument)) return false;
        ItemDocument d = (ItemDocument) o;
        return items.equals(d.items) && quarantine.equals(d.quarantine)
            && homeHash.equals(d.homeHash) && pinsHash.equals(d.pinsHash)
            && homeRoot.equals(d.homeRoot) && homeOrphans.equals(d.homeOrphans)
            && pinsRoot.equals(d.pinsRoot);
    }

    @Override
    public int hashCode() {
        return Objects.hash(items, homeHash, pinsHash);
    }

    // ---- the stored form ---------------------------------------------------------------------------

    /** The document as stored. */
    @NonNull
    public String toJson() {
        try {
            JSONObject root = new JSONObject();
            root.put("schema", SCHEMA);
            JSONArray array = new JSONArray();
            for (LauncherItem item : items) array.put(itemToJson(item));
            root.put("items", array);
            root.put("quarantine", new JSONArray(quarantine));
            root.put("migratedFrom", new JSONObject().put("homeHash", homeHash)
                .put("pinsHash", pinsHash));
            JSONObject home = mapToJson(homeRoot);
            JSONArray orphans = new JSONArray();
            for (String orphan : homeOrphans) orphans.put(RawJson.parse(orphan));
            home.put("orphans", orphans);
            root.put("home", home);
            root.put("pins", mapToJson(pinsRoot));
            return RawJson.canonical(root);
        } catch (JSONException e) {
            throw new IllegalStateException("item document not encodable", e);
        }
    }

    /** A stored document; throws on a schema this build does not know or a malformed item. */
    @NonNull
    public static ItemDocument fromJson(@NonNull String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        if (root.optInt("schema", 0) != SCHEMA) throw new JSONException("unknown item schema");
        List<LauncherItem> items = new ArrayList<>();
        JSONArray array = root.getJSONArray("items");
        for (int i = 0; i < array.length(); i++) items.add(itemFromJson(array.getJSONObject(i)));
        List<String> quarantine = new ArrayList<>();
        JSONArray q = root.optJSONArray("quarantine");
        for (int i = 0; q != null && i < q.length(); i++) quarantine.add(q.getString(i));
        JSONObject from = root.getJSONObject("migratedFrom");
        JSONObject home = root.optJSONObject("home");
        List<String> orphans = new ArrayList<>();
        TreeMap<String, String> homeRoot = new TreeMap<>();
        if (home != null) {
            JSONArray o = home.optJSONArray("orphans");
            for (int i = 0; o != null && i < o.length(); i++) orphans.add(RawJson.canonical(o.get(i)));
            homeRoot.putAll(jsonToMap(home));
            homeRoot.remove("orphans");
        }
        return new ItemDocument(items, quarantine, from.getString("homeHash"),
            from.getString("pinsHash"), homeRoot, orphans, jsonToMap(root.optJSONObject("pins")));
    }

    @NonNull
    private static JSONObject itemToJson(@NonNull LauncherItem item) throws JSONException {
        JSONObject out = new JSONObject();
        out.put("id", item.id);
        out.put("kind", item.kind.name());
        out.put("place", placeToJson(item.place));
        AppRef app = item.app();
        if (app != null) {
            out.put("app", new JSONObject().put("package", app.packageName)
                .put("activity", app.activityName).put("user", app.userId)
                .put("serial", app.userSerialNumber).put("cloned", app.clonedProfile)
                .put("profileLabel", app.profileLabel));
        }
        out.put("profile", item.profileSerial);
        if (item.shortcut != null) {
            out.put("shortcut", new JSONObject().put("package", item.shortcut.packageName)
                .put("id", item.shortcut.shortcutId));
        }
        if (item.widget != null) {
            JSONObject widget = new JSONObject().put("appWidgetId", item.widget.appWidgetId)
                .put("provider", item.widget.provider).put("state", item.widget.state);
            if (item.widget.builtinKind != null) widget.put("builtin", item.widget.builtinKind);
            out.put("widget", widget);
        }
        if (item.title != null) out.put("title", item.title);
        if (item.options != null) out.put("options", RawJson.parse(item.options));
        JSONObject look = new JSONObject();
        LauncherItem.Look l = item.look;
        if (l.iconOverride != null) {
            look.put("iconOverride", new JSONObject().put("sourceType", l.iconOverride.sourceType)
                .put("iconPackPackage", l.iconOverride.iconPackPackage)
                .put("drawableName", l.iconOverride.drawableName)
                .put("displayLabel", l.iconOverride.displayLabel));
        }
        if (l.rows != null) look.put("rows", (int) l.rows);
        if (l.cols != null) look.put("cols", (int) l.cols);
        if (l.tintOverrideEnabled != null) look.put("tintOverrideEnabled", (boolean) l.tintOverrideEnabled);
        if (l.tintColor != null) look.put("tintColor", (int) l.tintColor);
        if (look.length() > 0) out.put("look", look);
        if (item.drawerAnchor != null) out.put("drawerAnchor", item.drawerAnchor);
        if (!item.extras.isEmpty()) out.put("extras", mapToJson(item.extras));
        out.put("version", item.version);
        return out;
    }

    @NonNull
    private static LauncherItem itemFromJson(@NonNull JSONObject in) throws JSONException {
        LauncherItem.Builder b = LauncherItem.builder(in.getInt("id"),
            ItemKind.valueOf(in.getString("kind")), placeFromJson(in.getJSONObject("place")));
        JSONObject app = in.optJSONObject("app");
        if (app != null) {
            b.app(new AppRef(app.getString("package"), app.getString("activity"),
                app.optInt("user", -1), app.optLong("serial", -1L), app.optBoolean("cloned", false),
                app.optString("profileLabel", "")));
        }
        b.profileSerial(in.optLong("profile", 0L));
        JSONObject shortcut = in.optJSONObject("shortcut");
        if (shortcut != null) {
            b.shortcut(new LauncherItem.Shortcut(shortcut.getString("package"), shortcut.getString("id")));
        }
        JSONObject widget = in.optJSONObject("widget");
        if (widget != null) {
            b.widget(new LauncherItem.Widget(widget.getInt("appWidgetId"),
                widget.getString("provider"),
                widget.has("builtin") ? widget.getString("builtin") : null,
                widget.getString("state")));
        }
        if (in.has("title")) b.title(in.getString("title"));
        if (in.has("options")) b.options(RawJson.canonical(in.get("options")));
        JSONObject look = in.optJSONObject("look");
        if (look != null) {
            JSONObject o = look.optJSONObject("iconOverride");
            b.look(new LauncherItem.Look(
                o == null ? null : new PinnedIconOverride(o.getString("sourceType"),
                    o.getString("iconPackPackage"), o.getString("drawableName"),
                    o.optString("displayLabel", "")),
                look.has("rows") ? look.getInt("rows") : null,
                look.has("cols") ? look.getInt("cols") : null,
                look.has("tintOverrideEnabled") ? look.getBoolean("tintOverrideEnabled") : null,
                look.has("tintColor") ? look.getInt("tintColor") : null));
        }
        if (in.has("drawerAnchor")) b.drawerAnchor(in.getString("drawerAnchor"));
        b.extras(jsonToMap(in.optJSONObject("extras")));
        b.version(in.optInt("version", 0));
        return b.build();
    }

    @NonNull
    static JSONObject placeToJson(@NonNull Place place) throws JSONException {
        if (place instanceof Place.HomePage) {
            Place.HomePage p = (Place.HomePage) place;
            return new JSONObject().put("in", "home").put("page", p.pageId).put("x", p.cellX)
                .put("y", p.cellY).put("w", p.spanX).put("h", p.spanY);
        }
        if (place instanceof Place.Dock) {
            return new JSONObject().put("in", "dock").put("rank", ((Place.Dock) place).rank);
        }
        if (place instanceof Place.Folder) {
            Place.Folder p = (Place.Folder) place;
            return new JSONObject().put("in", "folder").put("folder", p.folderId).put("rank", p.rank);
        }
        return new JSONObject().put("in", "drawer");
    }

    @NonNull
    static Place placeFromJson(@NonNull JSONObject in) throws JSONException {
        switch (in.getString("in")) {
            case "home":
                return new Place.HomePage(in.getInt("page"), in.getInt("x"), in.getInt("y"),
                    in.getInt("w"), in.getInt("h"));
            case "dock":
                return new Place.Dock(in.getInt("rank"));
            case "folder":
                return new Place.Folder(in.getInt("folder"), in.getInt("rank"));
            case "drawer":
                return Place.DrawerOnly.INSTANCE;
            default:
                throw new JSONException("unknown place " + in.getString("in"));
        }
    }

    @NonNull
    private static JSONObject mapToJson(@NonNull Map<String, String> map) throws JSONException {
        JSONObject out = new JSONObject();
        for (Map.Entry<String, String> entry : map.entrySet()) {
            out.put(entry.getKey(), RawJson.parse(entry.getValue()));
        }
        return out;
    }

    @NonNull
    private static TreeMap<String, String> jsonToMap(@Nullable JSONObject in) throws JSONException {
        TreeMap<String, String> out = new TreeMap<>();
        if (in == null) return out;
        Iterator<String> keys = in.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            out.put(key, RawJson.canonical(in.get(key)));
        }
        return out;
    }
}
