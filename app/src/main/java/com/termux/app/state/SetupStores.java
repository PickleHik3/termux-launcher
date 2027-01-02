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
public final class SetupStores {
    private static final String LOG_TAG = "SetupStores";

    /** Settings in the launcher's main store. */
    static final String MAIN = "main";
    /** One field of a page's layout, as {@code layout/home/portrait/dress.status_bar}. */
    static final String LAYOUT = "layout";
    /** All rows of one of the Dock's layouts, or one button of the user's. */
    static final String DOCK = "dock";
    /** One property of termux.properties. */
    static final String PROPERTY = "property";
    /** A file of the user's under their home folder, by its path there. */
    static final String FILE = "file";
    /** The pictures on the home and the lock screen. */
    static final String WALLPAPER = "wallpaper";

    private static final String BUTTON = "button.";
    private static final String DOCK_LINE = "bar.";

    /** What of the main store belongs to the Assistant, to what programs may do, or to the wallpaper, which has a part of its own. */
    private static final List<String> NOT_MAIN = Arrays.asList("assistant_", "launcherctl_", "pane_agent_api", "terminal_osc52_", "terminal_clipboard_",
        "wallpaper_motion", "wallpaper_layered_photo", "wallpaper_lock_choice", "wallpaper_app_only", "wallpaper_read_", "live_wallpaper_", "managed_wallpaper_", "x11_", "linux_display_backend_kept", "setup_wizard", "crash_report", "plugin_error",
        "log_level", "motion_log", TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ITEMS_V2, TERMUX_APP.KEY_APP_LAUNCHER_PINNED_ITEMS_SCHEMA_VERSION);
    /** Steps an update takes once: putting one back would have it taken again. */
    private static final List<String> ONCE = Arrays.asList("migrat", "_dropped", "dock_sets", "_cues_shown", "_tips_done", "_nudged");

    /** The user's own files that say how the launcher looks and acts, under their home folder. */
    private static final List<String> FILES = Collections.unmodifiableList(Arrays.asList(
        ".termux/colors.properties", ".termux/font.ttf", ".termux/font-italic.ttf", ".termux/fonts.conf", ".termux/termux-launcher-bindings.conf",
        ".termux/launcher-theme.properties", ".termux/app-categories.conf", ".termux/keyboard/layout.xml", ".config/terl/terl.conf"));
    private static final List<String> FOLDERS = Collections.unmodifiableList(Arrays.asList(".termux/fonts.d", ".termux/theme-templates"));
    /** The launcher writes this one itself. */
    private static final String OWN_FONTS = ".termux/fonts.d/10-launcher.conf";
    private static final int FILES_MOST = 200;

    /** How a setting reads in Settings, for the words of a change. */
    public static final class Value {
        @NonNull public final SettingDeclaration setting;
        @NonNull public final String value;

        Value(@NonNull SettingDeclaration setting, @NonNull String value) {
            this.setting = setting;
            this.value = value;
        }
    }

    /** The launcher at one moment: what its stores hold, and what its settings read. */
    public static final class Look {
        @NonNull public final Setup setup;
        @NonNull public final Map<String, Value> settings;

        Look(@NonNull Setup setup, @NonNull Map<String, Value> settings) {
            this.setup = setup;
            this.settings = settings;
        }
    }

    @NonNull private final Context app;
    @NonNull private final KeptFiles kept;
    @NonNull private final File home;
    @NonNull private final LayoutSettingsAdapter.Main main;

    public SetupStores(@NonNull Context context, @NonNull KeptFiles kept) {
        this(context, kept, TermuxConstants.TERMUX_HOME_DIR, LayoutSettingsAdapter.DEVICE);
    }

    SetupStores(@NonNull Context context, @NonNull KeptFiles kept, @NonNull File home, @NonNull LayoutSettingsAdapter.Main main) {
        this.app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        this.kept = kept;
        this.home = home;
        this.main = main;
    }

    // ---- reading ----

    /** Everything as it is now. {@code pictures}: with the wallpapers, which takes longer. */
    @WorkerThread
    @NonNull
    public Look read(boolean pictures) {
        Map<String, String> entries = files();
        if (pictures) entries.putAll(SetupWallpaper.read(app, kept));
        Map<String, Value> settings = new LinkedHashMap<>();
        onMain(() -> {
            entries.putAll(stored());
            settings.putAll(settings());
            return null;
        });
        return new Look(new Setup(entries), settings);
    }

    /** What the user's own files hold, and nothing else. */
    @WorkerThread
    @NonNull
    public Setup readFiles() {
        Map<String, String> entries = files();
        properties(entries);
        return new Setup(entries);
    }

    @NonNull
    private Map<String, String> files() {
        Map<String, String> entries = new TreeMap<>();
        for (String path : paths()) {
            String held = kept.keep(new File(home, path));
            if (held != null) entries.put(FILE + "/" + path, held);
        }
        return entries;
    }

    @NonNull
    private List<String> paths() {
        List<String> paths = new ArrayList<>(FILES);
        for (String folder : FOLDERS) walk(folder, paths);
        paths.remove(OWN_FONTS);
        return paths;
    }

    private void walk(@NonNull String folder, @NonNull List<String> into) {
        File[] children = new File(home, folder).listFiles();
        if (children == null) return;
        Arrays.sort(children);
        for (File child : children) {
            if (into.size() >= FILES_MOST) return;
            String path = folder + "/" + child.getName();
            if (child.isFile()) into.add(path);
            else if (path.split("/").length < 6) walk(path, into);
        }
    }

    /** What is held in the launcher's own stores. On the main thread, where the layouts live. */
    @NonNull
    private Map<String, String> stored() {
        Map<String, String> entries = new TreeMap<>();
        for (Map.Entry<String, ?> each : prefs().getAll().entrySet()) {
            String value = carries(each.getKey()) ? SettingsBackupFormat.encoded(each.getValue()) : null;
            if (value != null) entries.put(MAIN + "/" + each.getKey(), value);
        }
        for (Map.Entry<String, String> each : LayoutStore.documents(LayoutStore.shared(app).current()).entrySet()) {
            try {
                flatten(LAYOUT + "/" + each.getKey(), new JSONObject(each.getValue()), entries);
            } catch (JSONException e) {
                Logger.logWarn(LOG_TAG, "The layout " + each.getKey() + " cannot be read: " + e.getMessage());
            }
        }
        for (Map.Entry<String, String> each : DockLayoutStore.shared(app).storedLines().entrySet()) {
            String entry = dockEntry(each.getKey());
            String line = each.getKey() + " = " + each.getValue() + "\n";
            entries.merge(entry, line, String::concat);
        }
        properties(entries);
        return entries;
    }

    private void properties(@NonNull Map<String, String> into) {
        Properties properties = TermuxPropertiesFile.load(app);
        for (String name : properties.stringPropertyNames()) into.put(PROPERTY + "/" + name, properties.getProperty(name));
    }

    /** {@code dock/home} of {@code bar.home.row.1}, {@code dock/button.deploy} of {@code bar.button.deploy}. */
    @NonNull
    private static String dockEntry(@NonNull String line) {
        String name = line.startsWith(DOCK_LINE) ? line.substring(DOCK_LINE.length()) : line;
        if (name.startsWith(BUTTON)) return DOCK + "/" + name;
        int dot = name.indexOf('.');
        return DOCK + "/" + (dot < 0 ? name : name.substring(0, dot));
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
        SettingDeclaration setting = SettingDeclarations.forPreferenceKey(key);
        return setting == null || setting.mayOffer;
    }

    @NonNull
    private SharedPreferences prefs() {
        return app.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION, Context.MODE_PRIVATE);
    }

    @NonNull
    private Map<String, Value> settings() {
        Map<String, Value> values = new LinkedHashMap<>();
        for (SettingsRegistry.Entry each : registry().list()) values.put(each.declaration.id, new Value(each.declaration, each.value));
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
    @WorkerThread
    @NonNull
    public Set<String> write(@NonNull Map<String, String> writes) {
        Set<String> failed = new TreeSet<>();
        Map<String, Map<String, String>> parts = new TreeMap<>();
        for (Map.Entry<String, String> each : writes.entrySet()) {
            parts.computeIfAbsent(Setup.part(each.getKey()), part -> new TreeMap<>()).put(Setup.name(each.getKey()), each.getValue());
        }
        Map<String, String> files = part(parts, FILE), pictures = part(parts, WALLPAPER);
        // First: a picture that is set switches on that the launcher shows the phone's, which a setting may say otherwise.
        if (!pictures.isEmpty()) for (String each : SetupWallpaper.write(app, kept, pictures)) failed.add(WALLPAPER + "/" + each);
        for (Map.Entry<String, String> each : files.entrySet()) if (!writeFile(each.getKey(), each.getValue())) failed.add(FILE + "/" + each.getKey());
        Boolean wrote = onMain(() -> {
            Map<String, Value> before = settings();
            for (Map.Entry<String, String> each : part(parts, PROPERTY).entrySet()) {
                if (each.getValue() == null) TermuxPropertiesFile.remove(app, each.getKey());
                else TermuxPropertiesFile.write(each.getKey(), each.getValue());
            }
            writeMain(part(parts, MAIN), failed);
            writeLayouts(part(parts, LAYOUT), failed);
            writeDock(part(parts, DOCK), failed);
            refresh(before, !files.isEmpty() || parts.containsKey(PROPERTY) || parts.containsKey(MAIN));
            return true;
        });
        if (wrote == null) {
            for (String entry : writes.keySet()) if (!entry.startsWith(FILE + "/") && !entry.startsWith(WALLPAPER + "/")) failed.add(entry);
        }
        return failed;
    }

    @NonNull
    private static Map<String, String> part(@NonNull Map<String, Map<String, String>> parts, @NonNull String name) {
        return parts.getOrDefault(name, Collections.emptyMap());
    }

    private boolean writeFile(@NonNull String path, @Nullable String held) {
        // Only what would have been read from there: a state is a file that someone may have edited.
        boolean known = FILES.contains(path);
        for (String folder : FOLDERS) known |= path.startsWith(folder + "/") && !path.contains("/../") && !path.endsWith("/..");
        if (!known) return false;
        File file = new File(home, path);
        try {
            if (held == null) return !file.exists() || file.delete();
            if (path.equals(FILES.get(FILES.size() - 1))) TrmxConfWatcher.takeAsApplied(app, kept.text(held));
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
                failed.add(MAIN + "/" + each.getKey());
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
            for (String field : each.getValue().keySet()) failed.add(LAYOUT + "/" + each.getKey() + "/" + field);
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
            failed.add(DOCK + "/" + name);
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
    private void refresh(@NonNull Map<String, Value> before, boolean styles) {
        boolean styled = false;
        for (Map.Entry<String, Value> each : settings().entrySet()) {
            Value old = before.get(each.getKey());
            Value now = each.getValue();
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
