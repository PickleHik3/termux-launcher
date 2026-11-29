package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.overview.CardGeometry;
import com.termux.app.overview.StackOverviewModel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntToLongFunction;

/**
 * The Switcher's chips (Terl spec B), pure: one per place of a {@link StackOverviewModel}, top to
 * bottom, each window a slot in its place in the chip's card area as the Overview lays it out
 * (columns side by side, stacked windows top over bottom), a tab group as one slot (its focused or
 * first tab) carrying a tab mark. The slots' order is the row's mark order: the sideways steps'.
 */
public final class SwitcherChips {

    /** One window's card in a chip, in the chip's card area px. */
    public static final class Slot {
        @NonNull public final StackOverviewModel.Card card;
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;
        /** It stands for a tab group. */
        public final boolean tabs;

        Slot(@NonNull StackOverviewModel.Card card, float left, float top, float right, float bottom,
             boolean tabs) {
            this.card = card;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.tabs = tabs;
        }
    }

    /** One place's chip. */
    public static final class Chip {
        @NonNull public final StackOverviewModel.Row row;
        @NonNull public final List<Slot> slots;
        /** The place's focused window's slot; -1 for none. */
        public final int focused;
        /** Windows left out because their cards would be under the minimum width; 0 for none. */
        public final int more;

        Chip(@NonNull StackOverviewModel.Row row, @NonNull List<Slot> slots, int focused, int more) {
            this.row = row;
            this.slots = Collections.unmodifiableList(slots);
            this.focused = focused;
            this.more = more;
        }
    }

    private SwitcherChips() {}

    /**
     * The chips for {@code model}, cards laid out in an area {@code areaW} x {@code areaH} with
     * {@code gap} between them; {@code focusedOf} gives a Workspace's focused window id by number.
     * A chip with a card under {@code minW} shows only the cards around its focused one, evenly
     * across the area less {@code countW} (room for the "+N" count) and counts the rest in
     * {@link Chip#more}.
     */
    @NonNull
    public static List<Chip> of(@NonNull StackOverviewModel model, float areaW, float areaH,
                                float gap, float minW, float countW,
                                @NonNull IntToLongFunction focusedOf) {
        List<Chip> chips = new ArrayList<>();
        for (StackOverviewModel.Row row : model.rows()) {
            List<Slot> slots = new ArrayList<>();
            long focusedId = row.isHome() ? -1L : focusedOf.applyAsLong(row.place.workspaceNumber());
            int focused = -1;
            if (!row.isHome()) {
                for (int i = 0; i < row.cards.size(); i++) {
                    StackOverviewModel.Card card = row.cards.get(i);
                    int shown = shownOfGroup(row.cards, card, focusedId);
                    if (shown != i) continue;
                    Slot slot = slot(card, areaW, areaH, gap);
                    if (slot == null) continue;
                    if (card.windowId == focusedId || containsFocused(row.cards, card, focusedId)) {
                        focused = slots.size();
                    }
                    slots.add(slot);
                }
            }
            if (focused < 0 && !slots.isEmpty()) focused = 0;
            int more = 0;
            if (narrowest(slots) < minW && slots.size() > 1) {
                int k = Math.max(1, (int) Math.floor((areaW - countW + gap) / (minW + gap)));
                if (k < slots.size()) {
                    int start = around(slots.size(), focused, k);
                    float w = Math.max(1f, (areaW - countW - gap * (k - 1)) / k);
                    List<Slot> kept = new ArrayList<>(k);
                    for (int i = 0; i < k; i++) {
                        Slot old = slots.get(start + i);
                        float left = i * (w + gap);
                        kept.add(new Slot(old.card, left, 0f, left + w, areaH, old.tabs));
                    }
                    more = slots.size() - k;
                    focused -= start;
                    slots = kept;
                }
            }
            chips.add(new Chip(row, slots, focused, more));
        }
        return Collections.unmodifiableList(chips);
    }

    private static float narrowest(@NonNull List<Slot> slots) {
        float min = Float.MAX_VALUE;
        for (Slot slot : slots) min = Math.min(min, slot.right - slot.left);
        return min;
    }

    /** The first of {@code k} consecutive of {@code n} that centres on {@code focused}, kept inside 0..n-k. */
    static int around(int n, int focused, int k) {
        return Math.max(0, Math.min(n - k, focused - (k - 1) / 2));
    }

    /** The index of the card a tab group shows: its focused tab, else its first; the card itself when not in tabs. */
    static int shownOfGroup(@NonNull List<StackOverviewModel.Card> cards,
                            @NonNull StackOverviewModel.Card card, long focusedId) {
        int self = cards.indexOf(card);
        if (!card.tabs || card.group < 0) return self;
        int first = -1;
        for (int i = 0; i < cards.size(); i++) {
            StackOverviewModel.Card c = cards.get(i);
            if (!c.tabs || c.group != card.group) continue;
            if (c.windowId == focusedId) return i;
            if (first < 0) first = i;
        }
        return first < 0 ? self : first;
    }

    private static boolean containsFocused(@NonNull List<StackOverviewModel.Card> cards,
                                           @NonNull StackOverviewModel.Card card, long focusedId) {
        if (!card.tabs || card.group < 0) return false;
        for (StackOverviewModel.Card c : cards) {
            if (c.tabs && c.group == card.group && c.windowId == focusedId) return true;
        }
        return false;
    }

    /** A card's lit pane in the area: where its window stands in its Workspace. */
    private static Slot slot(@NonNull StackOverviewModel.Card card, float areaW, float areaH, float gap) {
        List<CardGeometry.PaneBox> panes = CardGeometry.workspace(card.facts, areaW, areaH, gap,
            Float.MAX_VALUE, 0f, Float.MAX_VALUE);
        for (int i = 0; i < panes.size(); i++) {
            CardGeometry.PaneBox box = panes.get(i);
            if (box.pane.active) return new Slot(card, box.left, box.top, box.right, box.bottom, card.tabs);
        }
        return panes.isEmpty() ? null : new Slot(card, 0f, 0f, areaW, areaH, card.tabs);
    }

    /** Each chip's slot count and focused slot, as {@link SwitcherGesture} takes them. */
    @NonNull
    public static int[][] counts(@NonNull List<Chip> chips) {
        int[] windows = new int[chips.size()];
        int[] focused = new int[chips.size()];
        for (int i = 0; i < chips.size(); i++) {
            windows[i] = chips.get(i).slots.size();
            focused[i] = chips.get(i).focused;
        }
        return new int[][] {windows, focused};
    }
}
