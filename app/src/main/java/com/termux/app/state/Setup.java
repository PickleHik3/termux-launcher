package com.termux.app.state;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.settings.LayoutSettingsAdapter;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * How the launcher is set up at one moment: what each of its stores holds, one entry for each thing that can be
 * changed by itself (a setting, a row of the Dock, a line of termux.properties, a picture). An entry goes by its
 * part and its name there, as {@code dock/bar.home.row.1}; what it holds is that part's own text.
 */
public final class Setup {
    /** Settings in the launcher's main store. */
    public static final String MAIN = "main";
    /** One field of a page's layout, as {@code layout/home/portrait/dress.status_bar}. */
    public static final String LAYOUT = "layout";
    /** All rows of one of the Dock's layouts, or one button of the user's. */
    public static final String DOCK = "dock";
    /** One property of termux.properties. */
    public static final String PROPERTY = "property";
    /** A file of the user's under their home folder, by its path there. */
    public static final String FILE = "file";
    /** What stands on Home's pages, and the pinned apps. */
    public static final String HOME = "home";
    /** The pictures on the home and the lock screen. */
    public static final String WALLPAPER = "wallpaper";

    /** What a file holds that is there and was not copied begins so: its length and time. It cannot be put back, and is never taken for one that is gone. */
    static final String NOT_KEPT = "?";

    /** What one entry held and holds: null where there is none. */
    public static final class Change {
        @Nullable public final String before, after;

        public Change(@Nullable String before, @Nullable String after) {
            this.before = before;
            this.after = after;
        }

        /** This change and then {@code next}. */
        @NonNull
        Change then(@NonNull Change next) {
            return new Change(before, next.after);
        }

        boolean moved() {
            return !Objects.equals(before, after);
        }

        @Override public boolean equals(Object o) {
            return o instanceof Change && Objects.equals(before, ((Change) o).before) && Objects.equals(after, ((Change) o).after);
        }

        @Override public int hashCode() {
            return Objects.hash(before, after);
        }

        @NonNull @Override public String toString() {
            return before + " → " + after;
        }
    }

    /** What is to be written, and what is left as it is because it was changed again since. */
    public static final class Way {
        /** What each entry is to hold; null for one that is to go. */
        @NonNull public final Map<String, String> writes = new TreeMap<>();
        @NonNull public final Collection<String> kept = new TreeSet<>();
        /** These cannot go back: nobody can say what they hold, or has a copy of it. */
        @NonNull public final Collection<String> cannot = new TreeSet<>();
    }

    @NonNull public final Map<String, String> entries;
    /** What is there and could not be read, as the beginnings of entries: that one of these is not in {@link #entries} says nothing. */
    @NonNull public final Collection<String> unread;

    public Setup(@NonNull Map<String, String> entries) {
        this(entries, Collections.emptyList());
    }

    public Setup(@NonNull Map<String, String> entries, @NonNull Collection<String> unread) {
        this.entries = Collections.unmodifiableMap(new TreeMap<>(entries));
        this.unread = Collections.unmodifiableCollection(new TreeSet<>(unread));
    }

    /** Whether {@code entry} was read: one that is not there is gone. */
    boolean knows(@NonNull String entry) {
        for (String each : unread) if (entry.equals(each) || entry.startsWith(each + "/")) return false;
        return true;
    }

    /** This, with what {@code last} held of the parts that could not be read now. */
    @NonNull
    public Setup or(@NonNull Setup last) {
        Map<String, String> all = new TreeMap<>(entries);
        for (Map.Entry<String, String> each : last.entries.entrySet()) if (!knows(each.getKey())) all.put(each.getKey(), each.getValue());
        // What neither of them read: one may have got to a folder, and the other to a part of it.
        Collection<String> still = new TreeSet<>();
        for (String each : unread) if (!last.knows(each)) still.add(each);
        for (String each : last.unread) if (!knows(each)) still.add(each);
        return new Setup(all, still);
    }

    /** What is otherwise in {@code after}, by entry. */
    @NonNull
    public Map<String, Change> to(@NonNull Setup after) {
        Map<String, Change> changes = new TreeMap<>();
        TreeSet<String> all = new TreeSet<>(entries.keySet());
        all.addAll(after.entries.keySet());
        for (String entry : all) {
            if (!knows(entry) || !after.knows(entry)) continue;
            Change change = new Change(entries.get(entry), after.entries.get(entry));
            // There always is a Home: one without an entry was kept by a version that had none.
            if (part(entry).equals(HOME) && (change.before == null || change.after == null)) continue;
            if (change.moved()) changes.put(entry, change);
        }
        return changes;
    }

    /**
     * One after the other: each entry from what it held first to what it held last. One that held something else when
     * {@code next} began was changed by someone else meanwhile: their value is what there is to go back to.
     */
    @NonNull
    static Map<String, Change> joined(@NonNull Map<String, Change> first, @NonNull Map<String, Change> next) {
        Map<String, Change> all = new TreeMap<>(first);
        for (Map.Entry<String, Change> each : next.entrySet()) {
            Change held = all.get(each.getKey()), change = each.getValue();
            Change both = held == null || !Objects.equals(held.after, change.before) ? change : held.then(change);
            if (both.moved()) all.put(each.getKey(), both);
            else all.remove(each.getKey());
        }
        return all;
    }

    /**
     * The way back over {@code changes} from here: an entry that still holds what its change left goes back, one that
     * someone changed since keeps what it has.
     */
    @NonNull
    public Way back(@NonNull Map<String, Change> changes) {
        Way way = new Way();
        for (Map.Entry<String, Change> each : changes.entrySet()) {
            String now = entries.get(each.getKey());
            Change change = each.getValue();
            if (!knows(each.getKey())) {
                way.cannot.add(each.getKey());
                continue;
            }
            if (Objects.equals(now, change.before)) continue;
            if (Objects.equals(now, change.after)) way.writes.put(each.getKey(), change.before);
            else way.kept.add(each.getKey());
        }
        return way;
    }

    /** The way from here to {@code whole}, whoever changed what since. */
    @NonNull
    public Way backTo(@NonNull Setup whole) {
        Way way = new Way();
        for (Map.Entry<String, Change> each : to(whole).entrySet()) {
            String now = each.getValue().before;
            // Written over or taken away it would be gone: whoever put it there, no state can bring it again.
            if (now != null && now.startsWith(NOT_KEPT)) way.cannot.add(each.getKey());
            else way.writes.put(each.getKey(), each.getValue().after);
        }
        for (String entry : whole.entries.keySet()) if (!knows(entry)) way.cannot.add(entry);
        way.cannot.addAll(whole.unread);
        return way;
    }

    /** The part an entry belongs to: {@code dock} of {@code dock/bar.home.row.1}. */
    @NonNull
    public static String part(@NonNull String entry) {
        int slash = entry.indexOf('/');
        return slash < 0 ? entry : entry.substring(0, slash);
    }

    /** Whether the setting {@code id} is one line of a part that is changed as a whole: a row of the Dock, a number of a layout. */
    public static boolean isInPart(@NonNull String id) {
        return id.startsWith(LayoutSettingsAdapter.PREFIX) || id.matches("bar\\.(home|assistant|terminal|button)\\..*");
    }

    /** Its name there. */
    @NonNull
    public static String name(@NonNull String entry) {
        return entry.substring(entry.indexOf('/') + 1);
    }
}
