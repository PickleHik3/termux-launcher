package com.termux.app.state;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.shared.logger.Logger;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The states of the launcher there is a way back to, the newest first and {@link #MOST} at most: for each chat that
 * changed it, what each of its answers changed; and the whole of it, for one saved by name.
 */
public final class SavedStates {
    private static final String LOG_TAG = "SavedStates";
    public static final int MOST = 10;
    private static final String ITEMS = Setup.HOME + "/" + SetupHome.ITEMS;
    private static final Pattern KEPT = Pattern.compile("[0-9a-f]{64}");

    /** What one answer of a chat changed, in the order of the answers. */
    private static final class Step {
        final long answer;
        @NonNull final Map<String, Setup.Change> changes;

        Step(long answer, @NonNull Map<String, Setup.Change> changes) {
            this.answer = answer;
            this.changes = Collections.unmodifiableMap(new TreeMap<>(changes));
        }
    }

    /** One of them. It never changes: a chat that goes on has a new one in its place. */
    public static final class State {
        @NonNull public final String id;
        /** When it was saved, or its chat last changed something. */
        public final long atMs;
        /** The chat that made the changes; 0 for one saved by name. */
        public final long chat;
        @NonNull public final String name;
        @NonNull private final List<Step> steps;
        /** All there was; null where there are changes. */
        @Nullable final Setup whole;

        private State(@NonNull String id, long atMs, long chat, @NonNull String name, @NonNull List<Step> steps, @Nullable Setup whole) {
            this.id = id;
            this.atMs = atMs;
            this.chat = chat;
            this.name = name;
            this.steps = Collections.unmodifiableList(new ArrayList<>(steps));
            this.whole = whole;
        }

        /** What was changed since it was saved, as one change. */
        @NonNull
        public Map<String, Setup.Change> changes() {
            Map<String, Setup.Change> all = Collections.emptyMap();
            for (Step each : steps) all = Setup.joined(all, each.changes);
            return all;
        }

        /** What {@code answer} changed last: what an answer after it changed again is not among it. */
        @NonNull
        Map<String, Setup.Change> changes(long answer) {
            Map<String, Setup.Change> last = Collections.emptyMap();
            for (Step each : steps) {
                if (each.answer == answer) {
                    last = Setup.joined(last, each.changes);
                } else {
                    last = new TreeMap<>(last);
                    last.keySet().removeAll(each.changes.keySet());
                }
            }
            return last;
        }

        /** All that {@code answer} changed for the user to see, by entry. */
        @NonNull
        public Collection<String> touched(long answer) {
            Collection<String> touched = new TreeSet<>();
            Map<String, Setup.Change> all = new TreeMap<>();
            for (Step each : steps) {
                if (each.answer != answer) continue;
                touched.addAll(each.changes.keySet());
                all = Setup.joined(all, each.changes);
            }
            // Android gave it the old picture as its own; nobody sees a change there.
            if (SetupWallpaper.lockKeptItsPicture(all)) touched.remove(Setup.WALLPAPER + "/" + SetupWallpaper.LOCK);
            return touched;
        }

        /** The answers that changed something that is not undone, in their order. */
        @NonNull
        public Collection<Long> answers() {
            Collection<Long> answers = new java.util.LinkedHashSet<>();
            for (Step each : steps) answers.add(each.answer);
            return answers;
        }

        @NonNull
        private State with(long atMs, @NonNull List<Step> steps) {
            return new State(id, atMs, chat, name, steps, whole);
        }
    }

    @NonNull private final File folder;
    @NonNull private final KeptFiles kept;
    /** Told of each Home that a state holds, after every change: what only they still name is theirs to keep. */
    @NonNull private final Consumer<Collection<String>> homes;
    /** Null until it was read. */
    @Nullable private List<State> states;

    SavedStates(@NonNull File folder, @NonNull KeptFiles kept, @NonNull Consumer<Collection<String>> homes) {
        this.folder = folder;
        this.kept = kept;
        this.homes = homes;
    }

    @VisibleForTesting
    SavedStates(@NonNull File folder, @NonNull KeptFiles kept) {
        this(folder, kept, texts -> { });
    }

    /** The newest first. */
    @NonNull
    public synchronized List<State> list() {
        return new ArrayList<>(read());
    }

    /** What {@code chat} changed and has not put back; null for nothing. */
    @Nullable
    public synchronized State ofChat(long chat) {
        for (State each : read()) if (chat != 0L && each.chat == chat) return each;
        return null;
    }

    /** {@code answer} of {@code chat} changed this, after whatever it changed before. */
    synchronized void changed(long chat, long answer, @NonNull Map<String, Setup.Change> changes) {
        if (changes.isEmpty()) return;
        State held = ofChat(chat);
        List<Step> steps = held == null ? new ArrayList<>() : new ArrayList<>(held.steps);
        Step last = steps.isEmpty() ? null : steps.get(steps.size() - 1);
        // An earlier answer whose command still ran stands after the later one now: that is the order things were done in.
        if (last != null && last.answer == answer) steps.set(steps.size() - 1, new Step(answer, Setup.joined(last.changes, changes)));
        else steps.add(new Step(answer, changes));
        steps.removeIf(each -> each.changes.isEmpty());
        put(held == null ? new State(UUID.randomUUID().toString(), now(), chat, "", steps, null) : held.with(now(), steps));
    }

    /** {@code gone} of what {@code answer} changed is back as it was. */
    synchronized void undone(long chat, long answer, @NonNull Collection<String> gone) {
        State held = ofChat(chat);
        if (held == null) return;
        List<Step> steps = new ArrayList<>();
        // From the last one back: what it changed before another answer changed it again is still to be undone after that.
        Collection<String> going = new TreeSet<>(gone);
        for (int i = held.steps.size() - 1; i >= 0; i--) {
            Step each = held.steps.get(i);
            Map<String, Setup.Change> left = new TreeMap<>(each.changes);
            if (each.answer == answer) left.keySet().removeAll(going);
            else going.removeAll(each.changes.keySet());
            if (!left.isEmpty()) steps.add(0, new Step(each.answer, left));
        }
        put(held.with(held.atMs, steps));
    }

    /** {@code entry} was given {@code held} again and reads {@code now}: so does every state that has it so. */
    synchronized void reads(@NonNull String entry, @Nullable String held, @Nullable String now) {
        if (held == null || held.equals(now)) return;
        for (State each : list()) {
            boolean[] met = new boolean[1];
            List<Step> steps = new ArrayList<>();
            for (Step step : each.steps) {
                Map<String, Setup.Change> changes = new TreeMap<>(step.changes);
                changes.computeIfPresent(entry, (of, change) -> {
                    met[0] |= held.equals(change.before) || held.equals(change.after);
                    return new Setup.Change(held.equals(change.before) ? now : change.before, held.equals(change.after) ? now : change.after);
                });
                steps.add(new Step(step.answer, changes));
            }
            Setup whole = each.whole;
            if (whole != null && held.equals(whole.entries.get(entry))) {
                Map<String, String> entries = new TreeMap<>(whole.entries);
                if (now == null) entries.remove(entry);
                else entries.put(entry, now);
                whole = new Setup(entries, whole.unread);
                met[0] = true;
            }
            if (met[0]) put(new State(each.id, each.atMs, each.chat, each.name, steps, whole));
        }
    }

    /** Saves {@code whole} as {@code name}, in place of one that has the name. */
    @NonNull
    synchronized State save(@NonNull String name, @NonNull Setup whole) {
        for (State each : list()) if (each.whole != null && each.name.equals(name)) remove(each.id);
        State state = new State(UUID.randomUUID().toString(), now(), 0L, name, Collections.emptyList(), whole);
        put(state);
        return state;
    }

    synchronized void remove(@NonNull String id) {
        read().removeIf(each -> each.id.equals(id));
        new File(folder, id + ".json").delete();
    }

    /** Two saved within one millisecond keep their order. */
    private long now() {
        long now = System.currentTimeMillis();
        for (State each : read()) now = Math.max(now, each.atMs + 1);
        return now;
    }

    private void put(@NonNull State state) {
        List<State> all = read();
        all.removeIf(each -> each.id.equals(state.id));
        if (state.whole == null && state.steps.isEmpty()) {
            remove(state.id);
            return;
        }
        all.add(state);
        all.sort(Comparator.comparingLong((State each) -> each.atMs).reversed());
        write(state);
        while (all.size() > MOST) remove(all.get(all.size() - 1).id);
        prune();
    }

    /** {@code state} is being put back: its files stay, though one saved meanwhile may take its place among the ten. */
    synchronized void hold(@NonNull State state) {
        Collection<String> used = new TreeSet<>();
        uses(state, used);
        kept.hold(used);
    }

    private void prune() {
        Collection<String> used = new TreeSet<>();
        for (State each : read()) uses(each, used);
        kept.prune(used);
        Collection<String> texts = new TreeSet<>();
        for (State each : read()) {
            if (each.whole != null && each.whole.entries.containsKey(ITEMS)) texts.add(each.whole.entries.get(ITEMS));
            for (Step step : each.steps) {
                Setup.Change home = step.changes.get(ITEMS);
                if (home != null) texts.addAll(Arrays.asList(home.before, home.after));
            }
        }
        homes.accept(texts);
    }

    private static void uses(@NonNull State state, @NonNull Collection<String> into) {
        if (state.whole != null) for (String value : state.whole.entries.values()) uses(value, into);
        for (Step step : state.steps) {
            for (Setup.Change change : step.changes.values()) {
                uses(change.before, into);
                uses(change.after, into);
            }
        }
    }

    private static void uses(@Nullable String value, @NonNull Collection<String> into) {
        if (value == null || value.length() < 64) return;
        for (Matcher at = KEPT.matcher(value); at.find(); ) into.add(at.group());
    }

    // ---- on disk ----

    @NonNull
    private List<State> read() {
        if (states != null) return states;
        List<State> all = new ArrayList<>();
        File[] files = folder.listFiles((dir, name) -> name.endsWith(".json"));
        for (int i = 0; files != null && i < files.length; i++) {
            try {
                all.add(read(new JSONObject(new String(Files.readAllBytes(files[i].toPath()), StandardCharsets.UTF_8))));
            } catch (IOException | JSONException e) {
                Logger.logWarn(LOG_TAG, "A saved state cannot be read: " + e.getMessage());
            }
        }
        all.sort(Comparator.comparingLong((State each) -> each.atMs).reversed());
        states = all;
        return all;
    }

    private void write(@NonNull State state) {
        File staged = new File(folder, "." + state.id);
        try {
            Files.createDirectories(folder.toPath());
            Files.write(staged.toPath(), json(state).toString().getBytes(StandardCharsets.UTF_8));
            if (!staged.renameTo(new File(folder, state.id + ".json"))) throw new IOException("It could not be renamed");
        } catch (IOException | JSONException e) {
            // It is held here all the same, for as long as the launcher runs.
            Logger.logError(LOG_TAG, "A state could not be saved: " + e.getMessage());
            staged.delete();
        }
    }

    @NonNull
    private static JSONObject json(@NonNull State state) throws JSONException {
        JSONObject out = new JSONObject().put("v", 1).put("id", state.id).put("at", state.atMs).put("chat", state.chat).put("name", state.name);
        if (state.whole != null) out.put("whole", new JSONObject(state.whole.entries)).put("unread", new JSONArray(state.whole.unread));
        JSONArray steps = new JSONArray();
        for (Step step : state.steps) {
            JSONObject changes = new JSONObject();
            for (Map.Entry<String, Setup.Change> each : step.changes.entrySet()) {
                JSONObject change = new JSONObject();
                // One that is left out held nothing.
                if (each.getValue().before != null) change.put("before", each.getValue().before);
                if (each.getValue().after != null) change.put("after", each.getValue().after);
                changes.put(each.getKey(), change);
            }
            steps.put(new JSONObject().put("answer", step.answer).put("changes", changes));
        }
        return out.put("steps", steps);
    }

    @NonNull
    private static State read(@NonNull JSONObject from) throws JSONException {
        List<Step> steps = new ArrayList<>();
        JSONArray kept = from.getJSONArray("steps");
        for (int i = 0; i < kept.length(); i++) {
            JSONObject changes = kept.getJSONObject(i).getJSONObject("changes");
            Map<String, Setup.Change> read = new TreeMap<>();
            for (Iterator<String> each = changes.keys(); each.hasNext(); ) {
                String entry = each.next();
                JSONObject change = changes.getJSONObject(entry);
                read.put(entry, new Setup.Change(change.has("before") ? change.getString("before") : null, change.has("after") ? change.getString("after") : null));
            }
            steps.add(new Step(kept.getJSONObject(i).getLong("answer"), read));
        }
        Setup whole = null;
        if (from.has("whole")) {
            JSONObject held = from.getJSONObject("whole");
            Map<String, String> entries = new TreeMap<>();
            for (Iterator<String> each = held.keys(); each.hasNext(); ) {
                String entry = each.next();
                entries.put(entry, held.getString(entry));
            }
            Collection<String> unread = new TreeSet<>();
            JSONArray parts = from.optJSONArray("unread");
            for (int i = 0; parts != null && i < parts.length(); i++) unread.add(parts.getString(i));
            whole = new Setup(entries, unread);
        }
        return new State(from.getString("id"), from.getLong("at"), from.getLong("chat"), from.getString("name"), steps, whole);
    }
}
