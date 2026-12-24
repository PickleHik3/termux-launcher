package com.termux.app.overview;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;

/**
 * Where a held card of Overview lands ({@link StackOverviewModel}), pure: onto another card it joins
 * that pane as a tab, onto another row it moves there ({@link #stackDrop}); a whole window only moves
 * ({@link #windowDrop}).
 */
public final class OverviewDropPolicy {

    private OverviewDropPolicy() { }

    /** What letting go of a held pane card does. */
    public static final class StackDrop {
        public enum Type {
            /** Nothing changes. */
            NONE,
            /** {@link #paneId} moves to {@link #place}, last in it. */
            MOVE,
            /** {@link #paneId} joins {@link #targetId}'s tile as a tab. */
            TAB
        }

        @NonNull public final Type type;
        public final long paneId;
        /** Where a move goes; null for the other types. */
        @Nullable public final Place place;
        /** The pane a tab joins; {@link TilingStack#NO_PANE} for the other types. */
        public final long targetId;

        private StackDrop(@NonNull Type type, long paneId, @Nullable Place place, long targetId) {
            this.type = type;
            this.paneId = paneId;
            this.place = place;
            this.targetId = targetId;
        }

        static final StackDrop NOTHING = new StackDrop(Type.NONE, TilingStack.NO_PANE, null,
            TilingStack.NO_PANE);
    }

    /**
     * What dropping pane {@code held} does with the finger over row {@code row} (-1 for none) and
     * over the card of pane {@code onCard} ({@link TilingStack#NO_PANE} for none):
     * <ul>
     *   <li>onto another tiled pane's card: it joins that pane's tile as a tab, unless they are
     *   tabs of one tile already;</li>
     *   <li>onto a Float's card: never a tab (a Float has no tile); it moves to that Float's place,
     *   and in the same place nothing happens;</li>
     *   <li>onto a row's free room: it moves to that row's place, last, unless it is there already.</li>
     * </ul>
     * On Home's row, or onto a Home Float's card, it becomes a Float of the Home page in front.
     */
    @NonNull
    public static StackDrop stackDrop(@NonNull StackOverviewModel model, long held, int row, long onCard) {
        int from = model.rowOf(held);
        if (from < 0) return StackDrop.NOTHING;
        StackOverviewModel.Card target = onCard == held ? null : model.card(onCard);
        // A pane let go over its own window's card stays: it does not join that window's lit pane.
        if (target != null && target.holds(held)) target = null;
        if (target == null) return moveTo(model, held, from, row);
        int targetRow = model.rowOf(onCard);
        if (target.floating) return moveTo(model, held, from, targetRow);
        if (!model.rows().get(targetRow).takesPanes) return StackDrop.NOTHING;
        StackOverviewModel.Card heldCard = model.card(held);
        boolean sameTabs = targetRow == from && heldCard != null && heldCard.group >= 0
            && heldCard.group == target.group && target.tabs;
        return sameTabs ? StackDrop.NOTHING : new StackDrop(StackDrop.Type.TAB, held, null, onCard);
    }

    /**
     * What dropping the whole window holding pane {@code pane} (taken by its title bar) on row
     * {@code row} does: it moves, its split and name kept, last in another Workspace. Never to Home,
     * which holds Floats, not windows; nothing over its own row or none.
     */
    @NonNull
    public static StackDrop windowDrop(@NonNull StackOverviewModel model, long pane, int row) {
        int from = model.rowOf(pane);
        StackOverviewModel.Card card = model.card(pane);
        if (from < 0 || card == null || card.window == null) return StackDrop.NOTHING;
        if (row >= 0 && row < model.rows().size() && model.rows().get(row).place.isHome()) return StackDrop.NOTHING;
        return moveTo(model, pane, from, row);
    }

    /** {@code held}, standing in row {@code from}, moved to row {@code to}'s place; nothing for its own row. */
    @NonNull
    private static StackDrop moveTo(@NonNull StackOverviewModel model, long held, int from, int to) {
        if (to < 0 || to >= model.rows().size() || to == from) return StackDrop.NOTHING;
        StackOverviewModel.Row row = model.rows().get(to);
        if (!row.takesPanes) return StackDrop.NOTHING;
        return new StackDrop(StackDrop.Type.MOVE, held, row.place, TilingStack.NO_PANE);
    }

    /**
     * How far a scroller moves this frame while a held card's finger stands at {@code finger}
     * along it, its visible span {@code start} to {@code end}: toward the start (negative) or the
     * end within {@code band} of that edge, faster the deeper in, up to {@code maxStep} at the edge
     * and past it; 0 elsewhere.
     */
    public static float edgeScrollPx(float finger, float start, float end, float band, float maxStep) {
        if (band <= 0f || end - start <= 2f * band) {
            band = Math.max(0f, (end - start) / 4f);
            if (band <= 0f) return 0f;
        }
        if (finger < start + band) return -maxStep * Math.min(1f, (start + band - finger) / band);
        if (finger > end - band) return maxStep * Math.min(1f, (finger - (end - band)) / band);
        return 0f;
    }
}
