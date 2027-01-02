package com.termux.app.state;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingDeclarations;

import java.io.File;
import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/** A launcher that is a map of entries, for the tests of what is saved of it and put back. */
public final class FakeLauncher implements LauncherStates.Stores {
    public final Map<String, String> held = new TreeMap<>();
    /** Cannot be written. */
    public final Collection<String> stuck = new TreeSet<>();
    /** What a value written reads as, where that is another. */
    public final Map<String, String> repacked = new TreeMap<>();
    /** So many more looks are answered; the ones after are not, as while the launcher is drawn anew. */
    public int answers = Integer.MAX_VALUE;
    /** These are there and do not say what they hold. */
    public final Collection<String> unread = new TreeSet<>();
    private final File folder;
    private final KeptFiles kept;

    public FakeLauncher(@NonNull File folder) {
        this.folder = folder;
        kept = new KeptFiles(new File(folder, "files"));
    }

    /** As the launcher has them after a start. */
    @NonNull
    public LauncherStates states() {
        return new LauncherStates(this, new SavedStates(folder, kept));
    }

    public void set(@NonNull String entry, @Nullable String value) {
        if (value == null) held.remove(entry);
        else held.put(entry, value);
    }

    /** The entry a setting of the main store lies in. */
    @NonNull
    public static String entry(@NonNull String id) {
        for (SettingDeclaration each : SettingDeclarations.ALL) if (each.id.equals(id)) return Setup.MAIN + "/" + each.key;
        throw new AssertionError(id);
    }

    @NonNull @Override public LauncherStates.Look read(boolean pictures) throws LauncherStates.Unread {
        if (answers <= 0) throw new LauncherStates.Unread(null);
        answers--;
        Map<String, String> seen = new TreeMap<>(held);
        if (!pictures) seen.keySet().removeIf(each -> each.startsWith("wallpaper/"));
        Map<String, LauncherStates.Value> settings = new TreeMap<>();
        for (SettingDeclaration each : SettingDeclarations.ALL) {
            String value = held.get(Setup.MAIN + "/" + each.key);
            if (value != null) settings.put(each.id, new LauncherStates.Value(each, value, value));
        }
        return new LauncherStates.Look(seen(seen), settings);
    }

    @NonNull @Override public Setup readFiles() {
        Map<String, String> seen = new TreeMap<>(held);
        seen.keySet().removeIf(each -> !each.startsWith("file/"));
        return seen(seen);
    }

    private Setup seen(Map<String, String> entries) {
        for (String part : unread) entries.keySet().removeIf(each -> each.startsWith(part + "/"));
        return new Setup(entries, unread);
    }

    @Nullable @Override public String keep(@NonNull File file) {
        return kept.keep(file);
    }

    /** The copy of {@code held} is {@code days} old. */
    public void ages(@NonNull String held, int days) {
        if (!kept.at(held).setLastModified(System.currentTimeMillis() - days * 24L * 60 * 60 * 1000)) throw new AssertionError(held);
    }

    @NonNull @Override public Collection<String> write(@NonNull Map<String, String> writes) {
        Collection<String> failed = new TreeSet<>();
        for (Map.Entry<String, String> each : writes.entrySet()) {
            String held = each.getValue();
            // A file goes back from its copy.
            if (stuck.contains(each.getKey()) || held != null && held.matches("[0-9a-f]{64}") && !kept.at(held).isFile()) failed.add(each.getKey());
            else set(each.getKey(), each.getValue() == null ? null : repacked.getOrDefault(each.getValue(), each.getValue()));
        }
        return failed;
    }
}
