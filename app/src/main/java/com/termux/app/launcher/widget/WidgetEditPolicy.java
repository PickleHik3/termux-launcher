package com.termux.app.launcher.widget;

import android.graphics.Rect;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Pure candidate math for widget edit mode: whole-cell move snapping and edge resizing. */
public final class WidgetEditPolicy {
    public enum Handle { LEFT, TOP, RIGHT, BOTTOM }

    public static final class Candidate {
        @NonNull public final WidgetCellRect rect;
        public final boolean valid;
        /**
         * Neighbours this candidate pushes aside, appWidgetId to its new cell. Empty whenever
         * the candidate displaces nobody. A resize fills it in the same way a move does.
         */
        @NonNull public final Map<Integer, WidgetCellRect> displaced;
        /**
         * The widgets standing on the span the finger asked for, when that span was refused
         * because they had nowhere to go: what edit mode shows as the reason the widget stopped
         * short or went back. Empty whenever the finger got what it asked for.
         */
        @NonNull public final Set<Integer> refusedBy;

        Candidate(@NonNull WidgetCellRect rect, boolean valid) {
            this(rect, valid, Collections.emptyMap());
        }

        Candidate(@NonNull WidgetCellRect rect, boolean valid,
                  @NonNull Map<Integer, WidgetCellRect> displaced) {
            this(rect, valid, displaced, Collections.emptySet());
        }

        Candidate(@NonNull WidgetCellRect rect, boolean valid,
                  @NonNull Map<Integer, WidgetCellRect> displaced,
                  @NonNull Set<Integer> refusedBy) {
            this.rect = rect;
            this.valid = valid;
            this.displaced = displaced.isEmpty()
                ? Collections.emptyMap() : Collections.unmodifiableMap(displaced);
            this.refusedBy = refusedBy.isEmpty()
                ? Collections.emptySet() : Collections.unmodifiableSet(refusedBy);
        }
    }

    private WidgetEditPolicy() {}

    /**
     * Whether a move drag is still under way ({@code started}: its start bounds are held). A drag
     * Back already ended is not ended again by the finger's later release.
     */
    public static boolean moveDragLive(boolean started) {
        return started;
    }

    /**
     * Where a dragged widget should land. The nearest same-span position to the finger wins; if
     * it is taken, the widgets sitting there are pushed into the nearest free holes on the same
     * page and reported in {@link Candidate#displaced}. When they cannot all be rehomed the
     * result falls back to the nearest collision-free position, and to the original span marked
     * invalid when the page has no room at all, so the drag springs back. Either fallback names
     * the widgets that would not move in {@link Candidate#refusedBy}.
     */
    @NonNull
    public static Candidate snapMove(@NonNull WidgetGridMetrics metrics,
                                     @NonNull List<LauncherWidgetRecord> records,
                                     int appWidgetId, @NonNull WidgetCellRect span,
                                     @NonNull Rect draggedBounds) {
        return snapMove(metrics, records, appWidgetId, span, draggedBounds, true);
    }

    /**
     * {@link #snapMove(WidgetGridMetrics, List, int, WidgetCellRect, Rect)}; with
     * {@code pushesWidgets} false (an icon or folder is carried) a real widget standing on the
     * nearest cell is never pushed: the icon takes the nearest free cell instead, and the
     * candidate is invalid when the page has none.
     */
    @NonNull
    public static Candidate snapMove(@NonNull WidgetGridMetrics metrics,
                                     @NonNull List<LauncherWidgetRecord> records,
                                     int appWidgetId, @NonNull WidgetCellRect span,
                                     @NonNull Rect draggedBounds, boolean pushesWidgets) {
        WidgetGridDefinition grid = metrics.definition();
        BitSet others = WidgetGridPlacementPolicy.occupancy(grid, records, appWidgetId);
        if (others == null) return new Candidate(span, false);
        int columns = span.columnSpan();
        int rows = span.rowSpan();
        WidgetCellRect nearest = null;
        long nearestDistance = Long.MAX_VALUE;
        WidgetCellRect nearestFree = null;
        long nearestFreeDistance = Long.MAX_VALUE;
        for (int top = 0; top <= grid.rows - rows; top++) {
            for (int left = 0; left <= grid.columns - columns; left++) {
                WidgetCellRect candidate = new WidgetCellRect(left, top,
                    left + columns, top + rows);
                long distance = centreDistance(metrics.boundsFor(candidate), draggedBounds);
                if (distance < nearestDistance) {
                    nearestDistance = distance;
                    nearest = candidate;
                }
                if (distance < nearestFreeDistance
                    && WidgetGridPlacementPolicy.isFree(grid, others, candidate)) {
                    nearestFreeDistance = distance;
                    nearestFree = candidate;
                }
            }
        }
        if (nearest == null) return new Candidate(span, false);
        if (nearest.equals(nearestFree)) return new Candidate(nearest, true);
        if (!pushesWidgets && coversWidget(records, appWidgetId, nearest)) {
            return nearestFree == null
                ? new Candidate(span, false)
                : new Candidate(nearestFree, true);
        }
        Map<Integer, WidgetCellRect> displaced = displace(metrics, records, appWidgetId, nearest);
        if (displaced != null) return new Candidate(nearest, true, displaced);
        Set<Integer> refusedBy = standingOn(records, appWidgetId, nearest);
        return nearestFree == null
            ? new Candidate(span, false, Collections.emptyMap(), refusedBy)
            : new Candidate(nearestFree, true, Collections.emptyMap(), refusedBy);
    }

    /** Whether a widget proper (not an icon, folder or shortcut) covers part of {@code target}. */
    private static boolean coversWidget(List<LauncherWidgetRecord> records, int appWidgetId,
                                        WidgetCellRect target) {
        for (LauncherWidgetRecord record : records) {
            if (record.appWidgetId == appWidgetId || !intersects(record.cell, target)) continue;
            if (!record.isApp() && !record.isFolder() && !record.isShortcut()) return true;
        }
        return false;
    }

    /** Every widget but the one being edited that covers part of {@code target}, in page order. */
    @NonNull
    private static Set<Integer> standingOn(List<LauncherWidgetRecord> records, int appWidgetId,
                                           WidgetCellRect target) {
        Set<Integer> ids = new LinkedHashSet<>();
        for (LauncherWidgetRecord record : records) {
            if (record.appWidgetId != appWidgetId && intersects(record.cell, target)) {
                ids.add(record.appWidgetId);
            }
        }
        return ids;
    }

    /**
     * New homes for every widget standing on {@code target}, or null when one of them has
     * nowhere to go. Blockers keep their span, stay on the page and never displace anyone else:
     * the largest goes first, into the free position nearest to where it already sits.
     */
    @Nullable
    private static Map<Integer, WidgetCellRect> displace(WidgetGridMetrics metrics,
                                                         List<LauncherWidgetRecord> records,
                                                         int appWidgetId,
                                                         WidgetCellRect target) {
        WidgetGridDefinition grid = metrics.definition();
        List<LauncherWidgetRecord> blockers = new ArrayList<>();
        Set<Integer> blockerIds = new HashSet<>();
        for (LauncherWidgetRecord record : records) {
            if (record.appWidgetId == appWidgetId) continue;
            if (intersects(record.cell, target)) {
                blockers.add(record);
                blockerIds.add(record.appWidgetId);
            }
        }
        if (blockers.isEmpty()) return null;
        BitSet occupied = new BitSet(grid.rows * grid.columns);
        for (LauncherWidgetRecord record : records) {
            if (record.appWidgetId == appWidgetId
                || blockerIds.contains(record.appWidgetId)) continue;
            WidgetGridPlacementPolicy.mark(grid, occupied, record.cell);
        }
        WidgetGridPlacementPolicy.mark(grid, occupied, target);
        // Largest first: the hardest widget to rehome gets the pick of the holes.
        blockers.sort(Comparator
            .comparingInt((LauncherWidgetRecord r) -> -r.cell.columnSpan() * r.cell.rowSpan())
            .thenComparingInt(r -> r.cell.top)
            .thenComparingInt(r -> r.cell.left));
        Map<Integer, WidgetCellRect> displaced = new LinkedHashMap<>();
        for (LauncherWidgetRecord blocker : blockers) {
            WidgetCellRect home = nearestHole(metrics, grid, occupied, blocker.cell);
            if (home == null) return null;
            WidgetGridPlacementPolicy.mark(grid, occupied, home);
            displaced.put(blocker.appWidgetId, home);
        }
        return displaced;
    }

    @Nullable
    private static WidgetCellRect nearestHole(WidgetGridMetrics metrics, WidgetGridDefinition grid,
                                              BitSet occupied, WidgetCellRect from) {
        Rect origin = metrics.boundsFor(from);
        int columns = from.columnSpan();
        int rows = from.rowSpan();
        WidgetCellRect best = null;
        long bestDistance = Long.MAX_VALUE;
        for (int top = 0; top <= grid.rows - rows; top++) {
            for (int left = 0; left <= grid.columns - columns; left++) {
                WidgetCellRect candidate = new WidgetCellRect(left, top,
                    left + columns, top + rows);
                if (!WidgetGridPlacementPolicy.isFree(grid, occupied, candidate)) continue;
                long distance = centreDistance(metrics.boundsFor(candidate), origin);
                // Row-major scan order breaks ties by smaller top, then smaller left.
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = candidate;
                }
            }
        }
        return best;
    }

    private static boolean intersects(WidgetCellRect a, WidgetCellRect b) {
        return a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom;
    }

    private static long centreDistance(Rect bounds, Rect other) {
        long dx = bounds.centerX() - other.centerX();
        long dy = bounds.centerY() - other.centerY();
        return dx * dx + dy * dy;
    }

    /**
     * Move one edge toward a desired pixel position in whole-cell steps. A candidate that lands
     * on a neighbour is still taken when that neighbour can be pushed into a free hole on the
     * same page, exactly as a move does, and the widgets that moved are reported in
     * {@link Candidate#displaced}. Candidates whose blockers have nowhere to go are passed over,
     * so the scan carries on outward and the current rect is the floor. When the finger sits
     * nearer one of those passed-over spans than to the one taken, its blockers are named in
     * {@link Candidate#refusedBy}.
     */
    @NonNull
    public static Candidate resize(@NonNull WidgetGridMetrics metrics,
                                   @NonNull List<LauncherWidgetRecord> records,
                                   int appWidgetId, @NonNull WidgetCellRect current,
                                   @NonNull Handle handle, int desiredEdgePx,
                                   int minColumnSpan, int minRowSpan) {
        return resize(metrics, records, appWidgetId, current, handle, desiredEdgePx,
            minColumnSpan, minRowSpan, 0, 0);
    }

    /**
     * The smallest span a built-in resizes to: what the kind's own minimum span takes on this grid,
     * measured in pixels like an app widget's minimum. A widget already below it keeps its size
     * (the minimum never exceeds {@code currentColumns}×{@code currentRows}), so a placement from
     * before the minimum existed is neither force-resized nor locked out of shrinking further.
     */
    @NonNull
    public static WidgetGridMetrics.Span builtinMinimum(
        @NonNull WidgetGridMetrics metrics,
        @NonNull com.termux.app.launcher.widget.builtin.BuiltinWidgetSpan kindMinimum,
        float density, int currentColumns, int currentRows) {
        WidgetGridMetrics.Span minSpan = metrics.spanForPixels(
            Math.round(kindMinimum.widthDp * density), Math.round(kindMinimum.heightDp * density));
        int columns = minSpan.columns > 0 ? Math.min(minSpan.columns, currentColumns)
            : currentColumns;
        int rows = minSpan.rows > 0 ? Math.min(minSpan.rows, currentRows) : currentRows;
        return new WidgetGridMetrics.Span(columns, rows, true);
    }

    /**
     * {@link #resize} with the provider's own ceiling: a span past {@code maxColumnSpan} or
     * {@code maxRowSpan} (0 for none) is never offered. A widget already past it may keep its
     * size or shrink, but not grow.
     */
    @NonNull
    public static Candidate resize(@NonNull WidgetGridMetrics metrics,
                                   @NonNull List<LauncherWidgetRecord> records,
                                   int appWidgetId, @NonNull WidgetCellRect current,
                                   @NonNull Handle handle, int desiredEdgePx,
                                   int minColumnSpan, int minRowSpan,
                                   int maxColumnSpan, int maxRowSpan) {
        WidgetGridDefinition grid = metrics.definition();
        int minColumns = Math.max(1, minColumnSpan);
        int minRows = Math.max(1, minRowSpan);
        int columnCeiling = WidgetGridMetrics.effectiveMaxSpan(maxColumnSpan, minColumns,
            grid.columns);
        int rowCeiling = WidgetGridMetrics.effectiveMaxSpan(maxRowSpan, minRows, grid.rows);
        columnCeiling = Math.max(columnCeiling, current.columnSpan());
        rowCeiling = Math.max(rowCeiling, current.rowSpan());
        WidgetCellRect best = current;
        Map<Integer, WidgetCellRect> bestDisplaced = Collections.emptyMap();
        long bestDistance = edgeDistance(metrics.boundsFor(current), handle, desiredEdgePx);
        // The passed-over span nearest the finger. Anything skipped uncosted is further away than
        // what was held at the time, so it can never be nearer than the final answer.
        WidgetCellRect refused = null;
        long refusedDistance = Long.MAX_VALUE;
        BitSet others = WidgetGridPlacementPolicy.occupancy(grid, records, appWidgetId);
        // A snapshot that does not add up is nobody's to rearrange: the widget keeps its span.
        if (others == null) return new Candidate(current, true);
        int lo, hi;
        switch (handle) {
            case LEFT:   lo = 0; hi = current.right - minColumns; break;
            case RIGHT:  lo = current.left + minColumns; hi = grid.columns; break;
            case TOP:    lo = 0; hi = current.bottom - minRows; break;
            default:     lo = current.top + minRows; hi = grid.rows; break;
        }
        for (int edge = lo; edge <= hi; edge++) {
            WidgetCellRect candidate = withEdge(current, handle, edge);
            if (candidate.equals(current)) continue;
            if (!WidgetGridPlacementPolicy.inBounds(grid, candidate)) continue;
            if (candidate.columnSpan() > columnCeiling || candidate.rowSpan() > rowCeiling) continue;
            long distance = edgeDistance(metrics.boundsFor(candidate), handle, desiredEdgePx);
            // Nothing further from the finger than what is already held can win, and rehoming
            // neighbours is the expensive part, so those candidates are never costed.
            if (distance > bestDistance) continue;
            Map<Integer, WidgetCellRect> displaced;
            if (WidgetGridPlacementPolicy.isFree(grid, others, candidate)) {
                displaced = Collections.emptyMap();
            } else {
                displaced = displace(metrics, records, appWidgetId, candidate);
                if (displaced == null) {
                    if (distance < refusedDistance) {
                        refusedDistance = distance;
                        refused = candidate;
                    }
                    continue;
                }
            }
            // A finger resting halfway between two cell edges is equally far from both; the one
            // that disturbs fewer neighbours is the better answer for that tie.
            if (distance < bestDistance || displaced.size() < bestDisplaced.size()) {
                bestDistance = distance;
                best = candidate;
                bestDisplaced = displaced;
            }
        }
        // A finger exactly halfway between the edge it holds and the one it cannot have asked for
        // neither, so only a refusal strictly nearer than the answer is reported.
        Set<Integer> refusedBy = refused != null && refusedDistance < bestDistance
            ? standingOn(records, appWidgetId, refused) : Collections.emptySet();
        return new Candidate(best, true, bestDisplaced, refusedBy);
    }

    private static WidgetCellRect withEdge(WidgetCellRect rect, Handle handle, int edge) {
        switch (handle) {
            case LEFT:   return new WidgetCellRect(edge, rect.top, rect.right, rect.bottom);
            case RIGHT:  return new WidgetCellRect(rect.left, rect.top, edge, rect.bottom);
            case TOP:    return new WidgetCellRect(rect.left, edge, rect.right, rect.bottom);
            default:     return new WidgetCellRect(rect.left, rect.top, rect.right, edge);
        }
    }

    private static long edgeDistance(Rect bounds, Handle handle, int desiredEdgePx) {
        int actual;
        switch (handle) {
            case LEFT:   actual = bounds.left; break;
            case RIGHT:  actual = bounds.right; break;
            case TOP:    actual = bounds.top; break;
            default:     actual = bounds.bottom; break;
        }
        return Math.abs(actual - desiredEdgePx);
    }
}
