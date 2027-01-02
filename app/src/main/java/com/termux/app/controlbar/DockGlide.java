package com.termux.app.controlbar;

import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockItem;

import java.util.ArrayList;
import java.util.List;

/**
 * The Dock's items on their way from where they stood to where a change put them, while others part
 * for one that is carried. Everything is placed once, at the end; each item is then drawn where it is
 * on its way ({@link Piece#box}), so no frame lays anything out.
 */
final class DockGlide {

    /** One item and the cells it stands on. */
    static final class Piece {
        @NonNull final DockItem item;
        @NonNull final RectF to;
        /** Where it came from; {@link #to} for one that stood nowhere before. */
        @NonNull RectF from;
        /** Where it is on this frame. */
        @NonNull final RectF box = new RectF();
        /** Let go by a finger: it sets out from there on the screen, wherever the Dock itself went meanwhile. */
        boolean landed;

        Piece(@NonNull DockItem item, @NonNull RectF to) {
            this.item = item;
            this.to = to;
            this.from = to;
            box.set(to);
        }

        /** How far across its drawing stands from where it was placed: held by the side that does not move. */
        float dx() {
            return Math.abs(from.right - to.right) < 0.5f ? 0f : box.left - to.left;
        }

        /** How far down: by the middle, where an item is drawn whatever its row's height. */
        float dy() {
            return box.centerY() - to.centerY();
        }
    }

    @NonNull private List<Piece> mPieces = new ArrayList<>();
    /** The plates' and the dividers' ways, beside the lists they are drawn from; null for one that stands. */
    @NonNull private RectF[] mPlatesFrom = new RectF[0];
    /** Which plates came with what was let go: they set out from the finger with it. */
    @NonNull private boolean[] mPlatesLanded = new boolean[0];
    @NonNull private RectF[] mRulesFrom = new RectF[0];
    private final RectF mKept = new RectF();
    private float mAt = 1f;

    boolean running() {
        return mAt < 1f;
    }

    @NonNull
    List<Piece> pieces() {
        return mPieces;
    }

    /** Where everything is on this frame, to begin the next way from: a new change turns them mid-way. */
    @NonNull
    static List<Piece> standing(@NonNull DockGlide glide, @NonNull List<Piece> placed) {
        return glide.running() ? glide.mPieces : placed;
    }

    /**
     * Sets out from {@code before} to {@code after}; {@code plates} and {@code rules} are those placed
     * now, the others those before. False when nothing moves.
     */
    boolean begin(@NonNull List<Piece> before, @NonNull List<Piece> after, @NonNull List<RectF> platesBefore,
                  @NonNull List<RectF> plates, @NonNull List<RectF> rulesBefore, @NonNull List<RectF> rules) {
        boolean moves = false;
        boolean[] taken = new boolean[before.size()];
        for (Piece piece : after) {
            int was = match(before, taken, piece.item);
            if (was < 0) continue;
            taken[was] = true;
            piece.from = new RectF(before.get(was).box);
            piece.landed = before.get(was).landed;
            moves |= !piece.from.equals(piece.to);
        }
        mPlatesFrom = new RectF[plates.size()];
        mPlatesLanded = new boolean[plates.size()];
        for (int i = 0; i < mPlatesFrom.length; i++) {
            RectF carried = plateLanded(plates.get(i), after);
            mPlatesLanded[i] = carried != null;
            mPlatesFrom[i] = carried != null ? carried : plateBefore(plates.get(i), after, platesBefore);
        }
        mRulesFrom = new RectF[rules.size()];
        if (rulesBefore.size() == rules.size()) {
            for (int i = 0; i < mRulesFrom.length; i++) mRulesFrom[i] = new RectF(rulesBefore.get(i));
        }
        mPieces = after;
        at(moves ? 0f : 1f);
        return moves;
    }

    /** The item of {@code before} that {@code item} was: the same button or block, the first not taken. */
    static int match(@NonNull List<Piece> before, @NonNull boolean[] taken, @NonNull DockItem item) {
        for (int i = 0; i < before.size(); i++) {
            DockItem was = before.get(i).item;
            if (!taken[i] && was.height() == item.height() && same(was, item)) return i;
        }
        return -1;
    }

    /** Whether the two are the same button or block, wherever each stands. */
    static boolean same(@NonNull DockItem was, @NonNull DockItem item) {
        return item.isBlock() ? was.block() == item.block() : !was.isBlock() && item.button().equals(was.button());
    }

    /** Where {@code plate} set out when all that stands on it was let go (a whole group): round them; else null. */
    @Nullable
    private static RectF plateLanded(@NonNull RectF plate, @NonNull List<Piece> after) {
        RectF from = null;
        RectF to = null;
        for (Piece piece : after) {
            if (!plate.contains(piece.to.centerX(), piece.to.centerY())) continue;
            if (!piece.landed) return null;
            if (from == null || to == null) {
                from = new RectF(piece.from);
                to = new RectF(piece.to);
            } else {
                from.union(piece.from);
                to.union(piece.to);
            }
        }
        if (from == null || to == null) return null;
        from.set(from.left + plate.left - to.left, from.top + plate.top - to.top,
            from.right + plate.right - to.right, from.bottom + plate.bottom - to.bottom);
        return from;
    }

    /** The plate an item standing on {@code plate} now stood on before, or null when it stood on none. */
    @Nullable
    private static RectF plateBefore(@NonNull RectF plate, @NonNull List<Piece> after, @NonNull List<RectF> before) {
        for (Piece piece : after) {
            // What was let go says where the finger was, not where the plate it joined stood.
            if (piece.landed || !plate.contains(piece.to.centerX(), piece.to.centerY())) continue;
            for (RectF was : before) {
                if (was.contains(piece.from.centerX(), piece.from.centerY())) return new RectF(was);
            }
        }
        return null;
    }

    /** {@code f} of the way, 1 there. */
    void at(float f) {
        mAt = f;
        for (Piece piece : mPieces) between(piece.from, piece.to, f, piece.box);
    }

    /** The Dock moved by ({@code -dx}, {@code -dy}) since the items on their way were let go: they stay under the finger. */
    void settleLanded(float dx, float dy) {
        for (Piece piece : mPieces) {
            if (!piece.landed) continue;
            piece.landed = false;
            piece.from.offset(dx, dy);
            between(piece.from, piece.to, mAt, piece.box);
        }
        for (int i = 0; i < mPlatesLanded.length; i++) {
            if (mPlatesLanded[i] && mPlatesFrom[i] != null) mPlatesFrom[i].offset(dx, dy);
            mPlatesLanded[i] = false;
        }
    }

    void end() {
        at(1f);
        mPieces = new ArrayList<>();
        mPlatesFrom = new RectF[0];
        mPlatesLanded = new boolean[0];
        mRulesFrom = new RectF[0];
    }

    /** Draws {@code list} (the plates, or the dividers) where each is on this frame, by {@code draw}; while {@link #running} only. */
    void drawOnWay(@NonNull List<RectF> list, boolean plates, @NonNull Runnable draw) {
        RectF[] from = plates ? mPlatesFrom : mRulesFrom;
        if (from.length != list.size()) {
            draw.run();
            return;
        }
        RectF[] kept = new RectF[from.length];
        for (int i = 0; i < from.length; i++) {
            if (from[i] == null) continue;
            kept[i] = new RectF(list.get(i));
            between(from[i], kept[i], mAt, mKept);
            list.get(i).set(mKept);
        }
        draw.run();
        for (int i = 0; i < from.length; i++) if (kept[i] != null) list.get(i).set(kept[i]);
    }

    static void between(@NonNull RectF from, @NonNull RectF to, float f, @NonNull RectF out) {
        out.set(from.left + (to.left - from.left) * f, from.top + (to.top - from.top) * f,
            from.right + (to.right - from.right) * f, from.bottom + (to.bottom - from.bottom) * f);
    }
}
