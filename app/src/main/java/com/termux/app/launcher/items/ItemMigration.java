package com.termux.app.launcher.items;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedIconOverride;
import com.termux.app.launcher.widget.HomeFolderPolicy;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Today's two stores to the one item model: Home's records (preferences file
 * {@code launcher_widget_repository}, key {@code state}) and the pin store (the dock's pins and
 * every pin-store folder, {@code app_launcher_pinned_items_v2}). Pure: {@link #plan} reads the two
 * stored texts and the wall's Home page ids and answers the document, nothing else.
 *
 * <ul>
 *   <li><b>What the user sees.</b> Each store is read the way its own repository reads it (Home's
 *   folder of one is its app's icon, the pin store's members de-duplicated and capped, a pin-store
 *   folder of fewer than two dissolved), so the model starts from what is on screen.</li>
 *   <li><b>Lossless.</b> Every record and pin maps to an item; every stored field the model does
 *   not name goes to the item's {@code extras} (or the document's root maps) verbatim; whatever the
 *   old readers leave out (an unreadable entry, a dissolved folder, a duplicate) goes to the
 *   document's {@code quarantine} as raw text, never dropped.</li>
 *   <li><b>Idempotent.</b> The same texts and page ids always give an equal document: ids are
 *   handed out in one fixed order.</li>
 *   <li><b>Two folder sets.</b> A pin-store folder the dock references becomes a dock folder; one
 *   the dock does not reference stays one of the drawer's own folders ({@link Place.DrawerOnly}).
 *   Each lands in exactly one set; Home's folders join Home and the dock's set.</li>
 * </ul>
 *
 * <p>Home's legacy versions 1 and 2 and an unknown version are not mapped here: the store as a
 * whole is quarantined. The start-up step that calls this reads Home through its repository first,
 * which migrates and rewrites those versions as today. The pin store's legacy
 * {@code app_launcher_default_buttons} is likewise its repository's to migrate.</p>
 */
public final class ItemMigration {

    /** Extras keys the migration notes for the mirror. */
    public static final String MIG_PIN_FOLDER_ID = "mig.pinFolderId";
    public static final String MIG_PIN_FOLDER_ORDER = "mig.pinFolderOrder";
    public static final String MIG_PIN_DRAWER_ANCHOR = "mig.pinDrawerAnchor";
    /** Extras prefixes for stored keys kept verbatim. */
    public static final String HOME = "home.";
    public static final String PIN = "pin.";
    public static final String PIN_REF = "pinref.";

    /** The Home record versions the repository reads as they stand (v3 is v4 without an orientation). */
    private static final Set<Integer> HOME_VERSIONS = new HashSet<>(Arrays.asList(3, 4, 5, 6, 7, 8));
    private static final Set<String> HOME_APP_KEYS = new HashSet<>(Arrays.asList(
        "package", "activity", "user", "serial", "cloned", "profileLabel"));
    private static final Set<String> PIN_APP_KEYS = new HashSet<>(Arrays.asList(
        "type", "packageName", "activityName", "userId", "userSerialNumber", "clonedProfile",
        "profileLabel", "iconOverride"));
    private static final Set<String> PIN_FOLDER_KEYS = new HashSet<>(Arrays.asList(
        "type", "id", "title", "rows", "columns", "cols", "tintOverrideEnabled", "tintColor",
        "drawerAnchor", "apps"));

    static final String FOLDER_PROVIDER = "com.termux.launcher.folder/folder";
    static final String ACTIVE = "ACTIVE";

    private ItemMigration() {}

    /**
     * The one document for these stored texts.
     *
     * @param homeJson    Home's stored text, or null when there is none
     * @param pinsJson    the pin store's text, or null when there is none (a new install: the
     *                    shipped pins come later, from the Terminal entry's own pin step)
     * @param homePageIds the wall's Home page ids in order
     */
    @NonNull
    public static ItemDocument plan(@Nullable String homeJson, @Nullable String pinsJson,
                                    @NonNull List<Integer> homePageIds) {
        Planner planner = new Planner(homePageIds);
        planner.readHome(homeJson);
        planner.readPins(pinsJson);
        planner.allocate();
        return new ItemDocument(planner.items, planner.quarantine, RawJson.hash(homeJson),
            RawJson.hash(pinsJson), planner.homeRoot, planner.homeOrphans, planner.pinsRoot);
    }

    /** One run's working state. */
    private static final class Planner {
        final List<Integer> pageIds;
        final List<LauncherItem> items = new ArrayList<>();
        final List<String> quarantine = new ArrayList<>();
        final TreeMap<String, String> homeRoot = new TreeMap<>();
        final List<String> homeOrphans = new ArrayList<>();
        final TreeMap<String, String> pinsRoot = new TreeMap<>();
        /** Items whose id is handed out once every stored id is known, in this order. */
        final List<LauncherItem.Builder> fresh = new ArrayList<>();
        /** For each fresh builder: the index in {@link #fresh} of its folder, or -1. */
        final List<Integer> freshFolder = new ArrayList<>();
        /** Kept ids (Home's) and fresh slots, in document order: an Integer id or a fresh index. */
        final List<Object> order = new ArrayList<>();
        final LinkedHashMap<Integer, LauncherItem.Builder> kept = new LinkedHashMap<>();
        int lowest = 0;

        Planner(@NonNull List<Integer> homePageIds) {
            this.pageIds = new ArrayList<>(homePageIds);
        }

        // ---- Home ------------------------------------------------------------------------------

        void readHome(@Nullable String text) {
            if (text == null || text.trim().isEmpty()) return;
            JSONObject root;
            try {
                root = new JSONObject(text);
            } catch (JSONException e) {
                quarantine("home", "unreadable store", text);
                return;
            }
            int version = root.optInt("version", 0);
            if (!HOME_VERSIONS.contains(version)) {
                quarantine("home", "version " + version + " is read through its repository", text);
                return;
            }
            boolean idKeyed = "id".equals(root.optString("pageKey", ""));
            List<Integer> pages = pageIds;
            if (pages.isEmpty()) pages = idKeyed ? ids(root.optJSONArray("pageIds")) : Collections.singletonList(1);
            noteLowest(root);
            Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (!"records".equals(key) && !"version".equals(key)) {
                    homeRoot.put(key, RawJson.canonical(root.opt(key)));
                }
            }
            JSONArray records = root.optJSONArray("records");
            Set<Integer> seen = new HashSet<>();
            for (int i = 0; records != null && i < records.length(); i++) {
                Object raw = records.opt(i);
                if (!(raw instanceof JSONObject)) {
                    quarantine("home", "record not an object", raw);
                    continue;
                }
                JSONObject record = (JSONObject) raw;
                if (!(record.opt("id") instanceof Number)) {
                    quarantine("home", "record without an id", record);
                    continue;
                }
                int id = record.optInt("id");
                if (!seen.add(id)) {
                    quarantine("home", "duplicate id", record);
                    continue;
                }
                int stored = Math.max(0, record.optInt("page", 0));
                Integer pageId = idKeyed ? Integer.valueOf(stored)
                    : stored < pages.size() ? pages.get(stored) : null;
                if (pageId == null || !pages.contains(pageId)) {
                    homeOrphans.add(RawJson.canonical(record));
                    continue;
                }
                try {
                    readRecord(record, id, pageId);
                } catch (JSONException | IllegalArgumentException e) {
                    quarantine("home", "unreadable record: " + e.getMessage(), record);
                }
            }
        }

        private void readRecord(@NonNull JSONObject record, int id, int pageId) throws JSONException {
            JSONObject cell = record.getJSONObject("cell");
            int left = cell.getInt("left");
            int top = cell.getInt("top");
            Place.HomePage place = new Place.HomePage(pageId, left, top,
                cell.getInt("right") - left, cell.getInt("bottom") - top);
            Set<String> used = new HashSet<>(Arrays.asList("id", "kind", "cell", "page", "options"));
            String kind = record.optString("kind", "");
            String options = record.has("options") ? RawJson.canonical(record.get("options")) : null;
            JSONObject optionValues = record.optJSONObject("options");
            String provider = record.getString("provider");
            LauncherItem.Builder b;
            if (kind.isEmpty() || "APP_WIDGET".equals(kind) || "BUILTIN".equals(kind)) {
                String builtin = record.optString("builtin", "");
                boolean isBuiltin = !builtin.isEmpty();
                if ("BUILTIN".equals(kind) && !isBuiltin) throw new JSONException("built-in without its kind");
                used.add("builtin");
                used.add("provider");
                long profile;
                String state;
                if (isBuiltin) {
                    profile = 0L;
                    state = ACTIVE;
                    consumeIf(record, "profile", 0L, used);
                    consumeIf(record, "state", ACTIVE, used);
                } else {
                    profile = record.getLong("profile");
                    state = record.getString("state");
                    used.add("profile");
                    used.add("state");
                }
                b = LauncherItem.builder(id, ItemKind.WIDGET, place).profileSerial(profile)
                    .widget(new LauncherItem.Widget(id, provider, isBuiltin ? builtin : null, state));
            } else if ("APP".equals(kind)) {
                JSONObject appJson = record.getJSONObject("app");
                AppRef app = homeApp(appJson);
                if (onlyKeys(appJson, HOME_APP_KEYS)) used.add("app");
                consumeIf(record, "provider", app.packageName + "/" + app.activityName, used);
                consumeIf(record, "state", ACTIVE, used);
                used.add("profile");
                b = LauncherItem.builder(id, ItemKind.APP, place).app(app)
                    .profileSerial(record.optLong("profile", app.userSerialNumber))
                    .title(optionValues != null && optionValues.has("label")
                        ? optionValues.optString("label") : null);
            } else if ("SHORTCUT".equals(kind)) {
                int slash = provider.indexOf('/');
                if (slash <= 0) throw new JSONException("shortcut without its package");
                String owner = provider.substring(0, slash);
                consumeIf(record, "provider", owner + "/shortcut", used);
                consumeIf(record, "state", ACTIVE, used);
                used.add("profile");
                b = LauncherItem.builder(id, ItemKind.SHORTCUT, place)
                    .profileSerial(record.optLong("profile", 0L))
                    .shortcut(new LauncherItem.Shortcut(owner, optionValues == null ? ""
                        : optionValues.optString("shortcutId", "")))
                    .title(optionValues != null && optionValues.has("label")
                        ? optionValues.optString("label") : null);
            } else if ("FOLDER".equals(kind)) {
                readHomeFolder(record, id, place, options, used);
                return;
            } else {
                throw new JSONException("unknown kind " + kind);
            }
            b.options(options).extras(extras(record, used, HOME));
            keep(id, b);
        }

        private void readHomeFolder(@NonNull JSONObject record, int id, @NonNull Place.HomePage place,
                                    @Nullable String options, @NonNull Set<String> used)
            throws JSONException {
            JSONObject folder = record.getJSONObject("folder");
            JSONArray array = folder.getJSONArray("apps");
            List<JSONObject> readable = new ArrayList<>();
            List<AppRef> apps = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < array.length(); i++) {
                Object raw = array.opt(i);
                AppRef app = null;
                if (raw instanceof JSONObject) {
                    try {
                        app = homeApp((JSONObject) raw);
                    } catch (JSONException | IllegalArgumentException unreadable) {
                        app = null;
                    }
                }
                if (app == null) {
                    quarantine("home", "folder " + id + ": unreadable member", raw);
                } else if (readable.size() >= HomeFolderPolicy.HARD_MAX_APPS) {
                    quarantine("home", "folder " + id + ": over " + HomeFolderPolicy.HARD_MAX_APPS, raw);
                } else if (!seen.add(app.stableId())) {
                    quarantine("home", "folder " + id + ": duplicate member", raw);
                } else {
                    readable.add((JSONObject) raw);
                    apps.add(app);
                }
            }
            if (readable.isEmpty()) throw new JSONException("a folder with no app");
            if (readable.size() == 1) {
                // Home reads a folder of one as that app's icon under the folder's key.
                quarantine("home", "folder of one, read as its app", record);
                JSONObject only = readable.get(0);
                String label = only.optString("label", "");
                keep(id, LauncherItem.builder(id, ItemKind.APP, place).app(apps.get(0))
                    .profileSerial(apps.get(0).userSerialNumber).title(label)
                    .options(RawJson.canonical(new JSONObject().put("label", label))));
                return;
            }
            used.add("provider");
            used.add("profile");
            used.add("state");
            Set<String> folderKeys = new HashSet<>(Arrays.asList("name", "apps"));
            if (!onlyKeys(folder, folderKeys)) {
                for (String key : keysOf(folder)) {
                    if (!folderKeys.contains(key)) {
                        // Kept verbatim beside the folder block the mirror writes.
                        quarantine("home", "folder " + id + ": unknown folder key " + key, folder);
                        break;
                    }
                }
            }
            used.add("folder");
            Map<String, String> extras = extras(record, used, HOME);
            if (!FOLDER_PROVIDER.equals(record.getString("provider"))) {
                extras.put(HOME + "provider", RawJson.canonical(record.get("provider")));
            }
            if (record.has("state") && !ACTIVE.equals(record.optString("state"))) {
                extras.put(HOME + "state", RawJson.canonical(record.get("state")));
            }
            keep(id, LauncherItem.builder(id, ItemKind.FOLDER, place)
                .profileSerial(record.optLong("profile", 0L))
                .title(HomeFolderPolicy.name(folder.optString("name", ""),
                    HomeFolderPolicy.DEFAULT_NAME))
                .options(options).extras(extras));
            // The folder keeps its stored id, so its members name it directly (no fresh slot).
            int folderSlot = -1;
            for (int rank = 0; rank < readable.size(); rank++) {
                JSONObject member = readable.get(rank);
                Set<String> memberUsed = new HashSet<>(HOME_APP_KEYS);
                memberUsed.add("label");
                addFresh(LauncherItem.builder(0, ItemKind.APP, new Place.Folder(id, rank))
                    .app(apps.get(rank)).profileSerial(apps.get(rank).userSerialNumber)
                    .title(member.optString("label", ""))
                    .extras(extras(member, memberUsed, HOME)), folderSlot);
            }
        }

        // ---- pins ------------------------------------------------------------------------------

        void readPins(@Nullable String text) {
            if (text == null || text.trim().isEmpty()) return;
            JSONObject root;
            try {
                root = new JSONObject(text);
            } catch (JSONException e) {
                quarantine("pins", "unreadable store", text);
                return;
            }
            JSONArray items = root.optJSONArray("items");
            if (items == null) {
                quarantine("pins", "store without items", text);
                return;
            }
            Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (!"items".equals(key) && !"folders".equals(key) && !"schemaVersion".equals(key)) {
                    pinsRoot.put(key, RawJson.canonical(root.opt(key)));
                }
            }
            int schema = root.optInt("schemaVersion", 1);
            LinkedHashMap<String, PinFolder> folders = new LinkedHashMap<>();
            Set<String> usedIds = new LinkedHashSet<>();
            List<Object> dock = new ArrayList<>(); // PinApp or PinFolder
            if (schema >= 5) {
                JSONArray folderArray = root.optJSONArray("folders");
                for (int i = 0; folderArray != null && i < folderArray.length(); i++) {
                    Object raw = folderArray.opt(i);
                    if (!(raw instanceof JSONObject)) {
                        quarantine("pins", "folder not an object", raw);
                        continue;
                    }
                    JSONObject json = (JSONObject) raw;
                    String id = uniqueFolderId(json.optString("id", ""), usedIds, i + 1);
                    folders.put(id, pinFolder(json, id, folders.size()));
                }
                for (int i = 0; i < items.length(); i++) {
                    Object raw = items.opt(i);
                    if (!(raw instanceof JSONObject)) {
                        quarantine("pins", "pin not an object", raw);
                        continue;
                    }
                    JSONObject json = (JSONObject) raw;
                    String type = json.optString("type", "");
                    if ("app".equals(type)) {
                        PinApp app = pinApp(json);
                        if (app != null) dock.add(app);
                    } else if ("folderRef".equals(type)) {
                        PinFolder folder = folders.get(json.optString("folderId", ""));
                        if (folder == null) {
                            quarantine("pins", "reference to a missing folder", json);
                        } else if (folder.onDock) {
                            quarantine("pins", "second reference to a folder", json);
                        } else {
                            folder.onDock = true;
                            folder.ref = json;
                            dock.add(folder);
                        }
                    } else {
                        quarantine("pins", "pin of unknown type", json);
                    }
                }
            } else {
                for (int i = 0; i < items.length(); i++) {
                    Object raw = items.opt(i);
                    if (!(raw instanceof JSONObject)) {
                        quarantine("pins", "pin not an object", raw);
                        continue;
                    }
                    JSONObject json = (JSONObject) raw;
                    String type = json.optString("type", "");
                    if ("app".equals(type)) {
                        PinApp app = pinApp(json);
                        if (app != null) dock.add(app);
                    } else if ("folder".equals(type)) {
                        String id = uniqueFolderId(json.optString("id", ""), usedIds, i + 1);
                        PinFolder folder = pinFolder(json, id, folders.size());
                        folder.onDock = true;
                        folders.put(id, folder);
                        dock.add(folder);
                    } else {
                        quarantine("pins", "pin of unknown type", json);
                    }
                }
            }
            // The repository's normalize: a folder of fewer than two leaves; its one app takes its
            // dock places.
            for (PinFolder folder : folders.values()) {
                if (!ItemRules.dissolves(folder.apps.size())) continue;
                folder.dissolved = true;
                quarantine("pins", "folder of " + folder.apps.size() + " dissolved", folder.json);
                for (int i = dock.size() - 1; i >= 0; i--) {
                    if (dock.get(i) != folder) continue;
                    if (folder.apps.isEmpty()) dock.remove(i);
                    else dock.set(i, folder.apps.get(0));
                }
            }
            int folderSlot;
            for (int rank = 0; rank < dock.size(); rank++) {
                Object entry = dock.get(rank);
                Place place = new Place.Dock(rank);
                if (entry instanceof PinApp) {
                    addFresh(((PinApp) entry).builder(place), -1);
                } else {
                    PinFolder folder = (PinFolder) entry;
                    folderSlot = addFresh(folder.builder(place), -1);
                    folder.addMembers(this, folderSlot);
                }
            }
            for (PinFolder folder : folders.values()) {
                if (folder.onDock || folder.dissolved) continue;
                folderSlot = addFresh(folder.builder(Place.DrawerOnly.INSTANCE), -1);
                folder.addMembers(this, folderSlot);
            }
        }

        @Nullable
        private PinApp pinApp(@NonNull JSONObject json) {
            AppRef ref = pinRef(json);
            if (ref.packageName.isEmpty()) {
                quarantine("pins", "pin without a package", json);
                return null;
            }
            return new PinApp(ref, json);
        }

        @NonNull
        private PinFolder pinFolder(@NonNull JSONObject json, @NonNull String id, int order) {
            PinFolder folder = new PinFolder(json, id, order);
            JSONArray apps = json.optJSONArray("apps");
            Set<String> seen = new HashSet<>();
            for (int i = 0; apps != null && i < apps.length(); i++) {
                Object raw = apps.opt(i);
                if (!(raw instanceof JSONObject)) {
                    quarantine("pins", "folder " + id + ": member not an object", raw);
                    continue;
                }
                AppRef ref = pinRef((JSONObject) raw);
                if (ref.packageName.isEmpty()) {
                    quarantine("pins", "folder " + id + ": member without a package", raw);
                } else if (folder.apps.size() >= PinnedFolderItem.MAX_APPS) {
                    quarantine("pins", "folder " + id + ": over " + PinnedFolderItem.MAX_APPS, raw);
                } else if (!seen.add(ref.stableId())) {
                    quarantine("pins", "folder " + id + ": duplicate member", raw);
                } else {
                    folder.apps.add(new PinApp(ref, (JSONObject) raw));
                }
            }
            return folder;
        }

        // ---- ids -------------------------------------------------------------------------------

        private void keep(int id, @NonNull LauncherItem.Builder builder) {
            kept.put(id, builder);
            order.add(id);
        }

        /** Queues an item whose id is handed out later; answers its slot. */
        int addFresh(@NonNull LauncherItem.Builder builder, int folderSlot) {
            fresh.add(builder);
            freshFolder.add(folderSlot);
            order.add(new FreshSlot(fresh.size() - 1));
            return fresh.size() - 1;
        }

        /** Hands out fresh ids below every stored one, in queue order, and builds the items. */
        void allocate() {
            for (int id : kept.keySet()) lowest = Math.min(lowest, id);
            int[] ids = new int[fresh.size()];
            int next = Math.min(lowest, 0) - 1;
            for (int i = 0; i < fresh.size(); i++) ids[i] = next--;
            for (Object slot : order) {
                if (slot instanceof Integer) {
                    items.add(kept.get(slot).build());
                    continue;
                }
                int index = ((FreshSlot) slot).index;
                LauncherItem.Builder b = fresh.get(index).id(ids[index]);
                int folderSlot = freshFolder.get(index);
                if (folderSlot >= 0) {
                    LauncherItem draft = b.build();
                    b.place(new Place.Folder(ids[folderSlot], ((Place.Folder) draft.place).rank));
                }
                items.add(b.build());
            }
        }

        /**
         * Every id Home's store names (records, the pending add, shelved layouts and the row
         * snapshots), so fresh ids never collide with one, now or when a shelf comes back.
         */
        private void noteLowest(@NonNull JSONObject root) {
            noteIds(root.optJSONArray("records"));
            JSONObject pending = root.optJSONObject("pending");
            if (pending != null && pending.opt("id") instanceof Number) {
                lowest = Math.min(lowest, pending.optInt("id"));
            }
            JSONObject layouts = root.optJSONObject("layouts");
            for (String key : layouts == null ? Collections.<String>emptyList() : keysOf(layouts)) {
                noteLayout(layouts.optJSONObject(key));
            }
            for (String key : Arrays.asList("rowSnapshot", "capSnapshot")) {
                JSONObject snapshot = root.optJSONObject(key);
                if (snapshot == null) continue;
                noteLayout(snapshot.optJSONObject("before"));
                noteLayout(snapshot.optJSONObject("after"));
            }
        }

        private void noteLayout(@Nullable JSONObject layout) {
            if (layout != null) noteIds(layout.optJSONArray("cells"));
        }

        private void noteIds(@Nullable JSONArray entries) {
            for (int i = 0; entries != null && i < entries.length(); i++) {
                JSONObject entry = entries.optJSONObject(i);
                if (entry != null && entry.opt("id") instanceof Number) {
                    lowest = Math.min(lowest, entry.optInt("id"));
                }
            }
        }

        void quarantine(@NonNull String from, @NonNull String reason, @Nullable Object raw) {
            try {
                quarantine.add(RawJson.canonical(new JSONObject().put("from", from)
                    .put("reason", reason).put("raw", raw == null ? JSONObject.NULL : raw)));
            } catch (JSONException impossible) {
                quarantine.add(String.valueOf(raw));
            }
        }
    }

    private static final class FreshSlot {
        final int index;

        FreshSlot(int index) {
            this.index = index;
        }
    }

    /** A dock pin or a pin-store folder member, as the pin store's parser reads it. */
    private static final class PinApp {
        final AppRef ref;
        final JSONObject json;

        PinApp(@NonNull AppRef ref, @NonNull JSONObject json) {
            this.ref = ref;
            this.json = json;
        }

        @NonNull
        LauncherItem.Builder builder(@NonNull Place place) {
            PinnedIconOverride override = iconOverride(json.optJSONObject("iconOverride"));
            Set<String> used = new HashSet<>(PIN_APP_KEYS);
            if (override == null && json.has("iconOverride")) used.remove("iconOverride");
            return LauncherItem.builder(0, ItemKind.APP, place).app(ref)
                .profileSerial(ref.userSerialNumber)
                .look(override == null ? LauncherItem.Look.NONE
                    : new LauncherItem.Look(override, null, null, null, null))
                .extras(extras(json, used, PIN));
        }
    }

    /** A pin-store folder, as the pin store's parser reads it. */
    private static final class PinFolder {
        final JSONObject json;
        final String id;
        final int order;
        final List<PinApp> apps = new ArrayList<>();
        boolean onDock;
        boolean dissolved;
        @Nullable JSONObject ref;

        PinFolder(@NonNull JSONObject json, @NonNull String id, int order) {
            this.json = json;
            this.id = id;
            this.order = order;
        }

        @NonNull
        LauncherItem.Builder builder(@NonNull Place place) {
            String anchor = json.has("drawerAnchor") && !json.isNull("drawerAnchor")
                ? json.optString("drawerAnchor", PinnedFolderItem.DRAWER_ANCHOR_END) : null;
            LauncherItem.Builder b = LauncherItem.builder(0, ItemKind.FOLDER, place)
                .title(json.optString("title", "Folder"))
                .look(new LauncherItem.Look(null,
                    clamp(json.optInt("rows", PinnedFolderItem.DEFAULT_ROWS)),
                    clamp(json.has("columns") ? json.optInt("columns")
                        : json.optInt("cols", PinnedFolderItem.DEFAULT_COLS)),
                    json.optBoolean("tintOverrideEnabled", false),
                    json.optInt("tintColor", 0xFF202020)))
                .extras(extras(json, PIN_FOLDER_KEYS, PIN))
                .extra(MIG_PIN_FOLDER_ID, JSONObject.quote(id))
                .extra(MIG_PIN_FOLDER_ORDER, Integer.toString(order));
            if (place instanceof Place.DrawerOnly) {
                b.drawerAnchor(anchor);
            } else if (anchor != null) {
                // The drawer stops listing dock folders; the mirror keeps the old build's anchor.
                b.extra(MIG_PIN_DRAWER_ANCHOR, JSONObject.quote(anchor));
            }
            if (ref != null) {
                Set<String> refKeys = new HashSet<>(Arrays.asList("type", "folderId"));
                b.extras(extras(ref, refKeys, PIN_REF));
            }
            return b;
        }

        void addMembers(@NonNull Planner planner, int folderSlot) {
            for (int rank = 0; rank < apps.size(); rank++) {
                planner.addFresh(apps.get(rank).builder(new Place.Folder(0, rank)), folderSlot);
            }
        }
    }

    // ---- readers, as the old stores read ----------------------------------------------------------

    @NonNull
    private static AppRef homeApp(@NonNull JSONObject app) throws JSONException {
        return new AppRef(app.getString("package"), app.getString("activity"),
            app.optInt("user", -1), app.optLong("serial", -1L), app.optBoolean("cloned", false),
            app.optString("profileLabel", ""));
    }

    @NonNull
    private static AppRef pinRef(@NonNull JSONObject item) {
        return new AppRef(item.optString("packageName", ""), item.optString("activityName", ""),
            item.optInt("userId", -1), item.optLong("userSerialNumber", -1L),
            item.optBoolean("clonedProfile", false), item.optString("profileLabel", ""));
    }

    @Nullable
    static PinnedIconOverride iconOverride(@Nullable JSONObject raw) {
        if (raw == null) return null;
        PinnedIconOverride override = new PinnedIconOverride(raw.optString("sourceType", ""),
            raw.optString("iconPackPackage", ""), raw.optString("drawableName", ""),
            raw.optString("displayLabel", ""));
        return override.isValid() ? override : null;
    }

    @NonNull
    private static String uniqueFolderId(@Nullable String proposed, @NonNull Set<String> used,
                                         int sourcePosition) {
        String base = proposed == null ? "" : proposed.trim();
        if (base.isEmpty()) base = "folder-" + sourcePosition;
        String candidate = base;
        int suffix = 2;
        while (used.contains(candidate)) candidate = base + "-" + suffix++;
        used.add(candidate);
        return candidate;
    }

    private static int clamp(int value) {
        return Math.max(1, Math.min(PinnedFolderItem.MAX_GRID, value));
    }

    /** {@code object}'s keys not in {@code used}, each under {@code prefix}, canonical. */
    @NonNull
    private static Map<String, String> extras(@NonNull JSONObject object, @NonNull Set<String> used,
                                              @NonNull String prefix) {
        TreeMap<String, String> out = new TreeMap<>();
        for (String key : keysOf(object)) {
            if (!used.contains(key)) out.put(prefix + key, RawJson.canonical(object.opt(key)));
        }
        return out;
    }

    /** Marks {@code key} used when it is absent or holds exactly {@code expected}. */
    private static void consumeIf(@NonNull JSONObject object, @NonNull String key,
                                  @NonNull Object expected, @NonNull Set<String> used) {
        if (!object.has(key)) {
            used.add(key);
            return;
        }
        Object value = object.opt(key);
        boolean same = expected instanceof Long
            ? value instanceof Number && ((Number) value).longValue() == (Long) expected
            : expected.equals(value);
        if (same) used.add(key);
    }

    private static boolean onlyKeys(@NonNull JSONObject object, @NonNull Set<String> allowed) {
        for (String key : keysOf(object)) if (!allowed.contains(key)) return false;
        return true;
    }

    @NonNull
    private static List<String> keysOf(@NonNull JSONObject object) {
        List<String> keys = new ArrayList<>();
        Iterator<String> it = object.keys();
        while (it.hasNext()) keys.add(it.next());
        Collections.sort(keys);
        return keys;
    }

    @NonNull
    private static List<Integer> ids(@Nullable JSONArray array) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; array != null && i < array.length(); i++) out.add(array.optInt(i));
        return out.isEmpty() ? Collections.singletonList(1) : out;
    }
}
