package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.dock.DockDropPolicy;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedItem;

import java.util.ArrayList;
import java.util.List;

/**
 * Writes the App deck's changes into the pin list the dock's store holds (v1's, the one store).
 * The deck shows only the pins it can draw (apps the catalogue knows, no folders), so an index on
 * the deck is not an index in the store: a change made at deck index {@code i} lands next to the
 * pin the deck shows there, and every pin the deck does not show keeps its place. Pure list work;
 * the caller loads the list and saves it back.
 */
public final class DeckPins {

    private DeckPins() {}

    /** Where the top-level app pin {@code stableId} sits in {@code stored}, or -1. */
    public static int indexOf(@NonNull List<PinnedItem> stored, @NonNull String stableId) {
        for (int i = 0; i < stored.size(); i++) {
            PinnedItem item = stored.get(i);
            if (item instanceof PinnedAppItem
                && stableId.equals(((PinnedAppItem) item).appRef.stableId())) return i;
        }
        return -1;
    }

    /**
     * The store index a pin put at deck index {@code deckIndex} goes to: before the pin the deck
     * shows there, or just after the deck's last pin for an index past them (the end of the store
     * when the deck shows none).
     *
     * @param shown the stable ids of the pins the deck shows, in order
     */
    public static int storeIndex(@NonNull List<PinnedItem> stored, @NonNull List<String> shown,
                                 int deckIndex) {
        if (deckIndex >= 0 && deckIndex < shown.size()) {
            int at = indexOf(stored, shown.get(deckIndex));
            if (at >= 0) return at;
        }
        for (int i = Math.min(deckIndex, shown.size()) - 1; i >= 0; i--) {
            int at = indexOf(stored, shown.get(i));
            if (at >= 0) return at + 1;
        }
        return stored.size();
    }

    /**
     * Pins {@code pin} at deck index {@code deckIndex}. False, and nothing changes, when the app is
     * a top-level pin already.
     */
    public static boolean insert(@NonNull List<PinnedItem> stored, @NonNull List<String> shown,
                                 int deckIndex, @NonNull PinnedAppItem pin) {
        if (indexOf(stored, pin.appRef.stableId()) >= 0) return false;
        stored.add(storeIndex(stored, shown, deckIndex), pin);
        return true;
    }

    /**
     * Moves the pin the deck shows at {@code from} so the deck shows it at {@code to}, counted in
     * the deck once it has left {@code from}. False when nothing moved.
     */
    public static boolean move(@NonNull List<PinnedItem> stored, @NonNull List<String> shown,
                               int from, int to) {
        if (from < 0 || from >= shown.size() || to < 0 || to >= shown.size() || from == to) return false;
        String id = shown.get(from);
        int at = indexOf(stored, id);
        if (at < 0) return false;
        PinnedItem pin = stored.remove(at);
        List<String> rest = new ArrayList<>(shown);
        rest.remove(from);
        stored.add(storeIndex(stored, rest, to), pin);
        return true;
    }

    /** Takes the top-level pin {@code stableId} out; where it was, or -1 when it was not there. */
    public static int remove(@NonNull List<PinnedItem> stored, @NonNull String stableId) {
        int at = indexOf(stored, stableId);
        if (at >= 0) stored.remove(at);
        return at;
    }

    /** The Undo of {@link #remove}: back at {@code index}, unless it is back already. */
    public static boolean restore(@NonNull List<PinnedItem> stored, @NonNull PinnedAppItem pin,
                                  int index) {
        if (indexOf(stored, pin.appRef.stableId()) >= 0) return false;
        stored.add(DockDropPolicy.restoreIndex(index, stored.size()), pin);
        return true;
    }
}
