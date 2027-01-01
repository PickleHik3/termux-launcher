package com.termux.app.launcher.items;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedIconOverride;
import com.termux.app.launcher.widget.HomeFolderPolicy;
import com.termux.app.launcher.widget.WidgetGridDefinition;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The one document written back in today's two formats (`project-docs/active/one-item-store.md`): Home's
 * records as {@code LauncherWidgetRepository} writes them, and the pin store as
 * {@code LauncherConfigRepository} writes it, each at the version the previous build reads. Pure.
 *
 * <p>Fields the old formats cannot hold are left out (a Home folder now on the dock is not a pin-store
 * folder the old build knows by its old id, so it is written under a stable id made from the item's).
 * Every stored field the migration kept in {@code extras} is written back under its own key.</p>
 */
public final class OldFormats {

    /** Home's versions, as {@code LauncherWidgetRepository} names them. */
    static final int HOME_SCHEMA = 4;
    static final int HOME_BUILTIN = 5;
    static final int HOME_APP_ITEM = 6;
    static final int HOME_FOLDER = 7;
    static final int HOME_LARGE_FOLDER = 8;
    /** The pin store's version ({@code LauncherConfigRepository.SCHEMA_VERSION}). */
    static final int PINS_SCHEMA = 5;

    private OldFormats() {}

    // ---- Home ------------------------------------------------------------------------------------

    /**
     * Home's stored text for {@code doc} on the wall's pages {@code pageIds}, or null when the
     * document holds nothing of Home's (no record, no orphan, no grid): there is nothing to write.
     */
    @Nullable
    public static String homeJson(@NonNull ItemDocument doc, @NonNull List<Integer> pageIds) {
        try {
            ItemSnapshot snapshot = doc.snapshot(pageIds);
            List<JSONObject> records = new ArrayList<>();
            boolean folder = false;
            boolean app = false;
            boolean builtin = false;
            boolean large = false;
            for (LauncherItem item : doc.items) {
                if (!(item.place instanceof Place.HomePage)) continue;
                if (item.kind == ItemKind.FOLDER) {
                    folder = true;
                    large |= snapshot.members(item.id).size() > HomeFolderPolicy.MAX_APPS;
                }
                app |= item.kind == ItemKind.APP || item.kind == ItemKind.SHORTCUT;
                builtin |= item.widget != null && item.widget.builtinKind != null;
                records.add(homeRecord(item, snapshot));
            }
            for (String orphan : doc.homeOrphans) {
                JSONObject record = (JSONObject) RawJson.parse(orphan);
                String kind = record.optString("kind", "");
                folder |= "FOLDER".equals(kind);
                app |= "APP".equals(kind) || "SHORTCUT".equals(kind);
                builtin |= !record.optString("builtin", "").isEmpty();
                JSONObject block = record.optJSONObject("folder");
                JSONArray apps = block == null ? null : block.optJSONArray("apps");
                large |= apps != null && apps.length() > HomeFolderPolicy.MAX_APPS;
                records.add(record);
            }
            if (records.isEmpty() && !doc.homeRoot.containsKey("grid")) return null;
            boolean writeKind = folder || app;
            JSONObject root = new JSONObject();
            for (Map.Entry<String, String> entry : doc.homeRoot.entrySet()) {
                root.put(entry.getKey(), RawJson.parse(entry.getValue()));
            }
            if (!root.has("grid")) {
                root.put("grid", new JSONObject().put("rows", WidgetGridDefinition.DEFAULT_ROWS)
                    .put("columns", WidgetGridDefinition.DEFAULT_COLUMNS));
            }
            root.put("version", large ? HOME_LARGE_FOLDER : folder ? HOME_FOLDER
                : writeKind ? HOME_APP_ITEM : builtin ? HOME_BUILTIN : HOME_SCHEMA);
            root.put("pageKey", "id");
            root.put("pages", Math.max(1, pageIds.size()));
            JSONArray ids = new JSONArray();
            for (Integer id : pageIds) ids.put((int) id);
            root.put("pageIds", ids);
            JSONArray array = new JSONArray();
            for (JSONObject record : records) {
                if (!writeKind) record.remove("kind");
                array.put(record);
            }
            root.put("records", array);
            return RawJson.canonical(root);
        } catch (JSONException e) {
            throw new IllegalStateException("Home records not encodable", e);
        }
    }

    @NonNull
    private static JSONObject homeRecord(@NonNull LauncherItem item, @NonNull ItemSnapshot snapshot)
        throws JSONException {
        Place.HomePage place = (Place.HomePage) item.place;
        JSONObject out = new JSONObject();
        out.put("id", item.id);
        AppRef app = item.app();
        switch (item.kind) {
            case APP:
                out.put("kind", "APP");
                out.put("provider", app.packageName + "/" + app.activityName);
                out.put("app", homeApp(app));
                break;
            case SHORTCUT:
                out.put("kind", "SHORTCUT");
                out.put("provider", item.shortcut.packageName + "/shortcut");
                break;
            case FOLDER: {
                out.put("kind", "FOLDER");
                out.put("provider", ItemMigration.FOLDER_PROVIDER);
                JSONArray apps = new JSONArray();
                for (LauncherItem member : snapshot.members(item.id)) {
                    AppRef ref = member.app();
                    if (ref == null) continue;
                    JSONObject entry = homeApp(ref).put("label", member.title == null ? "" : member.title);
                    putExtras(entry, member, ItemMigration.HOME);
                    apps.put(entry);
                }
                out.put("folder", new JSONObject().put("name",
                    item.title == null ? HomeFolderPolicy.DEFAULT_NAME : item.title).put("apps", apps));
                break;
            }
            default: {
                LauncherItem.Widget widget = item.widget;
                out.put("kind", widget.builtinKind != null ? "BUILTIN" : "APP_WIDGET");
                out.put("provider", widget.provider);
                if (widget.builtinKind != null) out.put("builtin", widget.builtinKind);
                break;
            }
        }
        out.put("profile", item.profileSerial);
        out.put("state", item.widget != null ? item.widget.state : ItemMigration.ACTIVE);
        out.put("cell", new JSONObject().put("left", place.cellX).put("top", place.cellY)
            .put("right", place.cellX + place.spanX).put("bottom", place.cellY + place.spanY));
        out.put("page", place.pageId);
        if (item.options != null) out.put("options", RawJson.parse(item.options));
        putExtras(out, item, ItemMigration.HOME);
        return out;
    }

    @NonNull
    private static JSONObject homeApp(@NonNull AppRef app) throws JSONException {
        return new JSONObject().put("package", app.packageName).put("activity", app.activityName)
            .put("user", app.userId).put("serial", app.userSerialNumber)
            .put("cloned", app.clonedProfile).put("profileLabel", app.profileLabel);
    }

    // ---- the pin store ---------------------------------------------------------------------------

    /**
     * The pin store's text for {@code doc}: the dock in rank order, then every folder the old
     * store kept (the dock's and the drawer's own), in the order it kept them; folders it did not
     * know follow in document order.
     */
    @NonNull
    public static String pinsJson(@NonNull ItemDocument doc) {
        try {
            ItemSnapshot snapshot = doc.snapshot(Collections.<Integer>emptyList());
            JSONObject root = new JSONObject();
            for (Map.Entry<String, String> entry : doc.pinsRoot.entrySet()) {
                root.put(entry.getKey(), RawJson.parse(entry.getValue()));
            }
            if (!root.has("appIconOverrides")) root.put("appIconOverrides", new JSONArray());
            JSONArray items = new JSONArray();
            for (LauncherItem item : snapshot.children(Container.DOCK)) {
                if (item.kind == ItemKind.APP) {
                    JSONObject pin = new JSONObject().put("type", "app");
                    putPinApp(pin, item);
                    items.put(pin);
                } else if (item.kind == ItemKind.FOLDER) {
                    JSONObject ref = new JSONObject().put("type", "folderRef")
                        .put("folderId", pinFolderId(item));
                    putExtras(ref, item, ItemMigration.PIN_REF);
                    items.put(ref);
                }
            }
            List<LauncherItem> folders = new ArrayList<>();
            for (LauncherItem item : doc.items) {
                if (item.kind == ItemKind.FOLDER && (item.place instanceof Place.Dock
                    || item.place instanceof Place.DrawerOnly)) {
                    folders.add(item);
                }
            }
            final List<LauncherItem> documentOrder = new ArrayList<>(folders);
            Collections.sort(folders, new Comparator<LauncherItem>() {
                @Override
                public int compare(LauncherItem a, LauncherItem b) {
                    int byOrder = Integer.compare(storedOrder(a), storedOrder(b));
                    return byOrder != 0 ? byOrder
                        : Integer.compare(documentOrder.indexOf(a), documentOrder.indexOf(b));
                }
            });
            JSONArray folderArray = new JSONArray();
            for (LauncherItem folder : folders) folderArray.put(pinFolder(folder, snapshot));
            root.put("schemaVersion", PINS_SCHEMA);
            root.put("items", items);
            root.put("folders", folderArray);
            return RawJson.canonical(root);
        } catch (JSONException e) {
            throw new IllegalStateException("pins not encodable", e);
        }
    }

    @NonNull
    private static JSONObject pinFolder(@NonNull LauncherItem folder, @NonNull ItemSnapshot snapshot)
        throws JSONException {
        LauncherItem.Look look = folder.look;
        JSONObject out = new JSONObject();
        out.put("id", pinFolderId(folder));
        out.put("title", folder.title == null ? "Folder" : folder.title);
        out.put("rows", look.rows == null ? PinnedFolderItem.DEFAULT_ROWS : look.rows);
        out.put("columns", look.cols == null ? PinnedFolderItem.DEFAULT_COLS : look.cols);
        out.put("tintOverrideEnabled", look.tintOverrideEnabled != null && look.tintOverrideEnabled);
        out.put("tintColor", look.tintColor == null ? 0xFF202020 : look.tintColor);
        String anchor = folder.place instanceof Place.DrawerOnly ? folder.drawerAnchor
            : stringExtra(folder, ItemMigration.MIG_PIN_DRAWER_ANCHOR);
        if (anchor != null) out.put("drawerAnchor", anchor);
        JSONArray apps = new JSONArray();
        for (LauncherItem member : snapshot.members(folder.id)) {
            if (member.app() == null) continue;
            JSONObject entry = new JSONObject();
            putPinApp(entry, member);
            apps.put(entry);
        }
        out.put("apps", apps);
        putExtras(out, folder, ItemMigration.PIN);
        return out;
    }

    private static void putPinApp(@NonNull JSONObject target, @NonNull LauncherItem item)
        throws JSONException {
        AppRef ref = item.app();
        target.put("packageName", ref.packageName);
        target.put("activityName", ref.activityName);
        boolean defaultProfile = ref.userId < 0 && ref.userSerialNumber < 0 && !ref.clonedProfile
            && (ref.profileLabel == null || ref.profileLabel.isEmpty());
        if (!defaultProfile) {
            target.put("userId", ref.userId);
            target.put("userSerialNumber", ref.userSerialNumber);
            target.put("clonedProfile", ref.clonedProfile);
            if (ref.profileLabel != null && !ref.profileLabel.isEmpty()) {
                target.put("profileLabel", ref.profileLabel);
            }
        }
        PinnedIconOverride override = item.look.iconOverride;
        if (override != null && override.isValid()) {
            target.put("iconOverride", new JSONObject().put("sourceType", override.sourceType)
                .put("iconPackPackage", override.iconPackPackage)
                .put("drawableName", override.drawableName)
                .put("displayLabel", override.displayLabel));
        }
        putExtras(target, item, ItemMigration.PIN);
    }

    /** The folder's id in the pin store: its old one, or one made from the item's id. */
    @NonNull
    static String pinFolderId(@NonNull LauncherItem folder) {
        String old = stringExtra(folder, ItemMigration.MIG_PIN_FOLDER_ID);
        return old != null ? old : "item" + folder.id;
    }

    private static int storedOrder(@NonNull LauncherItem folder) {
        String order = folder.extras.get(ItemMigration.MIG_PIN_FOLDER_ORDER);
        if (order == null) return Integer.MAX_VALUE;
        try {
            return Integer.parseInt(order);
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    @Nullable
    private static String stringExtra(@NonNull LauncherItem item, @NonNull String key) {
        String raw = item.extras.get(key);
        if (raw == null) return null;
        try {
            Object value = RawJson.parse(raw);
            return value instanceof String ? (String) value : null;
        } catch (JSONException e) {
            return null;
        }
    }

    /** Writes back every extra stored under {@code prefix}, under its own key. */
    private static void putExtras(@NonNull JSONObject target, @NonNull LauncherItem item,
                                  @NonNull String prefix) throws JSONException {
        for (Map.Entry<String, String> entry : item.extras.entrySet()) {
            if (entry.getKey().startsWith(prefix)) {
                target.put(entry.getKey().substring(prefix.length()), RawJson.parse(entry.getValue()));
            }
        }
    }
}
