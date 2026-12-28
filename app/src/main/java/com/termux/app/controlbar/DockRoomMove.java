package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.os.Build;

import androidx.annotation.ChecksSdkIntAtLeast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.VisibleForTesting;

import com.termux.app.controlbar.dock.DockItem;

import java.util.ArrayList;
import java.util.List;

/**
 * The bar's items while one of them comes or goes by itself, in the same rows: its room opens or closes
 * as what stands beside it narrows or widens, and it fades with that room. Everything is placed once, at
 * the end; a frame only says where each item is on its way. For Android 10 on, where a drawing can be
 * kept without a bitmap.
 */
final class DockRoomMove {

    /** How long it takes, ms. */
    static final long MS = 400L;
    /** The share of the way in which what goes is gone, and past which what comes appears. */
    private static final float GONE_BY = 0.6f;
    private static final float COMES_FROM = 0.4f;
    /** How near two edges are one, px. */
    private static final float SLOP_PX = 1f;

    /** Items as they stand, in the room's coordinates. */
    interface Items {
        void draw(@NonNull Canvas canvas);
    }

    /** An item whose cells changed, or that came or went. */
    static final class Part {
        @NonNull final DockItem item;
        /** Its cells as it stood; null for one that came. */
        @Nullable final RectF was;
        /** Its cells as it stands now; null for one that went. */
        @Nullable final RectF now;
        /** Where it sets out from and where it gets to; an item that comes or goes, from or to a closed room. */
        @NonNull RectF from = new RectF();
        @NonNull RectF to = new RectF();
        /** Its room on this frame. */
        @NonNull final RectF box = new RectF();
        /** How much of it shows as it sets out: an item turned back on its way shows as much as it did. */
        private float mShownFrom;
        private float mAt;

        private Part(@NonNull DockItem item, @Nullable RectF was, @Nullable RectF now) {
            this.item = item;
            this.was = was;
            this.now = now;
            mShownFrom = now == null ? 1f : 0f;
        }

        /** Whether it stood before and stands now, elsewhere or in another width. */
        boolean stays() {
            return was != null && now != null;
        }

        /** How much of what stood shows on this frame. */
        float leaving() {
            if (was == null) return 0f;
            return stays() ? 1f - mAt : mShownFrom * (1f - Math.min(1f, mAt / GONE_BY));
        }

        /** How much of what stands now shows. */
        float arriving() {
            if (now == null) return 0f;
            return stays() ? mAt : mShownFrom + (1f - mShownFrom) * Math.max(0f, (mAt - COMES_FROM) / (1f - COMES_FROM));
        }

        /**
         * How far across what stood at {@code cells} is drawn from there: an item that stays by its
         * middle, one that comes or goes with the edge its neighbour moves.
         */
        float dx(@NonNull RectF cells) {
            if (stays()) return box.centerX() - cells.centerX();
            RectF closed = now == null ? to : from;
            return closed.left <= cells.left ? box.right - cells.right : box.left - cells.left;
        }

        private void at(float f) {
            mAt = f;
            DockGlide.between(from, to, f, box);
        }
    }

    /** A group's plate, drawn where it is on its way. */
    static final class Plate {
        /** The plate as placed: it is moved to its place on this frame, and back after. */
        @NonNull final RectF pill;
        /** What it holds, as the drawer asks ({@link DockButtonDrawer#drawPill}). */
        final boolean readings;
        final boolean fullLine;
        @NonNull private final RectF mPlaced;
        @NonNull private RectF mFrom;
        @NonNull private RectF mTo;
        /** The item that comes or goes on it alone, whose room and light it takes; null for one that stays. */
        @Nullable private Part mWith;

        Plate(@NonNull RectF pill, boolean readings, boolean fullLine) {
            this.pill = pill;
            this.readings = readings;
            this.fullLine = fullLine;
            mPlaced = new RectF(pill);
            mFrom = mPlaced;
            mTo = mPlaced;
        }

        /** Stands it where it is {@code f} of the way. */
        private void stand(float f) {
            DockGlide.between(mFrom, mTo, f, pill);
            if (mWith == null) return;
            RectF cells = mWith.now == null ? mWith.was : mWith.now;
            if (cells == null) return;
            pill.left = mPlaced.left + mWith.box.left - cells.left;
            pill.right = Math.max(pill.left, mPlaced.right + mWith.box.right - cells.right);
        }

        private void back() {
            pill.set(mPlaced);
        }

        private float shown() {
            return mWith == null ? 1f : mWith.now == null ? mWith.leaving() : mWith.arriving();
        }
    }

    /** What the bar draws of itself on the way. */
    interface Bar {
        void plate(@NonNull Canvas canvas, @NonNull Plate plate);

        void dividers(@NonNull Canvas canvas, @NonNull List<RectF> dividers);

        /** Every item as placed now, but the apps on their way ({@link #movesApps}). */
        void items(@NonNull Canvas canvas);

        /** The apps of {@code part}, whose icons travel each on its own. */
        void apps(@NonNull RecordingCanvas canvas, @NonNull Part part, @NonNull RenderNode leaving);

        /** Cuts {@code canvas} to what stands in {@code part}'s room: its plate's shape, when that is its own. */
        void clip(@NonNull Canvas canvas, @NonNull RectF box, @Nullable RectF plate);
    }

    @NonNull private List<Part> mParts = new ArrayList<>();
    @NonNull private List<Plate> mPlates = new ArrayList<>();
    @NonNull private List<Plate> mGonePlates = new ArrayList<>();
    /** The dividers that stand, that go and that come. */
    @NonNull private final List<RectF> mRules = new ArrayList<>();
    @NonNull private final List<RectF> mGoneRules = new ArrayList<>();
    @NonNull private final List<RectF> mNewRules = new ArrayList<>();
    @Nullable private Object mLeaving;
    private float mAt = 1f;

    boolean running() {
        return mLeaving != null;
    }

    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.Q)
    static boolean can() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q;
    }

    /** {@code items} as they stand, kept for a change that is about to move them. */
    @RequiresApi(Build.VERSION_CODES.Q)
    @NonNull
    static Object keep(int width, int height, @NonNull Items items) {
        // Through a flat picture: the apps' icons are nodes of their own, which would go to their new places in here too.
        android.graphics.Picture flat = new android.graphics.Picture();
        items.draw(flat.beginRecording(Math.max(1, width), Math.max(1, height)));
        flat.endRecording();
        RenderNode node = new RenderNode("dock-items-leaving");
        node.setPosition(0, 0, Math.max(1, width), Math.max(1, height));
        Canvas canvas = node.beginRecording();
        try {
            canvas.drawPicture(flat);
        } finally {
            node.endRecording();
        }
        return node;
    }

    /** The items and plates of a bar at one moment. */
    static final class Standing {
        @NonNull final List<DockGlide.Piece> pieces;
        @NonNull final List<Plate> plates;
        @NonNull final List<RectF> dividers;

        Standing(@NonNull List<DockGlide.Piece> pieces, @NonNull List<Plate> plates, @NonNull List<RectF> dividers) {
            this.pieces = pieces;
            this.plates = plates;
            this.dividers = dividers;
        }
    }

    /**
     * Sets out from {@code before}, whose drawing is {@code leaving}, to {@code after}; a move under way
     * ({@code midway}, null for none) hands over what it had where it had it. False when both stand alike.
     */
    boolean begin(@NonNull Object leaving, @NonNull Standing before, @NonNull Standing after,
                  @Nullable DockRoomMove midway) {
        mParts = parts(before.pieces, after.pieces);
        if (mParts.isEmpty()) return false;
        for (Part part : mParts) setOut(part, midway);
        mPlates = after.plates;
        mGonePlates = new ArrayList<>();
        for (Plate plate : before.plates) {
            Part alone = alone(plate, before.pieces, true);
            if (alone == null) continue;
            plate.mWith = alone;
            mGonePlates.add(plate);
        }
        for (Plate plate : mPlates) {
            plate.mWith = alone(plate, after.pieces, false);
            RectF stood = plate.mWith != null ? null : stood(plate, after.pieces, before, midway);
            if (stood != null) plate.mFrom = stood;
        }
        dividers(before.dividers, after.dividers);
        mLeaving = leaving;
        at(0f);
        return true;
    }

    /** The items that differ: those whose cells changed, then those that went and those that came. */
    @NonNull
    private static List<Part> parts(@NonNull List<DockGlide.Piece> before, @NonNull List<DockGlide.Piece> after) {
        List<Part> parts = new ArrayList<>();
        List<Part> came = new ArrayList<>();
        boolean[] taken = new boolean[before.size()];
        for (DockGlide.Piece piece : after) {
            int was = DockGlide.match(before, taken, piece.item);
            if (was < 0) {
                came.add(new Part(piece.item, null, piece.to));
                continue;
            }
            taken[was] = true;
            // Where it stood, for its plate to be found by.
            piece.from = before.get(was).to;
            if (!piece.from.equals(piece.to)) parts.add(new Part(piece.item, piece.from, piece.to));
        }
        for (int i = 0; i < taken.length; i++) {
            if (!taken[i]) parts.add(new Part(before.get(i).item, before.get(i).to, null));
        }
        parts.addAll(came);
        return parts;
    }

    /** Where {@code part} sets out from and gets to. */
    private void setOut(@NonNull Part part, @Nullable DockRoomMove midway) {
        part.from = part.was != null ? part.was : closed(part.now, true);
        part.to = part.now != null ? part.now : closed(part.was, false);
        if (midway == null) return;
        for (Part had : midway.mParts) {
            if (!DockGlide.same(had.item, part.item)) continue;
            part.from = new RectF(had.box);
            if (!part.stays()) part.mShownFrom = had.now == null ? had.leaving() : had.arriving();
            return;
        }
    }

    /**
     * The room of an item that stood or stands on {@code cells}, closed at the side its neighbour reaches
     * for: {@code comes}, the neighbour gives that room now, else it takes it. Open when nobody does.
     */
    @NonNull
    private RectF closed(@NonNull RectF cells, boolean comes) {
        for (Part part : mParts) {
            if (!part.stays() || part.now.bottom <= cells.top || part.now.top >= cells.bottom) continue;
            RectF wide = comes ? part.was : part.now;
            RectF narrow = comes ? part.now : part.was;
            if (narrow.right <= cells.left + SLOP_PX && wide.right > cells.left + SLOP_PX) {
                return new RectF(cells.right, cells.top, cells.right, cells.bottom);
            }
            if (narrow.left >= cells.right - SLOP_PX && wide.left < cells.right - SLOP_PX) {
                return new RectF(cells.left, cells.top, cells.left, cells.bottom);
            }
        }
        return cells;
    }

    /** The part that stands on {@code plate} by itself and {@code goes}, or came; null for a plate that stays. */
    @Nullable
    private Part alone(@NonNull Plate plate, @NonNull List<DockGlide.Piece> pieces, boolean goes) {
        Part alone = null;
        for (DockGlide.Piece piece : pieces) {
            if (!plate.mPlaced.contains(piece.to.centerX(), piece.to.centerY())) continue;
            Part part = null;
            for (Part each : mParts) if (piece.to == (goes ? each.was : each.now)) part = each;
            if (part == null || part.stays()) return null;
            alone = part;
        }
        return alone;
    }

    /** Where the plate stood, on this frame, that an item of {@code plate} stood on; null when it stood on none. */
    @Nullable
    private static RectF stood(@NonNull Plate plate, @NonNull List<DockGlide.Piece> after, @NonNull Standing before,
                               @Nullable DockRoomMove midway) {
        for (DockGlide.Piece piece : after) {
            if (!plate.mPlaced.contains(piece.to.centerX(), piece.to.centerY())) continue;
            for (Plate was : before.plates) {
                if (!was.mPlaced.contains(piece.from.centerX(), piece.from.centerY())) continue;
                RectF stood = new RectF(was.mPlaced);
                if (midway != null) midway.standsNow(was.pill, stood);
                return stood;
            }
        }
        return null;
    }

    /** Where {@code pill}, one of its plates, is on this frame, into {@code out}. */
    private void standsNow(@NonNull RectF pill, @NonNull RectF out) {
        for (Plate plate : mPlates) {
            if (plate.pill != pill || plate.mWith != null) continue;
            DockGlide.between(plate.mFrom, plate.mTo, mAt, out);
        }
    }

    private void dividers(@NonNull List<RectF> before, @NonNull List<RectF> after) {
        mRules.clear();
        mGoneRules.clear();
        mNewRules.clear();
        for (RectF rule : after) (before.contains(rule) ? mRules : mNewRules).add(rule);
        for (RectF rule : before) if (!after.contains(rule)) mGoneRules.add(rule);
    }

    /** {@code f} of the way, 1 there. */
    void at(float f) {
        mAt = f;
        for (Part part : mParts) part.at(f);
    }

    void end() {
        mAt = 1f;
        mLeaving = null;
        mParts = new ArrayList<>();
        mPlates = new ArrayList<>();
        mGonePlates = new ArrayList<>();
    }

    @VisibleForTesting
    @NonNull
    List<Part> parts() {
        return mParts;
    }

    /** Whether the apps of {@code block} are on their way, each icon on its own. */
    boolean movesApps(@NonNull com.termux.app.controlbar.dock.DockBlock block) {
        if (!running()) return false;
        for (Part part : mParts) if (part.stays() && part.item.isBlock() && part.item.block() == block) return true;
        return false;
    }

    /** Where {@code plate} is on this frame. */
    @VisibleForTesting
    @NonNull
    RectF plateNow(@NonNull Plate plate) {
        plate.stand(mAt);
        RectF now = new RectF(plate.pill);
        plate.back();
        return now;
    }

    /** Draws the bar on this frame. */
    @RequiresApi(Build.VERSION_CODES.Q)
    void draw(@NonNull RecordingCanvas canvas, @NonNull Bar bar) {
        RenderNode leaving = (RenderNode) mLeaving;
        if (leaving == null) return;
        for (Plate plate : mGonePlates) plate(canvas, bar, plate);
        for (Plate plate : mPlates) plate(canvas, bar, plate);
        bar.dividers(canvas, mRules);
        // What stands still, drawn once: what moves is cut out of it.
        int whole = canvas.save();
        for (Part part : mParts) {
            if (part.was != null) canvas.clipOutRect(part.was);
            if (part.now != null) canvas.clipOutRect(part.now);
        }
        bar.items(canvas);
        canvas.restoreToCount(whole);
        faded(canvas, null, Math.max(0f, 1f - mAt / COMES_FROM), over -> bar.dividers(over, mGoneRules));
        faded(canvas, null, Math.max(0f, (mAt - GONE_BY) / (1f - GONE_BY)), over -> bar.dividers(over, mNewRules));
        for (Part part : mParts) {
            if (part.stays() && isApps(part.item)) {
                bar.apps(canvas, part, leaving);
                continue;
            }
            // A button is the same drawing in any width: it only travels.
            boolean alike = part.stays() && !part.item.isBlock();
            if (part.was != null && !alike) {
                part(canvas, bar, part, part.was, part.leaving(), over -> ((RecordingCanvas) over).drawRenderNode(leaving));
            }
            if (part.now != null) part(canvas, bar, part, part.now, alike ? 1f : part.arriving(), bar::items);
        }
    }

    private void plate(@NonNull Canvas canvas, @NonNull Bar bar, @NonNull Plate plate) {
        plate.stand(mAt);
        if (!plate.pill.isEmpty()) faded(canvas, plate.pill, plate.shown(), over -> bar.plate(over, plate));
        plate.back();
    }

    /** One item, placed on {@code cells}, where it is on this frame, cut to its room there. */
    private void part(@NonNull Canvas canvas, @NonNull Bar bar, @NonNull Part part, @NonNull RectF cells, float shown,
                      @NonNull Items items) {
        if (part.box.width() < 1f) return;
        faded(canvas, part.box, shown, over -> {
            Plate own = part.stays() ? null : own(part);
            if (own != null) own.stand(mAt);
            bar.clip(over, part.box, own == null ? null : own.pill);
            if (own != null) own.back();
            over.translate(part.dx(cells), part.box.centerY() - cells.centerY());
            over.clipRect(cells);
            items.draw(over);
        });
    }

    @Nullable
    private Plate own(@NonNull Part part) {
        for (Plate plate : part.now == null ? mGonePlates : mPlates) if (plate.mWith == part) return plate;
        return null;
    }

    private static void faded(@NonNull Canvas canvas, @Nullable RectF where, float shown, @NonNull Items items) {
        int alpha = Math.round(255f * shown);
        if (alpha <= 0) return;
        int saved = alpha >= 255 ? canvas.save() : canvas.saveLayerAlpha(where, alpha);
        items.draw(canvas);
        canvas.restoreToCount(saved);
    }

    private static boolean isApps(@NonNull DockItem item) {
        return item.isBlock() && (item.block() == com.termux.app.controlbar.dock.DockBlock.PINNED_APPS
            || item.block() == com.termux.app.controlbar.dock.DockBlock.FREQUENT_APPS);
    }
}
