package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What the Assistant shows for a settings request: the changes it offers (one Apply for all), the
 * Settings rows it links to for settings it may not change itself, or "No matching setting" with a
 * link into Settings search. Built by the app from checked values; nothing here is the model's text.
 */
public final class SettingsCard {

    public enum Kind { CHANGES, LINKS, NO_MATCH }

    /**
     * The words stored as a no-match answer's text. The engine has no resources, so this constant is
     * the source and {@code assistant_card_no_match} in strings_assistant.xml mirrors it (a test
     * keeps them equal).
     */
    public static final String NO_MATCH_TEXT = "No matching setting";

    /**
     * Where the card is: offered, applied (Undo works), undone, or applied and then changed from
     * outside, which is when Undo no longer can. NOT_APPLIED is an offer the person declined (Not now);
     * the first stored cards never hold it and still read back.
     */
    public enum State { PROPOSED, APPLIED, UNDONE, CHANGED_SINCE, NOT_APPLIED }

    /**
     * One change: the setting's title and what it goes from and to, in the declaration's English, as
     * the model reads them. The person reads Settings' own words for them.
     */
    public static final class Item {
        @NonNull public final String id;
        @NonNull public final String title;
        @NonNull public final String oldValue;
        @NonNull public final String newValue;
        @NonNull public final String oldLabel;
        @NonNull public final String newLabel;
        /** What Apply wrote, as the registry holds it; null while this change was not written. */
        @Nullable public volatile String written;
        /** What the setting held just before Apply wrote it, or "follow"; what Undo puts back. Null until applied. */
        @Nullable public volatile String before;
        /**
         * It moved along with a setting that was asked for (Reduce idle activity goes off for Glass
         * refraction): a line of its own under that one, and Undo puts it back.
         */
        public final boolean along;
        /** It was written, and shows nothing until Android gives what it takes: notification access, for the dots. Not stored. */
        volatile boolean missing;

        Item(@NonNull String id, @NonNull String title, @NonNull String oldValue, @NonNull String newValue,
             @NonNull String oldLabel, @NonNull String newLabel) {
            this(id, title, oldValue, newValue, oldLabel, newLabel, false);
        }

        Item(@NonNull String id, @NonNull String title, @NonNull String oldValue, @NonNull String newValue,
             @NonNull String oldLabel, @NonNull String newLabel, boolean along) {
            this.along = along;
            this.id = id;
            this.title = title;
            this.oldValue = oldValue;
            this.newValue = newValue;
            this.oldLabel = oldLabel;
            this.newLabel = newLabel;
        }

        /**
         * Whether anything moved that the user can see. Live blur is held off by Reduce idle activity and reads Off
         * before and after the two change places: it is kept for Undo alone.
         */
        boolean moved() {
            return !along || !oldValue.equals(newValue);
        }

        /** It is no setting with a value to show: the Dock, a page's layout, the wallpaper, a file. */
        boolean isPart() {
            return SettingsCard.isPart(id);
        }

        /** "Text size: 100 → 120". */
        @NonNull
        public String line() {
            return isPart() ? title : title + ": " + oldLabel + " → " + newLabel;
        }
    }

    /**
     * A link to Settings search; {@code title} is the setting it stands for ("" for the user's own
     * words). The title is the declaration's English, as the model reads it: what the person reads,
     * and Settings is searched for, is the name Settings has for {@code id}.
     */
    public static final class Link {
        /** The setting's id; empty for the user's own words, and in a card stored before links had one. */
        @NonNull public final String id;
        @NonNull public final String title;
        @NonNull public final String query;

        Link(@NonNull String id, @NonNull String title, @NonNull String query) {
            this.id = id;
            this.title = title;
            this.query = query;
        }
    }

    /** Whether the line {@code id} stands for a part of the launcher and no setting: "dock/all", where a setting's has dots. */
    static boolean isPart(@NonNull String id) {
        return id.indexOf('/') >= 0;
    }

    @NonNull public final Kind kind;
    @NonNull public final List<Item> items;
    @NonNull public final List<Link> links;
    private volatile State state = State.PROPOSED;
    /** The launcher was saved before these changes ({@code LauncherStates}): Undo puts back what was there, and may leave some. */
    public final boolean recorded;
    /** What was not put back, by id: it was changed again since. */
    @NonNull public final List<String> left;
    /** What could not be put back, by id. */
    @NonNull public final List<String> failed;

    private SettingsCard(@NonNull Kind kind, @NonNull List<Item> items, @NonNull List<Link> links) {
        this(kind, items, links, false, Collections.emptyList(), Collections.emptyList());
    }

    private SettingsCard(@NonNull Kind kind, @NonNull List<Item> items, @NonNull List<Link> links, boolean recorded, @NonNull List<String> left,
                         @NonNull List<String> failed) {
        this.kind = kind;
        this.items = Collections.unmodifiableList(items);
        this.links = Collections.unmodifiableList(links);
        this.recorded = recorded;
        this.left = Collections.unmodifiableList(left);
        this.failed = Collections.unmodifiableList(failed);
    }

    @NonNull
    static SettingsCard changes(@NonNull List<Item> items, @NonNull List<Link> links) {
        return new SettingsCard(Kind.CHANGES, new ArrayList<>(items), new ArrayList<>(links));
    }

    @NonNull
    static SettingsCard links(@NonNull List<Link> links) {
        return new SettingsCard(Kind.LINKS, new ArrayList<>(), new ArrayList<>(links));
    }

    @NonNull
    static SettingsCard noMatch(@NonNull String message) {
        List<Link> one = new ArrayList<>();
        one.add(new Link("", "", message));
        return new SettingsCard(Kind.NO_MATCH, new ArrayList<>(), one);
    }

    /** A card read back from its stored form. */
    @NonNull
    static SettingsCard restore(@NonNull Kind kind, @NonNull State state, @NonNull List<Item> items,
                                @NonNull List<Link> links) {
        SettingsCard card = new SettingsCard(kind, new ArrayList<>(items), new ArrayList<>(links));
        card.state = state;
        return card;
    }

    /** What an answer changed of the launcher, which was saved before. */
    @NonNull
    static SettingsCard recorded(@NonNull State state, @NonNull List<Item> items, @NonNull List<Link> links) {
        return recorded(state, items, links, Collections.emptyList(), Collections.emptyList());
    }

    /** As {@link #recorded(State, List, List)}; {@code left} is what stayed when it was put back, {@code failed} what could not be. */
    @NonNull
    static SettingsCard recorded(@NonNull State state, @NonNull List<Item> items, @NonNull List<Link> links, @NonNull List<String> left, @NonNull List<String> failed) {
        SettingsCard card = new SettingsCard(Kind.CHANGES, new ArrayList<>(items), new ArrayList<>(links), true, new ArrayList<>(left), new ArrayList<>(failed));
        card.state = state;
        return card;
    }

    /** The card as stored with its message. */
    @NonNull
    public String toJson() {
        try {
            JSONArray itemArray = new JSONArray();
            for (Item item : items) {
                JSONObject o = new JSONObject().put("id", item.id).put("title", item.title)
                    .put("old", item.oldValue).put("new", item.newValue)
                    .put("oldLabel", item.oldLabel).put("newLabel", item.newLabel);
                String w = item.written;
                if (w != null) o.put("written", w);
                String b = item.before;
                if (b != null) o.put("before", b);
                if (item.along) o.put("along", true);
                itemArray.put(o);
            }
            JSONArray linkArray = new JSONArray();
            for (Link link : links) {
                linkArray.put(new JSONObject().put("id", link.id).put("title", link.title).put("query", link.query));
            }
            return new JSONObject().put("v", 1).put("kind", kind.name()).put("state", state.name())
                .put("items", itemArray).put("links", linkArray).put("recorded", recorded).put("left", new JSONArray(left)).put("failed", new JSONArray(failed)).toString();
        } catch (JSONException e) {
            return "";
        }
    }

    /** Reads a stored card; null for anything that is not one, so an old or damaged chat still loads. */
    @Nullable
    public static SettingsCard fromJson(@Nullable String json) {
        if (json == null || json.isEmpty()) return null;
        try {
            JSONObject o = new JSONObject(json);
            Kind kind = Kind.valueOf(o.getString("kind"));
            State state = State.valueOf(o.getString("state"));
            List<Item> items = new ArrayList<>();
            JSONArray itemArray = o.optJSONArray("items");
            for (int i = 0; itemArray != null && i < itemArray.length(); i++) {
                JSONObject e = itemArray.getJSONObject(i);
                Item item = new Item(e.getString("id"), e.getString("title"), e.getString("old"),
                    e.getString("new"), e.getString("oldLabel"), e.getString("newLabel"), e.optBoolean("along"));
                item.written = e.has("written") ? e.getString("written") : null;
                item.before = e.has("before") ? e.getString("before") : null;
                items.add(item);
            }
            List<Link> links = new ArrayList<>();
            JSONArray linkArray = o.optJSONArray("links");
            for (int i = 0; linkArray != null && i < linkArray.length(); i++) {
                JSONObject e = linkArray.getJSONObject(i);
                links.add(new Link(e.optString("id"), e.getString("title"), e.getString("query")));
            }
            if (!o.optBoolean("recorded")) return restore(kind, state, items, links);
            return recorded(state, items, links, strings(o.optJSONArray("left")), strings(o.optJSONArray("failed")));
        } catch (JSONException | IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * The one line the model sees of this card in a later request: what was applied. Null for a card
     * that changed nothing (offered, undone, links), whose content is not sent back.
     */
    @Nullable
    public String note() {
        if (kind != Kind.CHANGES || (state != State.APPLIED && state != State.CHANGED_SINCE)) return null;
        StringBuilder out = new StringBuilder("Applied: ");
        boolean any = false;
        for (Item item : items) {
            // One that moved along may have nothing written; one that was asked for was refused then.
            if (item.written == null && !item.along || !item.moved()) continue;
            if (any) out.append("; ");
            out.append(item.line());
            any = true;
        }
        return any ? out.toString() : null;
    }

    /** Its changes were made, whatever has become of them since. */
    boolean isApplied() {
        return kind == Kind.CHANGES && state != State.PROPOSED && state != State.NOT_APPLIED;
    }

    @NonNull
    public State state() {
        return state;
    }

    @NonNull
    private static List<String> strings(@Nullable JSONArray array) throws JSONException {
        List<String> strings = new ArrayList<>();
        for (int i = 0; array != null && i < array.length(); i++) strings.add(array.getString(i));
        return strings;
    }

    void setState(@NonNull State next) {
        state = next;
    }

    /** What makes the row draw differently: kind, state, size, and what is missing. */
    @NonNull
    public String signature() {
        StringBuilder out = new StringBuilder(kind + "/" + state + "/" + items.size() + "/" + links.size() + "/" + left.size() + "/" + failed.size());
        for (Item item : items) if (isMissing(item)) out.append("/").append(item.id);
        return out.toString();
    }

    /** Whether the card says of {@code item} that it shows nothing yet. */
    boolean isMissing(@NonNull Item item) {
        return item.missing && (state == State.APPLIED || state == State.CHANGED_SINCE);
    }

    /**
     * The words stored for a guided answer: the changes it offered, one per line. What moved along
     * came after they were stored, and is only on the card.
     */
    @NonNull
    public String summary() {
        if (kind == Kind.NO_MATCH) return NO_MATCH_TEXT;
        StringBuilder out = new StringBuilder();
        for (Item item : items) {
            if (item.along) continue;
            if (out.length() > 0) out.append('\n');
            out.append(item.line());
        }
        for (Link link : links) {
            if (out.length() > 0) out.append('\n');
            out.append(link.title);
        }
        return out.toString();
    }
}
