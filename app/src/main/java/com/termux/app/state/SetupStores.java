package com.termux.app.state;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.place.layout.LayoutStore;
import com.termux.app.settings.LauncherSettings;
import com.termux.app.settings.LauncherSettingsAdapters;
import com.termux.app.settings.LayoutCommand;
import com.termux.app.settings.LayoutSettingsAdapter;
import com.termux.app.settings.TermuxPropertiesFile;
import com.termux.app.settings.TrmxConfWatcher;
import com.termux.app.settings.backup.SettingsBackupFormat;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingRefresh;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The stores a {@link Setup} is read from and written back to. A part is written the way its own screen writes it, so
 * what stands on the screen follows; nothing here needs the launcher to start again.
 *
 * <p>Never a part of it: the chats, the models and the accounts, the Assistant's own settings, and what a program or a
 * coding agent may do on this phone. A state that is put back loosens nothing the user has tightened since.
 */
final class SetupStores implements LauncherStates.Stores {
    private static final String LOG_TAG = "SetupStores";

    private static final String BUTTON = "button.";
    private static final String DOCK_LINE = "bar.";

    /** What of the main store belongs to the Assistant, to what programs may do, or to the wallpaper, which has a part of its own. */
    private static final List<String> NOT_MAIN = Arrays.asList("assistant_", "launcherctl_", "pane_agent_api", "terminal_osc52_", "terminal_clipboard_",
        "wallpaper_motion", "wallpaper_layered_photo", "wallpaper_lock_choice", "wallpaper_app_only", "wallpaper_read_", "live_wallpaper_", "managed_wallpaper_", "x11_", "linux_display_backend_kept", "setup_wizard", "crash_report", "plugin_error",
        "log_level", "motion_log", TERMUX_APP.KEY_TRMX_BAR_STATUS_LAST, TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ITEMS_V2, TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ITEMS_SCHEMA_VERSION);
    /** Steps an update takes once: putting one back would have it taken again. */
    private static final List<String> ONCE = Arrays.asList("migrat", "_dropped", "dock_sets", "_cues_shown", "_tips_done", "_nudged");

    /** A folder of more is not copied. */
    private static final int FILES_MOST = 200;
    /** What a file holds that is there and was not copied: its length and time. It cannot be put back, and is never taken for one that is gone. */
    private static final String NOT_KEPT = "?";
    private static final long MAIN_MOST_SECONDS = 60;

    @NonNull private final Context app;
    @NonNull private final KeptFiles kept;
    @NonNull private final File home;
    @NonNull private final LayoutSettingsAdapter.Main main;

    SetupStores(@NonNull Context context, @NonNull KeptFiles kept) {
        this(context, kept, TermuxConstants.TERMUX_HOME_DIR, LayoutSettingsAdapter.patient(MAIN_MOST_SECONDS));
    }

    SetupStores(@NonNull Context context, @NonNull KeptFiles kept, @NonNull File home, @NonNull LayoutSettingsAdapter.Main main) {
        this.app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        this.kept = kept;
        this.home = home;
        this.main = main;
    }

    // ---- reading ----

    @WorkerThread @NonNull @Override
    public LauncherStates.Look read(boolean pictures) throws LauncherStates.Unread {
        Collection<String> unread = new TreeSet<>();
        Map<String, String> entries = files(unread);
        properties(entries, unread);
        if (pictures) entries.putAll(SetupWallpaper.read(app, kept));
        LauncherStates.Look held;
        try {
            held = main.call(() -> new LauncherStates.Look(new Setup(stored()), settings()));
        } catch (Exception e) {
            throw new LauncherStates.Unread(e);
        }
        entries.putAll(held.setup.entries);
        return new LauncherStates.Look(new Setup(entries, unread), held.settings);
    }

    @WorkerThread @NonNull @Override
    public Setup readFiles() {
        Collection<String> unread = new TreeSet<>();
        Map<String, String> entries = files(unread);
        properties(entries, unread);
        return new Setup(entries, unread);
    }

    @Nullable @Override
    public String keep(@NonNull File file) {
        return kept.keep(file);
    }

    /** {@code unread} gets what is there and does not say what it holds. */
    @NonNull
    private Map<String, String> files(@NonNull Collection<String> unread) {
        Map<String, String> entries = new TreeMap<>();
        for (String path : LauncherFiles.single()) file(path, true, entries);
        for (String folder : LauncherFiles.FOLDERS) {
            List<String> paths = new ArrayList<>();
            walk(folder, paths, unread);
            paths.remove(LauncherFiles.OWN_FONTS);
            for (String path : paths) file(path, paths.size() <= FILES_MOST, entries);
        }
        return entries;
    }

    private void file(@NonNull String path, boolean copied, @NonNull Map<String, String> into) {
        File file = new File(home, path);
        String held = copied ? kept.keep(file) : null;
        if (held == null && file.isFile()) held = NOT_KEPT + file.length() + ":" + file.lastModified();
        if (held != null) into.put(Setup.FILE + "/" + path, held);
    }

    private void walk(@NonNull String folder, @NonNull List<String> into, @NonNull Collection<String> unread) {
        File at = new File(home, folder);
        File[] children = at.listFiles();
        if (children == null && at.exists()) unread.add(Setup.FILE + "/" + folder);
        if (children == null) return;
        Arrays.sort(children);
        for (File child : children) {
            String path = folder + "/" + child.getName();
            if (child.isFile()) into.add(path);
            else if (path.split("/").length < 6) walk(path, into, unread);
        }
    }

    /** What is held in the launcher's own stores. On the main thread, where the layouts live. */
    @NonNull
    private Map<String, String> stored() {
        Map<String, String> entries = new TreeMap<>();
        for (Map.Entry<String, ?> each : prefs().getAll().entrySet()) {
            String value = carries(each.getKey()) ? SettingsBackupFormat.encoded(each.getValue()) : null;
            if (value != null) entries.put(Setup.MAIN + "/" + each.getKey(), value);
        }
        for (Map.Entry<String, String> each : LayoutStore.documents(LayoutStore.shared(app).current()).entrySet()) {
            // Kept for an older version: no page wears it, and no command sets it.
            if (!LayoutCommand.isName(each.getKey())) continue;
            try {
                flatten(Setup.LAYOUT + "/" + each.getKey(), new JSONObject(each.getValue()), entries);
            } catch (JSONException e) {
                Logger.logWarn(LOG_TAG, "The layout " + each.getKey() + " cannot be read: " + e.getMessage());
            }
        }
        // Sorted: a restart gives them in another order.
        for (Map.Entry<String, String> each : new TreeMap<>(DockLayoutStore.shared(app).storedLines()).entrySet()) {
            String entry = dockEntry(each.getKey());
            String line = each.getKey() + " = " + each.getValue() + "\n";
            entries.merge(entry, line, String::concat);
        }
        return entries;
    }

    private void properties(@NonNull Map<String, String> into, @NonNull Collection<String> unread) {
        Properties properties = TermuxPropertiesFile.read();
        if (properties == null) unread.add(Setup.PROPERTY);
        if (properties == null) return;
        for (String name : properties.stringPropertyNames()) into.put(Setup.PROPERTY + "/" + name, properties.getProperty(name));
    }

    /** {@code dock/home} of {@code bar.home.row.1}, {@code dock/button.deploy} of {@code bar.button.deploy}. */
    @NonNull
    private static String dockEntry(@NonNull String line) {
        String name = line.startsWith(DOCK_LINE) ? line.substring(DOCK_LINE.length()) : line;
        if (name.startsWith(BUTTON)) return Setup.DOCK + "/" + name;
        int dot = name.indexOf('.');
        return Setup.DOCK + "/" + (dot < 0 ? name : name.substring(0, dot));
    }

    private static void flatten(@NonNull String under, @NonNull JSONObject document, @NonNull Map<String, String> into) throws JSONException {
        Iterator<String> keys = document.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            Object value = document.get(key);
            if (value instanceof JSONObject) flatten(under + "/" + key, (JSONObject) value, into);
            else into.put(under + "/" + key, new JSONObject().put("v", value).toString());
        }
    }

    /** Whether a state holds {@code key} of the main store. */
    static boolean carries(@NonNull String key) {
        if (!SettingsBackupFormat.Store.MAIN.includes(key)) return false;
        for (String prefix : NOT_MAIN) if (key.startsWith(prefix)) return false;
        for (String part : ONCE) if (key.contains(part)) return false;
        return true;
    }

    @NonNull
    private SharedPreferences prefs() {
        return app.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION, Context.MODE_PRIVATE);
    }

    @NonNull
    private Map<String, LauncherStates.Value> settings() {
        Map<String, LauncherStates.Value> values = new LinkedHashMap<>();
        SettingsRegistry registry = registry();
        for (SettingsRegistry.Entry each : registry.list()) {
            String shown = registry.shown(each.declaration.id);
            values.put(each.declaration.id, new LauncherStates.Value(each.declaration, each.value, shown == null ? each.value : shown));
        }
        return values;
    }

    @NonNull
    private SettingsRegistry registry() {
        return LauncherSettings.registry(app, LauncherSettingsAdapters::forDevice);
    }

    // ---- writing ----

    /**
     * Writes each entry what it is to hold, null for one that is to go, and has the screen follow. Returns the entries
     * that could not be written: a Dock that would hold a button that is gone, a picture Android refused.
     */
    @WorkerThread @NonNull @Override
    public Set<String> write(@NonNull Map<String, String> writes) {
        Set<String> failed = new TreeSet<>();
        Map<String, Map<String, String>> parts = new TreeMap<>();
        for (Map.Entry<String, String> each : writes.entrySet()) {
            parts.computeIfAbsent(Setup.part(each.getKey()), part -> new TreeMap<>()).put(Setup.name(each.getKey()), each.getValue());
        }
        Map<String, String> files = part(parts, Setup.FILE), pictures = part(parts, Setup.WALLPAPER);
        // First: a picture that is set switches on that the launcher shows the phone's, which a setting may say otherwise.
        if (!pictures.isEmpty()) for (String each : SetupWallpaper.write(app, kept, pictures)) failed.add(Setup.WALLPAPER + "/" + each);
        Map<String, String> there = files.isEmpty() ? Collections.emptyMap() : files(new TreeSet<>());
        for (Map.Entry<String, String> each : files.entrySet()) {
            String entry = Setup.FILE + "/" + each.getKey();
            // No state has what it holds now: gone or written over, it could not come back.
            boolean kept = !there.getOrDefault(entry, "").startsWith(NOT_KEPT);
            if (!kept || !writeFile(each.getKey(), each.getValue())) failed.add(entry);
        }
        Boolean wrote = onMain(() -> {
            Map<String, LauncherStates.Value> before = settings();
            for (Map.Entry<String, String> each : part(parts, Setup.PROPERTY).entrySet()) {
                if (each.getValue() == null) TermuxPropertiesFile.remove(app, each.getKey());
                else TermuxPropertiesFile.write(each.getKey(), TermuxPropertiesFile.escaped(each.getValue()));
            }
            writeMain(part(parts, Setup.MAIN), failed);
            writeLayouts(part(parts, Setup.LAYOUT), failed);
            writeDock(part(parts, Setup.DOCK), failed);
            refresh(before, !files.isEmpty() || parts.containsKey(Setup.PROPERTY) || parts.containsKey(Setup.MAIN));
            return true;
        });
        if (wrote == null) {
            for (String entry : writes.keySet()) if (!entry.startsWith(Setup.FILE + "/") && !entry.startsWith(Setup.WALLPAPER + "/")) failed.add(entry);
        }
        return failed;
    }

    @NonNull
    private static Map<String, String> part(@NonNull Map<String, Map<String, String>> parts, @NonNull String name) {
        return parts.getOrDefault(name, Collections.emptyMap());
    }

    private boolean writeFile(@NonNull String path, @Nullable String held) {
        // Only what would have been read from there: a state is a file that someone may have edited.
        boolean known = LauncherFiles.isOne(path);
        if (!known) return false;
        File file = new File(home, path);
        try {
            // The same text written again later is a new wish.
            if (held == null && path.equals(LauncherFiles.CONF)) TrmxConfWatcher.forget(app);
            if (held == null) return !file.exists() || file.delete();
            if (held.startsWith(NOT_KEPT)) return false;
            if (path.equals(LauncherFiles.CONF)) TrmxConfWatcher.takeAsApplied(app, kept.text(held));
            kept.putBack(held, file);
            return true;
        } catch (IOException | RuntimeException e) {
            Logger.logWarn(LOG_TAG, "Putting " + path + " back failed: " + e.getMessage());
            return false;
        }
    }

    private void writeMain(@NonNull Map<String, String> values, @NonNull Collection<String> failed) {
        if (values.isEmpty()) return;
        SharedPreferences.Editor editor = prefs().edit();
        for (Map.Entry<String, String> each : values.entrySet()) {
            Object value = each.getValue() == null ? null : SettingsBackupFormat.decoded(each.getValue());
            SettingDeclaration setting = SettingDeclarations.forPreferenceKey(each.getKey());
            if (!carries(each.getKey()) || value == null && each.getValue() != null || value != null && setting != null && !setting.acceptsStored(value)) {
                failed.add(Setup.MAIN + "/" + each.getKey());
            } else {
                SettingsBackupFormat.put(editor, each.getKey(), value);
            }
        }
        editor.apply();
    }

    private void writeLayouts(@NonNull Map<String, String> fields, @NonNull Collection<String> failed) {
        Map<String, Map<String, String>> documents = new TreeMap<>();
        for (Map.Entry<String, String> each : fields.entrySet()) {
            documents.computeIfAbsent(Setup.part(each.getKey()), kind -> new TreeMap<>()).put(Setup.name(each.getKey()), each.getValue());
        }
        LayoutStore store = LayoutStore.shared(app);
        for (Map.Entry<String, Map<String, String>> each : documents.entrySet()) {
            String refused;
            try {
                String held = LayoutCommand.get(store, each.getKey());
                JSONObject document = new JSONObject(held == null ? "{}" : held);
                for (Map.Entry<String, String> field : each.getValue().entrySet()) {
                    JSONObject into = document;
                    String[] path = field.getKey().split("/");
                    for (int i = 0; i + 1 < path.length; i++) {
                        JSONObject next = into.optJSONObject(path[i]);
                        if (next == null) into.put(path[i], next = new JSONObject());
                        into = next;
                    }
                    if (field.getValue() == null) into.remove(path[path.length - 1]);
                    else into.put(path[path.length - 1], new JSONObject(field.getValue()).get("v"));
                }
                refused = LayoutCommand.set(store, each.getKey(), document.toString());
            } catch (JSONException e) {
                refused = e.getMessage();
            }
            if (refused == null) continue;
            Logger.logWarn(LOG_TAG, "The layout " + each.getKey() + " was not put back: " + refused);
            for (String field : each.getValue().keySet()) failed.add(Setup.LAYOUT + "/" + each.getKey() + "/" + field);
        }
    }

    private void writeDock(@NonNull Map<String, String> layouts, @NonNull Collection<String> failed) {
        if (layouts.isEmpty()) return;
        DockLayoutStore store = DockLayoutStore.shared(app);
        // Those that follow the settings written just now are right before the others are put over them.
        store.refresh();
        if (store.putLines(lines(store, layouts)) == null) return;
        // One layout of them does not read any more. The others go back all the same, and a button only when nothing holds it.
        List<String> order = new ArrayList<>(layouts.keySet());
        order.sort((a, b) -> Boolean.compare(a.startsWith(BUTTON) && layouts.get(a) == null, b.startsWith(BUTTON) && layouts.get(b) == null));
        for (String name : order) {
            String refused = store.putLines(lines(store, Collections.singletonMap(name, layouts.get(name))));
            if (refused == null) continue;
            Logger.logWarn(LOG_TAG, "The Dock's " + name + " was not put back: " + refused);
            failed.add(Setup.DOCK + "/" + name);
        }
    }

    /** The Dock's lines with {@code layouts} in place of their own. */
    @NonNull
    private static Map<String, String> lines(@NonNull DockLayoutStore store, @NonNull Map<String, String> layouts) {
        Map<String, String> next = new LinkedHashMap<>();
        for (Map.Entry<String, String> each : store.storedLines().entrySet()) {
            if (!layouts.containsKey(Setup.name(dockEntry(each.getKey())))) next.put(each.getKey(), each.getValue());
        }
        for (String text : layouts.values()) {
            for (String line : text == null ? new String[0] : text.split("\n")) {
                int at = line.indexOf(" = ");
                if (at > 0) next.put(line.substring(0, at), line.substring(at + 3));
            }
        }
        return next;
    }

    /** Has the screen show what the settings say now, as it does for a setting changed in Settings. */
    private void refresh(@NonNull Map<String, LauncherStates.Value> before, boolean styles) {
        boolean styled = false;
        for (Map.Entry<String, LauncherStates.Value> each : settings().entrySet()) {
            LauncherStates.Value old = before.get(each.getKey());
            LauncherStates.Value now = each.getValue();
            if (old == null || Objects.equals(old.value, now.value)) continue;
            LauncherSettings.applier().apply(new SettingsRegistry.Change(now.setting, old.value, now.value));
            styled |= now.setting.refresh == SettingRefresh.RESTYLE || now.setting.refresh == SettingRefresh.THEME;
        }
        // What no setting speaks for: the colours, the fonts, the keyboard's letters.
        if (styles && !styled) LauncherSettings.applier().refresh(SettingRefresh.RESTYLE);
    }

    @Nullable
    private <T> T onMain(@NonNull java.util.concurrent.Callable<T> work) {
        try {
            return main.call(work);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "The launcher's stores did not answer", e);
            return null;
        }
    }
}
