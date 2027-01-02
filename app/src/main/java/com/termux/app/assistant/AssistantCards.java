package com.termux.app.assistant;

import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.registry.SettingsApplier;
import com.termux.app.chrome.LiveBlurPolicy;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The settings cards of the answers, by message, kept with their chat: each is stored as JSON in
 * its message, so reopening a chat (or restarting) shows what happened. Apply and Undo are the only
 * places the Assistant writes a setting, and both go through the registry and the applier, so the
 * launcher refreshes as it does from Settings.
 */
public final class AssistantCards {
    private static final AssistantCards SHARED = new AssistantCards();

    private final Map<Long, SettingsCard> cards = new ConcurrentHashMap<>();
    /** Messages whose card was taken away: a page may still hold the message as it was before. */
    private final java.util.Set<Long> gone = ConcurrentHashMap.newKeySet();
    @Nullable private volatile AssistantChatStore store;

    @NonNull
    public static AssistantCards shared() {
        return SHARED;
    }

    /** Where cards are saved and read back from. */
    void attach(@Nullable AssistantChatStore store) {
        this.store = store;
    }

    void put(long messageId, @NonNull SettingsCard card) {
        gone.remove(messageId);
        cards.put(messageId, card);
        persist(messageId, card);
    }

    /** Forgets a message's card, here and in the store (a retried answer starts again). */
    void remove(long messageId) {
        gone.add(messageId);
        cards.remove(messageId);
        AssistantChatStore s = store;
        if (s != null) s.setCard(messageId, null);
    }

    /**
     * Drops every card held here, with their chats. Never for a page that goes: the next one may stand already, and the one that
     * goes would bring its cards back as they were when it read the chat ({@link #adopt}).
     */
    void clear() {
        cards.clear();
    }

    /** Drops the cards of the given messages from memory, as a deleted chat's go. */
    void forget(@NonNull java.util.List<AssistantMessage> messages) {
        for (AssistantMessage m : messages) cards.remove(m.id);
    }

    /** The card of a message: from this process, else from the chat store; null when it has none. */
    @Nullable
    public SettingsCard get(long messageId) {
        SettingsCard card = cards.get(messageId);
        if (card != null) return card;
        AssistantChatStore s = store;
        AssistantMessage m = s == null ? null : s.message(messageId);
        SettingsCard stored = m == null ? null : SettingsCard.fromJson(m.card);
        if (stored != null) cards.put(messageId, stored);
        return stored;
    }

    /**
     * Brings the cards of a chat's stored messages into this process, so what happened to them
     * shows after a reopen or a restart. A card already held here is the newer one and stays, and one that was taken away does not come back.
     */
    void adopt(@NonNull java.util.List<AssistantMessage> messages) {
        for (AssistantMessage m : messages) {
            if (m.card == null || cards.containsKey(m.id) || gone.contains(m.id)) continue;
            SettingsCard stored = SettingsCard.fromJson(m.card);
            if (stored != null) cards.putIfAbsent(m.id, stored);
        }
    }

    /** Whether an applied card is held, so something may have changed from outside. */
    boolean anyApplied() {
        for (SettingsCard card : cards.values()) {
            if (card.state() == SettingsCard.State.APPLIED || card.state() == SettingsCard.State.CHANGED_SINCE) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    Map<Long, SettingsCard> all() {
        return cards;
    }

    private void persist(long messageId, @NonNull SettingsCard card) {
        AssistantChatStore s = store;
        if (s != null) s.setCard(messageId, card.toJson());
    }

    /**
     * Writes every change of the card, once. Returns false when there is no proposed card for the
     * message or the registry refused every change. A change the registry refuses is skipped.
     */
    public boolean apply(long messageId, @NonNull SettingsRegistry registry, @NonNull SettingsApplier applier) {
        SettingsCard card = get(messageId);
        if (card == null || card.kind != SettingsCard.Kind.CHANGES
            || card.state() != SettingsCard.State.PROPOSED) return false;
        List<SettingsCard.Item> items = card.items;
        boolean wrote = false;
        for (SettingsCard.Item item : card.items) {
            Made made = make(registry, applier, item.id, item.newValue);
            if (made.items.isEmpty()) continue;
            wrote = true;
            // Joined as each is written: the second change may be of a switch the first one moved.
            items = joined(items, made.items);
        }
        if (wrote) put(messageId, SettingsCard.restore(card.kind, SettingsCard.State.APPLIED, items, card.links));
        return wrote;
    }

    /** One change as the Assistant makes it: what the registry answered, and what it wrote. */
    static final class Made {
        @NonNull final SettingsRegistry.Outcome outcome;
        /** The setting itself, then what moved along with it, each as Undo needs it; empty when it was refused. One that only reads otherwise has nothing written. */
        @NonNull final List<SettingsCard.Item> items;

        private Made(@NonNull SettingsRegistry.Outcome outcome, @NonNull List<SettingsCard.Item> items) {
            this.outcome = outcome;
            this.items = items;
        }
    }

    /** Sets {@code id} as a hand in Settings would, refreshes the screen, and keeps what each setting held before. */
    @NonNull
    static Made make(@NonNull SettingsRegistry registry, @NonNull SettingsApplier applier,
                     @NonNull String id, @NonNull String value) {
        // A value that follows another shows a number it does not hold: Undo has it follow again.
        boolean followed = registry.follows(id);
        String shown = registry.shown(id);
        Map<String, String> before = new HashMap<>(), looked = registry.shownWith(id);
        for (SettingsRegistry.Change each : registry.previewAlong(id, value)) {
            before.put(each.id, registry.follows(each.id) ? SettingsRegistry.FOLLOW
                : registry.holdsOwn(each.id) ? each.oldValue : SettingsRegistry.DEFAULT);
        }
        SettingsRegistry.Outcome outcome = registry.set(id, value);
        SettingsRegistry.Change change = outcome.change();
        List<SettingsCard.Item> items = new ArrayList<>();
        if (change == null) return new Made(outcome, items);
        applier.apply(change);
        items.add(written(change, shown == null ? change.oldValue : shown,
            followed ? SettingsRegistry.FOLLOW : change.oldValue, false));
        for (SettingsRegistry.Change each : change.along) {
            String held = before.get(each.id), seen = looked.get(each.id);
            items.add(written(each, seen == null ? each.oldValue : seen, held == null ? each.oldValue : held, true));
            looked.remove(each.id);
        }
        // Held off by it, or free again: nothing was written there, and it reads otherwise in Settings all the same.
        // Before Android 13 Settings has no row for the two glass switches: nobody saw them move.
        if (!LiveBlurPolicy.offered(Build.VERSION.SDK_INT)) return new Made(outcome, items);
        Map<String, String> now = registry.shownWith(id);
        for (Map.Entry<String, String> each : looked.entrySet()) {
            String reads = now.get(each.getKey());
            SettingDeclaration other = registry.declaration(each.getKey());
            if (other == null || reads == null || reads.equals(each.getValue())) continue;
            items.add(new SettingsCard.Item(other.id, other.title, each.getValue(), reads,
                AssistantSettingsTurn.label(other, each.getValue()), AssistantSettingsTurn.label(other, reads), true));
        }
        return new Made(outcome, items);
    }

    @NonNull
    private static SettingsCard.Item written(@NonNull SettingsRegistry.Change change, @NonNull String shown,
                                             @NonNull String before, boolean along) {
        SettingsCard.Item item = new SettingsCard.Item(change.id, change.declaration.title, shown, change.newValue,
            AssistantSettingsTurn.label(change.declaration, shown),
            AssistantSettingsTurn.label(change.declaration, change.newValue), along);
        item.before = before;
        item.written = change.newValue;
        return item;
    }

    /**
     * {@code held} and then {@code written}, each setting once: one changed twice keeps its first
     * "before", and counts as asked for when it was either time. One that moved along stands below what moved it.
     */
    @NonNull
    static List<SettingsCard.Item> joined(@NonNull List<SettingsCard.Item> held, @NonNull List<SettingsCard.Item> written) {
        List<SettingsCard.Item> items = new ArrayList<>(held);
        int after = items.size();
        for (SettingsCard.Item next : written) {
            SettingsCard.Item first = null;
            for (SettingsCard.Item each : items) if (each.id.equals(next.id)) first = each;
            if (first == null) {
                if (!next.along) after = items.size();
                items.add(after++, next);
                continue;
            }
            SettingsCard.Item both = new SettingsCard.Item(next.id, next.title, first.oldValue, next.newValue,
                first.oldLabel, next.newLabel, first.along && next.along);
            both.before = first.written == null ? next.before : first.before;
            both.written = next.written == null ? first.written : next.written;
            int at = items.indexOf(first);
            items.set(at, both);
            if (!next.along) after = at + 1;
        }
        return items;
    }

    /** {@code items} with {@code id} as one that was asked for where it only moved along; {@code items} itself when it did not. */
    @NonNull
    static List<SettingsCard.Item> askedForToo(@NonNull List<SettingsCard.Item> items, @NonNull String id) {
        for (int i = 0; i < items.size(); i++) {
            SettingsCard.Item item = items.get(i);
            if (!item.along || !item.id.equals(id)) continue;
            SettingsCard.Item listed = new SettingsCard.Item(item.id, item.title, item.oldValue, item.newValue,
                item.oldLabel, item.newLabel);
            listed.before = item.before;
            listed.written = item.written;
            List<SettingsCard.Item> out = new ArrayList<>(items);
            out.set(i, listed);
            return out;
        }
        return items;
    }

    /** Closes an offered card without writing anything: it stays as "Not applied". False if it is not a proposed change. */
    public boolean decline(long messageId) {
        SettingsCard card = get(messageId);
        if (card == null || card.kind != SettingsCard.Kind.CHANGES
            || card.state() != SettingsCard.State.PROPOSED) return false;
        card.setState(SettingsCard.State.NOT_APPLIED);
        persist(messageId, card);
        return true;
    }

    /**
     * Puts back the values each setting held just before Apply, but only if every setting it wrote still holds
     * what Apply wrote. Otherwise nothing is written and the card reads "changed since". Returns
     * whether the old values are back.
     */
    public boolean undo(long messageId, @NonNull SettingsRegistry registry, @NonNull SettingsApplier applier) {
        SettingsCard card = get(messageId);
        if (card == null || card.kind != SettingsCard.Kind.CHANGES) return false;
        refresh(messageId, card, registry);
        if (card.state() != SettingsCard.State.APPLIED) return false;
        for (SettingsCard.Item item : card.items) {
            if (item.written == null) continue;
            String back = item.before != null ? item.before : item.oldValue;
            SettingsRegistry.Change change = registry.setAlone(item.id, back).change();
            if (change != null) applier.apply(change);
        }
        card.setState(SettingsCard.State.UNDONE);
        persist(messageId, card);
        return true;
    }

    /**
     * Compares an applied card with the settings now: APPLIED while each still holds what Apply
     * wrote, CHANGED_SINCE once one does not (and back, if it is set back). Returns whether the
     * card's state changed.
     */
    public boolean refresh(long messageId, @NonNull SettingsCard card, @NonNull SettingsRegistry registry) {
        return refresh(messageId, card, registry, new HashMap<>());
    }

    /** {@code missing} holds what was asked already, by setting: Android is asked once however many cards there are. */
    private boolean refresh(long messageId, @NonNull SettingsCard card, @NonNull SettingsRegistry registry,
                            @NonNull Map<String, Boolean> missing) {
        SettingsCard.State state = card.state();
        if (card.kind != SettingsCard.Kind.CHANGES
            || (state != SettingsCard.State.APPLIED && state != SettingsCard.State.CHANGED_SINCE)) return false;
        boolean same = true;
        for (SettingsCard.Item item : card.items) {
            if (item.written == null || item.isPart()) continue;
            if (!card.recorded && !item.written.equals(registry.get(item.id))) same = false;
            item.missing = missing.computeIfAbsent(item.id, id -> registry.missing(id) != null);
        }
        // Whether the saved launcher can still go back is looked at once the user taps Undo.
        if (card.recorded) return false;
        SettingsCard.State next = same ? SettingsCard.State.APPLIED : SettingsCard.State.CHANGED_SINCE;
        if (next == state) return false;
        card.setState(next);
        persist(messageId, card);
        return true;
    }

    /** {@link #refresh} for every applied card held here. */
    public void refreshAll(@NonNull SettingsRegistry registry) {
        Map<String, Boolean> missing = new HashMap<>();
        for (Map.Entry<Long, SettingsCard> e : cards.entrySet()) refresh(e.getKey(), e.getValue(), registry, missing);
    }
}
